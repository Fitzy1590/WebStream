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
import android.webkit.HttpAuthHandler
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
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
import com.fitzy.webstream.proxy.GeoTable
import com.fitzy.webstream.proxy.PageScripts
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
    val proxy by vm.proxy.collectAsState()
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
    val prefs = remember { SettingsStore(context) }

    var urlText by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("") }
    var showHome by remember { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }
    var showVideos by remember { mutableStateOf(false) }
    var showProxy by remember { mutableStateOf(false) }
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
                // Only http(s); block intent:// and other custom-scheme redirects.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    request.url.scheme?.lowercase() !in setOf("http", "https")
                override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String?) {
                    val n = vm.activeNode
                    if (n != null && n.hasAuth && host == n.host) handler.proceed(n.username, n.password.orEmpty())
                    else super.onReceivedHttpAuthRequest(view, handler, host, realm)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, title: String?) { pageTitle = title.orEmpty() }
                // Grant geolocation only while spoofing is active (script supplies the fake position).
                override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                    callback.invoke(origin, vm.activeNode != null, false)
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
    fun back() { if (!showHome) { if (webView.canGoBack()) webView.goBack() else goHome() } }

    // Inject spoof/guard scripts when a proxy is active; reload so they apply.
    var handlers by remember { mutableStateOf(emptyList<ScriptHandler>()) }
    val activeCc = (proxy as? ProxyState.Active)?.node?.countryCode
    LaunchedEffect(activeCc) {
        val hadHandlers = handlers.isNotEmpty()
        handlers.forEach { it.remove() }
        handlers = if (activeCc != null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            listOfNotNull(
                GeoTable[activeCc]?.let { WebViewCompat.addDocumentStartJavaScript(webView, PageScripts.geoSpoof(it), setOf("*")) },
                WebViewCompat.addDocumentStartJavaScript(webView, PageScripts.WEBRTC_GUARD, setOf("*")),
            )
        } else emptyList()
        if ((hadHandlers || activeCc != null) && !showHome) webView.reload()
    }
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
        PlayerScreen(playing!!, vm.activeNode) { vm.play(null) }
        return
    }

    val isBookmarked = !showHome && bookmarks.any { it.url == urlText }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = ::back) { Text("←") }
            OutlinedTextField(
                urlText, { urlText = it }, singleLine = true, modifier = Modifier.weight(1f),
                placeholder = { Text("Search or enter address") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (urlText.isNotBlank()) open(urlText) }),
            )
            if (!showHome) TextButton(onClick = { vm.toggleBookmark(pageTitle.ifBlank { urlText }, urlText) }) { Text(if (isBookmarked) "★" else "☆") }
            Box {
                TextButton(onClick = { menuOpen = true }) { Text("⋮") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("🏠 Home & bookmarks") }, onClick = { menuOpen = false; goHome() })
                    DropdownMenuItem(text = { Text("⟳ Reload") }, onClick = { menuOpen = false; if (!showHome) webView.reload() })
                    DropdownMenuItem(text = { Text("🕘 History") }, onClick = { menuOpen = false; vm.refreshLibrary(); showHistory = true })
                    DropdownMenuItem(text = { Text("⬇ Downloads") }, onClick = { menuOpen = false; vm.refreshLibrary(); showDownloads = true })
                    DropdownMenuItem(text = { Text("📺 Cast control") }, onClick = { menuOpen = false; castTarget = null; showCast = true })
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { showVideos = true }, label = { Text("🎬 ${candidates.size} Videos Found") })
            val badge = when (val p = proxy) {
                is ProxyState.Active -> "${GeoTable[p.node.countryCode]?.flag.orEmpty()} ${p.node.countryCode} Proxy Active"
                ProxyState.Connecting -> "Connecting…"
                is ProxyState.Error -> "⚠ Proxy error"
                ProxyState.Off -> "🌐 No proxy"
            }
            AssistChip(onClick = { showProxy = true }, label = { Text(badge) })
            AssistChip(onClick = vm::toggleAutoPlay, label = { Text(if (autoOn) "▶ Auto-play: on" else "▶ Auto-play: off") })
            AssistChip(onClick = { vm.refreshAdInfo(); showAds = true }, label = { Text(if (adOn) "🛡 $blockedCount blocked" else "🛡 Ads off") })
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
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                ) { Text("▶ Play ad-free") }
            }
        }
    }

    val titleOrHost = pageTitle.ifBlank { urlText }

    if (showVideos) VideoSheet(
        candidates,
        onPlay = { showVideos = false; vm.play(it) },
        onDownload = { showVideos = false; vm.prepareDownload(it); downloadTarget = it },
        onCast = { showVideos = false; castTarget = it; showCast = true },
        onDismiss = { showVideos = false },
    )
    downloadTarget?.let { c ->
        DownloadSheet(
            c = c,
            variants = dlVariants,
            defaultName = pageTitle.ifBlank { c.url.substringBefore('?').substringAfterLast('/').substringBeforeLast('.') }.ifBlank { "video" }.take(80),
            folderLabel = folderLabel(treeUri),
            lastHeight = prefs.lastDownloadHeight,
            onPickFolder = { pickFolder.launch(null) },
            onStart = { name, variantUrl, height ->
                val t = treeUri
                if (t != null) {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    prefs.lastDownloadHeight = height
                    vm.startDownload(c, name, variantUrl, t)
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
    if (showCast) CastSheet(vm.cast, castTarget, titleOrHost) { showCast = false; castTarget = null }
    if (showAds) AdSheet(
        enabled = adOn, blocked = blockedCount, info = adInfo, top = vm.shield.topBlocked(12),
        onToggle = { vm.toggleAdBlock(); if (!showHome) webView.reload() }, onUpdate = vm::updateLists, onDismiss = { showAds = false },
    )
    if (showProxy) ProxySheet(proxy, vm.savedNode, onConnect = vm::connect, onDisconnect = vm::disconnect, onDismiss = { showProxy = false })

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
