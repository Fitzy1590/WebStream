package com.fitzy.webstream.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fitzy.webstream.adblock.AdListManager
import com.fitzy.webstream.adblock.AdShield
import com.fitzy.webstream.data.Bookmark
import com.fitzy.webstream.data.DownloadRecord
import com.fitzy.webstream.data.HistoryEntry
import com.fitzy.webstream.data.Library
import com.fitzy.webstream.data.Playlist
import com.fitzy.webstream.data.PlaylistEntry
import com.fitzy.webstream.data.SettingsStore
import com.fitzy.webstream.network.CastController
import com.fitzy.webstream.network.DlState
import com.fitzy.webstream.network.DownloadRequest
import com.fitzy.webstream.network.Downloader
import com.fitzy.webstream.network.HttpClients
import com.fitzy.webstream.network.UpdateInfo
import com.fitzy.webstream.network.Updater
import com.fitzy.webstream.player.PlayQueue
import com.fitzy.webstream.player.QueueItem
import com.fitzy.webstream.player.deriveTitle
import com.fitzy.webstream.player.persistableHeaders
import com.fitzy.webstream.player.toQueueItem
import com.fitzy.webstream.sniffer.AutoPlayDecision
import com.fitzy.webstream.sniffer.AutoPlayPolicy
import com.fitzy.webstream.sniffer.CandidateRegistry
import com.fitzy.webstream.sniffer.HlsParser
import com.fitzy.webstream.sniffer.HlsVariant
import com.fitzy.webstream.sniffer.SizeProbe
import com.fitzy.webstream.sniffer.VideoCandidate
import com.fitzy.webstream.sniffer.VideoType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.File
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    data class Ready(val info: UpdateInfo, val file: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

class BrowserViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = SettingsStore(app)

    // ---- sniffed videos ----
    private val _candidates = MutableStateFlow<List<VideoCandidate>>(emptyList())
    val candidates: StateFlow<List<VideoCandidate>> = _candidates
    val registry = CandidateRegistry { _candidates.value = it }

    private val _playing = MutableStateFlow<PlayQueue?>(null)
    val playing: StateFlow<PlayQueue?> = _playing
    /** Play one video, or pass null to close the player. */
    fun play(c: VideoCandidate?) { _playing.value = c?.let { PlayQueue(listOf(it.toQueueItem(""))) } }

    private val probing = HashSet<String>()
    private val inFlight = AtomicInteger()
    private val probeTick = MutableStateFlow(0)

    // ---- auto-play ----
    private val _autoPlay = MutableStateFlow(settings.autoPlay)
    val autoPlay: StateFlow<Boolean> = _autoPlay
    private val _chooser = MutableStateFlow(false)
    val chooserRequest: StateFlow<Boolean> = _chooser
    private val _pausePage = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val pausePage: SharedFlow<Unit> = _pausePage.asSharedFlow()
    private var watchJob: Job? = null
    private var autoFired = false

    fun toggleAutoPlay() { _autoPlay.value = !_autoPlay.value; settings.autoPlay = _autoPlay.value }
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
                        is AutoPlayDecision.Play -> { autoFired = true; _pausePage.tryEmit(Unit); play(d.candidate) }
                        is AutoPlayDecision.Choose -> { autoFired = true; _chooser.value = true }
                        AutoPlayDecision.None -> {}
                    }
                }
            }
        }
    }

    // ---- app updates (GitHub Releases) ----
    private val updater = Updater(app)
    private val _update = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val update: StateFlow<UpdateState> = _update
    /** The update dialog is only shown for a manual check, or for a new version found by the daily silent check. */
    private val _updateDialog = MutableStateFlow(false)
    val updateDialog: StateFlow<Boolean> = _updateDialog
    val currentVersion = updater.currentVersion

    fun dismissUpdateDialog() { _updateDialog.value = false }

    fun checkForUpdates(manual: Boolean) {
        if (!manual && System.currentTimeMillis() - settings.lastUpdateCheck < 24 * 3_600_000L) return
        if (_update.value is UpdateState.Checking || _update.value is UpdateState.Downloading) return
        _update.value = UpdateState.Checking
        if (manual) _updateDialog.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val info = updater.check()
                settings.lastUpdateCheck = System.currentTimeMillis()
                when {
                    info == null -> _update.value = UpdateState.UpToDate
                    !manual && info.version == settings.skippedVersion -> _update.value = UpdateState.Idle
                    else -> { _update.value = UpdateState.Available(info); _updateDialog.value = true }
                }
            } catch (e: Exception) {
                _update.value = if (manual) UpdateState.Failed(e.message ?: "Update check failed") else UpdateState.Idle
                if (!manual) _updateDialog.value = false
            }
        }
    }

    fun skipUpdate(info: UpdateInfo) { settings.skippedVersion = info.version; _update.value = UpdateState.Idle; _updateDialog.value = false }

    fun downloadUpdate(info: UpdateInfo) {
        _update.value = UpdateState.Downloading(0)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val f = updater.download(info) { _update.value = UpdateState.Downloading(it) }
                _update.value = UpdateState.Ready(info, f)
                updater.install(f)
            } catch (e: Exception) { _update.value = UpdateState.Failed(e.message ?: "Download failed") }
        }
    }

    fun installUpdate(f: File) { updater.install(f) }

    // ---- ad blocker ----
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
            refreshPlaylists()
        }
    }

    // ---- playlists ----
    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists
    private val _activePlaylist = MutableStateFlow(settings.activePlaylist)
    val activePlaylist: StateFlow<Long> = _activePlaylist
    private val _playlistItems = MutableStateFlow<List<PlaylistEntry>>(emptyList())
    val playlistItems: StateFlow<List<PlaylistEntry>> = _playlistItems
    /** Normalized URLs in the active playlist: lets list rows show "In playlist" without scanning. */
    private val _playlistKeys = MutableStateFlow<Set<String>>(emptySet())
    val playlistKeys: StateFlow<Set<String>> = _playlistKeys
    /** Cookies/Authorization captured at sniff time. Never written to disk; lost when the app closes. */
    private val sessionHeaders = ConcurrentHashMap<String, Map<String, String>>()

    private fun setActive(id: Long) { _activePlaylist.value = id; settings.activePlaylist = id }

    private fun refreshPlaylists() {
        val lists = library.playlists()
        var active = _activePlaylist.value
        if (lists.none { it.id == active }) { active = lists.firstOrNull()?.id ?: -1L; setActive(active) }
        val items = if (active >= 0) library.playlistItems(active) else emptyList()
        _playlists.value = lists
        _playlistItems.value = items
        _playlistKeys.value = items.mapTo(HashSet()) { it.norm }
    }

    /** The active playlist's id, creating a default one the first time something is added (so adding is one tap). */
    private fun ensurePlaylist(): Long {
        val cur = _activePlaylist.value
        if (cur >= 0 && library.playlists().any { it.id == cur }) return cur
        return library.createPlaylist("My playlist").also(::setActive)
    }

    private fun hostOf(url: String) = try { URI(url).host?.removePrefix("www.").orEmpty() } catch (_: Exception) { "" }

    private fun entryOf(c: VideoCandidate, pageTitle: String): PlaylistEntry {
        val norm = CandidateRegistry.normalize(c.url)
        sessionHeaders[norm] = c.headers
        return PlaylistEntry(
            0, norm, deriveTitle(c.url, pageTitle), pageTitle.trim().ifEmpty { hostOf(c.url) }, c.url, c.type.name, c.pageUrl,
            persistableHeaders(c.headers), c.sizeBytes, c.durationSec,
        )
    }

    private fun queueItemOf(e: PlaylistEntry): QueueItem {
        val type = runCatching { VideoType.valueOf(e.type) }.getOrDefault(VideoType.MP4)
        val headers = e.headers + (sessionHeaders[e.norm] ?: emptyMap())
        return QueueItem(VideoCandidate(e.url, type, e.pageUrl, headers, sizeBytes = e.sizeBytes, durationSec = e.durationSec), e.title, e.source)
    }

    /** One-tap add/remove for a found video. */
    fun togglePlaylist(c: VideoCandidate, pageTitle: String) = io {
        val pid = ensurePlaylist()
        val e = entryOf(c, pageTitle)
        if (e.norm in _playlistKeys.value) library.removePlaylistItemByNorm(pid, e.norm) else library.addToPlaylist(pid, listOf(e))
    }

    /** Adds every real video in [list] (skips ads and protected streams) in the order shown. */
    fun addAllToPlaylist(list: List<VideoCandidate>, pageTitle: String) = io {
        val pid = ensurePlaylist()
        library.addToPlaylist(pid, list.filter(AutoPlayPolicy::qualifies).map { entryOf(it, pageTitle) })
    }

    /** Adds pasted direct video links (already classified). */
    fun addLinksToPlaylist(links: List<Pair<String, VideoType>>) = io {
        val pid = ensurePlaylist()
        library.addToPlaylist(pid, links.map { (url, type) -> entryOf(VideoCandidate(url, type), "") })
    }

    fun createPlaylist(name: String) = io { setActive(library.createPlaylist(name.trim().ifBlank { "Playlist" })) }
    fun selectPlaylist(id: Long) { setActive(id); refreshLibrary() }
    fun deletePlaylist(id: Long) = io { library.deletePlaylist(id) }
    fun clearPlaylist() = io { if (_activePlaylist.value >= 0) library.clearPlaylist(_activePlaylist.value) }
    fun removePlaylistItem(id: Long) = io { library.removePlaylistItem(id) }

    /** Plays the active playlist from [start]; the page's own player is paused first. */
    fun playPlaylist(start: Int = 0) {
        val items = _playlistItems.value
        if (items.isEmpty()) return
        _pausePage.tryEmit(Unit)
        _playing.value = PlayQueue(items.map(::queueItemOf), start)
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
                val text = HttpClients.base.newCall(rq).execute().use { if (it.isSuccessful) it.peekBody(2_000_000).string() else null }
                if (text != null && HlsParser.isMaster(text)) HlsParser.parseMaster(text, c.url) else emptyList()
            } catch (_: Exception) { emptyList() }
        }
    }

    fun startDownload(c: VideoCandidate, name: String, variantUrl: String?, treeUri: String, threads: Int) {
        Downloader.enqueue(getApplication(), DownloadRequest(c.url, c.type, c.headers, name, treeUri, variantUrl, threads))
    }

    // ---- cast ----
    val cast: CastController by lazy { CastController(getApplication()) { HttpClients.base } }

    init {
        checkForUpdates(manual = false) // silent, at most once a day
        // Seed list first (fast), then refresh community lists in the background.
        viewModelScope.launch(Dispatchers.Default) {
            val mgr = AdListManager(app)
            try { shield.engine = mgr.build() } catch (_: Exception) {}
            try { if (mgr.updateIfStale()) shield.engine = mgr.build() } catch (_: Exception) {}
            refreshAdInfo()
        }
        refreshLibrary()
        viewModelScope.launch { Downloader.tasks.collect { l -> if (l.any { it.state == DlState.DONE }) refreshLibrary() } }
        // Resolve sizes for newly sniffed videos.
        viewModelScope.launch {
            _candidates.collect { list ->
                list.forEach { c ->
                    if (c.sizeBytes == null && c.type != VideoType.BLOB && probing.add(CandidateRegistry.normalize(c.url))) {
                        inFlight.incrementAndGet()
                        launch(Dispatchers.IO) {
                            try {
                                val r = SizeProbe(HttpClients.base).probe(c)
                                if (r != null) registry.update(c.url, r.size, r.estimated, r.durationSec)
                            } finally { inFlight.decrementAndGet(); probeTick.value++ }
                        }
                    }
                }
            }
        }
    }
}
