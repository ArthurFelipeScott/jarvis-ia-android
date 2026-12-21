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


## Jarvis 2.0 — Function Calling

Esta versão adiciona Function Calling na integração Gemini. O modelo pode solicitar ao aplicativo as funções locais declaradas: abrir alguns aplicativos conhecidos, consultar bateria, consultar modelo/versão do Android, abrir o despertador com um horário, abrir uma pesquisa no navegador e salvar/ler informações que o usuário pediu explicitamente para memorizar.

As ações são executadas pelo código Android, não diretamente pela IA. O despertador ainda precisa ser confirmado/salvo no aplicativo Relógio; pesquisas são abertas no navegador. O acesso é limitado às funções implementadas no projeto.

**Segurança da chave:** a chave continua armazenada localmente com Android Keystore, mas uma chave de API embutida/armazenada no próprio APK pode ser extraída por alguém com acesso ao aplicativo. Para distribuir o app a outras pessoas, use um backend/proxy seguro e restrinja a chave no Google AI Studio/Cloud.

**Build:** a compilação não foi verificada neste ambiente porque o Gradle Wrapper precisou baixar o Gradle 8.7 e o ambiente estava sem acesso à internet.

## Playlists no Spotify (v2.1)

Peça por voz ou texto, por exemplo: "Cria uma playlist de rock dos anos 90" ou "Faz uma playlist chamada Treino com músicas animadas". O Jarvis escolhe as músicas, cria uma playlist **privada** na sua conta e devolve o link.

Na primeira vez após atualizar, o app pede para autorizar o Spotify de novo (nova permissão de playlists). O redirect continua `jarvisia://callback`.
