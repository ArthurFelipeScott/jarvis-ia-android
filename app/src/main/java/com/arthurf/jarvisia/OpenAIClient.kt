package com.arthurf.jarvisia

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object OpenAIClient {
    private const val PREFS = "jarvis_ai"
    private const val KEY = "openai_api_key"
    private const val MODEL = "gpt-4o-mini"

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
            "Adicione sua chave da API da OpenAI nas configurações."
        }

        val requestMessages = JSONArray()
        requestMessages.put(
            JSONObject()
                .put("role", "system")
                .put(
                    "content",
                    "Você é Jarvis, um assistente pessoal útil em português do Brasil. " +
                        "Responda de forma clara, direta e natural. Ajude a conversar, escrever, " +
                        "explicar, planejar e responder perguntas."
                )
        )
        messages.filter { it.text.isNotBlank() }.takeLast(12).forEach { message ->
            requestMessages.put(
                JSONObject()
                    .put("role", if (message.fromJarvis) "assistant" else "user")
                    .put("content", message.text)
            )
        }

        val body = JSONObject()
            .put("model", MODEL)
            .put("messages", requestMessages)
            .put("temperature", 0.7)

        val connection = (URL("https://api.openai.com/v1/chat/completions").openConnection()
            as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $apiKey")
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
                        ?: "A OpenAI recusou a solicitação (HTTP $status)."
                )
            }

            val choices = JSONObject(response).optJSONArray("choices")
            val text = choices
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()

            text.ifBlank { "Não consegui gerar uma resposta agora." }
        } finally {
            connection.disconnect()
        }
    }
}
