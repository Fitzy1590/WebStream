package com.fitzy.webstream.adblock

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.fitzy.webstream.sniffer.AdBlockList
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Glue between WebView requests and the filter engine. Safe to call from WebView's IO threads. */
class AdShield(private val enabled: () -> Boolean, private val onBlocked: (Int) -> Unit = {}) {
    @Volatile var engine: AdEngine? = null
    private val hosts = AdBlockList()
    private val count = AtomicInteger()
    private val byHost = ConcurrentHashMap<String, AtomicInteger>()

    fun topBlocked(n: Int): List<Pair<String, Int>> =
        byHost.entries.map { it.key to it.value.get() }.sortedByDescending { it.second }.take(n)

    fun intercept(req: WebResourceRequest, pageHost: String?): WebResourceResponse? {
        if (!enabled()) return null
        val url = req.url.toString()
        val host = req.url.host ?: return null
        AdResources.match(url)?.let { return WebResourceResponse(it.mime, "utf-8", ByteArrayInputStream(it.body.toByteArray())) }
        // Main-frame navigations are only blocked for known ad hosts (tab-under redirects), never by generic rules.
        val block = if (req.isForMainFrame) hosts.isBlocked(host)
        else hosts.isBlocked(host) || engine?.decide(RequestInfo(url, host, pageHost, inferType(req))) == Decision.BLOCK
        if (!block) return null
        byHost.getOrPut(host) { AtomicInteger() }.incrementAndGet()
        onBlocked(count.incrementAndGet())
        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

    fun cosmeticScript(host: String?): String = if (!enabled()) "" else CosmeticScript.build(engine?.cosmeticSelectors(host).orEmpty())

    private fun inferType(req: WebResourceRequest): ResType {
        val h = req.requestHeaders
        val accept = h["Accept"].orEmpty()
        val path = req.url.path?.lowercase().orEmpty()
        return when {
            h["X-Requested-With"].equals("XMLHttpRequest", true) -> ResType.XHR
            accept.contains("text/css") || path.endsWith(".css") -> ResType.STYLESHEET
            path.endsWith(".js") || path.endsWith(".mjs") -> ResType.SCRIPT
            accept.startsWith("image/") || Regex("""\.(png|jpe?g|gif|webp|svg|ico|avif)$""").containsMatchIn(path) -> ResType.IMAGE
            Regex("""\.(mp4|webm|m3u8|mpd|mp3|m4a|m4s|ts)$""").containsMatchIn(path) -> ResType.MEDIA
            accept.contains("text/html") -> ResType.SUBDOCUMENT
            else -> ResType.OTHER
        }
    }
}
