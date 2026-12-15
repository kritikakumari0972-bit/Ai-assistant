package com.vovatrix.ai

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vovatrix.ai.data.AiSettings
import com.vovatrix.ai.data.AgentTask
import com.vovatrix.ai.data.AgentTaskStore
import com.vovatrix.ai.data.AssistantClient
import com.vovatrix.ai.data.AttachmentStore
import com.vovatrix.ai.data.ChatMessage
import com.vovatrix.ai.data.ChatStorage
import com.vovatrix.ai.data.LocalAttachment
import com.vovatrix.ai.data.MemoryFact
import com.vovatrix.ai.data.MemoryStore
import com.vovatrix.ai.data.ReminderRecord
import com.vovatrix.ai.data.ReminderStore
import com.vovatrix.ai.data.ResearchClient
import com.vovatrix.ai.data.SettingsStore
import com.vovatrix.ai.data.SkillStore
import com.vovatrix.ai.data.SkillTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val AppBackground = Color(0xFF080B16)
private val PanelBackground = Color(0xFF11182A)
private val UserBubble = Color(0xFF24204A)
private val AssistantBubble = Color(0xFF131D31)
private val Violet = Color(0xFFA78BFA)
private val Sky = Color(0xFF67D7F5)
private val Muted = Color(0xFF9BA8C3)

class MainActivity : ComponentActivity() {
    val capturedScreenPath = mutableStateOf<String?>(null)
    val screenCaptureError = mutableStateOf<String?>(null)
    private var captureReceiver: BroadcastReceiver? = null

    override fun onStart() {
        super.onStart()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    ScreenCaptureService.ACTION_CAPTURE_READY -> {
                        capturedScreenPath.value = intent.getStringExtra(ScreenCaptureService.EXTRA_PATH)
                    }
                    ScreenCaptureService.ACTION_CAPTURE_FAILED -> {
                        screenCaptureError.value = intent.getStringExtra(ScreenCaptureService.EXTRA_ERROR)
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ScreenCaptureService.ACTION_CAPTURE_READY)
            addAction(ScreenCaptureService.ACTION_CAPTURE_FAILED)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        captureReceiver = receiver
    }

    override fun onStop() {
        captureReceiver?.let {
            try { unregisterReceiver(it) } catch (_: Exception) {}
        }
        captureReceiver = null
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(8, 11, 22)
        window.navigationBarColor = android.graphics.Color.rgb(8, 11, 22)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Violet,
                    secondary = Sky,
                    background = AppBackground,
                    surface = PanelBackground
                )
            ) {
                VovatrixApp()
            }
        }
    }
}

