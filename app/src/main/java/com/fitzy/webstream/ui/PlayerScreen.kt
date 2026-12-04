package com.fitzy.webstream.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AColor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.fitzy.webstream.data.SettingsStore
import com.fitzy.webstream.player.ControlsPolicy
import com.fitzy.webstream.player.PlayQueue
import com.fitzy.webstream.player.PlayerFactory
import com.fitzy.webstream.player.QueueItem
import com.fitzy.webstream.player.TapAction
import com.fitzy.webstream.player.TapTracker
import com.fitzy.webstream.player.Throttle
import com.fitzy.webstream.player.dragSeekTarget
import com.fitzy.webstream.player.formatTime

private const val SCRUB_INTERVAL_MS = 80L // live-scrub seek rate; each seek flushes the pipeline
private const val POLL_MS = 250L          // progress refresh, only while the controls are on screen

private val Scrim = Color(0xCC0F172A)

/**
 * Live scrubbing: pauses while the finger is down, seeks (throttled) to every position it passes so the frame
 * follows the finger, then restores play state on release. The player uses CLOSEST_SYNC so each seek is a
 * keyframe jump, and anything inside the buffer / back buffer / disk cache resolves without a network round-trip.
 */
private class Scrubber(private val player: Player) {
    var active by mutableStateOf(false)
        private set
    var target by mutableLongStateOf(0L)
        private set
    private var resume = false
    private val throttle = Throttle(SCRUB_INTERVAL_MS)

    fun begin() {
        if (active) return
        active = true
        resume = player.playWhenReady
        target = player.currentPosition
        player.pause()
    }

    fun move(ms: Long) {
        target = ms
        if (throttle.tryAcquire(SystemClock.elapsedRealtime())) player.seekTo(ms)
    }

