package com.kaptur.kokpit.v3

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import androidx.media3.common.MediaItem
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

internal data class RadioStation(val name: String, val stream: String)

internal suspend fun loadRadioStations(source: String): List<RadioStation> = withContext(Dispatchers.IO) {
    val connection = URL(source).openConnection()
    connection.connectTimeout = 12000
    connection.readTimeout = 20000
    val body = connection.getInputStream().bufferedReader(Charsets.UTF_8).use { it.readText() }
    val result = mutableListOf<RadioStation>()
    var title = "Radyo"
    body.lineSequence().forEach { raw ->
        val line = raw.trim()
        if (line.startsWith("#EXTINF", true)) title = line.substringAfterLast(',', "Radyo").trim().ifBlank { "Radyo" }
        else if (line.startsWith("http://") || line.startsWith("https://")) {
            result += RadioStation(title, line)
            title = "Radyo"
        }
    }
    result
}

@Composable
internal fun RadioDialog(context: Context, source: String, title: String = "RADYO • TÜRKİYE", onClose: () -> Unit) {
    val player = remember { ExoPlayer.Builder(context).build().apply { setHandleAudioBecomingNoisy(true); setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true) } }
    var stations by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var playing by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(source) {
        loading = true
        error = null
        try { stations = loadRadioStations(source); if (stations.isEmpty()) error = "Kaynakta istasyon bulunamadı." }
        catch (e: Exception) { error = "Liste alınamadı: ${e.localizedMessage ?: "Bağlantı hatası"}" }
        loading = false
    }
    DisposableEffect(player) { onDispose { player.release() } }
    Dialog(onDismissRequest = onClose) {
        Surface(color = Color(0xFF17110B), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFB653))) {
            Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).padding(14.dp)) {
                Text(title, color = Color(0xFFFFD078), fontSize = 20.sp)
                Text(playing?.let { "Çalıyor: $it" } ?: "İstasyon seç", color = Color.White, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { player.stop(); playing = null }) { Icon(Icons.Filled.Stop, null); Text("Durdur") }
                    TextButton(onClick = onClose) { Text("Kapat") }
                }
                when {
                    loading -> CircularProgressIndicator(color = Color(0xFFFFB653))
                    error != null -> Text(error!!, color = Color(0xFFFFB0A0))
                    else -> LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(stations) { station ->
                            Row(Modifier.fillMaxWidth().clickable {
                                val mediaItem = MediaItem.Builder().setUri(station.stream).apply {
                                    if (station.stream.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) {
                                        setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                                    }
                                }.build()
                                player.setMediaItem(mediaItem)
                                player.prepare()
                                player.play()
                                playing = station.name
                            }.padding(vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(station.name, color = Color.White, modifier = Modifier.weight(1f))
                                Icon(Icons.Filled.PlayArrow, null, tint = Color(0xFFFFB653))
                            }
                            HorizontalDivider(color = Color(0xFF49331D))
                        }
                    }
                }
                Text("${stations.size} istasyon", color = Color.LightGray, fontSize = 11.sp)
            }
        }
    }
}


@Composable
internal fun IptvDialog(context: Context, source: String, onClose: () -> Unit) {
    val player = remember { ExoPlayer.Builder(context).build().apply { setHandleAudioBecomingNoisy(true); setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true) } }
    var stations by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var playing by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(source) {
        loading = true
        error = null
        try {
            if (source.isBlank()) error = "Ayarlar bölümünden IPTV M3U / M3U8 adresi girin."
            else {
                stations = loadRadioStations(source)
                if (stations.isEmpty()) error = "IPTV listesinde kanal bulunamadı."
            }
        } catch (e: Exception) { error = "IPTV listesi alınamadı: ${e.localizedMessage ?: "Bağlantı hatası"}" }
        loading = false
    }
    DisposableEffect(player) { onDispose { player.release() } }
    Dialog(onDismissRequest = onClose) {
        Surface(color = Color(0xFF17110B), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFB653))) {
            Column(Modifier.fillMaxWidth().heightIn(max = 680.dp).padding(12.dp)) {
                Text("IPTV • CANLI YAYIN", color = Color(0xFFFFD078), fontSize = 20.sp)
                Text(playing ?: "Bir kanal seçin", color = Color.White, fontSize = 13.sp)
                AndroidView(
                    factory = { view -> PlayerView(view).apply { this.player = player; useController = true } },
                    update = { it.player = player },
                    modifier = Modifier.fillMaxWidth().height(210.dp)
                )
                when {
                    loading -> CircularProgressIndicator(color = Color(0xFFFFB653))
                    error != null -> Text(error!!, color = Color(0xFFFFB0A0))
                    else -> LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(stations) { station ->
                            Row(Modifier.fillMaxWidth().clickable {
                                val mediaItem = MediaItem.Builder().setUri(station.stream).apply {
                                    if (station.stream.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) {
                                        setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                                    }
                                }.build()
                                player.setMediaItem(mediaItem)
                                player.prepare()
                                player.play()
                                playing = station.name
                            }.padding(vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(station.name, color = Color.White, modifier = Modifier.weight(1f))
                                Icon(Icons.Filled.PlayArrow, null, tint = Color(0xFFFFB653))
                            }
                            HorizontalDivider(color = Color(0xFF49331D))
                        }
                    }
                }
                Text("${stations.size} kanal", color = Color.LightGray, fontSize = 11.sp)
                TextButton(onClick = { player.stop(); onClose() }) { Text("Kapat") }
            }
        }
    }
}
