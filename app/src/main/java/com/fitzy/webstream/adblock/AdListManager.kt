package com.fitzy.webstream.adblock

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Builds the engine from the bundled seed plus downloaded community lists (fetched at runtime, never bundled). */
class AdListManager(private val ctx: Context, private val client: OkHttpClient = OkHttpClient()) {
    private val dir get() = File(ctx.filesDir, "adlists").apply { mkdirs() }

    fun build(): AdEngine {
        val e = AdEngine()
        ctx.assets.open("adblock/seed.txt").bufferedReader().useLines { e.addLines(it) }
        dir.listFiles()?.forEach { f -> try { f.bufferedReader().useLines { e.addLines(it) } } catch (_: Exception) {} }
        return e
    }

    /** @return true if any list was refreshed. */
    fun updateIfStale(maxAgeMs: Long = 24L * 3600 * 1000): Boolean {
        var changed = false
        for ((name, url) in LISTS) {
            val f = File(dir, "$name.txt")
            if (f.exists() && System.currentTimeMillis() - f.lastModified() < maxAgeMs) continue
            try {
                client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val tmp = File(dir, "$name.tmp")
                    r.body?.byteStream()?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                    if (tmp.length() > 1000 && tmp.renameTo(f)) changed = true else tmp.delete()
                }
            } catch (_: Exception) {}
        }
        return changed
    }

    fun clearDownloaded() { dir.listFiles()?.forEach { it.delete() } }

    companion object {
        val LISTS = mapOf(
            "easylist" to "https://easylist.to/easylist/easylist.txt",
            "easyprivacy" to "https://easylist.to/easylist/easyprivacy.txt",
            "ublock-filters" to "https://ublockorigin.github.io/uAssets/filters/filters.txt",
        )
    }
}
