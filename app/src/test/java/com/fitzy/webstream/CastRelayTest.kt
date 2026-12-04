package com.fitzy.webstream

import com.fitzy.webstream.network.CastRelay
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class CastRelayTest {
    @Test fun relaysRangeWithHeadersAndCors() {
        MockWebServer().use { up ->
            up.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 0-3/10").setHeader("Content-Type", "video/mp4").setBody("abcd"))
            up.start()
            val relay = CastRelay { OkHttpClient() }
            relay.start()
            try {
                val u = relay.urlFor(up.url("/v/file.mp4").toString(), mapOf("Referer" to "https://site.com/"), "127.0.0.1", "video")
                val c = URL(u).openConnection() as HttpURLConnection
                c.setRequestProperty("Range", "bytes=0-3")
                assertEquals(206, c.responseCode)
                assertEquals("*", c.getHeaderField("Access-Control-Allow-Origin"))
                assertEquals("bytes 0-3/10", c.getHeaderField("Content-Range"))
                assertEquals("abcd", c.inputStream.readBytes().decodeToString())
                val seen = up.takeRequest()
                assertEquals("https://site.com/", seen.getHeader("Referer"))
                assertEquals("bytes=0-3", seen.getHeader("Range"))
            } finally { relay.stop() }
        }
    }

    @Test fun rewritesHlsPlaylistThroughRelay() {
        MockWebServer().use { up ->
            up.enqueue(MockResponse().setHeader("Content-Type", "application/vnd.apple.mpegurl").setBody("#EXTM3U\n#EXTINF:4,\nseg1.ts\n#EXT-X-ENDLIST\n"))
            up.start()
            val relay = CastRelay { OkHttpClient() }
            relay.start()
            try {
                val u = relay.urlFor(up.url("/p/index.m3u8").toString(), emptyMap(), "127.0.0.1", "video")
                val body = (URL(u).openConnection() as HttpURLConnection).inputStream.readBytes().decodeToString()
                assertTrue(body, body.contains("http://127.0.0.1:${relay.port}/s/") && body.contains("/seg1.ts"))
                assertTrue(!body.contains(up.hostName + ":" + up.port))
            } finally { relay.stop() }
        }
    }

    @Test fun unknownTokenIs404() {
        val relay = CastRelay { OkHttpClient() }
        relay.start()
        try {
            val c = URL("http://127.0.0.1:${relay.port}/s/deadbeef/x").openConnection() as HttpURLConnection
            assertEquals(404, c.responseCode)
        } finally { relay.stop() }
    }
}
