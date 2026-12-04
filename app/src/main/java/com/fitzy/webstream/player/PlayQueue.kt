package com.fitzy.webstream.player

import com.fitzy.webstream.sniffer.CandidateRegistry
import com.fitzy.webstream.sniffer.VideoCandidate
import com.fitzy.webstream.sniffer.VideoType
import com.fitzy.webstream.sniffer.VideoUrlMatcher
import java.net.URI
import java.net.URLDecoder

/** One playable entry: the stream plus what to call it in lists. */
data class QueueItem(val candidate: VideoCandidate, val title: String, val source: String = "")

/** What the player is asked to play: one video, or a playlist starting at [start]. */
data class PlayQueue(val items: List<QueueItem>, val start: Int = 0) {
    val startIndex: Int get() = start.coerceIn(0, (items.size - 1).coerceAtLeast(0))
}

/**
 * Which part of a long queue is handed to ExoPlayer. ExoPlayer prepares every queued source up front (an HLS source
 * starts fetching its playlist immediately), so a 200-item playlist is fed in a few items at a time instead of all at once.
 */
object QueueWindow {
    const val LOOKAHEAD = 3
    const val KEEP_BEHIND = 2

    /** Global indices loaded when (re)starting the window at [from]. */
    fun initial(from: Int, total: Int): IntRange = from..minOf(total - 1, from + LOOKAHEAD - 1)

    /** Global indices to append now, or null while at least `LOOKAHEAD - 1` items are already queued after the current one. */
    fun append(windowStart: Int, loaded: Int, currentLocal: Int, total: Int): IntRange? {
        val next = windowStart + loaded
        if (next >= total) return null
        if (loaded - 1 - currentLocal >= LOOKAHEAD - 1) return null
        return next..minOf(total - 1, next + LOOKAHEAD - 1)
    }

    /** How many already-played items to drop from the front of the window. */
    fun trim(currentLocal: Int): Int = maxOf(0, currentLocal - KEEP_BEHIND)
}

private val GENERIC_NAMES = setOf(
    "master", "index", "playlist", "manifest", "video", "stream", "chunklist", "main", "file", "media", "hls", "dash", "movie", "play", "source",
)

private fun hostOf(url: String) = try { URI(url).host?.removePrefix("www.").orEmpty() } catch (_: Exception) { "" }

private fun fileStem(url: String): String {
    val path = try { URI(url).path.orEmpty() } catch (_: Exception) { url.substringBefore('?') }
    val raw = path.substringAfterLast('/').let { n -> try { URLDecoder.decode(n, "UTF-8") } catch (_: Exception) { n } }
    return raw.substringBeforeLast('.', raw).replace('_', ' ').replace('.', ' ').trim()
}

private fun looksLikeId(s: String) = !s.contains(' ') && ((s.length >= 20 && s.any(Char::isDigit)) || s.all(Char::isDigit))

/**
 * A readable title for a sniffed stream: its file name when that says something ("Show S01E03"), otherwise the page
 * title (HLS URLs are usually just `master.m3u8` or a hash), otherwise the host.
 */
fun deriveTitle(url: String, pageTitle: String): String {
    val stem = fileStem(url)
    val page = pageTitle.trim()
    return when {
        stem.length >= 3 && stem.lowercase() !in GENERIC_NAMES && !looksLikeId(stem) -> stem
        page.isNotEmpty() -> page
        else -> hostOf(url).ifEmpty { "Video" }
    }
}

fun VideoCandidate.toQueueItem(pageTitle: String) =
    QueueItem(this, deriveTitle(url, pageTitle), pageTitle.trim().ifEmpty { hostOf(url) })

private val SECRET_HEADERS = setOf("cookie", "authorization", "proxy-authorization")

/** Headers safe to write to disk: session cookies and credentials stay in memory only. */
fun persistableHeaders(h: Map<String, String>): Map<String, String> = h.filterKeys { it.lowercase() !in SECRET_HEADERS }

data class ParsedLinks(val videos: List<Pair<String, VideoType>>, val ignored: Int)

/** Splits pasted text on whitespace and keeps direct video links (deduped); everything else counts as ignored. */
fun parseVideoLinks(text: String): ParsedLinks {
    val seen = HashSet<String>()
    val out = ArrayList<Pair<String, VideoType>>()
    var ignored = 0
    for (tok in text.split(Regex("\\s+")).filter { it.isNotBlank() }) {
        val type = VideoUrlMatcher.classify(tok)
        when {
            type == null || type == VideoType.BLOB -> ignored++
            seen.add(CandidateRegistry.normalize(tok)) -> out += tok to type
        }
    }
    return ParsedLinks(out, ignored)
}
