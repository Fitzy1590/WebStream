package com.fitzy.webstream.proxy

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Persists the last proxy node; credentials live only in EncryptedSharedPreferences. */
class ProxyStore(private val context: Context) {
    private val prefs: SharedPreferences? by lazy {
        try {
            val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                context, "proxy_store", key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (_: Exception) { null }
    }

    fun save(n: ProxyNode) {
        prefs?.edit()
            ?.putString("cc", n.countryCode)?.putString("type", n.type.name)
            ?.putString("host", n.host)?.putInt("port", n.port)
            ?.putString("user", n.username)?.putString("pass", n.password)
            ?.apply()
    }

    fun load(): ProxyNode? = try {
        val p = prefs ?: return null
        val host = p.getString("host", null) ?: return null
        ProxyNode(
            id = "saved", label = "Saved", countryCode = p.getString("cc", "US")!!,
            type = ProxyType.valueOf(p.getString("type", "HTTP")!!), host = host, port = p.getInt("port", 0),
            username = p.getString("user", null), password = p.getString("pass", null),
        )
    } catch (_: Exception) { null }
}
