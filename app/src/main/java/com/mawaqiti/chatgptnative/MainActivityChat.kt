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

// ---------- Chat screen ----------

internal fun MainActivity.buildChatScreen(): LinearLayout {
    val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(4), dp(10), dp(8)) }
    thread = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), dp(6), dp(4), dp(6)) }
    threadScroll = ScrollView(this).apply {
        isFillViewport = true
        clipToPadding = false
        addView(thread, ViewGroup.LayoutParams(-1, -2))
    }
    threadScroll.background = rounded(C_PANEL, 18)
    page.addView(threadScroll, LinearLayout.LayoutParams(-1, 0, 1f))
    attachedChip = label("", 11f, C_MUTED).apply { visibility = View.GONE }
    page.addView(attachedChip)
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
        minLines = 1; maxLines = 4
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        setPadding(dp(7), dp(4), dp(7), dp(4))
    }
    sendButton = button("↑", { sendMessage() }, true).apply { textSize = 18f; setPadding(0, 0, 0, 0) }
    composer.addView(sendButton, LinearLayout.LayoutParams(dp(40), dp(40)))
    fun addAction(symbol: String, description: String, action: () -> Unit) {
        val control = TextView(this).apply {
            text = symbol; contentDescription = description
            gravity = Gravity.CENTER; textSize = 17f; setTextColor(C_TEXT)
            background = rounded(C_PANEL, 11)
            setOnClickListener { action() }
        }
        composer.addView(control, LinearLayout.LayoutParams(dp(34), dp(38)).apply { marginStart = dp(3); marginEnd = dp(3) })
    }
    addAction("🔊", "قراءة آخر رد", { speakLastAnswer() })
    addAction("🎙", "إدخال صوتي", { startVoiceInput() })
    addAction("＋", "إرفاق ملف نصي", { chooseTextFile() })
    addAction("🖼", "إرفاق صورة", { chooseImage() })
    composer.addView(prompt, LinearLayout.LayoutParams(0, dp(42), 1f))
    page.addView(composer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    restoreThread()
    return page
}


internal fun MainActivity.conversationItems(id: String): JSONArray =
    try { JSONArray(uiPrefs.getString("ui_$id", "[]")) } catch (_: Exception) { JSONArray() }


internal fun MainActivity.restoreThread() {
    thread.removeAllViews()
    val items = conversationItems(activeConversationId)
    if (items.length() == 0) {
        thread.addView(label("ابدأ محادثة جديدة. يمكنك أن تطلب أي شيء: تحليل ملف، صنع أداة، أو عرض صورة أو فيديو أو صفحة.", 13f, C_MUTED))
    }
    for (i in 0 until items.length()) items.optJSONObject(i)?.let { thread.addView(buildItemView(it)) }
    threadScroll.post { threadScroll.fullScroll(View.FOCUS_DOWN) }
}


internal fun MainActivity.appendThreadItem(item: JSONObject) {
    val items = conversationItems(activeConversationId)
    items.put(item)
    uiPrefs.edit().putString("ui_$activeConversationId", items.toString()).apply()
    ensureConversationListed()
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
        addItemView(item)
    } else {
        runOnUiThread { addItemView(item) }
    }
}


internal fun MainActivity.addItemView(item: JSONObject) {
    thread.addView(buildItemView(item))
    threadScroll.post { threadScroll.fullScroll(View.FOCUS_DOWN) }
}


internal fun MainActivity.updateLastToolCard(callId: String, state: String, output: String) {
    val items = conversationItems(activeConversationId)
    for (i in items.length() - 1 downTo 0) {
        val item = items.optJSONObject(i) ?: continue
        if (item.optString("kind") == "tool" && item.optString("call_id") == callId) {
            item.put("state", state).put("output", output.take(20000))
            break
        }
    }
    uiPrefs.edit().putString("ui_$activeConversationId", items.toString()).apply()
    restoreThread()
}


internal fun MainActivity.ensureConversationListed() {
    val ids = try { JSONArray(uiPrefs.getString("conversation_ids", "[]")) } catch (_: Exception) { JSONArray() }
    for (i in 0 until ids.length()) if (ids.optString(i) == activeConversationId) return
    ids.put(activeConversationId)
    uiPrefs.edit().putString("conversation_ids", ids.toString()).apply()
}