    fun end(ms: Long) {
        if (!active) return
        target = ms
        player.seekTo(ms)
        if (resume) player.play()
        active = false
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Hides system bars (swipe from an edge to peek), extends into the notch, and holds the screen on while playing. */
@SuppressLint("WrongConstant") // restores the exact mode enableEdgeToEdge() set (varies by API level)
@Composable
private fun ImmersiveWhilePlaying(playing: Boolean) {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        if (window == null) return@DisposableEffect onDispose { }
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        val oldCutout = if (Build.VERSION.SDK_INT >= 28) window.attributes.layoutInDisplayCutoutMode else 0
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = oldCutout }
        }
    }
    DisposableEffect(view, playing) {
        view.keepScreenOn = playing
        onDispose { view.keepScreenOn = false }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@SuppressLint("ClickableViewAccessibility")
@Composable
fun PlayerScreen(queue: PlayQueue, onClose: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    val qp = remember(queue) { PlayerFactory.create(context, queue) }
    val exo = qp.exo
    val multi = queue.items.size > 1
    val scrubber = remember(exo) { Scrubber(exo) }
    val tracker = remember { TapTracker() }

    var error by remember(exo) { mutableStateOf<String?>(null) }
    var isPlaying by remember(exo) { mutableStateOf(false) }
    var buffering by remember(exo) { mutableStateOf(true) }
    var tracks by remember(exo) { mutableStateOf(Tracks.EMPTY) }
    var seekBack by remember { mutableIntStateOf(settings.seekBackSec) }
    var seekFwd by remember { mutableIntStateOf(settings.seekFwdSec) }
    var controlsVisible by remember { mutableStateOf(false) } // HUD stays hidden until the screen is pressed
    var interaction by remember { mutableIntStateOf(0) }      // bumped on every touch to restart the 3 s auto-hide
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackToken by remember { mutableIntStateOf(0) }
    var feedbackSide by remember { mutableIntStateOf(0) }     // -1 / +1: which screen edge the skip readout sits on
    var dragLabel by remember { mutableStateOf<String?>(null) }
    var showSeekDialog by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var index by remember(qp) { mutableIntStateOf(qp.index) }       // position in the full queue
    var autoNext by remember { mutableStateOf(settings.playlistAutoNext) }
    var nowPlaying by remember { mutableStateOf<String?>(null) }    // brief "3/12 · title" on every switch
    var nowPlayingToken by remember { mutableIntStateOf(0) }
    val backNow by rememberUpdatedState(seekBack)
    val fwdNow by rememberUpdatedState(seekFwd)

    DisposableEffect(exo) {
        val handler = Handler(Looper.getMainLooper())
        var retries = 0
        val l = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) { tracks = t }
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                retries = 0
                qp.topUp() // keep the next videos queued so auto-advance is instant
                index = qp.index
                if (multi) { nowPlaying = "${index + 1}/${qp.total} · ${queue.items[index].title}"; nowPlayingToken++ }
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // Autoplay off: the player pauses at the end of each video; bring the controls up so Next is in reach.
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) controlsVisible = true
            }
            override fun onPlayerError(e: PlaybackException) {
                when {
                    e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> { exo.seekToDefaultPosition(); exo.prepare() }
                    // Network hiccup (CDN/Wi-Fi): retry a few times with backoff before surfacing the error.
                    e.errorCode in 2000..2999 && retries < 3 -> { retries++; handler.postDelayed({ exo.prepare() }, 1500L * retries) }
                    // One dead link must not stop a playlist: say so and move on.
                    qp.hasNext -> {
                        nowPlaying = "Skipped (can't play): ${queue.items[qp.index].title}"; nowPlayingToken++
                        qp.next()
                    }
                    else -> error = "${e.errorCodeName}: ${e.cause?.message ?: e.message}"
                }
            }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) { retries = 0; error = null }
                if (state == Player.STATE_ENDED) controlsVisible = true
            }
        }
        exo.addListener(l)
        onDispose { handler.removeCallbacksAndMessages(null); exo.removeListener(l); exo.release() }
    }

    ImmersiveWhilePlaying(isPlaying)
    BackHandler(onBack = onClose)
    BackHandler(enabled = showQueue) { showQueue = false } // registered last, so it wins while the panel is open
    LaunchedEffect(feedbackToken) { kotlinx.coroutines.delay(800); feedback = null }
    LaunchedEffect(nowPlayingToken) { kotlinx.coroutines.delay(2_500); nowPlaying = null }
    LaunchedEffect(autoNext, multi) { exo.pauseAtEndOfMediaItems = multi && !autoNext }
    LaunchedEffect(error) { if (error != null) controlsVisible = true } // never strand the user without a Close button

    val dialogOpen = showOptions || showSeekDialog || showQueue
    LaunchedEffect(controlsVisible, isPlaying, scrubber.active, dialogOpen, error, interaction) {
        val d = ControlsPolicy.autoHideDelayMs(controlsVisible, isPlaying, scrubber.active || dialogOpen, error != null)
        if (d != null) { kotlinx.coroutines.delay(d); controlsVisible = false }
    }

    fun seekBy(sec: Long) {
        val dur = exo.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        exo.seekTo((exo.currentPosition + sec * 1000).coerceIn(0, dur))
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false // all chrome is our own overlay, hidden until tapped
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    isClickable = false; isFocusable = false
                    setShutterBackgroundColor(AColor.BLACK)
                    player = exo
                }
            },
        )

        // Gesture surface (above the video, below the controls): tap = controls, 2nd tap = skip, swipe = scrub.
        Box(
            Modifier.fillMaxSize()
                .pointerInput(exo) {
                    detectTapGestures { pos ->
                        val side = if (pos.x < size.width / 2f) -1 else 1
                        when (val a = tracker.onTap(SystemClock.elapsedRealtime(), side, backNow, fwdNow)) {
                            TapAction.Toggle -> controlsVisible = !controlsVisible
                            is TapAction.Seek -> {
                                seekBy(a.side * a.stepSec.toLong())
                                feedback = if (a.side < 0) "« ${a.totalSec}s" else "${a.totalSec}s »"
                                feedbackSide = a.side
                                feedbackToken++
                                controlsVisible = false // the first tap of the double-tap showed the HUD; keep it hidden while skipping
                            }
                        }
                    }
                }
                .pointerInput(exo) {
                    var start = 0L
                    var dragDp = 0f
                    fun update(dx: Float) {
                        dragDp += dx / density
                        val dur = exo.duration.takeIf { it != C.TIME_UNSET } ?: -1L
                        val t = dragSeekTarget(start, dragDp, dur)
                        val delta = (t - start) / 1000
                        dragLabel = "${formatTime(t)}  (${if (delta >= 0) "+" else ""}${delta}s)"
                        scrubber.move(t)
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { scrubber.begin(); start = exo.currentPosition; dragDp = 0f },
                        onDragEnd = { scrubber.end(scrubber.target); dragLabel = null },
                        onDragCancel = { scrubber.end(scrubber.target); dragLabel = null },
                    ) { change, dx -> change.consume(); update(dx) }
                },
        )

        // Minimal feedback that is allowed while the HUD is hidden: a spinner while buffering, skip/scrub readouts.
        if (buffering && !controlsVisible) CircularProgressIndicator(Modifier.align(Alignment.Center).size(44.dp), color = Palette.Teal, strokeWidth = 3.dp)
        if (dragLabel != null) Pill(dragLabel!!, Modifier.align(Alignment.Center))
        else feedback?.let {
            Pill(it, Modifier.align(if (feedbackSide < 0) Alignment.CenterStart else Alignment.CenterEnd).safeDrawingPadding().padding(horizontal = 32.dp))
        }
        if (!controlsVisible) nowPlaying?.let { Pill(it, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 8.dp).widthIn(max = 480.dp)) }

        AnimatedVisibility(controlsVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            PlayerControls(
                exo = exo, scrubber = scrubber, buffering = buffering, isPlaying = isPlaying,
                seekBack = seekBack, seekFwd = seekFwd, error = error,
                title = if (multi) "${index + 1}/${queue.items.size} · ${queue.items[index].title}" else null,
                hasPrevious = index > 0, hasNext = index < queue.items.size - 1,
                onPrevious = { qp.previous(); interaction++ },
                onNext = { qp.next(); interaction++ },
                onQueue = if (multi) ({ showQueue = true }) else null,
                onTouch = { interaction++ },
                onClose = onClose, onOptions = { showOptions = true },
                onSkip = { sec -> seekBy(sec.toLong()); interaction++ },
                onTogglePlay = {
                    if (exo.playbackState == Player.STATE_ENDED) { if (multi) qp.jumpTo(0) else { exo.seekTo(0); exo.play() } }
                    else if (exo.isPlaying) exo.pause() else exo.play()
                    interaction++
                },
            )
        }

        if (showQueue) QueuePanel(
            items = queue.items, current = index, autoNext = autoNext,
            onAutoNext = { autoNext = it; settings.playlistAutoNext = it },
            onJump = { qp.jumpTo(it); showQueue = false },
            onClose = { showQueue = false },
        )
    }

    if (showOptions) PlayerOptionsDialog(exo, tracks, onSeekStep = { showOptions = false; showSeekDialog = true }) { showOptions = false }
    if (showSeekDialog) SeekDialog(seekBack, seekFwd, onDismiss = { showSeekDialog = false }) { b, f ->
        seekBack = b; seekFwd = f; settings.seekBackSec = b; settings.seekFwdSec = f; showSeekDialog = false
    }
}

