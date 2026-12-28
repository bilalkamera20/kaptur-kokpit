package com.kaptur.kokpit.v3

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder

private data class CityInfo(val weather: String, val prayers: List<Pair<String,String>>)

private suspend fun loadCityInfo(city: String): CityInfo = withContext(Dispatchers.IO) {
    val encoded = URLEncoder.encode(city, "UTF-8")
    fun get(url: String): JSONObject = JSONObject(URL(url).openConnection().apply {
        connectTimeout = 12000
        readTimeout = 18000
    }.getInputStream().bufferedReader().use { it.readText() })
    val geo = get("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=tr&format=json")
    val place = geo.optJSONArray("results")?.optJSONObject(0) ?: error("Şehir bulunamadı: $city")
    val lat = place.getDouble("latitude")
    val lon = place.getDouble("longitude")
    val weather = get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m&timezone=auto")
        .optJSONObject("current") ?: error("Hava durumu alınamadı.")
    val temp = weather.optDouble("temperature_2m")
    val humidity = weather.optInt("relative_humidity_2m")
    val wind = weather.optDouble("wind_speed_10m")
    val code = weather.optInt("weather_code")
    val description = when (code) {
        0 -> "Açık"; 1,2 -> "Az bulutlu"; 3 -> "Kapalı"; 45,48 -> "Sisli"
        51,53,55,56,57 -> "Çisenti"; 61,63,65,66,67 -> "Yağmurlu"
        71,73,75,77,85,86 -> "Karlı"; 80,81,82 -> "Sağanak"; 95,96,99 -> "Fırtınalı"
        else -> "Değişken"
    }
    val prayerJson = get("https://api.aladhan.com/v1/timingsByCity?city=$encoded&country=Turkey&method=13")
    val timings = prayerJson.optJSONObject("data")?.optJSONObject("timings") ?: error("Namaz vakitleri alınamadı.")
    val names = listOf("İmsak" to "Fajr", "Güneş" to "Sunrise", "Öğle" to "Dhuhr", "İkindi" to "Asr", "Akşam" to "Maghrib", "Yatsı" to "Isha")
    CityInfo("$description • %.1f°C\nNem %d%% • Rüzgâr %.0f km/sa".format(java.util.Locale("tr", "TR"), temp, humidity, wind),
        names.map { it.first to timings.optString(it.second).take(5) })
}

@Composable
internal fun CityInfoDialog(city: String, onClose: () -> Unit) {
    var data by remember { mutableStateOf<CityInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(city) {
        loading = true
        try { data = loadCityInfo(city); error = null }
        catch (e: Exception) { error = e.localizedMessage ?: "Bilgi alınamadı." }
        loading = false
    }
    Dialog(onDismissRequest = onClose) {
        Surface(color = Color(0xFF17110B), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFB653))) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("HAVA DURUMU • NAMAZ VAKİTLERİ", color = Color(0xFFFFD078), fontSize = 18.sp)
                Text(city, color = Color.White, fontSize = 17.sp)
                if (loading) CircularProgressIndicator(color = Color(0xFFFFB653))
                error?.let { Text(it, color = Color(0xFFFFA69A)) }
                data?.let { info ->
                    Text(info.weather, color = Color.White, fontSize = 15.sp)
                    HorizontalDivider(color = Color(0xFF49331D))
                    info.prayers.forEach { (name,time) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, color = Color.LightGray)
                            Text(time, color = Color(0xFFFFD078))
                        }
                    }
                }
                Text("Vakitler ve hava bilgisi internet bağlantısına bağlıdır.", color = Color.Gray, fontSize = 10.sp)
                TextButton(onClick = onClose) { Text("Kapat") }
            }
        }
    }
}
