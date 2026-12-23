package com.kaptur.kokpit.data

data class ChannelItem(
    val id: String,
    val name: String,
    val url: String,
    val group: String = "Diğer",
    val logo: String = "",
    val isRadio: Boolean = false
)

data class MediaItemModel(
    val id: String,
    val title: String,
    val artist: String,
    val uri: String,
    val isVideo: Boolean,
    val durationMs: Long = 0L
)

data class SavedPlace(
    val type: String, // "home", "work", "car", "custom"
    val label: String,
    val lat: Double,
    val lon: Double,
    val address: String = ""
)

data class DashboardCardConfig(
    val id: String, // tv, radio, map, iptv, media, youtube, ym, voice, prayer, weather, speed
    val title: String,
    val subtitle: String,
    val icon: String,
    var enabled: Boolean = true,
    var span: Int = 1, // 1 = normal, 2 = wide
    var heightScale: Int = 1 // 1 = normal, 2 = tall
)

data class PrayerTimesData(
    val city: String,
    val imsak: String,
    val gunes: String,
    val ogle: String,
    val ikindi: String,
    val aksam: String,
    val yatsi: String,
    val dateKey: String
) {
    fun list(): List<Pair<String, String>> = listOf(
        "İmsak" to imsak,
        "Güneş" to gunes,
        "Öğle" to ogle,
        "İkindi" to ikindi,
        "Akşam" to aksam,
        "Yatsı" to yatsi
    )
}

data class WeatherData(
    val tempC: Int,
    val feelsLikeC: Int,
    val humidity: Int,
    val windKmh: Int,
    val condition: String,
    val emoji: String,
    val city: String
)

data class VoiceShortcut(
    val trigger: String,
    val actionType: String, // "tv", "radio", "youtube", "ym", "map", "screen"
    val query: String
)

data class RouteInfo(
    val destName: String,
    val destLat: Double,
    val destLon: Double,
    val distanceKm: Double,
    val durationMin: Int,
    val nextInstruction: String,
    val coordinates: List<List<Double>>
)

enum class AppScreen {
    DASHBOARD,
    MAP,
    TV,
    IPTV,
    RADIO,
    MEDIA,
    YOUTUBE,
    YM,
    SETTINGS
}
