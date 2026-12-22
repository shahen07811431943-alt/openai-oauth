package com.mawaqiti.chatgptnative

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import javax.net.ssl.HttpsURLConnection

// ---------- Tasks ----------

internal fun MainActivity.tasksScreen(): View {
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
    box.addView(sectionTitle("المهام والعمليات"))
    box.addView(label("كل طلب وأداة وعملية خلفية تُسجَّل هنا بشكل دائم.", 12f, C_MUTED))
    box.addView(button("استعادة ومطابقة المهام مع Termux", {
        status.text = "جارٍ استرجاع حالات المهام المحفوظة..."
        worker.execute {
            val response = try { JSONObject(CodexToolRuntime.execute(this, "termux_recover_jobs", JSONObject()) { false }) }
                catch (e: Exception) { JSONObject().put("ok", false).put("error", safeError(e)) }
            runOnUiThread {
                val message = if (response.optBoolean("ok")) "اكتملت مطابقة المهام: ${response.optInt("reconciled_tasks")}."
                    else "تعذرت الاستعادة: ${response.optString("error", "خطأ غير معروف")}"
                status.text = message
                if (currentScreen == "tasks") showScreen("tasks", addToBackStack = false)
            }
        }
    }, true))
    val tasks = try { taskStore.recentTasks(100) } catch (_: Exception) { JSONArray() }
    val log = try { taskStore.recentEvents(200) } catch (_: Exception) { JSONArray() }
    box.addView(label("المهام الدائمة: ${tasks.length()} • الأحداث: ${log.length()}", 12f, C_TEXT, true))
    val scroll = ScrollView(this)
    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    for (i in 0 until tasks.length()) {
        val task = tasks.optJSONObject(i) ?: continue
        list.addView(button("${task.optString("title")} • ${task.optString("status")}", {
            android.app.AlertDialog.Builder(this)
                .setTitle(task.optString("title"))
                .setMessage(task.optString("status") + "\n\n" + task.optString("detail").take(5000))
                .setPositiveButton("نسخ التفاصيل") { _, _ -> copyText(task.toString(2), "تفاصيل المهمة") }
                .setNegativeButton("إغلاق", null).show()
        }), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
    }
    for (i in log.length() - 1 downTo 0) {
        val item = log.optJSONObject(i) ?: continue
        list.addView(label("${item.optString("description")} — ${item.optString("state")}", 12f, C_MUTED))
    }
    scroll.addView(list)
    box.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    return box
}


internal fun MainActivity.recordTask(description: String, state: String, details: String = "") {
    try { taskStore.appendEvent(null, description, state, details) }
    catch (e: Exception) { Log.e("AgentTaskStore", "Could not persist task event", e) }
}


// ---------- Tools (cloud probe + local self-test) ----------

internal fun MainActivity.toolsScreen(): View {
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
    box.addView(sectionTitle("الأدوات والاختبارات"))
    val model = selectedModel ?: "لم يتم اختيار نموذج"
    box.addView(label("النموذج الحالي: $model", 12f, C_TEXT, true))
    box.addView(label("الأدوات المحلية (Termux والملفات والمخرجات) متاحة للوكيل دائماً. الأدوات السحابية تُفعَّل فقط بعد أن يثبت الفحص نجاحها لنموذجك.", 12f, C_MUTED))
    val canScanCloud = selectedModel != null && session != null
    box.addView(button("فحص الأدوات السحابية الآن", { discoverCloudTools() }, true).apply { isEnabled = canScanCloud })
    val scan = try { JSONArray(uiPrefs.getString("cloud_discovery_$model", "[]")) } catch (_: Exception) { JSONArray() }
    val enabledCloud = try { JSONArray(uiPrefs.getString("cloud_enabled_tools_$model", "[]")) } catch (_: Exception) { JSONArray() }
    box.addView(label("الأدوات السحابية المؤكدة: " +
        (if (enabledCloud.length() == 0) "لا توجد بعد" else (0 until enabledCloud.length()).joinToString("، ") { enabledCloud.optString(it) }),
        12f, if (enabledCloud.length() == 0) C_MUTED else C_OK))
    for (i in 0 until scan.length()) {
        val item = scan.optJSONObject(i) ?: continue
        val c = card()
        c.addView(label(item.optString("tool_type"), 13f, C_TEXT, true))
        c.addView(label(item.optString("status"), 11f, C_MUTED))
        box.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
    }
    box.addView(sectionTitle("اختبارات Termux"))
    box.addView(button("اختبار اتصال الوكيل بـ Termux", {
        status.text = "جارٍ اختبار الاتصال الحقيقي بالطرفية..."
        worker.execute {
            val result = try { JSONObject(CodexToolRuntime.execute(this, "termux_self_test", JSONObject()) { false }) }
                catch (e: Exception) { JSONObject().put("ok", false).put("error", safeError(e)) }
            runOnUiThread {
                val stdout = result.optString("stdout")
                val passed = result.optBoolean("ok") && stdout.contains("CHATGPT_TERMUX_BRIDGE_OK") && stdout.contains("EXIT_CHECK=PASS")
                status.text = if (passed) "نجح اتصال الوكيل بـ Termux" else "لم يكتمل اختبار Termux"
                android.app.AlertDialog.Builder(this)
                    .setTitle(if (passed) "اتصال Termux ناجح" else "تعذر إثبات اتصال Termux")
                    .setMessage((stdout + "\n" + result.optString("stderr") + "\n" + result.optString("error")).take(6000))
                    .setPositiveButton("إغلاق", null).show()
            }
        }
    }, true))
    box.addView(button("فتح طرفية Termux التفاعلية", {
        try { startActivity(Intent(this, com.termux.app.TermuxActivity::class.java)) }
        catch (e: Exception) { Toast.makeText(this, "تعذر فتح الطرفية: ${safeError(e)}", Toast.LENGTH_LONG).show() }
    }))
    box.addView(button("عرض التطبيقات القابلة للتشغيل", {
        try {
            val result = JSONObject(CodexToolRuntime.execute(this, "list_launcher_apps", JSONObject()) { false })
            val apps = result.optJSONArray("apps") ?: JSONArray()
            val lines = (0 until apps.length()).mapNotNull { i -> apps.optJSONObject(i)?.let { it.optString("label") + "  •  " + it.optString("package_name") } }
            android.app.AlertDialog.Builder(this).setTitle("التطبيقات المتاحة (${apps.length()})")
                .setMessage(lines.joinToString("\n").ifBlank { "لم يتم العثور على تطبيقات." }).setPositiveButton("إغلاق", null).show()
        } catch (e: Exception) { Toast.makeText(this, safeError(e), Toast.LENGTH_LONG).show() }
    }))
    return ScrollView(this).apply { addView(box) }
}


internal fun MainActivity.discoverCloudTools() {
    val model = selectedModel ?: run { status.text = "اختر نموذجاً أولاً"; return }
    val authAtStart = session ?: run { status.text = "سجّل الدخول أولاً"; return }
    if (cloudScanRunning) { status.text = "الفحص جارٍ بالفعل"; return }
    cloudScanRunning = true
    status.text = "جارٍ فحص قدرات النموذج عبر اتصال Codex الحالي..."
    recordTask("بدء اكتشاف الأدوات السحابية • $model", "قيد التنفيذ")
    worker.execute {
        val isLite = liteModels.contains(model)
        val probes = mutableListOf(
            Triple("web_search", JSONObject().put("type", "web_search"),
                "استخدم أداة البحث على الويب للعثور على صفحة OpenAI الرسمية التي تشرح أدوات Responses API. أعد عنوان الصفحة ورابطها باختصار."),
            Triple("code_interpreter", JSONObject().put("type", "code_interpreter").put("container", JSONObject().put("type", "auto")),
                "استخدم بيئة تنفيذ التعليمات البرمجية لحساب 137 × 239، ثم أعد الناتج فقط.")
        )
        val results = JSONArray()
        var auth = authAtStart
        try {
            for ((toolType, definition, promptText) in probes) {
                try {
                    val body = JSONObject().put("model", model)
                        .put("instructions", "This is an explicit capability test. Use the requested tool if available.")
                        .put("input", JSONArray().put(JSONObject().put("role", "user").put("content", promptText)))
                        .put("tools", JSONArray().put(definition)).put("tool_choice", "required")
                        .put("stream", true).put("store", false)
                    if (isLite) {
                        body.put("reasoning", JSONObject().put("context", "all_turns"))
                        body.put("include", JSONArray().put("reasoning.encrypted_content"))
                        body.put("parallel_tool_calls", false)
                    }
                    var response = codexResponse(auth, body, 45_000)
                    if (response.first == 401) {
                        auth = refreshSession()
                        response = codexResponse(auth, body, 45_000)
                    }
                    val evidence = inspectCloudEvidence(response.second)
                    val expected = if (toolType == "web_search") "web_search_call" else "code_interpreter_call"
                    val invoked = response.first in 200..299 && evidence.first && expected in evidence.second
                    val accepted = response.first in 200..299
                    val state = when {
                        invoked -> "متاحة واستُدعيت فعلياً • HTTP ${response.first}"
                        accepted -> "نجحت الاستجابة دون دليل استدعاء مكتمل؛ لا تُفعّل • HTTP ${response.first}"
                        response.first == 400 || response.first == 404 || response.first == 422 -> "لم يقبل النموذج/الواجهة تعريف الأداة • HTTP ${response.first}"
                        else -> "فشل الاختبار • HTTP ${response.first}"
                    }
                    val item = JSONObject().put("tool_type", toolType).put("http_status", response.first)
                        .put("accepted", accepted).put("invoked", invoked).put("completed", evidence.first)
                        .put("output_types", JSONArray(evidence.second.sorted()))
                        .put("event_types", JSONArray(evidence.third.sorted())).put("status", state)
                        .put("model", model).put("checked_at", java.time.OffsetDateTime.now().toString())
                    results.put(item)
                    recordTask("فحص سحابي: $toolType", state, item.toString())
                } catch (e: Exception) {
                    results.put(JSONObject().put("tool_type", toolType).put("accepted", false).put("invoked", false)
                        .put("status", "انتهى الاختبار دون إثبات التنفيذ: ${safeError(e)}").put("model", model))
                    recordTask("فشل فحص سحابي: $toolType", safeError(e))
                }
            }
            val enabledCloud = JSONArray()
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                if (item.optBoolean("invoked", false)) enabledCloud.put(item.optString("tool_type"))
            }
            uiPrefs.edit().putString("cloud_discovery_$model", results.toString())
                .putString("cloud_enabled_tools_$model", enabledCloud.toString()).apply()
            recordTask("اكتمل اكتشاف قدرات $model", "المؤكد فعلياً ${enabledCloud.length()}")
            runOnUiThread { status.text = "اكتمل فحص $model: ${enabledCloud.length()} أداة مؤكدة." }
        } catch (e: Exception) {
            recordTask("تعذر إكمال اكتشاف قدرات $model", safeError(e))
            runOnUiThread { status.text = "تعذر إكمال الفحص: ${safeError(e)}" }
        } finally {
            cloudScanRunning = false
            runOnUiThread { if (currentScreen == "tools") showScreen("tools", addToBackStack = false) }
        }
    }
}


