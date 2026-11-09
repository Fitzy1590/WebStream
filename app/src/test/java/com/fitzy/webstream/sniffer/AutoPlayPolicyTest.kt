package com.fitzy.webstream.sniffer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPlayPolicyTest {
    private fun c(url: String, t: VideoType, size: Long? = null, dur: Double? = null) =
        VideoCandidate(url, t, sizeBytes = size, durationSec = dur)
    private val MB = 1_000_000L

    @Test fun singleLargeFilePlays() {
        val d = AutoPlayPolicy.decide(listOf(c("https://a.com/v.mp4", VideoType.MP4, 400 * MB)))
        assertEquals("https://a.com/v.mp4", (d as AutoPlayDecision.Play).candidate.url)
    }
    @Test fun adClipsAndBlobsIgnored() {
        assertEquals(AutoPlayDecision.None, AutoPlayPolicy.decide(listOf(
            c("https://a.com/ad.mp4", VideoType.MP4, 1 * MB), c("blob:https://a.com/x", VideoType.BLOB),
            c("https://a.com/short.m3u8", VideoType.HLS, 5 * MB, 30.0))))
    }
    @Test fun clearWinnerBeatsPreviewClip() {
        val d = AutoPlayPolicy.decide(listOf(
            c("https://a.com/trailer.mp4", VideoType.MP4, 12 * MB),
            c("https://cdn.a.com/main.m3u8", VideoType.HLS, 900 * MB, 3600.0)))
        assertTrue((d as AutoPlayDecision.Play).candidate.url.endsWith("main.m3u8"))
    }
    @Test fun similarSizesAskUser() {
        val d = AutoPlayPolicy.decide(listOf(
            c("https://a.com/1.mp4", VideoType.MP4, 300 * MB), c("https://a.com/2.mp4", VideoType.MP4, 260 * MB)))
        assertEquals(2, (d as AutoPlayDecision.Choose).options.size)
    }
    @Test fun masterAndVariantOfSameStreamCollapse() {
        val d = AutoPlayPolicy.decide(listOf(
            c("https://cdn.a.com/master.m3u8", VideoType.HLS, 800 * MB, 3600.0),
            c("https://cdn.a.com/720/index.m3u8", VideoType.HLS, null, 3600.2)))
        assertTrue(d is AutoPlayDecision.Play)
    }
    @Test fun loneUnsizedProgressiveIsNotGuessed() {
        assertTrue(AutoPlayPolicy.decide(listOf(c("https://a.com/v.mp4", VideoType.MP4))) is AutoPlayDecision.Choose)
    }
    @Test fun loneManifestWithoutInfoPlays() {
        assertTrue(AutoPlayPolicy.decide(listOf(c("https://a.com/v.mpd", VideoType.DASH))) is AutoPlayDecision.Play)
    }
}
