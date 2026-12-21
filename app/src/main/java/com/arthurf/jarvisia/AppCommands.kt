package com.arthurf.jarvisia

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import org.json.JSONObject
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale


/** Executa somente as funções explicitamente declaradas ao Gemini. */
fun executeJarvisFunction(context: Context, name: String, args: JSONObject): String {
    return when (name) {
        "open_app" -> {
            val requested = args.optString("app_name").trim().lowercase(Locale("pt", "BR"))
            val app = when {
                "whatsapp" in requested -> "com.whatsapp" to "WhatsApp"
                "instagram" in requested -> "com.instagram.android" to "Instagram"
                "spotify" in requested -> "com.spotify.music" to "Spotify"
                "youtube" in requested -> "com.google.android.youtube" to "YouTube"
                "chrome" in requested || "navegador" in requested -> "com.android.chrome" to "Chrome"
                "configurações" in requested || "configuracoes" in requested || "ajustes" in requested -> "android.settings.SETTINGS" to "Configurações"
                else -> return "Ainda não tenho permissão/configuração para abrir esse aplicativo."
            }
            if (app.first == "android.settings.SETTINGS") {
                context.startActivity(Intent(app.first).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Configurações abertas."
            } else if (launchPackage(context, app.first)) {
                "${app.second} aberto."
            } else {
                "${app.second} não está instalado neste aparelho."
            }
        }
        "get_battery_status" -> {
            val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val status = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            "Bateria: ${if (level >= 0) "$level%" else "nível indisponível"}. ${if (charging) "Carregando." else "Não está carregando."}"
        }
        "get_device_info" -> "Aparelho: ${Build.MANUFACTURER} ${Build.MODEL}. Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})."
        "create_alarm" -> {
            val hour = args.optInt("hour", -1)
            val minute = args.optInt("minute", -1)
            if (hour !in 0..23 || minute !in 0..59) return "Horário inválido. Informe hora de 0 a 23 e minuto de 0 a 59."
            val label = args.optString("label").ifBlank { "Jarvis" }
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
            context.startActivity(intent)
            "Despertador aberto para ${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}. Confirme e salve o alarme no aplicativo de relógio."
        }
        "search_web" -> {
            val query = args.optString("query").trim()
            if (query.isBlank()) return "Diga o que devo pesquisar."
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            "Pesquisa aberta no navegador: $query"
        }
        "save_memory" -> {
            val memory = args.optString("text").trim()
            if (memory.isBlank()) return "Não recebi o que devo memorizar."
            val prefs = context.getSharedPreferences("jarvis_memory", Context.MODE_PRIVATE)
            val memories = prefs.getStringSet("items", emptySet())?.toMutableSet() ?: mutableSetOf()
            memories.add(memory)
            prefs.edit().putStringSet("items", memories).apply()
            "Informação salva neste aparelho: $memory"
        }
        "read_memory" -> readMemory(context)
        "create_spotify_playlist" -> {
            val playlistName = args.optString("name").trim().ifBlank { "Playlist do Jarvis" }
            val array = args.optJSONArray("songs")
            val songs = if (array == null) emptyList<String>()
            else (0 until array.length()).map { array.optString(it) }
            if (songs.none { it.isNotBlank() }) return "Diga quais músicas ou o estilo da playlist."
            if (!SpotifyAuth.isConnected(context)) {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, SpotifyAuth.authorizationUri(context))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return "Abri a autorização do Spotify (agora com permissão de playlists). Autorize e peça a playlist de novo."
            }
            SpotifyAuth.createPlaylist(context, playlistName, songs)
        }
        else -> "Função não reconhecida pelo aplicativo."
    }
}

fun detectAppCommand(rawCommand: String): String? {
    val command = rawCommand.lowercase(java.util.Locale("pt", "BR"))
    return when {
        "whatsapp" in command -> "whatsapp"
        "instagram" in command -> "instagram"
        "spotify" in command && extractTrackName(rawCommand) == null -> "spotify"
        command.startsWith("alarme") || command.startsWith("despertar") -> "alarm"
        command.startsWith("lembrar") || command.startsWith("lembrete") -> "reminder"
        command.startsWith("agendar") || command.startsWith("agenda") || command.contains("compromisso") -> "calendar"
        command.startsWith("pesquisar") || command.startsWith("buscar na web") || command.startsWith("google ") -> "search"
        command.startsWith("clima") || command.startsWith("tempo") || command.startsWith("previsão") || command.startsWith("previsao") -> "weather"
        command.startsWith("compartilhar") || command.startsWith("enviar por") -> "share"
        command.startsWith("memorizar") || command.startsWith("lembrar que") ||
            command.startsWith("lembre que") -> "memory_save"
        command.startsWith("o que você lembra") || command.startsWith("o que voce lembra") ||
            command.contains("minha memória") -> "memory_read"
        else -> null
    }
}

