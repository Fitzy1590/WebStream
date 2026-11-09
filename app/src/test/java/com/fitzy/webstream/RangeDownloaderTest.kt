package com.fitzy.webstream

import com.fitzy.webstream.network.HttpClients
import com.fitzy.webstream.network.RangeDownloader
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicLong

class RangeDownloaderTest {
    private val data = ByteArray(1_000_003) { (it * 31 + it / 7).toByte() }

    private fun server(ranged: Boolean = true) = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val r = request.getHeader("Range")
                if (!ranged || r == null) return MockResponse().setBody(Buffer().write(data))
                val (a, b) = r.removePrefix("bytes=").split('-').map { it.toLong() }
                val end = minOf(b, data.size - 1L)
                return MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes $a-$end/${data.size}")
                    .setBody(Buffer().write(data, a.toInt(), (end - a + 1).toInt()))
            }
        }
        start()
    }

    @Test fun parallelChunksReassembleExactly() = runBlocking<Unit> {
        server().use { s ->
            val dl = RangeDownloader(HttpClients.fast(6), chunkBytes = 50_000)
            val probe = dl.probe(s.url("/f.mp4").toString(), emptyMap())
            assertNotNull(probe); assertTrue(probe!!.ranged); assertEquals(data.size.toLong(), probe.total)
            val f = File.createTempFile("rdtest", ".bin")
            val counted = AtomicLong()
            RandomAccessFile(f, "rw").channel.use { ch -> dl.download(s.url("/f.mp4").toString(), mapOf("Referer" to "https://x/"), probe.total, 6, ch) { counted.addAndGet(it) } }
            assertArrayEquals(data, f.readBytes())
            assertEquals(data.size.toLong(), counted.get())
            f.delete()
        }
    }

    @Test fun probeDetectsServersWithoutRangeSupport() {
        server(ranged = false).use { s ->
            val p = RangeDownloader(HttpClients.fast(2)).probe(s.url("/f.mp4").toString(), emptyMap())
            assertEquals(false, p!!.ranged)
        }
    }

    @Test fun forwardsHeadersOnEveryChunk() = runBlocking<Unit> {
        server().use { s ->
            val dl = RangeDownloader(HttpClients.fast(3), chunkBytes = 400_000)
            val f = File.createTempFile("rdtest", ".bin")
            RandomAccessFile(f, "rw").channel.use { ch -> dl.download(s.url("/f.mp4").toString(), mapOf("Referer" to "https://site/"), data.size.toLong(), 3, ch) {} }
            repeat(s.requestCount) { assertEquals("https://site/", s.takeRequest().getHeader("Referer")) }
            f.delete()
        }
    }
}
