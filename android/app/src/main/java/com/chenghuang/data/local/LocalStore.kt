package com.chenghuang.data.local

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.chenghuang.data.model.Category
import com.chenghuang.data.model.EventItem
import com.chenghuang.data.model.HolidayItem
import kotlinx.serialization.json.Json

class LocalStore(context: Context, private val json: Json) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    data class StoredEvent(
        val localId: String,
        val serverId: String?,
        val item: EventItem,
        val dirty: Boolean,
        val deleted: Boolean,
        val baseRev: Int,
    )

    data class PendingCompletion(
        val id: Long,
        val eventLocalId: String,
        val doneOn: String?,
        val note: String,
        val preDue: String,
        val expectedDue: String?,
        val expectedArchived: Boolean,
        val createdAt: Long,
    )

    data class PendingAttachment(
        val attachmentId: String,
        val eventLocalId: String,
        val filePath: String,
        val sortOrder: Int,
        val mime: String,
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE categories (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                sort_order INTEGER NOT NULL,
                is_preset INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE events (
                local_id TEXT PRIMARY KEY,
                server_id TEXT,
                json TEXT NOT NULL,
                dirty INTEGER NOT NULL DEFAULT 0,
                deleted INTEGER NOT NULL DEFAULT 0,
                base_rev INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX ix_events_server_id ON events(server_id)")
        db.execSQL(
            """
            CREATE TABLE pending_completions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                event_local_id TEXT NOT NULL,
                done_on TEXT,
                note TEXT NOT NULL DEFAULT '',
                pre_due TEXT NOT NULL,
                expected_due TEXT,
                expected_archived INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE pending_attachments (
                attachment_id TEXT PRIMARY KEY,
                event_local_id TEXT NOT NULL,
                file_path TEXT NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                mime TEXT NOT NULL DEFAULT 'image/jpeg'
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE pending_attachment_deletes (
                event_local_id TEXT NOT NULL,
                attachment_id TEXT NOT NULL,
                PRIMARY KEY (event_local_id, attachment_id)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE holidays (
                year INTEGER NOT NULL,
                date TEXT NOT NULL,
                name TEXT NOT NULL DEFAULT '',
                is_off_day INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (year, date)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun query(sql: String, args: Array<String>? = null): Cursor =
        readableDatabase.rawQuery(sql, args)

    // ---------- 分类 ----------

    fun seedCategoriesIfEmpty(presets: List<Category>) {
        val count = query("SELECT COUNT(*) FROM categories").use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        if (count > 0) return
        replaceCategories(presets)
    }

    fun replaceCategories(items: List<Category>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("categories", null, null)
            for (c in items) {
                db.insertWithOnConflict(
                    "categories",
                    null,
                    ContentValues().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("sort_order", c.sortOrder)
                        put("is_preset", if (c.isPreset) 1 else 0)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun categories(): List<Category> =
        query("SELECT id, name, sort_order, is_preset FROM categories ORDER BY sort_order ASC, name ASC").use { c ->
            val out = mutableListOf<Category>()
            while (c.moveToNext()) {
                out += Category(
                    id = c.getString(0),
                    name = c.getString(1),
                    sortOrder = c.getInt(2),
                    isPreset = c.getInt(3) != 0,
                )
            }
            out
        }

    // ---------- 事件 ----------

    fun countEvents(): Int =
        query("SELECT COUNT(*) FROM events WHERE deleted = 0").use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    fun events(includeDeleted: Boolean = false): List<StoredEvent> {
        val sql = if (includeDeleted) {
            "SELECT local_id, server_id, json, dirty, deleted, base_rev FROM events ORDER BY updated_at DESC"
        } else {
            "SELECT local_id, server_id, json, dirty, deleted, base_rev FROM events WHERE deleted = 0 ORDER BY updated_at DESC"
        }
        return query(sql).use { c ->
            val out = mutableListOf<StoredEvent>()
            while (c.moveToNext()) readEvent(c)?.let { out += it }
            out
        }
    }

    fun getEvent(localId: String): StoredEvent? =
        query(
            "SELECT local_id, server_id, json, dirty, deleted, base_rev FROM events WHERE local_id = ?",
            arrayOf(localId),
        ).use { c ->
            if (c.moveToFirst()) readEvent(c) else null
        }

    fun findByServerId(serverId: String): StoredEvent? =
        query(
            "SELECT local_id, server_id, json, dirty, deleted, base_rev FROM events WHERE server_id = ? LIMIT 1",
            arrayOf(serverId),
        ).use { c ->
            if (c.moveToFirst()) readEvent(c) else null
        }

    private fun readEvent(c: Cursor): StoredEvent? = runCatching {
        val jsonText = c.getString(2)
        StoredEvent(
            localId = c.getString(0),
            serverId = if (c.isNull(1)) null else c.getString(1),
            item = json.decodeFromString<EventItem>(jsonText),
            dirty = c.getInt(3) != 0,
            deleted = c.getInt(4) != 0,
            baseRev = c.getInt(5),
        )
    }.getOrNull()

    fun upsertEvent(event: StoredEvent) {
        writableDatabase.insertWithOnConflict(
            "events",
            null,
            ContentValues().apply {
                put("local_id", event.localId)
                put("server_id", event.serverId)
                put("json", json.encodeToString(EventItem.serializer(), event.item))
                put("dirty", if (event.dirty) 1 else 0)
                put("deleted", if (event.deleted) 1 else 0)
                put("base_rev", event.baseRev)
                put("updated_at", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun deleteEventRow(localId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("pending_completions", "event_local_id = ?", arrayOf(localId))
            db.delete("pending_attachments", "event_local_id = ?", arrayOf(localId))
            db.delete("pending_attachment_deletes", "event_local_id = ?", arrayOf(localId))
            db.delete("events", "local_id = ?", arrayOf(localId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---------- 待同步完成操作 ----------

    fun pendingCompletions(eventLocalId: String? = null): List<PendingCompletion> {
        val sql = if (eventLocalId == null) {
            "SELECT id, event_local_id, done_on, note, pre_due, expected_due, expected_archived, created_at FROM pending_completions ORDER BY id ASC"
        } else {
            "SELECT id, event_local_id, done_on, note, pre_due, expected_due, expected_archived, created_at FROM pending_completions WHERE event_local_id = ? ORDER BY id ASC"
        }
        val args = if (eventLocalId == null) null else arrayOf(eventLocalId)
        return query(sql, args).use { c ->
            val out = mutableListOf<PendingCompletion>()
            while (c.moveToNext()) {
                out += PendingCompletion(
                    id = c.getLong(0),
                    eventLocalId = c.getString(1),
                    doneOn = if (c.isNull(2)) null else c.getString(2),
                    note = c.getString(3),
                    preDue = c.getString(4),
                    expectedDue = if (c.isNull(5)) null else c.getString(5),
                    expectedArchived = c.getInt(6) != 0,
                    createdAt = c.getLong(7),
                )
            }
            out
        }
    }

    fun addPendingCompletion(
        eventLocalId: String,
        doneOn: String?,
        note: String,
        preDue: String,
        expectedDue: String?,
        expectedArchived: Boolean,
        createdAt: Long,
    ) {
        writableDatabase.insert(
            "pending_completions",
            null,
            ContentValues().apply {
                put("event_local_id", eventLocalId)
                put("done_on", doneOn)
                put("note", note)
                put("pre_due", preDue)
                put("expected_due", expectedDue)
                put("expected_archived", if (expectedArchived) 1 else 0)
                put("created_at", createdAt)
            },
        )
    }

    fun deletePendingCompletion(id: Long) {
        writableDatabase.delete("pending_completions", "id = ?", arrayOf(id.toString()))
    }

    // ---------- 待同步附件 ----------

    fun pendingAttachments(eventLocalId: String? = null): List<PendingAttachment> {
        val sql = if (eventLocalId == null) {
            "SELECT attachment_id, event_local_id, file_path, sort_order, mime FROM pending_attachments ORDER BY sort_order ASC, attachment_id ASC"
        } else {
            "SELECT attachment_id, event_local_id, file_path, sort_order, mime FROM pending_attachments WHERE event_local_id = ? ORDER BY sort_order ASC, attachment_id ASC"
        }
        val args = if (eventLocalId == null) null else arrayOf(eventLocalId)
        return query(sql, args).use { c ->
            val out = mutableListOf<PendingAttachment>()
            while (c.moveToNext()) {
                out += PendingAttachment(
                    attachmentId = c.getString(0),
                    eventLocalId = c.getString(1),
                    filePath = c.getString(2),
                    sortOrder = c.getInt(3),
                    mime = c.getString(4),
                )
            }
            out
        }
    }

    fun addPendingAttachment(row: PendingAttachment) {
        writableDatabase.insertWithOnConflict(
            "pending_attachments",
            null,
            ContentValues().apply {
                put("attachment_id", row.attachmentId)
                put("event_local_id", row.eventLocalId)
                put("file_path", row.filePath)
                put("sort_order", row.sortOrder)
                put("mime", row.mime)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun deletePendingAttachment(attachmentId: String) {
        writableDatabase.delete("pending_attachments", "attachment_id = ?", arrayOf(attachmentId))
    }

    fun pendingAttachmentDeletes(eventLocalId: String? = null): List<Pair<String, String>> {
        val sql = if (eventLocalId == null) {
            "SELECT event_local_id, attachment_id FROM pending_attachment_deletes"
        } else {
            "SELECT event_local_id, attachment_id FROM pending_attachment_deletes WHERE event_local_id = ?"
        }
        val args = if (eventLocalId == null) null else arrayOf(eventLocalId)
        return query(sql, args).use { c ->
            val out = mutableListOf<Pair<String, String>>()
            while (c.moveToNext()) out += c.getString(0) to c.getString(1)
            out
        }
    }

    fun addPendingAttachmentDelete(eventLocalId: String, attachmentId: String) {
        writableDatabase.insertWithOnConflict(
            "pending_attachment_deletes",
            null,
            ContentValues().apply {
                put("event_local_id", eventLocalId)
                put("attachment_id", attachmentId)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun deletePendingAttachmentDelete(eventLocalId: String, attachmentId: String) {
        writableDatabase.delete(
            "pending_attachment_deletes",
            "event_local_id = ? AND attachment_id = ?",
            arrayOf(eventLocalId, attachmentId),
        )
    }

    // ---------- 节假日 ----------

    fun replaceHolidays(year: Int, items: List<HolidayItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("holidays", "year = ?", arrayOf(year.toString()))
            for (h in items) {
                db.insertWithOnConflict(
                    "holidays",
                    null,
                    ContentValues().apply {
                        put("year", year)
                        put("date", h.date)
                        put("name", h.name)
                        put("is_off_day", if (h.isOffDay) 1 else 0)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun holidaysForYear(year: Int): List<HolidayItem> =
        query(
            "SELECT date, name, is_off_day, year FROM holidays WHERE year = ? ORDER BY date ASC",
            arrayOf(year.toString()),
        ).use { c ->
            val out = mutableListOf<HolidayItem>()
            while (c.moveToNext()) {
                out += HolidayItem(
                    date = c.getString(0),
                    name = c.getString(1),
                    isOffDay = c.getInt(2) != 0,
                    year = c.getInt(3),
                )
            }
            out
        }

    fun holidaysInRange(start: String, end: String): List<HolidayItem> =
        query(
            "SELECT date, name, is_off_day, year FROM holidays WHERE date >= ? AND date <= ? ORDER BY date ASC",
            arrayOf(start, end),
        ).use { c ->
            val out = mutableListOf<HolidayItem>()
            while (c.moveToNext()) {
                out += HolidayItem(
                    date = c.getString(0),
                    name = c.getString(1),
                    isOffDay = c.getInt(2) != 0,
                    year = c.getInt(3),
                )
            }
            out
        }

    // ---------- Meta ----------

    fun metaGet(key: String): String? =
        query("SELECT v FROM meta WHERE k = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    fun metaSet(key: String, value: String) {
        writableDatabase.insertWithOnConflict(
            "meta",
            null,
            ContentValues().apply {
                put("k", key)
                put("v", value)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun pendingCount(): Int {
        var count = 0
        query("SELECT COUNT(*) FROM events WHERE dirty = 1 OR deleted = 1").use { c ->
            if (c.moveToFirst()) count += c.getInt(0)
        }
        query("SELECT COUNT(*) FROM pending_completions").use { c ->
            if (c.moveToFirst()) count += c.getInt(0)
        }
        query("SELECT COUNT(*) FROM pending_attachments").use { c ->
            if (c.moveToFirst()) count += c.getInt(0)
        }
        query("SELECT COUNT(*) FROM pending_attachment_deletes").use { c ->
            if (c.moveToFirst()) count += c.getInt(0)
        }
        return count
    }

    private companion object {
        const val DB_NAME = "life_timeline_local.db"
        const val DB_VERSION = 1
    }
}
