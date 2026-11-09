package com.fitzy.webstream.adblock

enum class ResType { DOCUMENT, SCRIPT, IMAGE, STYLESHEET, XHR, MEDIA, SUBDOCUMENT, OTHER }
enum class Decision { ALLOW, BLOCK }
data class RequestInfo(val url: String, val host: String, val pageHost: String?, val type: ResType = ResType.OTHER)

/** One ABP/uBO network filter. Regex is compiled lazily, only for rules that survive index lookup. */
internal class NetworkRule(
    val pattern: String,
    val isRegex: Boolean,
    val hostAnchor: Boolean,
    val startAnchor: Boolean,
    val endAnchor: Boolean,
    val types: Set<ResType>?,
    val notTypes: Set<ResType>,
    val thirdParty: Boolean?,
    val domains: Set<String>,
    val notDomains: Set<String>,
    val important: Boolean,
    val exception: Boolean,
) {
    private val regex: Regex by lazy(LazyThreadSafetyMode.PUBLICATION) { compile() }

    fun matches(r: RequestInfo, thirdPartyReq: Boolean, urlLower: String): Boolean {
        if (thirdParty != null && thirdParty != thirdPartyReq) return false
        if (types != null && r.type != ResType.OTHER && r.type !in types) return false
        if (r.type in notTypes) return false
        if (domains.isNotEmpty() || notDomains.isNotEmpty()) {
            val ph = r.pageHost
            if (ph == null) { if (domains.isNotEmpty()) return false }
            else {
                if (notDomains.any { Domains.isSub(ph, it) }) return false
                if (domains.isNotEmpty() && domains.none { Domains.isSub(ph, it) }) return false
            }
        }
        return regex.containsMatchIn(if (isRegex) r.url else urlLower)
    }

    private fun compile(): Regex {
        if (isRegex) return Regex(pattern, RegexOption.IGNORE_CASE)
        val sb = StringBuilder()
        if (hostAnchor) sb.append("^[a-z][a-z0-9+.-]*://(?:[^/?#]*\\.)?") else if (startAnchor) sb.append('^')
        for (ch in pattern) when {
            ch == '*' -> sb.append(".*")
            ch == '^' -> sb.append("(?:[^\\w\\-.%]|$)")
            ch.isLetterOrDigit() -> sb.append(ch)
            else -> sb.append('\\').append(ch)
        }
        if (endAnchor) sb.append('$')
        return Regex(sb.toString())
    }

    companion object {
        private val TYPE = mapOf(
            "script" to ResType.SCRIPT, "image" to ResType.IMAGE, "stylesheet" to ResType.STYLESHEET, "css" to ResType.STYLESHEET,
            "xmlhttprequest" to ResType.XHR, "xhr" to ResType.XHR, "media" to ResType.MEDIA,
            "subdocument" to ResType.SUBDOCUMENT, "frame" to ResType.SUBDOCUMENT, "document" to ResType.DOCUMENT, "doc" to ResType.DOCUMENT,
            "other" to ResType.OTHER, "font" to ResType.OTHER, "object" to ResType.OTHER, "ping" to ResType.OTHER, "websocket" to ResType.OTHER,
        )
        private val UNSUPPORTED = setOf(
            "redirect", "redirect-rule", "removeparam", "csp", "replace", "badfilter", "denyallow", "header", "cname", "method",
            "to", "from", "ipaddress", "permissions", "urltransform", "uritransform", "inline-script", "inline-font",
            "popup", "generichide", "elemhide", "specifichide", "ghide", "shide", "ehide", "empty", "mp4",
        )

        /** @return null for comments, cosmetic rules and option sets we cannot honour faithfully. */
        fun parse(raw: String): NetworkRule? {
            var l = raw.trim()
            if (l.isEmpty() || l.startsWith("!") || l.startsWith("[")) return null
            if (l.contains("##") || l.contains("#@#") || l.contains("#?#") || l.contains("#$#") || l.contains("#%#")) return null
            var exception = false
            if (l.startsWith("@@")) { exception = true; l = l.substring(2) }

            var opts = ""
            var regexBody: String? = null
            if (l.startsWith("/") && l.length > 2) {
                val end = l.lastIndexOf('/')
                if (end > 0) {
                    val rest = l.substring(end + 1)
                    if (rest.isEmpty() || rest.startsWith("$")) { regexBody = l.substring(1, end); opts = rest.removePrefix("$"); l = "" }
                }
            }
            if (regexBody == null) {
                val d = l.lastIndexOf('$')
                if (d >= 0) { opts = l.substring(d + 1); l = l.substring(0, d) }
            }

            var types: MutableSet<ResType>? = null
            val notTypes = HashSet<ResType>()
            var third: Boolean? = null
            val dom = HashSet<String>(); val notDom = HashSet<String>()
            var important = false
            if (opts.isNotEmpty()) for (o in opts.split(',')) {
                val neg = o.startsWith("~"); val body = if (neg) o.substring(1) else o
                val name = body.substringBefore('=').lowercase()
                when {
                    name in UNSUPPORTED -> return null
                    name == "third-party" || name == "3p" -> third = !neg
                    name == "first-party" || name == "1p" -> third = neg
                    name == "important" -> important = true
                    name == "all" -> {}
                    name == "domain" -> body.substringAfter('=').split('|').forEach {
                        if (it.startsWith("~")) notDom += it.substring(1).lowercase() else if (it.isNotEmpty()) dom += it.lowercase()
                    }
                    name in TYPE -> { val t = TYPE.getValue(name); if (neg) notTypes += t else (types ?: HashSet<ResType>().also { types = it }) += t }
                    else -> {} // match-case, etc.: ignore
                }
            }

            if (regexBody != null) {
                if (regexBody.length < 4) return null
                return NetworkRule(regexBody, true, false, false, false, types, notTypes, third, dom, notDom, important, exception)
            }
            var hostAnchor = false; var start = false; var end = false
            if (l.startsWith("||")) { hostAnchor = true; l = l.substring(2) } else if (l.startsWith("|")) { start = true; l = l.substring(1) }
            if (l.endsWith("|")) { end = true; l = l.dropLast(1) }
            l = l.trimStart('*').let { if (!end) it.trimEnd('*') else it }
            val p = l.lowercase()
            if (p.isEmpty() || (!hostAnchor && p.length < 3)) return null
            return NetworkRule(p, false, hostAnchor, start, end, types, notTypes, third, dom, notDom, important, exception)
        }
    }
}
