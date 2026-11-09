package com.fitzy.webstream.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.fitzy.webstream.proxy.GeoTable
import com.fitzy.webstream.proxy.ProxyNode
import com.fitzy.webstream.proxy.ProxyType
import com.fitzy.webstream.sniffer.VideoCandidate
import com.fitzy.webstream.sniffer.likelyAd
import com.fitzy.webstream.sniffer.VideoType
import java.net.URI

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoSheet(
    items: List<VideoCandidate>,
    onPlay: (VideoCandidate) -> Unit,
    onDownload: (VideoCandidate) -> Unit,
    onCast: (VideoCandidate) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding()) {
            Text("Videos found (${items.size})", style = MaterialTheme.typography.titleMedium)
            if (items.isEmpty()) Text("Nothing detected yet. Start playback on the page.", Modifier.padding(vertical = 16.dp))
            LazyColumn {
                items(items, key = { it.url }) { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${c.type.name} · ${sizeLabel(c)}${if (c.likelyAd) " · likely ad" else ""} · ${host(c.url)}", style = MaterialTheme.typography.labelLarge)
                            Text(c.url.substringBefore('?').substringAfterLast('/').ifEmpty { c.url }, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                        }
                        Row {
                            TextButton(onClick = { onPlay(c) }, enabled = c.type != VideoType.BLOB) {
                                Text(if (c.type == VideoType.BLOB) "Protected" else "Play")
                            }
                            TextButton(onClick = { onDownload(c) }, enabled = c.type != VideoType.BLOB && c.type != VideoType.DASH) { Text("⬇") }
                            TextButton(onClick = { onCast(c) }, enabled = c.type != VideoType.BLOB) { Text("📺") }
                        }
                    }
                }
            }
        }
    }
}

private fun sizeLabel(c: VideoCandidate): String {
    val b = c.sizeBytes ?: return "size ?"
    val v = when {
        b >= 1L shl 30 -> "%.2f GB".format(b / 1073741824.0)
        b >= 1L shl 20 -> "%.1f MB".format(b / 1048576.0)
        else -> "%d KB".format(b / 1024)
    }
    return if (c.sizeEstimated) "~$v" else v
}

private fun host(url: String) = try { URI(url).host ?: url } catch (_: Exception) { url }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxySheet(
    state: ProxyState,
    saved: ProxyNode?,
    onConnect: (ProxyNode) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    var type by remember { mutableStateOf(saved?.type ?: ProxyType.HTTP) }
    var host by remember { mutableStateOf(saved?.host.orEmpty()) }
    var port by remember { mutableStateOf(saved?.port?.toString().orEmpty()) }
    var user by remember { mutableStateOf(saved?.username.orEmpty()) }
    var pass by remember { mutableStateOf(saved?.password.orEmpty()) }
    var cc by remember { mutableStateOf(saved?.countryCode ?: "US") }
    var menu by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    val geo = GeoTable[cc]

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Location proxy", style = MaterialTheme.typography.titleMedium)
            Text(
                when (state) {
                    ProxyState.Off -> "Not connected (direct)"
                    ProxyState.Connecting -> "Connecting…"
                    is ProxyState.Active -> "Active: ${GeoTable[state.node.countryCode]?.flag.orEmpty()} ${state.node.host}:${state.node.port}"
                    is ProxyState.Error -> "Error: ${state.message}"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProxyType.entries.forEach { t -> FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.name) }) }
            }
            OutlinedTextField(host, { host = it }, label = { Text("Host") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(user, { user = it }, label = { Text("Username (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pass, { pass = it }, label = { Text("Password (optional)") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Row {
                OutlinedButton(onClick = { menu = true }) { Text("${geo?.flag.orEmpty()} ${geo?.name ?: cc}") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    GeoTable.all.forEach { g ->
                        DropdownMenuItem(text = { Text("${g.flag} ${g.name}") }, onClick = { cc = g.code; menu = false })
                    }
                }
            }
            Text("Country sets the spoofed GPS/timezone/language. It must match your proxy's exit country.", style = MaterialTheme.typography.bodySmall)
            formError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    formError = null
                    try {
                        onConnect(ProxyNode("manual", "Manual", cc, type, host.trim(), port.toIntOrNull() ?: 0, user.ifBlank { null }, pass.ifBlank { null }))
                    } catch (e: IllegalArgumentException) { formError = e.message }
                }) { Text("Connect") }
                OutlinedButton(onClick = onDisconnect, enabled = state is ProxyState.Active) { Text("Disconnect") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdSheet(
    enabled: Boolean,
    blocked: Int,
    info: String,
    top: List<Pair<String, Int>>,
    onToggle: () -> Unit,
    onUpdate: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Ad blocker", style = MaterialTheme.typography.titleMedium)
            Text(if (enabled) "On · $blocked requests blocked this session" else "Off")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onToggle) { Text(if (enabled) "Turn off" else "Turn on") }
                OutlinedButton(onClick = onUpdate) { Text("Update lists now") }
            }
            Text(info.ifBlank { "Loading…" }, style = MaterialTheme.typography.bodySmall)
            if (top.isNotEmpty()) {
                Text("Most blocked hosts", style = MaterialTheme.typography.labelLarge)
                top.forEach { (h, n) -> Text("$n × $h", style = MaterialTheme.typography.bodySmall) }
            }
            Text(
                "Ads that still show are usually served from the site's own domain or inside the player. " +
                    "Use \"Play ad-free\" to open the detected stream in the built-in player.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
