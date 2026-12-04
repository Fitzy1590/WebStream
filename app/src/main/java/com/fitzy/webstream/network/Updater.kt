package com.fitzy.webstream.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class UpdateInfo(val version: String, val notes: String, val apkUrl: String, val sizeBytes: Long, val sha256: String?)

object UpdateLogic {
    /** `v1.2.3-beta+5` -> [1, 2, 3]. Non-numeric parts count as 0. */
    fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+').split('.').map { it.toIntOrNull() ?: 0 }

    fun isNewer(current: String, candidate: String): Boolean {
        val a = parts(current)
        val b = parts(candidate)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return y > x
        }
        return false
    }

    /** First `.apk` asset of a GitHub release JSON; null if there is none. */
    fun parseRelease(json: String): UpdateInfo? {
        val o = JSONObject(json)
        val assets = o.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (!a.optString("name").endsWith(".apk", ignoreCase = true)) continue
            val digest = a.optString("digest").removePrefix("sha256:").takeIf { it.length == 64 }
            return UpdateInfo(o.optString("tag_name"), o.optString("body"), a.getString("browser_download_url"), a.optLong("size"), digest)
        }
        return null
    }
}

/** Checks GitHub Releases (public repo) for a newer APK, downloads it with checksum verification, hands it to the installer. */
class Updater(private val context: Context) {
    val currentVersion: String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

    /** Newest release if it is newer than the installed version, else null. Blocking: call off the main thread. */
    fun check(): UpdateInfo? {
        val req = Request.Builder().url(LATEST_URL).header("Accept", "application/vnd.github+json").build()
        HttpClients.base.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("GitHub returned HTTP ${r.code}")
            val info = UpdateLogic.parseRelease(r.body!!.string()) ?: return null
            return info.takeIf { UpdateLogic.isNewer(currentVersion, it.version) }
        }
    }

    /** Blocking download to the app cache; [onProgress] gets 0..100. Throws on checksum mismatch. */
    fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val out = File(dir, "webstream-${info.version.removePrefix("v")}.apk")
        val md = MessageDigest.getInstance("SHA-256")
        HttpClients.base.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { r ->
            if (!r.isSuccessful) error("Download failed: HTTP ${r.code}")
            val body = r.body!!
            val total = body.contentLength().takeIf { it > 0 } ?: info.sizeBytes
            var done = 0L
            body.byteStream().use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n); md.update(buf, 0, n); done += n
                        if (total > 0) onProgress((done * 100 / total).toInt())
                    }
                }
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        if (info.sha256 != null && !hex.equals(info.sha256, ignoreCase = true)) { out.delete(); error("Checksum mismatch; download discarded") }
        return out
    }

    /** Opens the system installer; if "install unknown apps" isn't allowed yet, opens that setting instead. Returns false in that case. */
    fun install(apk: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return true
    }

    private companion object { const val LATEST_URL = "https://api.github.com/repos/fitzy1590/webstream/releases/latest" }
}
