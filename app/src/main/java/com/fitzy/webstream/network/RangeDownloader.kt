package com.fitzy.webstream.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicInteger

/**
 * Multi-connection segmented downloader (aria2-style): the file is cut into chunks, N workers pull chunks from a shared
 * queue and write them at their offsets. Fast workers take more chunks, failed chunks retry independently.
 */
class RangeDownloader(private val client: OkHttpClient, private val chunkBytes: Long = 4L * 1024 * 1024) {
    /** [total] is -1 if unknown; [ranged] is true only if the server honours Range requests. */
    data class Probe(val total: Long, val ranged: Boolean)

    private fun request(url: String, headers: Map<String, String>) =
        Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }

    /** Blocking. @return null if the URL can't be fetched. */
    fun probe(url: String, headers: Map<String, String>): Probe? = try {
        client.newCall(request(url, headers).header("Range", "bytes=0-0").build()).execute().use { r ->
            when {
                r.code == 206 -> r.header("Content-Range")?.substringAfter('/')?.toLongOrNull()?.let { Probe(it, true) }
                r.isSuccessful -> Probe(r.body?.contentLength() ?: -1, false)
                else -> null
            }
        }
    } catch (_: Exception) { null }

    /** Downloads [total] bytes into [channel] with [threads] connections. [onBytes] gets deltas (negative on a retried chunk). */
    suspend fun download(
        url: String, headers: Map<String, String>, total: Long, threads: Int, channel: FileChannel, onBytes: (Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val count = ((total + chunkBytes - 1) / chunkBytes).toInt()
        val next = AtomicInteger(0)
        coroutineScope {
            repeat(threads.coerceIn(1, count.coerceAtLeast(1))) {
                launch {
                    while (true) {
                        val i = next.getAndIncrement()
                        if (i >= count) break
                        fetchChunk(url, headers, i, total, channel, onBytes)
                    }
                }
            }
        }
    }

    private suspend fun fetchChunk(url: String, headers: Map<String, String>, i: Int, total: Long, channel: FileChannel, onBytes: (Long) -> Unit) {
        val start = i * chunkBytes
        val end = minOf(total - 1, start + chunkBytes - 1)
        var attempt = 0
        while (true) {
            var got = 0L
            try {
                client.newCall(request(url, headers).header("Range", "bytes=$start-$end").build()).execute().use { r ->
                    if (r.code != 206) throw IOException("Server did not honour Range (HTTP ${r.code})")
                    var pos = start
                    val buf = ByteArray(64 * 1024)
                    r.body!!.byteStream().use { ins ->
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            currentCoroutineContext().ensureActive()
                            val bb = ByteBuffer.wrap(buf, 0, n)
                            while (bb.hasRemaining()) pos += channel.write(bb, pos)
                            got += n
                            onBytes(n.toLong())
                        }
                    }
                    if (pos != end + 1) throw IOException("Short read on chunk $i")
                }
                return
            } catch (e: CancellationException) { throw e
            } catch (e: IOException) {
                onBytes(-got)
                if (++attempt >= 4) throw e
                delay(500L * attempt)
            }
        }
    }
}
