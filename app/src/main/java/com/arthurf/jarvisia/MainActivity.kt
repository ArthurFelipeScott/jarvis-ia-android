package com.arthurf.jarvisia

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.compose.runtime.mutableStateOf
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val authCallback = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authCallback.value = intent.data?.takeIf { it.scheme == "jarvisia" }
        setContent {
            JarvisTheme {
                JarvisChatScreen(
                    authCallbackUri = authCallback.value,
                    onAuthCallbackConsumed = { authCallback.value = null },
                    onMicPermissionGranted = {
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "O que devo fazer?")
                        }
                    },
                    onConnectSpotify = { pendingTrack ->
                        try {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                SpotifyAuth.authorizationUri(this, pendingTrack)
                            )
                            startActivity(intent)
                            true
                        } catch (_: ActivityNotFoundException) {
                            false
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        authCallback.value = intent.data?.takeIf { it.scheme == "jarvisia" }
    }
}

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = Color(0xFF00D9FF),
            background = Color(0xFF07111F),
            surface = Color(0xFF101C2C),
            onPrimary = Color(0xFF07111F),
            onBackground = Color.White,
            onSurface = Color.White
        ),
        content = content
    )
}

data class JarvisMessage(
    val text: String,
    val fromJarvis: Boolean,
    val isLoading: Boolean = false
)

@Composable
fun JarvisScreen(
    authCallbackUri: Uri?,
    onAuthCallbackConsumed: () -> Unit,
    onMicPermissionGranted: () -> Intent,
    onConnectSpotify: (String?) -> Boolean
) {
    val context = LocalContext.current
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    val messages = remember { mutableStateListOf(
        JarvisMessage(
            "Olá! Posso abrir apps, buscar músicas no Spotify ou preparar uma resposta. " +
                "Ex.: “tocar Baby” ou “responder no WhatsApp Estou chegando”.",
            true
        )
    ) }
    var input by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var pendingWhatsAppMessage by remember { mutableStateOf<String?>(null) }

    fun playTrack(trackName: String) {
        messages.add(JarvisMessage("Procurando “$trackName” e iniciando a reprodução no Spotify…", true))
        coroutineScope.launch {
            try {
                val reply = withContext(Dispatchers.IO) {
                    SpotifyAuth.playTrack(context, trackName)
                }
                messages.add(JarvisMessage(reply, true))
            } catch (error: Exception) {
                messages.add(
                    JarvisMessage(
                        error.message ?: "Não foi possível iniciar a reprodução no Spotify.",
                        true
                    )
                )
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
            messages.add(JarvisMessage("Não consegui abrir o navegador para conectar ao Spotify.", true))
        }
    }

    fun handleCommand(command: String) {
        messages.add(JarvisMessage(command, false))
        val replyText = parseWhatsAppReply(command)
        val trackName = extractTrackName(command)
        if (replyText != null) {
            pendingWhatsAppMessage = replyText
            messages.add(JarvisMessage("Preparei uma resposta. Revise e confirme antes de abrir o WhatsApp.", true))
        } else if (trackName != null) {
            requestTrack(trackName)
        } else if (command.contains("conectar spotify", ignoreCase = true) ||
            command.contains("autorizar spotify", ignoreCase = true)
        ) {
            if (onConnectSpotify(null)) {
                messages.add(JarvisMessage("Abrindo a autorização segura do Spotify no navegador.", true))
            } else {
                messages.add(JarvisMessage("Não consegui abrir o navegador para conectar ao Spotify.", true))
            }
        } else {
            messages.add(JarvisMessage(executeCommand(context, command), true))
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        listening = false
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            handleCommand(spoken)
        } else {
            messages.add(JarvisMessage("Não consegui ouvir isso. Tente novamente.", true))
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            listening = true
            speechLauncher.launch(onMicPermissionGranted())
        }
    }

    fun startListening() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            listening = true
            speechLauncher.launch(onMicPermissionGranted())
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun send(text: String) {
        val command = text.trim()
        if (command.isEmpty()) return
        handleCommand(command)
        input = ""
    }

    LaunchedEffect(Unit) {
        if (authCallbackUri == null) startListening()
    }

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

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(
                text = "JARVIS",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages) { message ->
                    MessageBubble(message)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickAction("WhatsApp", Icons.Default.Send) { send("abrir whatsapp") }
                QuickAction("Spotify", Icons.Default.MusicNote) { send("abrir spotify") }
                QuickAction("Instagram", Icons.Default.Share) { send("abrir instagram") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                QuickAction("Conectar Spotify", Icons.Default.MusicNote) {
                    if (onConnectSpotify(null)) {
                        messages.add(JarvisMessage("Abrindo a autorização segura do Spotify no navegador.", true))
                    } else {
                        messages.add(JarvisMessage("Não consegui abrir o navegador para conectar ao Spotify.", true))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Ex: tocar música") },
                    shape = RoundedCornerShape(24.dp),
                    singleLine = true
                )
                IconButton(
                    onClick = ::startListening,
                    modifier = Modifier.padding(start = 8.dp).size(56.dp).background(
                        if (listening) Color(0xFFFF4D6D) else MaterialTheme.colorScheme.primary,
                        CircleShape
                    )
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Falar", tint = Color(0xFF07111F))
                }
                IconButton(onClick = { send(input) }, modifier = Modifier.padding(start = 4.dp)) {
                    Icon(Icons.Default.Send, contentDescription = "Enviar")
                }
            }

            pendingWhatsAppMessage?.let { message ->
                AlertDialog(
                    onDismissRequest = { pendingWhatsAppMessage = null },
                    title = { Text("Confirmar resposta") },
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
    }
}

@Composable
fun MessageBubble(message: JarvisMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromJarvis) Arrangement.Start else Arrangement.End
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.fromJarvis) 4.dp else 18.dp,
                bottomEnd = if (message.fromJarvis) 18.dp else 4.dp
            ),
            color = if (message.fromJarvis) Color(0xFF101C2C) else Color(0xFF00D9FF),
            modifier = Modifier.fillMaxWidth(0.82f)
        ) {
            Text(
                text = message.text,
                color = if (message.fromJarvis) Color.White else Color(0xFF07111F),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
fun QuickAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
    )
}

fun executeCommand(context: android.content.Context, rawCommand: String): String {
    val command = rawCommand.lowercase(Locale("pt", "BR"))
        .replace(Regex("[^a-z0-9áàãâéêíóôõúç ]"), "")
        .trim()

    return when {
        command.startsWith("tocar ") || command.startsWith("reproduzir ") ||
            command.startsWith("buscar música") || command.startsWith("buscar musica") ||
            command.contains("spotify") -> {
            val query = extractAfter(command, listOf("tocar", "reproduzir", "buscar"))
            val packageName = "com.spotify.music"
            val launched = if (query.isNotBlank()) {
                launchUri(context, "spotify:search:${Uri.encode(query)}")
            } else {
                launchPackage(context, packageName)
            }
            if (launched) {
                if (query.isNotBlank()) "Buscando \"$query\" no Spotify. Escolha a faixa no app para começar a tocar."
                else "Abrindo o Spotify."
            } else {
                openStore(context, packageName)
                "O Spotify não está instalado."
            }
        }
        command.contains("whatsapp") -> {
            val packageName = "com.whatsapp"
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                "Abrindo o WhatsApp."
            } else {
                openStore(context, packageName)
                "O WhatsApp não está instalado."
            }
        }
        command.contains("instagram") -> {
            val packageName = "com.instagram.android"
            if (launchPackage(context, packageName)) "Abrindo o Instagram."
            else {
                openStore(context, packageName)
                "O Instagram não está instalado."
            }
        }
        else -> "Comando não reconhecido. Tente: abrir WhatsApp, tocar música no Spotify ou abrir Instagram."
    }
}

