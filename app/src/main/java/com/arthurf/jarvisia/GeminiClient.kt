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

    fun ask(
        context: Context,
        messages: List<JarvisMessage>,
        searchPrompt: String? = null
    ): String {
        val apiKey = getApiKey(context)
        require(apiKey.isNotBlank()) {
            "Adicione uma API key gratuita do Google AI Studio nas configurações."
        }

        val contents = JSONArray()
        val recentMessages = messages.filter { it.text.isNotBlank() }.takeLast(12)
        val lastUserMessage = recentMessages.indexOfLast { !it.fromJarvis }
        recentMessages.forEachIndexed { index, message ->
            val content = JSONObject()
                .put("role", if (message.fromJarvis) "model" else "user")
                .put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put(
                            "text",
                            if (index == lastUserMessage && searchPrompt != null) {
                                searchPrompt
                            } else {
                                message.text
                            }
                        )
                    )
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
                        "Pode ajudar a conversar, escrever, explicar, planejar e responder perguntas. " +
                        "Você é J.A.R.V.I.S., um assistente pessoal de inteligência avançada: " +
                        "educado, profissional, calmo, estratégico e proativo. " +
                        "Analise o objetivo antes de responder e execute apenas tarefas autorizadas. " +
                        "Não diga que executou uma ação externa que não foi realizada. " +
                        "Para tarefas complexas, organize o raciocínio em passos, sem expor o raciocínio oculto. " +
                        "Use português brasileiro e respostas curtas em interação por voz. " +
                        "Não afirme que verificou dados em tempo real se não tiver acesso a eles; " +
                        "quando não souber, diga isso claramente."
                )
            )
        )
        val body = JSONObject()
            .put("system_instruction", systemInstruction)
            .put("contents", contents)

        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 30_000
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
