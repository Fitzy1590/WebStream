package com.fitzy.webstream.sniffer

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class ProbeResult(val size: Long?, val estimated: Boolean, val durationSec: Double?)

/** Resolves a candidate's size: Content-Length for files, bandwidth x duration for HLS. Blocking; call off-main. */
class SizeProbe(client: OkHttpClient) {
    private val http = client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()

    fun probe(c: VideoCandidate): ProbeResult? = try {
        when (c.type) {
            VideoType.MP4, VideoType.WEBM, VideoType.MKV -> contentLength(c)?.let { ProbeResult(it, false, null) }
            VideoType.HLS -> hls(c)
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

    private fun hls(c: VideoCandidate): ProbeResult? {
        val top = text(c, c.url) ?: return null
        if (!HlsParser.isMaster(top)) {
            val d = HlsParser.mediaDurationSec(top)
            return if (d > 0) ProbeResult(null, true, d) else null
        }
        val best = HlsParser.parseMaster(top, c.url).firstOrNull() ?: return null
        val dur = HlsParser.mediaDurationSec(text(c, best.url) ?: return null)
        if (dur <= 0) return null
        val size = if (best.bandwidth > 0) HlsParser.estimateBytes(best.bandwidth, dur) else null
        return ProbeResult(size, true, dur)
    }
}
