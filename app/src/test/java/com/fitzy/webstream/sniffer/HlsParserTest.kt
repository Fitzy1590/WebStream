package com.fitzy.webstream.sniffer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsParserTest {
    private val master = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=800000,AVERAGE-BANDWIDTH=700000,RESOLUTION=640x360
        low/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
        /hi/index.m3u8
    """.trimIndent()

    @Test fun parsesAndSortsVariantsHighestFirst() {
        val v = HlsParser.parseMaster(master, "https://cdn.x.com/a/master.m3u8")
        assertTrue(HlsParser.isMaster(master))
        assertEquals(listOf(5_000_000L, 800_000L), v.map { it.bandwidth })
        assertEquals("https://cdn.x.com/hi/index.m3u8", v[0].url)
        assertEquals("https://cdn.x.com/a/low/index.m3u8", v[1].url)
        assertEquals(1080, v[0].height)
    }
    @Test fun durationAndEstimate() {
        val media = "#EXTM3U\n#EXTINF:10.0,\na.ts\n#EXTINF:5.5,\nb.ts\n#EXT-X-ENDLIST"
        assertEquals(15.5, HlsParser.mediaDurationSec(media), 0.001)
        assertEquals(1_000_000L, HlsParser.estimateBytes(8_000_000, 1.0 * 1.0).let { it }) // 8 Mbit/s for 1s
    }
}

class HlsMediaTest {
    private val text = """
        #EXTM3U
        #EXT-X-MEDIA-SEQUENCE:7
        #EXT-X-MAP:URI="init.mp4"
        #EXT-X-KEY:METHOD=AES-128,URI="key.bin",IV=0x000102030405060708090a0b0c0d0e0f
        #EXTINF:4.0,
        s1.m4s
        #EXT-X-KEY:METHOD=NONE
        #EXTINF:2.5,
        s2.m4s
        #EXT-X-ENDLIST
    """.trimIndent()

    @Test fun parsesSegmentsKeysAndMap() {
        val m = HlsParser.parseMedia(text, "https://c.com/v/p.m3u8")
        assertTrue(m.ended)
        assertEquals("https://c.com/v/init.mp4", m.mapUrl)
        assertEquals(listOf(7L, 8L), m.segments.map { it.seq })
        assertEquals("https://c.com/v/key.bin", m.segments[0].key!!.uri)
        assertEquals(null, m.segments[1].key)
        assertEquals(16, HlsParser.ivFor(m.segments[0]).size)
        assertEquals(1.toByte(), HlsParser.ivFor(m.segments[0])[1])
    }
    @Test fun ivDefaultsToSequenceNumber() {
        val seg = HlsSegment("u", 1.0, 258L, HlsKey("AES-128", "k", null))
        val iv = HlsParser.ivFor(seg)
        assertEquals(1.toByte(), iv[14]); assertEquals(2.toByte(), iv[15])
    }
    @Test fun rewriteMapsUrisAndAttributes() {
        val out = HlsParser.rewrite(text, "https://c.com/v/p.m3u8") { "R(" + it.substringAfterLast('/') + ")" }
        assertTrue(out.contains("R(s1.m4s)")); assertTrue(out.contains("URI=\"R(init.mp4)\"")); assertTrue(out.contains("URI=\"R(key.bin)\""))
        assertTrue(out.contains("#EXT-X-ENDLIST"))
    }
}
