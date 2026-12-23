package com.kaptur.kokpit.data

import android.content.Context
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class PrayerTimesRepository(private val context: Context, private val prefs: PrefsManager) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
    private val cachePrefs = context.getSharedPreferences("prayer_cache", Context.MODE_PRIVATE)
    private val gson = Gson()

    suspend fun getToday(lat: Double? = null, lon: Double? = null): PrayerTimesData =
        withContext(Dispatchers.IO) {
            val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val cached = cachePrefs.getString("last_data", null)?.let {
                try { gson.fromJson(it, PrayerTimesData::class.java) } catch (_: Exception) { null }
            }
            if (cached != null && cached.dateKey == todayKey && cached.city.equals(prefs.prayerCity, ignoreCase = true)) {
                return@withContext cached
            }

            val url = if (prefs.prayerUseGps && lat != null && lon != null) {
                "https://api.aladhan.com/v1/timings?latitude=$lat&longitude=$lon&method=13"
            } else {
                val cityEncoded = java.net.URLEncoder.encode(prefs.prayerCity, "UTF-8")
                "https://api.aladhan.com/v1/timingsByCity?city=$cityEncoded&country=Turkey&method=13"
            }

            try {
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val timings = JSONObject(body).getJSONObject("data").getJSONObject("timings")
                        val data = PrayerTimesData(
                            city = prefs.prayerCity,
                            imsak = cleanTime(timings.optString("Imsak", timings.optString("Fajr", "06:30"))),
                            gunes = cleanTime(timings.optString("Sunrise", "08:05")),
                            ogle = cleanTime(timings.optString("Dhuhr", "13:08")),
                            ikindi = cleanTime(timings.optString("Asr", "15:26")),
                            aksam = cleanTime(timings.optString("Maghrib", "17:47")),
                            yatsi = cleanTime(timings.optString("Isha", "19:14")),
                            dateKey = todayKey
                        )
                        cachePrefs.edit().putString("last_data", gson.toJson(data)).apply()
                        return@withContext data
                    }
                }
            } catch (_: Exception) {}

            cached ?: PrayerTimesData(
                city = prefs.prayerCity,
                imsak = "06:37",
                gunes = "08:19",
                ogle = "13:08",
                ikindi = "15:26",
                aksam = "17:47",
                yatsi = "19:14",
                dateKey = todayKey
            )
        }

    private fun cleanTime(raw: String): String = raw.take(5).trim()

    /**
     * Returns Pair(nextPrayerName, formattedCountdown like "1s 14dk" or "13dk")
     */
    fun getNextPrayerCountdown(data: PrayerTimesData): Triple<String, String, Long> {
        val now = Calendar.getInstance()
        val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        for ((name, timeStr) in data.list()) {
            val parts = timeStr.split(":")
            if (parts.size != 2) continue
            val tMin = parts[0].toInt() * 60 + parts[1].toInt()
            if (tMin > nowMin) {
                val diff = tMin - nowMin
                val formatted = formatDiff(diff)
                val target = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, parts[0].toInt())
                    set(Calendar.MINUTE, parts[1].toInt())
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                return Triple(name, formatted, target.timeInMillis)
            }
        }
        // Tomorrow İmsak
        val parts = data.imsak.split(":")
        val imsakMin = if (parts.size == 2) parts[0].toInt() * 60 + parts[1].toInt() else 390
        val diff = (24 * 60 - nowMin) + imsakMin
        val target = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, parts.getOrNull(0)?.toIntOrNull() ?: 6)
            set(Calendar.MINUTE, parts.getOrNull(1)?.toIntOrNull() ?: 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return Triple("İmsak", formatDiff(diff), target.timeInMillis)
    }

    private fun formatDiff(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return if (h > 0) "${h}s ${m}dk" else "${m}dk"
    }
}
