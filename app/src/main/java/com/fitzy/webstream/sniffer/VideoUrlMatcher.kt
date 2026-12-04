package com.fitzy.webstream.sniffer

/** Classifies URLs/MIME types as video candidates. Pure Kotlin, no Android deps. */
object VideoUrlMatcher {
    private val EXT = mapOf(
        "m3u8" to VideoType.HLS,
        "mpd" to VideoType.DASH,
        "mp4" to VideoType.MP4,
        "m4v" to VideoType.MP4,
        "mov" to VideoType.MP4,
        "webm" to VideoType.WEBM,
        "mkv" to VideoType.MKV,
    )
    private val SEGMENT_HINT = Regex("""(^|[/_.-])(seg(ment)?[-_]?\d+|chunk[-_]?\d+|init)\.(mp4|m4s)(\?|$)""", RegexOption.IGNORE_CASE)
    private val HLS_QUERY = Regex("""[?&]format=m3u8|/playlist\.m3u8|/manifest\.m3u8""", RegexOption.IGNORE_CASE)

    fun classify(url: String, mime: String? = null): VideoType? {
        if (url.startsWith("blob:", ignoreCase = true)) return VideoType.BLOB
        if (!url.startsWith("http", ignoreCase = true)) return null
        classifyMime(mime)?.let { return it }
        val path = url.substringBefore('#').substringBefore('?').lowercase()
        val ext = path.substringAfterLast('.', "")
        if (ext == "ts" || ext == "m4s" || ext == "aac") return null
        if (SEGMENT_HINT.containsMatchIn(url)) return null
        EXT[ext]?.let { return it }
        return if (HLS_QUERY.containsMatchIn(url)) VideoType.HLS else null
    }

    fun classifyMime(mime: String?): VideoType? {
        val m = mime?.substringBefore(';')?.trim()?.lowercase() ?: return null
        return when {
            m == "application/vnd.apple.mpegurl" || m == "application/x-mpegurl" || m == "audio/mpegurl" -> VideoType.HLS
            m == "application/dash+xml" -> VideoType.DASH
            m == "video/mp4" -> VideoType.MP4
            m == "video/webm" -> VideoType.WEBM
            m == "video/x-matroska" -> VideoType.MKV
            else -> null
        }
    }
}
