package com.fitzy.webstream.ui

import android.app.Application
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fitzy.webstream.adblock.AdListManager
import com.fitzy.webstream.adblock.AdShield
import com.fitzy.webstream.data.Bookmark
import com.fitzy.webstream.data.DownloadRecord
import com.fitzy.webstream.data.HistoryEntry
import com.fitzy.webstream.data.Library
import com.fitzy.webstream.data.SettingsStore
import com.fitzy.webstream.network.CastController
import com.fitzy.webstream.network.DownloadRequest
import com.fitzy.webstream.network.Downloader
import com.fitzy.webstream.sniffer.HlsParser
import com.fitzy.webstream.sniffer.HlsVariant
import okhttp3.Request
import com.fitzy.webstream.network.HttpClients
import com.fitzy.webstream.sniffer.SizeProbe
import com.fitzy.webstream.sniffer.VideoType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.fitzy.webstream.proxy.ProxyNode
import com.fitzy.webstream.proxy.ProxyStore
import com.fitzy.webstream.proxy.ProxyType
import com.fitzy.webstream.proxy.WebViewProxyManager
import com.fitzy.webstream.sniffer.CandidateRegistry
import com.fitzy.webstream.sniffer.VideoCandidate
import com.fitzy.webstream.sniffer.AutoPlayDecision
import com.fitzy.webstream.sniffer.AutoPlayPolicy
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.StateFlow

sealed interface ProxyState {
    data object Off : ProxyState
    data object Connecting : ProxyState
    data class Active(val node: ProxyNode) : ProxyState
    data class Error(val message: String) : ProxyState
}

class BrowserViewModel(app: Application) : AndroidViewModel(app) {
    private val _candidates = MutableStateFlow<List<VideoCandidate>>(emptyList())
    val candidates: StateFlow<List<VideoCandidate>> = _candidates
    val registry = CandidateRegistry { _candidates.value = it }

    private val _proxy = MutableStateFlow<ProxyState>(ProxyState.Off)
    val proxy: StateFlow<ProxyState> = _proxy

    private val _playing = MutableStateFlow<VideoCandidate?>(null)
    val playing: StateFlow<VideoCandidate?> = _playing

    private val manager = WebViewProxyManager()
    private val store = ProxyStore(app)
    private val executor = ContextCompat.getMainExecutor(app)

    private val probing = HashSet<String>()
    private val inFlight = AtomicInteger()
    private val probeTick = MutableStateFlow(0)

    // ---- auto-play ----
    private val _autoPlay = MutableStateFlow(SettingsStore(app).autoPlay)
    val autoPlay: StateFlow<Boolean> = _autoPlay
    private val _chooser = MutableStateFlow(false)
    val chooserRequest: StateFlow<Boolean> = _chooser
    private val _pausePage = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val pausePage: SharedFlow<Unit> = _pausePage.asSharedFlow()
    private var watchJob: Job? = null
    private var autoFired = false

    fun toggleAutoPlay() { _autoPlay.value = !_autoPlay.value; SettingsStore(getApplication()).autoPlay = _autoPlay.value }
    fun consumeChooser() { _chooser.value = false }

    /** Called on every main-frame navigation: reset sniffing and watch the new page for its main video. */
    @OptIn(FlowPreview::class)
    fun onPageStarted() {
        registry.clear()
        watchJob?.cancel(); autoFired = false
        if (!_autoPlay.value) return
        watchJob = viewModelScope.launch {
            withTimeoutOrNull(25_000) {
                // Wait until sniffing and size probes settle, then decide once per page.
                combine(_candidates, probeTick) { l, _ -> l }.debounce(2_000).collect { list ->
                    if (autoFired || _playing.value != null || inFlight.get() > 0) return@collect
                    when (val d = AutoPlayPolicy.decide(list)) {
                        is AutoPlayDecision.Play -> { autoFired = true; _pausePage.tryEmit(Unit); _playing.value = d.candidate }
                        is AutoPlayDecision.Choose -> { autoFired = true; _chooser.value = true }
                        AutoPlayDecision.None -> {}
                    }
                }
            }
        }
    }

    private val settings = SettingsStore(app)
    private val _adEnabled = MutableStateFlow(settings.adBlock)
    val adEnabled: StateFlow<Boolean> = _adEnabled
    private val _blocked = MutableStateFlow(0)
    val blocked: StateFlow<Int> = _blocked
    val shield = AdShield(enabled = { _adEnabled.value }, onBlocked = { _blocked.value = it })

    private val listMgr = AdListManager(app)
    private val _adInfo = MutableStateFlow("")
    val adInfo: StateFlow<String> = _adInfo

    fun refreshAdInfo() { _adInfo.value = "Network rules loaded: ${shield.engine?.ruleCount ?: 0}\n" + listMgr.status() }

    fun updateLists() {
        viewModelScope.launch(Dispatchers.IO) {
            _adInfo.value = "Updating lists…"
            try { if (listMgr.updateIfStale(0)) shield.engine = listMgr.build() } catch (_: Exception) {}
            refreshAdInfo()
        }
    }

