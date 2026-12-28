package com.kaptur.kokpit.v3

import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import android.content.Context
import android.content.Intent
import android.net.Uri

private val Gold = Color(0xFFFF3347)
private val GoldBright = Color(0xFFFF6675)
private val Ink = Color(0xFF080609)
private val Panel = Color(0xFF180B10)

class MainActivity : ComponentActivity() {
    var speedKmh by mutableFloatStateOf(0f)
    private var speedLocationManager: LocationManager? = null
    private val locationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) startSpeedUpdates()
    }
    private val speedListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            speedKmh = if (location.hasSpeed()) (location.speed * 3.6f).coerceAtLeast(0f) else 0f
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = 5894 or 1024 or 512
        setContent { KapturDashboard(this, speedKmh) }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) startSpeedUpdates()
        else locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    @Suppress("MissingPermission")
    private fun startSpeedUpdates() {
        try {
            val manager = getSystemService(LOCATION_SERVICE) as LocationManager
            speedLocationManager = manager
            val hasFine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val preferred = if (hasFine) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
            val provider = if (manager.isProviderEnabled(preferred)) preferred else LocationManager.NETWORK_PROVIDER
            manager.getLastKnownLocation(provider)?.let { speedListener.onLocationChanged(it) }
            manager.requestLocationUpdates(provider, 1000L, 0f, speedListener)
        } catch (_: Exception) { speedKmh = 0f }
    }
    override fun onDestroy() {
        speedLocationManager?.removeUpdates(speedListener)
        super.onDestroy()
    }
}

