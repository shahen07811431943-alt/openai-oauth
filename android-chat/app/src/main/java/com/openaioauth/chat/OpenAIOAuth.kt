package com.openaioauth.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class OAuthSession(val accessToken: String, val refreshToken: String?, val idToken: String?, val accountId: String?, val clientId: String)

internal object OpenAIOAuth {
    private const val FIRST_CLIENT_ID = "dynamic_agent_client"
    private const val REDIRECT_URI = "http://127.0.0.1:1455/auth/callback"
    private const val TOKEN_URL = "https://auth.openai.com/api/accounts/oauth/token"
    private const val RESOURCE = "https://api.openai.com/v1"
    private const val PREFS = "secure_openai_auth"
    private const val KEY_ALIAS = "openai_oauth_session_key"

    fun currentAccount(context: Context): String? = readSession(context)?.accountId

    fun logout(context: Context) {
        // Keep the stable host identity and issued OAuth client registration.
        // Only remove the encrypted user session so the next sign-in reuses
        // the same issued client ID instead of registering a new client.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("iv")
            .remove("data")
            .apply()
    }

    suspend fun reply(context: Context, history: List<Pair<String, String>>): String = withContext(Dispatchers.IO) {
        val session = readSession(context) ?: throw IllegalStateException("سجّل الدخول أولاً.")
        val input = org.json.JSONArray()
        history.forEach { (role, text) ->
            if (text.isNotBlank()) input.put(JSONObject().put("role", role).put("content",
                org.json.JSONArray().put(JSONObject().put("type", if (role == "assistant") "output_text" else "input_text").put("text", text))))
        }
        val body = JSONObject()
            .put("model", "gpt-5.4-mini")
            .put("input", input)
            .put("store", false)
            .put("stream", true)
        val connection = (URL("https://api.openai.com/v1/responses").openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 25_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream.bufferedReader().use { it.readText() }
            if (status !in 200..299) {
                val detail = try {
                    val error = JSONObject(raw).optJSONObject("error")
                    error?.optString("message")?.takeIf { it.isNotBlank() } ?: "رفض الخادم الطلب."
                } catch (_: Exception) { raw.take(350).ifBlank { "رفض الخادم الطلب." } }
                throw IllegalStateException("تعذر الحصول على رد (HTTP $status): $detail")
            }
            val result = StringBuilder()
            raw.lineSequence().filter { it.startsWith("data:") }.forEach { line ->
                val data = line.removePrefix("data:").trim()
                if (data.isNotEmpty() && data != "[DONE]") {
                    try {
                        val event = JSONObject(data)
                        when (event.optString("type")) {
                            "response.output_text.delta" -> result.append(event.optString("delta"))
                            "response.completed" -> {
                                if (result.isEmpty()) {
                                    val output = event.optJSONObject("response")?.optJSONArray("output")
                                    if (output != null) for (i in 0 until output.length()) {
                                        val content = output.optJSONObject(i)?.optJSONArray("content") ?: continue
                                        for (j in 0 until content.length()) {
                                            val part = content.optJSONObject(j)
                                            if (part?.optString("type") == "output_text") result.append(part.optString("text"))
                                        }
                                    }
                                }
                            }
                            "response.failed", "error" -> throw IllegalStateException(event.optJSONObject("response")?.optJSONObject("error")?.optString("message") ?: event.optString("message", "فشل النموذج في معالجة الطلب."))
                        }
                    } catch (e: IllegalStateException) { throw e }
                    catch (_: Exception) {}
                }
            }
            result.toString().trim().ifBlank { "وصل رد فارغ من الخادم. جرّب مرة أخرى." }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun login(context: Context): OAuthSession = withContext(Dispatchers.IO) {
        val verifier = randomUrlSafe(32)
        val state = randomUrlSafe(24)
        val nonce = randomUrlSafe(24)
        val hostPrefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hostId = hostPrefs.getString("ext_agent_host_id", null) ?: "urn:uuid:${UUID.randomUUID()}".also { hostPrefs.edit().putString("ext_agent_host_id", it).apply() }
        val issuedClientId = hostPrefs.getString("issued_client_id", null) ?: FIRST_CLIENT_ID
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val authUri = Uri.parse("https://auth.openai.com/api/accounts/authorize").buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", issuedClientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct")
            .appendQueryParameter("resource", RESOURCE)
            .appendQueryParameter("nonce", nonce)
            .apply { if (issuedClientId == FIRST_CLIENT_ID) appendQueryParameter("agent_name_hint", "العقل الوكيل") }
            .appendQueryParameter("ext_agent_host_id", hostId)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()

        val server = ServerSocket(1455, 1, InetAddress.getByName("127.0.0.1"))
        try {
            server.soTimeout = 300_000
            val browser = Intent(Intent.ACTION_VIEW, authUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(browser)
            val socket = server.accept()
            val request = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8)).readLine().orEmpty()
            val target = request.split(" ").getOrNull(1).orEmpty()
            val callback = Uri.parse("http://127.0.0.1:1455$target")
            val returnedState = callback.getQueryParameter("state")
            val code = callback.getQueryParameter("code")
            val error = callback.getQueryParameter("error")
            val callbackClientId = callback.getQueryParameter("client_id")
            val html = if (code != null && returnedState == state) {
                "<html><meta name='viewport' content='width=device-width'><body style='font-family:sans-serif;text-align:center;padding:32px'><h2>تم استلام الموافقة</h2><p>يمكنك العودة إلى تطبيق العقل الوكيل لإكمال تسجيل الدخول.</p></body></html>"
            } else {
                "<html><body><h3>تعذر إكمال تسجيل الدخول. يمكنك العودة إلى التطبيق.</h3></body></html>"
            }
            val body = html.toByteArray(Charsets.UTF_8)
            socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray(Charsets.UTF_8))
            socket.getOutputStream().write(body)
            socket.close()
            if (error != null) throw IllegalStateException("رفض مزود تسجيل الدخول الطلب: $error")
            if (code.isNullOrBlank() || returnedState != state) throw IllegalStateException("تعذر التحقق من استجابة تسجيل الدخول (state).")
            val exchangeClientId = if (issuedClientId == FIRST_CLIENT_ID) callbackClientId else issuedClientId
            if (exchangeClientId.isNullOrBlank() || (issuedClientId != FIRST_CLIENT_ID && callbackClientId != null && callbackClientId != issuedClientId)) throw IllegalStateException("لم يكتمل تسجيل التطبيق أو تغيّر معرّف التسجيل.")
            // Registration can succeed even when this one-time authorization code
            // has expired or is rejected. Persist the issued ID before redemption.
            if (issuedClientId == FIRST_CLIENT_ID) {
                hostPrefs.edit().putString("issued_client_id", exchangeClientId).apply()
            }
            val form = listOf(
                "grant_type" to "authorization_code",
                "code" to code,
                "redirect_uri" to REDIRECT_URI,
                "client_id" to exchangeClientId,
                "code_verifier" to verifier,
                "resource" to RESOURCE
            ).joinToString("&") { "${enc(it.first)}=${enc(it.second)}" }
            val response = (URL(TOKEN_URL).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            response.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            val status = response.responseCode
            val raw = (if (status in 200..299) response.inputStream else response.errorStream).bufferedReader().use { it.readText() }
            if (status !in 200..299) throw IllegalStateException("فشل تبادل رمز الدخول (HTTP $status): ${safeOAuthError(raw)}")
            val json = JSONObject(raw)
            val access = json.optString("access_token")
            if (access.isBlank()) throw IllegalStateException("لم يرجع خادم المصادقة رمز وصول.")
            val grantedScopes = json.optString("scope").split(" ").filter { it.isNotBlank() }.toSet()
            if (!grantedScopes.contains("chatgpt.tokens.use.direct") || !grantedScopes.contains("resource.invoke")) throw IllegalStateException("تم تسجيل الدخول، لكن لم تُمنح صلاحية استخدام خطة ChatGPT. أعد الموافقة على الصلاحيات المطلوبة.")
            val id = json.optString("id_token").takeIf { it.isNotBlank() }
            if (id == null) throw IllegalStateException("لم يرجع خادم الدخول رمز هوية للتحقق من الحساب.")
            val idClaims = jwtClaims(id)
            if (idClaims?.optString("nonce") != nonce) throw IllegalStateException("فشل التحقق من nonce في رمز الهوية.")
            val account = accountIdFromJwt(id) ?: accountIdFromJwt(access)
            val session = OAuthSession(access, json.optString("refresh_token").takeIf { it.isNotBlank() }, id, account, exchangeClientId)
            hostPrefs.edit().putString("issued_client_id", exchangeClientId).apply()
            saveSession(context, session)
            session
        } finally {
            try { server.close() } catch (_: Exception) {}
        }
    }

