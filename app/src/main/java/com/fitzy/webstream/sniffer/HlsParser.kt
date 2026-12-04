package com.fitzy.webstream.sniffer

import java.net.URI

class HlsKey(val method: String, val uri: String?, val iv: ByteArray?)
data class HlsSegment(val url: String, val durationSec: Double, val seq: Long, val key: HlsKey?)
data class HlsMedia(val segments: List<HlsSegment>, val mapUrl: String?, val ended: Boolean)

data class HlsVariant(val url: String, val bandwidth: Long, val width: Int, val height: Int)

/** Minimal HLS playlist parsing for size estimates and variant picking (2f). */
object HlsParser {
    private val BW = Regex("""(?<![A-Z-])BANDWIDTH=(\d+)""")
    private val RES = Regex("""RESOLUTION=(\d+)x(\d+)""")
    private val INF = Regex("""#EXTINF:([0-9.]+)""")

    fun isMaster(text: String) = text.contains("#EXT-X-STREAM-INF")

    fun parseMaster(text: String, baseUrl: String): List<HlsVariant> {
        val out = ArrayList<HlsVariant>()
        val lines = text.lines()
        for (i in lines.indices) {
            val l = lines[i].trim()
            if (!l.startsWith("#EXT-X-STREAM-INF")) continue
            val uri = lines.drop(i + 1).map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: continue
            val bw = BW.find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val res = RES.find(l)
            val abs = try { URI(baseUrl).resolve(uri).toString() } catch (_: Exception) { uri }
            out += HlsVariant(abs, bw, res?.groupValues?.get(1)?.toInt() ?: 0, res?.groupValues?.get(2)?.toInt() ?: 0)
        }
        return out.sortedByDescending { it.bandwidth }
    }

    fun mediaDurationSec(text: String): Double = INF.findAll(text).sumOf { it.groupValues[1].toDouble() }

    fun estimateBytes(bandwidthBitsPerSec: Long, durationSec: Double): Long = (bandwidthBitsPerSec / 8.0 * durationSec).toLong()

    private val ATTR = Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""")

    private fun attrs(line: String): Map<String, String> =
        ATTR.findAll(line.substringAfter(':')).associate { it.groupValues[1] to it.groupValues[2].trim('"') }

    private fun resolve(base: String, uri: String) = try { URI(base).resolve(uri).toString() } catch (_: Exception) { uri }

    fun parseMedia(text: String, base: String): HlsMedia {
        var seq = 0L; var key: HlsKey? = null; var dur = 0.0; var map: String? = null; var ended = false
        val segs = ArrayList<HlsSegment>()
        for (raw in text.lines()) {
            val l = raw.trim()
            when {
                l.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> seq = l.substringAfter(':').trim().toLongOrNull() ?: 0L
                l.startsWith("#EXT-X-KEY:") -> {
                    val a = attrs(l); val m = a["METHOD"] ?: "NONE"
                    key = if (m == "NONE") null else HlsKey(m, a["URI"]?.let { resolve(base, it) }, a["IV"]?.let(::hexBytes))
                }
                l.startsWith("#EXT-X-MAP:") -> if (map == null) map = attrs(l)["URI"]?.let { resolve(base, it) }
                l.startsWith("#EXTINF:") -> dur = INF.find(l)?.groupValues?.get(1)?.toDouble() ?: 0.0
                l.startsWith("#EXT-X-ENDLIST") -> ended = true
                l.isNotEmpty() && !l.startsWith("#") -> { segs += HlsSegment(resolve(base, l), dur, seq++, key); dur = 0.0 }
            }
        }
        return HlsMedia(segs, map, ended)
    }

    /** AES-128 IV: explicit 0x... attribute, else the segment sequence number as 16 big-endian bytes. */
    fun ivFor(seg: HlsSegment): ByteArray = seg.key?.iv ?: ByteArray(16).also { b ->
        var v = seg.seq; for (i in 15 downTo 8) { b[i] = (v and 0xff).toByte(); v = v shr 8 }
    }

    private fun hexBytes(s: String): ByteArray {
        val h = s.removePrefix("0x").removePrefix("0X").padStart(32, '0')
        return ByteArray(16) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    /** Rewrites every URI in a playlist through [mapper] (used by the cast relay). */
    fun rewrite(text: String, base: String, mapper: (String) -> String): String = text.lines().joinToString("\n") { l ->
        val t = l.trim()
        when {
            t.isEmpty() -> l
            t.startsWith("#") -> Regex("""URI="([^"]*)"""").replace(l) { m -> "URI=\"" + mapper(resolve(base, m.groupValues[1])) + "\"" }
            else -> mapper(resolve(base, t))
        }
    }
}
