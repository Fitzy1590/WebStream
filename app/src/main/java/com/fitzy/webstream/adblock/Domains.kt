package com.fitzy.webstream.adblock

internal object Domains {
    private val SLD = setOf("co.uk", "org.uk", "ac.uk", "com.au", "net.au", "co.jp", "co.in", "co.za", "com.br", "com.mx", "com.cn", "com.tr", "co.kr", "com.ar", "com.hk", "co.id", "co.th", "co.nz")

    /** Approximate registrable domain (eTLD+1) without a full public-suffix list. */
    fun registrable(host: String): String {
        val p = host.lowercase().trimEnd('.').split('.')
        if (p.size <= 2) return p.joinToString(".")
        val last2 = p.takeLast(2).joinToString(".")
        return if (last2 in SLD) p.takeLast(3).joinToString(".") else last2
    }

    fun isSub(host: String, domain: String) = host == domain || host.endsWith(".$domain")
}
