package com.fitzy.webstream.network

import android.content.Context
import androidx.mediarouter.media.MediaRouter
import com.fitzy.webstream.sniffer.VideoCandidate
import com.fitzy.webstream.sniffer.VideoType
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

data class CastDevice(val id: String, val name: String)

sealed interface CastState {
    data object Unavailable : CastState
    data object Idle : CastState
    data class Connecting(val name: String) : CastState
    data class Connected(val name: String) : CastState
    data class Error(val message: String) : CastState
}

/** Chromecast / Android TV casting via the Cast SDK with a custom device picker. Call from the main thread. */
class CastController(private val ctx: Context, clientProvider: () -> OkHttpClient) {
    private val castContext: CastContext? = try { CastContext.getSharedInstance(ctx) } catch (_: Throwable) { null }
    private val router: MediaRouter? = if (castContext != null) MediaRouter.getInstance(ctx) else null
    private val selector get() = castContext?.mergedSelector
    private val relay = CastRelay(clientProvider)

    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices
    private val _state = MutableStateFlow<CastState>(if (castContext == null) CastState.Unavailable else CastState.Idle)
    val state: StateFlow<CastState> = _state

    private var pendingLoad: ((CastSession) -> Unit)? = null
    private var discovering = false

    private val routeCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(r: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        override fun onRouteRemoved(r: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        override fun onRouteChanged(r: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
    }

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(s: CastSession, id: String) { _state.value = CastState.Connected(s.castDevice?.friendlyName ?: "TV"); pendingLoad?.invoke(s); pendingLoad = null }
        override fun onSessionResumed(s: CastSession, wasSuspended: Boolean) { _state.value = CastState.Connected(s.castDevice?.friendlyName ?: "TV") }
        override fun onSessionEnded(s: CastSession, error: Int) { _state.value = CastState.Idle; relay.stop() }
        override fun onSessionStartFailed(s: CastSession, error: Int) { _state.value = CastState.Error("Could not connect (code $error)"); pendingLoad = null }
        override fun onSessionResumeFailed(s: CastSession, error: Int) { _state.value = CastState.Idle }
        override fun onSessionStarting(s: CastSession) {}
        override fun onSessionResuming(s: CastSession, id: String) {}
        override fun onSessionEnding(s: CastSession) {}
        override fun onSessionSuspended(s: CastSession, reason: Int) {}
    }

    init {
        castContext?.sessionManager?.addSessionManagerListener(sessionListener, CastSession::class.java)
        castContext?.sessionManager?.currentCastSession?.takeIf { it.isConnected }?.let { _state.value = CastState.Connected(it.castDevice?.friendlyName ?: "TV") }
    }

    fun startDiscovery() {
        val r = router ?: return; val sel = selector ?: return
        if (discovering) return
        discovering = true
        r.addCallback(sel, routeCallback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        refresh()
    }

    fun stopDiscovery() { if (discovering) { router?.removeCallback(routeCallback); discovering = false } }

    private fun refresh() {
        val r = router ?: return; val sel = selector ?: return
        _devices.value = r.routes.filter { it.isEnabled && it.matchesSelector(sel) }.map { CastDevice(it.id, it.name) }
    }

    /** Select [deviceId] (if not already connected) and load [c]. */
    fun cast(deviceId: String?, c: VideoCandidate, title: String) {
        val cc = castContext ?: return
        val url = try { castUrl(c) } catch (e: Exception) { _state.value = CastState.Error(e.message ?: "Relay failed"); return }
        val mime = if (c.type == VideoType.HLS) "application/x-mpegURL" else if (c.type == VideoType.DASH) "application/dash+xml" else c.type.mime
        val load: (CastSession) -> Unit = { s ->
            val rmc = s.remoteMediaClient
            if (rmc != null) {
                val md = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply { putString(MediaMetadata.KEY_TITLE, title) }
                val info = MediaInfo.Builder(url).setStreamType(MediaInfo.STREAM_TYPE_BUFFERED).setContentType(mime).setMetadata(md).build()
                rmc.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build())
            }
        }
        val current = cc.sessionManager.currentCastSession
        if (current != null && current.isConnected && deviceId == null) { load(current); return }
        val route = router?.routes?.firstOrNull { it.id == deviceId } ?: run { _state.value = CastState.Error("Device not found"); return }
        _state.value = CastState.Connecting(route.name)
        pendingLoad = load
        router?.selectRoute(route)
    }

    /** DASH goes direct (no manifest rewriting); everything else is relayed with captured headers and the active proxy. */
    private fun castUrl(c: VideoCandidate): String {
        if (c.type == VideoType.DASH) return c.url
        val ip = CastRelay.localIp() ?: error("Connect to the same Wi-Fi as your TV")
        relay.start()
        return relay.urlFor(c.url, c.headers, ip, "video")
    }

    private val rmc get() = castContext?.sessionManager?.currentCastSession?.remoteMediaClient
    fun togglePlay() { rmc?.togglePlayback() }
    fun seekBy(sec: Int) { rmc?.let { it.seek(MediaSeekOptions.Builder().setPosition((it.approximateStreamPosition + sec * 1000L).coerceAtLeast(0)).build()) } }
    fun disconnect() { castContext?.sessionManager?.endCurrentSession(true) }
    fun clearError() { if (_state.value is CastState.Error) _state.value = CastState.Idle }
}
