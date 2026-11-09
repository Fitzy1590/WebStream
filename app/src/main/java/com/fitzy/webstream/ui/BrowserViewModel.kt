package com.fitzy.webstream.ui

import android.app.Application
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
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
