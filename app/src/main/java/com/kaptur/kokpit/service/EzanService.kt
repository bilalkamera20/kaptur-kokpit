package com.kaptur.kokpit.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.R
import com.kaptur.kokpit.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Authentic Turkish prayer-time makam mapping:
 * - İmsak (Sabah) : Sabâ Makamı
 * - Öğle          : Rast Makamı
 * - İkindi        : Hicaz Makamı
 * - Akşam         : Segâh Makamı
 * - Yatsı         : Uşşak Makamı
 */
object EzanMakams {
    data class MakamInfo(val prayer: String, val makamName: String, val url: String)

    val ALL: List<MakamInfo> = listOf(
        MakamInfo("İmsak", "Sabâ Makamı", "https://www.islamcan.com/audio/adhan/azan2.mp3"),
        MakamInfo("Öğle", "Rast Makamı", "https://www.islamcan.com/audio/adhan/azan1.mp3"),
        MakamInfo("İkindi", "Hicaz Makamı", "https://www.islamcan.com/audio/adhan/azan3.mp3"),
        MakamInfo("Akşam", "Segâh Makamı", "https://www.islamcan.com/audio/adhan/azan6.mp3"),
        MakamInfo("Yatsı", "Uşşak Makamı", "https://www.islamcan.com/audio/adhan/azan4.mp3")
    )

    fun forPrayer(prayerName: String): MakamInfo =
        ALL.firstOrNull { it.prayer.equals(prayerName, ignoreCase = true) } ?: ALL.first()

    fun labelFor(prayerName: String): String =
        ALL.firstOrNull { it.prayer.equals(prayerName, ignoreCase = true) }?.makamName ?: "Doğal Makam"
}

class EzanService : Service() {

    private var player: MediaPlayer? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEzan()
            return START_NOT_STICKY
        }
        val prayerName = intent?.getStringExtra(EXTRA_PRAYER) ?: "Öğle"
        startEzan(prayerName)
        return START_NOT_STICKY
    }

    private fun startEzan(prayerName: String) {
        val makam = EzanMakams.forPrayer(prayerName)
        val stopIntent = PendingIntent.getService(
            this, 2, Intent(this, EzanService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = PendingIntent.getActivity(
            this, 3, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, KapturApp.CH_EZAN)
            .setSmallIcon(R.drawable.ic_car_notification)
            .setContentTitle("$prayerName Vakti • ${makam.makamName}")
            .setContentText("Ezan okunuyor — susturmak için dokunun")
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, "Sustur", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try { startForeground(NOTIF_ID, notif) } catch (_: Exception) {}

        stopPlayerOnly()
        val prefs = KapturApp.instance.prefs

        val sources = buildList {
            val perPrayer = prefs.getCustomEzanUriFor(prayerName)
            if (perPrayer.isNotBlank()) add(perPrayer)
            if (prefs.customEzanUri.isNotBlank()) add(prefs.customEzanUri)
            if (prefs.ezanMakamEnabled) {
                add(makam.url)
            }
            add("https://www.islamcan.com/audio/adhan/azan1.mp3")
        }.distinct()
        playNextSource(sources, 0)
    }

    private fun playNextSource(sources: List<String>, index: Int) {
        if (index >= sources.size) {
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    setDataSource(this@EzanService, uri)
                    setOnCompletionListener { stopEzan() }
                    prepare()
                    start()
                }
            } catch (_: Exception) {
                stopEzan()
            }
            return
        }
        try {
            val src = sources[index]
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                if (src.startsWith("content://") || src.startsWith("file://")) {
                    setDataSource(this@EzanService, Uri.parse(src))
                } else {
                    setDataSource(src)
                }
                setOnPreparedListener { it.start() }
                setOnCompletionListener { stopEzan() }
                setOnErrorListener { _, _, _ ->
                    playNextSource(sources, index + 1)
                    true
                }
                prepareAsync()
            }
        } catch (_: Exception) {
            playNextSource(sources, index + 1)
        }
    }

    private fun stopPlayerOnly() {
        try { player?.stop(); player?.release() } catch (_: Exception) {}
        player = null
    }

    private fun stopEzan() {
        stopPlayerOnly()
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
        stopSelf()
    }

    override fun onDestroy() {
        stopPlayerOnly()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIF_ID = 1003
        const val ACTION_STOP = "com.kaptur.kokpit.EZAN_STOP"
        const val EXTRA_PRAYER = "prayer_name"
    }
}

object EzanAlarmScheduler {
    fun cancel(context: Context) {
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, EzanAlarmReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context, 9001, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pi)
        } catch (_: Exception) {}
    }

    fun scheduleNextAsync(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            val app = KapturApp.instance
            if (!app.prefs.ezanEnabled) {
                cancel(context)
                return@launch
            }
            if (app.prefs.ezanOnlyWhileAppOpen && app.prefs.appExplicitlyClosed) {
                cancel(context)
                return@launch
            }
            val data = app.prayerRepo.getToday(app.prefs.cachedLat, app.prefs.cachedLon)
            val (nextName, _, nextMs) = app.prayerRepo.getNextPrayerCountdown(data)
            if (!app.prefs.isPrayerEzanEnabled(nextName)) return@launch

            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, EzanAlarmReceiver::class.java).putExtra(EzanService.EXTRA_PRAYER, nextName)
            val pi = PendingIntent.getBroadcast(
                context, 9001, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMs, pi)
                } else {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMs, pi)
                }
            } catch (_: Exception) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMs, pi)
            }
        }
    }
}

class EzanAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = KapturApp.instance.prefs
        if (prefs.ezanOnlyWhileAppOpen && prefs.appExplicitlyClosed) {
            return
        }
        val prayer = intent.getStringExtra(EzanService.EXTRA_PRAYER) ?: "Öğle"
        if (prefs.ezanEnabled && prefs.isPrayerEzanEnabled(prayer)) {
            val svc = Intent(context, EzanService::class.java).putExtra(EzanService.EXTRA_PRAYER, prayer)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(svc)
                else context.startService(svc)
            } catch (_: Exception) {}
        }
        EzanAlarmScheduler.scheduleNextAsync(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = KapturApp.instance.prefs
            if (!(prefs.ezanOnlyWhileAppOpen && prefs.appExplicitlyClosed)) {
                EzanAlarmScheduler.scheduleNextAsync(context)
            }
        }
    }
}
