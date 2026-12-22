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

// ---------- UI helpers ----------

internal fun MainActivity.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

internal fun MainActivity.rounded(color: Int, radius: Int = 18): GradientDrawable =
    GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

internal fun MainActivity.label(text: String, size: Float = 14f, color: Int = C_TEXT, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(2), dp(4), dp(2), dp(4))
    }

internal fun MainActivity.button(text: String, onClick: () -> Unit, primary: Boolean = false): Button =
    Button(this).apply {
        this.text = text; isAllCaps = false; textSize = 13f
        setTextColor(if (primary) Color.WHITE else C_TEXT)
        background = rounded(if (primary) C_ACCENT else C_CARD, 14)
        setOnClickListener { onClick() }
    }

internal fun MainActivity.sectionTitle(text: String): TextView = label(text, 18f, C_TEXT, true).apply {
    setPadding(0, dp(14), 0, dp(8))
}

internal fun MainActivity.card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10)); background = rounded(C_PANEL)
}

internal fun MainActivity.copyText(value: String, title: String) {
    val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(title, value))
    Toast.makeText(this, "تم نسخ $title", Toast.LENGTH_SHORT).show()
}

internal fun MainActivity.safeError(e: Exception) = (e.message ?: e.javaClass.simpleName).take(350)


internal fun MainActivity.buildUi() {
    val frame = FrameLayout(this).apply { setBackgroundColor(C_BG) }
    ViewCompat.setOnApplyWindowInsetsListener(frame) { view, insets ->
        val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
        view.setPadding(0, systemBars.top, 0, maxOf(systemBars.bottom, ime.bottom))
        insets
    }
    shell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C_BG) }
    val toolbar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(8)); setBackgroundColor(C_BG)
    }
    toolbar.addView(button("☰", { toggleDrawer() }), LinearLayout.LayoutParams(dp(48), dp(46)))
    val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
    titleBox.addView(label("مساعد ChatGPT", 18f, C_TEXT, true))
    titleBox.addView(label("مصنع أدوات داخل Termux", 11f, C_MUTED))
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


internal fun MainActivity.buildDrawer(): LinearLayout {
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(28), dp(14), dp(18))
        setBackgroundColor(C_PANEL); elevation = dp(18).toFloat()
    }
    panel.addView(label("مساعد ChatGPT", 21f, C_TEXT, true))
    panel.addView(label("مساحة عمل الوكيل", 12f, C_MUTED))
    panel.addView(button("＋  محادثة جديدة", {
        newConversation(); showScreen("chat"); toggleDrawer()
    }, true), LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(18); bottomMargin = dp(12) })
    val entries = listOf(
        "chat" to "◉   الدردشة", "history" to "▤   سجل المحادثات", "tasks" to "✓   المهام والعمليات",
        "tools" to "⚒   الأدوات والاختبارات", "projects" to "▣   المشاريع المحفوظة",
        "files" to "▤   المخرجات والملفات", "settings" to "⚙   الإعدادات"
    )
    entries.forEach { (key, text) ->
        panel.addView(button(text, { showScreen(key); toggleDrawer() }), LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(3) })
    }
    panel.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
    panel.addView(label("الاتصال بالحساب والنماذج موجود في الإعدادات.", 11f, C_MUTED))
    return panel
}


internal fun MainActivity.toggleDrawer() { drawer.visibility = if (drawer.visibility == View.VISIBLE) View.GONE else View.VISIBLE }


internal fun MainActivity.showScreen(key: String, addToBackStack: Boolean = true) {
    if (key != currentScreen && addToBackStack) screenBackStack.add(currentScreen)
    currentScreen = key
    screenHost.removeAllViews()
    val view = when (key) {
        "chat" -> chatScreen
        "history" -> conversationsScreen()
        "settings" -> settingsScreen()
        "tasks" -> tasksScreen()
        "tools" -> toolsScreen()
        "projects" -> projectsScreen()
        else -> filesScreen()
    }
    screenHost.addView(view, FrameLayout.LayoutParams(-1, -1))
}
