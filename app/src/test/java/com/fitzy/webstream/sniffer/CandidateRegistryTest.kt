package com.fitzy.webstream.sniffer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateRegistryTest {
    private fun c(url: String, t: VideoType, ts: Long = 0, h: Map<String, String> = emptyMap()) =
        VideoCandidate(url, t, foundAtMs = ts, headers = h)

    @Test fun dedupeIgnoresVolatileParams() {
        val r = CandidateRegistry()
        assertTrue(r.add(c("https://a.com/v.mp4?token=1&id=7", VideoType.MP4)))
        assertFalse(r.add(c("https://A.com/v.mp4?id=7&token=2", VideoType.MP4)))
        assertTrue(r.add(c("https://a.com/v.mp4?id=8", VideoType.MP4)))
        assertEquals(2, r.size)
    }
    @Test fun ranksManifestsFirstThenNewest() {
        val r = CandidateRegistry()
        r.add(c("https://a.com/a.mp4", VideoType.MP4, 1))
        r.add(c("https://a.com/b.mp4", VideoType.MP4, 5))
        r.add(c("https://a.com/m.m3u8", VideoType.HLS, 0))
        assertEquals(listOf("m.m3u8", "b.mp4", "a.mp4"), r.snapshot().map { it.url.substringAfterLast('/') })
    }
    @Test fun keepsRicherHeaders() {
        val r = CandidateRegistry()
        r.add(c("https://a.com/v.mp4", VideoType.MP4))
        r.add(c("https://a.com/v.mp4", VideoType.MP4, h = mapOf("Referer" to "x")))
        assertEquals("x", r.snapshot().single().headers["Referer"])
    }
}

class CandidateRegistrySizeTest {
    @Test fun largestFirstAndSizeSurvivesClear() {
        val r = CandidateRegistry()
        r.add(VideoCandidate("https://a.com/small.mp4", VideoType.MP4))
        r.add(VideoCandidate("https://a.com/big.mp4", VideoType.MP4))
        r.add(VideoCandidate("https://a.com/m.m3u8", VideoType.HLS))
        r.update("https://a.com/small.mp4", 1_000, false)
        r.update("https://a.com/big.mp4", 9_000_000, false)
        r.update("https://a.com/m.m3u8", 500_000, true)
        assertEquals(listOf("big.mp4", "m.m3u8", "small.mp4"), r.snapshot().map { it.url.substringAfterLast('/') })
        r.clear(); r.add(VideoCandidate("https://a.com/big.mp4", VideoType.MP4))
        assertEquals(9_000_000L, r.snapshot().single().sizeBytes)
    }
}