internal fun MainActivity.conversationTitle(id: String): String {
    val items = conversationItems(id)
    for (i in 0 until items.length()) {
        val item = items.optJSONObject(i) ?: continue
        if (item.optString("kind") == "user") return item.optString("text").lineSequence().firstOrNull()?.take(48) ?: "محادثة"
    }
    return "محادثة جديدة"
}


internal fun MainActivity.buildItemView(item: JSONObject): View {
    return when (item.optString("kind")) {
        "user" -> bubble(item.optString("text"), C_CARD, alignEnd = true)
        "assistant" -> bubble(item.optString("text"), C_PANEL, alignEnd = false).also {
            it.setOnLongClickListener { copyText(item.optString("text"), "الرد"); true }
        }
        "notice" -> label(item.optString("text"), 12f, C_MUTED).apply { gravity = Gravity.CENTER }
        "tool" -> toolCard(item)
        "media" -> mediaCard(item)
        else -> label(item.optString("text"), 12f, C_MUTED)
    }
}


internal fun MainActivity.bubble(text: String, color: Int, alignEnd: Boolean): View {
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(9), dp(12), dp(9))
        background = rounded(color, 16)
    }
    box.addView(TextView(this).apply {
        this.text = text; textSize = 14f; setTextColor(C_TEXT)
        setTextIsSelectable(true); setLineSpacing(dp(2).toFloat(), 1f)
    })
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = if (alignEnd) Gravity.END else Gravity.START
        setPadding(0, dp(4), 0, dp(4))
    }
    val spacer = View(this)
    if (alignEnd) {
        row.addView(spacer, LinearLayout.LayoutParams(0, 1, 0.15f))
        row.addView(box, LinearLayout.LayoutParams(0, -2, 0.85f))
    } else {
        row.addView(box, LinearLayout.LayoutParams(0, -2, 0.85f))
        row.addView(spacer, LinearLayout.LayoutParams(0, 1, 0.15f))
    }
    return row
}


internal fun MainActivity.toolCard(item: JSONObject): View {
    val box = card()
    val state = item.optString("state", "جارٍ")
    box.addView(label("أداة: ${item.optString("tool")} • $state", 13f, C_TEXT, true))
    val details = TextView(this).apply {
        text = "المدخلات: " + item.optString("args").take(600) + "\n\nالنتيجة: " + item.optString("output").take(4000)
        textSize = 11f; setTextColor(C_MUTED); visibility = View.GONE; setTextIsSelectable(true)
        typeface = Typeface.MONOSPACE
    }
    box.addView(button("عرض التفاصيل", {
        details.visibility = if (details.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }))
    box.addView(details)
    box.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }
    return box
}


