package com.mawaqiti.chatgptnative

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/** Persistent, non-secret project notes and reusable procedural skills. */
internal class AgentKnowledgeStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "agent_knowledge.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE memories (id INTEGER PRIMARY KEY AUTOINCREMENT, project_key TEXT NOT NULL, title TEXT NOT NULL, content TEXT NOT NULL, tags TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL, UNIQUE(project_key,title))")
        db.execSQL("CREATE INDEX idx_memories_project ON memories(project_key,updated_at DESC)")
        db.execSQL("CREATE TABLE skills (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE, description TEXT NOT NULL, instructions TEXT NOT NULL, tags TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { }
    @Synchronized fun saveMemory(project: String, title: String, content: String, tags: String): Boolean {
        if (project.isBlank() || title.isBlank() || content.isBlank()) return false
        val v = ContentValues().apply { put("project_key",project.take(180)); put("title",title.take(180)); put("content",content.take(12000)); put("tags",tags.take(500)); put("updated_at",System.currentTimeMillis()) }
        return writableDatabase.insertWithOnConflict("memories",null,v,SQLiteDatabase.CONFLICT_REPLACE) != -1L
    }
    @Synchronized fun searchMemory(query: String, project: String, limit: Int = 20): JSONArray {
        val out = JSONArray(); val terms = query.trim().split(Regex("\\\\s+")).filter { it.length >= 2 }.take(8)
        val clauses = terms.map { "(title LIKE ? OR content LIKE ? OR tags LIKE ?)" }
        val args = mutableListOf<String>(); if (project.isNotBlank()) args.add(project)
        terms.forEach { t -> repeat(3) { args.add("%"+t+"%") } }
        val filters = mutableListOf<String>(); if (project.isNotBlank()) filters.add("project_key=?"); if (clauses.isNotEmpty()) filters.add(clauses.joinToString(" OR ","(",")"))
        val where = if (filters.isEmpty()) "1=1" else filters.joinToString(" AND ")
        readableDatabase.rawQuery("SELECT project_key,title,content,tags,updated_at FROM memories WHERE $where ORDER BY updated_at DESC LIMIT ?",(args+limit.coerceIn(1,50).toString()).toTypedArray()).use { c -> while(c.moveToNext()) out.put(JSONObject().put("project_key",c.getString(0)).put("title",c.getString(1)).put("content",c.getString(2)).put("tags",c.getString(3)).put("updated_at",c.getLong(4))) }
        return out
    }
    @Synchronized fun saveSkill(name: String, description: String, instructions: String, tags: String): Boolean {
        if (name.isBlank() || description.isBlank() || instructions.isBlank()) return false
        val v=ContentValues().apply { put("name",name.trim().take(100)); put("description",description.take(500)); put("instructions",instructions.take(16000)); put("tags",tags.take(500)); put("updated_at",System.currentTimeMillis()) }
        return writableDatabase.insertWithOnConflict("skills",null,v,SQLiteDatabase.CONFLICT_REPLACE) != -1L
    }
    @Synchronized fun listSkills(query: String, limit: Int = 50): JSONArray {
        val out=JSONArray(); val q=query.trim(); val where=if(q.isBlank()) "" else "WHERE name LIKE ? OR description LIKE ? OR tags LIKE ?"
        val args=if(q.isBlank()) arrayOf(limit.coerceIn(1,100).toString()) else arrayOf("%$q%","%$q%","%$q%",limit.coerceIn(1,100).toString())
        readableDatabase.rawQuery("SELECT name,description,instructions,tags,updated_at FROM skills $where ORDER BY updated_at DESC LIMIT ?",args).use { c -> while(c.moveToNext()) out.put(JSONObject().put("name",c.getString(0)).put("description",c.getString(1)).put("instructions",c.getString(2)).put("tags",c.getString(3)).put("updated_at",c.getLong(4))) }
        return out
    }
}