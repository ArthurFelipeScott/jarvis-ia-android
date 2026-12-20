package com.arthurf.jarvisia

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object GeminiClient {
    private const val PREFS = "jarvis_ai"
    private const val KEY = "gemini_api_key"
    private const val MODEL = "gemini-2.0-flash"

    fun saveApiKey(context: Context, apiKey: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, apiKey.trim())
            .apply()
    }

    fun getApiKey(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "")
            .orEmpty()

    fun hasApiKey(context: Context): Boolean = getApiKey(context).isNotBlank()

    fun ask(context: Context, messages: List<JarvisMessage>): String {
        val apiKey = getApiKey(context)
        require(apiKey.isNotBlank()) {
            "Adicione uma API key gratuita do Google AI Studio nas configurações."
        }

        val contents = JSONArray()
        val recentMessages = messages.filter { it.text.isNotBlank() }.takeLast(12)
        recentMessages.forEach { message ->
            val content = JSONObject()
                .put("role", if (message.fromJarvis) "model" else "user")
                .put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", message.text))
                )
            contents.put(content)
        }

        val systemInstruction = JSONObject().put(
            "parts",
            JSONArray().put(
                JSONObject().put(
                    "text",
                    "Você é Jarvis, um assistente pessoal útil em português do Brasil. " +
                        "Responda de forma clara, direta e natural. " +
                        "Pode ajudar a conversar, escrever, explicar, planejar e responder perguntas."
                )
            )
        )
        val body = JSONObject()
            .put("system_instruction", systemInstruction)
            .put("contents", contents)

        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=$apiKey"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json")
            doOutput = true
        }

        return try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (status !in 200..299) {
                val error = runCatching {
                    JSONObject(response).optJSONObject("error")?.optString("message")
                }.getOrNull()
                throw IllegalStateException(
                    error?.takeIf(String::isNotBlank)
                        ?: "A Gemini recusou a solicitação (HTTP $status)."
                )
            }

            val candidates = JSONObject(response).optJSONArray("candidates")
            val text = candidates
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                .orEmpty()

            text.ifBlank { "Não consegui gerar uma resposta agora." }
        } finally {
            connection.disconnect()
        }
    }
}
