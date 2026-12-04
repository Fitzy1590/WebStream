package com.fitzy.webstream.data

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import com.fitzy.webstream.player.PlayerCache

/** Wipes browsing state: cookies, web storage, WebView cache and the media cache. */
object SessionCleaner {
    fun clearGlobal(context: Context) {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        PlayerCache.clear(context)
    }

    fun clearWebView(webView: WebView) {
        webView.clearCache(true)
        webView.clearHistory()
        webView.clearFormData()
    }
}
