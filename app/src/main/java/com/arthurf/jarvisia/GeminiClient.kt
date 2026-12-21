package com.arthurf.jarvisia

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.security.KeyStore
import java.net.URL
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object GeminiClient {
    private const val PREFS = "jarvis_ai"
    private const val KEY = "gemini_api_key"
    private const val MODEL = "gemini-3.5-flash-lite"
    private const val KEY_ALIAS = "jarvis_gemini_api_key"

    fun saveApiKey(context: Context, apiKey: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, encrypt(apiKey.trim()))
            .apply()
    }

    fun getApiKey(context: Context): String {
        val encryptedKey = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
            ?: return ""
        return decrypt(encryptedKey)
    }

    fun hasApiKey(context: Context): Boolean = getApiKey(context).isNotBlank()

    fun ask(context: Context, messages: List<JarvisMessage>): String {
        val apiKey = getApiKey(context)
        require(apiKey.isNotBlank()) {
            "Adicione uma API key gratuita do Google AI Studio nas configurações."
        }

        val contents = JSONArray()
        messages.filter { it.text.isNotBlank() }.takeLast(12).forEach { message ->
            contents.put(
                JSONObject()
                    .put("role", if (message.fromJarvis) "model" else "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", message.text)))
            )
        }

        val systemInstruction = JSONObject().put(
            "parts",
            JSONArray().put(
                JSONObject().put(
                    "text",
                    "Você é Jarvis, assistente pessoal em português do Brasil. " +
                        "Seja claro, útil e honesto. Você pode executar ações no aparelho apenas " +
                        "chamando as ferramentas declaradas. Nunca diga que executou algo sem " +
                        "receber o resultado da ferramenta. Use open_app quando o usuário pedir " +
                        "para abrir um aplicativo; get_battery_status ou get_device_info para " +
                        "consultas do aparelho; create_alarm para criar um alarme quando o usuário " +
                        "informar horário; search_web para abrir uma pesquisa; save_memory apenas " +
                        "quando o usuário pedir explicitamente para memorizar algo; read_memory " +
                        "quando perguntar o que você lembra; create_spotify_playlist quando o usuário pedir " +
                        "para criar uma playlist no Spotify (escolha você mesmo 10 a 25 músicas no formato " +
                        "'título artista' se ele pedir só um estilo ou tema). Não invente dados nem execute ações " +
                        "que não estejam disponíveis. Para ações que enviam mensagens, fazem " +
                        "compras ou publicam conteúdo, não afirme que pode concluir sem confirmação humana."
                )
            )
        )

        val body = JSONObject()
            .put("system_instruction", systemInstruction)
            .put("contents", contents)
            .put("tools", JSONArray().put(JSONObject().put("function_declarations", functionDeclarations())))

        // O ciclo é limitado para evitar chamadas repetidas ou loops do modelo.
        repeat(4) {
            val response = postGenerateContent(apiKey, body)
            val candidate = response.optJSONArray("candidates")?.optJSONObject(0)
                ?: throw IllegalStateException("A Gemini não retornou uma resposta válida.")
            val modelContent = candidate.optJSONObject("content")
                ?: throw IllegalStateException("A Gemini retornou uma resposta vazia.")
            val parts = modelContent.optJSONArray("parts") ?: JSONArray()
            val calls = mutableListOf<Pair<String, JSONObject>>()
            for (i in 0 until parts.length()) {
                val functionCall = parts.optJSONObject(i)?.optJSONObject("functionCall") ?: continue
                val name = functionCall.optString("name")
                val args = functionCall.optJSONObject("args") ?: JSONObject()
                if (name.isNotBlank()) calls.add(name to args)
            }

            if (calls.isEmpty()) {
                val answer = buildString {
                    for (i in 0 until parts.length()) {
                        val text = parts.optJSONObject(i)?.optString("text").orEmpty()
                        if (text.isNotBlank()) append(text)
                    }
                }
                return answer.ifBlank { "Não consegui gerar uma resposta agora." }
            }

            // Preserve o conteúdo exato do modelo (incluindo functionCall) no histórico.
            contents.put(modelContent)
            val functionResponses = JSONArray()
            calls.forEach { (name, args) ->
                val result = runCatching { executeJarvisFunction(context, name, args) }
                    .getOrElse { "Não consegui executar essa ação: ${it.message ?: "erro desconhecido"}" }
                functionResponses.put(
                    JSONObject().put(
                        "functionResponse",
                        JSONObject().put("name", name).put(
                            "response", JSONObject().put("result", result)
                        )
                    )
                )
            }
            contents.put(JSONObject().put("role", "user").put("parts", functionResponses))
        }
        return "Cheguei ao limite de ações desta solicitação. Pode dividir o pedido em etapas?"
    }

    private fun functionDeclarations(): JSONArray {
        fun declaration(name: String, description: String, properties: JSONObject, required: JSONArray = JSONArray()): JSONObject =
            JSONObject()
                .put("name", name)
                .put("description", description)
                .put("parameters", JSONObject()
                    .put("type", "OBJECT")
                    .put("properties", properties)
                    .put("required", required))

        fun stringProperty(description: String) = JSONObject()
            .put("type", "STRING").put("description", description)

        return JSONArray()
            .put(declaration("open_app", "Abre um aplicativo instalado pelo nome conhecido.",
                JSONObject().put("app_name", stringProperty("Nome do aplicativo, por exemplo WhatsApp, Instagram ou Spotify.")),
                JSONArray().put("app_name")))
            .put(declaration("get_battery_status", "Consulta o nível e o estado geral da bateria.", JSONObject()))
            .put(declaration("get_device_info", "Consulta fabricante, modelo e versão do Android, sem identificadores pessoais.", JSONObject()))
            .put(declaration("create_alarm", "Abre o despertador do Android para criar um alarme no horário informado.",
                JSONObject().put("hour", JSONObject().put("type", "INTEGER").put("description", "Hora de 0 a 23."))
                    .put("minute", JSONObject().put("type", "INTEGER").put("description", "Minuto de 0 a 59."))
                    .put("label", stringProperty("Nome opcional do alarme.")),
                JSONArray().put("hour").put("minute")))
            .put(declaration("search_web", "Abre o navegador com uma pesquisa do usuário.",
                JSONObject().put("query", stringProperty("Termos para pesquisar.")), JSONArray().put("query")))
            .put(declaration("save_memory", "Salva uma informação local quando o usuário pedir explicitamente para lembrar.",
                JSONObject().put("text", stringProperty("Informação que o usuário pediu para guardar.")), JSONArray().put("text")))
            .put(declaration("read_memory", "Lê as informações que o usuário já pediu para guardar.", JSONObject()))
            .put(declaration("create_spotify_playlist", "Cria uma playlist privada na conta Spotify do usuário com as músicas informadas.",
                JSONObject().put("name", stringProperty("Nome da playlist."))
                    .put("songs", JSONObject()
                        .put("type", "ARRAY")
                        .put("description", "Músicas no formato 'título artista', de 1 a 50.")
                        .put("items", JSONObject().put("type", "STRING"))),
                JSONArray().put("name").put("songs")))
    }

    private fun postGenerateContent(apiKey: String, body: JSONObject): JSONObject {
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 45_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
            doOutput = true
        }
        return try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (status !in 200..299) {
                val error = runCatching { JSONObject(response).optJSONObject("error")?.optString("message") }.getOrNull()
                throw IllegalStateException(error?.takeIf(String::isNotBlank) ?: "A Gemini recusou a solicitação (HTTP $status).")
            }
            JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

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

    private fun decrypt(value: String): String {
        val parts = value.split(':', limit = 2)
        require(parts.size == 2) {
            "A chave salva está inválida. Configure novamente nas configurações."
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP))
        )
        return String(
            cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)),
            Charsets.UTF_8
        )
    }
}
