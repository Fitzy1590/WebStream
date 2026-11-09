package com.fitzy.webstream.sniffer

import java.net.URI

/** Thread-safe, deduped, ranked list of sniffed videos (2e). */
class CandidateRegistry(private val onChange: (List<VideoCandidate>) -> Unit = {}) {
    private val map = LinkedHashMap<String, VideoCandidate>()
    private val sizes = HashMap<String, Pair<Long, Boolean>>() // survives clear(): re-visits keep sizes

    /** @return true if newly added. */
    @Synchronized
    fun add(c: VideoCandidate): Boolean {
        val key = normalize(c.url)
        val old = map[key]
        if (old != null) {
            if (c.headers.size > old.headers.size) map[key] = c // keep richer headers
            return false
        }
        map[key] = sizes[key]?.let { c.copy(sizeBytes = it.first, sizeEstimated = it.second) } ?: c
        onChange(snapshot())
        return true
    }

    @Synchronized
    fun update(url: String, size: Long, estimated: Boolean) {
        val key = normalize(url)
        sizes[key] = size to estimated
        map[key]?.let { map[key] = it.copy(sizeBytes = size, sizeEstimated = estimated); onChange(snapshot()) }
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
