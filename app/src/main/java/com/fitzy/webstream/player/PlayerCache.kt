package com.fitzy.webstream.player

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/** Single shared LRU media cache (SimpleCache allows only one instance per directory). */
@androidx.annotation.OptIn(UnstableApi::class)
object PlayerCache {
    private const val MAX_BYTES = 512L * 1024 * 1024
    private var cache: SimpleCache? = null

    private fun dir(c: Context) = File(c.cacheDir, "media")

    @Synchronized
    fun get(c: Context): SimpleCache =
        cache ?: SimpleCache(dir(c), LeastRecentlyUsedCacheEvictor(MAX_BYTES), StandaloneDatabaseProvider(c)).also { cache = it }

    @Synchronized
    fun clear(c: Context) {
        try { cache?.release() } catch (_: Exception) {}
        cache = null
        dir(c).deleteRecursively()
    }
}
