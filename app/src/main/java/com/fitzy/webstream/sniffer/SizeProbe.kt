package com.fitzy.webstream.sniffer

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Resolves a candidate's size: Content-Length for files, bandwidth x duration for HLS. Blocking; call off-main. */
class SizeProbe(client: OkHttpClient) {
    private val http = client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()

    /** @return (bytes, isEstimate) or null if unknown. */
    fun probe(c: VideoCandidate): Pair<Long, Boolean>? = try {
        when (c.type) {
            VideoType.MP4, VideoType.WEBM, VideoType.MKV -> contentLength(c)?.let { it to false }
            VideoType.HLS -> hlsEstimate(c)?.let { it to true }
            else -> null
        }
    } catch (_: Exception) { null }

    private fun req(c: VideoCandidate, url: String = c.url) =
        Request.Builder().url(url).apply { c.headers.forEach { (k, v) -> header(k, v) } }

    private fun contentLength(c: VideoCandidate): Long? {
        http.newCall(req(c).head().build()).execute().use { r ->
            if (r.isSuccessful) r.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }?.let { return it }
        }
        http.newCall(req(c).header("Range", "bytes=0-0").build()).execute().use { r ->
            return r.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
        }
    }

    private fun text(c: VideoCandidate, url: String): String? =
        http.newCall(req(c, url).build()).execute().use { r -> if (r.isSuccessful) r.peekBody(2_000_000).string() else null }

    private fun hlsEstimate(c: VideoCandidate): Long? {
        val top = text(c, c.url) ?: return null
        if (!HlsParser.isMaster(top)) return null // media playlist without bandwidth info
        val best = HlsParser.parseMaster(top, c.url).firstOrNull() ?: return null
        val media = text(c, best.url) ?: return null
        val dur = HlsParser.mediaDurationSec(media)
        return if (dur > 0 && best.bandwidth > 0) HlsParser.estimateBytes(best.bandwidth, dur) else null
    }
}
