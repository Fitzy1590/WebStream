package com.fitzy.webstream.sniffer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeaderAndAdBlockTest {
    @Test fun headersFallBackToPageContext() {
        val h = HeaderCapture.build("https://site.com:8443/watch?v=1", "UA/1", "a=b")
        assertEquals("https://site.com:8443/watch?v=1", h["Referer"])
        assertEquals("UA/1", h["User-Agent"])
        assertEquals("a=b", h["Cookie"])
        assertEquals("https://site.com:8443", h["Origin"])
        assertNull(h["Authorization"])
    }
    @Test fun requestHeadersWinCaseInsensitive() {
        val h = HeaderCapture.build("https://p.com/", "UA", null, mapOf("referer" to "https://r.com/", "AUTHORIZATION" to "Bearer z"))
        assertEquals("https://r.com/", h["Referer"])
        assertEquals("Bearer z", h["Authorization"])
        assertNull(h["Cookie"])
    }
    @Test fun adBlockMatchesSubdomains() {
        val b = AdBlockList(listOf("ads.com"))
        assertTrue(b.isBlocked("x.y.ads.com"))
        assertTrue(b.isBlocked("ads.com"))
        assertFalse(b.isBlocked("notads.com"))
        assertFalse(b.isBlocked("com"))
        assertFalse(b.isBlocked(null))
    }
    @Test fun parsesHostsFile() {
        val b = AdBlockList.parse("# c\n0.0.0.0 bad.net\n\nevil.org # x\n")
        assertTrue(b.isBlocked("bad.net")); assertTrue(b.isBlocked("evil.org"))
    }
}
