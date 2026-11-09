package com.fitzy.webstream.ui

import android.app.Application
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fitzy.webstream.adblock.AdListManager
import com.fitzy.webstream.adblock.AdShield
import com.fitzy.webstream.data.SettingsStore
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
import kotlinx.coroutines.flow.MutableStateFlow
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
        // Resolve sizes for newly sniffed videos (through the active proxy so CDN geo rules match).
        viewModelScope.launch {
            _candidates.collect { list ->
                list.forEach { c ->
                    if (c.sizeBytes == null && c.type != VideoType.BLOB && probing.add(CandidateRegistry.normalize(c.url))) {
                        launch(Dispatchers.IO) {
                            val r = SizeProbe(HttpClients.build(activeNode)).probe(c)
                            if (r != null) registry.update(c.url, r.first, r.second)
                        }
                    }
                }
            }
        }
    }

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