internal fun MainActivity.inspectCloudEvidence(raw: String): Triple<Boolean, Set<String>, Set<String>> {
    val outputTypes = linkedSetOf<String>()
    val eventTypes = linkedSetOf<String>()
    var completed = false
    val data = StringBuilder()
    fun consume() {
        if (data.isEmpty()) return
        val payload = data.toString().trim()
        data.setLength(0)
        if (payload.isBlank() || payload == "[DONE]") return
        val obj = try { JSONObject(payload) } catch (_: Exception) { return }
        val type = obj.optString("type")
        if (type.isNotBlank()) eventTypes.add(type)
        if (type == "response.completed") {
            completed = true
            val output = obj.optJSONObject("response")?.optJSONArray("output") ?: JSONArray()
            for (i in 0 until output.length()) {
                output.optJSONObject(i)?.optString("type")?.takeIf { it.isNotBlank() }?.let(outputTypes::add)
            }
        }
    }
    raw.lineSequence().forEach { line ->
        when {
            line.isBlank() -> consume()
            line.startsWith("data:") -> {
                if (data.isNotEmpty()) data.append('\n')
                data.append(line.removePrefix("data:").trimStart())
            }
        }
    }
    consume()
    return Triple(completed, outputTypes, eventTypes)
}


// ---------- Projects and files ----------

