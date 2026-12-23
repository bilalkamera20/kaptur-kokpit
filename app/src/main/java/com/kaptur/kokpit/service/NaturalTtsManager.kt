package com.kaptur.kokpit.service

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.util.Base64
import com.kaptur.kokpit.data.PrefsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.TimeUnit

class NaturalTtsManager(private val context: Context, private val prefs: PrefsManager) {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private val scope = CoroutineScope(Dispatchers.Main)
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(22, TimeUnit.SECONDS)
        .build()

    var onSpeakingChanged: ((Boolean) -> Unit)? = null
    var lastTtsStatus: String = ""
        private set

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                applyAndroidVoice()
            }
        }
    }

    fun getInstalledTurkishVoices(): List<String> {
        val engine = tts ?: return emptyList()
        return try {
            engine.voices
                ?.filter { it.locale.language.equals("tr", ignoreCase = true) }
                ?.map { it.name }
                ?.sorted()
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun applyAndroidVoice() {
        val engine = tts ?: return
        engine.language = Locale("tr", "TR")
        val wantMale = prefs.voiceGender == "male"
        val trVoices = try {
            engine.voices?.filter { it.locale.language.equals("tr", ignoreCase = true) }?.sortedBy { it.name } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val manual = prefs.androidTtsVoiceName
        val chosen = if (manual.isNotBlank()) {
            trVoices.firstOrNull { it.name == manual }
        } else {
            null
        } ?: run {
            // Best-effort distinct male vs female Turkish voice heuristics (Google & Samsung TTS)
            val maleCandidates = trVoices.filter { v ->
                val n = v.name.lowercase()
                n.contains("male") && !n.contains("female") ||
                    n.contains("-trd-") || n.contains("-trc-") || n.contains("tmd") ||
                    n.contains("ahmet") || n.contains("m00") || n.contains("s01")
            }
            val femaleCandidates = trVoices.filter { v ->
                val n = v.name.lowercase()
                n.contains("female") || n.contains("-trb-") || n.contains("-tra-") ||
                    n.contains("emel") || n.contains("f00") || n.contains("s00")
            }
            when {
                wantMale && maleCandidates.isNotEmpty() -> maleCandidates.first()
                !wantMale && femaleCandidates.isNotEmpty() -> femaleCandidates.first()
                trVoices.size >= 2 -> if (wantMale) trVoices.last() else trVoices.first()
                else -> trVoices.firstOrNull()
            }
        }

        if (chosen != null) {
            try { engine.voice = chosen } catch (_: Exception) {}
        }

        // Unmistakable pitch/rate separation so male vs female ALWAYS sounds clearly different
        if (wantMale) {
            engine.setPitch(0.76f)
            engine.setSpeechRate(0.95f)
        } else {
            engine.setPitch(1.16f)
            engine.setSpeechRate(0.99f)
        }
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onDone?.invoke()
            return
        }
        stop()
        val apiKey = prefs.geminiApiKey.trim()
        if (prefs.useNaturalGeminiVoice && apiKey.isNotBlank()) {
            scope.launch {
                val (ok, err) = tryGeminiTts(clean, apiKey, onDone)
                if (!ok) {
                    lastTtsStatus = "Gemini Ses hatası: $err (Cihaz sesi kullanıldı)"
                    speakAndroid(clean, onDone)
                } else {
                    lastTtsStatus = "Gemini Doğal Ses aktif ✓ (${if (prefs.voiceGender == "male") "Erkek" else "Bayan"})"
                }
            }
        } else {
            lastTtsStatus = "Cihaz Türkçe TTS (${if (prefs.voiceGender == "male") "Erkek ton" else "Bayan ton"})"
            speakAndroid(clean, onDone)
        }
    }

    private suspend fun tryGeminiTts(text: String, apiKey: String, onDone: (() -> Unit)?): Pair<Boolean, String> {
        val (wavFile, err) = withContext(Dispatchers.IO) {
            try {
                val voiceName = if (prefs.voiceGender == "male") "Charon" else "Aoede"
                val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-preview-tts:generateContent?key=$apiKey"
                val body = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", text)))
                    }))
                    put("generationConfig", JSONObject().apply {
                        put("responseModalities", JSONArray().put("AUDIO"))
                        put("speechConfig", JSONObject().apply {
                            put("voiceConfig", JSONObject().apply {
                                put("prebuiltVoiceConfig", JSONObject().put("voiceName", voiceName))
                            })
                        })
                    })
                }
                val req = Request.Builder()
                    .url(url)
                    .header("x-goog-api-key", apiKey)
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext null to "HTTP ${resp.code}"
                    }
                    val root = JSONObject(raw)
                    val part = root.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                    val inline = part.getJSONObject("inlineData")
                    val mime = inline.optString("mimeType", "audio/L16;rate=24000")
                    val rawBytes = Base64.decode(inline.getString("data"), Base64.DEFAULT)
                    val outFile = File(context.cacheDir, "gemini_tts.wav")
                    if (mime.contains("L16", ignoreCase = true) || mime.contains("pcm", ignoreCase = true)) {
                        val rate = Regex("""rate=(\d+)""").find(mime)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 24000
                        writeWavFile(outFile, rawBytes, rate)
                    } else {
                        outFile.writeBytes(rawBytes)
                    }
                    outFile to ""
                }
            } catch (e: Exception) {
                null to (e.message ?: "Hata")
            }
        }
        if (wavFile == null) return false to err

        return try {
            onSpeakingChanged?.invoke(true)
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(wavFile.absolutePath)
                setOnCompletionListener {
                    onSpeakingChanged?.invoke(false)
                    onDone?.invoke()
                }
                setOnErrorListener { _, _, _ ->
                    onSpeakingChanged?.invoke(false)
                    speakAndroid(text, onDone)
                    true
                }
                prepare()
                start()
            }
            true to ""
        } catch (e: Exception) {
            onSpeakingChanged?.invoke(false)
            false to (e.message ?: "Oynatma hatası")
        }
    }

    private fun writeWavFile(file: File, pcm: ByteArray, sampleRate: Int) {
        val channels = 1
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val dataSize = pcm.size
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort((channels * bitsPerSample / 8).toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray())
            putInt(dataSize)
        }.array()
        FileOutputStream(file).use {
            it.write(header)
            it.write(pcm)
        }
    }

    private fun speakAndroid(text: String, onDone: (() -> Unit)?) {
        if (!ttsReady) {
            onDone?.invoke()
            return
        }
        applyAndroidVoice()
        val uttId = "kaptur_${System.currentTimeMillis()}"
        tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { onSpeakingChanged?.invoke(true) }
            override fun onDone(utteranceId: String?) {
                onSpeakingChanged?.invoke(false)
                onDone?.invoke()
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                onSpeakingChanged?.invoke(false)
                onDone?.invoke()
            }
        })
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, uttId)
    }

    fun stop() {
        try { mediaPlayer?.stop(); mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null
        try { tts?.stop() } catch (_: Exception) {}
        onSpeakingChanged?.invoke(false)
    }

    fun release() {
        stop()
        try { tts?.shutdown() } catch (_: Exception) {}
        tts = null
    }
}
