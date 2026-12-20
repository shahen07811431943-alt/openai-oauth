package com.openaioauth.chat

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private data class ChatMessage(val text: String, val fromUser: Boolean, val attachment: String? = null)
private data class ChatThread(val id: Long, val title: String, val messages: List<ChatMessage>, val saved: Boolean = false)
private enum class DrawerPage { CHAT, SEARCH, HISTORY, SAVED, SETTINGS, HELP }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setContent { ChatApp() }
    }
}

private fun encodeThreads(threads: List<ChatThread>): String {
    val array = JSONArray()
    threads.forEach { thread ->
        val item = JSONObject().put("id", thread.id).put("title", thread.title).put("saved", thread.saved)
        val messages = JSONArray()
        thread.messages.forEach { message ->
            messages.put(JSONObject().put("text", message.text).put("user", message.fromUser).put("attachment", message.attachment))
        }
        item.put("messages", messages)
        array.put(item)
    }
    return array.toString()
}

private fun decodeThreads(raw: String): List<ChatThread> = try {
    val array = JSONArray(raw)
    (0 until array.length()).map { i ->
        val item = array.getJSONObject(i)
        val messagesJson = item.getJSONArray("messages")
        val messages = (0 until messagesJson.length()).map { j ->
            val message = messagesJson.getJSONObject(j)
            ChatMessage(message.optString("text"), message.optBoolean("user"), message.optString("attachment").takeIf { it != "null" && it.isNotBlank() })
        }
        ChatThread(item.getLong("id"), item.optString("title", "محادثة"), messages, item.optBoolean("saved"))
    }.sortedByDescending { it.id }
} catch (_: Exception) { emptyList() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatApp() {
    val context = LocalContext.current
    val darkSystem = isSystemInDarkTheme()
    var darkMode by remember { mutableStateOf<Boolean?>(null) }
    val dark = darkMode ?: darkSystem
    val colors = if (dark) darkColorScheme(primary = Color(0xFF19A783), secondary = Color(0xFF55BFA5), background = Color(0xFF101418), surface = Color(0xFF1B2229), surfaceVariant = Color(0xFF252D35))
    else lightColorScheme(primary = Color(0xFF087E68), secondary = Color(0xFF299C83), background = Color(0xFFF7F8FA), surface = Color.White, surfaceVariant = Color(0xFFECEFF2))

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = colors) {
            val prefs = remember { context.getSharedPreferences("agent_chat", android.content.Context.MODE_PRIVATE) }
            val threads = remember { mutableStateListOf<ChatThread>().apply { addAll(decodeThreads(prefs.getString("threads", "[]") ?: "[]")) } }
            var currentId by remember { mutableLongStateOf(threads.firstOrNull()?.id ?: System.currentTimeMillis()) }
            var messages = remember { mutableStateListOf<ChatMessage>() }
            var input by remember { mutableStateOf("") }
            var attachment by remember { mutableStateOf<String?>(null) }
            var page by remember { mutableStateOf(DrawerPage.CHAT) }
            var searchQuery by remember { mutableStateOf("") }
            var showAttachments by remember { mutableStateOf(false) }
            var showAbout by remember { mutableStateOf(false) }
            val drawerState = rememberDrawerState(DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            val listState = rememberLazyListState()
            var authAccount by remember { mutableStateOf(OpenAIOAuth.currentAccount(context)) }
            var authBusy by remember { mutableStateOf(false) }
            var authError by remember { mutableStateOf<String?>(null) }
            var chatBusy by remember { mutableStateOf(false) }
            var chatError by remember { mutableStateOf<String?>(null) }

            // Back navigation follows the app hierarchy instead of closing the Activity.
            BackHandler(enabled = showAttachments || showAbout || drawerState.isOpen || page != DrawerPage.CHAT) {
                when {
                    showAttachments -> showAttachments = false
                    showAbout -> showAbout = false
                    drawerState.isOpen -> scope.launch { drawerState.close() }
                    page != DrawerPage.CHAT -> {
                        page = DrawerPage.CHAT
                        searchQuery = ""
                    }
                }
            }

            if (messages.isEmpty()) {
                val active = threads.firstOrNull { it.id == currentId }
                if (active != null) messages.addAll(active.messages)
                else messages.add(ChatMessage("مرحباً بك! أنا مساعدك الذكي. اكتب رسالتك أو استخدم الميكروفون للإملاء، ويمكنك إرفاق صورة أو ملف من زر +.", false))
            }

            fun persistCurrent() {
                val existing = threads.indexOfFirst { it.id == currentId }
                val title = messages.firstOrNull { it.fromUser && it.text.isNotBlank() }?.text?.take(42) ?: "محادثة جديدة"
                val thread = ChatThread(currentId, title, messages.toList(), threads.firstOrNull { it.id == currentId }?.saved ?: false)
                if (existing >= 0) threads[existing] = thread else threads.add(0, thread)
                prefs.edit().putString("threads", encodeThreads(threads)).apply()
            }
            fun openThread(thread: ChatThread) {
                persistCurrent()
                currentId = thread.id
                messages.clear()
                messages.addAll(thread.messages)
                input = ""
                attachment = null
                page = DrawerPage.CHAT
            }
            fun newChat() {
                persistCurrent()
                currentId = System.currentTimeMillis()
                messages.clear()
                messages.add(ChatMessage("بدأت محادثة جديدة. كيف أستطيع مساعدتك؟", false))
                input = ""
                attachment = null
                page = DrawerPage.CHAT
            }
            fun sendMessage() {
                val text = input.trim()
                val attached = attachment
                if ((text.isNotEmpty() || attached != null) && !chatBusy) {
                    if (authAccount == null) {
                        chatError = "سجّل الدخول إلى حساب ChatGPT من الإعدادات قبل إرسال الرسائل."
                        return
                    }
                    if (attached != null) {
                        chatError = "إرفاق الملفات والصور غير موصول بعد. أرسل رسالة نصية حالياً."
                        return
                    }
                    messages.add(ChatMessage(text, true))
                    input = ""
                    attachment = null
                    chatBusy = true
                    chatError = null
                    persistCurrent()
                    scope.launch {
                        try {
                            val history = messages.map { it.fromUser to it.text }.map { (fromUser, body) -> (if (fromUser) "user" else "assistant") to body }
                            val answer = OpenAIOAuth.reply(context, history)
                            messages.add(ChatMessage(answer, false))
                        } catch (e: Exception) {
                            chatError = e.message ?: "تعذر الاتصال بخدمة المحادثة."
                        } finally {
                            chatBusy = false
                            persistCurrent()
                        }
                    }
                }
            }
            fun setSaved(thread: ChatThread, saved: Boolean) {
                val index = threads.indexOfFirst { it.id == thread.id }
                if (index >= 0) threads[index] = thread.copy(saved = saved)
                if (thread.id == currentId) persistCurrent()
                prefs.edit().putString("threads", encodeThreads(threads)).apply()
            }

            val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!spoken.isNullOrBlank()) input = listOf(input.trim(), spoken).filter { it.isNotBlank() }.joinToString(" ")
            }
            val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) attachment = "صورة مرفقة" }
            val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) attachment = "ملف مرفق" }
            val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) attachment = "تسجيل صوتي مرفق" }
            val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result -> if (result.resultCode == android.app.Activity.RESULT_OK) attachment = "صورة ملتقطة بالكاميرا" }

            fun startVoiceInput() {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "تحدث الآن")
                }
                try { voiceLauncher.launch(intent) } catch (_: ActivityNotFoundException) { showAbout = true }
            }

            LaunchedEffect(messages.size) {
                if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
            }

            // The root consumes the larger of the keyboard and system-navigation insets.
            // The composer itself receives no extra IME/navigation padding, preventing a double lift.
            ModalNavigationDrawer(
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.ime)),
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.fillMaxHeight().width(310.dp)) {
                        Text("العقل الوكيل", modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 26.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("مساحة العمل", modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                        NavigationDrawerItem(label = { Text("محادثة جديدة") }, selected = false, icon = { Icon(Icons.Default.AddComment, null) }, onClick = { newChat(); scope.launch { drawerState.close() } })
                        NavigationDrawerItem(label = { Text("البحث في المحادثات") }, selected = page == DrawerPage.SEARCH, icon = { Icon(Icons.Default.Search, null) }, onClick = { page = DrawerPage.SEARCH; searchQuery = ""; scope.launch { drawerState.close() } })
                        NavigationDrawerItem(label = { Text("سجل المحادثات") }, selected = page == DrawerPage.HISTORY, icon = { Icon(Icons.Default.History, null) }, onClick = { persistCurrent(); page = DrawerPage.HISTORY; scope.launch { drawerState.close() } })
                        NavigationDrawerItem(label = { Text("المحادثات المحفوظة") }, selected = page == DrawerPage.SAVED, icon = { Icon(Icons.Default.Bookmark, null) }, onClick = { persistCurrent(); page = DrawerPage.SAVED; scope.launch { drawerState.close() } })
                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                        NavigationDrawerItem(label = { Text("الإعدادات") }, selected = page == DrawerPage.SETTINGS, icon = { Icon(Icons.Default.Settings, null) }, onClick = { page = DrawerPage.SETTINGS; scope.launch { drawerState.close() } })
                        NavigationDrawerItem(label = { Text("المساعدة ومعلومات التطبيق") }, selected = page == DrawerPage.HELP, icon = { Icon(Icons.Default.HelpOutline, null) }, onClick = { page = DrawerPage.HELP; scope.launch { drawerState.close() } })
                        Spacer(Modifier.weight(1f))
                        Text("واجهة محادثة محلية — الإصدار 0.1.0", modifier = Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                }
            ) {
                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        TopAppBar(
                            title = { Column { Text(if (page == DrawerPage.CHAT) "العقل الوكيل" else pageTitle(page), fontWeight = FontWeight.Bold, fontSize = 19.sp); if (page == DrawerPage.CHAT) Text("مساعدك الذكي", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                            navigationIcon = { IconButton(onClick = { scope.launch { drawerState.open() } }) { Icon(Icons.Default.Menu, contentDescription = "فتح القائمة") } },
                            actions = {
                                if (page == DrawerPage.CHAT) {
                                    IconButton(onClick = { persistCurrent(); val thread = threads.firstOrNull { it.id == currentId }; if (thread != null) setSaved(thread, !thread.saved) }) { Icon(Icons.Default.BookmarkBorder, contentDescription = "حفظ المحادثة") }
                                    IconButton(onClick = { newChat() }) { Icon(Icons.Default.AddComment, contentDescription = "محادثة جديدة") }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                        )
                    },
                    bottomBar = {
                        if (page == DrawerPage.CHAT) Composer(input, { input = it }, ::sendMessage, { showAttachments = true }, ::startVoiceInput, attachment, { attachment = null })
                    }
                ) { padding ->
                    when (page) {
                        DrawerPage.CHAT -> Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding)) {
                            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                items(messages) { MessageBubble(it) }
                            }
                            if (chatBusy) Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("العقل الوكيل يكتب رده…", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                            if (chatError != null) Text(chatError ?: "", modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.error, fontSize = 12.sp, textAlign = TextAlign.Center)
                            Text("الإملاء الصوتي يضيف الكلام إلى الحقل لتراجعه قبل الإرسال.", modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, textAlign = TextAlign.Center)
                        }
                        DrawerPage.SEARCH -> Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                            OutlinedTextField(value = searchQuery, onValueChange = { searchQuery = it }, modifier = Modifier.fillMaxWidth(), label = { Text("ابحث في عناوين ورسائل المحادثات") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
                            val results = threads.filter { t -> searchQuery.isNotBlank() && (t.title.contains(searchQuery, true) || t.messages.any { it.text.contains(searchQuery, true) }) }
                            if (searchQuery.isBlank()) EmptyPanel("اكتب كلمة للبحث في المحادثات المحفوظة على هذا الجهاز.")
                            else if (results.isEmpty()) EmptyPanel("لا توجد نتائج مطابقة.")
                            else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) { items(results) { ThreadRow(it, onClick = { openThread(it) }, onSave = { setSaved(it, !it.saved) }) } }
                        }
                        DrawerPage.HISTORY -> Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                            Text("كل المحادثات المحفوظة محلياً على هذا الجهاز.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                            if (threads.isEmpty()) EmptyPanel("لا يوجد سجل بعد. ابدأ محادثة جديدة.")
                            else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) { items(threads.toList()) { ThreadRow(it, onClick = { openThread(it) }, onSave = { setSaved(it, !it.saved) }) } }
                        }
                        DrawerPage.SAVED -> Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                            val savedThreads = threads.filter { it.saved }
                            if (savedThreads.isEmpty()) EmptyPanel("لا توجد محادثات محفوظة. افتح محادثة واضغط رمز الحفظ في الأعلى.")
                            else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) { items(savedThreads) { ThreadRow(it, onClick = { openThread(it) }, onSave = { setSaved(it, false) }) } }
                        }
                        DrawerPage.SETTINGS -> Column(Modifier.fillMaxSize().padding(padding).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("المظهر", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Card {
                                Column(Modifier.padding(16.dp)) {
                                    Text("اختيار مظهر التطبيق")
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        FilterChip(selected = darkMode == false, onClick = { darkMode = false }, label = { Text("فاتح") })
                                        Spacer(Modifier.width(8.dp))
                                        FilterChip(selected = darkMode == true, onClick = { darkMode = true }, label = { Text("داكن") })
                                        Spacer(Modifier.width(8.dp))
                                        FilterChip(selected = darkMode == null, onClick = { darkMode = null }, label = { Text("تلقائي") })
                                    }
                                }
                            }
                            Card { Column(Modifier.padding(16.dp)) { Text("اللغة", fontWeight = FontWeight.SemiBold); Text("العربية — واجهة من اليمين إلى اليسار", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) } }
                            Card {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("حساب ChatGPT", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                    Text(if (authAccount != null) "الحساب متصل" else "لم يتم ربط حساب بعد", color = if (authAccount != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (authAccount != null) Text("معرّف الحساب: ${authAccount}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (authError != null) Text(authError ?: "", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                    if (authAccount == null) {
                                        Button(onClick = {
                                            if (!authBusy) scope.launch {
                                                authBusy = true; authError = null
                                                try { val session = OpenAIOAuth.login(context); authAccount = session.accountId ?: "متصل" }
                                                catch (e: Exception) { authError = e.message ?: "تعذر تسجيل الدخول." }
                                                finally { authBusy = false }
                                            }
                                        }, enabled = !authBusy, modifier = Modifier.fillMaxWidth()) {
                                            if (authBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            else Text("تسجيل الدخول باستخدام ChatGPT")
                                        }
                                    } else {
                                        OutlinedButton(onClick = { OpenAIOAuth.logout(context); authAccount = null; authError = null }, modifier = Modifier.fillMaxWidth()) { Text("تسجيل الخروج") }
                                    }
                                    Text("تتم المصادقة عبر صفحة OpenAI الرسمية. تُحفظ رموز الجلسة مشفّرة على الجهاز.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                }
                            }
                            Card { Column(Modifier.padding(16.dp)) { Text("الخصوصية والتخزين", fontWeight = FontWeight.SemiBold); Text("يُحفظ سجل المحادثات محلياً على هذا الجهاز. لا يوجد حالياً اتصال بخادم أو مزامنة سحابية.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) } }
                            OutlinedButton(onClick = { threads.clear(); messages.clear(); messages.add(ChatMessage("مرحباً بك! ابدأ محادثة جديدة.", false)); currentId = System.currentTimeMillis(); prefs.edit().remove("threads").apply() }) { Icon(Icons.Default.DeleteSweep, null); Spacer(Modifier.width(8.dp)); Text("حذف سجل المحادثات كله") }
                        }
                        DrawerPage.HELP -> Column(Modifier.fillMaxSize().padding(padding).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("حول التطبيق", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                            Text("العقل الوكيل — واجهة مراسلة Android أصلية مبنية باستخدام Kotlin وJetpack Compose.")
                            HelpCard("كيف أبدأ محادثة؟", "اضغط زر + محادثة جديدة من القائمة الجانبية أو رمز المحادثة في الشريط العلوي.")
                            HelpCard("كيف أرفق صورة أو ملفاً؟", "اضغط زر + بجانب حقل الكتابة، ثم اختر الكاميرا أو المعرض أو الملف أو الصوت.")
                            HelpCard("كيف أستخدم الإملاء؟", "اضغط الميكروفون. سيظهر النص في حقل الكتابة ويمكنك مراجعته قبل الإرسال.")
                            HelpCard("أين تُحفظ محادثاتي؟", "يُحفظ سجل المحادثات والمحفوظات محلياً على الهاتف فقط.")
                            Text("تنبيه: هذه المرحلة تنفذ واجهة المحادثة وإدارة السجل محلياً؛ لم يتم ربطها بعد بمحرك الذكاء الاصطناعي.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (showAttachments) {
                ModalBottomSheet(onDismissRequest = { showAttachments = false }) {
                    Text("إضافة إلى الرسالة", modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    AttachmentRow("التقاط صورة", "استخدم كاميرا الهاتف", Icons.Default.CameraAlt) { showAttachments = false; cameraLauncher.launch(Intent("android.media.action.IMAGE_CAPTURE")) }
                    AttachmentRow("اختيار صورة", "من معرض الصور", Icons.Default.Image) { showAttachments = false; imageLauncher.launch("image/*") }
                    AttachmentRow("إرفاق ملف", "PDF أو مستند أو ملف آخر", Icons.Default.Description) { showAttachments = false; fileLauncher.launch(arrayOf("*/*")) }
                    AttachmentRow("إرفاق صوت", "اختيار تسجيل صوتي من الهاتف", Icons.Default.AttachFile) { showAttachments = false; audioLauncher.launch("audio/*") }
                    Spacer(Modifier.height(24.dp))
                }
            }
            if (showAbout) AlertDialog(onDismissRequest = { showAbout = false }, title = { Text("الإملاء الصوتي") }, text = { Text("لا يتوفر تطبيق للتعرف على الكلام على هذا الجهاز.") }, confirmButton = { TextButton(onClick = { showAbout = false }) { Text("حسناً") } })
        }
    }
}

private fun pageTitle(page: DrawerPage) = when (page) {
    DrawerPage.CHAT -> "العقل الوكيل"
    DrawerPage.SEARCH -> "البحث في المحادثات"
    DrawerPage.HISTORY -> "سجل المحادثات"
    DrawerPage.SAVED -> "المحادثات المحفوظة"
    DrawerPage.SETTINGS -> "الإعدادات"
    DrawerPage.HELP -> "المساعدة ومعلومات التطبيق"
}

@Composable
private fun EmptyPanel(message: String) {
    Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ThreadRow(thread: ChatThread, onClick: () -> Unit, onSave: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
                Text(thread.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("${thread.messages.size} رسالة", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
            IconButton(onClick = onSave) { Icon(if (thread.saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, contentDescription = "تبديل الحفظ") }
        }
    }
}

@Composable
private fun HelpCard(title: String, body: String) {
    Card { Column(Modifier.padding(14.dp)) { Text(title, fontWeight = FontWeight.SemiBold); Spacer(Modifier.height(5.dp)); Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) } }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromUser) Arrangement.Start else Arrangement.End, verticalAlignment = Alignment.Top) {
        if (message.fromUser) {
            Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(topStart = 22.dp, topEnd = 7.dp, bottomEnd = 22.dp, bottomStart = 22.dp), modifier = Modifier.fillMaxWidth(0.86f)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (message.text.isNotBlank()) Text(message.text, color = Color.White, fontSize = 16.sp, lineHeight = 25.sp)
                    message.attachment?.let { Text("📎 $it", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp)) }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(0.94f)) {
                Text("✳  العقل الوكيل", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text(message.text, color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp, lineHeight = 27.sp)
            }
        }
    }
}

@Composable
private fun Composer(input: String, onInputChange: (String) -> Unit, onSend: () -> Unit, onPlus: () -> Unit, onMic: () -> Unit, attachment: String?, onRemoveAttachment: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)) {
            if (attachment != null) {
                Row(Modifier.fillMaxWidth().padding(bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AttachFile, null, tint = MaterialTheme.colorScheme.primary)
                    Text(attachment, modifier = Modifier.weight(1f), fontSize = 13.sp)
                    IconButton(onClick = onRemoveAttachment) { Icon(Icons.Default.Close, contentDescription = "إزالة المرفق") }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                IconButton(onClick = onPlus, modifier = Modifier.size(48.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)) {
                    Icon(Icons.Default.Add, contentDescription = "إضافة مرفق")
                }
                OutlinedTextField(value = input, onValueChange = onInputChange, modifier = Modifier.weight(1f), placeholder = { Text("اكتب رسالتك هنا...") }, shape = RoundedCornerShape(28.dp), maxLines = 5, trailingIcon = {
                    IconButton(onClick = onMic) { Icon(Icons.Default.Mic, contentDescription = "الإملاء الصوتي", tint = MaterialTheme.colorScheme.primary) }
                })
                IconButton(onClick = onSend, enabled = input.isNotBlank() || attachment != null, modifier = Modifier.size(48.dp).background(if (input.isNotBlank() || attachment != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, CircleShape)) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun AttachmentRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) }, supportingContent = { Text(subtitle, fontSize = 12.sp) }, leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp))
}
