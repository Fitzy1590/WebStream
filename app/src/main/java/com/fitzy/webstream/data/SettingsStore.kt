package com.fitzy.webstream.data

import android.content.Context

/** Plain (non-secret) user settings. */
class SettingsStore(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var autoClear: Boolean
        get() = p.getBoolean("autoClear", true)
        set(v) = p.edit().putBoolean("autoClear", v).apply()
    var autoPlay: Boolean
        get() = p.getBoolean("autoPlay", true)
        set(v) = p.edit().putBoolean("autoPlay", v).apply()
    var adBlock: Boolean
        get() = p.getBoolean("adBlock", true)
        set(v) = p.edit().putBoolean("adBlock", v).apply()
    var seekBackSec: Int
        get() = p.getInt("seekBack", 10)
        set(v) = p.edit().putInt("seekBack", v.coerceIn(1, 600)).apply()
    var seekFwdSec: Int
        get() = p.getInt("seekFwd", 10)
        set(v) = p.edit().putInt("seekFwd", v.coerceIn(1, 600)).apply()
}
