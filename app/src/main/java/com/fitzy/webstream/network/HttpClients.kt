package com.fitzy.webstream.network

import com.fitzy.webstream.proxy.ProxyNode
import com.fitzy.webstream.proxy.ProxyType
import okhttp3.Credentials
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy

object HttpClients {
    /** OkHttp client routed through [node] (used by the player so playback follows the geo-route). */
    fun build(node: ProxyNode?): OkHttpClient {
        val b = OkHttpClient.Builder()
        if (node != null) {
            val type = if (node.type == ProxyType.SOCKS5) Proxy.Type.SOCKS else Proxy.Type.HTTP
            b.proxy(Proxy(type, InetSocketAddress.createUnresolved(node.host, node.port)))
            if (node.hasAuth && node.type == ProxyType.HTTP) {
                val cred = Credentials.basic(node.username.orEmpty(), node.password.orEmpty())
                b.proxyAuthenticator { _, resp -> resp.request.newBuilder().header("Proxy-Authorization", cred).build() }
            }
        }
        return b.build()
    }
}
