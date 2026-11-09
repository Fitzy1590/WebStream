package com.fitzy.webstream.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Bookmark(val id: Long, val title: String, val url: String, val addedAt: Long)
data class HistoryEntry(val id: Long, val title: String, val url: String, val visitedAt: Long)
data class DownloadRecord(val id: Long, val name: String, val uri: String, val sizeBytes: Long, val createdAt: Long)

private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "webstream.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE bookmarks(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, url TEXT NOT NULL UNIQUE, added INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE history(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, url TEXT NOT NULL UNIQUE, visited INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE downloads(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, uri TEXT NOT NULL, size INTEGER NOT NULL, created INTEGER NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}
}

/** Bookmarks, history and finished downloads. All methods are blocking: call from a background dispatcher. */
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
}
