package com.mawaqiti.chatgptnative

import android.app.Application
import android.content.SharedPreferences
import android.os.Bundle
import org.json.JSONArray

/**
 * Watches the chat log and sends a phone notification when the agent answers
 * while the app is in the background. Keeps MainActivity unchanged.
 */
class AgentApplication : Application() {
    private var startedActivities = 0
    private var lastNotifiedAnswer: String? = null
    private var prefs: SharedPreferences? = null

    // Strong reference: SharedPreferences holds listeners weakly.
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || !key.startsWith("ui_")) return@OnSharedPreferenceChangeListener
        if (startedActivities > 0) return@OnSharedPreferenceChangeListener
        val activeId = prefs?.getString("active_conversation", "default") ?: "default"
        if (key != "ui_$activeId") return@OnSharedPreferenceChangeListener
        val last = lastAssistantAnswer(key) ?: return@OnSharedPreferenceChangeListener
        if (last == lastNotifiedAnswer) return@OnSharedPreferenceChangeListener
        lastNotifiedAnswer = last
        AgentNotifier.notify(this, MainActivity.NOTIFY_ANSWER, "ردّ الوكيل جاهز", last.lineSequence().firstOrNull()?.take(200) ?: last.take(200))
    }

    override fun onCreate() {
        super.onCreate()
        AgentNotifier.ensureChannel(this)
        val p = getSharedPreferences("assistant_ui", MODE_PRIVATE)
        prefs = p
        lastNotifiedAnswer = lastAssistantAnswer("ui_" + (p.getString("active_conversation", "default") ?: "default"))
        p.registerOnSharedPreferenceChangeListener(listener)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) { startedActivities++ }
            override fun onActivityStopped(activity: android.app.Activity) { if (startedActivities > 0) startedActivities-- }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
    }

    private fun lastAssistantAnswer(key: String): String? {
        val raw = prefs?.getString(key, "[]") ?: return null
        val items = try { JSONArray(raw) } catch (_: Exception) { return null }
        for (i in items.length() - 1 downTo 0) {
            val item = items.optJSONObject(i) ?: continue
            if (item.optString("kind") == "assistant") return item.optString("text").takeIf { it.isNotBlank() }
        }
        return null
    }
}
