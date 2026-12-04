package com.fitzy.webstream.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star as StarOutline
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.fitzy.webstream.adblock.AdShieldScript
import com.fitzy.webstream.data.SessionCleaner
import com.fitzy.webstream.data.SettingsStore
import com.fitzy.webstream.network.Downloader
import com.fitzy.webstream.network.TorrentLauncher
import com.fitzy.webstream.network.TorrentResult
import com.fitzy.webstream.sniffer.SnifferWebViewClient
import com.fitzy.webstream.sniffer.VideoCandidate
import com.fitzy.webstream.sniffer.VideoType
import com.fitzy.webstream.sniffer.likelyAd

private const val PAUSE_JS = "document.querySelectorAll('video').forEach(function(v){try{v.pause()}catch(e){}})"

fun normalizeUrl(input: String): String {
    val s = input.trim()
    return when {
        s.contains("://") -> s
        s.contains('.') && !s.contains(' ') -> "https://$s"
        else -> "https://duckduckgo.com/?q=" + Uri.encode(s)
    }
}

private fun folderLabel(tree: String?): String? = tree?.let {
    runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(it)).substringAfter(':').ifEmpty { "Storage root" } }.getOrDefault("Selected folder")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebStreamApp(vm: BrowserViewModel) {
    val context = LocalContext.current
    val candidates by vm.candidates.collectAsState()
    val playing by vm.playing.collectAsState()
    val adOn by vm.adEnabled.collectAsState()
    val blockedCount by vm.blocked.collectAsState()
    val autoOn by vm.autoPlay.collectAsState()
    val chooser by vm.chooserRequest.collectAsState()
    val adInfo by vm.adInfo.collectAsState()
    val bookmarks by vm.bookmarks.collectAsState()
    val history by vm.history.collectAsState()
    val finished by vm.finished.collectAsState()
    val tasks by vm.downloads.collectAsState()
    val dlVariants by vm.dlVariants.collectAsState()
    val playlists by vm.playlists.collectAsState()
    val activePlaylist by vm.activePlaylist.collectAsState()
    val playlistItems by vm.playlistItems.collectAsState()
    val playlistKeys by vm.playlistKeys.collectAsState()
    val prefs = remember { SettingsStore(context) }
    val update by vm.update.collectAsState()
    val updateDialog by vm.updateDialog.collectAsState()

    var urlText by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("") }
    var showHome by remember { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }
    var showVideos by remember { mutableStateOf(false) }
    var showPlaylist by remember { mutableStateOf(false) }
    var torrentLink by remember { mutableStateOf<String?>(null) }
    var torrentPaste by remember { mutableStateOf(false) }
    var torrentMissing by remember { mutableStateOf(false) }
    var showExit by remember { mutableStateOf(false) }
    var showAds by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var showCast by remember { mutableStateOf(false) }
    var castTarget by remember { mutableStateOf<VideoCandidate?>(null) }
    var downloadTarget by remember { mutableStateOf<VideoCandidate?>(null) }
    var autoClear by remember { mutableStateOf(prefs.autoClear) }
    var treeUri by remember {
        mutableStateOf(prefs.downloadTree?.takeIf { t ->
            context.contentResolver.persistedUriPermissions.any { it.uri.toString() == t && it.isWritePermission }
        })
    }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            prefs.downloadTree = uri.toString()
            treeUri = uri.toString()
        }
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            val ua = settings.userAgentString
            webViewClient = object : SnifferWebViewClient(vm.registry, shield = vm.shield, userAgent = { ua }) {
                override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                    vm.onPageStarted()
                    super.onPageStarted(view, url, favicon)
                }
                override fun onPageFinished(view: WebView, url: String?) {
                    super.onPageFinished(view, url)
                    if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) vm.recordVisit(view.title.orEmpty(), url)
                }
                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    url?.let { urlText = it }
                }
                // Magnet links go to the torrent app; other non-http(s) schemes (intent://, etc.) are blocked.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val scheme = request.url.scheme?.lowercase()
                    if (scheme == "magnet") { torrentLink = request.url.toString(); return true }
                    return scheme !in setOf("http", "https")
                }
            }
            // .torrent files the page tries to download are handed to the torrent app instead.
            setDownloadListener { url, _, _, mime, _ ->
                if (mime.equals("application/x-bittorrent", true) || TorrentLauncher.isTorrentLink(url)) torrentLink = url
            }
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, title: String?) { pageTitle = title.orEmpty() }
                override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                    callback.invoke(origin, false, false)
                }
            }
        }
    }

    fun open(input: String) {
        val u = normalizeUrl(input)
        showHome = false
        urlText = u
        webView.loadUrl(u)
    }
    fun goHome() { showHome = true; urlText = ""; pageTitle = "" }
    fun openTorrent(link: String) { if (TorrentLauncher.open(context, link) == TorrentResult.NO_APP) torrentMissing = true }
    fun back() { if (!showHome) { if (webView.canGoBack()) webView.goBack() else goHome() } }

    // In-page ad shield (popup block, overlay removal, video-ad skipping) while the blocker is on.
    var shieldHandler by remember { mutableStateOf<ScriptHandler?>(null) }
    LaunchedEffect(adOn) {
        shieldHandler?.remove(); shieldHandler = null
        if (adOn && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            shieldHandler = WebViewCompat.addDocumentStartJavaScript(webView, AdShieldScript.JS, setOf("*"))
        }
    }
    LaunchedEffect(chooser) { if (chooser) { showVideos = true; vm.consumeChooser() } }
    LaunchedEffect(Unit) { vm.pausePage.collect { webView.evaluateJavascript(PAUSE_JS, null) } }
    DisposableEffect(Unit) { onDispose { webView.destroy() } }
    BackHandler(enabled = playing == null) { if (showHome) showExit = true else back() }

    if (playing != null) {
        PlayerScreen(playing!!) { vm.play(null) }
        return
    }

    val isBookmarked = !showHome && bookmarks.any { it.url == urlText }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            OutlinedTextField(
                urlText, { urlText = it }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(28.dp),
                placeholder = { Text("Search or enter address") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (urlText.isNotBlank()) open(urlText) }),
            )
            if (!showHome) IconButton(onClick = { vm.toggleBookmark(pageTitle.ifBlank { urlText }, urlText) }) {
                Icon(if (isBookmarked) Icons.Filled.Star else Icons.Outlined.StarOutline, if (isBookmarked) "Remove bookmark" else "Add bookmark",
                    tint = if (isBookmarked) Palette.Amber else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "Menu") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Home & bookmarks") }, onClick = { menuOpen = false; goHome() })
                    DropdownMenuItem(text = { Text("Reload") }, onClick = { menuOpen = false; if (!showHome) webView.reload() })
                    DropdownMenuItem(text = { Text("Playlists") }, onClick = { menuOpen = false; showPlaylist = true })
                    DropdownMenuItem(text = { Text("History") }, onClick = { menuOpen = false; vm.refreshLibrary(); showHistory = true })
                    DropdownMenuItem(text = { Text("Downloads") }, onClick = { menuOpen = false; vm.refreshLibrary(); showDownloads = true })
                    DropdownMenuItem(text = { Text("Open magnet / torrent link") }, onClick = { menuOpen = false; torrentPaste = true })
                    DropdownMenuItem(text = { Text("Check for updates") }, onClick = { menuOpen = false; vm.checkForUpdates(manual = true) })
                    DropdownMenuItem(text = { Text("Cast control") }, onClick = { menuOpen = false; castTarget = null; showCast = true })
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val found = candidates.isNotEmpty()
            AssistChip(
                onClick = { showVideos = true },
                label = { Text(if (candidates.size == 1) "1 video found" else "${candidates.size} videos found") },
                colors = AssistChipDefaults.assistChipColors(containerColor = if (found) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    labelColor = if (found) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant),
            )
            AssistChip(onClick = { showPlaylist = true }, label = { Text(if (playlistItems.isEmpty()) "Playlist" else "Playlist · ${playlistItems.size}") })
            AssistChip(onClick = vm::toggleAutoPlay, label = { Text(if (autoOn) "Auto-play on" else "Auto-play off") },
                colors = AssistChipDefaults.assistChipColors(labelColor = if (autoOn) Palette.Emerald else MaterialTheme.colorScheme.onSurfaceVariant))
            AssistChip(onClick = { vm.refreshAdInfo(); showAds = true }, label = { Text(if (adOn) "$blockedCount ads blocked" else "Ad block off") },
                colors = AssistChipDefaults.assistChipColors(labelColor = if (adOn) Palette.Emerald else Palette.Amber))
        }
        val best = candidates.firstOrNull { it.type != VideoType.BLOB && !it.likelyAd }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { webView },
                update = { it.visibility = if (showHome) View.INVISIBLE else View.VISIBLE },
                modifier = Modifier.fillMaxSize(),
            )
            if (showHome) {
                HomeScreen(
                    bookmarks = bookmarks, recents = history,
                    onOpen = ::open,
                    onRename = { b, t -> vm.renameBookmark(b.id, t) },
                    onDelete = { vm.removeBookmark(it.url) },
                    onShowHistory = { showHistory = true },
                )
            } else if (best != null) {
                ExtendedFloatingActionButton(
                    onClick = {
                        // Stop the page's own (ad-laden) player, then play the clean stream in-app.
                        webView.evaluateJavascript(PAUSE_JS, null)
                        vm.play(best)
                    },
                    icon = { Icon(Icons.Filled.PlayArrow, null) },
                    text = { Text("Play ad-free") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                )
            }
        }
    }

    val titleOrHost = pageTitle.ifBlank { urlText }

    if (showVideos) VideoSheet(
        candidates,
        playlistName = playlists.firstOrNull { it.id == activePlaylist }?.name,
        playlistCount = playlistItems.size,
        inPlaylist = playlistKeys,
        onTogglePlaylist = { vm.togglePlaylist(it, pageTitle) },
        onAddAll = { vm.addAllToPlaylist(candidates, pageTitle) },
        onOpenPlaylist = { showVideos = false; showPlaylist = true },
        onPlay = { showVideos = false; vm.play(it) },
        onDownload = { showVideos = false; vm.prepareDownload(it); downloadTarget = it },
        onCast = { showVideos = false; castTarget = it; showCast = true },
        onDismiss = { showVideos = false },
    )
    if (showPlaylist) {
        var autoNext by remember { mutableStateOf(prefs.playlistAutoNext) }
        PlaylistSheet(
            playlists = playlists, activeId = activePlaylist, items = playlistItems,
            autoNext = autoNext, onAutoNext = { autoNext = it; prefs.playlistAutoNext = it },
            onSelect = vm::selectPlaylist, onCreate = vm::createPlaylist, onDelete = vm::deletePlaylist, onClear = vm::clearPlaylist,
            onRemove = vm::removePlaylistItem,
            onPlay = { showPlaylist = false; vm.playPlaylist(it) },
            onAddLinks = vm::addLinksToPlaylist,
            onDismiss = { showPlaylist = false },
        )
    }
    downloadTarget?.let { c ->
        DownloadSheet(
            c = c,
            variants = dlVariants,
            defaultName = pageTitle.ifBlank { c.url.substringBefore('?').substringAfterLast('/').substringBeforeLast('.') }.ifBlank { "video" }.take(80),
            folderLabel = folderLabel(treeUri),
            lastHeight = prefs.lastDownloadHeight,
            initialThreads = prefs.downloadThreads,
            onPickFolder = { pickFolder.launch(null) },
            onStart = { name, variantUrl, height, threads ->
                val t = treeUri
                if (t != null) {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    prefs.lastDownloadHeight = height
                    prefs.downloadThreads = threads
                    vm.startDownload(c, name, variantUrl, t, threads)
                    downloadTarget = null
                    vm.refreshLibrary()
                    showDownloads = true
                }
            },
            onDismiss = { downloadTarget = null },
        )
    }
    if (showDownloads) DownloadsSheet(
        tasks = tasks, finished = finished,
        onCancel = Downloader::cancel, onClearTasks = Downloader::clearFinished,
        onOpen = { uri ->
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
        },
        onDeleteRecord = vm::deleteDownloadRecord,
        onDismiss = { showDownloads = false },
    )
    if (showHistory) HistorySheet(
        entries = history, onSearch = vm::searchHistory,
        onOpen = { showHistory = false; open(it) },
        onDelete = vm::deleteHistory, onClear = vm::clearHistory,
        onDismiss = { showHistory = false; vm.searchHistory("") },
    )
    if (updateDialog) UpdateDialog(update, vm.currentVersion, vm)
    if (showCast) CastSheet(vm.cast, castTarget, titleOrHost) { showCast = false; castTarget = null }
    if (showAds) AdSheet(
        enabled = adOn, blocked = blockedCount, info = adInfo, top = vm.shield.topBlocked(12),
        onToggle = { vm.toggleAdBlock(); if (!showHome) webView.reload() }, onUpdate = vm::updateLists, onDismiss = { showAds = false },
    )
    torrentLink?.let { link ->
        AlertDialog(
            onDismissRequest = { torrentLink = null },
            title = { Text("Open in torrent app?") },
            text = { Text(link.take(200)) },
            confirmButton = { TextButton(onClick = { torrentLink = null; openTorrent(link) }) { Text("Open") } },
            dismissButton = { TextButton(onClick = { torrentLink = null }) { Text("Cancel") } },
        )
    }
    if (torrentPaste) {
        var link by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { torrentPaste = false },
            title = { Text("Open magnet / torrent link") },
            text = { OutlinedTextField(link, { link = it }, label = { Text("magnet:?xt=… or https://…/file.torrent") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { torrentPaste = false; if (TorrentLauncher.isTorrentLink(link.trim())) openTorrent(link.trim()) }, enabled = TorrentLauncher.isTorrentLink(link.trim())) { Text("Open") } },
            dismissButton = { TextButton(onClick = { torrentPaste = false }) { Text("Cancel") } },
        )
    }
    if (torrentMissing) AlertDialog(
        onDismissRequest = { torrentMissing = false },
        title = { Text("No torrent app found") },
        text = { Text("Install Flud (or any torrent app such as LibreTorrent) to open magnet and .torrent links.") },
        confirmButton = { TextButton(onClick = { torrentMissing = false; TorrentLauncher.installFlud(context) }) { Text("Get Flud") } },
        dismissButton = { TextButton(onClick = { torrentMissing = false }) { Text("Cancel") } },
    )

    if (showExit) {
        fun exit(clearNow: Boolean) {
            prefs.autoClear = autoClear
            if (clearNow) {
                SessionCleaner.clearWebView(webView)
                SessionCleaner.clearGlobal(context)
                vm.registry.clear()
                vm.clearHistory()
            }
            (context as? Activity)?.finish() // onDestroy also clears when auto-clear is on
        }
        AlertDialog(
            onDismissRequest = { showExit = false },
            title = { Text("Close WebStream?") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(autoClear, { autoClear = it })
                    Text("Always clear cache & cookies on close")
                }
            },
            confirmButton = { TextButton(onClick = { exit(true) }) { Text("Clear session & exit") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { showExit = false }) { Text("Cancel") }
                    TextButton(onClick = { exit(false) }) { Text("Exit") }
                }
            },
        )
    }
}

