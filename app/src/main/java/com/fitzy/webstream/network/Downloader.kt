package com.fitzy.webstream.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import com.fitzy.webstream.data.Library
import com.fitzy.webstream.sniffer.HlsParser
import com.fitzy.webstream.sniffer.VideoType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class DlState { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

data class DownloadTask(
    val id: Long,
    val name: String,
    val state: DlState,
    /** 0..1, or -1 when unknown. */
    val progress: Float = -1f,
    val bytes: Long = 0,
    val speedBps: Long = 0,
    val threads: Int = 1,
    val error: String? = null,
    val fileUri: String? = null,
)

data class DownloadRequest(
    val url: String,
    val type: VideoType,
    val headers: Map<String, String>,
    val name: String,
    /** SAF tree URI the user picked. */
    val treeUri: String,
    /** Chosen HLS variant (media playlist URL); null = best. */
    val hlsVariantUrl: String?,
    /** Parallel connections (files) / segments in flight (HLS). */
    val threads: Int,
)

private class Meter {
    val bytes = AtomicLong()
    @Volatile var total = -1L
    @Volatile var fraction = -1f
    fun progress(): Float = if (fraction >= 0) fraction else if (total > 0) (bytes.get().toFloat() / total).coerceIn(0f, 1f) else -1f
}

/** App-wide download queue. Files are written straight into the user's chosen SAF folder. */
object Downloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val ids = AtomicLong(1)

    fun enqueue(ctx: Context, req: DownloadRequest): Long {
        val app = ctx.applicationContext
        val id = ids.getAndIncrement()
        _tasks.value = listOf(DownloadTask(id, req.name, DlState.QUEUED, threads = req.threads)) + _tasks.value
        ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
        jobs[id] = scope.launch { run(app, id, req) }
        return id
    }

    fun cancel(id: Long) { jobs[id]?.cancel() }
    fun clearFinished() { _tasks.value = _tasks.value.filter { it.state == DlState.QUEUED || it.state == DlState.RUNNING } }

    private fun update(id: Long, f: (DownloadTask) -> DownloadTask) {
        _tasks.value = _tasks.value.map { if (it.id == id) f(it) else it }
    }

    private suspend fun run(ctx: Context, id: Long, req: DownloadRequest) {
        update(id) { it.copy(state = DlState.RUNNING) }
        val resolver = ctx.contentResolver
        val tree = Uri.parse(req.treeUri)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        var out: Uri? = null
        try {
            val client = HttpClients.fast(req.threads)
            fun create(mime: String, ext: String): Uri {
                val base = sanitize(req.name).removeSuffix(".$ext")
                val uri = DocumentsContract.createDocument(resolver, parent, mime, "$base.$ext") ?: error("Could not create file in the chosen folder")
                out = uri
                return uri
            }
            val meter = Meter()
            val size = coroutineScope {
                // Progress + speed ticker.
                val ticker = launch {
                    var last = 0L; var lastT = System.nanoTime()
                    while (true) {
                        delay(500)
                        val b = meter.bytes.get(); val now = System.nanoTime()
                        val speed = ((b - last) * 1_000_000_000.0 / (now - lastT)).toLong().coerceAtLeast(0)
                        last = b; lastT = now
                        update(id) { it.copy(bytes = b, speedBps = speed, progress = meter.progress()) }
                    }
                }
                try { if (req.type == VideoType.HLS) hls(ctx, client, req, meter, ::create) else progressive(ctx, client, req, meter, ::create) }
                finally { ticker.cancel() }
            }
            val done = out!!.toString()
            update(id) { it.copy(state = DlState.DONE, progress = 1f, bytes = size, speedBps = 0, fileUri = done) }
            Library(ctx).addDownload(req.name, done, size)
        } catch (e: CancellationException) {
            out?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } }
            update(id) { it.copy(state = DlState.CANCELLED, speedBps = 0) }
            throw e
        } catch (e: Exception) {
            out?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } }
            update(id) { it.copy(state = DlState.FAILED, speedBps = 0, error = e.message ?: e.javaClass.simpleName) }
        } finally { jobs.remove(id) }
    }

    private fun request(url: String, headers: Map<String, String>) =
        Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()

    private fun bytes(client: OkHttpClient, url: String, headers: Map<String, String>): ByteArray =
        client.newCall(request(url, headers)).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code} for ${url.substringAfterLast('/').substringBefore('?')}")
            r.body!!.bytes()
        }

    /** Segmented multi-connection download when the server supports Range; single stream otherwise. */
    private suspend fun progressive(ctx: Context, client: OkHttpClient, req: DownloadRequest, meter: Meter, create: (String, String) -> Uri): Long {
        val ext = when (req.type) { VideoType.WEBM -> "webm"; VideoType.MKV -> "mkv"; else -> "mp4" }
        val mime = when (req.type) { VideoType.WEBM -> "video/webm"; VideoType.MKV -> "video/x-matroska"; else -> "video/mp4" }
        val ranger = RangeDownloader(client)
        val probe = withContext(Dispatchers.IO) { ranger.probe(req.url, req.headers) }
        val uri = create(mime, ext)

        if (probe != null && probe.ranged && probe.total >= 8_000_000 && req.threads > 1) {
            val pfd = try { ctx.contentResolver.openFileDescriptor(uri, "rw") } catch (_: Exception) { null }
            if (pfd != null) {
                meter.total = probe.total
                pfd.use { FileOutputStream(it.fileDescriptor).channel.use { ch -> ranger.download(req.url, req.headers, probe.total, req.threads, ch) { d -> meter.bytes.addAndGet(d) } } }
                return probe.total
            }
        }
        // Fallback: one connection, sequential.
        client.newCall(request(req.url, req.headers)).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            val body = r.body!!
            meter.total = body.contentLength()
            var written = 0L
            (ctx.contentResolver.openOutputStream(uri) ?: error("Could not open output file")).use { o ->
                val buf = ByteArray(64 * 1024)
                body.byteStream().use { ins ->
                    while (true) {
                        val n = ins.read(buf); if (n < 0) break
                        currentCoroutineContext().ensureActive()
                        o.write(buf, 0, n); written += n; meter.bytes.addAndGet(n.toLong())
                    }
                }
            }
            return written
        }
    }

    /** HLS: up to [DownloadRequest.threads] segments in flight (sliding window), written strictly in order. */
    private suspend fun hls(ctx: Context, client: OkHttpClient, req: DownloadRequest, meter: Meter, create: (String, String) -> Uri): Long {
        var playlistUrl = req.hlsVariantUrl ?: req.url
        var text = String(bytes(client, playlistUrl, req.headers))
        if (HlsParser.isMaster(text)) {
            playlistUrl = HlsParser.parseMaster(text, playlistUrl).firstOrNull()?.url ?: error("Empty master playlist")
            text = String(bytes(client, playlistUrl, req.headers))
        }
        val media = HlsParser.parseMedia(text, playlistUrl)
        if (!media.ended) error("Live streams can't be downloaded")
        if (media.segments.isEmpty()) error("Playlist has no segments")
        if (media.segments.any { it.key != null && it.key.method != "AES-128" }) error("Unsupported encryption (SAMPLE-AES/DRM)")

        val fmp4 = media.mapUrl != null
        val uri = create(if (fmp4) "video/mp4" else "video/mp2t", if (fmp4) "mp4" else "ts")
        val keys = ConcurrentHashMap<String, ByteArray>()
        val segs = media.segments
        var written = 0L

        suspend fun fetch(seg: com.fitzy.webstream.sniffer.HlsSegment): ByteArray = withContext(Dispatchers.IO) {
            var attempt = 0
            while (true) {
                try {
                    val raw = bytes(client, seg.url, req.headers)
                    val k = seg.key
                    if (k?.uri == null) return@withContext raw
                    val key = keys.getOrPut(k.uri) { bytes(client, k.uri, req.headers) }
                    val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
                    c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(HlsParser.ivFor(seg)))
                    return@withContext c.doFinal(raw)
                } catch (e: CancellationException) { throw e
                } catch (e: Exception) { if (++attempt >= 3) throw e; delay(400L * attempt) }
            }
            @Suppress("UNREACHABLE_CODE") ByteArray(0)
        }

        (ctx.contentResolver.openOutputStream(uri) ?: error("Could not open output file")).use { o ->
            media.mapUrl?.let { val b = withContext(Dispatchers.IO) { bytes(client, it, req.headers) }; o.write(b); written += b.size; meter.bytes.addAndGet(b.size.toLong()) }
            coroutineScope {
                val window = ArrayDeque<Deferred<ByteArray>>()
                var nextIdx = 0
                fun fill() { while (window.size < req.threads.coerceAtLeast(1) && nextIdx < segs.size) { val sg = segs[nextIdx++]; window.addLast(async { fetch(sg) }) } }
                fill()
                var done = 0
                while (window.isNotEmpty()) {
                    val data = window.removeFirst().await()
                    o.write(data); written += data.size
                    meter.bytes.addAndGet(data.size.toLong())
                    meter.fraction = ++done / segs.size.toFloat()
                    fill()
                }
            }
        }
        return written
    }

    private fun sanitize(n: String) = n.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim().ifEmpty { "video" }.take(120)
}
