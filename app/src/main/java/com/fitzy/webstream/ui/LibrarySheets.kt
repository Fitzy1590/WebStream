package com.fitzy.webstream.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fitzy.webstream.data.DownloadRecord
import com.fitzy.webstream.data.HistoryEntry
import com.fitzy.webstream.network.CastController
import com.fitzy.webstream.network.CastState
import com.fitzy.webstream.network.DlState
import com.fitzy.webstream.network.DownloadTask
import com.fitzy.webstream.sniffer.HlsVariant
import com.fitzy.webstream.sniffer.VideoCandidate
import com.fitzy.webstream.sniffer.VideoType
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

private fun fmtSize(b: Long) = when {
    b >= 1L shl 30 -> "%.2f GB".format(b / 1073741824.0)
    b >= 1L shl 20 -> "%.1f MB".format(b / 1048576.0)
    else -> "%d KB".format(b / 1024)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSheet(
    c: VideoCandidate,
    variants: List<HlsVariant>?,
    defaultName: String,
    folderLabel: String?,
    lastHeight: Int,
    onPickFolder: () -> Unit,
    initialThreads: Int,
    onStart: (name: String, variantUrl: String?, height: Int, threads: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(defaultName) }
    var chosen by remember(variants) { mutableIntStateOf(0) } // 0 = highest (variants are sorted best-first)
    var threads by remember { mutableIntStateOf(initialThreads) }
    LaunchedEffect(variants) {
        if (!variants.isNullOrEmpty() && lastHeight > 0) chosen = variants.indices.minByOrNull { abs(variants[it].height - lastHeight) } ?: 0
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Download", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(name, { name = it }, label = { Text("File name") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Text("Quality", style = MaterialTheme.typography.labelLarge)
            when {
                c.type != VideoType.HLS -> Text("Original file (${c.type.name})" + (c.sizeBytes?.let { " · ${fmtSize(it)}" } ?: ""))
                variants == null -> Text("Loading qualities…")
                variants.isEmpty() -> Text("Single quality stream")
                else -> variants.forEachIndexed { i, v ->
                    val est = c.durationSec?.let { " · ~" + fmtSize((v.bandwidth / 8.0 * it).toLong()) }.orEmpty()
                    Row(Modifier.fillMaxWidth().clickable { chosen = i }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = chosen == i, onClick = { chosen = i })
                        Text((if (v.height > 0) "${v.height}p" else "Variant ${i + 1}") + " · ${v.bandwidth / 1000} kbps$est" + if (i == 0) " (best)" else "")
                    }
                }
            }

            Text("Threads (parallel connections): $threads", style = MaterialTheme.typography.labelLarge)
            Slider(value = threads.toFloat(), onValueChange = { threads = it.toInt() }, valueRange = 1f..32f, steps = 30)
            Text(
                if (c.type == VideoType.HLS) "Segments are fetched $threads at a time." else "Files are split into 4 MB chunks fetched over $threads connections (if the server allows it).",
                style = MaterialTheme.typography.bodySmall,
            )

            Text("Save to", style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(folderLabel ?: "No folder chosen yet", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onPickFolder) { Text(if (folderLabel == null) "Choose folder" else "Change") }
            }
            Text("HLS streams are saved as .ts (or .mp4 for fragmented streams). Live streams and DRM-protected streams can't be downloaded.", style = MaterialTheme.typography.bodySmall)
            Button(
                enabled = folderLabel != null && name.isNotBlank() && (c.type != VideoType.HLS || variants != null),
                onClick = {
                    val v = variants?.getOrNull(chosen)
                    onStart(name.trim(), v?.url, if (chosen == 0) 0 else v?.height ?: 0, threads)
                },
            ) { Text("Start download") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsSheet(
    tasks: List<DownloadTask>,
    finished: List<DownloadRecord>,
    onCancel: (Long) -> Unit,
    onClearTasks: () -> Unit,
    onOpen: (String) -> Unit,
    onDeleteRecord: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Downloads", style = MaterialTheme.typography.titleMedium)
            val live = tasks.filter { it.state != DlState.DONE }
            if (live.isEmpty() && finished.isEmpty()) Text("Nothing downloaded yet. Tap ⬇ next to a video in the list.")
            live.forEach { t ->
                Column {
                    Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    when (t.state) {
                        DlState.QUEUED, DlState.RUNNING -> {
                            if (t.progress >= 0) LinearProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(fmtSize(t.bytes) + (if (t.progress >= 0) " · ${(t.progress * 100).toInt()}%" else "") + " · ${"%.1f".format(t.speedBps / 1048576.0)} MB/s · ${t.threads} thr", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { onCancel(t.id) }) { Text("Cancel") }
                            }
                        }
                        DlState.FAILED -> Text("Failed: ${t.error}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        else -> Text("Cancelled", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (live.any { it.state == DlState.FAILED || it.state == DlState.CANCELLED }) TextButton(onClick = onClearTasks) { Text("Clear failed") }
            if (finished.isNotEmpty()) Text("Completed", style = MaterialTheme.typography.labelLarge)
            finished.forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(fmtSize(r.sizeBytes) + " · " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(r.createdAt)), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { onOpen(r.uri) }) { Text("Open") }
                    TextButton(onClick = { onDeleteRecord(r.id) }) { Text("Remove") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorySheet(
    entries: List<HistoryEntry>,
    onSearch: (String) -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var q by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("History", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onClear) { Text("Clear all") }
            }
            OutlinedTextField(q, { q = it; onSearch(it) }, label = { Text("Search history") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (entries.isEmpty()) Text("No history.", Modifier.padding(vertical = 16.dp))
            LazyColumn {
                items(entries, key = { it.id }) { h ->
                    Row(Modifier.fillMaxWidth().clickable { onOpen(h.url) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(h.url, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { onDelete(h.id) }) { Text("Remove") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(controller: CastController, target: VideoCandidate?, title: String, onDismiss: () -> Unit) {
    val devices by controller.devices.collectAsState()
    val state by controller.state.collectAsState()
    DisposableEffect(controller) { controller.startDiscovery(); onDispose { controller.stopDiscovery() } }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Cast to TV", style = MaterialTheme.typography.titleMedium)
            if (target != null) Text("Video: $title", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            when (val s = state) {
                CastState.Unavailable -> Text("Casting isn't available on this device (Google Play services with Cast support is required).")
                is CastState.Connecting -> Text("Connecting to ${s.name}…")
                is CastState.Error -> { Text(s.message, color = MaterialTheme.colorScheme.error); TextButton(onClick = controller::clearError) { Text("Dismiss") } }
                is CastState.Connected -> {
                    Text("Connected to ${s.name}")
                    if (target != null) Button(onClick = { controller.cast(null, target, title) }) { Text("Cast this video to ${s.name}") }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { controller.seekBy(-10) }) { Text("−10s") }
                        OutlinedButton(onClick = controller::togglePlay) { Text("Play / Pause") }
                        OutlinedButton(onClick = { controller.seekBy(10) }) { Text("+10s") }
                    }
                    OutlinedButton(onClick = controller::disconnect) { Text("Disconnect") }
                }
                CastState.Idle -> if (devices.isEmpty()) Text("Searching for TVs on this Wi-Fi…")
            }
            if (state !is CastState.Unavailable && state !is CastState.Connected) {
                devices.forEach { d ->
                    TextButton(onClick = { if (target != null) controller.cast(d.id, target, title) }, enabled = target != null) { Text("📺 ${d.name}") }
                }
                if (target == null) Text("Tap Cast on a video in the videos list first.", style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "Phone and TV must be on the same Wi-Fi. Streams are relayed through this phone so cookies and Referer headers still apply, " +
                    "so keep the app open while casting. DASH streams are sent directly without headers.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