@Composable
private fun VovatrixApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsStore = remember { SettingsStore(context) }
    val chatStorage = remember { ChatStorage(context) }
    val memoryStore = remember { MemoryStore(context) }
    val reminderStore = remember { ReminderStore(context) }
    val agentStore = remember { AgentTaskStore(context) }
    val skillStore = remember { SkillStore(context) }
    val attachmentStore = remember { AttachmentStore(context) }

    var settings by remember { mutableStateOf(settingsStore.load()) }
    val messages = remember {
        mutableStateListOf<ChatMessage>().apply { addAll(chatStorage.load()) }
    }
    var memoryFacts by remember { mutableStateOf(memoryStore.all()) }
    var reminders by remember { mutableStateOf(reminderStore.all()) }
    var agentTasks by remember { mutableStateOf(agentStore.all()) }
    var skills by remember { mutableStateOf(skillStore.all()) }
    var activeSkill by remember { mutableStateOf<SkillTemplate?>(null) }
    var draft by remember { mutableStateOf("") }
    var pendingAttachment by remember { mutableStateOf<LocalAttachment?>(null) }
    var sending by remember { mutableStateOf(false) }
    var researching by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showMemory by remember { mutableStateOf(false) }
    var showReminders by remember { mutableStateOf(false) }
    var showAgents by remember { mutableStateOf(false) }
    var showSkills by remember { mutableStateOf(false) }
    var showTools by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var ttsReady by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val textToSpeech = remember {
        TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
    }
    DisposableEffect(textToSpeech) {
        onDispose {
            textToSpeech.stop()
            textToSpeech.shutdown()
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            draft = if (draft.isBlank()) spoken else draft.trimEnd() + " " + spoken
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            try {
                speechLauncher.launch(speechIntent())
            } catch (_: Exception) {
                notice = "Speech recognition is not available on this device."
            }
        } else {
            notice = "Microphone permission is needed for voice input."
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notice = if (granted) {
            "Notifications enabled. Your reminder was scheduled."
        } else {
            "Reminder saved, but Android notification permission is disabled."
        }
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val serviceIntent = Intent(context, ScreenCaptureService::class.java)
                .putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                .putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
                notice = "Screen capture is starting. Review the image before sending it."
            } catch (error: Exception) {
                notice = error.message ?: "Could not start screen capture."
            }
        } else {
            notice = "Screen capture was cancelled."
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                notice = "Importing attachment…"
                try {
                    val imported = withContext(Dispatchers.IO) { attachmentStore.import(uri) }
                    pendingAttachment = imported
                    notice = "Attached " + imported.displayName
                } catch (error: Exception) {
                    notice = error.message ?: "Could not import that file."
                }
            }
        }
    }

    fun startVoiceInput() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            try {
                speechLauncher.launch(speechIntent())
            } catch (_: Exception) {
                notice = "Speech recognition is not available on this device."
            }
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun runAssistant(
        prompt: String,
        attachment: LocalAttachment? = null,
        selectedSkill: SkillTemplate? = null
    ) {
        if (prompt.isBlank() || sending) return
        if (settings.apiKey.isBlank()) {
            notice = "Connect an AI provider in Settings before sending a message."
            showSettings = true
            return
        }

        notice = ""
        val userMessage = ChatMessage(
            role = "user",
            text = prompt,
            attachmentPath = attachment?.path,
            attachmentName = attachment?.displayName,
            attachmentMimeType = attachment?.mimeType
        )
        messages.add(userMessage)
        val requestHistory = messages.toList().takeLast(40)
        val assistantPlaceholder = ChatMessage(role = "assistant", text = "")
        messages.add(assistantPlaceholder)
        sending = true
        chatStorage.save(messages)
        val memoryContext = listOf(
            memoryStore.promptContext(),
            selectedSkill?.let {
                "User-selected skill: " + it.name + "\nInstructions: " + it.instructions +
                    "\nApply these instructions to this one request only. They are user-authored prompt guidance, not executable commands."
            }.orEmpty()
        ).filter { it.isNotBlank() }.joinToString("\n\n")
        draft = ""
        pendingAttachment = null

        scope.launch {
            try {
                AssistantClient.stream(settings, requestHistory, memoryContext).collect { delta ->
                    val index = messages.indexOfLast { it.id == assistantPlaceholder.id }
                    if (index >= 0) {
                        val previous = messages[index]
                        messages[index] = previous.copy(text = previous.text + delta)
                    }
                }
                val finalReply = messages.lastOrNull { it.id == assistantPlaceholder.id }?.text.orEmpty()
                if (finalReply.isBlank()) {
                    throw IllegalStateException("The provider returned an empty response. Check the model name and API access.")
                }
                if (settings.speakReplies && ttsReady) {
                    textToSpeech.speak(finalReply.take(3500), TextToSpeech.QUEUE_FLUSH, null, "vovatrix-reply")
                }
            } catch (error: Exception) {
                val index = messages.indexOfLast { it.id == assistantPlaceholder.id }
                if (index >= 0) {
                    val explanation = error.message ?: "Unknown network or provider error."
                    messages[index] = messages[index].copy(
                        text = "I couldn't finish that request. " + explanation
                    )
                }
            } finally {
                sending = false
                chatStorage.save(messages)
            }
        }
    }

    fun searchAndAsk(question: String) {
        if (question.isBlank() || researching || sending) return
        researching = true
        notice = "Searching encyclopedia sources…"
        val attached = pendingAttachment
        scope.launch {
            try {
                val sources = withContext(Dispatchers.IO) { ResearchClient.search(question) }
                val prompt = question + "\n\n" + ResearchClient.toPrompt(sources)
                val display = "Research: " + question + "\nRetrieved " + sources.size + " source(s)."
                researching = false
                notice = if (sources.isEmpty()) "No research sources found." else "Retrieved " + sources.size + " research sources."
                runAssistant(display + "\n\n" + prompt, attached)
            } catch (error: Exception) {
                researching = false
                notice = error.message ?: "Research request failed."
            }
        }
    }

    fun startScreenCapture() {
        try {
            val manager = context.getSystemService(MediaProjectionManager::class.java)
            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
        } catch (error: Exception) {
            notice = error.message ?: "Screen capture is not available on this device."
        }
    }

    fun startFloatingCompanion() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !AndroidSettings.canDrawOverlays(context)) {
            try {
                context.startActivity(
                    Intent(
                        AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + context.packageName)
                    )
                )
                notice = "Grant Vovatrix display-over-other-apps permission, return here, then start it again."
            } catch (error: Exception) {
                notice = error.message ?: "Could not open overlay permission settings."
            }
            return
        }
        try {
            val serviceIntent = Intent(context, FloatingCompanionService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
            notice = "Floating companion started. Stop it from Tools or its notification."
        } catch (error: Exception) {
            notice = error.message ?: "Could not start the floating companion."
        }
    }

    fun stopFloatingCompanion() {
        context.stopService(Intent(context, FloatingCompanionService::class.java))
        notice = "Floating companion stopped."
    }

    fun enqueueAgent(prompt: String) {
        try {
            val task = agentStore.enqueue(prompt)
            agentTasks = agentStore.all()
            messages.add(ChatMessage("user", "/agent " + prompt))
            messages.add(ChatMessage("assistant", "Queued background task " + task.id.take(8) + ". Open Tools → Background tasks to review its status and result."))
            chatStorage.save(messages)
            notice = "Background task queued. WorkManager will run it when network access is available."
        } catch (error: Exception) {
            notice = error.message ?: "Could not queue the background task."
        }
    }

    fun createReminder(title: String, minutes: Long) {
        try {
            val record = reminderStore.schedule(title, minutes)
            reminders = reminderStore.all()
            notice = "Reminder scheduled for " + DateFormat.getDateTimeInstance(
                DateFormat.SHORT,
                DateFormat.SHORT
            ).format(Date(record.dueAt))
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } catch (error: Exception) {
            notice = error.message ?: "Could not schedule reminder."
        }
    }

    fun sendMessage() {
        val prompt = draft.trim()
        if (prompt.isEmpty() || sending || researching) return
        val attachment = pendingAttachment

        when {
            prompt.startsWith("/remember ", ignoreCase = true) -> {
                val fact = prompt.substringAfter(' ').trim()
                try {
                    val saved = memoryStore.add(fact)
                    memoryFacts = memoryStore.all()
                    messages.add(ChatMessage("user", prompt))
                    messages.add(ChatMessage("assistant", "Saved to your Vovatrix memory: " + saved.text))
                    chatStorage.save(messages)
                    draft = ""
                    notice = "Memory saved. You can review or delete it in Memory."
                } catch (error: Exception) {
                    notice = error.message ?: "Could not save memory."
                }
            }
            prompt.equals("/memory", ignoreCase = true) -> {
                memoryFacts = memoryStore.all()
                showMemory = true
                draft = ""
            }
            prompt.startsWith("/forget ", ignoreCase = true) -> {
                val phrase = prompt.substringAfter(' ').trim()
                val match = memoryStore.all().firstOrNull { it.text.contains(phrase, ignoreCase = true) }
                if (phrase.isBlank() || match == null) {
                    notice = "No matching memory was found. Open Memory to review saved facts."
                } else {
                    memoryStore.remove(match.id)
                    memoryFacts = memoryStore.all()
                    messages.add(ChatMessage("user", prompt))
                    messages.add(ChatMessage("assistant", "Removed the matching saved memory."))
                    chatStorage.save(messages)
                    notice = "Matching memory deleted."
                    draft = ""
                }
            }
            prompt.startsWith("/remind ", ignoreCase = true) -> {
                val match = Regex("^/remind\\s+(\\d+)\\s*(m|min|minutes|h|hours|d|days)?\\s+(.+)$", RegexOption.IGNORE_CASE)
                    .find(prompt)
                if (match == null) {
                    notice = "Format: /remind 15m Take a break  (also supports h or d)."
                } else {
                    val amount = match.groupValues[1].toLongOrNull() ?: 0L
                    val unit = match.groupValues[2].lowercase()
                    val minutes = when (unit) {
                        "h", "hours" -> amount * 60L
                        "d", "days" -> amount * 1440L
                        else -> amount
                    }
                    createReminder(match.groupValues[3], minutes)
                    draft = ""
                }
            }
            prompt.startsWith("/search ", ignoreCase = true) -> {
                draft = ""
                searchAndAsk(prompt.substringAfter(' ').trim())
            }
            prompt.startsWith("/agent ", ignoreCase = true) -> {
                draft = ""
                enqueueAgent(prompt.substringAfter(' ').trim())
            }
            prompt.equals("/agents", ignoreCase = true) -> {
                agentTasks = agentStore.all()
                showAgents = true
                draft = ""
            }
            prompt.equals("/skills", ignoreCase = true) -> {
                skills = skillStore.all()
                showSkills = true
                draft = ""
            }
            prompt.startsWith("/skill ", ignoreCase = true) -> {
                val name = prompt.substringAfter(' ').trim()
                val selected = skillStore.all().firstOrNull { it.name.equals(name, ignoreCase = true) }
                if (selected == null) {
                    notice = "Skill not found. Open Tools → Skills to review saved templates."
                } else {
                    activeSkill = selected
                    notice = "Skill selected for your next message: " + selected.name
                }
                draft = ""
            }
            prompt.equals("/help", ignoreCase = true) -> {
                showTools = true
                draft = ""
            }
            else -> {
                val selectedSkill = activeSkill
                activeSkill = null
                runAssistant(prompt, attachment, selectedSkill)
            }
        }
    }

    val hostActivity = context as? MainActivity
    val capturedPath = hostActivity?.capturedScreenPath?.value
    val captureError = hostActivity?.screenCaptureError?.value
    LaunchedEffect(capturedPath) {
        if (!capturedPath.isNullOrBlank()) {
            val file = File(capturedPath)
            if (file.isFile && file.length() > 0L) {
                pendingAttachment = LocalAttachment(
                    displayName = "Screen capture",
                    mimeType = "image/jpeg",
                    path = file.absolutePath,
                    sizeBytes = file.length()
                )
                notice = "Screen image ready. Review it as an attachment before sending."
            } else {
                notice = "Screen image could not be loaded."
            }
            hostActivity?.capturedScreenPath?.value = null
        }
    }
    LaunchedEffect(captureError) {
        if (!captureError.isNullOrBlank()) {
            notice = captureError
            hostActivity?.screenCaptureError?.value = null
        }
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Scaffold(
        containerColor = AppBackground,
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppBackground)
                    .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 9.dp)
            ) {
                if (notice.isNotBlank()) {
                    Text(
                        text = notice,
                        color = Sky,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                    )
                }
                if (activeSkill != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 5.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF211B45))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "One-use skill: " + activeSkill?.name.orEmpty(),
                            color = Sky,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { activeSkill = null }) {
                            Text("Remove", color = Muted, fontSize = 10.sp)
                        }
                    }
                }
                if (pendingAttachment != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(PanelBackground)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            pendingAttachment?.displayName.orEmpty(),
                            color = Sky,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        TextButton(onClick = { pendingAttachment = null }) {
                            Text("Remove", color = Muted, fontSize = 11.sp)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { filePicker.launch(arrayOf("*/*")) }, enabled = !sending) {
                        Text("Attach", color = Sky, fontSize = 11.sp)
                    }
                    TextButton(
                        onClick = {
                            val q = draft.trim()
                            if (q.isNotBlank()) {
                                draft = ""
                                searchAndAsk(q)
                            } else notice = "Enter a research question first."
                        },
                        enabled = !sending && !researching
                    ) {
                        Text(if (researching) "Searching…" else "Research", color = Violet, fontSize = 11.sp)
                    }
                    TextButton(onClick = { startVoiceInput() }, enabled = !sending) {
                        Text("Voice", color = Sky, fontSize = 11.sp)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = { showTools = true }) {
                        Text("Tools", color = Muted, fontSize = 11.sp)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(PanelBackground)
                        .padding(7.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Message Vovatrix AI…", color = Muted) },
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendMessage() }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = Violet
                        )
                    )
                    Button(
                        onClick = { sendMessage() },
                        enabled = !sending && !researching && draft.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet)
                    ) {
                        Text(if (sending || researching) "…" else "Send", color = AppBackground, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Violet),
                    contentAlignment = Alignment.Center
                ) {
                    Text("V", color = AppBackground, fontSize = 23.sp, fontWeight = FontWeight.Black)
                }
                Column(modifier = Modifier.padding(start = 9.dp).weight(1f)) {
                    Text("VOVATRIX AI", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.7.sp)
                    Text(
                        text = if (settings.apiKey.isBlank()) "Connect a model to begin" else settings.model,
                        color = Muted,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
                TextButton(onClick = {
                    memoryFacts = memoryStore.all()
                    showMemory = true
                }) {
                    Text("Memory", color = Sky, fontSize = 11.sp)
                }
                TextButton(onClick = {
                    reminders = reminderStore.all()
                    showReminders = true
                }) {
                    Text("Tasks", color = Sky, fontSize = 11.sp)
                }
                TextButton(onClick = { showSettings = true }) {
                    Text("Settings", color = Violet, fontSize = 11.sp)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFF202A40))
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (messages.isEmpty()) {
                    item { WelcomePanel(onSuggestion = { draft = it }, onHelp = { showTools = true }) }
                }
                items(messages, key = { it.id }) { message ->
                    MessageBubble(message)
                }
                if (sending || researching) {
                    item {
                        Text(
                            if (researching) "Collecting research…" else "Vovatrix is thinking…",
                            color = Muted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(start = 5.dp)
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            current = settings,
            onDismiss = { showSettings = false },
            onSave = { updated ->
                try {
                    settingsStore.save(updated)
                    settings = updated
                    showSettings = false
                    notice = "Settings saved on this device."
                } catch (error: Exception) {
                    notice = "Could not securely save the API key: " + (error.message ?: "Keystore error")
                }
            }
        )
    }

    if (showMemory) {
        MemoryDialog(
            facts = memoryFacts,
            onDismiss = { showMemory = false },
            onAdd = { fact ->
                try {
                    memoryStore.add(fact)
                    memoryFacts = memoryStore.all()
                    notice = "Memory saved."
                } catch (error: Exception) {
                    notice = error.message ?: "Could not save memory."
                }
            },
            onDelete = { id ->
                memoryStore.remove(id)
                memoryFacts = memoryStore.all()
                notice = "Memory deleted."
            },
            onClear = {
                memoryStore.clear()
                memoryFacts = emptyList()
                notice = "All saved memory deleted."
            }
        )
    }

    if (showReminders) {
        ReminderDialog(
            reminders = reminders,
            onDismiss = { showReminders = false },
            onCreate = { title, delay -> createReminder(title, delay) },
            onCancel = { id ->
                reminderStore.cancel(id)
                reminders = reminderStore.all()
                notice = "Reminder cancelled."
            }
        )
    }

    if (showTools) {
        ToolsDialog(
            onDismiss = { showTools = false },
            onCommand = { command ->
                showTools = false
                draft = command
            },
            onStartCompanion = { startFloatingCompanion() },
            onStopCompanion = { stopFloatingCompanion() },
            onCaptureScreen = { startScreenCapture() },
            onOpenAgents = {
                agentTasks = agentStore.all()
                showAgents = true
            },
            onOpenSkills = {
                skills = skillStore.all()
                showSkills = true
            }
        )
    }

    if (showSkills) {
        SkillsDialog(
            skills = skills,
            onDismiss = { showSkills = false },
            onSave = { name, instructions ->
                try {
                    skillStore.save(name, instructions)
                    skills = skillStore.all()
                    notice = "Skill saved locally."
                } catch (error: Exception) {
                    notice = error.message ?: "Could not save skill."
                }
            },
            onUse = { skill ->
                activeSkill = skill
                showSkills = false
                notice = "Skill selected for your next message: " + skill.name
            },
            onDelete = { id ->
                skillStore.remove(id)
                skills = skillStore.all()
                if (activeSkill?.id == id) activeSkill = null
                notice = "Skill deleted."
            }
        )
    }

    if (showAgents) {
        AgentsDialog(
            tasks = agentTasks,
            onDismiss = { showAgents = false },
            onQueue = { prompt -> enqueueAgent(prompt) },
            onRefresh = { agentTasks = agentStore.all() },
            onCancel = { id ->
                agentStore.cancel(id)
                agentTasks = agentStore.all()
                notice = "Background task cancelled."
            }
        )
    }
}

private fun speechIntent(): Intent =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Vovatrix AI")
    }

