package com.fitzy.webstream.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.fitzy.webstream.network.HttpClients
import com.fitzy.webstream.proxy.ProxyNode
import com.fitzy.webstream.sniffer.VideoCandidate
import com.fitzy.webstream.sniffer.VideoType

object PlayerFactory {
    @androidx.annotation.OptIn(UnstableApi::class)
    fun create(context: Context, c: VideoCandidate, proxy: ProxyNode?): ExoPlayer {
        val dataSource = OkHttpDataSource.Factory(HttpClients.build(proxy)).setDefaultRequestProperties(c.headers)
        val renderers = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(30_000, 90_000, 1_500, 4_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val item = MediaItem.Builder().setUri(c.url).apply {
            if (c.type == VideoType.HLS || c.type == VideoType.DASH) setMimeType(c.type.mime)
        }.build()
        return ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(dataSource))
            .setLoadControl(load)
            .build()
            .apply { setMediaItem(item); prepare(); playWhenReady = true }
    }
}
