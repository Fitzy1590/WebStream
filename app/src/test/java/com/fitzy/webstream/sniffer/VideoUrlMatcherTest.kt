package com.fitzy.webstream.sniffer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoUrlMatcherTest {
    @Test fun extensions() {
        assertEquals(VideoType.HLS, VideoUrlMatcher.classify("https://a.com/v/master.m3u8?x=1"))
        assertEquals(VideoType.DASH, VideoUrlMatcher.classify("https://a.com/v/stream.MPD"))
        assertEquals(VideoType.MP4, VideoUrlMatcher.classify("https://a.com/v/clip.mp4#t=5"))
        assertEquals(VideoType.WEBM, VideoUrlMatcher.classify("https://a.com/clip.webm"))
    }
    @Test fun segmentsAndNonVideoRejected() {
        assertNull(VideoUrlMatcher.classify("https://a.com/v/seg-12.ts"))
        assertNull(VideoUrlMatcher.classify("https://a.com/v/chunk_3.m4s"))
        assertNull(VideoUrlMatcher.classify("https://a.com/v/init.mp4"))
        assertNull(VideoUrlMatcher.classify("https://a.com/app.js"))
        assertNull(VideoUrlMatcher.classify("ftp://a.com/x.mp4"))
    }
    @Test fun mimeAndQueryHints() {
        assertEquals(VideoType.HLS, VideoUrlMatcher.classify("https://a.com/x", "application/vnd.apple.mpegurl; charset=utf-8"))
        assertEquals(VideoType.HLS, VideoUrlMatcher.classify("https://a.com/get?format=m3u8"))
        assertEquals(VideoType.BLOB, VideoUrlMatcher.classify("blob:https://a.com/uuid"))
    }
}
