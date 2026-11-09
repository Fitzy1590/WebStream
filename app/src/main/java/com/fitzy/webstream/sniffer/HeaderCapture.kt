package com.fitzy.webstream.sniffer

import java.net.URI

/** Builds the header set forwarded with a candidate (2b). */
object HeaderCapture {
    fun build(
        pageUrl: String?,
        userAgent: String?,
        cookie: String?,
        requestHeaders: Map<String, String> = emptyMap(),
    ): Map<String, String> {
        val req = requestHeaders.mapKeys { it.key.lowercase() }
        val out = LinkedHashMap<String, String>()
        (req["referer"] ?: pageUrl)?.let { out["Referer"] = it }
        (req["user-agent"] ?: userAgent)?.let { out["User-Agent"] = it }
        (req["cookie"] ?: cookie)?.takeIf { it.isNotBlank() }?.let { out["Cookie"] = it }
        (req["origin"] ?: pageUrl?.let(::origin))?.let { out["Origin"] = it }
        req["authorization"]?.let { out["Authorization"] = it }
        return out
    }

    fun origin(url: String): String? = try {
        val u = URI(url)
        if (u.scheme == null || u.host == null) null
        else "${u.scheme}://${u.host}" + if (u.port != -1) ":${u.port}" else ""
    } catch (_: Exception) { null }
}
