package com.fitzy.webstream.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

data class Bookmark(val id: Long, val title: String, val url: String, val addedAt: Long)
data class HistoryEntry(val id: Long, val title: String, val url: String, val visitedAt: Long)
data class DownloadRecord(val id: Long, val name: String, val uri: String, val sizeBytes: Long, val createdAt: Long)
data class Playlist(val id: Long, val name: String, val count: Int)

/** A saved playlist video. [norm] is the de-duplication key; [headers] never holds Cookie/Authorization (see persistableHeaders). */
data class PlaylistEntry(
    val id: Long,
    val norm: String,
    val title: String,
    val source: String,
    val url: String,
    val type: String,
    val pageUrl: String?,
    val headers: Map<String, String>,
    val sizeBytes: Long?,
    val durationSec: Double?,
)

private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "webstream.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE bookmarks(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, url TEXT NOT NULL UNIQUE, added INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE history(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, url TEXT NOT NULL UNIQUE, visited INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE downloads(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, uri TEXT NOT NULL, size INTEGER NOT NULL, created INTEGER NOT NULL)")
        createPlaylistTables(db)
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) { if (o < 2) createPlaylistTables(db) }
}

private fun createPlaylistTables(db: SQLiteDatabase) {
    db.execSQL("CREATE TABLE IF NOT EXISTS playlists(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, created INTEGER NOT NULL)")
    db.execSQL(
        "CREATE TABLE IF NOT EXISTS playlist_items(id INTEGER PRIMARY KEY AUTOINCREMENT, playlist_id INTEGER NOT NULL, pos INTEGER NOT NULL, " +
            "norm TEXT NOT NULL, url TEXT NOT NULL, type TEXT NOT NULL, title TEXT NOT NULL, source TEXT NOT NULL, page_url TEXT, " +
            "headers TEXT NOT NULL, size INTEGER, duration REAL, UNIQUE(playlist_id, norm))"
    )
    db.execSQL("CREATE INDEX IF NOT EXISTS playlist_items_order ON playlist_items(playlist_id, pos)")
}

/** Bookmarks, history, finished downloads and playlists. All methods are blocking: call from a background dispatcher. */
class Library(ctx: Context) {
    private val db: SQLiteDatabase by lazy { Helper(ctx.applicationContext).writableDatabase }

