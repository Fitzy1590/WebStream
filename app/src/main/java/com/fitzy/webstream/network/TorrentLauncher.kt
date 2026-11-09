package com.fitzy.webstream.network

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

enum class TorrentResult { OPENED, NO_APP }

/** Hands magnet / .torrent links to an installed torrent app (Flud preferred, otherwise any app that handles them). */
object TorrentLauncher {
    const val FLUD = "com.delphicoder.flud"

    fun isTorrentLink(url: String) = url.startsWith("magnet:", true) || url.substringBefore('?').endsWith(".torrent", true)

    private fun intentFor(link: String): Intent =
        if (link.startsWith("magnet:", true)) Intent(Intent.ACTION_VIEW, Uri.parse(link))
        else Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(link), "application/x-bittorrent")

    private fun installed(ctx: Context, pkg: String) = try { ctx.packageManager.getPackageInfo(pkg, 0); true } catch (_: PackageManager.NameNotFoundException) { false }

    fun open(ctx: Context, link: String): TorrentResult {
        val base = intentFor(link.trim()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (installed(ctx, FLUD)) {
            try { ctx.startActivity(Intent(base).setPackage(FLUD)); return TorrentResult.OPENED } catch (_: ActivityNotFoundException) {}
        }
        return try { ctx.startActivity(Intent.createChooser(base, "Open with torrent app").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); TorrentResult.OPENED }
        catch (_: ActivityNotFoundException) { TorrentResult.NO_APP }
    }

    fun installFlud(ctx: Context) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$FLUD")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(market) } catch (_: ActivityNotFoundException) {
            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$FLUD")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        }
    }
}