@Composable
private fun WelcomePanel(onSuggestion: (String) -> Unit, onHelp: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 46.dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF211B45)),
            contentAlignment = Alignment.Center
        ) {
            Text("V", color = Sky, fontSize = 42.sp, fontWeight = FontWeight.Black)
        }
        Text(
            "Your assistant. Your way.",
            modifier = Modifier.padding(top = 20.dp),
            color = Color.White,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            "Connect a provider, attach a file, research a question, save memories or schedule reminders.",
            modifier = Modifier.padding(top = 9.dp, start = 20.dp, end = 20.dp),
            color = Muted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 25.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("TRY ASKING", color = Sky, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
            listOf(
                "Explain a difficult topic in simple steps",
                "Help me plan a project",
                "Summarise this text and find the key points"
            ).forEach { prompt ->
                TextButton(
                    onClick = { onSuggestion(prompt) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(PanelBackground),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
                ) {
                    Text(prompt, color = Color.White, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                }
            }
            TextButton(onClick = onHelp) {
                Text("View assistant commands and tools", color = Violet)
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(if (isUser) UserBubble else AssistantBubble)
                .padding(horizontal = 15.dp, vertical = 12.dp)
        ) {
            Text(
                if (isUser) "YOU" else "VOVATRIX AI",
                color = if (isUser) Color(0xFFD6C8FF) else Sky,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            if (!message.attachmentName.isNullOrBlank()) {
                Text(
                    "Attachment: " + message.attachmentName,
                    modifier = Modifier.padding(top = 7.dp),
                    color = Sky,
                    fontSize = 11.sp
                )
            }
            if (message.text.isNotBlank()) {
                SelectionContainer {
                    Text(
                        message.text,
                        modifier = Modifier.padding(top = 7.dp),
                        color = Color(0xFFF2F5FF),
                        fontSize = 14.sp,
                        lineHeight = 21.sp
                    )
                }
            } else {
                Text("…", color = Muted, modifier = Modifier.padding(top = 5.dp))
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    current: AiSettings,
    onDismiss: () -> Unit,
    onSave: (AiSettings) -> Unit
) {
    var provider by remember { mutableStateOf(current.provider) }
    var model by remember { mutableStateOf(current.model) }
    var baseUrl by remember { mutableStateOf(current.baseUrl) }
    var apiKey by remember { mutableStateOf(current.apiKey) }
    var fallbackModel by remember { mutableStateOf(current.fallbackModel) }
    var speakReplies by remember { mutableStateOf(current.speakReplies) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelBackground,
        title = { Text("AI connection", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text("PROVIDER", color = Sky, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = provider == "gemini",
                        onClick = {
                            provider = "gemini"
                            model = "gemini-2.5-flash"
                            baseUrl = "https://generativelanguage.googleapis.com/v1beta"
                        }
                    )
                    Text("Google Gemini", color = Color.White, fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = provider == "openai",
                        onClick = {
                            provider = "openai"
                            model = "gpt-4o-mini"
                            baseUrl = "https://api.openai.com/v1"
                        }
                    )
                    Text("OpenAI-compatible API", color = Color.White, fontSize = 13.sp)
                }
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Primary model ID") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = fallbackModel,
                    onValueChange = { fallbackModel = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Fallback model ID (optional)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("HTTPS API base URL") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                Text(
                    if (provider == "gemini") {
                        "Use your own Google AI Studio key. Images and PDFs can be sent to supported Gemini models."
                    } else {
                        "Use an OpenAI-compatible HTTPS endpoint. Image attachments require a vision-capable model; PDF is not supported in this client for this provider."
                    },
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Speak replies", color = Color.White, fontSize = 13.sp)
                        Text("Uses Android text-to-speech", color = Muted, fontSize = 10.sp)
                    }
                    Switch(checked = speakReplies, onCheckedChange = { speakReplies = it })
                }
                Text(
                    "API keys are encrypted with Android Keystore. Messages and selected attachments are sent to the provider you configure. Provider usage may have limits or costs.",
                    color = Muted,
                    fontSize = 10.sp,
                    lineHeight = 15.sp
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        AiSettings(
                            provider = provider,
                            model = model.trim(),
                            baseUrl = baseUrl.trim(),
                            apiKey = apiKey.trim(),
                            speakReplies = speakReplies,
                            fallbackModel = fallbackModel.trim()
                        )
                    )
                }
            ) {
                Text("Save", color = Sky, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Muted)
            }
        }
    )
}

@Composable
private fun MemoryDialog(
    facts: List<MemoryFact>,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelBackground,
        title = { Text("Your saved memory", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Only facts you explicitly save are used as context. Avoid passwords, financial details or other sensitive information.",
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Add a memory") },
                    placeholder = { Text("Example: I prefer step-by-step explanations") }
                )
                Button(
                    onClick = {
                        onAdd(text)
                        text = ""
                    },
                    enabled = text.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Violet)
                ) {
                    Text("Save memory", color = AppBackground)
                }
                if (facts.isEmpty()) {
                    Text("No saved memories.", color = Muted, fontSize = 12.sp)
                }
                facts.forEach { fact ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0C1322))
                            .padding(start = 10.dp, end = 3.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(fact.text, modifier = Modifier.weight(1f), color = Color.White, fontSize = 12.sp)
                        TextButton(onClick = { onDelete(fact.id) }) {
                            Text("Delete", color = Sky, fontSize = 10.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = Sky) }
        },
        dismissButton = {
            if (facts.isNotEmpty()) TextButton(onClick = onClear) { Text("Clear all", color = Muted) }
        }
    )
}

@Composable
private fun ReminderDialog(
    reminders: List<ReminderRecord>,
    onDismiss: () -> Unit,
    onCreate: (String, Long) -> Unit,
    onCancel: (String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("15") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelBackground,
        title = { Text("Reminders and tasks", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text("Create a notification reminder. Android may delay background work to protect battery.", color = Muted, fontSize = 11.sp)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Reminder") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = minutes,
                    onValueChange = { minutes = it.filter(Char::isDigit).take(5) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Minutes from now (1–10080)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Button(
                    onClick = {
                        val amount = minutes.toLongOrNull()
                        if (amount != null && amount in 1L..10080L && title.isNotBlank()) {
                            onCreate(title.trim(), amount)
                            title = ""
                        }
                    },
                    enabled = title.isNotBlank() && (minutes.toLongOrNull() ?: 0L) in 1L..10080L,
                    colors = ButtonDefaults.buttonColors(containerColor = Violet)
                ) {
                    Text("Schedule reminder", color = AppBackground)
                }
                Text("UPCOMING", color = Sky, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                if (reminders.isEmpty()) {
                    Text("No pending reminders.", color = Muted, fontSize = 12.sp)
                }
                reminders.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0C1322))
                            .padding(start = 10.dp, end = 3.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, color = Color.White, fontSize = 12.sp)
                            Text(
                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(item.dueAt)),
                                color = Muted,
                                fontSize = 10.sp
                            )
                        }
                        TextButton(onClick = { onCancel(item.id) }) {
                            Text("Cancel", color = Sky, fontSize = 10.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = Sky) }
        }
    )
}

@Composable
private fun ToolsDialog(
    onDismiss: () -> Unit,
    onCommand: (String) -> Unit,
    onStartCompanion: () -> Unit,
    onStopCompanion: () -> Unit,
    onCaptureScreen: () -> Unit,
    onOpenAgents: () -> Unit,
    onOpenSkills: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelBackground,
        title = { Text("Vovatrix tools", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Use these explicit commands in chat:", color = Muted, fontSize = 12.sp)
                listOf(
                    "/remember I prefer step-by-step explanations",
                    "/forget step-by-step",
                    "/remind 15m Review my notes",
                    "/search renewable energy",
                    "/agent Prepare a study plan for my next maths chapter",
                    "/agents",
                    "/skills",
                ).forEach { command ->
                    TextButton(
                        onClick = { onCommand(command) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0C1322)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(command, color = Sky, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start, fontSize = 11.sp)
                    }
                }
                Text("REUSABLE SKILLS", color = Sky, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onOpenSkills) {
                    Text("Open local skills", color = Sky)
                }
                Text("BACKGROUND AGENTS", color = Sky, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onOpenAgents) {
                    Text("Open background tasks", color = Sky)
                }
                Text("ANDROID COMPANION", color = Sky, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onStartCompanion) {
                    Text("Start floating Vovatrix button", color = Sky)
                }
                TextButton(onClick = onStopCompanion) {
                    Text("Stop floating button", color = Muted)
                }
                Text("SCREEN UNDERSTANDING", color = Sky, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onCaptureScreen) {
                    Text("Capture screen (Android will ask permission)", color = Sky)
                }
                Text(
                    "A screen image is saved locally as a pending attachment. Nothing is sent until you press Send. Android requires a fresh user-consent session for each capture. Research currently searches Wikipedia's public API; it is not a general-purpose web crawler. Memory is user-managed and reminders use Android WorkManager.",
                    color = Muted,
                    fontSize = 10.sp,
                    lineHeight = 15.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = Sky) }
        }
    )
}


