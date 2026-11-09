package com.fitzy.webstream.sniffer

import java.net.URI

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
}
