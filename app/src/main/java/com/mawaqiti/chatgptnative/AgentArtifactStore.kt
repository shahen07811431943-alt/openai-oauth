package com.mawaqiti.chatgptnative

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/** Durable index of user-visible files produced or registered by agent tasks. */
internal class AgentArtifactStore(context: Context) : SQLiteOpenHelper(
    context.applicationContext, "agent_artifacts.db", null, 1
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE artifacts (id TEXT PRIMARY KEY, path TEXT NOT NULL UNIQUE, name TEXT NOT NULL, mime_type TEXT NOT NULL, size_bytes INTEGER NOT NULL, modified_at INTEGER NOT NULL, project_key TEXT NOT NULL DEFAULT '', task_id TEXT NOT NULL DEFAULT '', preview_type TEXT NOT NULL, created_at INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX idx_artifacts_project ON artifacts(project_key, modified_at DESC)")
        db.execSQL("CREATE INDEX idx_artifacts_task ON artifacts(task_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { }

    @Synchronized
    fun register(path: String, name: String, mime: String, size: Long, modified: Long,
                 project: String, task: String, preview: String): Boolean {
        if (path.isBlank() || name.isBlank() || size < 0L) return false
        val values = ContentValues().apply {
            put("id", java.util.UUID.randomUUID().toString())
            put("path", path.take(2048)); put("name", name.take(255))
            put("mime_type", mime.take(160)); put("size_bytes", size)
            put("modified_at", modified); put("project_key", project.take(180))
            put("task_id", task.take(80)); put("preview_type", preview.take(32))
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insertWithOnConflict("artifacts", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L
    }

    @Synchronized
    fun search(query: String, project: String, limit: Int = 50): JSONArray {
        val out = JSONArray()
        val filters = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (project.isNotBlank()) { filters.add("project_key=?"); args.add(project) }
        if (query.isNotBlank()) {
            filters.add("(name LIKE ? OR path LIKE ? OR mime_type LIKE ? OR task_id LIKE ?)")
            repeat(4) { args.add("%${query.take(100)}%") }
        }
        val where = if (filters.isEmpty()) "" else "WHERE " + filters.joinToString(" AND ")
        args.add(limit.coerceIn(1,100).toString())
        readableDatabase.rawQuery(
            "SELECT id,path,name,mime_type,size_bytes,modified_at,project_key,task_id,preview_type FROM artifacts $where ORDER BY modified_at DESC LIMIT ?",
            args.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) out.put(JSONObject()
                .put("id",c.getString(0)).put("path",c.getString(1)).put("name",c.getString(2))
                .put("mime_type",c.getString(3)).put("size_bytes",c.getLong(4))
                .put("modified_at",c.getLong(5)).put("project_key",c.getString(6))
                .put("task_id",c.getString(7)).put("preview_type",c.getString(8)))
        }
        return out
    }

    @Synchronized
    fun findById(id: String): JSONObject? {
        if (id.isBlank() || id.length > 80) return null
        readableDatabase.rawQuery(
            "SELECT id,path,name,mime_type,size_bytes,modified_at,project_key,task_id,preview_type FROM artifacts WHERE id=? LIMIT 1",
            arrayOf(id)
        ).use { c ->
            if (!c.moveToFirst()) return null
            return JSONObject()
                .put("id", c.getString(0)).put("path", c.getString(1)).put("name", c.getString(2))
                .put("mime_type", c.getString(3)).put("size_bytes", c.getLong(4))
                .put("modified_at", c.getLong(5)).put("project_key", c.getString(6))
                .put("task_id", c.getString(7)).put("preview_type", c.getString(8))
        }
    }
}
