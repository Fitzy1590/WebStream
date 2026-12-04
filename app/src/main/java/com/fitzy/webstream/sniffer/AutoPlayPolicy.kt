package com.fitzy.webstream.sniffer

import java.net.URI

sealed interface AutoPlayDecision {
    data class Play(val candidate: VideoCandidate) : AutoPlayDecision
    /** Ambiguous: let the user pick. */
    data class Choose(val options: List<VideoCandidate>) : AutoPlayDecision
    data object None : AutoPlayDecision
}

/** Picks the "real" video among sniffed candidates: not an ad, not a tiny file, clear winner by size/duration. */
object AutoPlayPolicy {
    private const val CLEAR_WIN_RATIO = 2.0

    fun qualifies(c: VideoCandidate) = c.type != VideoType.BLOB && !c.likelyAd

    /** Bigger = more likely the main video. Duration-only HLS is scaled to roughly 800 kbps of bytes. */
    fun score(c: VideoCandidate): Double = when {
        c.sizeBytes != null -> c.sizeBytes.toDouble()
        c.durationSec != null -> c.durationSec * 100_000.0
        c.type == VideoType.HLS || c.type == VideoType.DASH -> 1_000_000.0
        else -> 0.0
    }

    fun decide(candidates: List<VideoCandidate>): AutoPlayDecision {
        val q = collapseSameStream(candidates.filter(::qualifies)).sortedByDescending(::score)
        if (q.isEmpty()) return AutoPlayDecision.None
        val top = q[0]
        if (q.size == 1) {
            // A lone progressive file of unknown size is unverified; ask instead of guessing.
            return if (top.sizeBytes == null && top.type != VideoType.HLS && top.type != VideoType.DASH) AutoPlayDecision.Choose(q) else AutoPlayDecision.Play(top)
        }
        val second = score(q[1])
        return if (second > 0 && score(top) >= CLEAR_WIN_RATIO * second) AutoPlayDecision.Play(top) else AutoPlayDecision.Choose(q.take(5))
    }

    /** Master + variant playlists of one stream share host and duration: keep only the best-scored one. */
    private fun collapseSameStream(list: List<VideoCandidate>): List<VideoCandidate> {
        val out = ArrayList<VideoCandidate>()
        val seen = HashMap<String, Int>()
        for (c in list) {
            val d = c.durationSec
            if (d == null || (c.type != VideoType.HLS && c.type != VideoType.DASH)) { out += c; continue }
            val key = "${host(c.url)}|${Math.round(d)}"
            val i = seen[key]
            if (i == null) { seen[key] = out.size; out += c } else if (score(c) > score(out[i])) out[i] = c
        }
        return out
    }

    private fun host(url: String) = try { URI(url).host.orEmpty() } catch (_: Exception) { "" }
}
