package com.fitzy.webstream.proxy

enum class ProxyType(val scheme: String) { HTTP("http"), SOCKS5("socks5") }

data class ProxyNode(
    val id: String,
    val label: String,
    val countryCode: String,
    val type: ProxyType,
    val host: String,
    val port: Int,
    val username: String? = null,
    val password: String? = null,
) {
    init {
        require(host.isNotBlank() && host.none { it.isWhitespace() || it == '/' }) { "invalid host" }
        require(port in 1..65535) { "invalid port" }
        require(countryCode.length == 2) { "countryCode must be ISO-3166 alpha-2" }
    }

    val hasAuth get() = !username.isNullOrEmpty()

    /** Rule for ProxyConfig.Builder.addProxyRule (no credentials). */
    fun proxyRule(): String = "${type.scheme}://${hostForUrl()}:$port"

    private fun hostForUrl() = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host

    /** Never leak credentials into logs. */
    override fun toString() = "ProxyNode($label ${type.scheme}://$host:$port${if (hasAuth) " auth=***" else ""})"
}
