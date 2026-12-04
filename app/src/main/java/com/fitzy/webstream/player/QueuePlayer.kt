package com.fitzy.webstream.player

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource

/**
 * Plays a [PlayQueue] on one ExoPlayer, feeding it a sliding window of [QueueWindow.LOOKAHEAD] items so the next video
 * is already buffering when the current one ends (instant auto-advance) without preparing the whole playlist.
 * Indices exposed here are positions in the full queue, not in the player's window.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class QueuePlayer(
    val exo: ExoPlayer,
    val queue: PlayQueue,
    private val sourceFor: (QueueItem) -> MediaSource,
) {
    private var windowStart = 0

    val total: Int get() = queue.items.size
    /** Position of the current video in the full queue. */
    val index: Int get() = windowStart + exo.currentMediaItemIndex.coerceAtLeast(0)
    val hasNext: Boolean get() = index < total - 1
    val hasPrevious: Boolean get() = index > 0

    fun start() = loadWindow(queue.startIndex)

    private fun loadWindow(from: Int) {
        val r = QueueWindow.initial(from, total)
        windowStart = r.first
        exo.setMediaSources(r.map { sourceFor(queue.items[it]) }, 0, C.TIME_UNSET)
        exo.prepare()
        exo.play()
    }

    /** Switch to queue position [g]: a seek if it is already queued in the player, otherwise rebuild the window there. */
    fun jumpTo(g: Int) {
        val target = g.coerceIn(0, total - 1)
        val local = target - windowStart
        if (local in 0 until exo.mediaItemCount) {
            exo.seekTo(local, 0)
            if (exo.playbackState == Player.STATE_IDLE) exo.prepare() // recover after an error
            exo.play()
        } else loadWindow(target)
        topUp()
    }

    fun next() { if (hasNext) jumpTo(index + 1) }

    /** Like most players: restart the current video if it is past 3 s, otherwise go to the previous one. */
    fun previous() {
        if (exo.currentPosition > 3_000 || !hasPrevious) exo.seekTo(0) else jumpTo(index - 1)
    }

    /** Keep the window topped up ahead of the playhead and drop played items behind it. Call after every item change. */
    fun topUp() {
        QueueWindow.append(windowStart, exo.mediaItemCount, exo.currentMediaItemIndex, total)?.let { r ->
            exo.addMediaSources(r.map { sourceFor(queue.items[it]) })
        }
        val trim = QueueWindow.trim(exo.currentMediaItemIndex)
        if (trim > 0) { exo.removeMediaItems(0, trim); windowStart += trim }
    }
}
