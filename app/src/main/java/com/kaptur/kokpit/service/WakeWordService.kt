package com.kaptur.kokpit.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.R
import com.kaptur.kokpit.ui.MainActivity
import java.util.Locale

/**
 * Continuous wake-word listener designed to:
 * 1) NEVER trigger on partial syllables (e.g. "ka" will NOT trigger "hey kaptur").
 *    Uses strict whole-phrase word-boundary regex matching on Turkish-normalized text.
 * 2) NEVER spam constant "lıkır lıkır" beeps/chimes during recognizer restarts.
 */
class WakeWordService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isListening = false
    private var isPausedForAssistant = false
    private var destroyed = false
    private var audioManager: AudioManager? = null
    private var savedNotifVol = -1
    private var savedSysVol = -1
    private var lastTriggerMs = 0L

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        startForegroundSilent()
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            handler.post { startListeningCycle(isRestart = false) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                isPausedForAssistant = true
                handler.removeCallbacksAndMessages(null)
                destroyRecognizer()
                restoreBeepStreams()
            }
            ACTION_RESUME -> {
                isPausedForAssistant = false
                handler.postDelayed({ if (!destroyed && !isPausedForAssistant) startListeningCycle(true) }, 650)
            }
            ACTION_STOP -> {
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startForegroundSilent() {
        val pi = PendingIntent.getActivity(
            this, 10, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, KapturApp.CH_VOICE)
            .setSmallIcon(R.drawable.ic_car_notification)
            .setContentTitle("Sesli Asistan Hazır")
            .setContentText("Uyandırma kelimesi: \"${KapturApp.instance.prefs.wakeWord}\"")
            .setContentIntent(pi)
            .setSilent(true)
            .setOngoing(true)
            .build()
        try { startForeground(NOTIF_ID, notif) } catch (_: Exception) {}
    }

    private fun muteBeepStreamsBriefly() {
        if (!KapturApp.instance.prefs.silentRestartNoBeep) return
        val am = audioManager ?: return
        try {
            if (savedNotifVol < 0) savedNotifVol = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
            if (savedSysVol < 0) savedSysVol = am.getStreamVolume(AudioManager.STREAM_SYSTEM)
            am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, 0, 0)
            am.setStreamVolume(AudioManager.STREAM_SYSTEM, 0, 0)
        } catch (_: Exception) {}
    }

    private fun restoreBeepStreams() {
        val am = audioManager ?: return
        try {
            if (savedNotifVol >= 0) am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, savedNotifVol, 0)
            if (savedSysVol >= 0) am.setStreamVolume(AudioManager.STREAM_SYSTEM, savedSysVol, 0)
        } catch (_: Exception) {}
        savedNotifVol = -1
        savedSysVol = -1
    }

    private fun startListeningCycle(isRestart: Boolean) {
        val prefs = KapturApp.instance.prefs
        if (destroyed || isPausedForAssistant || !prefs.continuousListening || prefs.appExplicitlyClosed) return
        // CRITICAL FIX: Don't chime ("dink din") or steal audio focus while TV/Radio/Media is playing!
        val am = audioManager
        if (prefs.pauseWakeWhileMediaPlaying && am != null && am.isMusicActive) {
            destroyRecognizer()
            restoreBeepStreams()
            scheduleRestart(3500L)
            return
        }
        destroyRecognizer()
        muteBeepStreamsBriefly()
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(listener)
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            }
            isListening = true
            recognizer?.startListening(intent)
            // Restore volumes shortly after beep window passes (600ms)
            handler.postDelayed({ restoreBeepStreams() }, if (isRestart) 700L else 500L)
        } catch (_: Exception) {
            restoreBeepStreams()
            scheduleRestart(2200L)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (destroyed || isPausedForAssistant) return
        isListening = false
        handler.removeCallbacks(restartRunnable)
        handler.postDelayed(restartRunnable, delayMs)
    }

    private val restartRunnable = Runnable { startListeningCycle(isRestart = true) }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onError(error: Int) {
            // Longer backoff on no-match/timeout to prevent rapid beep/battery spam
            val delay = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 900L
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1800L
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    stopSelf()
                    return
                }
                else -> 1600L
            }
            scheduleRestart(delay)
        }

        override fun onResults(results: Bundle?) {
            val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: emptyList()
            val hit = texts.firstOrNull { matchesStrictWakeWord(it) }
            if (hit != null) {
                triggerAssistant(extractTrailingCommand(hit))
            } else {
                scheduleRestart(800L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            // Check partial ONLY if full wake word phrase is strictly completed!
            val texts = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: emptyList()
            val hit = texts.firstOrNull { matchesStrictWakeWord(it) }
            if (hit != null) {
                // Don't fire mid-word; wait only if trailing command is empty OR full phrase ended
                val norm = normalize(hit)
                val wakeNorm = normalize(KapturApp.instance.prefs.wakeWord)
                if (norm.contains(wakeNorm)) {
                    val after = norm.substringAfter(wakeNorm).trim()
                    if (after.length >= 6 || texts.any { it.trim().equals(hit.trim(), true) }) {
                        triggerAssistant(after)
                    }
                }
            }
        }
    }

    private fun triggerAssistant(trailingCommand: String) {
        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < 3500L) return
        lastTriggerMs = now
        isPausedForAssistant = true
        destroyRecognizer()
        restoreBeepStreams()

        val intent = Intent(BROADCAST_WAKE_DETECTED)
            .setPackage(packageName)
            .putExtra(EXTRA_COMMAND, trailingCommand)
        sendBroadcast(intent)
    }

    /**
     * Strict full-phrase word-boundary matcher.
     * "hey kaptur" matches "hey kaptur", "hey kaptür", "hey kapter", "hey kaptur trt aç"
     * Does NOT match "ka", "kap", "kapi", "kaptan", "hey", etc.!
     */
    private fun matchesStrictWakeWord(spoken: String): Boolean {
        KapturApp.instance.prefs.lastHeardDebug = spoken
        val normSpoken = normalize(spoken)
        if (normSpoken.isBlank()) return false
        val wakeNorm = normalize(KapturApp.instance.prefs.wakeWord)
        if (wakeNorm.isBlank()) return false

        val wakeTokens = wakeNorm.split(" ").filter { it.isNotBlank() }
        if (wakeTokens.isEmpty()) return false

        val patternParts = wakeTokens.map { tok ->
            when (tok) {
                "kaptur", "kapter", "kaptör", "kaptür" -> "(?:kaptur|kapter|kaptör|kaptür|captur|capture|kaptr|koptur|kaptor|kaptu|kap tur)"
                "togg", "tog" -> "(?:togg|tog|tok|toğ)"
                else -> Regex.escape(tok)
            }
        }
        val regex = Regex("""(?:^|\s)""" + patternParts.joinToString("""\s+""") + """(?:\s|$)""")
        return regex.containsMatchIn(normSpoken)
    }

    private fun extractTrailingCommand(spoken: String): String {
        val normSpoken = normalize(spoken)
        val wakeNorm = normalize(KapturApp.instance.prefs.wakeWord)
        val idx = normSpoken.indexOf(wakeNorm)
        return if (idx >= 0) {
            normSpoken.substring(idx + wakeNorm.length).trim()
        } else {
            val parts = wakeNorm.split(" ")
            val last = parts.lastOrNull() ?: return ""
            val lIdx = normSpoken.indexOf(last)
            if (lIdx >= 0) normSpoken.substring(lIdx + last.length).trim() else ""
        }
    }

    private fun normalize(s: String): String = s.lowercase(Locale("tr"))
        .replace('ç', 'c').replace('ğ', 'g').replace('ı', 'i')
        .replace('ö', 'o').replace('ş', 's').replace('ü', 'u')
        .replace(Regex("""[^a-z0-9 ]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun destroyRecognizer() {
        isListening = false
        try { recognizer?.stopListening() } catch (_: Exception) {}
        try { recognizer?.cancel() } catch (_: Exception) {}
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
    }

    override fun onDestroy() {
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        destroyRecognizer()
        restoreBeepStreams()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIF_ID = 1002
        const val ACTION_PAUSE = "com.kaptur.kokpit.WAKE_PAUSE"
        const val ACTION_RESUME = "com.kaptur.kokpit.WAKE_RESUME"
        const val ACTION_STOP = "com.kaptur.kokpit.WAKE_STOP"
        const val BROADCAST_WAKE_DETECTED = "com.kaptur.kokpit.WAKE_DETECTED"
        const val EXTRA_COMMAND = "trailing_command"
    }
}
