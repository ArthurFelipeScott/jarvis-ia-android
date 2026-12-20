# Jarvis IA

Prototype Android assistant built with Kotlin and Jetpack Compose.

## Features

- Android speech-to-text commands
- Prepare WhatsApp messages for review before opening the app
- Search for a song and start Spotify playback after account authorization
- Get today's weather forecast in the chat
- Ask Gemini general questions in the chat
- Open Instagram
- Text fallback for commands
- Play Store fallback when an app is not installed

## Build and download

GitHub Actions builds a debug APK on pushes to `main` and on manual runs. To download it, open the repository's **Actions**, select a successful **Build Android APK** run, and download the `jarvis-ia-debug-apk` artifact. Extract the downloaded ZIP and install `app-debug.apk` on an Android device.

The build requires Android SDK 35 and JDK 17. On the phone, allow installation from the browser or file manager when Android asks.

The chat uses the Gemini API. Add a Google AI Studio API key in the app settings; the key is encrypted on-device and is not included in the repository or APK.

Example commands:

- "Abrir WhatsApp"
- "Responder no WhatsApp Estou chegando"
- "Tocar música chamada Baby Shark"
- "Conectar Spotify"
- "Abrir Instagram"

For WhatsApp, confirm the draft in Jarvis, choose a conversation in WhatsApp, then tap **Send** yourself. Jarvis does not send messages silently.

Ask "previsão do tempo em Lisboa" to get current conditions and today's high, low, and rain chance without opening another app. General questions and "pesquisar..." requests are answered in the chat by Gemini; they require a Gemini API key in Settings and are not live web searches.

## Spotify playback

To authorize Spotify, ask Jarvis to play a song or say **Conectar Spotify**. Register this exact redirect URI in the Spotify Developer Dashboard:

```text
jarvisia://callback
```

The app uses Spotify Authorization Code with PKCE; it does not need a Client Secret. Playback through Spotify's Web API requires Premium and an available Spotify playback device. If no device appears, open Spotify on the phone and start playback once, then try the song command again.
