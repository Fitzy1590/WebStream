package com.fitzy.webstream.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fitzy.webstream.data.Playlist
import com.fitzy.webstream.data.PlaylistEntry
import com.fitzy.webstream.player.parseVideoLinks
import com.fitzy.webstream.sniffer.VideoType

/** Playlist manager: pick/create a playlist, play it (all or from a video), remove videos, bulk-add pasted links. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistSheet(
    playlists: List<Playlist>,
    activeId: Long,
    items: List<PlaylistEntry>,
    autoNext: Boolean,
    onAutoNext: (Boolean) -> Unit,
    onSelect: (Long) -> Unit,
    onCreate: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onClear: () -> Unit,
    onRemove: (Long) -> Unit,
    onPlay: (Int) -> Unit,
    onAddLinks: (List<Pair<String, VideoType>>) -> Unit,
    onDismiss: () -> Unit,
) {
    val active = playlists.firstOrNull { it.id == activeId }
    var menu by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var addingLinks by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    TextButton(onClick = { menu = true }, enabled = playlists.isNotEmpty()) {
                        Text("${active?.name ?: "No playlist yet"}  ▾", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        playlists.forEach { p ->
                            DropdownMenuItem(text = { Text("${p.name} · ${p.count}") }, onClick = { menu = false; onSelect(p.id) })
                        }
                    }
                }
                TextButton(onClick = { creating = true }) { Text("New") }
                if (active != null) TextButton(onClick = { confirm = "Delete \"${active.name}\" and its ${items.size} videos?" to { onDelete(active.id) } }) { Text("Delete") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { onPlay(0) }, enabled = items.isNotEmpty()) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Text("Play all (${items.size})", modifier = Modifier.padding(start = 6.dp))
                }
                OutlinedButton(onClick = { addingLinks = true }) { Text("Add links") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(autoNext, onAutoNext)
                Text("Autoplay next video", Modifier.padding(start = 12.dp))
            }
            HorizontalDivider()

            if (items.isEmpty()) {
                Text(
                    "Empty. Tap Playlist on any video in the \"videos found\" list, or Add all to queue everything on a page. " +
                        "Playlists keep growing as you browse from page to page.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp),
                )
            } else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                itemsIndexed(items, key = { _, e -> e.id }) { i, e ->
                    Row(Modifier.fillMaxWidth().clickable { onPlay(i) }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", Modifier.width(36.dp), fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(e.type, e.source).filter { it.isNotBlank() }.joinToString(" · "),
                                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onRemove(e.id) }) { Icon(Icons.Filled.Close, "Remove ${e.title}") }
                    }
                }
            }
            if (items.isNotEmpty()) TextButton(onClick = { confirm = "Remove all ${items.size} videos from \"${active?.name}\"?" to onClear }) { Text("Clear playlist") }
        }
    }

    if (creating) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("New playlist") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton(onClick = { creating = false; onCreate(name) }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } },
        )
    }
    if (addingLinks) {
        var text by remember { mutableStateOf("") }
        val parsed = remember(text) { parseVideoLinks(text) }
        AlertDialog(
            onDismissRequest = { addingLinks = false },
            title = { Text("Add video links") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        text, { text = it }, label = { Text("One link per line") }, modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 260.dp),
                    )
                    Text(
                        "${parsed.videos.size} video links recognised" + if (parsed.ignored > 0) " · ${parsed.ignored} ignored (not direct video links)" else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = { TextButton(enabled = parsed.videos.isNotEmpty(), onClick = { addingLinks = false; onAddLinks(parsed.videos) }) { Text("Add ${parsed.videos.size}") } },
            dismissButton = { TextButton(onClick = { addingLinks = false }) { Text("Cancel") } },
        )
    }
    confirm?.let { (msg, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { confirm = null; action() }) { Text("Yes") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}
