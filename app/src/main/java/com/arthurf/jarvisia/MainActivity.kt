package com.arthurf.jarvisia

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            JarvisTheme {
                JarvisScreen(
                    onMicPermissionGranted = {
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "O que devo fazer?")
                        }
                    }
                )
            }
        }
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

data class JarvisMessage(val text: String, val fromJarvis: Boolean)

@Composable
fun JarvisScreen(onMicPermissionGranted: () -> Intent) {
    val context = LocalContext.current
    val messages = remember { mutableStateListOf(
        JarvisMessage("Olá! Posso abrir WhatsApp, buscar no Spotify ou abrir o Instagram.", true)
    ) }
    var input by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        listening = false
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            messages.add(JarvisMessage(spoken, false))
            val reply = executeCommand(context, spoken)
            messages.add(JarvisMessage(reply, true))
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
        messages.add(JarvisMessage(command, false))
        messages.add(JarvisMessage(executeCommand(context, command), true))
        input = ""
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
        command.contains("spotify") -> {
            val query = extractAfter(command, listOf("tocar", "reproduzir", "buscar"))
            val packageName = "com.spotify.music"
            val launched = if (query.isNotBlank()) {
                launchUri(context, "spotify:search:${Uri.encode(query)}")
            } else {
                launchPackage(context, packageName)
            }
            if (launched) {
                if (query.isNotBlank()) "Buscando \"$query\" no Spotify." else "Abrindo o Spotify."
            } else {
                openStore(context, packageName)
                "O Spotify não está instalado."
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

fun extractAfter(command: String, prefixes: List<String>): String {
    for (prefix in prefixes) {
        val index = command.indexOf(prefix)
        if (index >= 0) {
            val remainder = command.substring(index + prefix.length)
                .replace(Regex("^\\s*(a música|a canção|música|canção|no spotify|na spotify)?\\s*"), "")
                .trim()
            if (remainder.isNotEmpty()) return remainder
        }
    }
    return ""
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
