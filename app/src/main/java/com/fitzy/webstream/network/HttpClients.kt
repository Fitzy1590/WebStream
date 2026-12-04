package com.fitzy.webstream.network

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.util.concurrent.TimeUnit

object HttpClients {
    /** Shared client (HTTP/2) for sniffing, playback and casting. */
    val base: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    /**
     * Download client. HTTP/1.1 only on purpose: HTTP/2 would multiplex every parallel range request over ONE
     * connection, defeating per-connection CDN throttling. With HTTP/1.1 each thread gets its own TCP connection.
     */
    fun fast(threads: Int): OkHttpClient = base.newBuilder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectionPool(ConnectionPool(threads.coerceIn(2, 64), 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .build()
}
