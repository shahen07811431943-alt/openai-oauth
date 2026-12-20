package com.openaioauth.chat

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import kotlinx.coroutines.launch

private data class ChatMessage(
    val text: String,
    val fromUser: Boolean,
    val attachment: String? = null
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ChatApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatApp() {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) {
        darkColorScheme(
            primary = Color(0xFF19A783),
            secondary = Color(0xFF55BFA5),
            background = Color(0xFF101418),
            surface = Color(0xFF1B2229),
            surfaceVariant = Color(0xFF252D35)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF087E68),
            secondary = Color(0xFF299C83),
            background = Color(0xFFF7F8FA),
            surface = Color.White,
            surfaceVariant = Color(0xFFECEFF2)
        )
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = colors) {
            val context = LocalContext.current
            val messages = remember {
                mutableStateListOf(
                    ChatMessage(
                        "مرحباً بك! أنا مساعدك الذكي. اكتب رسالتك أو استخدم الميكروفون لإملائها، ويمكنك إرفاق صورة أو ملف من زر +."
                            , false
                    )
                )
            }
            var input by remember { mutableStateOf("") }
            var showAttachments by remember { mutableStateOf(false) }
            var showInfo by remember { mutableStateOf(false) }
            var drawerOpen by remember { mutableStateOf(false) }
            var menuTitle by remember { mutableStateOf("معلومات التطبيق") }
            val drawerState = androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            var selectedAttachment by remember { mutableStateOf<String?>(null) }
            val listState = rememberLazyListState()

            val voiceLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                val spoken = result.data
                    ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    ?.firstOrNull()
                if (!spoken.isNullOrBlank()) {
                    input = listOf(input.trim(), spoken).filter { it.isNotBlank() }.joinToString(" ")
                }
            }

            val imageLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null) selectedAttachment = "صورة مرفقة"
            }
            val fileLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) selectedAttachment = "ملف مرفق"
            }
            val audioLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null) selectedAttachment = "تسجيل صوتي مرفق"
            }
            val cameraLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (result.resultCode == android.app.Activity.RESULT_OK) {
                    selectedAttachment = "صورة ملتقطة بالكاميرا"
                }
            }

            fun startVoiceInput() {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "تحدث الآن")
                }
                try {
                    voiceLauncher.launch(intent)
                } catch (_: ActivityNotFoundException) {
                    showInfo = true
                }
            }

            fun sendMessage() {
                val text = input.trim()
                if (text.isNotEmpty() || selectedAttachment != null) {
                    messages.add(ChatMessage(text, true, selectedAttachment))
                    input = ""
                    selectedAttachment = null
                }
            }

            LaunchedEffect(messages.size) {
                if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
            }

            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet {
                        Text("العقل الوكيل", modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 26.dp), fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Text("المراسلة", modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                        Divider(modifier = Modifier.padding(vertical = 10.dp))
                        NavigationDrawerItem(label = { Text("محادثة جديدة") }, selected = false, icon = { Icon(Icons.Default.ChatBubbleOutline, null) }, onClick = {
                            messages.clear(); messages.add(ChatMessage("بدأت محادثة جديدة. كيف أستطيع مساعدتك؟", false)); input = ""; selectedAttachment = null
                            scope.launch { drawerState.close() }
                        })
                        NavigationDrawerItem(label = { Text("البحث في المحادثات") }, selected = false, icon = { Icon(Icons.Default.Search, null) }, onClick = {
                            menuTitle = "البحث في المحادثات"; showInfo = true; scope.launch { drawerState.close() }
                        })
                        NavigationDrawerItem(label = { Text("سجل المحادثات") }, selected = false, icon = { Icon(Icons.Default.History, null) }, onClick = {
                            menuTitle = "سجل المحادثات"; showInfo = true; scope.launch { drawerState.close() }
                        })
                        NavigationDrawerItem(label = { Text("المحادثات المحفوظة") }, selected = false, icon = { Icon(Icons.Default.BookmarkBorder, null) }, onClick = {
                            menuTitle = "المحادثات المحفوظة"; showInfo = true; scope.launch { drawerState.close() }
                        })
                        NavigationDrawerItem(label = { Text("الإعدادات") }, selected = false, icon = { Icon(Icons.Default.Settings, null) }, onClick = {
                            menuTitle = "الإعدادات"; showInfo = true; scope.launch { drawerState.close() }
                        })
                        Spacer(Modifier.height(12.dp))
                        Divider()
                        NavigationDrawerItem(label = { Text("المساعدة ومعلومات التطبيق") }, selected = false, icon = { Icon(Icons.Default.MoreHoriz, null) }, onClick = {
                            menuTitle = "المساعدة ومعلومات التطبيق"; showInfo = true; scope.launch { drawerState.close() }
                        })
                    }
                }
            ) {
            Scaffold(
                contentWindowInsets = WindowInsets.navigationBars,
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text("العقل الوكيل", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                                Text("مساعدك الذكي", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Default.Menu, contentDescription = "فتح القائمة الجانبية")
                            }
                        },
                        actions = {
                            IconButton(onClick = { messages.clear(); messages.add(ChatMessage("بدأت محادثة جديدة. كيف أستطيع مساعدتك؟", false)) }) {
                                Icon(Icons.Default.ChatBubbleOutline, contentDescription = "محادثة جديدة")
                            }
                            IconButton(onClick = { showInfo = true }) {
                                Icon(Icons.Default.History, contentDescription = "المحادثات")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                    )
                },
                bottomBar = {
                    Composer(
                        input = input,
                        onInputChange = { input = it },
                        onSend = ::sendMessage,
                        onPlus = { showAttachments = true },
                        onMic = ::startVoiceInput,
                        attachment = selectedAttachment,
                        onRemoveAttachment = { selectedAttachment = null },
                        modifier = Modifier.navigationBarsPadding().imePadding()
                    )
                }
            ) { padding ->
                Column(
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding)
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(messages) { message ->
                            MessageBubble(message)
                        }
                    }
                    Text(
                        "يمكنك إملاء رسالتك صوتياً؛ سيظهر الكلام في الحقل لتراجعه قبل الإرسال.",
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (showAttachments) {
                ModalBottomSheet(onDismissRequest = { showAttachments = false }) {
                    Text(
                        "إضافة إلى الرسالة",
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    AttachmentRow("التقاط صورة", "استخدم كاميرا الهاتف", Icons.Default.CameraAlt) {
                        showAttachments = false
                        cameraLauncher.launch(Intent("android.media.action.IMAGE_CAPTURE"))
                    }
                    AttachmentRow("اختيار صورة", "من معرض الصور", Icons.Default.Image) {
                        showAttachments = false
                        imageLauncher.launch("image/*")
                    }
                    AttachmentRow("إرفاق ملف", "PDF أو مستند أو ملف آخر", Icons.Default.Description) {
                        showAttachments = false
                        fileLauncher.launch(arrayOf("*/*"))
                    }
                    AttachmentRow("إرفاق صوت", "اختيار تسجيل صوتي من الهاتف", Icons.Default.AttachFile) {
                        showAttachments = false
                        audioLauncher.launch("audio/*")
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }

            if (showInfo) {
                AlertDialog(
                    onDismissRequest = { showInfo = false },
                    title = { Text(menuTitle) },
                    text = { Text(when (menuTitle) { "الإعدادات" -> "المظهر يتبع إعداد الهاتف تلقائياً (فاتح أو داكن). إعدادات اللغة وحفظ المحادثات ستضاف ضمن تطوير المرحلة التالية."; "سجل المحادثات" -> "سيظهر هنا سجل المحادثات بعد إضافة التخزين المحلي في المرحلة التالية."; "البحث في المحادثات" -> "سيضاف البحث عندما نكمل حفظ المحادثات محلياً."; "المحادثات المحفوظة" -> "ستظهر هنا المحادثات التي تحفظها للرجوع إليها."; else -> "هذه واجهة المحادثة — الإملاء الصوتي يملأ حقل الكتابة ولا يرسل الرسالة تلقائياً." }) },
                    confirmButton = { TextButton(onClick = { showInfo = false }) { Text("حسناً") } }
                )
            }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromUser) Arrangement.Start else Arrangement.End,
        verticalAlignment = Alignment.Top
    ) {
        if (message.fromUser) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 7.dp, bottomEnd = 22.dp, bottomStart = 22.dp),
                modifier = Modifier.widthInCompat(0.86f)
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (!message.text.isBlank()) Text(message.text, color = Color.White, fontSize = 16.sp, lineHeight = 25.sp)
                    message.attachment?.let {
                        Text("📎 $it", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp))
                    }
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
private fun Composer(
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onPlus: () -> Unit,
    onMic: () -> Unit,
    attachment: String?,
    onRemoveAttachment: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 3.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)) {
            if (attachment != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.AttachFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(attachment, modifier = Modifier.weight(1f), fontSize = 13.sp)
                    IconButton(onClick = onRemoveAttachment) {
                        Icon(Icons.Default.Close, contentDescription = "إزالة المرفق")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                IconButton(
                    onClick = onPlus,
                    modifier = Modifier.size(48.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "إضافة مرفق", tint = MaterialTheme.colorScheme.onSurface)
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("اكتب رسالتك هنا...") },
                    shape = RoundedCornerShape(28.dp),
                    maxLines = 5,
                    trailingIcon = {
                        IconButton(onClick = onMic) {
                            Icon(Icons.Default.Mic, contentDescription = "الإملاء الصوتي", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                )
                IconButton(
                    onClick = onSend,
                    enabled = input.isNotBlank() || attachment != null,
                    modifier = Modifier.size(48.dp).background(
                        if (input.isNotBlank() || attachment != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        CircleShape
                    )
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun AttachmentRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    androidx.compose.material3.ListItem(
        headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
        supportingContent = { Text(subtitle, fontSize = 12.sp) },
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp),
        trailingContent = {}
    )
}

private fun Modifier.widthInCompat(fraction: Float): Modifier = this.fillMaxWidth(fraction)
