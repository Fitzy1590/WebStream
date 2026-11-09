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
