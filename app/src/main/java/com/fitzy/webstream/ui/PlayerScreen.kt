package com.fitzy.webstream.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.fitzy.webstream.data.SettingsStore
import com.fitzy.webstream.player.PlayerFactory
import com.fitzy.webstream.proxy.ProxyNode
import com.fitzy.webstream.sniffer.VideoCandidate
import kotlin.math.abs

private const val CHAIN_MS = 700L
private const val DP_PER_SECOND = 12f // short swipe seek: 12dp of horizontal drag = 1s

@androidx.annotation.OptIn(UnstableApi::class)
@SuppressLint("ClickableViewAccessibility")
@Composable
fun PlayerScreen(candidate: VideoCandidate, proxy: ProxyNode?, onClose: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    val player = remember(candidate, proxy) { PlayerFactory.create(context, candidate, proxy) }
    var error by remember(player) { mutableStateOf<String?>(null) }
    var seekBack by remember { mutableIntStateOf(settings.seekBackSec) }
    var seekFwd by remember { mutableIntStateOf(settings.seekFwdSec) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackToken by remember { mutableIntStateOf(0) }
    var showSeekDialog by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var tracks by remember(player) { mutableStateOf(Tracks.EMPTY) }
    val backNow by rememberUpdatedState(seekBack)
    val fwdNow by rememberUpdatedState(seekFwd)

    DisposableEffect(player) {
        val handler = Handler(Looper.getMainLooper())
        var retries = 0
        val l = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) { tracks = t }
            override fun onPlayerError(e: PlaybackException) {
                when {
                    e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> { player.seekToDefaultPosition(); player.prepare() }
                    // Network hiccup (proxy/CDN): retry a few times with backoff before surfacing the error.
                    e.errorCode in 2000..2999 && retries < 3 -> { retries++; handler.postDelayed({ player.prepare() }, 1500L * retries) }
                    else -> error = "${e.errorCodeName}: ${e.cause?.message ?: e.message}"
                }
            }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) { retries = 0; error = null } }
        }
        player.addListener(l)
        onDispose { handler.removeCallbacksAndMessages(null); player.removeListener(l); player.release() }
    }
    LaunchedEffect(feedbackToken) { kotlinx.coroutines.delay(800); feedback = null }
    BackHandler(onBack = onClose)

    fun seekBy(sec: Long) {
        val dur = player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        player.seekTo((player.currentPosition + sec * 1000).coerceIn(0, dur))
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    val density = ctx.resources.displayMetrics.density
                    var lastChainAt = 0L
                    var chainSide = 0
                    var chainTotal = 0
                    var dragPx = 0f
                    var dragging = false

                    fun chainSeek(side: Int) { // side: -1 back, +1 forward; YouTube-style accumulating taps
                        val now = System.currentTimeMillis()
                        if (now - lastChainAt > CHAIN_MS || side != chainSide) { chainTotal = 0; chainSide = side }
                        lastChainAt = now
                        val step = if (side < 0) backNow else fwdNow
                        chainTotal += step
                        seekBy(if (side < 0) -step.toLong() else step.toLong())
                        feedback = if (side < 0) "« ${chainTotal}s" else "${chainTotal}s »"
                        feedbackToken++
                    }

                    val gd = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
                        override fun onDown(e: MotionEvent) = true
                        override fun onDoubleTap(e: MotionEvent): Boolean { chainSeek(if (e.x < width / 2f) -1 else 1); return true }
                        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                            if (System.currentTimeMillis() - lastChainAt < CHAIN_MS) chainSeek(if (e.x < width / 2f) -1 else 1)
                            else if (isControllerFullyVisible) hideController() else showController()
                            return true
                        }
                        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                            if (!dragging && abs(dx) <= abs(dy)) return false
                            dragging = true
                            dragPx -= dx
                            val s = (dragPx / density / DP_PER_SECOND).toInt()
                            feedback = (if (s >= 0) "+" else "") + "${s}s"; feedbackToken++
                            return true
                        }
                    })
                    setOnTouchListener { _, ev ->
                        val handled = gd.onTouchEvent(ev)
                        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                            if (dragging) seekBy((dragPx / density / DP_PER_SECOND).toLong())
                            dragging = false; dragPx = 0f
                        }
                        handled
                    }
                }
            },
        )
        Row(Modifier.safeDrawingPadding().fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            TextButton(onClick = onClose) { Text("✕ Close", color = Color.White) }
            Row {
                TextButton(onClick = { showOptions = true }) { Text("⚙ Quality", color = Color.White) }
                TextButton(onClick = { showSeekDialog = true }) { Text("⏩ ${seekBack}s/${seekFwd}s", color = Color.White) }
            }
        }
        feedback?.let {
            Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center).background(Color(0x99000000)).padding(horizontal = 16.dp, vertical = 8.dp))
        }
        error?.let {
            Text(it, color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp).background(Color(0xAA000000)).padding(12.dp))
        }
    }

    if (showOptions) PlayerOptionsDialog(player, tracks) { showOptions = false }
    if (showSeekDialog) SeekDialog(seekBack, seekFwd, onDismiss = { showSeekDialog = false }) { b, f ->
        seekBack = b; seekFwd = f; settings.seekBackSec = b; settings.seekFwdSec = f; showSeekDialog = false
    }
}

@Composable
private fun SeekDialog(back: Int, fwd: Int, onDismiss: () -> Unit, onSave: (Int, Int) -> Unit) {
    var b by remember { mutableStateOf(back.toString()) }
    var f by remember { mutableStateOf(fwd.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Double-tap seek (seconds)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(b, { b = it.filter(Char::isDigit) }, label = { Text("Left (back)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(f, { f = it.filter(Char::isDigit) }, label = { Text("Right (forward)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 15, 30, 60).forEach { n -> AssistChip(onClick = { b = n.toString(); f = n.toString() }, label = { Text("${n}s") }) }
                }
                Text("Swipe horizontally on the video for short seeks (about 1s per 12dp).", style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(b.toIntOrNull() ?: back, f.toIntOrNull() ?: fwd) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PlayerOptionsDialog(player: androidx.media3.exoplayer.ExoPlayer, tracks: Tracks, onDismiss: () -> Unit) {
    val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
    val options = buildList {
        groups.forEach { g ->
            for (i in 0 until g.length) if (g.isTrackSupported(i)) {
                val f = g.getTrackFormat(i)
                add(Triple("${f.height}p · ${f.bitrate / 1000} kbps", g.mediaTrackGroup, i))
            }
        }
    }.sortedByDescending { it.first.substringBefore('p').toIntOrNull() ?: 0 }
    var speed by remember { mutableStateOf(player.playbackParameters.speed) }

    fun params() = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playback options") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text("Quality", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
                TextButton(onClick = { player.trackSelectionParameters = params().setForceHighestSupportedBitrate(true).build(); onDismiss() }) { Text("Highest (default)") }
                TextButton(onClick = { player.trackSelectionParameters = params().setForceHighestSupportedBitrate(false).build(); onDismiss() }) { Text("Auto (adaptive)") }
                options.forEach { (label, group, idx) ->
                    TextButton(onClick = {
                        player.trackSelectionParameters = params().setForceHighestSupportedBitrate(false)
                            .setOverrideForType(TrackSelectionOverride(group, idx)).build()
                        onDismiss()
                    }) { Text(label) }
                }
                Text("Speed", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())) {
                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                        androidx.compose.material3.FilterChip(selected = speed == s, onClick = { speed = s; player.setPlaybackSpeed(s) }, label = { Text("${s}x") })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
