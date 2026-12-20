package com.arthurf.jarvisia

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun JarvisChatScreen(onMicPermissionGranted: () -> Intent) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var voiceEnabled by remember { mutableStateOf(true) }
    var ttsReady by remember { mutableStateOf(false) }
    var voiceError by remember { mutableStateOf("") }

    val tts = remember(context) {
        lateinit var engine: TextToSpeech

        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val languageResult =
                    engine.setLanguage(Locale.forLanguageTag("pt-BR"))

                engine.setSpeechRate(0.95f)
                engine.setPitch(1.0f)

                if (languageResult != TextToSpeech.LANG_MISSING_DATA &&
                    languageResult != TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    ttsReady = true
                    voiceError = ""
                } else {
                    ttsReady = false
                    voiceError = "Idioma português indisponível no Android."
                }
            } else {
                ttsReady = false
                voiceError = "Não foi possível iniciar a voz."
            }
        }

        engine
    }

    DisposableEffect(tts) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    val messages = remember {
        mutableStateListOf(
            JarvisMessage(
                "Olá! Sou o Jarvis. Pode falar ou escrever o que você precisa.",
                true
            )
        )
    }

    var input by remember { mutableStateOf("") }
    var apiKeyInput by remember {
        mutableStateOf(GeminiClient.getApiKey(context))
    }
    var showSettings by remember { mutableStateOf(false) }
    var isThinking by remember { mutableStateOf(false) }

    fun speak(text: String) {
        if (voiceEnabled && ttsReady && text.isNotBlank()) {
            val result = tts.speak(
                text,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "jarvis_response"
            )

            if (result == TextToSpeech.ERROR) {
                voiceError = "Erro ao reproduzir a voz."
            }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()

        if (!spoken.isNullOrBlank()) input = spoken
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            speechLauncher.launch(onMicPermissionGranted())
        }
    }

    fun startListening() {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            speechLauncher.launch(onMicPermissionGranted())
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun send(text: String) {
        val prompt = text.trim()
        if (prompt.isEmpty() || isThinking) return

        val spotifyTrack = extractTrackName(prompt)
        val appCommand =
            if (spotifyTrack == null) detectAppCommand(prompt) else null

        messages.add(JarvisMessage(prompt, false))
        input = ""

        if (spotifyTrack != null) {
            messages.add(
                JarvisMessage("Buscando “$spotifyTrack” no Spotify…", true)
            )
            launchSpotifyTrack(context, spotifyTrack)
            return
        }

        if (appCommand != null) {
            val reply = executeAppCommand(context, appCommand, prompt)
            messages.add(JarvisMessage(reply, true))
            speak(reply)
            return
        }

        if (!GeminiClient.hasApiKey(context)) {
            showSettings = true
            messages.add(
                JarvisMessage(
                    "Para responder como um assistente de IA, configure sua chave do Gemini.",
                    true
                )
            )
            return
        }

        isThinking = true
        val loadingIndex = messages.size
        messages.add(JarvisMessage("", true, true))

        scope.launch {
            try {
                val reply = withContext(Dispatchers.IO) {
                    GeminiClient.ask(
                        context,
                        messages.filter { !it.isLoading }
                    )
                }

                if (loadingIndex < messages.size) {
                    messages[loadingIndex] = JarvisMessage(reply, true)
                    speak(reply)
                }
            } catch (error: Exception) {
                val errorMessage = error.message
                    ?: "Não consegui gerar uma resposta agora."

                if (loadingIndex < messages.size) {
                    messages[loadingIndex] =
                        JarvisMessage(errorMessage, true)
                    speak(errorMessage)
                }
            } finally {
                isThinking = false
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            ChatTopBar(
                onNewChat = {
                    tts.stop()
                    messages.clear()
                    messages.add(
                        JarvisMessage("Nova conversa iniciada.", true)
                    )
                },
                onSettings = { showSettings = true }
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { Spacer(modifier = Modifier.height(8.dp)) }

                items(messages) { message ->
                    ChatBubble(message)
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }
            }

            ChatComposer(
                input = input,
                isThinking = isThinking,
                onInputChange = { input = it },
                onSend = { send(input) },
                onMic = ::startListening
            )
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Configurações do JARVIS") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Configure sua chave do Gemini.")

                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Gemini API key") },
                        singleLine = true
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Voz do JARVIS",
                            modifier = Modifier.weight(1f)
                        )

                        Switch(
                            checked = voiceEnabled,
                            onCheckedChange = {
                                voiceEnabled = it
                                if (!it) tts.stop()
                            }
                        )
                    }

                    Text(
                        text = if (ttsReady) {
                            "Voz pronta em português."
                        } else {
                            voiceError.ifBlank {
                                "Inicializando mecanismo de voz..."
                            }
                        },
                        color = if (ttsReady) Color(0xFF2EAD65)
                        else MaterialTheme.colorScheme.error,
                        fontSize = 12.sp
                    )

                    TextButton(
                        onClick = {
                            if (ttsReady) {
                                speak("Olá! Sou o JARVIS. Sistema de voz funcionando.")
                            }
                        },
                        enabled = ttsReady && voiceEnabled
                    ) {
                        Text("Testar voz")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        GeminiClient.saveApiKey(context, apiKeyInput)
                        showSettings = false
                    }
                ) {
                    Text("Salvar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("Fechar")
                }
            }
        )
    }
}