@Composable
private fun UpdateDialog(state: UpdateState, current: String, vm: BrowserViewModel) {
    val info = (state as? UpdateState.Available)?.info ?: (state as? UpdateState.Ready)?.info
    AlertDialog(
        onDismissRequest = { if (state !is UpdateState.Downloading) vm.dismissUpdateDialog() },
        title = { Text(if (info != null) "Update available: ${info.version}" else "App update") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Installed: $current")
                when (state) {
                    UpdateState.Checking -> Text("Checking for updates…")
                    UpdateState.UpToDate -> Text("You're on the latest version.")
                    is UpdateState.Available -> if (state.info.notes.isNotBlank()) Text(state.info.notes.take(600))
                    is UpdateState.Downloading -> { Text("Downloading… ${state.percent}%"); LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth()) }
                    is UpdateState.Ready -> Text("Downloaded and verified. Tap Install to continue in the system installer.")
                    is UpdateState.Failed -> Text(state.message)
                    UpdateState.Idle -> {}
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateState.Available -> TextButton(onClick = { vm.downloadUpdate(state.info) }) { Text("Download & install") }
                is UpdateState.Ready -> TextButton(onClick = { vm.installUpdate(state.file) }) { Text("Install") }
                is UpdateState.Downloading, UpdateState.Checking -> {}
                else -> TextButton(onClick = vm::dismissUpdateDialog) { Text("OK") }
            }
        },
        dismissButton = {
            when (state) {
                is UpdateState.Available -> Row {
                    TextButton(onClick = { vm.skipUpdate(state.info) }) { Text("Skip this version") }
                    TextButton(onClick = vm::dismissUpdateDialog) { Text("Later") }
                }
                is UpdateState.Ready -> TextButton(onClick = vm::dismissUpdateDialog) { Text("Later") }
                else -> {}
            }
        },
    )
}