fun extractTrackName(rawCommand: String): String? {
    val command = rawCommand.trim()
    val normalized = command.lowercase(Locale("pt", "BR"))
    val prefixes = listOf(
        "quero tocar ",
        "quero reproduzir ",
        "reproduza ",
        "reproduzir ",
        "toque ",
        "toca ",
        "tocar ",
        "buscar música ",
        "buscar musica ",
        "buscar ",
        "procure ",
        "pesquise "
    )
    val prefix = prefixes.firstOrNull(normalized::startsWith) ?: return null
    val query = command.substring(prefix.length)
        .replace(
            Regex("^(?:(?:a|uma)\\s+)?(?:música|musica|canção|cancao)\\s+", RegexOption.IGNORE_CASE),
            ""
        )
        .replace(Regex("^chamada\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+(?:no|na) spotify$", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^(?:no|na) spotify$", RegexOption.IGNORE_CASE), "")
        .trim()
    return query.takeIf(String::isNotBlank)
}

fun extractAfter(command: String, prefixes: List<String>): String {
    for (prefix in prefixes) {
        val index = command.indexOf(prefix)
        if (index >= 0) {
            val remainder = command.substring(index + prefix.length)
                .replace(
                    Regex("^\\s*(uma música|uma musica|a música|a musica|a canção|música|musica|canção|no spotify|na spotify)?\\s*"),
                    ""
                )
                .replace(Regex("^(no|na) spotify\\s*"), "")
                .replace(Regex("\\s+(no|na) spotify\\s*$"), "")
                .trim()
            if (remainder.isNotEmpty()) return remainder
        }
    }
    return ""
}

fun parseWhatsAppReply(rawCommand: String): String? {
    val command = rawCommand.trim()
    val match = Regex(
        "^(?:responder|responda|envie|enviar|mande|mandar)\\s+(?:uma mensagem\\s+)?(?:no whatsapp|pelo whatsapp|para o whatsapp|para whatsapp)\\s+(.+)$",
        RegexOption.IGNORE_CASE
    ).find(command) ?: return null
    return match.groupValues[1].trim().takeIf(String::isNotEmpty)
}

fun openWhatsAppDraft(context: android.content.Context, message: String): String {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, message)
        setPackage("com.whatsapp")
    }
    return try {
        context.startActivity(intent)
        "Rascunho aberto no WhatsApp. Escolha a conversa e toque em Enviar para mandar a mensagem."
    } catch (_: android.content.ActivityNotFoundException) {
        "Não encontrei o WhatsApp instalado. Instale o aplicativo e tente novamente."
    }
}

fun launchPackage(context: android.content.Context, packageName: String): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    return true
}

fun launchUri(context: android.content.Context, uri: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}

fun openStore(context: android.content.Context, packageName: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
