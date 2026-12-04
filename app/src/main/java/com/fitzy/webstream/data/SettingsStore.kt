package com.fitzy.webstream.data

import android.content.Context

/** Plain (non-secret) user settings. */
class SettingsStore(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var autoClear: Boolean
        get() = p.getBoolean("autoClear", true)
        set(v) = p.edit().putBoolean("autoClear", v).apply()
    var autoPlay: Boolean
        get() = p.getBoolean("autoPlay", false)
        set(v) = p.edit().putBoolean("autoPlay", v).apply()
    var downloadTree: String?
        get() = p.getString("downloadTree", null)
        set(v) = p.edit().putString("downloadTree", v).apply()
    var lastDownloadHeight: Int
        get() = p.getInt("lastDlHeight", 0) // 0 = highest
        set(v) = p.edit().putInt("lastDlHeight", v).apply()
    var downloadThreads: Int
        get() = p.getInt("dlThreads", 8)
        set(v) = p.edit().putInt("dlThreads", v.coerceIn(1, 32)).apply()
    var adBlock: Boolean
        get() = p.getBoolean("adBlock", true)
        set(v) = p.edit().putBoolean("adBlock", v).apply()
    var seekBackSec: Int
        get() = p.getInt("seekBack", 10)
        set(v) = p.edit().putInt("seekBack", v.coerceIn(1, 600)).apply()
    var seekFwdSec: Int
        get() = p.getInt("seekFwd", 10)
        set(v) = p.edit().putInt("seekFwd", v.coerceIn(1, 600)).apply()
    var activePlaylist: Long
        get() = p.getLong("activePlaylist", -1L)
        set(v) = p.edit().putLong("activePlaylist", v).apply()
    /** Playlist plays straight into the next video; off = pause at the end of each video. */
    var playlistAutoNext: Boolean
        get() = p.getBoolean("playlistAutoNext", true)
        set(v) = p.edit().putBoolean("playlistAutoNext", v).apply()
    var skippedVersion: String
        get() = p.getString("skippedVersion", "") ?: ""
        set(v) = p.edit().putString("skippedVersion", v).apply()
    var lastUpdateCheck: Long
        get() = p.getLong("lastUpdateCheck", 0L)
        set(v) = p.edit().putLong("lastUpdateCheck", v).apply()
}