internal fun MainActivity.projectsScreen(): View {
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
    box.addView(sectionTitle("المشاريع المحفوظة"))
    box.addView(label("المشاريع التي حفظها الوكيل داخل Termux مع ملاحظات الاستكمال.", 12f, C_MUTED))
    val result = label("جارٍ التحميل...", 12f, C_TEXT)
    val scroll = ScrollView(this).apply { addView(result) }
    box.addView(button("تحديث", { loadWorkspaces(result) }, true))
    box.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    loadWorkspaces(result)
    return box
}


internal fun MainActivity.loadWorkspaces(target: TextView) {
    worker.execute {
        val raw = try { JSONObject(CodexToolRuntime.execute(this, "termux_list_workspaces", JSONObject()) { false }).optString("stdout") }
            catch (e: Exception) { "تعذر التحميل: ${safeError(e)}" }
        runOnUiThread { target.text = raw.ifBlank { "لا توجد مشاريع محفوظة بعد." } }
    }
}


internal fun MainActivity.filesScreen(): View {
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
    box.addView(sectionTitle("المخرجات والملفات"))
    box.addView(label("كل ملف أنتجه الوكيل يُسجَّل هنا: يمكنك البحث فيه، ومعاينته إن كان نصياً، أو فتحه في تطبيق على الجهاز.", 12f, C_MUTED))
    val searchInput = EditText(this).apply {
        hint = "بحث بالاسم أو المسار أو نوع الملف"
        setTextColor(C_TEXT); setHintTextColor(C_MUTED); setSingleLine(true)
    }
    box.addView(searchInput)
    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun refresh() {
        list.removeAllViews()
        val items = AgentArtifactStore(this).search(searchInput.text.toString().trim(), "", 50)
        if (items.length() == 0) list.addView(label("لا توجد ملفات مطابقة بعد.", 12f, C_MUTED))
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val c = card()
            c.addView(label(item.optString("name"), 14f, C_TEXT, true))
            c.addView(label(item.optString("path"), 10f, C_MUTED))
            c.addView(label(item.optString("mime_type") + " • " + item.optLong("size_bytes") + " bytes", 11f, C_MUTED))
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(button("نسخ المسار", { copyText(item.optString("path"), "مسار الملف") }))
            actions.addView(button("عرض في الدردشة", {
                val msg = JSONObject().put("kind", "media").put("media_kind", item.optString("preview_type"))
                    .put("title", item.optString("name")).put("path", item.optString("path"))
                appendThreadItem(msg)
                showScreen("chat")
            }))
            c.addView(actions)
            list.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }
    searchInput.setOnEditorActionListener { _, _, _ -> refresh(); true }
    box.addView(button("تحديث القائمة", { refresh() }))
    box.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
    refresh()
    return box
}


