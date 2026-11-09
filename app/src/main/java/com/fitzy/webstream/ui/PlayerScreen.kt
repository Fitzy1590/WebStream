package com.fitzy.webstream.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import com.fitzy.webstream.player.PlayerFactory
import com.fitzy.webstream.proxy.ProxyNode
import com.fitzy.webstream.sniffer.VideoCandidate

@Composable
fun PlayerScreen(candidate: VideoCandidate, proxy: ProxyNode?, onClose: () -> Unit) {
    val context = LocalContext.current
    val player = remember(candidate, proxy) { PlayerFactory.create(context, candidate, proxy) }
    var error by remember(player) { mutableStateOf<String?>(null) }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) { error = "${e.errorCodeName}: ${e.cause?.message ?: e.message}" }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    BackHandler(onBack = onClose)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { PlayerView(it).apply { this.player = player } }, modifier = Modifier.fillMaxSize())
        TextButton(onClick = onClose, modifier = Modifier.safeDrawingPadding().align(Alignment.TopStart)) { Text("✕ Close", color = Color.White) }
        error?.let {
            Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center).padding(24.dp).background(Color(0xAA000000)).padding(12.dp))
        }
    }
}
