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
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    var onSpeakingChanged: ((Boolean) -> Unit)? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                applyAndroidVoice()
            }
        }
    }

    private fun applyAndroidVoice() {
        val engine = tts ?: return
        val tr = Locale("tr", "TR")
        engine.language = tr
        val wantMale = prefs.voiceGender == "male"
        val trVoices = try {
            engine.voices?.filter { it.locale.language.equals("tr", ignoreCase = true) } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val chosen = if (wantMale) {
            trVoices.firstOrNull { v ->
                val n = v.name.lowercase()
                n.contains("male") || n.contains("-trd-") || n.contains("tr-tr-x-tmd") || n.contains("ahmet") || n.contains("emel").not()
            }
        } else {
            trVoices.firstOrNull { v ->
                val n = v.name.lowercase()
                n.contains("female") || n.contains("-trb-") || n.contains("-trc-") || n.contains("emel") || n.contains("network")
            }
        } ?: trVoices.firstOrNull()

        if (chosen != null) {
            try { engine.voice = chosen } catch (_: Exception) {}
        }
        // Subtle natural pacing and pitch (avoid robotic extremes)
        engine.setPitch(if (wantMale) 0.90f else 1.03f)
        engine.setSpeechRate(0.98f)
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onDone?.invoke()
            return
        }
        stop()
        val apiKey = prefs.geminiApiKey
        if (prefs.useNaturalGeminiVoice && apiKey.isNotBlank()) {
            scope.launch {
                val ok = tryGeminiTts(clean, apiKey, onDone)
                if (!ok) {
                    speakAndroid(clean, onDone)
                }
            }
        } else {
            speakAndroid(clean, onDone)
        }
    }

    private suspend fun tryGeminiTts(text: String, apiKey: String, onDone: (() -> Unit)?): Boolean {
        val wavFile = withContext(Dispatchers.IO) {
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
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val root = JSONObject(resp.body?.string().orEmpty())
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
                    outFile
                }
            } catch (_: Exception) {
                null
            }
        } ?: return false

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
            true
        } catch (_: Exception) {
            onSpeakingChanged?.invoke(false)
            false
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
            putShort(1) // PCM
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
