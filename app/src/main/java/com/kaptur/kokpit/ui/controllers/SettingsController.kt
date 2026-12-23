package com.kaptur.kokpit.ui.controllers

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.data.Themes
import com.kaptur.kokpit.service.EzanAlarmScheduler
import com.kaptur.kokpit.service.EzanService
import com.kaptur.kokpit.ui.views.UiFactory

/**
 * Categorized Settings Screen closely matching Photos 7, 8, 9, 10:
 * Görünüm (Themes, Orientation, Split Layout, Bar/Size Sliders, Custom Logo/Signature),
 * Asistan & Ses (Wake word, User name, Gemini API Key, Male/Female Voice, Silent listening, Test),
 * Harita & Konumlar (Save Home / Work / Car, Map style),
 * TV & IPTV (mola.m3u URL, Custom M3U, Import file),
 * Namaz Vakitleri & Ezan (City, GPS, Auto-Ezan, Per-prayer toggles, Custom MP3),
 * YouTube & Medya (No driving lock, Desktop mode),
 * Android Auto & Sistem (Status, Backup JSON, Reset cards).
 */
class SettingsController(
    private val context: Context,
    private val onThemeChanged: (ThemePalette) -> Unit,
    private val onLayoutChanged: () -> Unit,
    private val onLogoChanged: () -> Unit,
    private val onToggleWakeWord: (Boolean) -> Unit,
    private val onTestGreeting: () -> Unit,
    private val onSaveCurrentSpot: (type: String, label: String) -> Unit,
    private val onPickLogoImage: () -> Unit,
    private val onPickM3uFile: () -> Unit,
    private val onPickEzanFile: () -> Unit,
    private val onRefreshData: () -> Unit,
    private val onBack: () -> Unit
) {
    private val prefs = KapturApp.instance.prefs
    private var currentTheme: ThemePalette = Themes.byId(prefs.themeId)
    private var activeCategory: String? = null
    private var contentArea: LinearLayout? = null
    private var titleLabel: TextView? = null

    fun createView(theme: ThemePalette): View {
        currentTheme = theme
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(UiFactory.dp(context, 10f), UiFactory.dp(context, 8f), UiFactory.dp(context, 10f), UiFactory.dp(context, 8f))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, UiFactory.dp(context, 8f))
        }
        header.addView(UiFactory.pillButton(context, "← Geri", theme) {
            if (activeCategory != null) {
                activeCategory = null
                render()
            } else {
                onBack()
            }
        })
        titleLabel = TextView(context).apply {
            text = "Ayarlar"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(theme.textPrimary)
            setPadding(UiFactory.dp(context, 12f), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(titleLabel)
        root.addView(header)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isVerticalScrollBarEnabled = false
        }
        contentArea = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        scroll.addView(contentArea)
        root.addView(scroll)

        render()
        return root
    }

    private fun render() {
        val area = contentArea ?: return
        area.removeAllViews()
        when (activeCategory) {
            null -> renderCategories(area)
            "gorunum" -> renderAppearance(area)
            "asistan" -> renderAssistant(area)
            "harita" -> renderMap(area)
            "tv" -> renderTv(area)
            "namaz" -> renderPrayer(area)
            "youtube" -> renderYoutube(area)
            "sistem" -> renderSystem(area)
        }
    }

    private fun renderCategories(area: LinearLayout) {
        titleLabel?.text = "Ayarlar"
        addCatRow(area, "🎨", "#2563EB", "Görünüm", "Tema (6 çeşit), ekran yönü, bölünmüş düzen, boyut ve logo/imza") {
            activeCategory = "gorunum"; render()
        }
        addCatRow(area, "🎙️", "#EA580C", "Asistan ve Ses", "Uyandırma kelimesi, adınız, Gemini API, bayan/erkek doğal ses") {
            activeCategory = "asistan"; render()
        }
        addCatRow(area, "🗺️", "#16A34A", "Harita ve Konumlar", "Ev, iş ve araba park yerleri, 3D görünüm ve hız limiti") {
            activeCategory = "harita"; render()
        }
        addCatRow(area, "📺", "#0284C7", "TV ve IPTV", "mola.m3u adresi, ek liste ekleme ve yerel M3U dosyası") {
            activeCategory = "tv"; render()
        }
        addCatRow(area, "🕌", "#059669", "Namaz Vakitleri ve Ezan", "Şehir, GPS konumu, otomatik ezan okuma ve özel ezan sesi") {
            activeCategory = "namaz"; render()
        }
        addCatRow(area, "▶️", "#DC2626", "YouTube ve Medya", "Hesap girişi, masaüstü modu ve yolculukta video izleme") {
            activeCategory = "youtube"; render()
        }
        addCatRow(area, "🚘", "#4F46E5", "Android Auto ve Sistem", "Android Auto durumu, yedekleme ve kart sıfırlama") {
            activeCategory = "sistem"; render()
        }
    }

    private fun renderAppearance(area: LinearLayout) {
        titleLabel?.text = "Görünüm & Düzen"
        addActionRow(area, "Kokpit Teması / Desen", "Seçili: ${currentTheme.name}") { showThemePicker() }
        addActionRow(area, "Ekran Yönü (Yatay / Dikey)", "Mevcut: ${orientationLabel(prefs.orientationMode)}") {
            showChoiceDialog("Ekran Yönü", listOf("auto" to "Otomatik", "landscape" to "Yatay (Araba)", "portrait" to "Dikey (Tablet/Tel)")) {
                prefs.orientationMode = it
                onLayoutChanged()
                render()
            }
        }
        addActionRow(area, "Bölünmüş Ekran Düzeni", "Mevcut: ${layoutLabel(prefs.layoutMode)}") {
            showChoiceDialog(
                "Ekran Düzeni",
                listOf(
                    "auto" to "Otomatik (Ekran oranına göre)",
                    "side" to "Kartlar Solda • Harita Sağda",
                    "stacked" to "Kartlar Üstte • Harita Altta",
                    "dashboard" to "Sadece Kartlar (Ana Kokpit)",
                    "map" to "Tam Ekran Harita"
                )
            ) {
                prefs.layoutMode = it
                onLayoutChanged()
                render()
            }
        }
        addActionRow(area, "Gezinme Çubuğu Konumu", "Mevcut: ${navPosLabel(prefs.navBarPosition)}") {
            showChoiceDialog("Gezinme Çubuğu", listOf("bottom" to "Altta", "left" to "Solda", "top" to "Üstte")) {
                prefs.navBarPosition = it
                onLayoutChanged()
                render()
            }
        }
        addSliderRow(area, "Gezinme Çubuğu Boyutu", prefs.navScale, 0.6f, 1.3f) { prefs.navScale = it; onLayoutChanged() }
        addSliderRow(area, "Kart ve Panel Boyutu", prefs.cardScale, 0.7f, 1.3f) { prefs.cardScale = it; onLayoutChanged() }
        addSliderRow(area, "Metin ve Simge Boyutu", prefs.textScale, 0.75f, 1.35f) { prefs.textScale = it; onLayoutChanged() }
        addSwitchRow(area, "Giriş Animasyonu", "Uygulama açılışında kokpit logosunu göster", prefs.introAnimation) {
            prefs.introAnimation = it
        }
        addSwitchRow(area, "Kaldığı Yerden Devam Et", "Son açılan ekran ve medyayı hatırla", prefs.resumeLastMedia) {
            prefs.resumeLastMedia = it
        }
        addTextEditRow(area, "Marka / Logo Adı", prefs.brandName) {
            prefs.brandName = it; onLogoChanged()
        }
        addTextEditRow(area, "İmza Yazısı", prefs.signatureText) {
            prefs.signatureText = it; onLogoChanged()
        }
        addActionRow(area, "Özel Logo Görseli Seç", if (prefs.customLogoUri.isNotBlank()) "Özel görsel seçili" else "Varsayılan Kaptur amblemi kullanılıyor") {
            onPickLogoImage()
        }
        if (prefs.customLogoUri.isNotBlank()) {
            addActionRow(area, "Varsayılan Logoya Dön", "Özel görseli temizle") {
                prefs.customLogoUri = ""; onLogoChanged(); render()
            }
        }
    }

    private fun renderAssistant(area: LinearLayout) {
        titleLabel?.text = "Asistan ve Ses"
        addTextEditRow(area, "Adınız (Karşılama için — örn: Halil)", prefs.userName) { prefs.userName = it }
        addTextEditRow(area, "Uyandırma Kelimesi (örn: hey kaptur / hey togg)", prefs.wakeWord) {
            prefs.wakeWord = it
            if (prefs.continuousListening) onToggleWakeWord(true)
        }
        addSwitchRow(
            area,
            "Sürekli Dinleme (Tam Kelime)",
            "Sadece tam uyandırma kelimesini duyunca aktif olur ('ka' hecesinde açılmaz)",
            prefs.continuousListening
        ) {
            prefs.continuousListening = it
            onToggleWakeWord(it)
        }
        addSwitchRow(
            area,
            "Sessiz Dinleme Yeniden Başlatma",
            "Sürekli lıkır lıkır / bip sesi çıkarmadan dinler",
            prefs.silentRestartNoBeep
        ) { prefs.silentRestartNoBeep = it }
        addTextEditRow(area, "Gemini API Anahtarı", prefs.geminiApiKey, isSecret = true) { prefs.geminiApiKey = it }
        addActionRow(
            area,
            "Asistan Sesi (Bayan / Erkek)",
            "Seçili: ${if (prefs.voiceGender == "male") "Erkek (Doğal)" else "Bayan (Doğal)"}"
        ) {
            showChoiceDialog("Asistan Sesi", listOf("female" to "Bayan (Doğal Ses)", "male" to "Erkek (Doğal Ses)")) {
                prefs.voiceGender = it
                render()
            }
        }
        addSwitchRow(
            area,
            "Gemini Doğal Yapay Zeka Sesi",
            "API anahtarı giriliyse robotik olmayan doğal ses kullanır",
            prefs.useNaturalGeminiVoice
        ) { prefs.useNaturalGeminiVoice = it }
        addActionRow(area, "▶ Karşılamayı Test Et", "Örnek: \"Merhaba ${prefs.userName.ifBlank { "Halil" }}, nasılsınız?\"") {
            onTestGreeting()
        }
    }

    private fun renderMap(area: LinearLayout) {
        titleLabel?.text = "Harita ve Konumlar"
        addActionRow(area, "🏠 Ev Konumunu Kaydet (Mevcut GPS)", prefs.getPlace("home")?.address ?: "Henüz kaydedilmedi") {
            onSaveCurrentSpot("home", "Ev"); render()
        }
        addActionRow(area, "🏢 İş Konumunu Kaydet (Mevcut GPS)", prefs.getPlace("work")?.address ?: "Henüz kaydedilmedi") {
            onSaveCurrentSpot("work", "İş"); render()
        }
        addActionRow(area, "🚗 Araba Park Yerini Kaydet (Mevcut GPS)", prefs.getPlace("car")?.address ?: "Henüz kaydedilmedi") {
            onSaveCurrentSpot("car", "Arabam"); render()
        }
        addActionRow(area, "Varsayılan Harita Görünümü", "Seçili: ${prefs.mapStyle.uppercase()}") {
            showChoiceDialog("Harita Stili", listOf("dark" to "Koyu (Gece 3D)", "light" to "Açık (Gündüz)", "sat" to "Uydu Görünümü")) {
                prefs.mapStyle = it; onLayoutChanged(); render()
            }
        }
        addTextEditRow(area, "Hız Sınırı Göstergesi (km/s)", prefs.speedLimitKmh.toString()) {
            prefs.speedLimitKmh = it.toIntOrNull()?.coerceIn(20, 200) ?: 50
        }
    }

    private fun renderTv(area: LinearLayout) {
        titleLabel?.text = "TV ve IPTV"
        addTextEditRow(area, "Ana M3U Kaynak Adresi", prefs.m3uUrl) {
            prefs.m3uUrl = it
            onRefreshData()
        }
        addActionRow(area, "Varsayılan mola.m3u Adresini Yükle", PrefsManagerInfo.MOLA) {
            prefs.m3uUrl = PrefsManagerInfo.MOLA
            onRefreshData()
            Toast.makeText(context, "mola.m3u yenileniyor...", Toast.LENGTH_SHORT).show()
            render()
        }
        addActionRow(area, "Yerel M3U Dosyası İçe Aktar", "Telefon hafızasından .m3u dosyası seç") { onPickM3uFile() }
    }

    private fun renderPrayer(area: LinearLayout) {
        titleLabel?.text = "Namaz Vakitleri ve Ezan"
        addSwitchRow(area, "GPS ile Otomatik Konum", "Vakitleri bulunduğunuz şehre göre Diyanet hesabıyla alır", prefs.prayerUseGps) {
            prefs.prayerUseGps = it; onRefreshData()
        }
        addTextEditRow(area, "Şehir (GPS kapalıysa)", prefs.prayerCity) {
            prefs.prayerCity = it; onRefreshData()
        }
        addSwitchRow(area, "Vakitlerde Ezan Oku", "Namaz vakti girdiğinde otomatik ezan başlatır", prefs.ezanEnabled) {
            prefs.ezanEnabled = it
            EzanAlarmScheduler.scheduleNextAsync(context)
        }
        listOf("İmsak", "Güneş", "Öğle", "İkindi", "Akşam", "Yatsı").forEach { name ->
            addSwitchRow(area, "$name Ezanı", "Bu vakitte sesli ezan okunsun", prefs.isPrayerEzanEnabled(name)) {
                prefs.setPrayerEzanEnabled(name, it)
                EzanAlarmScheduler.scheduleNextAsync(context)
            }
        }
        addActionRow(area, "Özel Ezan MP3 Seç", if (prefs.customEzanUri.isNotBlank()) "Özel ses seçili" else "Varsayılan ezan sesi kullanılıyor") {
            onPickEzanFile()
        }
        addActionRow(area, "▶ Ezanı Test Et", "Ezan okuma servisini şimdi dene") {
            val i = Intent(context, EzanService::class.java).putExtra(EzanService.EXTRA_PRAYER, "Test")
            context.startService(i)
        }
        addActionRow(area, "⏹ Ezanı Durdur", "Çalan ezanı hemen sustur") {
            context.startService(Intent(context, EzanService::class.java).setAction(EzanService.ACTION_STOP))
        }
    }

    private fun renderYoutube(area: LinearLayout) {
        titleLabel?.text = "YouTube ve Medya"
        addSwitchRow(
            area,
            "Yolculukta Video İzleme Engellenmesin",
            "TV, IPTV, Medya ve YouTube videoları hareket halindeyken kapanmaz",
            prefs.allowVideoWhileDriving
        ) { prefs.allowVideoWhileDriving = it }
        addSwitchRow(
            area,
            "YouTube Masaüstü Modu",
            "Geniş araç ekranları için masaüstü arayüzünü kullan",
            prefs.youtubeDesktopMode
        ) { prefs.youtubeDesktopMode = it }
    }

    private fun renderSystem(area: LinearLayout) {
        titleLabel?.text = "Android Auto ve Sistem"
        addInfoCard(
            area,
            "Android Auto Bağlantısı",
            "Kaptur Kokpit hem MediaBrowserService (Radyo/TV/Favoriler) hem de CarAppService (Harita/Ev/Araba/Namaz Vakitleri/Sesli Komut) servislerine sahiptir.\n\n" +
                "• Telefondan Android Auto ayarlarına girin\n" +
                "• En alttaki Sürüm yazısına 10 kez dokunup Geliştirici Modunu açın\n" +
                "• Sağ üst menü > Geliştirici Ayarları > \"Bilinmeyen kaynaklar\" seçeneğini işaretleyin\n" +
                "• Not: Google politikası gereği Android Auto araç arayüzünde video kısıtlanabilir; ancak uygulama içi araç ekranı/telefon modunda video kilidi yoktur."
        )
        addActionRow(area, "Ana Ekran Kartlarını Sıfırla", "Tüm kartları varsayılan sıra ve boyuta döndür") {
            prefs.resetDashboardCards()
            onLayoutChanged()
            Toast.makeText(context, "Kartlar sıfırlandı", Toast.LENGTH_SHORT).show()
        }
        addActionRow(area, "Ayar Yedeğini Göster (JSON)", "API anahtarı hariç tüm ayarları görüntüle") {
            AlertDialog.Builder(context)
                .setTitle("Yedek JSON")
                .setMessage(prefs.exportBackupJson())
                .setPositiveButton("Tamam", null)
                .show()
        }
    }

    private fun showThemePicker() {
        val names = Themes.ALL.map { it.name }.toTypedArray()
        val idx = Themes.ALL.indexOfFirst { it.id == prefs.themeId }.coerceAtLeast(0)
        AlertDialog.Builder(context)
            .setTitle("Kokpit Teması Seçin")
            .setSingleChoiceItems(names, idx) { dlg, which ->
                val chosen = Themes.ALL[which]
                prefs.themeId = chosen.id
                currentTheme = chosen
                onThemeChanged(chosen)
                dlg.dismiss()
                render()
            }
            .show()
    }

    private fun showChoiceDialog(title: String, items: List<Pair<String, String>>, onPick: (String) -> Unit) {
        val labels = items.map { it.second }.toTypedArray()
        AlertDialog.Builder(context)
            .setTitle(title)
            .setItems(labels) { _, i -> onPick(items[i].first) }
            .show()
    }

    private fun addCatRow(area: LinearLayout, emoji: String, badgeColorHex: String, title: String, desc: String, onClick: () -> Unit) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 12f), UiFactory.dp(context, 12f), UiFactory.dp(context, 14f), UiFactory.dp(context, 12f))
            background = UiFactory.glassCardBg(context, currentTheme.cardBg, currentTheme.cardStroke, 18f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiFactory.dp(context, 8f)
            }
            setOnClickListener { onClick() }
        }
        val badge = TextView(context).apply {
            text = emoji
            textSize = 20f
            gravity = Gravity.CENTER
            val sz = UiFactory.dp(context, 44f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            background = UiFactory.glassCardBg(context, Color.parseColor(badgeColorHex), Color.parseColor("#33FFFFFF"), 12f, 1f)
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 12f), 0, UiFactory.dp(context, 8f), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(context).apply { text = title; textSize = 14.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary) })
        texts.addView(TextView(context).apply { text = desc; textSize = 11.5f; setTextColor(currentTheme.textSecondary) })
        val arrow = TextView(context).apply { text = "›"; textSize = 22f; setTextColor(currentTheme.accent) }
        row.addView(badge); row.addView(texts); row.addView(arrow)
        area.addView(row)
    }

    private fun addSwitchRow(area: LinearLayout, title: String, desc: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 10f), UiFactory.dp(context, 14f), UiFactory.dp(context, 10f))
            background = UiFactory.glassCardBg(context, currentTheme.cardBg, currentTheme.cardStroke, 16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiFactory.dp(context, 7f)
            }
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(context).apply { text = title; textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary) })
        texts.addView(TextView(context).apply { text = desc; textSize = 11f; setTextColor(currentTheme.textSecondary) })
        val sw = Switch(context).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
        }
        row.addView(texts); row.addView(sw)
        area.addView(row)
    }

    private fun addActionRow(area: LinearLayout, title: String, subtitle: String, onClick: () -> Unit) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 11f), UiFactory.dp(context, 14f), UiFactory.dp(context, 11f))
            background = UiFactory.glassCardBg(context, currentTheme.cardBg, currentTheme.cardStroke, 16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiFactory.dp(context, 7f)
            }
            setOnClickListener { onClick() }
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(context).apply { text = title; textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary) })
        texts.addView(TextView(context).apply { text = subtitle; textSize = 11f; setTextColor(currentTheme.textSecondary) })
        row.addView(texts)
        row.addView(TextView(context).apply { text = "›"; textSize = 20f; setTextColor(currentTheme.accent) })
        area.addView(row)
    }

    private fun addTextEditRow(area: LinearLayout, title: String, currentValue: String, isSecret: Boolean = false, onSave: (String) -> Unit) {
        val display = if (isSecret && currentValue.isNotBlank()) "••••••••${currentValue.takeLast(4)}" else currentValue.ifBlank { "Ayarlanmadı" }
        addActionRow(area, title, display) {
            val input = EditText(context).apply { setText(currentValue) }
            AlertDialog.Builder(context)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("Kaydet") { _, _ ->
                    onSave(input.text.toString().trim())
                    render()
                }
                .setNegativeButton("İptal", null)
                .show()
        }
    }

    private fun addSliderRow(area: LinearLayout, title: String, value: Float, min: Float, max: Float, onChanged: (Float) -> Unit) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 10f), UiFactory.dp(context, 14f), UiFactory.dp(context, 10f))
            background = UiFactory.glassCardBg(context, currentTheme.cardBg, currentTheme.cardStroke, 16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiFactory.dp(context, 7f)
            }
        }
        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val lbl = TextView(context).apply {
            text = title; textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valTv = TextView(context).apply {
            text = String.format("%.2f", value); textSize = 12f; setTextColor(currentTheme.accent)
        }
        top.addView(lbl); top.addView(valTv)
        val seek = SeekBar(context).apply {
            this.max = 100
            progress = (((value - min) / (max - min)) * 100).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = min + (p / 100f) * (max - min)
                    valTv.text = String.format("%.2f", v)
                    if (fromUser) onChanged(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        box.addView(top); box.addView(seek)
        area.addView(box)
    }

    private fun addInfoCard(area: LinearLayout, title: String, body: String) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 12f), UiFactory.dp(context, 14f), UiFactory.dp(context, 12f))
            background = UiFactory.glassCardBg(context, currentTheme.cardBgAlt, currentTheme.accent, 16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiFactory.dp(context, 8f)
            }
        }
        box.addView(TextView(context).apply { text = title; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accent) })
        box.addView(TextView(context).apply { text = body; textSize = 11.5f; setTextColor(currentTheme.textSecondary); setPadding(0, UiFactory.dp(context, 4f), 0, 0) })
        area.addView(box)
    }

    private fun orientationLabel(v: String) = when (v) { "landscape" -> "Yatay"; "portrait" -> "Dikey"; else -> "Otomatik" }
    private fun layoutLabel(v: String) = when (v) { "side" -> "Yan Yana Split"; "stacked" -> "Üst-Alt Split"; "dashboard" -> "Sadece Kartlar"; "map" -> "Tam Harita"; else -> "Otomatik" }
    private fun navPosLabel(v: String) = when (v) { "left" -> "Solda"; "top" -> "Üstte"; else -> "Altta" }

    private object PrefsManagerInfo {
        const val MOLA = "https://raw.githubusercontent.com/vavvmola/tv/refs/heads/main/mola.m3u"
    }
}