    // ---- bookmarks ----
    @Synchronized fun bookmarks(): List<Bookmark> = db.rawQuery("SELECT id,title,url,added FROM bookmarks ORDER BY added DESC", null).use { c ->
        buildList { while (c.moveToNext()) add(Bookmark(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))) }
    }
    @Synchronized fun addBookmark(title: String, url: String) {
        db.insertWithOnConflict("bookmarks", null, ContentValues().apply {
            put("title", title.ifBlank { url }); put("url", url); put("added", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    @Synchronized fun removeBookmark(url: String) { db.delete("bookmarks", "url=?", arrayOf(url)) }
    @Synchronized fun renameBookmark(id: Long, title: String) { db.update("bookmarks", ContentValues().apply { put("title", title) }, "id=?", arrayOf(id.toString())) }

    // ---- history (one row per URL, newest visit wins) ----
    @Synchronized fun recordVisit(title: String, url: String) {
        db.insertWithOnConflict("history", null, ContentValues().apply {
            put("title", title.ifBlank { url }); put("url", url); put("visited", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
        db.execSQL("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY visited DESC LIMIT 5000)")
    }
    @Synchronized fun history(query: String? = null, limit: Int = 500): List<HistoryEntry> {
        val q = query?.trim().orEmpty()
        val sql = "SELECT id,title,url,visited FROM history" + (if (q.isEmpty()) "" else " WHERE title LIKE ? OR url LIKE ?") + " ORDER BY visited DESC LIMIT $limit"
        val args = if (q.isEmpty()) null else arrayOf("%$q%", "%$q%")
        return db.rawQuery(sql, args).use { c -> buildList { while (c.moveToNext()) add(HistoryEntry(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))) } }
    }
    @Synchronized fun deleteHistory(id: Long) { db.delete("history", "id=?", arrayOf(id.toString())) }
    @Synchronized fun clearHistory() { db.delete("history", null, null) }

    // ---- finished downloads ----
    @Synchronized fun addDownload(name: String, uri: String, size: Long) {
        db.insert("downloads", null, ContentValues().apply { put("name", name); put("uri", uri); put("size", size); put("created", System.currentTimeMillis()) })
    }
    @Synchronized fun downloads(): List<DownloadRecord> = db.rawQuery("SELECT id,name,uri,size,created FROM downloads ORDER BY created DESC", null).use { c ->
        buildList { while (c.moveToNext()) add(DownloadRecord(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4))) }
    }
    @Synchronized fun deleteDownload(id: Long) { db.delete("downloads", "id=?", arrayOf(id.toString())) }

    // ---- playlists ----
    @Synchronized fun playlists(): List<Playlist> = db.rawQuery(
        "SELECT p.id, p.name, (SELECT COUNT(*) FROM playlist_items i WHERE i.playlist_id = p.id) FROM playlists p ORDER BY p.created, p.id", null,
    ).use { c -> buildList { while (c.moveToNext()) add(Playlist(c.getLong(0), c.getString(1), c.getInt(2))) } }

    @Synchronized fun createPlaylist(name: String): Long =
        db.insert("playlists", null, ContentValues().apply { put("name", name); put("created", System.currentTimeMillis()) })

    @Synchronized fun deletePlaylist(id: Long) = inTransaction {
        db.delete("playlist_items", "playlist_id=?", arrayOf(id.toString()))
        db.delete("playlists", "id=?", arrayOf(id.toString()))
    }

    @Synchronized fun clearPlaylist(id: Long) { db.delete("playlist_items", "playlist_id=?", arrayOf(id.toString())) }

    @Synchronized fun playlistItems(playlistId: Long): List<PlaylistEntry> = db.rawQuery(
        "SELECT id, norm, title, source, url, type, page_url, headers, size, duration FROM playlist_items WHERE playlist_id=? ORDER BY pos",
        arrayOf(playlistId.toString()),
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(
                PlaylistEntry(
                    c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getString(6),
                    headersFromJson(c.getString(7)), if (c.isNull(8)) null else c.getLong(8), if (c.isNull(9)) null else c.getDouble(9),
                )
            )
        }
    }

    /** Appends [entries] in order in one transaction (long lists are fast); videos already in the playlist are skipped. @return how many were added. */
    @Synchronized fun addToPlaylist(playlistId: Long, entries: List<PlaylistEntry>): Int {
        var added = 0
        inTransaction {
            var pos = db.rawQuery("SELECT COALESCE(MAX(pos), -1) FROM playlist_items WHERE playlist_id=?", arrayOf(playlistId.toString())).use { c ->
                c.moveToFirst(); c.getInt(0) + 1
            }
            for (e in entries) {
                val row = ContentValues().apply {
                    put("playlist_id", playlistId); put("pos", pos); put("norm", e.norm); put("url", e.url); put("type", e.type)
                    put("title", e.title); put("source", e.source); put("page_url", e.pageUrl); put("headers", headersToJson(e.headers))
                    put("size", e.sizeBytes); put("duration", e.durationSec)
                }
                if (db.insertWithOnConflict("playlist_items", null, row, SQLiteDatabase.CONFLICT_IGNORE) != -1L) { added++; pos++ }
            }
        }
        return added
    }

    @Synchronized fun removePlaylistItem(id: Long) { db.delete("playlist_items", "id=?", arrayOf(id.toString())) }
    @Synchronized fun removePlaylistItemByNorm(playlistId: Long, norm: String) {
        db.delete("playlist_items", "playlist_id=? AND norm=?", arrayOf(playlistId.toString(), norm))
    }

    private inline fun inTransaction(block: () -> Unit) {
        db.beginTransaction()
        try { block(); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }
}

private fun headersToJson(h: Map<String, String>): String = JSONObject(h).toString()
private fun headersFromJson(s: String): Map<String, String> = try {
    val o = JSONObject(s)
    buildMap { o.keys().forEach { k -> put(k, o.getString(k)) } }
} catch (_: Exception) { emptyMap() }
