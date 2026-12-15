package com.vovatrix.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import com.vovatrix.ai.data.AssistantClient
import com.vovatrix.ai.data.ChatMessage
import com.vovatrix.ai.data.ChatStorage
import com.vovatrix.ai.data.SettingsStore
import kotlinx.coroutines.launch
import java.util.Locale

private val AppBackground = Color(0xFF080B16)
private val PanelBackground = Color(0xFF11182A)
private val UserBubble = Color(0xFF24204A)
private val AssistantBubble = Color(0xFF131D31)
private val Violet = Color(0xFFA78BFA)
private val Sky = Color(0xFF67D7F5)
private val Muted = Color(0xFF9BA8C3)

class MainActivity : ComponentActivity() {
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
    var settings by remember { mutableStateOf(settingsStore.load()) }
    val messages = remember {
        mutableStateListOf<ChatMessage>().apply { addAll(chatStorage.load()) }
    }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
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

    fun sendMessage() {
        val prompt = draft.trim()
        if (prompt.isEmpty() || sending) return
        if (settings.apiKey.isBlank()) {
            notice = "Connect an AI provider in Settings before sending a message."
            showSettings = true
            return
        }
        draft = ""
        notice = ""
        messages.add(ChatMessage(role = "user", text = prompt))
        val requestHistory = messages.toList().takeLast(40)
        val assistantPlaceholder = ChatMessage(role = "assistant", text = "")
        messages.add(assistantPlaceholder)
        sending = true
        chatStorage.save(messages)

        scope.launch {
            try {
                AssistantClient.stream(settings, requestHistory).collect { delta ->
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
                    .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 10.dp)
            ) {
                if (notice.isNotBlank()) {
                    Text(
                        text = notice,
                        color = Sky,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 4.dp, bottom = 7.dp)
                    )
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
                    TextButton(onClick = { startVoiceInput() }) {
                        Text("Voice", color = Sky, fontSize = 12.sp)
                    }
                    Button(
                        onClick = { sendMessage() },
                        enabled = !sending && draft.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet)
                    ) {
                        Text(if (sending) "…" else "Send", color = AppBackground, fontWeight = FontWeight.Bold)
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
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Violet),
                    contentAlignment = Alignment.Center
                ) {
                    Text("V", color = AppBackground, fontSize = 23.sp, fontWeight = FontWeight.Black)
                }
                Column(modifier = Modifier.padding(start = 11.dp)) {
                    Text("VOVATRIX AI", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                    Text(
                        text = if (settings.apiKey.isBlank()) "Connect a model to begin" else settings.model,
                        color = Muted,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = { showSettings = true }) {
                    Text("Settings", color = Sky, fontSize = 12.sp)
                }
                TextButton(
                    onClick = {
                        messages.clear()
                        chatStorage.save(messages)
                        notice = "Conversation cleared."
                    },
                    enabled = messages.isNotEmpty()
                ) {
                    Text("Clear", color = Muted, fontSize = 12.sp)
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
                    item {
                        WelcomePanel(
                            onSuggestion = { draft = it }
                        )
                    }
                }
                items(messages, key = { it.id }) { message ->
                    MessageBubble(message)
                }
                if (sending) {
                    item {
                        Text("Vovatrix is thinking…", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 5.dp))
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
}

private fun speechIntent(): Intent =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Vovatrix AI")
    }

@Composable
private fun WelcomePanel(onSuggestion: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 54.dp, bottom = 32.dp),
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
            "Connect Gemini or an OpenAI-compatible provider in Settings. Your API key stays encrypted on this device.",
            modifier = Modifier.padding(top = 9.dp, start = 20.dp, end = 20.dp),
            color = Muted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(prompt, color = Color.White, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                }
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
    var speakReplies by remember { mutableStateOf(current.speakReplies) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelBackground,
        title = {
            Text("AI connection", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    label = { Text("Model ID") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API base URL") },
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
                        "Create a Gemini API key in Google AI Studio. The selected model must be enabled for your key."
                    } else {
                        "Use an OpenAI-compatible endpoint, for example OpenAI, OpenRouter, Groq, DeepSeek or your own HTTPS server."
                    },
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Speak replies", color = Color.White, fontSize = 13.sp)
                        Text("Uses Android text-to-speech", color = Muted, fontSize = 10.sp)
                    }
                    Switch(checked = speakReplies, onCheckedChange = { speakReplies = it })
                }
                Text(
                    "Keys are encrypted with Android Keystore. Messages are stored in this app's private storage and sent to the provider you configure.",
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
                            speakReplies = speakReplies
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