@Composable
private fun KapturDashboard(context: Context, speedKmh: Float) {
    val prefs = remember { context.getSharedPreferences("cockpit", Context.MODE_PRIVATE) }
    var user by remember { mutableStateOf(prefs.getString("user", "") ?: "") }
    var brand by remember { mutableStateOf(prefs.getString("brand", "KAPTUR") ?: "KAPTUR") }
    var city by remember { mutableStateOf(prefs.getString("city", "Denizli") ?: "Denizli") }
    var api by remember { mutableStateOf(prefs.getString("gemini_key", "") ?: "") }
    var voice by remember { mutableStateOf(prefs.getString("voice", "Kadın") ?: "Kadın") }
    var source by remember { mutableStateOf(prefs.getString("radio_source", "https://all.api.radio-browser.info/m3u/stations/search?countrycode=TR&order=votes&reverse=true&hidebroken=true&limit=950") ?: "") }
    var iptvSource by remember { mutableStateOf(prefs.getString("iptv_source", "") ?: "") }
    var page by remember { mutableStateOf("Ana Menü") }
    var clock by remember { mutableStateOf(SimpleDateFormat("HH:mm:ss", Locale("tr", "TR")).format(Date())) }
    LaunchedEffect(Unit) { while (true) { clock = SimpleDateFormat("HH:mm:ss", Locale("tr", "TR")).format(Date()); delay(1000) } }
    var showSettings by remember { mutableStateOf(false) }
    var showRadio by remember { mutableStateOf(false) }
    var showIptv by remember { mutableStateOf(false) }
    var showAssistant by remember { mutableStateOf(false) }
    var showCityInfo by remember { mutableStateOf(false) }
    var showWebMedia by remember { mutableStateOf(false) }
    var webMediaQuery by remember { mutableStateOf("") }
    val cfg = LocalConfiguration.current
    val landscape = cfg.screenWidthDp > cfg.screenHeightDp
    val navItems = listOf("Ana Menü", "Radyo", "TV", "Navigasyon", "Medya", "Ayarlar", "Sesli Asistan")
    val tiles = listOf(
        Triple("TV", "Canlı Yayın", Icons.Filled.Tv),
        Triple("Radyo", "Online FM", Icons.Filled.Radio),
        Triple("YouTube", "Video", Icons.Filled.PlayCircle),
        Triple("YouTube Müzik", "Müzik Listeleri", Icons.Filled.MusicNote),
        Triple("IPTV", "Listeniz", Icons.Filled.Satellite),
        Triple("Medya", "Cihaz İçi Video & Müzik", Icons.Filled.Movie),
        Triple("Hava Durumu", "Hava durumu", Icons.Filled.Cloud),
        Triple("Namaz Vakitleri", "Günlük vakitler", Icons.Filled.AccessTime)
    )
    MaterialTheme(colorScheme = darkColorScheme(primary = Gold, background = Ink, surface = Panel)) {
        Box(Modifier.fillMaxSize().background(Ink).padding(5.dp)) {
            Column(Modifier.fillMaxSize()) {
                Header(brand, clock, user, speedKmh)
                Spacer(Modifier.height(6.dp))
                if (landscape) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        NavigationRail(navItems, page, { page = it; if (it == "Ayarlar") showSettings = true; if (it == "Radyo") showRadio = true; if (it == "TV" || it == "IPTV") showIptv = true; if (it == "Sesli Asistan") showAssistant = true; if (it == "Navigasyon") openExternal(context, "Navigasyon", city); if (it == "YouTube") { webMediaQuery = ""; showWebMedia = true }; if (it == "YouTube Müzik") { webMediaQuery = "music"; showWebMedia = true } }, Modifier.width(65.dp).fillMaxHeight())
                        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                HeroPanel("MEDYA GÖSTERİM ALANI", Modifier.weight(1f), speedKmh) {
                                    Text("🚘", fontSize = 64.sp)
                                    Text("RADYO  •  89.5 MHz", color = GoldBright, fontWeight = FontWeight.Bold)
                                    Text("◀     Ⅱ     ▶", color = Color.White, fontSize = 22.sp)
                                }
                                HeroPanel("NAVİGASYON", Modifier.weight(1f), speedKmh) {
                                    Text("🧭", fontSize = 60.sp)
                                    Text("Navigasyon", fontSize = 27.sp, fontWeight = FontWeight.Bold)
                                    Text("Yol tarifi ve harita", color = Color.LightGray)
                                }
                            }
                            TileGrid(tiles, landscape = true) { page = it; if (it == "Radyo") showRadio = true; if (it == "TV" || it == "IPTV") showIptv = true; if (it == "Hava Durumu" || it == "Namaz Vakitleri") showCityInfo = true; if (it == "Sesli Asistan") showAssistant = true; if (it == "Navigasyon") openExternal(context, "Navigasyon", city); if (it == "YouTube") { webMediaQuery = ""; showWebMedia = true }; if (it == "YouTube Müzik") { webMediaQuery = "music"; showWebMedia = true } }
                        }
                    }
                } else {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NavigationRail(navItems, page, { page = it; if (it == "Ayarlar") showSettings = true; if (it == "Radyo") showRadio = true; if (it == "TV" || it == "IPTV") showIptv = true; if (it == "Sesli Asistan") showAssistant = true; if (it == "Navigasyon") openExternal(context, "Navigasyon", city); if (it == "YouTube") { webMediaQuery = ""; showWebMedia = true }; if (it == "YouTube Müzik") { webMediaQuery = "music"; showWebMedia = true } }, Modifier.width(57.dp).fillMaxHeight())
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            HeroPanel("MEDYA GÖSTERİM ALANI", Modifier.weight(1f), speedKmh) {
                                Text("🚘", fontSize = 54.sp)
                                Text("RADYO  •  89.5 MHz", color = GoldBright, fontWeight = FontWeight.Bold)
                                Text("◀     Ⅱ     ▶", color = Color.White, fontSize = 20.sp)
                            }
                            HeroPanel("NAVİGASYON", Modifier.weight(1f), speedKmh) {
                                Text("🧭", fontSize = 54.sp)
                                Text("Navigasyon", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                Text("Harita ve rota", color = Color.LightGray)
                            }
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    TileGrid(tiles, landscape = false) { page = it; if (it == "Radyo") showRadio = true; if (it == "TV" || it == "IPTV") showIptv = true; if (it == "Hava Durumu" || it == "Namaz Vakitleri") showCityInfo = true; if (it == "Sesli Asistan") showAssistant = true; if (it == "Navigasyon") openExternal(context, "Navigasyon", city); if (it == "YouTube") { webMediaQuery = ""; showWebMedia = true }; if (it == "YouTube Müzik") { webMediaQuery = "music"; showWebMedia = true } }
                }
            }
        }
    }
    if (showRadio) RadioDialog(context, source, "RADYO • TÜRKİYE") { showRadio = false }
    if (showIptv) IptvDialog(context, iptvSource) { showIptv = false }
    if (showAssistant) AssistantDialog(context, api, voice, user, onOpenYouTube = { command -> webMediaQuery = command; showWebMedia = true }) { showAssistant = false }
    if (showCityInfo) CityInfoDialog(city) { showCityInfo = false }
    if (showWebMedia) WebMediaDialog(initialQuery = webMediaQuery, onClose = { showWebMedia = false })
    if (showSettings) Dialog(onDismissRequest = { showSettings = false }) {
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, Gold)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("KOKPİT AYARLARI", color = GoldBright, fontWeight = FontWeight.Black, fontSize = 20.sp)
                SettingField("Kullanıcı adı", user) { user = it; prefs.edit().putString("user", it).apply() }
                SettingField("Araç markası / adı", brand) { brand = it; prefs.edit().putString("brand", it).apply() }
                SettingField("Şehir (hava ve namaz)", city) { city = it; prefs.edit().putString("city", it).apply() }
                SettingField("Gemini API anahtarı", api) { api = it; prefs.edit().putString("gemini_key", it).apply() }
                Text("Doğal ses", color = Gold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Kadın", "Erkek").forEach { v -> FilterChip(selected = voice == v, onClick = { voice = v; prefs.edit().putString("voice", v).apply() }, label = { Text(v) }) }
                }
                SettingField("Radyo M3U kaynağı", source) { source = it; prefs.edit().putString("radio_source", it).apply() }
                SettingField("IPTV M3U / M3U8 adresi", iptvSource) { iptvSource = it; prefs.edit().putString("iptv_source", it).apply() }
                Text("Ekran yönü: Sistem / Otomatik", color = Color.LightGray)
                Button(onClick = { showSettings = false }, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text("Kaydet ve Kapat") }
            }
        }
    }
}