@Composable
private fun Pill(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 16.sp,
        modifier = modifier.background(Scrim, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun PlayerControls(
    exo: ExoPlayer,
    scrubber: Scrubber,
    buffering: Boolean,
    isPlaying: Boolean,
    seekBack: Int,
    seekFwd: Int,
    error: String?,
    title: String?,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onQueue: (() -> Unit)?,
    onTouch: () -> Unit,
    onClose: () -> Unit,
    onOptions: () -> Unit,
    onSkip: (Int) -> Unit,
    onTogglePlay: () -> Unit,
) {
    var pos by remember { mutableLongStateOf(exo.currentPosition) }
    var buffered by remember { mutableLongStateOf(exo.bufferedPosition) }
    var dur by remember { mutableLongStateOf(exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L) }
    // Progress is polled only while this composable exists, so a hidden HUD costs nothing.
    LaunchedEffect(exo) {
        while (true) {
            pos = exo.currentPosition
            buffered = exo.bufferedPosition
            dur = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            kotlinx.coroutines.delay(POLL_MS)
        }
    }
    val shown = if (scrubber.active) scrubber.target else pos

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(110.dp).background(Brush.verticalGradient(listOf(Scrim, Color.Transparent))))
        Box(Modifier.fillMaxWidth().height(170.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Scrim))))

        Row(Modifier.safeDrawingPadding().fillMaxWidth().padding(horizontal = 8.dp).align(Alignment.TopCenter), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onTouch(); onClose() }) { Icon(Icons.Filled.Close, "Close player", tint = Color.White) }
            Text(
                title.orEmpty(), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            if (onQueue != null) IconButton(onClick = { onTouch(); onQueue() }) { Icon(Icons.AutoMirrored.Filled.List, "Playlist", tint = Color.White) }
            IconButton(onClick = { onTouch(); onOptions() }) { Icon(Icons.Filled.Settings, "Quality and speed", tint = Color.White) }
        }

        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(if (onQueue != null) 16.dp else 28.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onQueue != null) TrackButton(forward = false, enabled = hasPrevious, description = "Previous video", onClick = onPrevious)
            SkipButton("−${seekBack}s", "Back $seekBack seconds") { onSkip(-seekBack) }
            Box(
                Modifier.size(72.dp).background(Scrim, CircleShape).clickable(onClickLabel = if (isPlaying) "Pause" else "Play", onClick = onTogglePlay)
                    .semantics { contentDescription = if (isPlaying) "Pause" else "Play" },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    buffering -> CircularProgressIndicator(Modifier.size(36.dp), color = Palette.Teal, strokeWidth = 3.dp)
                    isPlaying -> PauseGlyph()
                    else -> Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(44.dp))
                }
            }
            SkipButton("+${seekFwd}s", "Forward $seekFwd seconds") { onSkip(seekFwd) }
            if (onQueue != null) TrackButton(forward = true, enabled = hasNext, description = "Next video", onClick = onNext)
        }

        Column(Modifier.safeDrawingPadding().align(Alignment.BottomCenter).padding(horizontal = 16.dp)) {
            error?.let { Pill(it, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp)) }
            SeekBar(
                positionMs = shown, bufferedMs = buffered, durationMs = dur, scrubbing = scrubber.active,
                onScrubStart = { onTouch(); scrubber.begin() },
                onScrub = { scrubber.move(it) },
                onScrubEnd = { scrubber.end(it); pos = it },
            )
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(shown), color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                Text(if (dur > 0) formatTime(dur) else "LIVE", color = Palette.Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun SkipButton(label: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).background(Scrim, CircleShape).clickable(onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
}

/** Previous / next video: a triangle against a bar, drawn so no icon library is needed. */
@Composable
private fun TrackButton(forward: Boolean, enabled: Boolean, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).background(Scrim, CircleShape).clickable(enabled = enabled, onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(20.dp)) {
            val c = if (enabled) Color.White else Color(0x59FFFFFF)
            val bar = 3.dp.toPx()
            val w = size.width
            val h = size.height
            val tri = Path().apply {
                if (forward) { moveTo(0f, 0f); lineTo(w - bar - 2.dp.toPx(), h / 2); lineTo(0f, h) }
                else { moveTo(w, 0f); lineTo(bar + 2.dp.toPx(), h / 2); lineTo(w, h) }
                close()
            }
            drawPath(tri, c)
            drawRoundRect(c, Offset(if (forward) w - bar else 0f, 0f), Size(bar, h), CornerRadius(1.5.dp.toPx()))
        }
    }
}

