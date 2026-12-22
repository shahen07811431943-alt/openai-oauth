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

internal fun MainActivity.parseSseTurn(raw: String): ParsedTurn {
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
            val error = responseObject?.optJSONObject("error")?.optString("message") ?: root?.optJSONObject("error")?.optString("message")
            if (!error.isNullOrBlank()) throw Exception(error)
        }
    }
    return ParsedTurn(out.toString(), calls)
}


internal fun MainActivity.requestToolApproval(message: String): Boolean {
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


// ---------- Agent loop ----------

internal fun MainActivity.sendMessage() {
    if (requestInFlight) { status.text = "هناك طلب قيد التنفيذ؛ انتظر اكتماله."; return }
    val typed = prompt.text.toString().trim()
    val imageUrl = pendingImageDataUrl
    if (typed.isEmpty() && imageUrl == null && attachedTextContext.isBlank()) { prompt.error = "اكتب رسالة أو أرفق ملفاً"; return }
    if (models.isEmpty()) { status.text = "سجّل الدخول وحمّل النماذج من الإعدادات أولاً"; return }
    val model = selectedModel?.takeIf { models.contains(it) } ?: models.first()
    var text = typed.ifBlank { "حلّل المرفق وأخبرني بما فيه." }
    if (attachedTextContext.isNotBlank()) {
        text += "\n\nمحتوى الملف المرفق:\n" + attachedTextContext
        attachedTextContext = ""
    }
    val displayText = if (imageUrl != null) "$text\n[صورة مرفقة]" else text
    pendingImageDataUrl = null
    attachedChip.visibility = View.GONE
    prompt.setText("")

    appendThreadItem(JSONObject().put("kind", "user").put("text", displayText))
    appendThreadItem(JSONObject().put("kind", "notice").put("text", "جارٍ التفكير بنموذج $model...").put("id", "loading"))
    requestInFlight = true
    sendButton.isEnabled = false
    status.text = "جارٍ انتظار رد المساعد..."
    val conversationId = activeConversationId

    worker.execute {
        try {
            var auth = session ?: throw Exception("سجّل الدخول أولاً")
            if (auth.expiresAt < System.currentTimeMillis() + 60_000 && auth.refresh != null) auth = refreshSession()

            var items = loadItems(conversationId)
            items.put(JSONObject().put("role", "user").put("content", text))
            items = summarizeIfLong(auth, model, items, conversationId)

            // The image is attached only to this request, never stored in the durable history.
            val requestInput = JSONArray(items.toString())
            if (imageUrl != null) {
                val last = requestInput.optJSONObject(requestInput.length() - 1)
                if (last != null) {
                    last.put("content", JSONArray()
                        .put(JSONObject().put("type", "input_text").put("text", text))
                        .put(JSONObject().put("type", "input_image").put("image_url", imageUrl)))
                }
            }

            val body = JSONObject()
                .put("model", model)
                .put("instructions", MainActivity.AGENT_INSTRUCTIONS)
                .put("stream", true)
                .put("store", false)
            if (liteModels.contains(model)) {
                body.put("reasoning", JSONObject().put("context", "all_turns"))
                body.put("include", JSONArray().put("reasoning.encrypted_content"))
                body.put("parallel_tool_calls", false)
            }
            body.put("tools", agentToolDefinitions()).put("tool_choice", "auto")

            var roundInput = requestInput
            var answer = ""
            var rounds = 0
            while (rounds < MainActivity.MAX_TOOL_ROUNDS) {
                body.put("input", roundInput)
                var response = codexResponse(auth, body)
                if (response.first == 401) {
                    auth = refreshSession()
                    response = codexResponse(auth, body)
                }
                if (response.first !in 200..299) {
                    val message = extractError(response.second, response.first)
                    recordTask("استجابة سحابية غير ناجحة", "HTTP ${response.first}: $message", response.second.take(10000))
                    throw HttpFailure(response.first, message)
                }
                val turn = parseSseTurn(response.second)
                if (turn.calls.length() == 0) {
                    answer = turn.text
                    break
                }
                val nextInput = JSONArray()
                for (i in 0 until turn.calls.length()) {
                    val call = turn.calls.getJSONObject(i)
                    val name = call.optString("name").trim()
                    val callId = call.optString("call_id").trim()
                    if (name.isBlank() || callId.isBlank()) throw Exception("استجابة أداة غير مكتملة: اسم الأداة أو call_id مفقود.")
                    val rawArgs = call.optString("arguments", "{}")
                    val args = try { JSONObject(rawArgs) } catch (_: Exception) { JSONObject().put("_invalid_arguments", true) }
                    appendThreadItem(JSONObject().put("kind", "tool").put("tool", name).put("call_id", callId)
                        .put("args", rawArgs.take(4000)).put("state", "جارٍ التنفيذ").put("output", ""))
                    val output = if (args.optBoolean("_invalid_arguments")) {
                        JSONObject().put("ok", false).put("error", "معاملات الأداة ليست JSON صالحاً").toString()
                    } else if (name == "show_in_chat") {
                        appendThreadItem(buildMediaItem(args))
                        JSONObject().put("ok", true).put("shown", true).toString()
                    } else {
                        CodexToolRuntime.execute(this, name, args) { message -> requestToolApproval(message) }
                    }
                    val finalState = if (output.contains("\"ok\":false") || output.contains("\"ok\": false")) "فشل" else "اكتمل"
                    runOnUiThread { updateLastToolCard(callId, finalState, output) }
                    recordTask("أداة: $name", finalState, JSONObject().put("tool", name).put("args", args).put("output", output.take(4000)).toString())
                    nextInput.put(JSONObject().put("type", "function_call").put("call_id", callId).put("name", name).put("arguments", rawArgs))
                    nextInput.put(JSONObject().put("type", "function_call_output").put("call_id", callId).put("output", output))
                    items.put(JSONObject().put("type", "function_call").put("call_id", callId).put("name", name).put("arguments", rawArgs))
                    items.put(JSONObject().put("type", "function_call_output").put("call_id", callId).put("output", output))
                }
                roundInput = JSONArray(requestInput.toString())
                for (i in 0 until nextInput.length()) roundInput.put(nextInput.get(i))
                rounds++
            }
            if (answer.isBlank()) throw Exception("تجاوز الوكيل الحد الآمن ($MainActivity.MAX_TOOL_ROUNDS جولة أدوات) أو لم يُرجع رداً نهائياً.")
            items.put(JSONObject().put("role", "assistant").put("content", answer))
            saveItems(conversationId, items)
            runOnUiThread {
                lastAnswer = answer
                removeLoadingNotice(conversationId)
                appendThreadItem(JSONObject().put("kind", "assistant").put("text", answer).put("model", model))
                recordTask("اكتمل الطلب إلى $model", "نجاح • ${answer.length} حرفاً")
                status.text = "تم الرد بنجاح"
            }
        } catch (e: Exception) {
            runOnUiThread {
                removeLoadingNotice(conversationId)
                appendThreadItem(JSONObject().put("kind", "notice").put("text", "تعذر إكمال الطلب: ${safeError(e)}"))
                status.text = "تعذر إكمال الطلب"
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


internal fun MainActivity.removeLoadingNotice(conversationId: String) {
    val items = conversationItems(conversationId)
    val kept = JSONArray()
    for (i in 0 until items.length()) {
        val item = items.optJSONObject(i) ?: continue
        if (!(item.optString("kind") == "notice" && item.optString("id") == "loading")) kept.put(item)
    }
    uiPrefs.edit().putString("ui_$conversationId", kept.toString()).apply()
    if (conversationId == activeConversationId) restoreThread()
}


internal fun MainActivity.loadItems(conversationId: String): JSONArray =
    try { JSONArray(uiPrefs.getString("items_$conversationId", "[]")) } catch (_: Exception) { JSONArray() }


internal fun MainActivity.saveItems(conversationId: String, items: JSONArray) {
    uiPrefs.edit().putString("items_$conversationId", items.toString()).apply()
}


internal fun MainActivity.summarizeIfLong(auth: MainActivity.Session, model: String, items: JSONArray, conversationId: String): JSONArray {
    if (items.toString().length <= MainActivity.SUMMARY_THRESHOLD_CHARS || items.length() <= MainActivity.KEEP_RECENT_ITEMS + 2) return items
    val cut = items.length() - MainActivity.KEEP_RECENT_ITEMS
    val old = JSONArray()
    for (i in 0 until cut) old.put(items.get(i))
    val summaryBody = JSONObject()
        .put("model", model)
        .put("instructions", "لخّص المحادثة التالية بالعربية بدقة: القرارات، وأسماء المشاريع والمسارات، وحالة كل مهمة، وما تم إنشاؤه من أدوات وملفات، وتفضيلات المستخدم، والمسائل المعلقة. لا تضف أي معلومة غير موجودة.")
        .put("input", JSONArray().put(JSONObject().put("role", "user").put("content", old.toString().take(90_000))))
        .put("stream", true)
        .put("store", false)
    val summary = try {
        var response = codexResponse(auth, summaryBody, 120_000)
        if (response.first == 401) { val fresh = refreshSession(); response = codexResponse(fresh, summaryBody, 120_000) }
        if (response.first !in 200..299) return items
        parseSseTurn(response.second).text
    } catch (_: Exception) { return items }
    if (summary.isBlank()) return items
    val compacted = JSONArray().put(JSONObject().put("role", "user").put("content", "[ملخص سابق للمحادثة]\n$summary"))
    for (i in cut until items.length()) compacted.put(items.get(i))
    saveItems(conversationId, compacted)
    return compacted
}


internal fun MainActivity.buildMediaItem(args: JSONObject): JSONObject {
    val kind = args.optString("kind").lowercase(Locale.ROOT).ifBlank { "text" }
    return JSONObject().put("kind", "media").put("media_kind", kind)
        .put("title", args.optString("title")).put("text", args.optString("text"))
        .put("path", args.optString("path")).put("url", args.optString("url"))
        .put("html", args.optString("html"))
}


internal fun MainActivity.agentToolDefinitions(): JSONArray {
    val all = CodexToolRuntime.definitions()
    all.put(JSONObject().put("type", "function").put("name", "show_in_chat")
        .put("description", "Display an output directly in the chat: text, code, image, video, audio, file, html (a self-contained page), or link. Use it for every result the user should see, instead of describing it.")
        .put("parameters", JSONObject().put("type", "object")
            .put("properties", JSONObject()
                .put("kind", JSONObject().put("type", "string").put("enum", JSONArray(listOf("text", "code", "image", "video", "audio", "file", "html", "link"))))
                .put("title", JSONObject().put("type", "string"))
                .put("text", JSONObject().put("type", "string").put("description", "Text or code content for kind text/code"))
                .put("path", JSONObject().put("type", "string").put("description", "Absolute path inside Termux home or shared storage for image/video/audio/file/html"))
                .put("url", JSONObject().put("type", "string").put("description", "HTTPS URL for image or link"))
                .put("html", JSONObject().put("type", "string").put("description", "Self-contained HTML for kind html when no file exists")))
            .put("required", JSONArray().put("kind")))
        .put("strict", false))
    return all
}


internal data class ParsedTurn(val text: String, val calls: JSONArray)
