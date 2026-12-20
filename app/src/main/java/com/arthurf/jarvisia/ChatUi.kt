package com.arthurf.jarvisia

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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

@Composable
fun JarvisChatScreen(
    authCallbackUri: Uri?,
    onAuthCallbackConsumed: () -> Unit,
    onMicPermissionGranted: () -> Intent,
    onConnectSpotify: (String?) -> Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val messages = remember {
        mutableStateListOf(
            JarvisMessage(
                "J.A.R.V.I.S. operacional. Sistemas disponíveis para assistência.",
                true
            )
        )
    }
    var input by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf(GeminiClient.getApiKey(context)) }
    var showSettings by remember { mutableStateOf(false) }
    var isThinking by remember { mutableStateOf(false) }
    var pendingWhatsAppMessage by remember { mutableStateOf<String?>(null) }
    var voiceResponse by remember { mutableStateOf(false) }
    var speechEngineReady by remember { mutableStateOf(false) }
    var speechEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    var handleVoiceCommand: (String) -> Unit = {}

    DisposableEffect(context) {
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                speechEngineReady = true
            }
        }
        speechEngine = engine
        engine.language = java.util.Locale("pt", "BR")
        onDispose {
            speechEngine?.stop()
            speechEngine?.shutdown()
        }
    }

    fun speak(text: String) {
        if (voiceResponse && speechEngineReady) {
            speechEngine?.speak(
                text,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "jarvis_response"
            )
        }
    }

    fun playTrack(trackName: String) {
        messages.add(JarvisMessage("Procurando “$trackName” e iniciando a reprodução no Spotify…", true))
        scope.launch {
            try {
                val reply = withContext(Dispatchers.IO) {
                    SpotifyAuth.playTrack(context, trackName)
                }
                messages.add(JarvisMessage(reply, true))
                speak(reply)
            } catch (error: Exception) {
                val reply = error.message ?: "Não foi possível iniciar a reprodução no Spotify."
                messages.add(
                    JarvisMessage(
                        reply,
                        true
                    )
                )
                speak(reply)
            }
        }
    }

    fun requestTrack(trackName: String) {
        if (SpotifyAuth.isConnected(context)) {
            playTrack(trackName)
        } else if (onConnectSpotify(trackName)) {
            messages.add(
                JarvisMessage(
                    "Autorize o Jarvis no Spotify no navegador. Depois da autorização, vou iniciar “$trackName”.",
                    true
                )
            )
        } else {
            messages.add(JarvisMessage("Não consegui abrir a autorização do Spotify.", true))
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            voiceResponse = true
            handleVoiceCommand(spoken)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            speechLauncher.launch(onMicPermissionGranted())
        }
    }

    fun startListening() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            speechLauncher.launch(onMicPermissionGranted())
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun searchPrompt(prompt: String): String {
        val query = prompt.replace(
            Regex("""(?i)^(?:pesquisar|buscar na web|google)\b(?:\s+(?:por|sobre))?\s*"""),
            ""
        ).trim()
        return "Responda diretamente no chat sobre: $query. " +
            "Se a resposta depender de informação atual que você não consegue verificar, avise com clareza."
    }

    fun send(text: String, fromVoice: Boolean = false) {
        val prompt = text.trim()
        if (prompt.isEmpty() || isThinking) return
        if (!fromVoice) voiceResponse = false

        val whatsappMessage = parseWhatsAppReply(prompt)
        val spotifyTrack = extractTrackName(prompt)
        val isSpotifyConnectionRequest =
            prompt.contains("conectar spotify", ignoreCase = true) ||
                prompt.contains("autorizar spotify", ignoreCase = true)
        val weatherQuestion = WeatherClient.isWeatherQuestion(prompt)
        val detectedCommand = detectAppCommand(prompt)
        val appCommand = if (
            whatsappMessage == null &&
            spotifyTrack == null &&
            !isSpotifyConnectionRequest &&
            !weatherQuestion
        ) detectedCommand else null
        messages.add(JarvisMessage(prompt, false))
        input = ""

        if (whatsappMessage != null) {
            pendingWhatsAppMessage = whatsappMessage
            val reply = "Revise a mensagem e confirme para abrir o WhatsApp. " +
                "Você ainda precisará escolher a conversa e tocar em Enviar."
            messages.add(JarvisMessage(reply, true))
            speak(reply)
            return
        }

        if (spotifyTrack != null) {
            requestTrack(spotifyTrack)
            return
        }

        if (isSpotifyConnectionRequest) {
            if (onConnectSpotify(null)) {
                val reply = "Abrindo a autorização segura do Spotify no navegador."
                messages.add(JarvisMessage(reply, true))
                speak(reply)
            } else {
                val reply = "Não consegui abrir a autorização do Spotify."
                messages.add(JarvisMessage(reply, true))
                speak(reply)
            }
            return
        }

        if (weatherQuestion) {
            val location = WeatherClient.locationFromQuestion(prompt)
            if (location.isBlank()) {
                val reply = "De qual cidade você quer saber a previsão?"
                messages.add(JarvisMessage(reply, true))
                speak(reply)
                return
            }
            isThinking = true
            val loadingIndex = messages.size
            messages.add(JarvisMessage("", true, true))
            scope.launch {
                try {
                    val reply = withContext(Dispatchers.IO) {
                        WeatherClient.forecast(location)
                    }
                    if (loadingIndex < messages.size) messages[loadingIndex] =
                        JarvisMessage(reply, true)
                    speak(reply)
                } catch (error: Exception) {
                    val reply = error.message ?: "Não consegui buscar a previsão do tempo."
                    if (loadingIndex < messages.size) messages[loadingIndex] =
                        JarvisMessage(
                            reply,
                            true
                        )
                    speak(reply)
                } finally {
                    isThinking = false
                }
            }
            return
        }

        if (appCommand != null) {
            if (appCommand != "search") {
                val reply = executeAppCommand(context, appCommand, prompt)
                messages.add(JarvisMessage(reply, true))
                speak(reply)
                return
            }
        }

        if (!GeminiClient.hasApiKey(context)) {
            showSettings = true
            val reply = "Para responder como um assistente de IA, configure sua chave do Gemini."
            messages.add(JarvisMessage(reply, true))
            speak(reply)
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
                        messages.filter { !it.isLoading },
                        searchPrompt = if (appCommand == "search") searchPrompt(prompt) else null
                    )
                }
                if (loadingIndex < messages.size) messages[loadingIndex] =
                    JarvisMessage(reply, true)
                speak(reply)
            } catch (error: Exception) {
                val reply = error.message ?: "Não consegui gerar uma resposta agora."
                if (loadingIndex < messages.size) messages[loadingIndex] =
                    JarvisMessage(
                        reply,
                        true
                    )
                speak(reply)
            } finally {
                isThinking = false
            }
        }
    }

    handleVoiceCommand = { spoken -> send(spoken, true) }

    LaunchedEffect(authCallbackUri) {
        val callback = authCallbackUri ?: return@LaunchedEffect
        messages.add(JarvisMessage("Concluindo a conexão segura com o Spotify…", true))
        try {
            val result = withContext(Dispatchers.IO) {
                SpotifyAuth.handleCallback(context, callback)
            }
            messages.add(JarvisMessage("Spotify conectado.", true))
            result.pendingTrack?.let(::playTrack)
        } catch (error: Exception) {
            messages.add(
                JarvisMessage(
                    error.message ?: "Não foi possível concluir a conexão com o Spotify.",
                    true
                )
            )
        } finally {
            onAuthCallbackConsumed()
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
                    messages.clear()
                    messages.add(JarvisMessage("Nova conversa iniciada.", true))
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
            title = { Text("Configurar Gemini") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Cole uma chave gratuita do Google AI Studio. " +
                            "Ela fica armazenada apenas neste celular."
                    )
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Gemini API key") },
                        singleLine = true
                    )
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
                    Text("Cancelar")
                }
            }
        )
    }

    pendingWhatsAppMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { pendingWhatsAppMessage = null },
            title = { Text("Confirmar mensagem") },
            text = { Text(message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingWhatsAppMessage = null
                        messages.add(JarvisMessage(openWhatsAppDraft(context, message), true))
                    }
                ) {
                    Text("Abrir WhatsApp")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingWhatsAppMessage = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun ChatTopBar(onNewChat: () -> Unit, onSettings: () -> Unit) {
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
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp)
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
                color =
                    if (message.fromJarvis)
                        MaterialTheme.colorScheme.surfaceVariant
                    else
                        MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = message.text,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    color =
                        if (message.fromJarvis)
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
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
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
                Icon(Icons.Default.Mic, contentDescription = "Falar", tint = Color.White)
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
                    tint =
                        if (input.isNotBlank() && !isThinking)
                            MaterialTheme.colorScheme.onPrimary
                        else
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                )
            }
        }
    }
}
