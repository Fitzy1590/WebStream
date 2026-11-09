package com.fitzy.webstream.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import com.fitzy.webstream.data.Library
import com.fitzy.webstream.proxy.ProxyNode
import com.fitzy.webstream.sniffer.HlsParser
import com.fitzy.webstream.sniffer.VideoType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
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
    val proxy: ProxyNode?,
)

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
        _tasks.value = listOf(DownloadTask(id, req.name, DlState.QUEUED)) + _tasks.value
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
            val client = HttpClients.build(req.proxy).newBuilder().readTimeout(30, TimeUnit.SECONDS).build()
            fun create(mime: String, ext: String): Pair<Uri, OutputStream> {
                val base = sanitize(req.name).removeSuffix(".$ext")
                val uri = DocumentsContract.createDocument(resolver, parent, mime, "$base.$ext") ?: error("Could not create file in the chosen folder")
                out = uri
                return uri to (resolver.openOutputStream(uri) ?: error("Could not open output file"))
            }
            val size = if (req.type == VideoType.HLS) hls(client, req, id, ::create) else progressive(client, req, id, ::create)
            val done = out!!.toString()
            update(id) { it.copy(state = DlState.DONE, progress = 1f, fileUri = done) }
            Library(ctx).addDownload(req.name, done, size)
        } catch (e: CancellationException) {
            out?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } }
            update(id) { it.copy(state = DlState.CANCELLED) }
            throw e
        } catch (e: Exception) {
            out?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } }
            update(id) { it.copy(state = DlState.FAILED, error = e.message ?: e.javaClass.simpleName) }
        } finally { jobs.remove(id) }
    }

    private fun request(url: String, headers: Map<String, String>) =
        Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()

    private fun bytes(client: OkHttpClient, url: String, headers: Map<String, String>): ByteArray =
        client.newCall(request(url, headers)).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code} for ${url.substringAfterLast('/').substringBefore('?')}")
            r.body!!.bytes()
        }

    private suspend fun progressive(
        client: OkHttpClient, req: DownloadRequest, id: Long, create: (String, String) -> Pair<Uri, OutputStream>,
    ): Long {
        client.newCall(request(req.url, req.headers)).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            val body = r.body!!
            val total = body.contentLength()
            val ext = when (req.type) { VideoType.WEBM -> "webm"; VideoType.MKV -> "mkv"; else -> "mp4" }
            val mime = when (req.type) { VideoType.WEBM -> "video/webm"; VideoType.MKV -> "video/x-matroska"; else -> "video/mp4" }
            val (_, os) = create(mime, ext)
            var written = 0L; var lastTick = 0L
            os.use { o ->
                val buf = ByteArray(64 * 1024)
                body.byteStream().use { ins ->
                    while (true) {
                        val n = ins.read(buf); if (n < 0) break
                        currentCoroutineContext().ensureActive()
                        o.write(buf, 0, n); written += n
                        val now = System.currentTimeMillis()
                        if (now - lastTick > 250) { lastTick = now; update(id) { it.copy(bytes = written, progress = if (total > 0) written.toFloat() / total else -1f) } }
                    }
                }
            }
            return written
        }
    }

    private suspend fun hls(
        client: OkHttpClient, req: DownloadRequest, id: Long, create: (String, String) -> Pair<Uri, OutputStream>,
    ): Long {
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
        val (_, os) = create(if (fmp4) "video/mp4" else "video/mp2t", if (fmp4) "mp4" else "ts")
        val keys = ConcurrentHashMap<String, ByteArray>()
        var written = 0L
        os.use { o ->
            media.mapUrl?.let { val b = bytes(client, it, req.headers); o.write(b); written += b.size }
            var done = 0
            for (chunk in media.segments.chunked(4)) { // 4 segments in flight, written strictly in order
                val data = coroutineScope {
                    chunk.map { seg ->
                        async {
                            var attempt = 0
                            while (true) {
                                try {
                                    val raw = bytes(client, seg.url, req.headers)
                                    val k = seg.key
                                    if (k?.uri == null) return@async raw
                                    val key = keys.getOrPut(k.uri) { bytes(client, k.uri, req.headers) }
                                    val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
                                    c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(HlsParser.ivFor(seg)))
                                    return@async c.doFinal(raw)
                                } catch (e: CancellationException) { throw e
                                } catch (e: Exception) { if (++attempt >= 3) throw e }
                            }
                            @Suppress("UNREACHABLE_CODE") ByteArray(0)
                        }
                    }.awaitAll()
                }
                data.forEach { o.write(it); written += it.size }
                done += chunk.size
                update(id) { it.copy(bytes = written, progress = done.toFloat() / media.segments.size) }
            }
        }
        return written
    }

    private fun sanitize(n: String) = n.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim().ifEmpty { "video" }.take(120)
}
