package com.mawaqiti.chatgptnative

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.res.ColorStateList
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import android.util.Base64
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.util.Log
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import java.util.Locale
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var modelSpinner: Spinner
    private lateinit var chat: TextView
    private lateinit var prompt: EditText
    private lateinit var sendButton: Button
    @Volatile private var requestInFlight = false
    private lateinit var loginButton: Button
    private val models = mutableListOf<String>()
    private var selectedModel: String? = null
    private lateinit var screenHost: FrameLayout
    private lateinit var shell: LinearLayout
    private lateinit var drawer: LinearLayout
    private lateinit var chatScreen: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var chatWelcome: LinearLayout
    private var currentScreen = "chat"
    private val screenBackStack = mutableListOf<String>()
    private val uiPrefs by lazy { getSharedPreferences("assistant_ui", MODE_PRIVATE) }
    private val taskStore by lazy { AgentTaskStore(this) }
    private val lightTheme get() = uiPrefs.getBoolean("light_theme", false)
    private val C_BG get() = if (lightTheme) Color.rgb(246, 248, 252) else Color.rgb(12, 18, 30)
    private val C_PANEL get() = if (lightTheme) Color.rgb(232, 237, 245) else Color.rgb(23, 32, 48)
    private val C_CARD get() = if (lightTheme) Color.rgb(220, 228, 240) else Color.rgb(30, 41, 59)
    private val C_ACCENT = Color.rgb(45, 125, 246)
    private val C_TEXT get() = if (lightTheme) Color.rgb(20, 29, 43) else Color.rgb(241, 245, 249)
    private val C_MUTED get() = if (lightTheme) Color.rgb(83, 98, 118) else Color.rgb(160, 174, 192)
    private val liteModels = mutableSetOf<String>()
    private var session: Session? = null
    private val store by lazy { SecureSessionStore(this) }
    private val githubStore by lazy { GitHubTokenStore(this) }
    private var activeConversationId = "default"
    private var attachedContext = ""
    private var lastAnswer = ""
    private var speechTts: TextToSpeech? = null
    @Volatile private var cloudScanRunning = false

    data class Session(val access: String, val refresh: String?, val idToken: String?, val accountId: String, val expiresAt: Long)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.rgb(12, 18, 30)
        window.navigationBarColor = Color.rgb(12, 18, 30)
        activeConversationId = uiPrefs.getString("active_conversation", "default") ?: "default"
        selectedModel = uiPrefs.getString("selected_model", null)
        speechTts = TextToSpeech(this) { result -> if (result == TextToSpeech.SUCCESS) speechTts?.language = Locale.getDefault() }
        buildUi()
        worker.execute {
            try {
                val recovery = CodexToolRuntime.recoverPersistedJobs(this)
                Log.i("AgentRecovery", recovery.take(4000))
            } catch (e: Exception) {
                Log.e("AgentRecovery", "Could not reconcile persisted Termux jobs", e)
            }
        }
        session = store.read()
        if (session != null) {
            status.text = "الجلسة محفوظة — جارٍ فحص اتصال الحساب..."
            loadModels()
        } else {
            status.text = "غير متصل. سجّل الدخول بحساب ChatGPT."
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int = 18): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun label(text: String, size: Float = 14f, color: Int = C_TEXT, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(2), dp(5), dp(2), dp(5))
        }
    private fun button(text: String, onClick: () -> Unit, primary: Boolean = false): Button =
        Button(this).apply {
            this.text = text; isAllCaps = false; textSize = 13f
            setTextColor(if (primary) Color.WHITE else C_TEXT)
            background = rounded(if (primary) C_ACCENT else C_CARD, 14)
            setOnClickListener { onClick() }
        }
    private fun sectionTitle(text: String): TextView = label(text, 18f, C_TEXT, true).apply {
        setPadding(0, dp(14), 0, dp(8))
    }

    private fun buildUi() {
        val frame = FrameLayout(this).apply { setBackgroundColor(C_BG) }
        ViewCompat.setOnApplyWindowInsetsListener(frame) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            // Move the entire app content above the keyboard without double-counting
            // the navigation bar. When the IME closes, the system-bar inset is restored.
            view.setPadding(0, systemBars.top, 0, maxOf(systemBars.bottom, ime.bottom))
            insets
        }
        shell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C_BG) }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8)); setBackgroundColor(C_BG)
        }
        val menu = button("☰", { toggleDrawer() })
        toolbar.addView(menu, LinearLayout.LayoutParams(dp(48), dp(46)))
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
        titleBox.addView(label("مساعد ChatGPT", 18f, C_TEXT, true))
        titleBox.addView(label("مساحة عملك الذكية", 11f, C_MUTED))
        toolbar.addView(titleBox, LinearLayout.LayoutParams(0, -2, 1f))
        shell.addView(toolbar)
        status = label("جارٍ التهيئة...", 12f, Color.rgb(147, 197, 253)).apply {
            setPadding(dp(16), dp(7), dp(16), dp(7)); background = rounded(C_PANEL, 12)
        }
        shell.addView(status, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), 0, dp(12), dp(8)) })
        screenHost = FrameLayout(this)
        shell.addView(screenHost, LinearLayout.LayoutParams(-1, 0, 1f))
        frame.addView(shell, FrameLayout.LayoutParams(-1, -1))
        drawer = buildDrawer()
        drawer.visibility = View.GONE
        frame.addView(drawer, FrameLayout.LayoutParams(dp(292), -1, Gravity.START))
        setContentView(frame)
        ViewCompat.requestApplyInsets(frame)
        chatScreen = buildChatScreen()
        showScreen("chat")
    }

    private fun buildChatScreen(): LinearLayout {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(4), dp(14), dp(8)) }
        chatWelcome = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(8), dp(3), dp(8), dp(3))
        }
        chatWelcome.addView(label("كيف أستطيع مساعدتك؟", 18f, C_TEXT, true).apply { gravity = Gravity.CENTER })
        chatWelcome.addView(label("أرسل طلبك عبر اتصال Codex الحالي", 11f, C_MUTED).apply { gravity = Gravity.CENTER })
        page.addView(chatWelcome, LinearLayout.LayoutParams(-1, -2))
        chat = label("ابدأ محادثة جديدة بكتابة رسالتك في الأسفل.", 14f, C_TEXT)
        chat.setPadding(dp(12), dp(12), dp(12), dp(12))
        chat.gravity = Gravity.TOP or Gravity.START
        chat.setLineSpacing(dp(3).toFloat(), 1f)
        chatScroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(chat, ViewGroup.LayoutParams(-1, -2))
        }
        chatScroll.background = rounded(C_PANEL, 18)
        page.addView(chatScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(5), dp(4), dp(5), dp(4))
            minimumHeight = dp(50)
            background = rounded(C_CARD, 16)
        }
        prompt = EditText(this).apply {
            hint = "اكتب رسالتك..."
            setTextColor(C_TEXT); setHintTextColor(C_MUTED); textSize = 14f
            setBackgroundColor(Color.TRANSPARENT)
            minLines = 1; maxLines = 3
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            setPadding(dp(7), dp(4), dp(7), dp(4))
        }
        sendButton = button("↑", { sendMessage() }, true).apply {
            textSize = 18f
            minHeight = dp(38); minimumHeight = dp(38)
            minWidth = dp(40); minimumWidth = dp(40)
            setPadding(0, 0, 0, 0)
        }
        composer.addView(sendButton, LinearLayout.LayoutParams(dp(40), dp(40)))
        fun addComposerAction(symbol: String, description: String, action: () -> Unit) {
            val control = TextView(this).apply {
                text = symbol; contentDescription = description
                gravity = Gravity.CENTER; textSize = 18f; setTextColor(C_TEXT)
                background = rounded(C_PANEL, 11)
                setOnClickListener { action() }
            }
            composer.addView(control, LinearLayout.LayoutParams(dp(34), dp(38)).apply {
                marginStart = dp(3); marginEnd = dp(3)
            })
        }
        addComposerAction("🔊", "قراءة آخر رد", { speakLastAnswer() })
        addComposerAction("🎙", "إدخال صوتي", { startVoiceInput() })
        addComposerAction("＋", "إرفاق ملف نصي", { chooseTextFile() })
        composer.addView(prompt, LinearLayout.LayoutParams(0, dp(42), 1f))
        val lp = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        page.addView(composer, lp)
        restoreChat()
        return page
    }

    private fun buildDrawer(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(28), dp(14), dp(18))
            setBackgroundColor(C_PANEL); elevation = dp(18).toFloat()
        }
        panel.addView(label("مساعد ChatGPT", 21f, C_TEXT, true))
        panel.addView(label("قائمة مساحة العمل", 12f, C_MUTED))
        panel.addView(button("＋  محادثة جديدة", {
            newConversation(); showScreen("chat"); toggleDrawer()
        }, true), LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(18); bottomMargin = dp(12) })
        val entries = listOf(
            "chat" to "◉   المحادثة", "history" to "▤   سجل المحادثات", "tasks" to "✓   المهام والعمليات",
            "tools" to "⚒   الأدوات المتصلة", "projects" to "▣   المشاريع والمستودعات",
            "files" to "▤   الملفات والمرفقات", "settings" to "⚙   الإعدادات"
        )
        entries.forEach { (key, text) ->
            panel.addView(button(text, { showScreen(key); toggleDrawer() }), LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(3) })
        }
        val spacer = View(this); panel.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))
        panel.addView(label("الاتصال بالحساب والنماذج موجود داخل الإعدادات.", 11f, C_MUTED))
        return panel
    }

    private fun toggleDrawer() { drawer.visibility = if (drawer.visibility == View.VISIBLE) View.GONE else View.VISIBLE }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::drawer.isInitialized && drawer.visibility == View.VISIBLE) {
            drawer.visibility = View.GONE
            return
        }
        if (screenBackStack.isNotEmpty()) {
            val previous = screenBackStack.removeAt(screenBackStack.lastIndex)
            showScreen(previous, addToBackStack = false)
            return
        }
        if (currentScreen != "chat") {
            showScreen("chat", addToBackStack = false)
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("الخروج من التطبيق")
            .setMessage("هل تريد إغلاق التطبيق الآن؟")
            .setNegativeButton("البقاء", null)
            .setPositiveButton("خروج") { _, _ -> finish() }
            .show()
    }

    private fun showScreen(key: String, addToBackStack: Boolean = true) {
        if (key != currentScreen && addToBackStack) screenBackStack.add(currentScreen)
        currentScreen = key
        screenHost.removeAllViews()
        val view = when (key) {
            "chat" -> chatScreen
            "history" -> conversationsScreen()
            "settings" -> buildSettingsScreen()
            "tasks" -> tasksScreen()
            "tools" -> toolsScreen()
            "projects" -> projectsScreen()
            else -> filesScreen()
        }
        screenHost.addView(view, FrameLayout.LayoutParams(-1, -1))
    }

    private fun toolsScreen(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        box.addView(sectionTitle("مركز الأدوات المتصلة"))
        val model = selectedModel ?: "لم يتم اختيار نموذج"
        box.addView(label("النموذج الحالي: $model", 12f, C_TEXT, true))
        val canScanCloud = selectedModel != null && session != null
        box.addView(label("تُرسل الأدوات المحلية والسحابية المتاحة مع كل طلب؛ ونتائج الفحص لا تمنع إتاحة أي أداة. العمليات الحساسة تبقى خاضعة لموافقتك.", 12f, Color.rgb(74, 190, 130)))
        box.addView(sectionTitle("اكتشاف الأدوات السحابية"))
        box.addView(label("يفحص التطبيق قبول واجهة Codex للأدوات السحابية الموثقة، ثم يسجل هل استُخدمت فعلياً أم قُبل تعريفها فقط. هذا الفحص لا يكشف تلقائياً كل خدمات حساب ChatGPT أو الاتصالات الخاصة غير المهيأة.", 12f, C_MUTED))
        box.addView(button("فحص الأدوات السحابية الآن", { discoverCloudTools() }, true).apply { isEnabled = canScanCloud })
        val scan = try { JSONArray(uiPrefs.getString("cloud_discovery_$model", "[]")) } catch (_: Exception) { JSONArray() }
        val enabledCloud = try { JSONArray(uiPrefs.getString("cloud_enabled_tools_$model", "[]")) } catch (_: Exception) { JSONArray() }
        box.addView(label("الأدوات السحابية المفعّلة للمحادثة: " +
            (if (enabledCloud.length() == 0) "لا توجد أدوات مؤكدة بعد" else (0 until enabledCloud.length()).joinToString("، ") { enabledCloud.optString(it) }),
            12f, if (enabledCloud.length() == 0) C_MUTED else Color.rgb(74, 190, 130)))
        if (scan.length() > 0) {
            box.addView(label("آخر فحص: ${scan.length()} نتيجة", 13f, C_TEXT, true))
            for (i in 0 until scan.length()) {
                val item = scan.optJSONObject(i) ?: continue
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(11), dp(8), dp(11), dp(8)); background = rounded(C_PANEL)
                    addView(label(item.optString("tool_type"), 13f, C_TEXT, true))
                    addView(label(item.optString("status"), 11f, C_MUTED))
                    addView(button("نسخ نتيجة الفحص", { copyText(item.toString(2), "نتيجة فحص الأداة") }))
                }
                box.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            }
            box.addView(button("نسخ تقرير اكتشاف الأدوات كاملاً", { copyText(scan.toString(2), "تقرير اكتشاف الأدوات") }))
        } else box.addView(label("لم يُجرَ فحص سحابي بعد.", 12f, C_MUTED))
        box.addView(sectionTitle("أدوات الجهاز وطرفية Termux"))
        box.addView(label("• فحص اتصال Termux الحقيقي وبيئة Linux\n• تنفيذ أوامر Bash وتشغيل عمليات طويلة ومراقبتها\n• استرجاع العمليات بعد إعادة فتح التطبيق\n• قراءة وكتابة الملفات وإدارة مجلدات المشروع\n• حفظ مسارات المشاريع وملاحظات الاستكمال\n• اكتشاف أدوات Python وNode وGit وGradle وغيرها\n• تأكيد مطلوب قبل الحذف أو العمليات الحساسة أو النقل الخارجي", 13f, C_TEXT))
        box.addView(button("فتح طرفية Termux التفاعلية", {
            try { startActivity(Intent(this, com.termux.app.TermuxActivity::class.java)) }
            catch (e: Exception) { Toast.makeText(this, "تعذر فتح الطرفية: ${safeError(e)}", Toast.LENGTH_LONG).show() }
        }, true))
        box.addView(button("اختبار اتصال العقل بطرفية Termux", {
            status.text = "جارٍ اختبار الاتصال الحقيقي بالطرفية..."
            worker.execute {
                val result = try { JSONObject(CodexToolRuntime.execute(this, "termux_self_test", JSONObject()) { false }) }
                    catch (e: Exception) { JSONObject().put("ok", false).put("error", safeError(e)) }
                runOnUiThread {
                    val stdout = result.optString("stdout")
                    val passed = result.optBoolean("ok") && stdout.contains("CHATGPT_TERMUX_BRIDGE_OK") && stdout.contains("EXIT_CHECK=PASS")
                    status.text = if (passed) "نجح اتصال العقل بطرفية Termux فعلياً" else "لم يكتمل اختبار اتصال Termux"
                    android.app.AlertDialog.Builder(this)
                        .setTitle(if (passed) "اتصال Termux ناجح" else "تعذر إثبات اتصال Termux")
                        .setMessage((stdout + "\\n" + result.optString("stderr") + "\\n" + result.optString("error")).take(6000))
                        .setPositiveButton("إغلاق", null).show()
                }
            }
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
        box.addView(button("نسخ آخر رد", { copyText(lastAnswer.ifBlank { chat.text.toString() }, "آخر رد") }))
        box.addView(button("مشاركة آخر رد", {
            val value = lastAnswer.ifBlank { chat.text.toString() }
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, value), "مشاركة الرد"))
        }))
        return ScrollView(this).apply { addView(box) }
    }

    private fun discoverCloudTools() {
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
                Triple("code_interpreter", JSONObject().put("type", "code_interpreter")
                    .put("container", JSONObject().put("type", "auto")),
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
                            response.first == 400 || response.first == 404 || response.first == 422 ->
                                "لم يقبل النموذج/الواجهة تعريف الأداة • HTTP ${response.first}"
                            else -> "فشل الاختبار • HTTP ${response.first}"
                        }
                        val item = JSONObject().put("tool_type", toolType).put("http_status", response.first)
                            .put("accepted", accepted).put("invoked", invoked).put("completed", evidence.first)
                            .put("output_types", JSONArray(evidence.second.sorted()))
                            .put("event_types", JSONArray(evidence.third.sorted())).put("status", state)
                            .put("model", model).put("checked_at", java.time.OffsetDateTime.now().toString())
                            .put("response_excerpt", response.second.take(5000))
                        results.put(item)
                        recordTask("فحص سحابي: $toolType", state, item.toString())
                    } catch (e: Exception) {
                        val item = JSONObject().put("tool_type", toolType).put("accepted", false)
                            .put("invoked", false).put("status", "انتهى الاختبار دون إثبات التنفيذ: ${safeError(e)}")
                            .put("model", model).put("error", safeError(e))
                            .put("checked_at", java.time.OffsetDateTime.now().toString())
                        results.put(item)
                        recordTask("فشل فحص سحابي: $toolType", safeError(e), item.toString())
                    }
                }
                val extra = listOf(
                    "file_search" to "يتطلب مخزن ملفات/متجهات مهيأ",
                    "image_generation" to "لم يُختبر في هذه الجولة",
                    "computer" to "يتطلب بيئة تحكم وموافقة منفصلة",
                    "mcp" to "يتطلب خادم MCP واتصالاً مهيأ"
                )
                for ((name, reason) in extra) results.put(JSONObject().put("tool_type", name)
                    .put("accepted", false).put("invoked", false).put("status", "غير مختبر — $reason")
                    .put("model", model).put("checked_at", java.time.OffsetDateTime.now().toString()))
                val enabledCloud = JSONArray()
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    if (item.optBoolean("invoked", false)) enabledCloud.put(item.optString("tool_type"))
                }
                uiPrefs.edit().putString("cloud_discovery_$model", results.toString())
                    .putString("cloud_enabled_tools_$model", enabledCloud.toString()).apply()
                recordTask("اكتمل اكتشاف قدرات $model", "اكتملت الجولة: ${results.length()} بنود؛ المؤكد فعلياً ${enabledCloud.length()}")
                runOnUiThread { status.text = "اكتمل فحص $model: ${enabledCloud.length()} أداة مثبتة فعلياً." }
            } catch (e: Exception) {
                recordTask("تعذر إكمال اكتشاف قدرات $model", safeError(e))
                runOnUiThread { status.text = "تعذر إكمال الفحص: ${safeError(e)}" }
            } finally {
                cloudScanRunning = false
                runOnUiThread { if (currentScreen == "tools") showScreen("tools", addToBackStack = false) }
            }
        }
    }

    private fun inspectCloudEvidence(raw: String): Triple<Boolean, Set<String>, Set<String>> {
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

    private fun copyText(value: String, title: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(title, value))
        Toast.makeText(this, "تم نسخ $title", Toast.LENGTH_SHORT).show()
    }
    private fun filesScreen(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        box.addView(sectionTitle("مكتبة الملفات والمخرجات"))
        box.addView(label("سجّل الملفات التي أنشأها الوكيل داخل مساحة Termux، ثم ابحث عنها واعرض معاينة آمنة للملفات النصية.", 12f, C_MUTED))
        val pathInput = EditText(this).apply {
            hint = "المسار الكامل للملف داخل Termux أو التخزين المشترك"
            setTextColor(C_TEXT); setHintTextColor(C_MUTED); setSingleLine(true)
        }
        box.addView(pathInput)
        val projectInput = EditText(this).apply {
            hint = "معرّف المشروع (اختياري)"
            setTextColor(C_TEXT); setHintTextColor(C_MUTED); setSingleLine(true)
        }
        box.addView(projectInput)
        val result = label("الملفات المسجلة محفوظة محلياً في مكتبة دائمة.", 12f, C_TEXT)
        box.addView(result)
        box.addView(button("تسجيل الملف في المكتبة", {
            val path = pathInput.text.toString().trim()
            if (path.isBlank()) { result.text = "أدخل مسار الملف أولاً."; return@button }
            result.text = "جارٍ التحقق من الملف وتسجيل بياناته..."
            worker.execute {
                val args = JSONObject().put("path", path).put("project_key", projectInput.text.toString().trim())
                val response = try { JSONObject(CodexToolRuntime.execute(this, "agent_artifact_register", args) { false }) }
                    catch (e: Exception) { JSONObject().put("ok", false).put("error", safeError(e)) }
                runOnUiThread {
                    result.text = if (response.optBoolean("ok")) "تم تسجيل: ${response.optString("name")} — ${response.optString("mime_type")}"
                        else "تعذر التسجيل: ${response.optString("error", "فشل التحقق من الملف")}"
                }
            }
        }, true))
        val searchInput = EditText(this).apply {
            hint = "بحث بالاسم أو المسار أو نوع الملف أو رقم المهمة"
            setTextColor(C_TEXT); setHintTextColor(C_MUTED); setSingleLine(true)
        }
        box.addView(searchInput)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun refreshArtifacts() {
            list.removeAllViews()
            val items = AgentArtifactStore(this).search(searchInput.text.toString().trim(), projectInput.text.toString().trim(), 50)
            if (items.length() == 0) list.addView(label("لا توجد ملفات مطابقة. سجّل ملفاً أو غيّر عبارة البحث.", 12f, C_MUTED))
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(8), dp(10), dp(8)); background = rounded(C_PANEL, 12)
                }
                card.addView(label(item.optString("name"), 14f, C_TEXT, true))
                card.addView(label(item.optString("path"), 10f, C_MUTED))
                val size = item.optLong("size_bytes")
                card.addView(label(item.optString("mime_type") + " • " + size + " bytes • " + item.optString("preview_type"), 11f, C_MUTED))
                val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                actions.addView(button("نسخ المسار", { copyText(item.optString("path"), "مسار الملف") }))
                actions.addView(button("فتح الملف", {
                    val artifactId = item.optString("id")
                    worker.execute {
                        val response = try {
                            JSONObject(CodexToolRuntime.execute(this, "agent_artifact_open",
                                JSONObject().put("artifact_id", artifactId)) { true })
                        } catch (e: Exception) { JSONObject().put("ok", false).put("error", safeError(e)) }
                        runOnUiThread {
                            val message = if (response.optBoolean("ok")) response.optString("message")
                                else response.optString("error", "تعذر فتح الملف")
                            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                        }
                    }
                }))
                if (item.optString("preview_type") == "text") {
                    actions.addView(button("معاينة", {
                        worker.execute {
                            val response = try {
                                JSONObject(CodexToolRuntime.execute(this, "agent_artifact_preview",
                                    JSONObject().put("artifact_id", item.optString("id"))) { false })
                            } catch (e: Exception) { JSONObject().put("ok", false).put("error", safeError(e)) }
                            runOnUiThread {
                                val message = if (response.optBoolean("ok")) response.optString("preview") else response.optString("error")
                                android.app.AlertDialog.Builder(this).setTitle(item.optString("name"))
                                    .setMessage(message.take(24000)).setPositiveButton("إغلاق", null).show()
                            }
                        }
                    }))
                }
                card.addView(actions)
                list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            }
        }
        box.addView(button("تحديث المكتبة والبحث", { refreshArtifacts() }))
        val scroll = ScrollView(this).apply { addView(list) }
        box.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        refreshArtifacts()
        return box
    }

    private fun projectsScreen(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        box.addView(sectionTitle("مشاريع GitHub"))
        box.addView(label("اربط GitHub برمز وصول شخصي محدود الصلاحيات (Metadata: Read-only وContents: Read-only). يُحفظ الرمز مشفراً داخل Android Keystore.", 12f, C_MUTED))
        val tokenInput = EditText(this).apply { hint = if (githubStore.read() == null) "رمز GitHub الشخصي (اختياري)" else "يوجد رمز محفوظ — أدخل رمزاً جديداً للاستبدال"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setTextColor(C_TEXT); setHintTextColor(C_MUTED) }
        box.addView(tokenInput)
        box.addView(button("حفظ رمز GitHub بشكل مشفر", {
            val token = tokenInput.text.toString().trim()
            if (token.isBlank()) Toast.makeText(this, "أدخل رمز GitHub أولاً.", Toast.LENGTH_SHORT).show()
            else { githubStore.write(token); tokenInput.setText(""); tokenInput.hint = "تم حفظ الرمز بشكل مشفر"; Toast.makeText(this, "تم حفظ رمز GitHub محلياً.", Toast.LENGTH_SHORT).show() }
        }))
        box.addView(button("إزالة رمز GitHub", { githubStore.clear(); tokenInput.setText(""); tokenInput.hint = "لا يوجد رمز محفوظ" }))
        val owner = EditText(this).apply { hint = "اسم المستخدم أو المنظمة"; setSingleLine(true); setTextColor(C_TEXT); setHintTextColor(C_MUTED) }
        val repo = EditText(this).apply { hint = "اسم المستودع"; setSingleLine(true); setTextColor(C_TEXT); setHintTextColor(C_MUTED) }
        box.addView(owner)
        box.addView(repo)
        val result = label("أدخل مالك المستودع واسمه ثم اضغط استعراض.", 12f, C_TEXT)
        box.addView(button("استعراض المستودع والفروع", {
            val o = owner.text.toString().trim()
            val r = repo.text.toString().trim()
            if (!o.matches(Regex("[A-Za-z0-9_.-]+")) || !r.matches(Regex("[A-Za-z0-9_.-]+"))) {
                result.text = "تحقق من اسم المالك والمستودع."
            } else {
                result.text = "جارٍ الاتصال بـ GitHub..."
                worker.execute {
                    try {
                        val info = githubGet("https://api.github.com/repos/$o/$r")
                        val branchesJson = JSONArray(githubGetRaw("https://api.github.com/repos/$o/$r/branches?per_page=100"))
                        val names = (0 until branchesJson.length()).mapNotNull { branchesJson.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }
                        val summary = buildString {
                            append(info.optString("full_name"))
                            append("\n").append(info.optString("description", "لا يوجد وصف"))
                            append("\nالفرع الافتراضي: ").append(info.optString("default_branch"))
                            append("\nالفروع: ").append(names.joinToString(", ").ifBlank { "لا توجد فروع ظاهرة" })
                            append("\n").append(info.optString("html_url"))
                        }
                        runOnUiThread { result.text = summary }
                    } catch (e: Exception) {
                        runOnUiThread { result.text = "تعذر استعراض المستودع: ${safeError(e)}" }
                    }
                }
            }
        }, true))
        val scroll = ScrollView(this)
        scroll.addView(result)
        box.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        return box
    }

    private fun githubGet(url: String): JSONObject = JSONObject(githubGetRaw(url))

    private fun githubGetRaw(url: String): String {
        val conn = (URL(url).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "ChatGPTNativeAndroid")
            githubStore.read()?.let { setRequestProperty("Authorization", "Bearer $it") }
        }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) {
            val detail = try { JSONObject(body).optString("message") } catch (_: Exception) { "HTTP $code" }
            throw Exception("GitHub: $detail")
        }
        return body
    }

    private fun infoScreen(title: String, description: String): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(18), dp(20), dp(18)) }
        box.addView(sectionTitle(title))
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)); background = rounded(C_PANEL) }
        card.addView(label(description, 14f, C_TEXT))
        box.addView(card)
        return box
    }

    private fun buildSettingsScreen(): View {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(20)) }
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(sectionTitle("الإعدادات"))
        body.addView(label("الحساب والاتصال", 15f, Color.rgb(116, 174, 255), true))
        val account = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)); background = rounded(C_PANEL) }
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
        body.addView(sectionTitle("المظهر واللغة"))
        body.addView(settingsCard("اللغة", "الواجهة العربية حالياً؛ الترجمة الإنجليزية الكاملة لم تُفعّل بعد."))
        body.addView(button(if (lightTheme) "تفعيل المظهر الداكن" else "تفعيل المظهر الفاتح", {
            uiPrefs.edit().putBoolean("light_theme", !lightTheme).apply()
            recreate()
        }))
        body.addView(sectionTitle("الصوت والخصوصية"))
        body.addView(settingsCard("الصوت", "الإملاء الصوتي وقراءة الرد يستخدمان خدمات Android المتاحة على الجهاز"))
        body.addView(settingsCard("الخصوصية", "جلسة OAuth محفوظة مشفرة باستخدام Android Keystore"))
        body.addView(sectionTitle("معلومات الاتصال"))
        body.addView(settingsCard("حالة النظام", status.text.toString()))
        scroll.addView(body); page.addView(scroll)
        return page
    }

    private fun settingsCard(title: String, detail: String): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(C_PANEL); addView(label(title, 14f, C_TEXT, true)); addView(label(detail, 11f, C_MUTED))
        }.also { /* spacing is applied by the parent layout */ }

    private fun chooseTextFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/plain", "text/markdown", "application/json", "text/csv", "application/xml"))
        }
        startActivityForResult(intent, FILE_REQUEST)
    }

    private fun startVoiceInput() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "تحدث الآن")
            }
            startActivityForResult(intent, SPEECH_REQUEST)
        } catch (_: Exception) {
            Toast.makeText(this, "خدمة التعرف على الكلام غير متاحة على هذا الجهاز.", Toast.LENGTH_LONG).show()
        }
    }

    private fun speakLastAnswer() {
        val text = lastAnswer.ifBlank { chat.text.toString().takeLast(3500) }
        if (text.isBlank()) {
            Toast.makeText(this, "لا يوجد رد لقراءته.", Toast.LENGTH_SHORT).show()
            return
        }
        val tts = speechTts
        if (tts == null) Toast.makeText(this, "خدمة قراءة النص غير جاهزة على الجهاز.", Toast.LENGTH_SHORT).show()
        else tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
    }

    @Deprecated("Deprecated in Android API; retained for compatibility with minSdk 26")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            FILE_REQUEST -> {
                val uri = data.data ?: return
                try {
                    val content = contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = stream.readBytes()
                        if (bytes.size > 150_000) throw Exception("الملف أكبر من الحد المسموح 150 كيلوبايت")
                        String(bytes, StandardCharsets.UTF_8)
                    } ?: throw Exception("تعذر قراءة الملف")
                    attachedContext = content
                    Toast.makeText(this, "تم إرفاق محتوى الملف بالمحادثة.", Toast.LENGTH_SHORT).show()
                    if (currentScreen == "files") showScreen("files")
                } catch (e: Exception) {
                    Toast.makeText(this, "تعذر إرفاق الملف: ${safeError(e)}", Toast.LENGTH_LONG).show()
                }
            }
            SPEECH_REQUEST -> {
                val spoken = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!spoken.isNullOrBlank()) prompt.append(if (prompt.text.isNullOrBlank()) spoken else " $spoken")
            }
        }
    }

    private fun conversationsScreen(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        box.addView(sectionTitle("سجل المحادثات"))
        box.addView(button("＋ بدء محادثة جديدة", { newConversation(); showScreen("chat") }, true))
        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val ids = try { JSONArray(uiPrefs.getString("conversation_ids", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in ids.length() - 1 downTo 0) {
            val id = ids.optString(i)
            val title = uiPrefs.getString("thread_title_$id", "محادثة")
            val preview = uiPrefs.getString("thread_$id", "") ?: ""
            list.addView(button("$title\n${preview.take(90)}", {
                saveChat()
                activeConversationId = id
                chat.text = uiPrefs.getString("thread_$id", "محادثة فارغة")
                uiPrefs.edit().putString("active_conversation", id).apply()
                showScreen("chat")
            }))
        }
        if (ids.length() == 0) list.addView(label("لا توجد محادثات محفوظة بعد.", 13f, C_MUTED))
        scroll.addView(list)
        box.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        return box
    }

    private fun newConversation() {
        saveChat()
        activeConversationId = System.currentTimeMillis().toString()
        chat.text = "محادثة جديدة"
        prompt.setText("")
        attachedContext = ""
        lastAnswer = ""
        saveChat()
    }

    private fun tasksScreen(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        box.addView(sectionTitle("سجل العمليات والنتائج"))
        box.addView(label("كل فحص أو طلب أو استدعاء أداة يسجل هنا. يمكنك نسخ نتيجة كل عملية أو التقرير الكامل وإرساله للمراجعة.", 12f, C_MUTED))
        box.addView(button("استعادة ومطابقة المهام مع Termux", {
            status.text = "جارٍ استرجاع حالات المهام المحفوظة..."
            worker.execute {
                val response = try {
                    JSONObject(CodexToolRuntime.execute(this, "termux_recover_jobs", JSONObject()) { false })
                } catch (e: Exception) { JSONObject().put("ok", false).put("error", safeError(e)) }
                runOnUiThread {
                    val message = if (response.optBoolean("ok")) {
                        "اكتملت مطابقة سجلات المهام: ${response.optInt("reconciled_tasks")} مهمة."
                    } else "تعذرت استعادة المهام: ${response.optString("error", "خطأ غير معروف")}"
                    status.text = message
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    if (currentScreen == "tasks") showScreen("tasks", addToBackStack = false)
                }
            }
        }, true))
        box.addView(button("تحديث قائمة المهام والأحداث", { showScreen("tasks", addToBackStack = false) }))
        migrateLegacyTaskLog()
        val log = try { taskStore.recentEvents(200) } catch (_: Exception) {
            try { JSONArray(uiPrefs.getString("task_log", "[]")) } catch (_: Exception) { JSONArray() }
        }
        val tasks = try { taskStore.recentTasks(100) } catch (_: Exception) { JSONArray() }
        box.addView(label("المهام المحفوظة دائماً: ${tasks.length()} • أحداث التنفيذ المحفوظة: ${log.length()}", 12f, C_TEXT, true))
        box.addView(button("نسخ سجل العمليات كاملاً", { copyText(log.toString(2), "سجل العمليات") }, true))
        if (tasks.length() > 0) {
            box.addView(sectionTitle("المهام الدائمة"))
            for (i in 0 until tasks.length()) {
                val task = tasks.optJSONObject(i) ?: continue
                box.addView(label("${task.optString("title")} • ${task.optString("status")}", 12f, C_TEXT))
                box.addView(button("تفاصيل المهمة ونسخها", {
                    android.app.AlertDialog.Builder(this)
                        .setTitle(task.optString("title"))
                        .setMessage(task.optString("status") + "\\n\\n" + task.optString("detail").take(5000))
                        .setPositiveButton("نسخ التفاصيل") { _, _ -> copyText(task.toString(2), "تفاصيل المهمة") }
                        .setNegativeButton("إغلاق", null).show()
                }))
            }
        }
        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (i in log.length() - 1 downTo 0) {
            val item = log.optJSONObject(i) ?: continue
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(9), dp(12), dp(9))
                background = rounded(C_PANEL)
                addView(label(item.optString("description"), 13f, C_TEXT, true))
                addView(label(item.optString("state"), 11f, C_MUTED))
                addView(button("نسخ تفاصيل هذه العملية ونتيجتها", { copyText(item.toString(2), "تفاصيل العملية") }))
            }
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
        }
        if (log.length() == 0) list.addView(label("ستظهر هنا عمليات الإرسال بعد استخدامها.", 13f, C_MUTED))
        scroll.addView(list)
        box.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        return box
    }

    private fun migrateLegacyTaskLog() {
        if (uiPrefs.getBoolean("task_log_migrated_to_sqlite", false)) return
        synchronized(this) {
            if (uiPrefs.getBoolean("task_log_migrated_to_sqlite", false)) return
            val legacy = try { JSONArray(uiPrefs.getString("task_log", "[]")) } catch (_: Exception) { JSONArray() }
            for (i in 0 until legacy.length()) {
                val item = legacy.optJSONObject(i) ?: continue
                try {
                    taskStore.appendEvent(
                        item.optString("task_id").takeIf { it.isNotBlank() },
                        item.optString("description", "سجل سابق"),
                        item.optString("state", "unknown"),
                        item.optString("details")
                    )
                } catch (_: Exception) { return }
            }
            uiPrefs.edit().putBoolean("task_log_migrated_to_sqlite", true).apply()
        }
    }

    private fun recordTask(description: String, state: String, details: String = "") {
        try { migrateLegacyTaskLog(); taskStore.appendEvent(null, description, state, details) }
        catch (e: Exception) { Log.e("AgentTaskStore", "Could not persist task event", e) }
        // Keep the previous preference journal as a compatibility fallback.
        val log = try { JSONArray(uiPrefs.getString("task_log", "[]")) } catch (_: Exception) { JSONArray() }
        log.put(JSONObject().put("description", description).put("state", state)
            .put("details", details.take(10000)).put("time", System.currentTimeMillis()))
        val trimmed = JSONArray()
        for (i in maxOf(0, log.length() - 40) until log.length()) trimmed.put(log.get(i))
        uiPrefs.edit().putString("task_log", trimmed.toString()).apply()
    }

    private fun restoreChat() {
        val saved = uiPrefs.getString("thread_$activeConversationId", null) ?: uiPrefs.getString("chat_text", null)
        if (!saved.isNullOrBlank()) chat.text = saved
        chatWelcome.visibility = if (saved.isNullOrBlank() || saved == "ابدأ محادثة جديدة بكتابة رسالتك في الأسفل.") View.VISIBLE else View.GONE
    }
    private fun saveChat() {
        val text = chat.text.toString()
        val ids = try { JSONArray(uiPrefs.getString("conversation_ids", "[]")) } catch (_: Exception) { JSONArray() }
        var exists = false
        for (i in 0 until ids.length()) if (ids.optString(i) == activeConversationId) exists = true
        if (!exists) ids.put(activeConversationId)
        val title = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() }?.take(48) ?: "محادثة جديدة"
        uiPrefs.edit().putString("active_conversation", activeConversationId)
            .putString("conversation_ids", ids.toString())
            .putString("thread_$activeConversationId", text)
            .putString("thread_title_$activeConversationId", title)
            .putString("chat_text", text).apply()
    }
    private fun logout() {
        store.clear()
        session = null; models.clear(); liteModels.clear(); selectedModel = null
        status.text = "تم تسجيل الخروج"
        chat.text = "تم تسجيل الخروج من الحساب. يمكنك تسجيل الدخول مجدداً من الإعدادات."
        saveChat()
        showScreen("settings")
    }

    private fun beginLogin() {
        loginButton.isEnabled = false
        status.text = "يتم فتح صفحة OpenAI الآمنة..."
        worker.execute {
            try {
                val verifier = randomUrl(48)
                val challenge = Base64.encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.US_ASCII)),
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
                )
                val stateValue = randomUrl(24)
                val redirect = "http://localhost:1455/auth/callback"
                val query = listOf(
                    "response_type" to "code",
                    "client_id" to CLIENT_ID,
                    "redirect_uri" to redirect,
                    "scope" to "openid profile email offline_access",
                    "state" to stateValue,
                    "code_challenge" to challenge,
                    "code_challenge_method" to "S256",
                    "id_token_add_organizations" to "true",
                    "codex_cli_simplified_flow" to "true"
                ).joinToString("&") { enc(it.first) + "=" + enc(it.second) }
                val authUrl = "https://auth.openai.com/oauth/authorize?$query"
                val server = ServerSocket(1455, 1, java.net.InetAddress.getByName("127.0.0.1"))
                runOnUiThread {
                    status.text = "أكمل تسجيل الدخول في المتصفح؛ سيعود التطبيق تلقائياً."
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(authUrl)))
                }
                server.soTimeout = 240_000
                val socket = server.accept()
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                val requestLine = reader.readLine() ?: throw Exception("لم يصل رد تسجيل الدخول")
                while (true) { val line = reader.readLine() ?: break; if (line.isEmpty()) break }
                val target = requestLine.split(" ").getOrNull(1) ?: ""
                val uri = android.net.Uri.parse("http://127.0.0.1$target")
                val code = uri.getQueryParameter("code")
                val returnedState = uri.getQueryParameter("state")
                val oauthError = uri.getQueryParameter("error_description") ?: uri.getQueryParameter("error")
                val html = if (code != null) "تم استلام رد تسجيل الدخول. يمكنك العودة إلى التطبيق." else "فشل تسجيل الدخول: ${oauthError ?: "لم يصل رمز التفويض"}"
                val bytes = "<html><meta charset=utf-8><body style='font-family:sans-serif;text-align:center;padding:40px'><h2>$html</h2></body></html>".toByteArray()
                socket.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(bytes); flush()
                }
                socket.close(); server.close()
                if (code == null) throw Exception(oauthError ?: "لم يتم استلام رمز الدخول")
                if (returnedState != stateValue) throw Exception("فشل التحقق الأمني من state")
                val token = exchangeCode(code, verifier, redirect)
                val account = accountId(token.optString("id_token"), token.optString("access_token"))
                    ?: throw Exception("لم يتم العثور على معرّف حساب ChatGPT في بيانات OAuth")
                val newSession = Session(
                    token.getString("access_token"),
                    token.optString("refresh_token").takeIf { it.isNotBlank() },
                    token.optString("id_token").takeIf { it.isNotBlank() },
                    account,
                    System.currentTimeMillis() + token.optLong("expires_in", 3600) * 1000
                )
                store.write(newSession)
                session = newSession
                runOnUiThread {
                    loginButton.isEnabled = true
                    status.text = "تم تسجيل الدخول بنجاح. جارٍ تحميل النماذج..."
                    loadModels()
                }
            } catch (e: Exception) {
                Log.e("ChatGPTNative", "OAuth failed", e)
                runOnUiThread { loginButton.isEnabled = true; status.text = "فشل تسجيل الدخول: ${safeError(e)}" }
            }
        }
    }

    private fun exchangeCode(code: String, verifier: String, redirect: String): JSONObject {
        val body = "grant_type=authorization_code&code=${enc(code)}&redirect_uri=${enc(redirect)}&client_id=${enc(CLIENT_ID)}&code_verifier=${enc(verifier)}"
        return requestJson("https://auth.openai.com/oauth/token", "POST", body, null, mapOf("Content-Type" to "application/x-www-form-urlencoded"))
    }

    private fun refreshSession(): Session {
        val old = session ?: throw Exception("الحساب غير متصل")
        val refresh = old.refresh ?: throw Exception("لا يوجد refresh token؛ أعد تسجيل الدخول")
        val body = JSONObject().put("grant_type", "refresh_token").put("refresh_token", refresh).put("client_id", CLIENT_ID).toString()
        val json = requestJson("https://auth.openai.com/oauth/token", "POST", body, null, mapOf("Content-Type" to "application/json"))
        val access = json.getString("access_token")
        val id = json.optString("id_token").takeIf { it.isNotBlank() } ?: old.idToken
        val account = accountId(id, access) ?: old.accountId
        val updated = Session(access, json.optString("refresh_token").takeIf { it.isNotBlank() } ?: refresh, id, account,
            System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000)
        session = updated; store.write(updated)
        return updated
    }

    private fun authorizedRequest(url: String, method: String = "GET", body: String? = null): JSONObject {
        var auth = session ?: throw Exception("سجّل الدخول أولاً")
        if (auth.expiresAt < System.currentTimeMillis() + 60_000 && auth.refresh != null) auth = refreshSession()
        fun call(s: Session) = requestJson(url, method, body, s, mapOf("Content-Type" to "application/json", "Accept" to "application/json"))
        return try { call(auth) } catch (e: HttpFailure) {
            if (e.code == 401) call(refreshSession()) else throw e
        }
    }

    private fun requestJson(url: String, method: String, body: String?, auth: Session?, extra: Map<String,String>): JSONObject {
        val conn = (URL(url).openConnection() as HttpsURLConnection).apply {
            requestMethod = method; connectTimeout = 25_000; readTimeout = 120_000
            setRequestProperty("User-Agent", "openai-codex/0.144.1")
            extra.forEach { (k,v) -> setRequestProperty(k,v) }
            if (auth != null) {
                setRequestProperty("Authorization", "Bearer ${auth.access}")
                setRequestProperty("chatgpt-account-id", auth.accountId)
            }
            if (body != null) { doOutput = true; outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) } }
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw HttpFailure(code, extractError(text, code))
        return JSONObject(text)
    }

    private fun loadModels() {
        if (session == null) { status.text = "سجّل الدخول أولاً"; return }
        status.text = "جارٍ جلب النماذج المتاحة من حسابك..."
        worker.execute {
            try {
                val version = try {
                    val reg = requestJson("https://registry.npmjs.org/@openai/codex/latest", "GET", null, null, mapOf("Accept" to "application/json"))
                    reg.optString("version").takeIf { it.matches(Regex("\\d+\\.\\d+\\.\\d+")) } ?: FALLBACK_VERSION
                } catch (_: Exception) { FALLBACK_VERSION }
                val json = authorizedRequest("$CODEX_BASE/models?client_version=${enc(version)}")
                val array = json.optJSONArray("models") ?: throw Exception("استجابة قائمة النماذج غير صالحة")
                val found = mutableListOf<String>()
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val slug = item.optString("slug")
                    val visibility = item.optString("visibility")
                    if (slug.isNotBlank() && item.opt("supported_in_api") != false && (visibility.isBlank() || visibility == "list")) found.add(slug)
                }
                if (found.isEmpty()) throw Exception("لم يرجع الحساب نماذج متاحة")
                val previousSelection = selectedModel
                models.clear(); models.addAll(found.distinct().sorted())
                liteModels.clear()
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    if (item.optBoolean("use_responses_lite", false)) liteModels.add(item.optString("slug"))
                }
                selectedModel = previousSelection?.takeIf { models.contains(it) } ?: models.firstOrNull()
                runOnUiThread {
                    if (::modelSpinner.isInitialized) {
                        modelSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, models)
                        val selectedIndex = models.indexOf(selectedModel).coerceAtLeast(0)
                        modelSpinner.setSelection(selectedIndex)
                    }
                    status.text = "الاتصال ناجح • تم اكتشاف ${models.size} نموذجاً من حسابك"
                    saveChat()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "تعذر جلب النماذج: ${safeError(e)}" }
            }
        }
    }

    private fun sendMessage() {
        if (requestInFlight) {
            status.text = "هناك طلب قيد التنفيذ؛ انتظر اكتماله قبل إرسال طلب آخر."
            return
        }
        var text = prompt.text.toString().trim()
        if (attachedContext.isNotBlank()) {
            text += "\n\nمحتوى الملف المرفق:\n" + attachedContext
            attachedContext = ""
        }
        if (text.isEmpty()) { prompt.error = "اكتب رسالة أولاً"; return }
        if (models.isEmpty()) { status.text = "سجّل الدخول وحمّل النماذج من الإعدادات أولاً"; return }
        val model = selectedModel?.takeIf { models.contains(it) } ?: models.first()
        val conversationId = activeConversationId
        val history = try { JSONArray(uiPrefs.getString("messages_$conversationId", "[]")) } catch (_: Exception) { JSONArray() }
        history.put(JSONObject().put("role", "user").put("content", text))
        uiPrefs.edit().putString("messages_$conversationId", history.toString()).apply()
        chatWelcome.visibility = View.GONE
        chat.append("\n\nأنت:\n$text\n\nالمساعد • $model:\nجارٍ إرسال الطلب واستقبال الرد...")
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
        recordTask("إرسال إلى $model: ${text.take(45)}", "قيد التنفيذ")
        saveChat()
        prompt.setText("")
        requestInFlight = true
        sendButton.isEnabled = false
        status.text = "جارٍ انتظار رد المساعد..."
        worker.execute {
            try {
                var auth = session ?: throw Exception("سجّل الدخول أولاً")
                if (auth.expiresAt < System.currentTimeMillis() + 60_000 && auth.refresh != null) auth = refreshSession()
                val body = JSONObject()
                    .put("model", model)
                    .put("instructions", "You are the autonomous software agent operating the integrated Termux Linux environment in this same Android app. You must work on the real local filesystem and verify every result; do not merely describe commands. At the start of a new work session, call termux_self_test once to prove the Android-to-Termux bridge works, then call termux_get_environment and termux_workspace_summary. Before choosing a project, inspect termux_list_workspaces and termux_list_jobs so you can resume saved projects and background work after app restarts. Also search agent_memory_search for relevant project decisions and constraints before asking the user to repeat context. Save durable non-secret decisions, verified environment facts and milestone outcomes with agent_memory_save, using a stable project_key. Never store credentials, personal secrets or raw sensitive file contents. Search agent_skill_list before repeating a substantial workflow; after a workflow is successfully completed and validated, capture reusable steps and validation checks with agent_skill_save. Skills are instructions only: inspect and validate any referenced script before execution, and never auto-run downloaded code. For a substantial project, use termux_remember_workspace with its path, label and concise non-secret progress notes; update these notes after major milestones. Use termux_list_directory and termux_read_file to inspect source, and termux_write_file to create or atomically replace source/config/test files. After producing a user-facing deliverable, register its verified path with agent_artifact_register and include project_key plus task_id when known. Use agent_artifact_search to find previous outputs and agent_artifact_preview only for text/source files; do not treat binary files as text. The artifact library stores metadata and paths, not copies of files; never claim it backs up or syncs the file contents. Use termux_run_command for short commands. For any long build, test suite, package install, server or script, call termux_start_job, retain its job_id, then repeatedly call termux_get_job_status with wait_seconds 3–10; inspect fresh output, diagnose errors, edit the source, and rerun tests until completion. Use termux_list_jobs to recover jobs if a prior chat/session was interrupted. Never infer success from a start response: require STATE=completed and EXIT_CODE=0, then verify expected artifacts exist and are non-empty; where possible inspect APK metadata and checksum. Do not claim tests, builds, installations or device actions that were not actually performed. Keep the user informed of meaningful progress and blockers. Use the supplied cwd for the selected project. Commands run as the normal Termux app user, never root. Ask for explicit approval for deletion, destructive commands, privilege escalation, access to sensitive files, and outbound transfer/publishing. Never request, print, or save access tokens, passwords, private keys or other credentials. If a command is denied or a tool fails, explain and choose a safe alternative rather than retrying around the approval.")
                    .put("input", JSONArray(uiPrefs.getString("messages_$conversationId", "[]")))
                    .put("stream", true)
                    .put("store", false)
                // Keep the existing Responses-Lite compatibility defaults unchanged.
                if (liteModels.contains(model)) {
                    body.put("reasoning", JSONObject().put("context", "all_turns"))
                    body.put("include", JSONArray().put("reasoning.encrypted_content"))
                    body.put("parallel_tool_calls", false)
                }
                // Always expose the local Termux/device function tools. The
                // use_responses_lite flag describes the transport mode; it is not
                // proof that the model cannot call our local function tools.
                // Only advertise tools that this app can execute and return as
                // function_call_output. Cloud-native tools such as code_interpreter,
                // web_search, computer and file_search are not handled by this
                // Responses-Lite tool loop. Advertising them makes the model emit
                // non-function tool calls that this client cannot dispatch.
                // Cloud capability probes remain isolated in the Tools screen.
                val requestTools = CodexToolRuntime.definitions()
                body.put("tools", requestTools).put("tool_choice", "auto")
                var roundInput = JSONArray(body.getJSONArray("input").toString())
                var answer = ""
                var rounds = 0
                while (rounds < 30) {
                    body.put("input", roundInput)
                    var response = codexResponse(auth, body)
                    if (response.first == 401) {
                        auth = refreshSession()
                        response = codexResponse(auth, body)
                    }
                    val cloudMarkers = listOf("web_search_call", "code_interpreter_call", "image_generation_call", "file_search_call", "mcp_list_tools", "mcp_call", "computer_call")
                    val detectedCloudEvents = cloudMarkers.filter { response.second.contains(it) }
                    if (detectedCloudEvents.isNotEmpty()) {
                        recordTask("أدوات سحابية في المحادثة", detectedCloudEvents.joinToString("، "),
                            JSONObject().put("detected_events", JSONArray(detectedCloudEvents))
                                .put("http_status", response.first).put("raw_response", response.second.take(10000)).toString())
                    }
                    if (response.first !in 200..299) {
                        recordTask("استجابة سحابية غير ناجحة", "HTTP ${response.first}: ${extractError(response.second, response.first)}", response.second.take(10000))
                        throw HttpFailure(response.first, extractError(response.second, response.first))
                    }
                    val turn = parseSseTurn(response.second)
                    if (turn.calls.length() == 0) {
                        answer = turn.text
                        break
                    }
                    for (i in 0 until turn.calls.length()) {
                        val call = turn.calls.getJSONObject(i)
                        val name = call.optString("name").trim()
                        val callId = call.optString("call_id").trim()
                        if (name.isBlank() || callId.isBlank()) throw Exception("استجابة أداة غير مكتملة: اسم الأداة أو call_id مفقود.")
                        val args = try { JSONObject(call.optString("arguments", "{}")) } catch (_: Exception) {
                            JSONObject().put("_invalid_arguments", true)
                        }
                        if (args.optBoolean("_invalid_arguments")) throw Exception("تعذر تحليل معاملات الأداة: $name")
                        if (name.startsWith("termux_")) runOnUiThread {
                            if (activeConversationId == conversationId) status.text = "المساعد يتصل بطرفية Termux: $name"
                        }
                        val output = CodexToolRuntime.execute(this, name, args) { message -> requestToolApproval(message) }
                        if (name.startsWith("termux_")) {
                            val exitMatch = Regex("EXIT_CODE=(\\d+)").find(output)
                            val exitCode = exitMatch?.groupValues?.getOrNull(1)
                            val liveState = when {
                                output.contains("STATE=running") -> "Termux ما زال ينفّذ العملية؛ تتم متابعة المخرجات..."
                                output.contains("STATE=completed") && exitCode == "0" -> "Termux أكمل العملية بنجاح • exit 0"
                                output.contains("STATE=completed") && exitCode != null -> "Termux أنهى العملية بخطأ • exit $exitCode"
                                output.contains("timeout") && output.contains("true") -> "انتهت مهلة انتظار الرد؛ قد تستمر العملية، افحص حالتها."
                                output.contains("ok") && output.contains("false") -> "تعذر تنفيذ أمر Termux؛ جارٍ تحليل الخطأ."
                                else -> "وصل رد من Termux • $name"
                            }
                            runOnUiThread { if (activeConversationId == conversationId) status.text = liveState }
                        }
                        roundInput.put(JSONObject().put("type", "function_call")
                            .put("call_id", callId).put("name", name).put("arguments", args.toString()))
                        roundInput.put(JSONObject().put("type", "function_call_output")
                            .put("call_id", callId).put("output", output))
                        recordTask("أداة Codex: $name", if (output.contains("\"error\"")) "لم تنفذ: $output" else "تمت معالجة طلب الأداة",
                            JSONObject().put("tool", name).put("arguments", args).put("output", output).toString())
                    }
                    rounds++
                }
                if (answer.isBlank()) throw Exception("تجاوز الوكيل الحد الآمن (30 جولة أدوات) أو لم يُرجع رداً نهائياً.")
                runOnUiThread {
                    lastAnswer = answer
                    val completedHistory = try { JSONArray(uiPrefs.getString("messages_$conversationId", "[]")) } catch (_: Exception) { JSONArray() }
                    completedHistory.put(JSONObject().put("role", "assistant").put("content", answer))
                    uiPrefs.edit().putString("messages_$conversationId", completedHistory.toString()).apply()
                    recordTask("اكتمل الطلب إلى $model", "نجاح • HTTP 200 • ${answer.length} حرفاً")
                    if (activeConversationId == conversationId) {
                        val currentText = chat.text.toString()
                        val loadingMarker = "جارٍ إرسال الطلب واستقبال الرد..."
                        chat.text = if (currentText.contains(loadingMarker)) {
                            currentText.replaceFirst(loadingMarker, answer)
                        } else {
                            currentText + "\n\nالمساعد • $model:\n$answer"
                        }
                        status.text = "تم الرد بنجاح • HTTP 200 • ${answer.length} حرفاً"
                        saveChat()
                        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (activeConversationId == conversationId) {
                        val currentText = chat.text.toString()
                        val loadingMarker = "جارٍ إرسال الطلب واستقبال الرد..."
                        val failureText = "تعذر إكمال الطلب: ${safeError(e)}"
                        chat.text = if (currentText.contains(loadingMarker)) {
                            currentText.replaceFirst(loadingMarker, failureText)
                        } else {
                            currentText + "\n\nالمساعد • تعذر إكمال الطلب:\n" + failureText
                        }
                        status.text = "تعذر إكمال الطلب"
                        saveChat()
                        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
                    }
                    recordTask("فشل الطلب إلى $model", safeError(e))
                }
            } finally {
                requestInFlight = false
                runOnUiThread {
                    sendButton.isEnabled = true
                    if (status.text.toString() == "جارٍ انتظار رد المساعد...") status.text = "أصبح بإمكانك إرسال طلب جديد."
                }
            }
        }
    }

    private fun codexResponse(auth: Session, body: JSONObject, readTimeoutMs: Int = 180_000): Pair<Int,String> {
        val conn = (URL("$CODEX_BASE/responses").openConnection() as HttpsURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 25_000; readTimeout = readTimeoutMs; doOutput = true
            setRequestProperty("Authorization", "Bearer ${auth.access}")
            setRequestProperty("chatgpt-account-id", auth.accountId)
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("User-Agent", "openai-codex/0.144.1")
            if (liteModels.contains(body.optString("model"))) setRequestProperty("x-openai-internal-codex-responses-lite", "true")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val result = stream?.bufferedReader()?.use { it.readText() } ?: ""
            return code to result
        } finally {
            conn.disconnect()
        }
    }

    private data class ParsedTurn(val text: String, val calls: JSONArray)

    private fun parseSseTurn(raw: String): ParsedTurn {
        val out = StringBuilder()
        var calls = JSONArray()
        val dataLines = mutableListOf<String>()
        fun consumeEvent() {
            if (dataLines.isEmpty()) return
            val data = dataLines.joinToString("\n").trim()
            dataLines.clear()
            if (data.isBlank() || data == "[DONE]") return
            val obj = try { JSONObject(data) } catch (_: Exception) { return }
            when (obj.optString("type")) {
                "response.output_text.delta" -> out.append(obj.optString("delta"))
                "response.completed" -> {
                    val output = obj.optJSONObject("response")?.optJSONArray("output") ?: JSONArray()
                    calls = JSONArray()
                    for (i in 0 until output.length()) {
                        val item = output.optJSONObject(i) ?: continue
                        when (item.optString("type")) {
                            "function_call" -> calls.put(item)
                            "message" -> {
                                val content = item.optJSONArray("content") ?: continue
                                for (j in 0 until content.length()) {
                                    val part = content.optJSONObject(j)
                                    if (part?.optString("type") == "output_text" && out.isEmpty()) out.append(part.optString("text"))
                                }
                            }
                        }
                    }
                }
                "error", "response.failed" -> {
                    val detail = obj.optJSONObject("response")?.optJSONObject("error")?.optString("message")
                        ?: obj.optJSONObject("error")?.optString("message") ?: obj.toString()
                    throw Exception(detail)
                }
            }
        }
        raw.lineSequence().forEach { line ->
            when {
                line.isBlank() -> consumeEvent()
                line.startsWith("data:") -> dataLines.add(line.removePrefix("data:").trimStart())
            }
        }
        consumeEvent()
        // Some compatible endpoints may return a completed JSON object instead
        // of an SSE event stream. Decode that shape too, so HTTP 200 with a
        // normal Responses payload is not mistaken for an empty assistant turn.
        if (out.isEmpty() && calls.length() == 0) {
            val root = try { JSONObject(raw.trim()) } catch (_: Exception) { null }
            val responseObject = root?.optJSONObject("response") ?: root
            val output = responseObject?.optJSONArray("output")
            if (output != null) {
                for (i in 0 until output.length()) {
                    val item = output.optJSONObject(i) ?: continue
                    when (item.optString("type")) {
                        "function_call" -> calls.put(item)
                        "message" -> {
                            val content = item.optJSONArray("content") ?: continue
                            for (j in 0 until content.length()) {
                                val part = content.optJSONObject(j) ?: continue
                                if (part.optString("type") == "output_text") out.append(part.optString("text"))
                            }
                        }
                    }
                }
            }
            if (out.isEmpty()) out.append(responseObject?.optString("output_text") ?: "")
            if (out.isEmpty()) {
                val error = responseObject?.optJSONObject("error")?.optString("message")
                    ?: root?.optJSONObject("error")?.optString("message")
                if (!error.isNullOrBlank()) throw Exception(error)
            }
        }
        return ParsedTurn(out.toString(), calls)
    }
    private fun requestToolApproval(message: String): Boolean {
        val latch = java.util.concurrent.CountDownLatch(1)
        val approved = java.util.concurrent.atomic.AtomicBoolean(false)
        runOnUiThread {
            android.app.AlertDialog.Builder(this)
                .setTitle("تأكيد إجراء الوكيل")
                .setMessage(message)
                .setPositiveButton("السماح") { _, _ -> approved.set(true); latch.countDown() }
                .setNegativeButton("رفض") { _, _ -> latch.countDown() }
                .setOnCancelListener { latch.countDown() }
                .show()
        }
        return try { latch.await(90, java.util.concurrent.TimeUnit.SECONDS) && approved.get() }
        catch (_: InterruptedException) { Thread.currentThread().interrupt(); false }
    }

    private fun accountId(vararg tokens: String?): String? {
        for (token in tokens) {
            if (token.isNullOrBlank()) continue
            try {
                val payload = token.split(".").getOrNull(1) ?: continue
                val decoded = Base64.decode(payload.replace('-', '+').replace('_', '/'), Base64.URL_SAFE or Base64.NO_WRAP)
                val claims = JSONObject(String(decoded, StandardCharsets.UTF_8))
                val auth = claims.optJSONObject("https://api.openai.com/auth")
                val id = auth?.optString("chatgpt_account_id")?.takeIf { it.isNotBlank() }
                    ?: claims.optString("chatgpt_account_id").takeIf { it.isNotBlank() }
                    ?: claims.optJSONArray("organizations")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
                if (id != null) return id
            } catch (_: Exception) {}
        }
        return null
    }

    private fun randomUrl(bytes: Int): String {
        val b = ByteArray(bytes); SecureRandom().nextBytes(b)
        return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun extractError(body: String, code: Int): String = try {
        val o = JSONObject(body); o.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
            ?: o.optString("detail").takeIf { it.isNotBlank() } ?: "HTTP $code: $body"
    } catch (_: Exception) { "HTTP $code: ${body.take(500)}" }
    private fun safeError(e: Exception) = (e.message ?: e.javaClass.simpleName).take(350)
    private class HttpFailure(val code: Int, message: String): Exception(message)

    override fun onDestroy() { speechTts?.stop(); speechTts?.shutdown(); super.onDestroy(); worker.shutdownNow() }

    companion object {
        const val FILE_REQUEST = 7101
        const val SPEECH_REQUEST = 7102
        const val CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann"
        const val CODEX_BASE = "https://chatgpt.com/backend-api/codex"
        const val FALLBACK_VERSION = "0.144.1"
    }
}

private class GitHubTokenStore(private val activity: Activity) {
    private val prefs = activity.getSharedPreferences("github_secure", Activity.MODE_PRIVATE)
    private val alias = "github_personal_access_token_key"

    private fun key(): SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    fun write(token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(token.toByteArray(StandardCharsets.UTF_8))
        prefs.edit()
            .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun read(): String? = try {
        val iv = Base64.decode(prefs.getString("iv", null), Base64.NO_WRAP)
        val data = Base64.decode(prefs.getString("data", null), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data), StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
    } catch (_: Exception) { null }

    fun clear() { prefs.edit().remove("iv").remove("data").apply() }
}

private class SecureSessionStore(private val activity: Activity) {
    private val prefs = activity.getSharedPreferences("oauth_secure", Activity.MODE_PRIVATE)
    private val alias = "chatgpt_native_session_key"
    private fun key(): SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
    fun write(s: MainActivity.Session) {
        val json = JSONObject().put("access", s.access).put("refresh", s.refresh).put("id", s.idToken)
            .put("account", s.accountId).put("expires", s.expiresAt).toString().toByteArray(StandardCharsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(json)
        prefs.edit().putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("data", Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }
    fun clear() { prefs.edit().remove("iv").remove("data").apply() }
    fun read(): MainActivity.Session? = try {
        val iv = Base64.decode(prefs.getString("iv", null), Base64.NO_WRAP)
        val data = Base64.decode(prefs.getString("data", null), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val o = JSONObject(String(cipher.doFinal(data), StandardCharsets.UTF_8))
        MainActivity.Session(o.getString("access"), o.optString("refresh").takeIf { it.isNotBlank() },
            o.optString("id").takeIf { it.isNotBlank() }, o.getString("account"), o.getLong("expires"))
    } catch (_: Exception) { null }
}
