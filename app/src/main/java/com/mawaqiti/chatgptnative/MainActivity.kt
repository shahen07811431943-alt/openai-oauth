package com.mawaqiti.claudeclient

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.*
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val http = OkHttpClient.Builder().connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS).callTimeout(200, TimeUnit.SECONDS).build()
    private lateinit var status: TextView
    private lateinit var keyInput: EditText
    private lateinit var modelSpinner: Spinner
    private lateinit var prompt: EditText
    private lateinit var chat: TextView
    private lateinit var refreshButton: Button
    private lateinit var sendButton: Button
    private val models = mutableListOf<String>()
    private val store by lazy { SecureKeyStore(this) }
    private var apiKey: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        apiKey = store.read()
        if (!apiKey.isNullOrBlank()) {
            keyInput.setText(apiKey)
            status.text = "تم العثور على مفتاح محفوظ محلياً. حدّث قائمة النماذج للاختبار."
        } else status.text = "أدخل مفتاح Claude API من Claude Console لبدء الاختبار."
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 22, 20, 16)
            setBackgroundColor(Color.rgb(16, 24, 39))
        }
        fun label(value: String, size: Float, color: Int = Color.WHITE) =
            TextView(this).apply { text = value; textSize = size; setTextColor(color); setPadding(0, 7, 0, 7) }
        root.addView(label("مختبر Claude", 25f))
        root.addView(label("اكتشاف النماذج • اختبار الرد • قياس HTTP", 13f, Color.LTGRAY))
        root.addView(label("تنبيه: تسجيل الدخول إلى Claude.ai لا يمنح تطبيقاً خارجياً صلاحية استخدام اشتراك Pro/Max. هذا المختبر يستخدم Claude API بمفتاحك وفوترة Console.", 12f, Color.rgb(251,191,36)))
        status = label("جارٍ التهيئة...", 14f, Color.rgb(147,197,253))
        root.addView(status)
        keyInput = EditText(this).apply {
            hint = "مفتاح Claude API (sk-ant-...)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.rgb(31,41,55))
        }
        root.addView(keyInput, LinearLayout.LayoutParams(-1, -2))
        root.addView(Button(this).apply {
            text = "حفظ المفتاح مشفراً على الهاتف"
            setOnClickListener {
                val key = keyInput.text.toString().trim()
                if (!key.startsWith("sk-ant-")) { keyInput.error = "صيغة المفتاح غير صحيحة"; return@setOnClickListener }
                store.write(key); apiKey = key
                status.text = "تم حفظ المفتاح مشفراً باستخدام Android Keystore."
                Toast.makeText(this@MainActivity, "تم الحفظ على هذا الجهاز", Toast.LENGTH_SHORT).show()
            }
        })
        refreshButton = Button(this).apply { text = "اكتشاف النماذج المتاحة"; setOnClickListener { loadModels() } }
        root.addView(refreshButton)
        root.addView(label("النموذج المتاح عبر API", 15f))
        modelSpinner = Spinner(this); root.addView(modelSpinner)
        root.addView(label("رسالة الاختبار", 15f))
        prompt = EditText(this).apply {
            hint = "اكتب سؤالاً إلى Claude..."
            setText("مرحباً، عرّف بنفسك باختصار.")
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.rgb(31,41,55))
        }
        root.addView(prompt)
        sendButton = Button(this).apply { text = "إرسال السؤال واستلام الرد"; setOnClickListener { sendMessage() } }
        root.addView(sendButton)
        chat = label("نتيجة الفحص ستظهر هنا.", 14f)
        root.addView(ScrollView(this).apply { addView(chat) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun loadModels() {
        val key = keyInput.text.toString().trim().ifBlank { apiKey.orEmpty() }
        if (!key.startsWith("sk-ant-")) { keyInput.error = "أدخل مفتاح API أولاً"; return }
        apiKey = key
        status.text = "جارٍ جلب قائمة النماذج من Anthropic..."
        refreshButton.isEnabled = false
        worker.execute {
            try {
                val found = mutableListOf<String>()
                var page: String? = null
                var pages = 0
                do {
                    var url = API_BASE + "/v1/models?limit=100"
                    if (!page.isNullOrBlank()) url += "&after_id=" + URLEncoder.encode(page, "UTF-8")
                    val json = apiRequest(url, "GET", null, key)
                    val arr = json.optJSONArray("data") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val id = arr.optJSONObject(i)?.optString("id").orEmpty()
                        if (id.isNotBlank()) found.add(id)
                    }
                    page = if (json.optBoolean("has_more", false)) json.optString("last_id").takeIf { it.isNotBlank() && it != "null" } else null
                    pages++
                } while (page != null && pages < 10)
                if (found.isEmpty()) throw Exception("لم يرجع API أي نموذج لهذا المفتاح.")
                models.clear(); models.addAll(found.distinct())
                runOnUiThread {
                    modelSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, models)
                    status.text = "نجح الاتصال • " + models.size + " نموذج متاح عبر API"
                    chat.text = "اكتشاف النماذج ناجح. اختر نموذجاً وأرسل رسالة اختبار."
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "فشل اكتشاف النماذج: " + safe(e) }
            } finally { runOnUiThread { refreshButton.isEnabled = true } }
        }
    }

    private fun sendMessage() {
        val key = keyInput.text.toString().trim().ifBlank { apiKey.orEmpty() }
        val question = prompt.text.toString().trim()
        val model = modelSpinner.selectedItem?.toString()
        if (!key.startsWith("sk-ant-")) { keyInput.error = "أدخل مفتاح API أولاً"; return }
        if (question.isBlank()) { prompt.error = "اكتب سؤالاً"; return }
        if (model.isNullOrBlank()) { status.text = "اكتشف النماذج أولاً"; return }
        apiKey = key; sendButton.isEnabled = false
        chat.text = "جارٍ إرسال السؤال إلى " + model + "..."
        worker.execute {
            try {
                val body = JSONObject().put("model", model).put("max_tokens", 1024)
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", question)))
                val json = apiRequest(API_BASE + "/v1/messages", "POST", body.toString(), key)
                val content = json.optJSONArray("content") ?: JSONArray()
                val answer = buildString {
                    for (i in 0 until content.length()) {
                        val item = content.optJSONObject(i) ?: continue
                        if (item.optString("type") == "text") append(item.optString("text"))
                    }
                }
                if (answer.isBlank()) throw Exception("استلمنا استجابة ناجحة لكن لم نجد نصاً في content.")
                val usage = json.optJSONObject("usage")
                runOnUiThread {
                    chat.text = "النموذج: " + model + "\nHTTP: 200\n\nالرد:\n" + answer +
                        "\n\n[نجح إرسال الطلب واستلام الرد]\n\nاستهلاك الرموز: إدخال " +
                        (usage?.optInt("input_tokens") ?: 0) + " • إخراج " + (usage?.optInt("output_tokens") ?: 0)
                    status.text = "اختبار ناجح • HTTP 200 • " + answer.length + " حرفاً مستلماً"
                }
            } catch (e: Exception) {
                runOnUiThread { chat.text = "فشل الاختبار:\n" + safe(e); status.text = "تعذر إكمال طلب Claude" }
            } finally { runOnUiThread { sendButton.isEnabled = true } }
        }
    }

    private fun apiRequest(url: String, method: String, body: String?, key: String): JSONObject {
        val builder = Request.Builder().url(url).header("x-api-key", key)
            .header("anthropic-version", API_VERSION).header("Accept", "application/json")
        if (method == "POST") builder.post((body ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaType()))
        else builder.get()
        http.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = try { JSONObject(raw).optJSONObject("error")?.optString("message") ?: raw }
                    catch (_: Exception) { raw }
                throw HttpFailure(response.code, message.take(500))
            }
            return JSONObject(raw)
        }
    }

    companion object { const val API_BASE = "https://api.anthropic.com"; const val API_VERSION = "2023-06-01" }

    private fun safe(e: Exception) = (e.message ?: e.javaClass.simpleName).take(500)
    private class HttpFailure(code: Int, message: String) : Exception("HTTP " + code + ": " + message)
    override fun onDestroy() {
        super.onDestroy()
        worker.shutdownNow()
        http.dispatcher.executorService.shutdown()
    }
}

private class SecureKeyStore(private val activity: Activity) {
    private val prefs = activity.getSharedPreferences("claude_api_secure", Activity.MODE_PRIVATE)
    private val alias = "claude_api_key_aes_gcm"
    private fun key(): SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
    fun write(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        prefs.edit().putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("data", Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }
    fun read(): String? = try {
        val iv = Base64.decode(prefs.getString("iv", null), Base64.NO_WRAP)
        val data = Base64.decode(prefs.getString("data", null), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data), StandardCharsets.UTF_8)
    } catch (_: Exception) { null }
}