    private fun randomUrlSafe(bytes: Int): String {
        val data = ByteArray(bytes); SecureRandom().nextBytes(data)
        return Base64.encodeToString(data, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun jwtClaims(token: String): JSONObject? {
        return try {
            val payload = token.split(".").getOrNull(1) ?: return null
            val decoded = String(Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8)
            JSONObject(decoded)
        } catch (_: Exception) { null }
    }

    private fun accountIdFromJwt(token: String): String? {
        return try {
            val claims = jwtClaims(token) ?: return null
            claims.optJSONObject("https://api.openai.com/auth")?.optString("chatgpt_account_id")?.takeIf { it.isNotBlank() }
                ?: claims.optString("chatgpt_account_id").takeIf { it.isNotBlank() }
                ?: claims.optJSONArray("organizations")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
        } catch (_: Exception) { null }
    }

    private fun safeOAuthError(raw: String): String = try {
        val json = JSONObject(raw)
        json.optString("error_description").ifBlank { json.optString("error").ifBlank { "راجع إعدادات OAuth وURI العودة." } }.take(240)
    } catch (_: Exception) { "راجع إعدادات OAuth وURI العودة." }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        generator.init(android.security.keystore.KeyGenParameterSpec.Builder(
            KEY_ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes("GCM").setEncryptionPaddings("NoPadding").setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    private fun saveSession(context: Context, session: OAuthSession) {
        val json = JSONObject().put("access", session.accessToken).put("refresh", session.refreshToken)
            .put("id", session.idToken).put("account", session.accountId).put("clientId", session.clientId).toString().toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(json)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("data", Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    private fun readSession(context: Context): OAuthSession? = try {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val iv = Base64.decode(prefs.getString("iv", null), Base64.NO_WRAP)
        val data = Base64.decode(prefs.getString("data", null), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val json = JSONObject(String(cipher.doFinal(data), Charsets.UTF_8))
        OAuthSession(json.getString("access"), json.optString("refresh").takeIf { it.isNotBlank() },
            json.optString("id").takeIf { it.isNotBlank() }, json.optString("account").takeIf { it.isNotBlank() }, json.getString("clientId"))
    } catch (_: Exception) { null }
}
