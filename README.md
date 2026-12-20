# Jarvis IA

Prototype Android assistant built with Kotlin and Jetpack Compose.

## Features

- Android speech-to-text commands
- Open WhatsApp
- Search for a song and start Spotify playback
- Open Instagram
- Text fallback for commands
- Play Store fallback when an app is not installed

## Build and download

GitHub Actions builds a debug APK on pushes to `main` and on manual runs. To download it, open the repository's **Actions**, select a successful **Build Android APK** run, and download the `jarvis-ia-debug-apk` artifact. Extract the downloaded ZIP and install `app-debug.apk` on an Android device.

The build requires Android SDK 35 and JDK 17. On the phone, allow installation from the browser or file manager when Android asks.

The chat uses the Gemini API. Add a Google AI Studio API key in the app settings; the key is encrypted on-device and is not included in the repository or APK.

Example commands:

- "Abrir WhatsApp"
- "Abrir Spotify"
- "Tocar música no Spotify"
- "Abrir Instagram"

## Spotify playback

The app starts speech recognition when opened. To authorize Spotify, tap **Conectar Spotify** or ask Jarvis to play a song. Register this exact redirect URI in the Spotify Developer Dashboard:

```text
jarvisia://callback
```

The app uses Spotify Authorization Code with PKCE; it does not need a Client Secret. Playback through Spotify's Web API requires Premium and an available Spotify playback device. If no device appears, open Spotify on the phone and start playback once, then try the song command again.
