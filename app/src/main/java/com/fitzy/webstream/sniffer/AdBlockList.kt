package com.fitzy.webstream.sniffer

/** Host-based ad/popup blocking (2c). Matches host or any parent domain. */
class AdBlockList(hosts: Collection<String> = DEFAULT_HOSTS) {
    private val set = hosts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet()

    fun isBlocked(host: String?): Boolean {
        var h = host?.lowercase() ?: return false
        while (true) {
            if (h in set) return true
            val i = h.indexOf('.')
            if (i < 0 || h.indexOf('.', i + 1) < 0) return false // stop before bare TLD
            h = h.substring(i + 1)
        }
    }

    companion object {
        val DEFAULT_HOSTS = listOf(
            "doubleclick.net", "googlesyndication.com", "adservice.google.com", "adnxs.com",
            "popads.net", "popcash.net", "propellerads.com", "exoclick.com", "juicyads.com",
            "trafficjunky.net", "adsterra.com", "hilltopads.net", "clickadu.com",
        )

        /** Parses hosts-file text ("0.0.0.0 example.com") or plain domain lists. */
        fun parse(text: String): AdBlockList = AdBlockList(
            text.lineSequence().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
                .map { it.split(Regex("\\s+")).last() }.toList()
        )
    }
}
