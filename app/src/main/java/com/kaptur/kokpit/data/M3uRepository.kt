package com.kaptur.kokpit.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

class M3uRepository(private val context: Context, private val prefs: PrefsManager) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val cacheFile: File get() = File(context.filesDir, "m3u_cache.m3u")

    @Volatile
    var channels: List<ChannelItem> = emptyList()
        private set

    suspend fun loadChannels(forceRefresh: Boolean = false): List<ChannelItem> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh && channels.isNotEmpty()) return@withContext channels

            val collected = StringBuilder()
            val primaryUrl = prefs.m3uUrl.ifBlank { PrefsManager.DEFAULT_M3U_URL }

            if (!forceRefresh && cacheFile.exists() && cacheFile.length() > 100) {
                collected.append(cacheFile.readText())
            } else {
                val downloaded = downloadText(primaryUrl)
                if (!downloaded.isNullOrBlank()) {
                    cacheFile.writeText(downloaded)
                    collected.append(downloaded)
                } else if (cacheFile.exists()) {
                    collected.append(cacheFile.readText())
                }
            }

            // Append custom extra M3U URLs
            for (extraUrl in prefs.customM3uUrls) {
                if (extraUrl.isNotBlank() && extraUrl != primaryUrl) {
                    downloadText(extraUrl)?.let {
                        collected.append('\n').append(it)
                    }
                }
            }

            // Append local imported M3U file if present
            val localImport = File(context.filesDir, "local_import.m3u")
            if (localImport.exists()) {
                collected.append('\n').append(localImport.readText())
            }

            val parsed = parseM3u(collected.toString())
            channels = parsed.ifEmpty { fallbackTurkishChannels() }
            channels
        }

    fun saveLocalImport(content: String) {
        File(context.filesDir, "local_import.m3u").writeText(content)
    }

    private fun downloadText(url: String): String? = try {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) KapturKokpit/1.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
    } catch (_: Exception) {
        null
    }

    fun parseM3u(raw: String): List<ChannelItem> {
        val list = ArrayList<ChannelItem>(2048)
        var pendingName = ""
        var pendingGroup = "Genel"
        var pendingLogo = ""
        val lines = raw.lineSequence()
        var idx = 0

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                pendingGroup = extractAttr(line, "group-title").ifBlank { "Genel" }
                pendingLogo = extractAttr(line, "tvg-logo")
                val commaIdx = line.lastIndexOf(',')
                pendingName = if (commaIdx >= 0 && commaIdx + 1 < line.length) {
                    line.substring(commaIdx + 1).trim()
                } else {
                    extractAttr(line, "tvg-name").ifBlank { "Kanal ${idx + 1}" }
                }
            } else if (!line.startsWith("#")) {
                if (line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true)) {
                    val isRadio = pendingGroup.contains("radyo", ignoreCase = true) ||
                        pendingGroup.contains("radio", ignoreCase = true)
                    list.add(
                        ChannelItem(
                            id = "ch_${idx}_${line.hashCode()}",
                            name = pendingName.ifBlank { "Kanal ${idx + 1}" },
                            url = line,
                            group = pendingGroup,
                            logo = pendingLogo,
                            isRadio = isRadio
                        )
                    )
                    idx++
                }
                pendingName = ""
            }
        }
        return list
    }

    private fun extractAttr(line: String, attr: String): String {
        val regex = Regex("""$attr="([^"]*)"""", RegexOption.IGNORE_CASE)
        return regex.find(line)?.groupValues?.getOrNull(1)?.trim() ?: ""
    }

    fun orderedGroups(onlyTv: Boolean = false): List<String> {
        val src = if (onlyTv) channels.filter { !it.isRadio } else channels
        val groups = src.map { it.group }.distinct()
        return groups.sortedWith(
            compareBy<String>(
                { !it.startsWith("TR Ulusal", ignoreCase = true) },
                { !it.startsWith("TR Haber", ignoreCase = true) },
                { !it.startsWith("TR Spor", ignoreCase = true) },
                { !it.startsWith("TR Film", ignoreCase = true) },
                { !it.startsWith("TR Belgesel", ignoreCase = true) },
                { !it.startsWith("TR Müzik", ignoreCase = true) },
                { !it.startsWith("TR ", ignoreCase = true) },
                { it.lowercase(Locale("tr")) }
            )
        )
    }

    fun findBestMatch(query: String, onlyRadio: Boolean = false): ChannelItem? {
        val normQuery = normalizeTr(query)
        if (normQuery.isBlank()) return null
        val pool = if (onlyRadio) channels.filter { it.isRadio } else channels
        if (pool.isEmpty()) return null

        return pool
            .map { ch ->
                val n = normalizeTr(ch.name)
                val trBoost = if (ch.group.startsWith("TR", ignoreCase = true)) 25 else 0
                val score = when {
                    n == normQuery -> 100 + trBoost
                    n.startsWith(normQuery) -> 80 + trBoost
                    n.contains(normQuery) -> 60 + trBoost
                    normQuery.split(" ").all { tok -> tok.length >= 2 && n.contains(tok) } -> 45 + trBoost
                    else -> 0
                }
                ch to score
            }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun normalizeTr(s: String): String = s.lowercase(Locale("tr"))
        .replace('ç', 'c').replace('ğ', 'g').replace('ı', 'i')
        .replace('ö', 'o').replace('ş', 's').replace('ü', 'u')
        .replace(Regex("""\(\d+\)"""), "")
        .replace(Regex("""[^a-z0-9 ]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun fallbackTurkishChannels(): List<ChannelItem> = listOf(
        ChannelItem("fb_trt1", "TRT 1", "https://tv-trt1.medya.trt.com.tr/master.m3u8", "TR Ulusal"),
        ChannelItem("fb_trthaber", "TRT Haber", "https://tv-trthaber.medya.trt.com.tr/master.m3u8", "TR Haber"),
        ChannelItem("fb_trtspor", "TRT Spor", "https://tv-trtspor1.medya.trt.com.tr/master.m3u8", "TR Spor"),
        ChannelItem("fb_trtbelg", "TRT Belgesel", "https://tv-trtbelgesel.medya.trt.com.tr/master.m3u8", "TR Belgesel"),
        ChannelItem("fb_trtcocuk", "TRT Çocuk", "https://tv-trtcocuk.medya.trt.com.tr/master.m3u8", "TR Çocuk"),
        ChannelItem("fb_trtmuzik", "TRT Müzik", "https://tv-trtmuzik.medya.trt.com.tr/master.m3u8", "TR Müzik"),
        ChannelItem("fb_trtworld", "TRT World", "https://tv-trtworld.medya.trt.com.tr/master.m3u8", "TR Haber")
    )
}
