package com.kaptur.kokpit.v3

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private suspend fun askGemini(apiKey: String, prompt: String): String = withContext(Dispatchers.IO) {
    require(apiKey.isNotBlank()) { "Ayarlar bölümüne Gemini API anahtarını gir." }
    val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=" + java.net.URLEncoder.encode(apiKey, "UTF-8"))
    val connection = endpoint.openConnection() as HttpURLConnection
    connection.requestMethod = "POST"
    connection.connectTimeout = 15000
    connection.readTimeout = 30000
    connection.doOutput = true
    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
    val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Türkçe konuşan, araç içi yardımcı bir asistansın. Kısa, doğal ve güvenli cevap ver. Sürücünün dikkatini dağıtacak uzun yanıtlar verme.\n\nKullanıcı: " + prompt)))))
        .put("generationConfig", JSONObject().put("temperature", 0.7).put("maxOutputTokens", 450))
    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
    val status = connection.responseCode
    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
    val response = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    connection.disconnect()
    if (status !in 200..299) {
        val message = try { JSONObject(response).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
        error(message?.takeIf { it.isNotBlank() } ?: "Gemini isteği başarısız oldu (HTTP $status).")
    }
    val json = JSONObject(response)
    json.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
        ?.takeIf { it.isNotBlank() } ?: "Şu anda yanıt oluşturamadım."
}

@Composable
internal fun AssistantDialog(context: Context, apiKey: String, voiceGender: String, userName: String, onOpenYouTube: (String) -> Unit, onClose: () -> Unit) {
    var prompt by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf(if (userName.isBlank()) "Merhaba, ben Kaptur asistanın. Sana nasıl yardımcı olabilirim?" else "Merhaba $userName, ben Kaptur asistanın. Sana nasıl yardımcı olabilirim?") }
    var busy by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var speechError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context, voiceGender) {
        lateinit var engine: TextToSpeech
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) engineLocale(engine, voiceGender)
        }
        tts = engine
        onDispose { engine.stop(); engine.shutdown(); tts = null }
    }
    val recognizer = remember(context) { if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null }
    DisposableEffect(recognizer) { onDispose { recognizer?.destroy() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening(recognizer, context) else speechError = "Mikrofon izni verilmedi."
    }
    if (recognizer != null) {
        DisposableEffect(recognizer) {
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) { listening = true; speechError = null }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { listening = false }
                override fun onError(error: Int) { listening = false; speechError = "Ses algılanamadı. Tekrar deneyebilirsin." }
                override fun onResults(results: android.os.Bundle?) {
                    listening = false
                    prompt = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                }
                override fun onPartialResults(partialResults: android.os.Bundle?) {}
                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            })
            onDispose { recognizer.cancel() }
        }
    }
    fun submit() {
        val question = prompt.trim()
        if (question.isBlank() || busy) return
        busy = true
        speechError = null
        val lower = question.lowercase(Locale("tr", "TR"))
        val youtubeCommand = lower.contains("youtube") || lower.contains("youtube music") || lower.contains("youtube müzik")
        if (youtubeCommand) {
            val music = lower.contains("youtube music") || lower.contains("youtube müzik")
            val searchText = question
                .replace(Regex("(?i)youtube\\s*müzik|youtube\\s*music|youtube"), "")
                .replace(Regex("(?i)\\bara\\b|\\baç\\b|\\bçal\\b|\\boynat\\b"), "")
                .trim()
            if (searchText.isNotBlank()) {
                onOpenYouTube((if (music) "music:" else "video:") + searchText)
                answer = "$searchText için YouTube araması açılıyor."
                tts?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "kaptur-answer")
                busy = false
                return
            }
        }
        scope.launch {
            try {
                val result = askGemini(apiKey, question)
                answer = result
                tts?.speak(result, TextToSpeech.QUEUE_FLUSH, null, "kaptur-answer")
            } catch (e: Exception) { answer = e.localizedMessage ?: "Bağlantı kurulamadı." }
            busy = false
        }
    }
    Dialog(onDismissRequest = onClose) {
        Surface(color = Color(0xFF180B10), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFF3347))) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("KAPTUR • GEMINI ASİSTAN", color = Color(0xFFFF6675), fontSize = 19.sp)
                Text(answer, color = Color.White, fontSize = 14.sp)
                OutlinedTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Asistana söyle") })
                speechError?.let { Text(it, color = Color(0xFFFFA69A), fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        if (recognizer == null) speechError = "Bu cihazda konuşma tanıma kullanılamıyor."
                        else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening(recognizer, context)
                        else permission.launch(Manifest.permission.RECORD_AUDIO)
                    }, enabled = !busy) { Icon(Icons.Filled.Mic, null); Text(if (listening) "Dinliyorum…" else "Konuş") }
                    Button(onClick = { submit() }, enabled = !busy && prompt.isNotBlank()) { if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.Send, null); Text("Gönder") }
                }
                TextButton(onClick = onClose) { Text("Kapat") }
            }
        }
    }
}

private fun startListening(recognizer: SpeechRecognizer?, context: Context) {
    if (recognizer == null) return
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
    }
    recognizer.startListening(intent)
}

private fun engineLocale(engine: TextToSpeech?, gender: String) {
    if (engine == null) return
    engine.language = Locale.forLanguageTag("tr-TR")
    val voices: List<Voice> = engine.voices?.filter { it.locale.language == "tr" } ?: emptyList()
    val preferred = if (gender == "Kadın") listOf("female", "woman", "fem") else listOf("male", "man", "masc")
    val selected = voices.firstOrNull { voice -> preferred.any { key -> voice.name.contains(key, ignoreCase = true) } }
    if (selected != null) engine.voice = selected
    engine.setSpeechRate(0.96f)
}
