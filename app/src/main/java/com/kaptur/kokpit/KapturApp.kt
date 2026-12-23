package com.kaptur.kokpit

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.kaptur.kokpit.data.M3uRepository
import com.kaptur.kokpit.data.PrayerTimesRepository
import com.kaptur.kokpit.data.PrefsManager
import com.kaptur.kokpit.data.RadioRepository
import com.kaptur.kokpit.data.WeatherRepository
import com.kaptur.kokpit.service.EzanAlarmScheduler

class KapturApp : Application() {

    lateinit var prefs: PrefsManager
        private set
    lateinit var m3uRepo: M3uRepository
        private set
    lateinit var radioRepo: RadioRepository
        private set
    lateinit var prayerRepo: PrayerTimesRepository
        private set
    lateinit var weatherRepo: WeatherRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = PrefsManager(this)
        m3uRepo = M3uRepository(this, prefs)
        radioRepo = RadioRepository()
        prayerRepo = PrayerTimesRepository(this, prefs)
        weatherRepo = WeatherRepository()
        createNotificationChannels()
        EzanAlarmScheduler.scheduleNextAsync(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    CH_PLAYBACK,
                    getString(R.string.notif_playback_channel),
                    NotificationManager.IMPORTANCE_LOW
                ).apply { setShowBadge(false) }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CH_VOICE,
                    getString(R.string.notif_voice_channel),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CH_EZAN,
                    getString(R.string.notif_ezan_channel),
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
    }

    companion object {
        const val CH_PLAYBACK = "kaptur_playback"
        const val CH_VOICE = "kaptur_voice"
        const val CH_EZAN = "kaptur_ezan"

        lateinit var instance: KapturApp
            private set
    }
}
