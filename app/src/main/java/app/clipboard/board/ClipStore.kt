package app.clipboard.board

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class ClipEntry(
    val id: Long,
    val text: String,
    val createdAt: Long,
    val pinned: Boolean,
    val source: String,
)

/**
 * Persistent clipboard board. Plain SQLite on purpose: no annotation
 * processing, nothing to break in CI, survives reboot and app updates.
 * Local only — the app declares no INTERNET permission.
 */
object ClipStore {
    const val MAX_UNPINNED = 500
    const val MAX_TEXT_CHARS = 100_000

    private lateinit var helper: Helper

    private val _entries = MutableStateFlow<List<ClipEntry>>(emptyList())
    val entries: StateFlow<List<ClipEntry>> = _entries

    @Synchronized
    fun init(context: Context) {
        if (::helper.isInitialized) return
        helper = Helper(context.applicationContext)
        refresh()
    }

    private class Helper(context: Context) :
        SQLiteOpenHelper(context, "clipboard-board.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE clips (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "text TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "pinned INTEGER NOT NULL DEFAULT 0, " +
                    "source TEXT NOT NULL DEFAULT '')"
            )
            db.execSQL("CREATE INDEX idx_clips_created ON clips(created_at DESC)")
        }

        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
            // v1: nothing yet.
        }
    }

    @Synchronized
    fun all(): List<ClipEntry> {
        val out = mutableListOf<ClipEntry>()
        helper.readableDatabase.query(
            "clips", arrayOf("id", "text", "created_at", "pinned", "source"),
            null, null, null, null, "pinned DESC, created_at DESC",
        ).use { c ->
            while (c.moveToNext()) {
                out += ClipEntry(
                    id = c.getLong(0),
                    text = c.getString(1),
                    createdAt = c.getLong(2),
                    pinned = c.getInt(3) != 0,
                    source = c.getString(4) ?: "",
                )
            }
        }
        return out
    }

    private fun refresh() {
        _entries.value = all()
    }

    /**
     * Store a copy. Consecutive duplicates are dropped; re-copying an older
     * entry moves it back to the top instead of duplicating it.
     * Returns true when the board changed.
     */
    @Synchronized
    fun add(rawText: String, source: String): Boolean {
        val text = rawText.take(MAX_TEXT_CHARS)
        if (text.isBlank()) return false
        val db = helper.writableDatabase
        val now = System.currentTimeMillis()

        // Consecutive duplicate: newest unpinned entry already is this text.
        db.query(
            "clips", arrayOf("id", "text"), "pinned = 0", null, null, null,
            "created_at DESC", "1",
        ).use { c ->
            if (c.moveToFirst() && c.getString(1) == text) return false
        }

        // Existing entry anywhere: bump it to the top, keep its pin state.
        var existingId = -1L
        db.query(
            "clips", arrayOf("id"), "text = ?", arrayOf(text), null, null, null, "1",
        ).use { c -> if (c.moveToFirst()) existingId = c.getLong(0) }

        if (existingId >= 0) {
            val values = ContentValues().apply {
                put("created_at", now)
                put("source", source)
            }
            db.update("clips", values, "id = ?", arrayOf(existingId.toString()))
        } else {
            val values = ContentValues().apply {
                put("text", text)
                put("created_at", now)
                put("pinned", 0)
                put("source", source)
            }
            db.insert("clips", null, values)
        }
        trim(db)
        refresh()
        return true
    }

    private fun trim(db: SQLiteDatabase) {
        db.execSQL(
            "DELETE FROM clips WHERE pinned = 0 AND id NOT IN " +
                "(SELECT id FROM clips WHERE pinned = 0 ORDER BY created_at DESC LIMIT $MAX_UNPINNED)"
        )
    }

    @Synchronized
    fun setPinned(id: Long, pinned: Boolean) {
        val values = ContentValues().apply { put("pinned", if (pinned) 1 else 0) }
        helper.writableDatabase.update("clips", values, "id = ?", arrayOf(id.toString()))
        refresh()
    }

    @Synchronized
    fun delete(id: Long) {
        helper.writableDatabase.delete("clips", "id = ?", arrayOf(id.toString()))
        refresh()
    }

    @Synchronized
    fun clearUnpinned() {
        helper.writableDatabase.delete("clips", "pinned = 0", null)
        refresh()
    }

    @Synchronized
    fun clearAll() {
        helper.writableDatabase.delete("clips", null, null)
        refresh()
    }
}
