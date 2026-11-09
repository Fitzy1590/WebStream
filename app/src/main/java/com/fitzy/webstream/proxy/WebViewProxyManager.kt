package com.fitzy.webstream.proxy

import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import java.util.concurrent.Executor

/** WebView-only proxy routing (1b). Fails closed: callers must not browse in proxy mode if unsupported. */
class WebViewProxyManager {
    fun isSupported(): Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)

    fun apply(node: ProxyNode, executor: Executor, onApplied: Runnable) {
        check(isSupported()) { "PROXY_OVERRIDE unsupported" }
        val cfg = ProxyConfig.Builder()
            .addProxyRule(node.proxyRule())
            .addBypassRule("localhost")
            .build()
        ProxyController.getInstance().setProxyOverride(cfg, executor, onApplied)
    }

    fun clear(executor: Executor, onCleared: Runnable) {
        if (!isSupported()) { executor.execute(onCleared); return }
        ProxyController.getInstance().clearProxyOverride(executor, onCleared)
    }
}
