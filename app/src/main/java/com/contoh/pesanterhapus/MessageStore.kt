package com.contoh.pesanterhapus

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

data class Msg(
    val id: Long,
    val chat: String,
    val sender: String,
    val body: String,
    val ts: Long,
    val deleted: Boolean,
    val img: String?
)

/** Penyimpanan lokal (SQLite) di HP ini saja. Tidak ada data yang dikirim ke mana pun. */
class MessageStore(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "pesan.db", null, 2) {

    private val appCtx = ctx.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE msg(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "chat TEXT NOT NULL, sender TEXT NOT NULL, body TEXT NOT NULL," +
                "ts INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0," +
                "img TEXT," +
                "UNIQUE(chat, sender, body, ts))"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {
        if (o < 2) db.execSQL("ALTER TABLE msg ADD COLUMN img TEXT")
    }

    fun imageDir(): File = File(appCtx.filesDir, "img").also { it.mkdirs() }

    fun insert(chat: String, sender: String, body: String, ts: Long) {
        val cv = ContentValues().apply {
            put("chat", chat); put("sender", sender); put("body", body); put("ts", ts)
        }
        writableDatabase.insertWithOnConflict("msg", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun hasImage(chat: String, ts: Long): Boolean {
        readableDatabase.rawQuery(
            "SELECT 1 FROM msg WHERE chat=? AND ts=? AND img IS NOT NULL LIMIT 1",
            arrayOf(chat, ts.toString())
        ).use { return it.moveToFirst() }
    }

    fun setImage(chat: String, ts: Long, body: String, path: String) {
        val cv = ContentValues().apply { put("img", path) }
        writableDatabase.update(
            "msg", cv, "chat=? AND ts=? AND body=? AND img IS NULL", arrayOf(chat, ts.toString(), body)
        )
    }

    /** Tandai pesan yang timestamp-nya sama dengan notifikasi "pesan dihapus". */
    fun markDeletedByTs(chat: String, ts: Long): Boolean {
        val cv = ContentValues().apply { put("deleted", 1) }
        return writableDatabase.update(
            "msg", cv, "chat=? AND ts=? AND deleted=0", arrayOf(chat, ts.toString())
        ) > 0
    }

    /** Cadangan: jika timestamp tidak cocok, tandai pesan terbaru di chat itu. */
    fun markLatestDeleted(chat: String): Boolean {
        val db = writableDatabase
        db.rawQuery(
            "SELECT id FROM msg WHERE chat=? AND deleted=0 ORDER BY ts DESC, id DESC LIMIT 1",
            arrayOf(chat)
        ).use { c ->
            if (!c.moveToFirst()) return false
            val cv = ContentValues().apply { put("deleted", 1) }
            return db.update("msg", cv, "id=?", arrayOf(c.getLong(0).toString())) > 0
        }
    }

    fun list(onlyDeleted: Boolean): List<Msg> {
        val out = ArrayList<Msg>()
        val where = if (onlyDeleted) "WHERE deleted=1" else ""
        readableDatabase.rawQuery(
            "SELECT id, chat, sender, body, ts, deleted, img FROM msg $where ORDER BY ts DESC, id DESC LIMIT 1000",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Msg(
                        c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                        c.getLong(4), c.getInt(5) == 1, c.getString(6)
                    )
                )
            }
        }
        return out
    }

    fun clear() {
        writableDatabase.delete("msg", null, null)
        imageDir().listFiles()?.forEach { it.delete() }
    }
}