fun executeAppCommand(context: Context, command: String, rawCommand: String = ""): String =
    when (command) {
        "whatsapp" -> {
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
        "instagram" -> {
            val packageName = "com.instagram.android"
            if (launchPackage(context, packageName)) "Abrindo o Instagram."
            else {
                openStore(context, packageName)
                "O Instagram não está instalado."
            }
        }
        "spotify" -> {
            if (launchPackage(context, "com.spotify.music")) "Abrindo o Spotify."
            else {
                openStore(context, "com.spotify.music")
                "O Spotify não está instalado."
            }
        }
        "alarm" -> openAlarm(context, rawCommand)
        "reminder" -> openReminder(context, rawCommand)
        "calendar" -> openCalendar(context, rawCommand)
        "search" -> openWebSearch(context, rawCommand)
        "weather" -> openWeather(context, rawCommand)
        "share" -> openShare(context, rawCommand)
        "memory_save" -> saveMemory(context, rawCommand)
        "memory_read" -> readMemory(context)
        else -> "Comando não reconhecido."
    }

fun launchSpotifyTrack(context: Context, trackName: String) {
    val packageName = "com.spotify.music"
    val uri = "spotify:search:${Uri.encode(trackName)}"
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        val fallback = context.packageManager.getLaunchIntentForPackage(packageName)
        if (fallback != null) {
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(fallback)
        } else {
            openStore(context, packageName)
        }
    }
}

fun openAlarm(context: Context, rawCommand: String): String {
        val normalized = rawCommand.lowercase(Locale("pt", "BR"))
        val exactTime = Regex("""(?:às|as)?\s*(\d{1,2})(?:[:h])(\d{2})""").find(normalized)
        val hourOnly = Regex("""(?:às|as)?\s*(\d{1,2})\s*(?:horas?|h)\b""").find(normalized)
        val hour = exactTime?.groupValues?.get(1)?.toIntOrNull()
            ?: hourOnly?.groupValues?.get(1)?.toIntOrNull()
        val minute = exactTime?.groupValues?.get(2)?.toIntOrNull() ?: 0
        val label = rawCommand
            .replace(Regex("""(?i)^(alarme|despertar)(?:-me)?(?:\s+para)?\s*"""), "")
            .replace(Regex("""(?i)\b(?:às|as)\s+\d{1,2}(?::|h)\d{0,2}"""), "")
            .trim()
            .ifBlank { "Jarvis" }

        if (hour == null || hour !in 0..23 || minute !in 0..59) {
            context.startActivity(
                Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return "Abrindo seus alarmes. Diga o horário, por exemplo: alarme às 07:30."
        }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
        }
        context.startActivity(intent)
        return "Abrindo o despertador para ${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}."
    }

fun openReminder(context: Context, rawCommand: String): String {
        val text = rawCommand
            .replace(Regex("""(?i)^(?:lembrar(?:-me)?|lembrete)\b(?:\s+(?:de|para|que))?\s*"""), "")
            .trim()
            .ifBlank { "Novo lembrete" }
        saveMemory(context, "memorizar $text")
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = Uri.parse("content://com.android.calendar/events")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(CalendarContract.Events.TITLE, text)
        }
        return try {
            context.startActivity(intent)
            "Abri o calendário para criar o lembrete “$text”."
        } catch (_: Exception) {
            "Não consegui abrir o calendário para “$text”."
        }
    }

fun openCalendar(context: Context, rawCommand: String): String {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("content://com.android.calendar/time/${System.currentTimeMillis()}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            "Abrindo o calendário."
        } catch (_: Exception) {
            "Não encontrei um aplicativo de calendário instalado."
        }
    }

fun openWebSearch(context: Context, rawCommand: String): String {
        val query = rawCommand
            .replace(Regex("""(?i)^(?:pesquisar|buscar na web|google)\b(?:\s+(?:por|sobre))?\s*"""), "")
            .trim()
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return if (query.isBlank()) "Abrindo a pesquisa na web."
        else "Pesquisando “$query” na web."
    }

fun openWeather(context: Context, rawCommand: String): String {
        val location = rawCommand
            .replace(Regex("""(?i)^(?:clima|tempo|previsão|previsao)\b(?:\s+(?:em|de|para))?\s*"""), "")
            .trim()
        val query = if (location.isBlank()) "previsão do tempo" else "previsão do tempo em $location"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Abrindo a previsão do tempo."
    }

fun openShare(context: Context, rawCommand: String): String {
        val text = rawCommand
            .replace(Regex("""(?i)^(?:compartilhar|enviar por)\b(?:\s+(?:isto|isso|a mensagem)\s*)?"""), "")
            .trim()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar com"))
        return "Abrindo as opções de compartilhamento."
    }

fun saveMemory(context: Context, rawCommand: String): String {
        val memory = rawCommand
            .replace(Regex("""(?i)^(?:memorizar|lembrar que|lembre que)\b(?:\s+(?:que|de))?\s*"""), "")
            .trim()
        if (memory.isBlank()) return "Diga o que você quer que eu memorize."
        val prefs = context.getSharedPreferences("jarvis_memory", Context.MODE_PRIVATE)
        val memories = prefs.getStringSet("items", emptySet())?.toMutableSet() ?: mutableSetOf()
        memories.add(memory)
        prefs.edit().putStringSet("items", memories).apply()
        return "Anotei: $memory"
    }

fun readMemory(context: Context): String {
        val memories = context.getSharedPreferences("jarvis_memory", Context.MODE_PRIVATE)
            .getStringSet("items", emptySet())
            .orEmpty()
            .toList()
        return if (memories.isEmpty()) "Ainda não tenho nenhuma informação memorizada."
        else "Eu lembro de:\n• " + memories.sorted().joinToString("\n• ")
    }
