package com.fitzy.webstream

import com.fitzy.webstream.player.QueueWindow
import com.fitzy.webstream.player.deriveTitle
import com.fitzy.webstream.player.parseVideoLinks
import com.fitzy.webstream.player.persistableHeaders
import com.fitzy.webstream.sniffer.VideoType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayQueueTest {
    // ---- window ----
    @Test fun initialWindowIsClampedToTheEnd() {
        assertEquals(0..2, QueueWindow.initial(0, 100))
        assertEquals(98..99, QueueWindow.initial(98, 100))
        assertEquals(0..0, QueueWindow.initial(0, 1))
    }

    @Test fun appendsOnlyWhenRunningLowOnLookahead() {
        // window [10,11,12], playing local 0 -> two ahead already
        assertNull(QueueWindow.append(10, 3, 0, 100))
        // moved to local 1 -> one ahead: top up with the next three
        assertEquals(13..15, QueueWindow.append(10, 3, 1, 100))
    }

    @Test fun appendStopsAtEndOfQueue() {
        assertNull(QueueWindow.append(97, 3, 2, 100))        // window already reaches the last item
        assertEquals(99..99, QueueWindow.append(96, 3, 1, 100))
    }

    @Test fun trimKeepsTwoPlayedItems() {
        assertEquals(0, QueueWindow.trim(2))
        assertEquals(3, QueueWindow.trim(5))
    }

    @Test fun longPlaylistNeverLoadsMoreThanAHandfulOfSources() {
        // Simulate playing straight through 500 items: the loaded window must stay small and always have the next item.
        val total = 500
        var start = 0
        var loaded = QueueWindow.initial(0, total).count()
        var maxLoaded = loaded
        for (g in 0 until total) {
            val local = g - start
            QueueWindow.append(start, loaded, local, total)?.let { loaded += it.count() }
            val trim = QueueWindow.trim(local); start += trim; loaded -= trim
            maxLoaded = maxOf(maxLoaded, loaded)
            if (g < total - 1) assert(g + 1 < start + loaded) { "next item not queued at $g" }
        }
        assert(maxLoaded <= 8) { "window grew to $maxLoaded" }
    }

    // ---- titles ----
    @Test fun usesMeaningfulFileName() {
        assertEquals("My Show S01E03 1080p", deriveTitle("https://cdn.x.com/v/My_Show_S01E03_1080p.mp4?token=abc", "Page"))
        assertEquals("Ünï cødé", deriveTitle("https://x.com/%C3%9Cn%C3%AF%20c%C3%B8d%C3%A9.mp4", ""))
    }

    @Test fun genericOrOpaqueNamesFallBackToPageTitle() {
        assertEquals("Watch Cats", deriveTitle("https://x.com/a/master.m3u8", " Watch Cats "))
        assertEquals("Watch Cats", deriveTitle("https://x.com/a/9f8e7d6c5b4a39281716.mp4", "Watch Cats"))
        assertEquals("Watch Cats", deriveTitle("https://x.com/a/123456.mp4", "Watch Cats"))
        assertEquals("x.com", deriveTitle("https://www.x.com/a/index.m3u8", ""))
    }

    // ---- pasted links ----
    @Test fun parsesDirectVideoLinksAndCountsTheRest() {
        val r = parseVideoLinks(
            """
            https://a.com/1.mp4
            https://a.com/2.m3u8?x=1   https://a.com/1.mp4
            https://a.com/page.html
            not a link
            blob:https://a.com/uuid
            """.trimIndent()
        )
        assertEquals(listOf("https://a.com/1.mp4" to VideoType.MP4, "https://a.com/2.m3u8?x=1" to VideoType.HLS), r.videos)
        assertEquals(5, r.ignored) // page.html, "not", "a", "link", blob
    }

    @Test fun dedupesVolatileTokensInPastedLinks() {
        val r = parseVideoLinks("https://a.com/v.mp4?token=1\nhttps://a.com/v.mp4?token=2")
        assertEquals(1, r.videos.size)
    }

    // ---- headers on disk ----
    @Test fun secretsNeverPersist() {
        val h = mapOf("Referer" to "https://a.com", "Cookie" to "s=1", "authorization" to "Bearer x", "User-Agent" to "UA")
        assertEquals(mapOf("Referer" to "https://a.com", "User-Agent" to "UA"), persistableHeaders(h))
    }
}