@Composable private fun Header(brand: String, clock: String, user: String, speedKmh: Float) {
    Row(Modifier.fillMaxWidth().height(55.dp).border(1.dp, Gold, RoundedCornerShape(12.dp)).background(Panel, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("✦", color = GoldBright, fontSize = 27.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) { Text(brand, color = GoldBright, fontWeight = FontWeight.Black, fontSize = 18.sp); Text("Kokpit", color = Color.White, fontSize = 11.sp) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(speedKmh.toInt().toString(), color = Color(0xFF59BFFF), fontSize = 23.sp, fontWeight = FontWeight.Black); Text("km/h", color = Color(0xFF59BFFF), fontSize = 9.sp) }
        SpeedDial(speedKmh, Modifier.size(43.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1.5f)) { Text("▮▮▮▮▮▮▮▮▮▮▮▮▮▮▮", color = Gold, fontSize = 11.sp); Text("0     40     80    120    160    200    240", color = Color.LightGray, fontSize = 8.sp) }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) { Text(clock, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold); Text(if (user.isBlank()) SimpleDateFormat("d MMMM EEEE", Locale("tr", "TR")).format(Date()) else "Merhaba, $user", color = Color.LightGray, fontSize = 9.sp) }
    }
}


@Composable private fun SpeedDial(speedKmh: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        drawArc(Gold, 135f, 270f, false, style = Stroke(size.minDimension * 0.09f))
        for (i in 0..12) {
            val angle = Math.toRadians(135.0 + i * 270.0 / 12.0)
            val inner = size.minDimension * 0.32f
            val outer = size.minDimension * 0.43f
            drawLine(Color.White.copy(alpha = 0.85f),
                androidx.compose.ui.geometry.Offset(center.x + kotlin.math.cos(angle).toFloat() * inner, center.y + kotlin.math.sin(angle).toFloat() * inner),
                androidx.compose.ui.geometry.Offset(center.x + kotlin.math.cos(angle).toFloat() * outer, center.y + kotlin.math.sin(angle).toFloat() * outer), 1.1f)
        }
        val speedRatio = (speedKmh / 240f).coerceIn(0f, 1f)
        val needleAngle = Math.toRadians(135.0 + speedRatio * 270.0)
        val needleLength = size.minDimension * 0.34f
        val needleEnd = androidx.compose.ui.geometry.Offset(
            center.x + kotlin.math.cos(needleAngle).toFloat() * needleLength,
            center.y + kotlin.math.sin(needleAngle).toFloat() * needleLength
        )
        drawLine(Color(0xFFFF5B4D), center, needleEnd, size.minDimension * 0.045f)
        drawCircle(GoldBright, size.minDimension * 0.06f, center)
    }
}