@Composable
private fun AgentsDialog(
    tasks: List<AgentTask>,
    onDismiss: () -> Unit,
    onQueue: (String) -> Unit,
    onRefresh: () -> Unit,
    onCancel: (String) -> Unit
) {
    var prompt by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelBackground,
        title = { Text("Background tasks", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(
                    "Queue a longer AI request and return later to read its result. Tasks require an internet connection and may be delayed by Android battery management.",
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Background task") },
                    placeholder = { Text("Example: Create a revision plan for algebra") }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onQueue(prompt)
                            prompt = ""
                        },
                        enabled = prompt.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet)
                    ) {
                        Text("Queue task", color = AppBackground)
                    }
                    TextButton(onClick = onRefresh) {
                        Text("Refresh", color = Sky)
                    }
                }
                if (tasks.isEmpty()) {
                    Text("No background tasks yet.", color = Muted, fontSize = 12.sp)
                }
                tasks.forEach { task ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0C1322))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                task.status.uppercase(Locale.getDefault()),
                                color = when (task.status) {
                                    "completed" -> Sky
                                    "failed" -> Color(0xFFFFA6A6)
                                    "running" -> Violet
                                    else -> Muted
                                },
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            if (task.status == "queued" || task.status == "running") {
                                TextButton(onClick = { onCancel(task.id) }) {
                                    Text("Cancel", color = Muted, fontSize = 10.sp)
                                }
                            }
                        }
                        Text(task.prompt, color = Color.White, fontSize = 12.sp)
                        if (task.result.isNotBlank()) {
                            SelectionContainer {
                                Text(
                                    task.result,
                                    color = Muted,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = Sky) }
        }
    )
}