/** Playlist drawer inside the player (no extra window, so immersive mode stays intact). Tap a video to switch to it. */
@Composable
private fun QueuePanel(
    items: List<QueueItem>,
    current: Int,
    autoNext: Boolean,
    onAutoNext: (Boolean) -> Unit,
    onJump: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (current - 2).coerceAtLeast(0))
    Box(Modifier.fillMaxSize().background(Color(0x990F172A)).clickable(interactionSource = null, indication = null, onClick = onClose)) {
        Column(
            Modifier.align(Alignment.CenterEnd).fillMaxSize().safeDrawingPadding()
                .widthIn(max = 400.dp).fillMaxWidth(0.92f)
                .background(Palette.Panel, RoundedCornerShape(16.dp))
                .pointerInput(Unit) { detectTapGestures { } }, // swallow taps so only the scrim closes
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Playlist  ${current + 1}/${items.size}", color = Palette.Text, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close playlist", tint = Palette.Text) }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Switch(autoNext, onAutoNext)
                Text("Autoplay next video", color = Palette.Text, modifier = Modifier.padding(start = 12.dp))
            }
            LazyColumn(state = list, modifier = Modifier.weight(1f)) {
                itemsIndexed(items) { i, q ->
                    val now = i == current
                    Row(
                        Modifier.fillMaxWidth().height(56.dp).clickable { onJump(i) }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${i + 1}", color = if (now) Palette.Teal else Palette.Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.size(width = 36.dp, height = 20.dp))
                        Text(
                            q.title, color = if (now) Palette.Teal else Palette.Text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (now) Text("PLAYING", color = Palette.Teal, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PauseGlyph() {
    Canvas(Modifier.size(28.dp)) {
        val w = size.width * 0.28f
        drawRoundRect(Color.White, Offset(size.width * 0.12f, 0f), androidx.compose.ui.geometry.Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
        drawRoundRect(Color.White, Offset(size.width * 0.60f, 0f), androidx.compose.ui.geometry.Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
    }
}

/** Progress bar: played (teal) over buffered (light) over track. Press or drag anywhere on it to scrub live. */
@Composable
private fun SeekBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    scrubbing: Boolean,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
) {
    val enabled = durationMs > 0
    Canvas(
        Modifier.fillMaxWidth().height(48.dp) // 48 dp touch target around a thin bar
            .semantics { contentDescription = "Seek bar" }
            .pointerInput(durationMs) {
                if (durationMs <= 0) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    fun at(x: Float) = (x / size.width).coerceIn(0f, 1f).let { (it * durationMs).toLong() }
                    var last = at(down.position.x)
                    onScrubStart(); onScrub(last)
                    drag(down.id) { ch -> ch.consume(); last = at(ch.position.x); onScrub(last) }
                    onScrubEnd(last)
                }
            },
    ) {
        val cy = size.height / 2
        val track = (if (scrubbing) 6.dp else 4.dp).toPx()
        drawLine(Color(0x55FFFFFF), Offset(0f, cy), Offset(size.width, cy), track, StrokeCap.Round)
        if (!enabled) return@Canvas
        val b = (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
        val p = (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
        drawLine(Color(0x99FFFFFF), Offset(0f, cy), Offset(b, cy), track, StrokeCap.Round)
        drawLine(Palette.Teal, Offset(0f, cy), Offset(p, cy), track, StrokeCap.Round)
        drawCircle(Palette.Teal, (if (scrubbing) 11.dp else 7.dp).toPx(), Offset(p, cy))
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
private fun PlayerOptionsDialog(player: ExoPlayer, tracks: Tracks, onSeekStep: () -> Unit, onDismiss: () -> Unit) {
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
                Text("Skip", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
                TextButton(onClick = onSeekStep) { Text("Double-tap seek step…") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
