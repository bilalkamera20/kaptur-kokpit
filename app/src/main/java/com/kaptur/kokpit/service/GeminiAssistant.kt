package com.kaptur.kokpit.service

import com.kaptur.kokpit.data.PrefsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AssistantResult(
    val reply: String,
    val action: String, // "chat", "tv", "radio", "youtube", "ym", "navigate", "prayer", "weather", "media", "stop", "screen"
    val query: String = ""
)

class GeminiAssistant(private val prefs: PrefsManager) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun personalizedGreeting(): String {
        val name = prefs.userName
        return if (name.isNotBlank()) {
            "Merhaba $name, nasılsınız? Sizi dinliyorum."
        } else {
            "Merhaba, sizi dinliyorum. Nasıl yardımcı olabilirim?"
        }
    }

    suspend fun processCommand(rawText: String): AssistantResult = withContext(Dispatchers.IO) {
        val text = rawText.trim()
        if (text.isEmpty()) {
            return@withContext AssistantResult(personalizedGreeting(), "chat")
        }

        // 1. Check user-defined custom voice shortcuts first
        val norm = text.lowercase(Locale("tr"))
        for (sc in prefs.voiceShortcuts) {
            if (sc.trigger.isNotBlank() && norm.contains(sc.trigger.lowercase(Locale("tr")))) {
                return@withContext AssistantResult("Tamam, ${sc.query} açılıyor.", sc.actionType, sc.query)
            }
        }

        // 2. If Gemini API key is configured, use Gemini for natural understanding & reply
        val apiKey = prefs.geminiApiKey
        if (apiKey.isNotBlank()) {
            val geminiResult = callGemini(text, apiKey)
            if (geminiResult != null) return@withContext geminiResult
        }

        // 3. Fast offline Turkish intent fallback
        parseLocalTurkish(text)
    }

    private fun callGemini(userText: String, apiKey: String): AssistantResult? {
        val userName = prefs.userName.ifBlank { "sürücü" }
        val brand = prefs.brandName
        val systemPrompt = """
Sen araç içi doğal Türkçe konuşan akıllı bir kokpit asistanısın. Adın "$brand Asistan". Kullanıcının adı "$userName".
Çok kısa, samimi, sıcak ve doğal Türkçe cevap ver (1-2 kısa cümle, robotik olma).
Sadece aşağıdaki JSON formatında cevap ver, başka açıklama veya markdown ekleme:
{"reply":"kısa doğal Türkçe yanıt","action":"chat|tv|radio|youtube|ym|navigate|prayer|weather|media|stop|screen","query":"arama terimi veya kanal/radyo/yer adı veya ekran adı"}
Eylem kuralları:
- YouTube müzik / YM'de şarkı veya sanatçı açma -> action="ym", query="sanatçı/şarkı"
- YouTube'da video veya şarkı açma -> action="youtube", query="video adı"
- TV kanalı açma (TRT 1, ATV, Show TV, CNN Türk, A Spor vb.) -> action="tv", query="kanal adı"
- Radyo açma (Kral FM, PowerTürk, TRT FM vb.) -> action="radio", query="radyo adı"
- Yol tarifi / eve git / işe git / arabama git / harita -> action="navigate", query="hedef adı (ev, iş, araba veya adres)"
- Namaz vakti / ezan soruları -> action="prayer", query=""
- Hava durumu -> action="weather", query=""
- Durdur / sus / kapat -> action="stop", query=""
- Genel sohbet / bilgi -> action="chat", query=""
        """.trimIndent()

        val models = listOf("gemini-2.5-flash", "gemini-2.0-flash")
        for (model in models) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
                val payload = JSONObject().apply {
                    put("systemInstruction", JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                    })
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", userText)))
                    }))
                    put("generationConfig", JSONObject().apply {
                        put("temperature", 0.5)
                        put("responseMimeType", "application/json")
                    })
                }
                val req = Request.Builder()
                    .url(url)
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val textOut = root.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")
                        .trim()
                        .removePrefix("```json")
                        .removePrefix("```")
                        .removeSuffix("```")
                        .trim()
                    val parsed = JSONObject(textOut)
                    return AssistantResult(
                        reply = parsed.optString("reply", "Tamam, hemen hallediyorum."),
                        action = parsed.optString("action", "chat"),
                        query = parsed.optString("query", "")
                    )
                }
            } catch (_: Exception) {
                continue
            }
        }
        return null
    }

    private fun parseLocalTurkish(text: String): AssistantResult {
        val low = text.lowercase(Locale("tr"))
        val namePrefix = if (prefs.userName.isNotBlank()) "${prefs.userName}, " else ""

        if (low.contains("durdur") || low.contains("sustur") || low.contains("kapat") || low == "sus") {
            return AssistantResult("Tamam, oynatmayı durdurdum.", "stop")
        }
        if (low.contains("youtube müzik") || low.contains("youtube muzik") || low.contains("ym ") || low.startsWith("ym")) {
            val q = cleanQuery(text, listOf("youtube müzikte", "youtube muzik", "youtube müzik", "ym'de", "ym", "aç", "oynat", "çal", "ara", "lütfen", "asistan"))
            return AssistantResult("YouTube Müzik'te ${q.ifBlank { "ana sayfa" }} açılıyor.", "ym", q)
        }
        if (low.contains("youtube") || low.contains("yutup")) {
            val q = cleanQuery(text, listOf("youtube'da", "youtuba", "youtube", "yutup", "aç", "oynat", "çal", "ara", "izlet", "lütfen", "asistan"))
            return AssistantResult("YouTube'da ${q.ifBlank { "ana sayfa" }} açılıyor.", "youtube", q)
        }
        if (low.contains("radyo") || low.contains("fm") || low.contains("kral") || low.contains("power") || low.contains("alem")) {
            val q = cleanQuery(text, listOf("radyodan", "radyoyu", "radyo", "aç", "oynat", "çal", "dinlet", "lütfen", "asistan"))
            return AssistantResult("${q.ifBlank { "Radyo" }} açılıyor.", "radio", q)
        }
        if (low.contains("tv") || low.contains("kanal") || low.contains("trt") || low.contains("atv") || low.contains("spor") || low.contains("haber") || low.contains("televizyon")) {
            val q = cleanQuery(text, listOf("televizyonda", "televizyon", "tv'de", "tv", "kanalını", "kanalı", "kanal", "aç", "izlet", "oynat", "lütfen", "asistan"))
            return AssistantResult("${q.ifBlank { "TV" }} açılıyor.", "tv", q)
        }
        if (low.contains("namaz") || low.contains("ezan") || low.contains("iftar") || low.contains("imsak")) {
            return AssistantResult("Namaz vakitlerini kontrol ediyorum.", "prayer")
        }
        if (low.contains("hava") || low.contains("sıcaklık") || low.contains("derece")) {
            return AssistantResult("Hava durumuna bakıyorum.", "weather")
        }
        if (low.contains("eve git") || low.contains("ev yolu") || low.contains("ev rotası")) {
            return AssistantResult("Eve rota oluşturuyorum.", "navigate", "ev")
        }
        if (low.contains("işe git") || low.contains("iş yeri") || low.contains("ofise git")) {
            return AssistantResult("İş yerine rota oluşturuyorum.", "navigate", "iş")
        }
        if (low.contains("arabama") || low.contains("arabam nerede") || low.contains("park yeri")) {
            return AssistantResult("Arabanızın kayıtlı konumuna rota çiziyorum.", "navigate", "car")
        }
        if (low.contains("harita") || low.contains("rota") || low.contains("götür") || low.contains("yol tarifi")) {
            val q = cleanQuery(text, listOf("haritada", "harita", "rota çiz", "rota", "beni", "götür", "yol tarifi", "aç", "lütfen"))
            return AssistantResult("${q.ifBlank { "Harita" }} açılıyor.", "navigate", q)
        }
        if (low.contains("nasılsın") || low.contains("merhaba") || low.contains("selam")) {
            return AssistantResult("İyiyim teşekkür ederim ${namePrefix}siz nasılsınız? Ne açmamı istersiniz?", "chat")
        }
        if (low.contains("medya") || low.contains("klipler") || low.contains("müzik çalar")) {
            return AssistantResult("Medya oynatıcıyı açıyorum.", "media")
        }
        return AssistantResult(
            "${namePrefix}doğal sohbet için Ayarlar bölümünden Gemini API anahtarınızı girebilirsiniz. TV, Radyo, YouTube veya Harita komutu verebilirsiniz.",
            "chat"
        )
    }

    private fun cleanQuery(original: String, stopWords: List<String>): String {
        var result = original
        for (w in stopWords) {
            result = result.replace(Regex("""\b${Regex.escape(w)}\b""", RegexOption.IGNORE_CASE), " ")
        }
        return result.replace(Regex("""\s+"""), " ").trim()
    }
}
