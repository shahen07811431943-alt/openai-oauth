package com.mawaqiti.chatgptnative

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local second-layer repository allow/deny policy.
 *
 * GitHub App installation selection remains the primary security boundary.
 * This policy can only further restrict access; it must never grant GitHub
 * permissions that the installation itself does not have.
 */
internal class GitHubRepositoryAccessPolicy(context: Context) {
    private val prefs = context.getSharedPreferences("github_repository_policy", Context.MODE_PRIVATE)

    fun isAgentEnabled(): Boolean = prefs.getBoolean("agent_enabled", false)

    fun setAgentEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("agent_enabled", enabled).apply()
    }

    fun isAllowed(repositoryFullName: String): Boolean {
        if (!isAgentEnabled()) return false
        val normalized = normalize(repositoryFullName) ?: return false
        val denied = readSet("denied_repositories")
        if (normalized in denied) return false
        val allowed = readSet("allowed_repositories")
        return normalized in allowed
    }

    fun allow(repositoryFullName: String) {
        val normalized = normalize(repositoryFullName) ?: throw IllegalArgumentException("Invalid repository name")
        val allowed = readSet("allowed_repositories").toMutableSet()
        val denied = readSet("denied_repositories").toMutableSet()
        denied.remove(normalized)
        allowed.add(normalized)
        writeSet("allowed_repositories", allowed)
        writeSet("denied_repositories", denied)
    }

    fun deny(repositoryFullName: String) {
        val normalized = normalize(repositoryFullName) ?: throw IllegalArgumentException("Invalid repository name")
        val allowed = readSet("allowed_repositories").toMutableSet()
        val denied = readSet("denied_repositories").toMutableSet()
        allowed.remove(normalized)
        denied.add(normalized)
        writeSet("allowed_repositories", allowed)
        writeSet("denied_repositories", denied)
    }

    fun remove(repositoryFullName: String) {
        val normalized = normalize(repositoryFullName) ?: return
        val allowed = readSet("allowed_repositories").toMutableSet()
        val denied = readSet("denied_repositories").toMutableSet()
        allowed.remove(normalized)
        denied.remove(normalized)
        writeSet("allowed_repositories", allowed)
        writeSet("denied_repositories", denied)
    }

    fun allowedRepositories(): List<String> = readSet("allowed_repositories").sorted()
    fun deniedRepositories(): List<String> = readSet("denied_repositories").sorted()

    private fun readSet(key: String): Set<String> {
        val raw = try { JSONArray(prefs.getString(key, "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until raw.length()).mapNotNull { normalize(raw.optString(it)) }.toSet()
    }

    private fun writeSet(key: String, values: Set<String>) {
        val json = JSONArray()
        values.sorted().forEach { json.put(it) }
        prefs.edit().putString(key, json.toString()).apply()
    }

    private fun normalize(value: String): String? {
        val parts = value.trim().lowercase().split("/")
        if (parts.size != 2) return null
        val valid = Regex("[a-z0-9_.-]+")
        if (!valid.matches(parts[0]) || !valid.matches(parts[1])) return null
        return parts.joinToString("/")
    }
}
