package com.fitzy.webstream.sniffer

import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream

/** Observes requests (never modifies, except blocking ad hosts) and reports video candidates. */
open class SnifferWebViewClient(
    private val registry: CandidateRegistry,
    private val adBlock: AdBlockList = AdBlockList(),
    private val userAgent: () -> String?,
) : WebViewClient() {
    @Volatile private var pageUrl: String? = null

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        pageUrl = url
        super.onPageStarted(view, url, favicon)
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url.toString()
        if (adBlock.isBlocked(request.url.host)) {
            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
        }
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
}
