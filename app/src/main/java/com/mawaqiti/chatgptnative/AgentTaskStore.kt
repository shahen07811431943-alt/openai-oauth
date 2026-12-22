package com.mawaqiti.chatgptnative

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Durable local journal and task-state store.
 *
 * This database is intentionally independent from OAuth/session storage.
 * It stores task metadata and execution events only; never access tokens.
 */
internal class AgentTaskStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE tasks (
                id TEXT PRIMARY KEY NOT NULL,
                title TEXT NOT NULL,
                status TEXT NOT NULL,
                detail TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE task_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                task_id TEXT,
                description TEXT NOT NULL,
                state TEXT NOT NULL,
                details TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX idx_task_events_created ON task_events(created_at DESC)")
        db.execSQL("CREATE INDEX idx_task_events_task ON task_events(task_id)")
        db.execSQL("CREATE INDEX idx_tasks_updated ON tasks(updated_at DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the first durable schema. Future migrations must be additive.
    }

    @Synchronized
    fun createTask(title: String, detail: String = "", status: String = STATUS_QUEUED): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("id", id)
            put("title", title.take(240))
            put("status", normalizeStatus(status))
            put("detail", detail.take(20_000))
            put("created_at", now)
            put("updated_at", now)
        }
        writableDatabase.insertOrThrow("tasks", null, values)
        appendEvent(id, title, status, detail)
        return id
    }

    @Synchronized
    fun updateTask(id: String, status: String, detail: String? = null): Boolean {
        if (id.isBlank()) return false
        val values = ContentValues().apply {
            put("status", normalizeStatus(status))
            put("updated_at", System.currentTimeMillis())
            if (detail != null) put("detail", detail.take(20_000))
        }
        val changed = writableDatabase.update("tasks", values, "id=?", arrayOf(id)) > 0
        if (changed) appendEvent(id, "تحديث المهمة", status, detail.orEmpty())
        return changed
    }

    @Synchronized
    fun appendEvent(taskId: String?, description: String, state: String, details: String = "") {
        val values = ContentValues().apply {
            if (!taskId.isNullOrBlank()) put("task_id", taskId)
            put("description", description.take(240))
            put("state", state.take(500))
            put("details", details.take(20_000))
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insert("task_events", null, values)
        // Keep a bounded local journal while preserving all active task records.
        writableDatabase.execSQL(
            "DELETE FROM task_events WHERE id NOT IN (SELECT id FROM task_events ORDER BY id DESC LIMIT 1000)"
        )
    }

    @Synchronized
    fun recentEvents(limit: Int = 100): JSONArray {
        val result = JSONArray()
        readableDatabase.rawQuery(
            "SELECT task_id, description, state, details, created_at FROM task_events ORDER BY id DESC LIMIT ?",
            arrayOf(limit.coerceIn(1, 500).toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val item = JSONObject()
                    .put("task_id", cursor.getString(0))
                    .put("description", cursor.getString(1))
                    .put("state", cursor.getString(2))
                    .put("details", cursor.getString(3))
                    .put("time", cursor.getLong(4))
                result.put(item)
            }
        }
        return result
    }

    @Synchronized
    fun activeTaskCount(): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM tasks WHERE status IN ('queued','running','waiting_approval')",
            null
        ).use { cursor -> return if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
    }

    @Synchronized
    fun recentTasks(limit: Int = 100): JSONArray {
        val result = JSONArray()
        readableDatabase.rawQuery(
            "SELECT id, title, status, detail, created_at, updated_at FROM tasks ORDER BY updated_at DESC LIMIT ?",
            arrayOf(limit.coerceIn(1, 500).toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.put(
                    JSONObject()
                        .put("id", cursor.getString(0))
                        .put("title", cursor.getString(1))
                        .put("status", cursor.getString(2))
                        .put("detail", cursor.getString(3))
                        .put("created_at", cursor.getLong(4))
                        .put("updated_at", cursor.getLong(5))
                )
            }
        }
        return result
    }

    private fun normalizeStatus(status: String): String {
        val value = status.trim().lowercase()
        return if (value in ALLOWED_STATUSES) value else STATUS_UNKNOWN
    }

    companion object {
        private const val DATABASE_NAME = "agent_tasks.db"
        private const val DATABASE_VERSION = 1
        private val ALLOWED_STATUSES = setOf(
            "queued", "running", "waiting_approval", "completed", "failed", "cancelled", "unknown"
        )
        const val STATUS_QUEUED = "queued"
        const val STATUS_RUNNING = "running"
        const val STATUS_WAITING_APPROVAL = "waiting_approval"
        const val STATUS_COMPLETED = "completed"
        const val STATUS_FAILED = "failed"
        const val STATUS_CANCELLED = "cancelled"
        const val STATUS_UNKNOWN = "unknown"
    }
}
