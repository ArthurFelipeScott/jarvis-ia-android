# Jarvis IA

Prototype Android assistant built with Kotlin and Jetpack Compose.

## Features

- Android speech-to-text commands
- Open WhatsApp
- Open Spotify or search for a song
- Open Instagram
- Text fallback for commands
- Play Store fallback when an app is not installed

## Build and download

GitHub Actions builds a debug APK on pushes to `main` and on manual runs. To download it, open the repository's **Actions**, select a successful **Build Android APK** run, and download the `jarvis-ia-debug-apk` artifact. Extract the downloaded ZIP and install `app-debug.apk` on an Android device.

The build requires Android SDK 35 and JDK 17. On the phone, allow installation from the browser or file manager when Android asks.

Example commands:

- "Abrir WhatsApp"
- "Abrir Spotify"
- "Tocar música no Spotify"
- "Abrir Instagram"