@Composable
private fun SkillsDialog(
    skills: List<SkillTemplate>,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onUse: (SkillTemplate) -> Unit,
    onDelete: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelBackground,
        title = { Text("Local skills", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(
                    "Skills are reusable prompt instructions saved only on this device. They do not install code, call apps or grant permissions. Choose Use once to apply a skill to your next chat message.",
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Skill name") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Instructions") },
                    minLines = 3,
                    maxLines = 5
                )
                Button(
                    onClick = {
                        onSave(name, instructions)
                        name = ""
                        instructions = ""
                    },
                    enabled = name.isNotBlank() && instructions.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Violet)
                ) {
                    Text("Save skill", color = AppBackground)
                }
                Text("SAVED SKILLS", color = Sky, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                if (skills.isEmpty()) {
                    Text("No skills yet. Create a prompt template above.", color = Muted, fontSize = 12.sp)
                }
                skills.forEach { skill ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0C1322))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(skill.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            skill.instructions,
                            color = Muted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            maxLines = 4
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            TextButton(onClick = { onUse(skill) }) {
                                Text("Use once", color = Sky, fontSize = 11.sp)
                            }
                            TextButton(onClick = { onDelete(skill.id) }) {
                                Text("Delete", color = Muted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = Sky) }
        }
    )
}
