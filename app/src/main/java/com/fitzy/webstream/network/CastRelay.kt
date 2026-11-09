package com.fitzy.webstream.network

import com.fitzy.webstream.sniffer.HlsParser
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Tiny LAN HTTP relay for casting. TVs fetch streams themselves and can't send Referer/Cookie headers or use the app's
 * geo-proxy; this relay fetches upstream with the captured headers (through the proxy), adds CORS, supports Range, and
 * rewrites HLS playlists so every segment also flows through the relay.
 */
class CastRelay(private val client: () -> OkHttpClient) {
    private class Route(val url: String, val headers: Map<String, String>)

    private val routes = ConcurrentHashMap<String, Route>()
    private val tokens = ConcurrentHashMap<String, String>() // upstream url -> token
    private val pool = Executors.newCachedThreadPool()
    @Volatile private var server: ServerSocket? = null

    val port: Int get() = server?.localPort ?: 0

    @Synchronized
    fun start() {
        if (server != null) return
        val s = ServerSocket(0)
        server = s
        pool.execute { while (!s.isClosed) try { val c = s.accept(); pool.execute { handle(c) } } catch (_: Exception) {} }
    }

    @Synchronized
    fun stop() { try { server?.close() } catch (_: Exception) {}; server = null; routes.clear(); tokens.clear() }

    fun register(url: String, headers: Map<String, String>): String =
        tokens.getOrPut(url) { UUID.randomUUID().toString().replace("-", "").take(16).also { routes[it] = Route(url, headers) } }

    /** Relay URL the TV should load for [url]; ends with the original file name so receivers can sniff the type. */
    fun urlFor(url: String, headers: Map<String, String>, host: String, fallbackName: String): String =
        "http://$host:$port/s/${register(url, headers)}/${nameOf(url, fallbackName)}"

    private fun nameOf(url: String, fallback: String) = url.substringBefore('?').substringAfterLast('/').ifEmpty { fallback }

    private fun handle(sock: Socket) = sock.use { s ->
        try {
            s.soTimeout = 30_000
            val input = BufferedInputStream(s.getInputStream())
            val out = s.getOutputStream()
            val reqLine = readLine(input) ?: return
            val parts = reqLine.split(' ')
            val method = parts[0]; val path = parts.getOrNull(1) ?: return
            val h = HashMap<String, String>()
            while (true) { val l = readLine(input) ?: break; if (l.isEmpty()) break; h[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':').trim() }
            if (method == "OPTIONS") { writeHead(out, 204, "No Content", emptyMap()); return }
            val token = Regex("^/s/([0-9a-f]+)/").find(path)?.groupValues?.get(1)
            val route = token?.let { routes[it] }
            if (route == null) { writeHead(out, 404, "Not Found", mapOf("Content-Length" to "0")); return }

            val rb = Request.Builder().url(route.url).apply {
                route.headers.forEach { (k, v) -> header(k, v) }
                h["range"]?.let { header("Range", it) }
                if (method == "HEAD") head()
            }
            client().newCall(rb.build()).execute().use { r ->
                val ct = r.header("Content-Type").orEmpty()
                val isPlaylist = r.isSuccessful && (ct.contains("mpegurl", true) || route.url.substringBefore('?').endsWith(".m3u8", true))
                if (isPlaylist && method == "GET") {
                    val host = h["host"] ?: "localhost:$port"
                    val text = HlsParser.rewrite(r.body!!.string(), route.url) { u -> "http://$host/s/${register(u, route.headers)}/${nameOf(u, "seg")}" }
                    val bytes = text.toByteArray()
                    writeHead(out, 200, "OK", mapOf("Content-Type" to "application/vnd.apple.mpegurl", "Content-Length" to bytes.size.toString()))
                    out.write(bytes)
                } else {
                    val hd = LinkedHashMap<String, String>()
                    hd["Content-Type"] = ct.ifEmpty { "application/octet-stream" }
                    r.header("Content-Length")?.let { hd["Content-Length"] = it }
                    r.header("Content-Range")?.let { hd["Content-Range"] = it }
                    hd["Accept-Ranges"] = "bytes"
                    writeHead(out, r.code, r.message.ifEmpty { "OK" }, hd)
                    if (method != "HEAD") r.body?.byteStream()?.use { it.copyTo(out) }
                }
                out.flush()
            }
        } catch (_: Exception) { /* client went away */ }
    }

    private fun writeHead(out: OutputStream, code: Int, msg: String, headers: Map<String, String>) {
        val sb = StringBuilder("HTTP/1.1 $code $msg\r\n")
        headers.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: *\r\nAccess-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
        sb.append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\nConnection: close\r\n\r\n")
        out.write(sb.toString().toByteArray())
    }

    private fun readLine(i: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = i.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 16_384) return null
        }
    }

    companion object {
        /** The phone's LAN address (what the TV can reach). */
        fun localIp(): String? = try {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .sortedByDescending { it.name.startsWith("wlan") }
                .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }?.hostAddress
        } catch (_: Exception) { null }
    }
}
