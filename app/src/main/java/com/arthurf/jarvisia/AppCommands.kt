package com.arthurf.jarvisia

import android.content.Context
import android.content.Intent
import android.net.Uri

fun detectAppCommand(rawCommand: String): String? {
    val command = rawCommand.lowercase(java.util.Locale("pt", "BR"))
    return when {
        "whatsapp" in command -> "whatsapp"
        "instagram" in command -> "instagram"
        "spotify" in command && extractTrackName(rawCommand) == null -> "spotify"
        else -> null
    }
}

fun executeAppCommand(context: Context, command: String): String =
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