// ---------- Settings and account ----------

internal fun MainActivity.settingsScreen(): View {
    val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(20)) }
    val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    body.addView(sectionTitle("الإعدادات"))
    body.addView(label("الحساب والاتصال", 15f, Color.rgb(116, 174, 255), true))
    val account = card()
    account.addView(label(if (session == null) "غير مسجل الدخول" else "حساب ChatGPT متصل أو محفوظ", 15f, C_TEXT, true))
    account.addView(label("تسجيل الدخول يستخدم نفس OAuth الحالي دون تغيير مساره أو بياناته.", 11f, C_MUTED))
    loginButton = button(if (session == null) "تسجيل الدخول بحساب ChatGPT" else "إعادة ربط حساب ChatGPT", { beginLogin() }, true)
    account.addView(loginButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
    account.addView(label("النماذج المتاحة في حسابك", 14f, C_TEXT, true))
    modelSpinner = Spinner(this)
    modelSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, if (models.isEmpty()) listOf("سجّل الدخول لتحميل النماذج") else models)
    selectedModel?.let { chosen -> val index = models.indexOf(chosen); if (index >= 0) modelSpinner.setSelection(index) }
    modelSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
        override fun onNothingSelected(parent: AdapterView<*>?) {}
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
            selectedModel = models.getOrNull(position)
            selectedModel?.let { uiPrefs.edit().putString("selected_model", it).apply() }
        }
    }
    account.addView(modelSpinner, LinearLayout.LayoutParams(-1, dp(48)))
    account.addView(button("تحديث قائمة النماذج", { loadModels() }), LinearLayout.LayoutParams(-1, dp(46)))
    account.addView(button("تسجيل الخروج", { logout() }), LinearLayout.LayoutParams(-1, dp(46)))
    body.addView(account)
    body.addView(sectionTitle("المظهر"))
    body.addView(button(if (lightTheme) "تفعيل المظهر الداكن" else "تفعيل المظهر الفاتح", {
        uiPrefs.edit().putBoolean("light_theme", !lightTheme).apply()
        recreate()
    }))
    body.addView(sectionTitle("الحالة"))
    body.addView(label(status.text.toString(), 12f, C_MUTED))
    val scroll = ScrollView(this)
    scroll.addView(body); page.addView(scroll)
    return page
}


internal fun MainActivity.logout() {
    store.clear()
    session = null; models.clear(); liteModels.clear(); selectedModel = null
    status.text = "تم تسجيل الخروج"
    showScreen("settings")
}
