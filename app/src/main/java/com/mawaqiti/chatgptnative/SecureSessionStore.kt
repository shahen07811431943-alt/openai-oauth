package com.mawaqiti.chatgptnative

import android.app.Activity
import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

class SecureSessionStore(private val activity: Activity) {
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
