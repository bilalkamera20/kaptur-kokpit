package com.kaptur.kokpit.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class PrefsManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("kaptur_kokpit_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()

    var themeId: String
        get() = prefs.getString("theme_id", "copper") ?: "copper"
        set(value) = prefs.edit().putString("theme_id", value).apply()

    var userName: String
        get() = prefs.getString("user_name", "") ?: ""
        set(value) = prefs.edit().putString("user_name", value.trim()).apply()

    var brandName: String
        get() = prefs.getString("brand_name", "KAPTUR") ?: "KAPTUR"
        set(value) = prefs.edit().putString("brand_name", value.trim().ifEmpty { "KAPTUR" }).apply()

    var signatureText: String
        get() = (prefs.getString("signature_text", "") ?: "")
            .takeUnless { it == "Kaptur Kokpit" }.orEmpty()
        set(value) = prefs.edit().putString("signature_text", value.trim()).apply()

    var customLogoUri: String
        get() = prefs.getString("custom_logo_uri", "") ?: ""
        set(value) = prefs.edit().putString("custom_logo_uri", value).apply()

    var homeHeroImageUri: String
        get() = prefs.getString("home_hero_image_uri", "") ?: ""
        set(value) = prefs.edit().putString("home_hero_image_uri", value).apply()

    var homeGreetingText: String
        get() = (prefs.getString("home_greeting_text", "") ?: "")
            .takeUnless { it == "Yolun Açık olsun" || it == "Kaptur Kokpit" }.orEmpty()
        set(value) = prefs.edit().putString("home_greeting_text", value.trim()).apply()

    var homeGreetingColor: Int
        get() = prefs.getInt("home_greeting_color", Int.MIN_VALUE)
        set(value) = prefs.edit().putInt("home_greeting_color", value).apply()

    var homeGreetingSizeScale: Float
        get() = prefs.getFloat("home_greeting_size_scale", 1.0f).coerceIn(0.7f, 1.6f)
        set(value) = prefs.edit().putFloat("home_greeting_size_scale", value.coerceIn(0.7f, 1.6f)).apply()

    var wakeWord: String
        get() = prefs.getString("wake_word", "hey kaptur") ?: "hey kaptur"
        set(value) = prefs.edit().putString("wake_word", value.trim().lowercase().ifEmpty { "hey kaptur" }).apply()

    var continuousListening: Boolean
        get() = prefs.getBoolean("continuous_listening", false)
        set(value) = prefs.edit().putBoolean("continuous_listening", value).apply()

    var silentRestartNoBeep: Boolean
        get() = prefs.getBoolean("silent_restart_no_beep", true)
        set(value) = prefs.edit().putBoolean("silent_restart_no_beep", value).apply()

    var geminiApiKey: String
        get() = prefs.getString("gemini_api_key", "") ?: ""
        set(value) = prefs.edit().putString("gemini_api_key", value.trim()).apply()

    // "female" or "male"
    var voiceGender: String
        get() = prefs.getString("voice_gender", "female") ?: "female"
        set(value) = prefs.edit().putString("voice_gender", value).apply()

    var useNaturalGeminiVoice: Boolean
        get() = prefs.getBoolean("use_natural_gemini_voice", true)
        set(value) = prefs.edit().putBoolean("use_natural_gemini_voice", value).apply()

    var m3uUrl: String
        get() = prefs.getString("m3u_url", DEFAULT_M3U_URL) ?: DEFAULT_M3U_URL
        set(value) = prefs.edit().putString("m3u_url", value.trim().ifEmpty { DEFAULT_M3U_URL }).apply()

    var customM3uUrls: List<String>
        get() {
            val raw = prefs.getString("custom_m3u_urls", "[]") ?: "[]"
            return try {
                gson.fromJson(raw, object : TypeToken<List<String>>() {}.type) ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
        set(value) = prefs.edit().putString("custom_m3u_urls", gson.toJson(value)).apply()

    var favoriteChannels: Set<String>
        get() = prefs.getStringSet("fav_channels", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("fav_channels", value).apply()

    // Orientation: "auto", "landscape", "portrait"
    var orientationMode: String
        get() = prefs.getString("orientation_mode", "auto") ?: "auto"
        set(value) = prefs.edit().putString("orientation_mode", value).apply()

    // Split layout: "auto", "side", "stacked", "dashboard", "map"
    var layoutMode: String
        get() = prefs.getString("layout_mode", "auto") ?: "auto"
        set(value) = prefs.edit().putString("layout_mode", value).apply()

    // Nav bar position: "left", "bottom", "top"
    var navBarPosition: String
        get() = prefs.getString("nav_bar_position", "bottom") ?: "bottom"
        set(value) = prefs.edit().putString("nav_bar_position", value).apply()

    var navScale: Float
        get() = prefs.getFloat("nav_scale", 0.9f)
        set(value) = prefs.edit().putFloat("nav_scale", value.coerceIn(0.6f, 1.3f)).apply()

    var cardScale: Float
        get() = prefs.getFloat("card_scale", 1.0f)
        set(value) = prefs.edit().putFloat("card_scale", value.coerceIn(0.7f, 1.3f)).apply()

    var textScale: Float
        get() = prefs.getFloat("text_scale", 1.0f)
        set(value) = prefs.edit().putFloat("text_scale", value.coerceIn(0.75f, 1.35f)).apply()

    var introAnimation: Boolean
        get() = prefs.getBoolean("intro_animation", true)
        set(value) = prefs.edit().putBoolean("intro_animation", value).apply()

    var resumeLastMedia: Boolean
        get() = prefs.getBoolean("resume_last_media", true)
        set(value) = prefs.edit().putBoolean("resume_last_media", value).apply()

    var lastHomeMediaMode: String
        get() {
            val validModes = setOf("vector", "radio", "tv", "media", "youtube", "ym")
            val saved = prefs.getString("last_home_media_mode", null)
            if (prefs.getInt("home_media_mode_migration", 0) < 1) {
                val initialMode = saved?.takeIf { it in validModes } ?: "radio"
                prefs.edit()
                    .putString("last_home_media_mode", initialMode)
                    .putInt("home_media_mode_migration", 1)
                    .apply()
                return initialMode
            }
            return (saved ?: "radio").takeIf { it in validModes } ?: "radio"
        }
        set(value) {
            val validModes = setOf("vector", "radio", "tv", "media", "youtube", "ym")
            val mode = value.takeIf { it in validModes } ?: "radio"
            prefs.edit()
                .putString("last_home_media_mode", mode)
                .putInt("home_media_mode_migration", 1)
                .apply()
        }

    var shortcutPanelEnabled: Boolean
        get() = prefs.getBoolean("shortcut_panel_enabled", true)
        set(value) = prefs.edit().putBoolean("shortcut_panel_enabled", value).apply()

    var shortcutAutoHide: Boolean
        get() = prefs.getBoolean("shortcut_auto_hide", true)
        set(value) = prefs.edit().putBoolean("shortcut_auto_hide", value).apply()

    var shortcutPositionX: Float
        get() = prefs.getFloat("shortcut_position_x", 0.02f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat("shortcut_position_x", value.coerceIn(0f, 1f)).apply()

    var shortcutPositionY: Float
        get() = prefs.getFloat("shortcut_position_y", 0.12f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat("shortcut_position_y", value.coerceIn(0f, 1f)).apply()

    var lastScreen: String
        get() = prefs.getString("last_screen", AppScreen.DASHBOARD.name) ?: AppScreen.DASHBOARD.name
        set(value) = prefs.edit().putString("last_screen", value).apply()

    var lastMediaTitle: String
        get() = prefs.getString("last_media_title", "") ?: ""
        set(value) = prefs.edit().putString("last_media_title", value).apply()

    var lastMediaUrl: String
        get() = prefs.getString("last_media_url", "") ?: ""
        set(value) = prefs.edit().putString("last_media_url", value).apply()

    var lastMediaIsRadio: Boolean
        get() = prefs.getBoolean("last_media_is_radio", true)
        set(value) = prefs.edit().putBoolean("last_media_is_radio", value).apply()

    var lastMediaIsVideo: Boolean
        get() = prefs.getBoolean("last_media_is_video", false)
        set(value) = prefs.edit().putBoolean("last_media_is_video", value).apply()

    var lastMediaPlaylist: List<ChannelItem>
        get() {
            val raw = prefs.getString("last_media_playlist", "[]") ?: "[]"
            return try {
                gson.fromJson(raw, object : TypeToken<List<ChannelItem>>() {}.type) ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
        set(value) = prefs.edit().putString("last_media_playlist", gson.toJson(value)).apply()

    // Map style: "dark", "light", "sat"
    var mapStyle: String
        get() = prefs.getString("map_style", "dark") ?: "dark"
        set(value) = prefs.edit().putString("map_style", value).apply()

    var map3D: Boolean
        get() = prefs.getBoolean("map_3d", true)
        set(value) = prefs.edit().putBoolean("map_3d", value).apply()

    var speedLimitKmh: Int
        get() = prefs.getInt("speed_limit_kmh", 50)
        set(value) = prefs.edit().putInt("speed_limit_kmh", value).apply()

    var prayerCity: String
        get() = prefs.getString("prayer_city", "Istanbul") ?: "Istanbul"
        set(value) = prefs.edit().putString("prayer_city", value.trim().ifEmpty { "Istanbul" }).apply()

    var prayerUseGps: Boolean
        get() = prefs.getBoolean("prayer_use_gps", true)
        set(value) = prefs.edit().putBoolean("prayer_use_gps", value).apply()

    var ezanEnabled: Boolean
        get() = prefs.getBoolean("ezan_enabled", true)
        set(value) = prefs.edit().putBoolean("ezan_enabled", value).apply()

    var customEzanUri: String
        get() = prefs.getString("custom_ezan_uri", "") ?: ""
        set(value) = prefs.edit().putString("custom_ezan_uri", value).apply()

    fun isPrayerEzanEnabled(name: String): Boolean =
        prefs.getBoolean("ezan_$name", name != "Güneş")

    fun setPrayerEzanEnabled(name: String, enabled: Boolean) =
        prefs.edit().putBoolean("ezan_$name", enabled).apply()

    var allowVideoWhileDriving: Boolean
        get() = prefs.getBoolean("allow_video_while_driving", true)
        set(value) = prefs.edit().putBoolean("allow_video_while_driving", value).apply()

    var youtubeDesktopMode: Boolean
        get() = prefs.getBoolean("yt_desktop_mode", false)
        set(value) = prefs.edit().putBoolean("yt_desktop_mode", value).apply()

    var savedPlaces: List<SavedPlace>
        get() {
            val raw = prefs.getString("saved_places", "[]") ?: "[]"
            return try {
                gson.fromJson(raw, object : TypeToken<List<SavedPlace>>() {}.type) ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
        set(value) = prefs.edit().putString("saved_places", gson.toJson(value)).apply()

    fun upsertPlace(place: SavedPlace) {
        val current = savedPlaces.toMutableList()
        if (place.type in listOf("home", "work", "car")) {
            current.removeAll { it.type == place.type }
        }
        current.add(place)
        savedPlaces = current
    }

    fun getPlace(type: String): SavedPlace? = savedPlaces.firstOrNull { it.type == type }

    var voiceShortcuts: List<VoiceShortcut>
        get() {
            val raw = prefs.getString("voice_shortcuts", "[]") ?: "[]"
            return try {
                gson.fromJson(raw, object : TypeToken<List<VoiceShortcut>>() {}.type) ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
        set(value) = prefs.edit().putString("voice_shortcuts", gson.toJson(value)).apply()

    var dashboardCards: List<DashboardCardConfig>
        get() {
            val raw = prefs.getString("dashboard_cards", null)
            if (raw.isNullOrBlank()) return defaultDashboardCards()
            return try {
                val parsed: List<DashboardCardConfig> =
                    gson.fromJson(raw, object : TypeToken<List<DashboardCardConfig>>() {}.type)
                        ?: return defaultDashboardCards()
                val defaults = defaultDashboardCards()
                val existingIds = parsed.map { it.id }.toSet()
                parsed + defaults.filter { it.id !in existingIds }
            } catch (_: Exception) {
                defaultDashboardCards()
            }
        }
        set(value) = prefs.edit().putString("dashboard_cards", gson.toJson(value)).apply()

    var cockpitHeroOrder: List<String>
        get() {
            val saved = prefs.getString("cockpit_hero_order", "media,navigation").orEmpty()
                .split(',').filter { it == "media" || it == "navigation" }
            return (saved + listOf("media", "navigation")).distinct().take(2)
        }
        set(value) {
            val normalized = (value.filter { it == "media" || it == "navigation" } + listOf("media", "navigation"))
                .distinct().take(2)
            prefs.edit().putString("cockpit_hero_order", normalized.joinToString(",")).apply()
        }

    fun resetDashboardCards() {
        dashboardCards = defaultDashboardCards()
    }

    fun defaultDashboardCards(): List<DashboardCardConfig> = listOf(
        DashboardCardConfig("weather", "Hava Durumu", "Canlı sıcaklık ve rüzgar", "⛅", true, 1, 1),
        DashboardCardConfig("tv", "TV", "Canlı yayın • mola.m3u", "📺", true, 1, 1),
        DashboardCardConfig("radio", "Radyo", "Canlı FM • Spektrum", "📻", true, 1, 1),
        DashboardCardConfig("prayer", "Namaz Vakitleri", "Diyanet • Ezan bildirimi", "🕌", true, 1, 1),
        DashboardCardConfig("youtube", "YouTube", "Video • Üyelik girişi", "▶️", true, 1, 1),
        DashboardCardConfig("ym", "YouTube Müzik", "YM • Müzik listeleri", "🎵", true, 1, 1),
        DashboardCardConfig("iptv", "IPTV", "8900+ kanal • Kategoriler", "📡", true, 1, 1),
        DashboardCardConfig("media", "Medya", "Cihaz içi video & müzik", "🎬", true, 1, 1),
        DashboardCardConfig("map", "Harita", "3D navigasyon & rota", "🗺️", true, 1, 1),
        DashboardCardConfig("voice", "Sesli Komut", "AI Asistan • Gemini", "🎙️", true, 1, 1),
        DashboardCardConfig("speed", "Hız Göstergesi", "GPS km/s • Pusula", "🏎️", true, 1, 1)
    )

    fun exportBackupJson(): String {
        val map = mutableMapOf<String, Any?>()
        prefs.all.forEach { (k, v) ->
            if (k != "gemini_api_key") map[k] = v
        }
        return gson.toJson(map)
    }

    var spectrumStyle: Int
        get() = prefs.getInt("spectrum_style", 16)
        set(value) = prefs.edit().putInt("spectrum_style", value).apply()

    var navigationSpectrumStyle: Int
        get() {
            if (prefs.getInt("navigation_spectrum_design_version", 0) < 2) {
                prefs.edit()
                    .putInt("navigation_spectrum_style", 16)
                    .putInt("navigation_spectrum_design_version", 2)
                    .apply()
            }
            return prefs.getInt("navigation_spectrum_style", 16)
        }
        set(value) = prefs.edit()
            .putInt("navigation_spectrum_style", value)
            .putInt("navigation_spectrum_design_version", 2)
            .apply()

    var mediaSpectrumStyle: Int
        get() {
            if (prefs.getInt("media_spectrum_design_version", 0) < 1) {
                prefs.edit()
                    .putInt("media_spectrum_style", 14)
                    .putInt("media_spectrum_design_version", 1)
                    .apply()
                return 14
            }
            return prefs.getInt("media_spectrum_style", 14)
        }
        set(value) = prefs.edit()
            .putInt("media_spectrum_style", value)
            .putInt("media_spectrum_design_version", 1)
            .apply()

    var useExternalVoiceAssistant: Boolean
        get() = prefs.getBoolean("use_external_voice_assistant", false)
        set(value) = prefs.edit().putBoolean("use_external_voice_assistant", value).apply()

    var androidTtsVoiceName: String
        get() = prefs.getString("android_tts_voice_name", "") ?: ""
        set(value) = prefs.edit().putString("android_tts_voice_name", value).apply()

    // Steering wheel / car media button trigger (default: KEYCODE_MEDIA_PLAY_PAUSE = 85, 2 clicks)
    var mediaButtonTriggerKeyCode: Int
        get() = prefs.getInt("media_btn_keycode", 85)
        set(value) = prefs.edit().putInt("media_btn_keycode", value).apply()

    var mediaButtonTriggerClicks: Int
        get() = prefs.getInt("media_btn_clicks", 2)
        set(value) = prefs.edit().putInt("media_btn_clicks", value).apply()

    var lastHeardDebug: String
        get() = prefs.getString("last_heard_debug", "") ?: ""
        set(value) = prefs.edit().putString("last_heard_debug", value).apply()

    var youtubePreferredQuality: String
        get() = prefs.getString("yt_quality", "auto") ?: "auto"
        set(value) = prefs.edit().putString("yt_quality", value).apply()

    var appExplicitlyClosed: Boolean
        get() = prefs.getBoolean("app_explicitly_closed", false)
        set(value) = prefs.edit().putBoolean("app_explicitly_closed", value).apply()

    var ezanOnlyWhileAppOpen: Boolean
        get() = prefs.getBoolean("ezan_only_while_open", true)
        set(value) = prefs.edit().putBoolean("ezan_only_while_open", value).apply()

    var pauseWakeWhileMediaPlaying: Boolean
        get() = prefs.getBoolean("pause_wake_while_media", true)
        set(value) = prefs.edit().putBoolean("pause_wake_while_media", value).apply()

    var ezanMakamEnabled: Boolean
        get() = prefs.getBoolean("ezan_makam_enabled", true)
        set(value) = prefs.edit().putBoolean("ezan_makam_enabled", value).apply()

    fun getCustomEzanUriFor(prayer: String): String =
        prefs.getString("custom_ezan_$prayer", "") ?: ""

    fun setCustomEzanUriFor(prayer: String, uri: String) =
        prefs.edit().putString("custom_ezan_$prayer", uri).apply()

    var cachedLat: Double
        get() = prefs.getFloat("cached_lat", 41.0082f).toDouble()
        set(value) = prefs.edit().putFloat("cached_lat", value.toFloat()).apply()

    var cachedLon: Double
        get() = prefs.getFloat("cached_lon", 28.9784f).toDouble()
        set(value) = prefs.edit().putFloat("cached_lon", value.toFloat()).apply()

    companion object {
        const val DEFAULT_M3U_URL = "https://raw.githubusercontent.com/vavvmola/tv/refs/heads/main/mola.m3u"
    }
}
