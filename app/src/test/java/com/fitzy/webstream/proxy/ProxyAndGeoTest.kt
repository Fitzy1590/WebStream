package com.fitzy.webstream.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyAndGeoTest {
    private fun node(type: ProxyType = ProxyType.HTTP, host: String = "1.2.3.4", port: Int = 8080, pw: String? = "secret") =
        ProxyNode("1", "US-1", "US", type, host, port, "user", pw)

    @Test fun proxyRules() {
        assertEquals("http://1.2.3.4:8080", node().proxyRule())
        assertEquals("socks5://1.2.3.4:8080", node(ProxyType.SOCKS5).proxyRule())
        assertEquals("http://[::1]:8080", node(host = "::1").proxyRule())
    }
    @Test fun toStringRedactsCredentials() {
        val s = node().toString()
        assertFalse(s.contains("secret")); assertFalse(s.contains("user@")); assertTrue(s.contains("auth=***"))
    }
    @Test(expected = IllegalArgumentException::class) fun rejectsBadPort() { node(port = 0) }
    @Test(expected = IllegalArgumentException::class) fun rejectsBadHost() { node(host = "a b") }

    @Test fun geoTable() {
        val us = GeoTable["us"]; assertNotNull(us)
        assertEquals("🇺🇸", us!!.flag)
        assertNull(GeoTable["ZZ"])
        assertTrue(GeoTable.all.all { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 })
    }
    @Test fun scriptsContainTargetValues() {
        val js = PageScripts.geoSpoof(GeoTable["JP"]!!)
        assertTrue(js.contains("35.676200")); assertTrue(js.contains("Asia/Tokyo")); assertTrue(js.contains("ja-JP"))
        assertTrue(PageScripts.WEBRTC_GUARD.contains("relay"))
    }
}
