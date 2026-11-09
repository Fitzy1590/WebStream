package com.fitzy.webstream.sniffer

import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.Uri
import com.fitzy.webstream.adblock.AdShield

/** Observes requests (never modifies, except blocking ad hosts) and reports video candidates. */
open class SnifferWebViewClient(
    private val registry: CandidateRegistry,
    private val shield: AdShield,
    private val userAgent: () -> String?,
) : WebViewClient() {
    @Volatile private var pageUrl: String? = null
    @Volatile private var pageHost: String? = null

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        pageUrl = url
        pageHost = url?.let { Uri.parse(it).host }
        super.onPageStarted(view, url, favicon)
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url.toString()
        shield.intercept(request, pageHost)?.let { return it }
        VideoUrlMatcher.classify(url)?.let { type ->
            registry.add(
                VideoCandidate(
                    url = url,
                    type = type,
                    pageUrl = pageUrl,
                    headers = HeaderCapture.build(pageUrl, userAgent(), CookieManager.getInstance().getCookie(url), request.requestHeaders),
                )
            )
        }
        return null
    }

    private fun injectCosmetic(view: WebView, url: String?) {
        val js = shield.cosmeticScript(url?.let { Uri.parse(it).host })
        if (js.isNotEmpty()) view.evaluateJavascript(js, null)
    }

    override fun onPageCommitVisible(view: WebView, url: String?) {
        injectCosmetic(view, url)
        super.onPageCommitVisible(view, url)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        injectCosmetic(view, url)
        super.onPageFinished(view, url)
    }
}