@Composable private fun NavigationRail(items: List<String>, selected: String, onPick: (String) -> Unit, modifier: Modifier) {
    Column(modifier.border(1.dp, Gold, RoundedCornerShape(14.dp)).background(Panel, RoundedCornerShape(14.dp)).padding(vertical = 5.dp), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
        val icons = listOf(Icons.Filled.Dashboard, Icons.Filled.Radio, Icons.Filled.Tv, Icons.Filled.Navigation, Icons.Filled.Movie, Icons.Filled.Settings, Icons.Filled.Mic)
        items.forEachIndexed { i, item ->
            Column(Modifier.clickable { onPick(item) }.padding(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icons[i], null, tint = if (selected == item) GoldBright else Gold, modifier = Modifier.size(23.dp))
                Text(item, color = Color.White, fontSize = 8.sp, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
        Icon(Icons.Filled.PowerSettingsNew, null, tint = Color.Red, modifier = Modifier.size(29.dp))
    }
}

@Composable private fun HeroPanel(title: String, modifier: Modifier, speedKmh: Float, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.border(2.dp, Gold, RoundedCornerShape(17.dp)).background(Brush.linearGradient(listOf(Color(0xFF3A101A), Color(0xFF190A10), Color.Black)), RoundedCornerShape(17.dp)).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
        Text(title, color = GoldBright, fontWeight = FontWeight.Black, fontSize = 17.sp, textAlign = TextAlign.Center)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) { content() } }
        Text("${speedKmh.toInt()} km/h", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable private fun TileGrid(tiles: List<Triple<String,String,androidx.compose.ui.graphics.vector.ImageVector>>, landscape: Boolean, onPick: (String) -> Unit) {
    val columns = if (landscape) 8 else 4
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        tiles.chunked(columns).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                line.forEach { tile ->
                    Column(Modifier.weight(1f).height(if (landscape) 105.dp else 112.dp).border(1.5.dp, Gold, RoundedCornerShape(13.dp)).background(Panel, RoundedCornerShape(13.dp)).clickable { onPick(tile.first) }.padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(tile.third, null, tint = GoldBright, modifier = Modifier.size(if (landscape) 27.dp else 31.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(tile.first, color = Color.White, fontSize = if (landscape) 10.sp else 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
                        Text(tile.second, color = Color.LightGray, fontSize = 8.sp, textAlign = TextAlign.Center, maxLines = 1)
                    }
                }
                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable private fun SettingField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, color = GoldBright) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedLabelColor = GoldBright,
            unfocusedLabelColor = Color(0xFFD6C8CC),
            cursorColor = GoldBright,
            focusedBorderColor = GoldBright,
            unfocusedBorderColor = Color(0xFFB58A94),
            focusedContainerColor = Color(0xFF30232A),
            unfocusedContainerColor = Color(0xFF30232A)
        )
    )
}


private fun openExternal(context: Context, item: String, city: String) {
    val uri = when (item) {
        "Navigasyon" -> Uri.parse("google.navigation:q=" + Uri.encode(city) + "&mode=d")
        "YouTube" -> Uri.parse("https://www.youtube.com/")
        "YouTube Müzik" -> Uri.parse("https://music.youtube.com/")
        else -> return
    }
    val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { context.startActivity(intent) }
    catch (_: Exception) {
        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(city)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(fallback) } catch (_: Exception) {}
    }
}
