package com.fitzy.webstream.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.fitzy.webstream.network.HttpClients
import com.fitzy.webstream.sniffer.VideoType

object PlayerFactory {
    /** Builds the player for [queue] and starts it. A single video is just a queue of one. */
    @androidx.annotation.OptIn(UnstableApi::class)
    fun create(context: Context, queue: PlayQueue): QueuePlayer {
        val renderers = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        val load = DefaultLoadControl.Builder()
            // Start after 1 s buffered (also the threshold after a seek); resume after a stall at 2.5 s.
            .setBufferDurationsMs(50_000, 120_000, 1_000, 2_500)
            .setBackBuffer(60_000, true) // keep 60s behind playhead for instant rewinds
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val exo = ExoPlayer.Builder(context, renderers)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setLoadControl(load)
            .build()
            .apply {
                setSeekParameters(SeekParameters.CLOSEST_SYNC) // snap to keyframes: much faster seeks
                // Always pick the highest supported quality instead of ramping up from the lowest.
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setForceHighestSupportedBitrate(true)
                    .build()
            }
        return QueuePlayer(exo, queue) { mediaSource(context, it) }.also { it.start() }
    }

    /** One source per video so each keeps its own captured headers (Referer, UA, ...). */
    @androidx.annotation.OptIn(UnstableApi::class)
    private fun mediaSource(context: Context, q: QueueItem): MediaSource {
        val c = q.candidate
        val upstream = OkHttpDataSource.Factory(HttpClients.base).setDefaultRequestProperties(c.headers)
        val dataSource = CacheDataSource.Factory()
            .setCache(PlayerCache.get(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val item = MediaItem.Builder().setUri(c.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(q.title).build())
            .apply { if (c.type == VideoType.HLS || c.type == VideoType.DASH) setMimeType(c.type.mime) }
            .build()
        return DefaultMediaSourceFactory(context).setDataSourceFactory(dataSource)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6)) // ride out flaky proxies/CDNs
            .createMediaSource(item)
    }
}
