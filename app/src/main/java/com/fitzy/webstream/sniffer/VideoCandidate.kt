package com.fitzy.webstream.sniffer

enum class VideoType(val rank: Int, val mime: String) {
    HLS(5, "application/x-mpegURL"),
    DASH(5, "application/dash+xml"),
    MP4(3, "video/mp4"),
    WEBM(3, "video/webm"),
    MKV(2, "video/x-matroska"),
    BLOB(0, "video/*"),
}

data class VideoCandidate(
    val url: String,
    val type: VideoType,
    val pageUrl: String? = null,
    /** Headers to forward to the player (Referer, User-Agent, Cookie, Origin, Authorization). */
    val headers: Map<String, String> = emptyMap(),
    val foundAtMs: Long = System.currentTimeMillis(),
    /** Content size in bytes; for HLS an estimate (bandwidth x duration). */
    val sizeBytes: Long? = null,
    val sizeEstimated: Boolean = false,
)
