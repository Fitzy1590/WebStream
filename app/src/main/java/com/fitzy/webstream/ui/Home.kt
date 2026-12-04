package com.fitzy.webstream.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fitzy.webstream.data.Bookmark
import com.fitzy.webstream.data.HistoryEntry
import java.net.URI

private fun hostOf(url: String) = try { URI(url).host?.removePrefix("www.") ?: url } catch (_: Exception) { url }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    bookmarks: List<Bookmark>,
    recents: List<HistoryEntry>,
    onOpen: (String) -> Unit,
    onRename: (Bookmark, String) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onShowHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<Bookmark?>(null) }
    var renaming by remember { mutableStateOf<Bookmark?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(96.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        // Opaque layer over the (hidden) WebView; swallow stray taps.
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pointerInput(Unit) { detectTapGestures { } },
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(
                query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text("Search or enter address") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (query.isNotBlank()) onOpen(query) }),
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Text("Bookmarks", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
        if (bookmarks.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text("Tap the star next to the address bar on any page to bookmark it.", style = MaterialTheme.typography.bodySmall) }
        }
        items(bookmarks, key = { it.id }) { b ->
            Box {
                Column(
                    Modifier.combinedClickable(onClick = { onOpen(b.url) }, onLongClick = { menuFor = b }).padding(8.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Text(hostOf(b.url).firstOrNull()?.uppercase() ?: "?", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(b.title, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                }
                DropdownMenu(expanded = menuFor == b, onDismissRequest = { menuFor = null }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { renaming = b; menuFor = null })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { onDelete(b); menuFor = null })
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(top = 16.dp)) {
                Text("Recent", style = MaterialTheme.typography.titleMedium)
                recents.take(6).forEach { h ->
                    TextButton(onClick = { onOpen(h.url) }, modifier = Modifier.fillMaxWidth()) {
                        Text("${h.title} · ${hostOf(h.url)}", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                    }
                }
                TextButton(onClick = onShowHistory) { Text("Full history") }
            }
        }
    }

    renaming?.let { b ->
        var t by remember(b) { mutableStateOf(b.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename bookmark") },
            text = { OutlinedTextField(t, { t = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { onRename(b, t.ifBlank { b.title }); renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
}
