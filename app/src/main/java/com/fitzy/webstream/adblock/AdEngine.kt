package com.fitzy.webstream.adblock

/** ABP/uBO-syntax filter engine: indexed network rules + cosmetic selectors. Build fully, then publish read-only. */
class AdEngine {
    private class Index {
        val host = HashMap<String, MutableList<NetworkRule>>()
        val token = HashMap<String, MutableList<NetworkRule>>()
        val generic = ArrayList<NetworkRule>()
    }

    private val block = Index()
    private val allow = Index()
    private val cosGeneric = LinkedHashSet<String>()
    private val cosGenericExc = HashSet<String>()
    private val cosSpecific = HashMap<String, LinkedHashSet<String>>()
    private val cosSpecificExc = HashMap<String, HashSet<String>>()
    var ruleCount = 0; private set

    fun addLines(lines: Sequence<String>) { for (l in lines) addLine(l) }

    fun addLine(line: String) {
        if (addCosmetic(line.trim())) return
        val r = NetworkRule.parse(line) ?: return
        index(if (r.exception) allow else block, r)
        ruleCount++
    }

    // ---- network ----
    private fun index(ix: Index, r: NetworkRule) {
        if (r.hostAnchor && !r.isRegex) {
            val key = r.pattern.takeWhile { it !in "^/*?:|" }
            val next = r.pattern.getOrNull(key.length)
            if (key.contains('.') && (next == null || next in "^/?:|")) { ix.host.getOrPut(key) { ArrayList(2) } += r; return }
        }
        val tok = if (r.isRegex) null else bestToken(r)
        if (tok != null) ix.token.getOrPut(tok) { ArrayList(2) } += r else ix.generic += r
    }

    /** Longest alphanumeric run that is fully delimited inside the pattern, so URL tokenisation is a safe lookup key. */
    private fun bestToken(r: NetworkRule): String? {
        val p = r.pattern
        var best: String? = null
        var i = 0
        while (i < p.length) {
            if (!p[i].isLetterOrDigit()) { i++; continue }
            var j = i
            while (j < p.length && p[j].isLetterOrDigit()) j++
            val leftOk = if (i == 0) (r.startAnchor || r.hostAnchor && false) else p[i - 1] != '*'
            val rightOk = if (j == p.length) r.endAnchor else p[j] != '*'
            if (leftOk && rightOk && j - i >= 3 && (best == null || j - i > best.length)) best = p.substring(i, j)
            i = j
        }
        return best
    }

    fun decide(r: RequestInfo): Decision {
        val url = r.url.lowercase()
        val third = r.pageHost != null && Domains.registrable(r.host) != Domains.registrable(r.pageHost)
        var hit: NetworkRule? = null
        scan(block, r, url) { if (it.matches(r, third, url)) { hit = it; true } else false }
        val h = hit ?: return Decision.ALLOW
        if (h.important) return Decision.BLOCK
        val allowed = scan(allow, r, url) { it.matches(r, third, url) }
        return if (allowed) Decision.ALLOW else Decision.BLOCK
    }

    private inline fun scan(ix: Index, r: RequestInfo, url: String, test: (NetworkRule) -> Boolean): Boolean {
        var h = r.host.lowercase()
        while (true) {
            ix.host[h]?.forEach { if (test(it)) return true }
            val dot = h.indexOf('.'); if (dot < 0) break
            h = h.substring(dot + 1)
        }
        var i = 0
        while (i < url.length) {
            if (!url[i].isLetterOrDigit()) { i++; continue }
            var j = i; while (j < url.length && url[j].isLetterOrDigit()) j++
            if (j - i >= 3) ix.token[url.substring(i, j)]?.forEach { if (test(it)) return true }
            i = j
        }
        for (g in ix.generic) if (test(g)) return true
        return false
    }

    // ---- cosmetic ----
    private val PROCEDURAL = listOf(":-abp-", ":xpath", ":matches-css", ":contains(", ":upward", ":remove", ":style(", ":nth-ancestor", ":min-text-length", ":others", ":watch-attr", ":matches-path", ":matches-media", ":not(:-")

    /** @return true if the line was a cosmetic rule (handled or deliberately skipped). */
    private fun addCosmetic(l: String): Boolean {
        if (l.isEmpty() || l.startsWith("!")) return false
        if (l.contains("#?#") || l.contains("#$#") || l.contains("#%#") || l.contains("#@$#") || l.contains("#@?#") || l.contains("##+js") || l.contains("#@#+js")) return true
        val exc = l.indexOf("#@#"); val hide = l.indexOf("##")
        val isExc = exc >= 0 && (hide < 0 || exc < hide)
        val idx = if (isExc) exc else hide
        if (idx < 0) return false
        val sel = l.substring(idx + (if (isExc) 3 else 2)).trim()
        if (sel.isEmpty() || sel.length > 300 || PROCEDURAL.any { sel.contains(it) }) return true
        val domains = l.substring(0, idx).split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val pos = domains.filter { !it.startsWith("~") }
        if (domains.isNotEmpty() && pos.isEmpty()) return true // negation-only: unsupported
        if (pos.isEmpty()) {
            if (isExc) cosGenericExc += sel else if (cosGeneric.size < 5000) cosGeneric += sel
        } else for (d in pos) {
            if (isExc) cosSpecificExc.getOrPut(d) { HashSet() } += sel else cosSpecific.getOrPut(d) { LinkedHashSet() } += sel
        }
        return true
    }

    fun cosmeticSelectors(host: String?): List<String> {
        val out = LinkedHashSet<String>(cosGeneric)
        val exc = HashSet<String>(cosGenericExc)
        var h = host?.lowercase()
        while (h != null && h.contains('.')) {
            cosSpecific[h]?.let { out += it }
            cosSpecificExc[h]?.let { exc += it }
            val dot = h.indexOf('.'); h = if (dot < 0) null else h.substring(dot + 1)
        }
        out.removeAll(exc)
        return out.take(3000)
    }
}