@Composable
private fun ChatTopBar(
    onNewChat: () -> Unit,
    onSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onNewChat) {
            Icon(Icons.Default.Add, contentDescription = "Nova conversa")
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Jarvis",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "Assistente pessoal",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }

        IconButton(onClick = onSettings) {
            Icon(Icons.Default.Settings, contentDescription = "Configurações")
        }
    }
}

@Composable
private fun ChatBubble(message: JarvisMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement =
            if (message.fromJarvis) Arrangement.Start else Arrangement.End
    ) {
        if (message.isLoading) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Box(
                    modifier = Modifier.padding(
                        horizontal = 16.dp,
                        vertical = 12.dp
                    )
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                }
            }
        } else {
            Surface(
                modifier = Modifier.widthIn(max = 300.dp),
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (message.fromJarvis) 5.dp else 18.dp,
                    bottomEnd = if (message.fromJarvis) 18.dp else 5.dp
                ),
                color = if (message.fromJarvis)
                    MaterialTheme.colorScheme.surfaceVariant
                else
                    MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = message.text,
                    modifier = Modifier.padding(
                        horizontal = 14.dp,
                        vertical = 11.dp
                    ),
                    color = if (message.fromJarvis)
                        MaterialTheme.colorScheme.onSurfaceVariant
                    else
                        MaterialTheme.colorScheme.onPrimary
                )
            }
        }
    }
}

@Composable
private fun ChatComposer(
    input: String,
    isThinking: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onMic: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = 8.dp,
                    bottom = 12.dp
                ),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Pergunte ao Jarvis") },
                shape = RoundedCornerShape(24.dp),
                minLines = 1,
                maxLines = 5
            )

            Spacer(modifier = Modifier.width(6.dp))

            IconButton(
                onClick = onMic,
                modifier = Modifier
                    .size(48.dp)
                    .background(Color(0xFF17263A), CircleShape)
            ) {
                Icon(
                    Icons.Default.Mic,
                    contentDescription = "Falar",
                    tint = Color.White
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            IconButton(
                onClick = onSend,
                enabled = input.isNotBlank() && !isThinking,
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        if (input.isNotBlank() && !isThinking)
                            MaterialTheme.colorScheme.primary
                        else
                            Color(0x332E3A4D),
                        CircleShape
                    )
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Enviar",
                    tint = if (input.isNotBlank() && !isThinking)
                        MaterialTheme.colorScheme.onPrimary
                    else
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                )
            }
        }
    }
}
