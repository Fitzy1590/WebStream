package com.fitzy.webstream.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdEngineTest {
    private fun engine(vararg rules: String) = AdEngine().apply { rules.forEach(::addLine) }
    private fun req(url: String, page: String? = "site.com", type: ResType = ResType.OTHER) =
        RequestInfo(url, url.substringAfter("://").substringBefore('/').substringBefore('?'), page, type)

    @Test fun hostAnchor() {
        val e = engine("||ads.example.com^")
        assertEquals(Decision.BLOCK, e.decide(req("https://ads.example.com/x.js")))
        assertEquals(Decision.BLOCK, e.decide(req("https://sub.ads.example.com/x")))
        assertEquals(Decision.ALLOW, e.decide(req("https://example.com/ads")))
        assertEquals(Decision.ALLOW, e.decide(req("https://notads.example.com/")))
    }
    @Test fun thirdPartyOption() {
        val e = engine("||tracker.net^\$third-party")
        assertEquals(Decision.BLOCK, e.decide(req("https://tracker.net/p.gif", page = "site.com")))
        assertEquals(Decision.ALLOW, e.decide(req("https://tracker.net/p.gif", page = "tracker.net")))
        assertEquals(Decision.ALLOW, e.decide(req("https://cdn.tracker.net/p.gif", page = "www.tracker.net")))
    }
    @Test fun exceptionsAndImportant() {
        val e = engine("||cdn.com/ads/", "@@||cdn.com/ads/ok.js", "||bad.com^\$important", "@@||bad.com^")
        assertEquals(Decision.BLOCK, e.decide(req("https://cdn.com/ads/a.js")))
        assertEquals(Decision.ALLOW, e.decide(req("https://cdn.com/ads/ok.js")))
        assertEquals(Decision.BLOCK, e.decide(req("https://bad.com/x")))
    }
    @Test fun wildcardsSeparatorsAndAnchors() {
        val e = engine("/banner/*/img^", "|https://x.org/promo|")
        assertEquals(Decision.BLOCK, e.decide(req("https://a.com/banner/300/img?x=1")))
        assertEquals(Decision.ALLOW, e.decide(req("https://a.com/banner/300/imgs")))
        assertEquals(Decision.BLOCK, e.decide(req("https://x.org/promo")))
        assertEquals(Decision.ALLOW, e.decide(req("https://x.org/promo/more")))
    }
    @Test fun typeAndDomainOptions() {
        val e = engine("/track.js\$script,domain=a.com|~b.a.com")
        assertEquals(Decision.BLOCK, e.decide(req("https://z.com/track.js", page = "a.com", type = ResType.SCRIPT)))
        assertEquals(Decision.ALLOW, e.decide(req("https://z.com/track.js", page = "a.com", type = ResType.IMAGE)))
        assertEquals(Decision.ALLOW, e.decide(req("https://z.com/track.js", page = "b.a.com", type = ResType.SCRIPT)))
        assertEquals(Decision.ALLOW, e.decide(req("https://z.com/track.js", page = "other.com", type = ResType.SCRIPT)))
    }
    @Test fun regexRule() {
        val e = engine("/\\/ads\\d+\\.js/")
        assertEquals(Decision.BLOCK, e.decide(req("https://a.com/ads42.js")))
        assertEquals(Decision.ALLOW, e.decide(req("https://a.com/ads.js")))
    }
    @Test fun unsupportedAndCommentsIgnored() {
        val e = engine("! comment", "[Adblock Plus 2.0]", "||x.com^\$redirect=noop.js", "||y.com^\$popup", "")
        assertEquals(0, e.ruleCount)
    }
    @Test fun cosmetic() {
        val e = engine("##.ad-box", "site.com##div.promo", "site.com#@#.ad-box", "##a:-abp-has(b)", "~site.com##.x")
        assertEquals(listOf(".ad-box"), e.cosmeticSelectors("other.com"))
        assertEquals(listOf("div.promo"), e.cosmeticSelectors("www.site.com"))
    }
    @Test fun cosmeticScriptQuotesSafely() {
        val js = CosmeticScript.build(listOf("a[href=\"x\"]", ".b"))
        assertTrue(js.contains("\\\"x\\\"")); assertEquals("", CosmeticScript.build(emptyList()))
    }
    @Test fun resourceStubs() {
        assertTrue(AdResources.match("https://imasdk.googleapis.com/js/sdkloader/ima3.js")!!.body.contains("google.ima"))
        assertNotNull(AdResources.match("https://securepubads.g.doubleclick.net/tag/js/gpt.js"))
        assertNull(AdResources.match("https://example.com/app.js"))
    }
    @Test fun registrableDomain() {
        assertEquals("example.co.uk", Domains.registrable("a.b.example.co.uk"))
        assertEquals("example.com", Domains.registrable("www.example.com"))
    }
}

class AdResourcesVastTest {
    @Test fun vastAndVmapGetEmptyDocuments() {
        assertTrue(AdResources.match("https://ads.x.com/vast.xml?id=1")!!.body.contains("<VAST"))
        assertTrue(AdResources.match("https://ads.x.com/get?type=vast")!!.body.contains("<VAST"))
        assertTrue(AdResources.match("https://ads.x.com/vmap.xml")!!.body.contains("VMAP"))
        assertNull(AdResources.match("https://example.com/vastness.html"))
    }
}