    fun toggleAdBlock() { _adEnabled.value = !_adEnabled.value; settings.adBlock = _adEnabled.value }

    init {
        // Seed list first (fast), then refresh community lists in the background.
        viewModelScope.launch(Dispatchers.Default) {
            val mgr = AdListManager(app)
            try { shield.engine = mgr.build() } catch (_: Exception) {}
            try { if (mgr.updateIfStale()) shield.engine = mgr.build() } catch (_: Exception) {}
            refreshAdInfo()
        }
        refreshLibrary()
        viewModelScope.launch { Downloader.tasks.collect { l -> if (l.any { it.state == com.fitzy.webstream.network.DlState.DONE }) refreshLibrary() } }
        // Resolve sizes for newly sniffed videos (through the active proxy so CDN geo rules match).
        viewModelScope.launch {
            _candidates.collect { list ->
                list.forEach { c ->
                    if (c.sizeBytes == null && c.type != VideoType.BLOB && probing.add(CandidateRegistry.normalize(c.url))) {
                        inFlight.incrementAndGet()
                        launch(Dispatchers.IO) {
                            try {
                                val r = SizeProbe(HttpClients.build(activeNode)).probe(c)
                                if (r != null) registry.update(c.url, r.size, r.estimated, r.durationSec)
                            } finally { inFlight.decrementAndGet(); probeTick.value++ }
                        }
                    }
                }
            }
        }
    }

    // ---- bookmarks / history / downloads ----
    private val library = Library(app)
    private val _bookmarks = MutableStateFlow<List<Bookmark>>(emptyList())
    val bookmarks: StateFlow<List<Bookmark>> = _bookmarks
    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val history: StateFlow<List<HistoryEntry>> = _history
    private val _finished = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val finished: StateFlow<List<DownloadRecord>> = _finished
    val downloads = Downloader.tasks
    private var historyQuery = ""

    fun refreshLibrary() {
        viewModelScope.launch(Dispatchers.IO) {
            _bookmarks.value = library.bookmarks()
            _history.value = library.history(historyQuery.ifBlank { null })
            _finished.value = library.downloads()
        }
    }
    private fun io(block: () -> Unit) { viewModelScope.launch(Dispatchers.IO) { block(); refreshLibrary() } }
    fun toggleBookmark(title: String, url: String) = io { if (library.bookmarks().any { it.url == url }) library.removeBookmark(url) else library.addBookmark(title, url) }
    fun renameBookmark(id: Long, title: String) = io { library.renameBookmark(id, title) }
    fun removeBookmark(url: String) = io { library.removeBookmark(url) }
    fun recordVisit(title: String, url: String) = io { library.recordVisit(title, url) }
    fun searchHistory(q: String) { historyQuery = q; refreshLibrary() }
    fun deleteHistory(id: Long) = io { library.deleteHistory(id) }
    fun clearHistory() = io { library.clearHistory() }
    fun deleteDownloadRecord(id: Long) = io { library.deleteDownload(id) }

    // ---- download prep: HLS quality choices ----
    private val _dlVariants = MutableStateFlow<List<HlsVariant>?>(null)
    val dlVariants: StateFlow<List<HlsVariant>?> = _dlVariants

    fun prepareDownload(c: VideoCandidate) {
        _dlVariants.value = null
        if (c.type != VideoType.HLS) { _dlVariants.value = emptyList(); return }
        viewModelScope.launch(Dispatchers.IO) {
            _dlVariants.value = try {
                val rq = Request.Builder().url(c.url).apply { c.headers.forEach { (k, v) -> header(k, v) } }.build()
                val text = HttpClients.build(activeNode).newCall(rq).execute().use { if (it.isSuccessful) it.peekBody(2_000_000).string() else null }
                if (text != null && HlsParser.isMaster(text)) HlsParser.parseMaster(text, c.url) else emptyList()
            } catch (_: Exception) { emptyList() }
        }
    }

    fun startDownload(c: VideoCandidate, name: String, variantUrl: String?, treeUri: String) {
        Downloader.enqueue(getApplication(), DownloadRequest(c.url, c.type, c.headers, name, treeUri, variantUrl, activeNode))
    }

    // ---- cast ----
    val cast: CastController by lazy { CastController(getApplication()) { HttpClients.build(activeNode) } }

    val savedNode: ProxyNode? get() = store.load()
    val activeNode: ProxyNode? get() = (_proxy.value as? ProxyState.Active)?.node

    fun connect(node: ProxyNode) {
        when {
            !manager.isSupported() -> _proxy.value = ProxyState.Error("This WebView does not support proxy override. Update Android System WebView.")
            node.type == ProxyType.SOCKS5 && node.hasAuth -> _proxy.value = ProxyState.Error("SOCKS5 with username/password is not supported yet.")
            else -> {
                _proxy.value = ProxyState.Connecting
                store.save(node)
                manager.apply(node, executor) { _proxy.value = ProxyState.Active(node) }
            }
        }
    }

    fun disconnect() = manager.clear(executor) { _proxy.value = ProxyState.Off }

    fun play(c: VideoCandidate?) { _playing.value = c }

    override fun onCleared() { manager.clear(executor) {} }
}
