package com.arthurf.jarvisia

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SpotifyAuth {
    const val CLIENT_ID = "94e3d5a21e1d4b83b44cc325acb119d9"
    const val REDIRECT_URI = "jarvisia://callback"

    private const val PREFS = "jarvis_spotify"
    private const val KEY_ALIAS = "jarvis_spotify_tokens"
    private const val AUTH_ENDPOINT = "https://accounts.spotify.com/authorize"
    private const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"
    private const val API_ENDPOINT = "https://api.spotify.com/v1"
    private const val SCOPE = "user-read-playback-state user-modify-playback-state playlist-modify-private playlist-modify-public"
    private const val SCOPE_VERSION = 2

    data class CallbackResult(val pendingTrack: String?)

    fun authorizationUri(context: Context, pendingTrack: String? = null): Uri {
        val verifier = randomUrlSafe(64)
        val state = randomUrlSafe(32)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        preferences(context).edit()
            .putString("verifier", verifier)
            .putString("state", state)
            .putString("pending_track", pendingTrack)
            .apply()

        return Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", SCOPE)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .build()
    }

    fun handleCallback(context: Context, uri: Uri): CallbackResult {
        require(uri.scheme == "jarvisia" && uri.host == "callback") {
            "O redirecionamento do Spotify não corresponde a jarvisia://callback."
        }
        uri.getQueryParameter("error")?.let {
            throw IllegalStateException("A autorização do Spotify foi recusada: $it")
        }

        val prefs = preferences(context)
        val expectedState = prefs.getString("state", null)
            ?: throw IllegalStateException("A sessão de autorização expirou. Tente conectar novamente.")
        val receivedState = uri.getQueryParameter("state")
            ?: throw IllegalStateException("O Spotify não retornou o estado de autorização.")
        require(MessageDigest.isEqual(expectedState.toByteArray(), receivedState.toByteArray())) {
            "O estado de autorização não corresponde. Por segurança, tente conectar novamente."
        }
        val code = uri.getQueryParameter("code")
            ?: throw IllegalStateException("O Spotify não retornou o código de autorização.")
        val verifier = prefs.getString("verifier", null)
            ?: throw IllegalStateException("O verificador PKCE foi perdido. Tente conectar novamente.")

        val token = postForm(
            TOKEN_ENDPOINT,
            mapOf(
                "client_id" to CLIENT_ID,
                "grant_type" to "authorization_code",
                "code" to code,
                "redirect_uri" to REDIRECT_URI,
                "code_verifier" to verifier
            )
        )
        saveTokenResponse(context, token, prefs.getString("refresh_token", null))
        prefs.edit().putInt("scope_version", SCOPE_VERSION).apply()
        val pendingTrack = prefs.getString("pending_track", null)
        prefs.edit()
            .remove("verifier")
            .remove("state")
            .remove("pending_track")
            .apply()
        return CallbackResult(pendingTrack)
    }

    // Sessões antigas (sem permissão de playlist) pedem uma nova autorização.
    fun isConnected(context: Context): Boolean {
        val prefs = preferences(context)
        return prefs.contains("refresh_token") && prefs.getInt("scope_version", 1) >= SCOPE_VERSION
    }

    fun createPlaylist(context: Context, name: String, songs: List<String>): String {
        val accessToken = validAccessToken(context)
        val uris = org.json.JSONArray()
        val seen = mutableSetOf<String>()
        val notFound = mutableListOf<String>()
        songs.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(50).forEach { query ->
            val search = requestJson(
                "$API_ENDPOINT/search?q=${urlEncode(query)}&type=track&limit=1",
                "GET",
                accessToken
            )
            val item = search.optJSONObject("tracks")?.optJSONArray("items")?.optJSONObject(0)
            val uri = item?.optString("uri").orEmpty()
            if (uri.isBlank()) notFound.add(query)
            else if (seen.add(uri)) uris.put(uri)
        }
        if (uris.length() == 0) {
            throw IllegalStateException("Não encontrei nenhuma dessas músicas no Spotify.")
        }

        val playlist = requestJson(
            "$API_ENDPOINT/me/playlists",
            "POST",
            accessToken,
            JSONObject()
                .put("name", name)
                .put("description", "Criada pelo Jarvis")
                .put("public", false)
                .toString()
        )
        val playlistId = playlist.optString("id")
        if (playlistId.isBlank()) throw IllegalStateException("O Spotify não criou a playlist.")
        val link = playlist.optJSONObject("external_urls")?.optString("spotify").orEmpty()

        val body = JSONObject().put("uris", uris).toString()
        try {
            requestJson("$API_ENDPOINT/playlists/$playlistId/items", "POST", accessToken, body)
        } catch (e: IllegalStateException) {
            // Compatibilidade com o endpoint antigo.
            requestJson("$API_ENDPOINT/playlists/$playlistId/tracks", "POST", accessToken, body)
        }

        return buildString {
            append("Playlist “$name” criada (privada) com ${uris.length()} músicas.")
            if (link.isNotBlank()) append(" Link: $link")
            if (notFound.isNotEmpty()) append(" Não encontrei: ${notFound.joinToString(", ")}.")
        }
    }

    fun playTrack(context: Context, trackName: String): String {
        val accessToken = validAccessToken(context)
        val searchUri = "$API_ENDPOINT/search?q=${urlEncode(trackName)}&type=track&limit=1"
        val search = requestJson(searchUri, "GET", accessToken)
        val tracks = search.optJSONObject("tracks")?.optJSONArray("items")
        if (tracks == null || tracks.length() == 0) {
            throw IllegalStateException("Não encontrei “$trackName” no Spotify.")
        }
        val track = tracks.getJSONObject(0)
        val trackUri = track.getString("uri")
        val title = track.optString("name", trackName)
        val artist = track.optJSONArray("artists")
            ?.optJSONObject(0)
            ?.optString("name")
            .orEmpty()

        val devices = requestJson("$API_ENDPOINT/me/player/devices", "GET", accessToken)
            .optJSONArray("devices")
        if (devices == null || devices.length() == 0) {
            throw IllegalStateException(
                "Abra o Spotify no celular e inicie a reprodução uma vez para disponibilizar um dispositivo."
            )
        }
        val activeDevice = (0 until devices.length())
            .map { devices.getJSONObject(it) }
            .firstOrNull { it.optBoolean("is_active") }
            ?: devices.getJSONObject(0)
        val deviceId = activeDevice.optString("id")
        val playUrl = if (deviceId.isBlank()) "$API_ENDPOINT/me/player/play"
        else "$API_ENDPOINT/me/player/play?device_id=${urlEncode(deviceId)}"
        requestJson(
            playUrl,
            "PUT",
            accessToken,
            JSONObject().put("uris", org.json.JSONArray().put(trackUri)).toString()
        )
        return "Tocando “$title”${if (artist.isBlank()) "" else " por $artist"}."
    }

    private fun validAccessToken(context: Context): String {
        val prefs = preferences(context)
        val expiresAt = prefs.getLong("expires_at", 0L)
        if (expiresAt > System.currentTimeMillis() + 60_000L) {
            return decrypt(prefs.getString("access_token", null)
                ?: throw IllegalStateException("Token ausente. Conecte o Spotify novamente."))
        }

        val refreshToken = prefs.getString("refresh_token", null)
            ?: throw IllegalStateException("Conecte sua conta Spotify antes de pedir uma música.")
        val response = postForm(
            TOKEN_ENDPOINT,
            mapOf(
                "client_id" to CLIENT_ID,
                "grant_type" to "refresh_token",
                "refresh_token" to decrypt(refreshToken)
            )
        )
        saveTokenResponse(context, response, decrypt(refreshToken))
        return decrypt(preferences(context).getString("access_token", null)
            ?: throw IllegalStateException("O Spotify não retornou um token de acesso."))
    }

    private fun saveTokenResponse(context: Context, token: JSONObject, fallbackRefreshToken: String?) {
        val accessToken = token.optString("access_token")
        require(accessToken.isNotBlank()) { "O Spotify não retornou um token de acesso." }
        val refreshToken = token.optString("refresh_token").takeIf(String::isNotBlank)
            ?: fallbackRefreshToken
            ?: throw IllegalStateException("O Spotify não retornou um token de renovação.")
        val expiresIn = token.optLong("expires_in", 3600L)
        preferences(context).edit()
            .putString("access_token", encrypt(accessToken))
            .putString("refresh_token", encrypt(refreshToken))
            .putLong("expires_at", System.currentTimeMillis() + expiresIn * 1000L)
            .apply()
    }

    private fun postForm(endpoint: String, parameters: Map<String, String>): JSONObject {
        val body = parameters.entries.joinToString("&") { (key, value) ->
            "${urlEncode(key)}=${urlEncode(value)}"
        }
        return requestJson(
            endpoint,
            "POST",
            body = body,
            contentType = "application/x-www-form-urlencoded"
        )
    }

    private fun requestJson(
        endpoint: String,
        method: String,
        accessToken: String? = null,
        body: String? = null,
        contentType: String = "application/json"
    ): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 15_000
            if (accessToken != null) setRequestProperty("Authorization", "Bearer $accessToken")
            if (body != null || method == "POST") {
                setRequestProperty("Content-Type", contentType)
                doOutput = true
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val errorBody = readStream(connection.errorStream)
                val reason = runCatching { JSONObject(errorBody).optString("error_description") }
                    .getOrNull()
                    ?.takeIf(String::isNotBlank)
                    ?: runCatching { JSONObject(errorBody).optJSONObject("error")?.optString("message") }
                        .getOrNull()
                        ?.takeIf(String::isNotBlank)
                if (status == 403 && endpoint.contains("/playlists")) {
                    throw IllegalStateException(
                        "O Spotify recusou a playlist. Reconecte o Spotify para liberar a permissão de playlists."
                    )
                }
                if (status == 403 && endpoint.contains("/me/player/")) {
                    throw IllegalStateException(
                        "O Spotify não iniciou a reprodução. É necessário Spotify Premium e um dispositivo ativo."
                    )
                }
                throw IllegalStateException(reason ?: "Erro do Spotify (HTTP $status).")
            }
            val response = readStream(connection.inputStream)
            return if (response.isBlank()) JSONObject() else JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun readStream(stream: InputStream?): String {
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun preferences(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun randomUrlSafe(size: Int): String {
        val bytes = ByteArray(size)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val bytes = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$iv:$bytes"
    }

    private fun decrypt(value: String?): String {
        val parts = value?.split(':', limit = 2)
            ?: throw IllegalStateException("Sessão Spotify ausente. Conecte novamente.")
        require(parts.size == 2) { "A sessão Spotify está inválida. Conecte novamente." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP))
        )
        return String(Base64.decode(parts[1], Base64.NO_WRAP).let(cipher::doFinal), Charsets.UTF_8)
    }
}
