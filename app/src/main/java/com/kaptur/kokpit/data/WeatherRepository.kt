package com.kaptur.kokpit.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class WeatherRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun fetch(lat: Double, lon: Double, cityLabel: String): WeatherData? =
        withContext(Dispatchers.IO) {
            try {
                val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m"
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val cur = JSONObject(resp.body?.string().orEmpty()).getJSONObject("current")
                    val code = cur.optInt("weather_code", 0)
                    val (desc, emoji) = wmoToTurkish(code)
                    WeatherData(
                        tempC = Math.round(cur.optDouble("temperature_2m", 0.0)).toInt(),
                        feelsLikeC = Math.round(cur.optDouble("apparent_temperature", 0.0)).toInt(),
                        humidity = cur.optInt("relative_humidity_2m", 0),
                        windKmh = Math.round(cur.optDouble("wind_speed_10m", 0.0)).toInt(),
                        condition = desc,
                        emoji = emoji,
                        city = cityLabel.ifBlank { "Konum" }
                    )
                }
            } catch (_: Exception) {
                null
            }
        }

    private fun wmoToTurkish(code: Int): Pair<String, String> = when (code) {
        0 -> "Açık" to "☀️"
        1, 2 -> "Az Bulutlu" to "⛅"
        3 -> "Kapalı" to "☁️"
        45, 48 -> "Sisli" to "🌫️"
        51, 53, 55, 56, 57 -> "Çiseleme" to "🌦️"
        61, 63, 65, 66, 67 -> "Yağmurlu" to "🌧️"
        71, 73, 75, 77, 85, 86 -> "Karlı" to "❄️"
        80, 81, 82 -> "Sağanak" to "🌧️"
        95, 96, 99 -> "Fırtına" to "⛈️"
        else -> "Parçalı Bulutlu" to "🌤️"
    }
}
