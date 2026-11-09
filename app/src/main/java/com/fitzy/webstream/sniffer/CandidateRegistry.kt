package com.fitzy.webstream.sniffer

import java.net.URI

/** Thread-safe, deduped, ranked list of sniffed videos (2e). */
class CandidateRegistry(private val onChange: (List<VideoCandidate>) -> Unit = {}) {
    private val map = LinkedHashMap<String, VideoCandidate>()
    private class Info(val size: Long?, val estimated: Boolean, val duration: Double?)
    private val infos = HashMap<String, Info>() // survives clear(): re-visits keep sizes

    /** @return true if newly added. */
    @Synchronized
    fun add(c: VideoCandidate): Boolean {
        val key = normalize(c.url)
        val old = map[key]
        if (old != null) {
            if (c.headers.size > old.headers.size) map[key] = c // keep richer headers
            return false
        }
        map[key] = infos[key]?.let { c.copy(sizeBytes = it.size, sizeEstimated = it.estimated, durationSec = it.duration) } ?: c
        onChange(snapshot())
        return true
    }

    @Synchronized
    fun update(url: String, size: Long? = null, estimated: Boolean = false, durationSec: Double? = null) {
        val key = normalize(url)
        infos[key] = Info(size, estimated, durationSec)
        map[key]?.let { map[key] = it.copy(sizeBytes = size, sizeEstimated = estimated, durationSec = durationSec); onChange(snapshot()) }
    }

    @Synchronized fun clear() { map.clear(); onChange(emptyList()) }

    @Synchronized fun snapshot(): List<VideoCandidate> =
        map.values.sortedWith(
            compareByDescending<VideoCandidate> { it.sizeBytes ?: -1L } // largest first
                .thenByDescending { it.type.rank }.thenByDescending { it.foundAtMs }
        )

    val size: Int get() = synchronized(this) { map.size }

    companion object {
        private val VOLATILE = setOf("token", "expires", "expire", "e", "sig", "signature", "st", "hdnts", "policy", "key-pair-id", "t", "ts", "_")

        fun normalize(url: String): String {
            val u = try { URI(url) } catch (_: Exception) { return url }
            val q = u.rawQuery?.split('&')
                ?.filter { it.isNotEmpty() && it.substringBefore('=').lowercase() !in VOLATILE && !it.lowercase().startsWith("x-amz-") }
                ?.sorted()?.joinToString("&")
            return "${u.host?.lowercase()}${u.rawPath}" + if (q.isNullOrEmpty()) "" else "?$q"
        }
    }
}