internal fun MainActivity.mediaCard(item: JSONObject): View {
    val box = card()
    val kind = item.optString("media_kind")
    val title = item.optString("title").ifBlank { kind }
    box.addView(label(title, 13f, C_TEXT, true))
    val path = item.optString("path")
    val url = item.optString("url")
    val html = item.optString("html")
    when (kind) {
        "image" -> {
            val image = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }
            box.addView(image, LinearLayout.LayoutParams(-1, dp(260)))
            worker.execute {
                val bitmap = try {
                    when {
                        path.isNotBlank() -> {
                            val safe = TermuxAgentPolicy.normalizeWorkspacePath(path)
                            if (safe == null) null else BitmapFactory.decodeFile(safe)
                        }
                        url.startsWith("https://") -> {
                            val conn = (URL(url).openConnection() as HttpsURLConnection).apply { connectTimeout = 20000; readTimeout = 30000 }
                            conn.inputStream.use { BitmapFactory.decodeStream(it) }
                        }
                        else -> null
                    }
                } catch (_: Exception) { null }
                runOnUiThread {
                    if (bitmap != null) image.setImageBitmap(bitmap)
                    else box.addView(label("تعذر عرض الصورة.", 11f, C_MUTED))
                }
            }
        }
        "video", "audio" -> {
            val player = VideoView(this)
            box.addView(player, LinearLayout.LayoutParams(-1, if (kind == "video") dp(220) else dp(60)))
            val controller = MediaController(this)
            controller.setAnchorView(player)
            player.setMediaController(controller)
            val safe = TermuxAgentPolicy.normalizeWorkspacePath(path)
            if (safe != null && File(safe).isFile) player.setVideoURI(Uri.fromFile(File(safe)))
            else if (url.startsWith("https://")) player.setVideoURI(Uri.parse(url))
            else box.addView(label("مسار الوسائط غير صالح.", 11f, C_MUTED))
        }
        "html" -> {
            val web = WebView(this)
            web.settings.javaScriptEnabled = true
            web.settings.domStorageEnabled = false
            web.settings.allowFileAccess = false
            web.settings.allowContentAccess = false
            web.settings.cacheMode = WebSettings.LOAD_NO_CACHE
            box.addView(web, LinearLayout.LayoutParams(-1, dp(340)))
            worker.execute {
                val content = if (html.isNotBlank()) html else {
                    val safe = TermuxAgentPolicy.normalizeWorkspacePath(path)
                    if (safe != null && File(safe).isFile) File(safe).readText().take(400_000) else "<p>تعذر تحميل الصفحة.</p>"
                }
                runOnUiThread { web.loadDataWithBaseURL(null, content, "text/html", "UTF-8", null) }
            }
        }
        "code", "text" -> {
            val text = TextView(this).apply {
                this.text = item.optString("text").take(40_000)
                textSize = 12f; setTextColor(C_TEXT); setTextIsSelectable(true)
                if (kind == "code") typeface = Typeface.MONOSPACE
            }
            if (kind == "code") box.addView(HorizontalScrollView(this).apply { addView(text) })
            else box.addView(text)
        }
        "link" -> {
            box.addView(label(url, 11f, C_MUTED))
            box.addView(button("فتح الرابط", {
                if (url.startsWith("https://")) startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                else Toast.makeText(this, "الروابط المسموحة HTTPS فقط.", Toast.LENGTH_SHORT).show()
            }, true))
        }
        else -> {
            box.addView(label(path, 11f, C_MUTED))
            box.addView(button("فتح الملف", {
                worker.execute {
                    val reg = try { JSONObject(CodexToolRuntime.execute(this, "agent_artifact_register", JSONObject().put("path", path)) { false }) }
                        catch (e: Exception) { JSONObject().put("ok", false).put("error", safeError(e)) }
                    if (!reg.optBoolean("ok")) {
                        runOnUiThread { Toast.makeText(this, reg.optString("error", "تعذر تسجيل الملف"), Toast.LENGTH_LONG).show() }
                    } else {
                        val artifactId = reg.optString("id").ifBlank { reg.optString("artifact_id") }
                        val opened = try {
                            JSONObject(CodexToolRuntime.execute(this, "agent_artifact_open", JSONObject().put("artifact_id", artifactId)) { message -> requestToolApproval(message) })
                        } catch (e: Exception) { JSONObject().put("ok", false).put("error", safeError(e)) }
                        runOnUiThread {
                            Toast.makeText(this, if (opened.optBoolean("ok")) opened.optString("message") else opened.optString("error", "تعذر فتح الملف"), Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }))
            box.addView(button("نسخ المسار", { copyText(path, "مسار الملف") }))
        }
    }
    box.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
    return box
}


internal fun MainActivity.speakLastAnswer() {
    val text = lastAnswer.ifBlank { "لا يوجد رد لقراءته." }
    val tts = speechTts
    if (tts == null) Toast.makeText(this, "خدمة قراءة النص غير جاهزة على الجهاز.", Toast.LENGTH_SHORT).show()
    else tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
}


internal fun MainActivity.newConversation() {
    activeConversationId = System.currentTimeMillis().toString()
    attachedTextContext = ""
    pendingImageDataUrl = null
    attachedChip.visibility = View.GONE
    lastAnswer = ""
    uiPrefs.edit().putString("active_conversation", activeConversationId).apply()
    restoreThread()
}


internal fun MainActivity.conversationsScreen(): View {
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
    box.addView(sectionTitle("سجل المحادثات"))
    box.addView(button("＋ بدء محادثة جديدة", { newConversation(); showScreen("chat") }, true))
    val scroll = ScrollView(this)
    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val ids = try { JSONArray(uiPrefs.getString("conversation_ids", "[]")) } catch (_: Exception) { JSONArray() }
    for (i in ids.length() - 1 downTo 0) {
        val id = ids.optString(i)
        list.addView(button(conversationTitle(id), {
            activeConversationId = id
            uiPrefs.edit().putString("active_conversation", id).apply()
            showScreen("chat")
        }), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
    }
    if (ids.length() == 0) list.addView(label("لا توجد محادثات محفوظة بعد.", 13f, C_MUTED))
    scroll.addView(list)
    box.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    return box
}
