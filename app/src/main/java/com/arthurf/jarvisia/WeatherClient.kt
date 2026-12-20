package com.arthurf.jarvisia

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

object WeatherClient {
    fun forecast(location: String): String {
        require(location.isNotBlank()) { "Diga também a cidade. Exemplo: previsão do tempo em Lisboa." }

        val geocodingUrl = "https://geocoding-api.open-meteo.com/v1/search?" +
            "name=${encode(location)}&count=1&language=pt&format=json"
        val place = requestJson(geocodingUrl)
            .optJSONArray("results")
            ?.optJSONObject(0)
            ?: throw IllegalStateException("Não encontrei “$location”. Confira o nome da cidade.")

        val latitude = place.getDouble("latitude")
        val longitude = place.getDouble("longitude")
        val forecastUrl = "https://api.open-meteo.com/v1/forecast?" +
            "latitude=$latitude&longitude=$longitude" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m," +
            "precipitation,weather_code,wind_speed_10m" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&forecast_days=1&timezone=auto"
        val response = requestJson(forecastUrl)
        val current = response.optJSONObject("current")
            ?: throw IllegalStateException("A previsão atual não está disponível para essa cidade.")
        val daily = response.optJSONObject("daily")
            ?: throw IllegalStateException("A previsão de hoje não está disponível.")

        val city = place.optString("name", location)
        val region = place.optString("admin1").takeIf(String::isNotBlank)
        val country = place.optString("country").takeIf(String::isNotBlank)
        val fullLocation = listOfNotNull(city, region, country).distinct().joinToString(", ")
        val condition = conditionFor(current.optInt("weather_code", -1))
        val temperature = current.getDouble("temperature_2m").formatTemperature()
        val feelsLike = current.getDouble("apparent_temperature").formatTemperature()
        val high = daily.optJSONArray("temperature_2m_max")?.optDouble(0)
            ?.takeUnless(Double::isNaN)?.formatTemperature() ?: "indisponível"
        val low = daily.optJSONArray("temperature_2m_min")?.optDouble(0)
            ?.takeUnless(Double::isNaN)?.formatTemperature() ?: "indisponível"
        val rainChance = daily.optJSONArray("precipitation_probability_max")
            ?.optInt(0, -1)?.takeIf { it >= 0 }

        return buildString {
            append("Previsão para $fullLocation:\n")
            append("$condition, agora $temperature (sensação de $feelsLike).\n")
            append("Hoje: mínima $low, máxima $high.")
            if (rainChance != null) append(" Chance máxima de chuva: $rainChance%.")
            append("\nFonte: Open-Meteo.")
        }
    }

    fun isWeatherQuestion(text: String): Boolean {
        val normalized = text.lowercase(Locale("pt", "BR"))
        return listOf(
            "previsão",
            "previsao",
            "clima",
            "weather",
            "chover",
            "chuva",
            "temperatura"
        )
            .any(normalized::contains) ||
            Regex("""\btempo\s+(?:em|de|para)\b""").containsMatchIn(normalized)
    }

    fun locationFromQuestion(text: String): String {
        return text.replace(
            Regex(
                """(?i)^.*?(?:previsão(?:\s+do\s+tempo)?|previsao(?:\s+do\s+tempo)?|clima|tempo|chover|chuva|temperatura)\s*(?:em|de|para)?\s*"""
            ),
            ""
        ).trim()
            .replace(Regex("""(?i)^(?:hoje|agora|amanhã|amanha)(?:\s+(?:em|de|para))?\s*"""), "")
            .trimEnd('?', '.', '!')
    }

    private fun requestJson(endpoint: String): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw IllegalStateException("O serviço de previsão do tempo falhou (HTTP $status).")
            }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun conditionFor(code: Int): String = when (code) {
        0 -> "Céu limpo"
        1 -> "Predominantemente limpo"
        2 -> "Parcialmente nublado"
        3 -> "Nublado"
        45, 48 -> "Neblina"
        51, 53, 55 -> "Garoa"
        56, 57 -> "Garoa congelante"
        61, 63, 65 -> "Chuva"
        66, 67 -> "Chuva congelante"
        71, 73, 75, 77 -> "Neve"
        80, 81, 82 -> "Pancadas de chuva"
        85, 86 -> "Pancadas de neve"
        95 -> "Trovoadas"
        96, 99 -> "Trovoadas com granizo"
        else -> "Condição atual indisponível"
    }

    private fun Double.formatTemperature(): String =
        String.format(Locale("pt", "BR"), "%.0f°C", this)

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())
}
