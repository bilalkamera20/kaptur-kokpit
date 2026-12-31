package com.kaptur.kokpit.ui.controllers

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.KeyEvent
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
import com.kaptur.kokpit.service.EzanMakams
import com.kaptur.kokpit.service.EzanService
import com.kaptur.kokpit.ui.views.UiFactory

/**
 * Categorized Settings Screen with custom DARK cockpit dialogs (never white-on-white!),
 * Gemini API diagnostic test, installed Turkish TTS voice picker, steering-wheel/media key
 * capture & test, authentic Turkish makam ezan preview, and wake word debug readout.
 */
class SettingsController(
    private val context: Context,
    private val onThemeChanged: (ThemePalette) -> Unit,
    private val onLayoutChanged: () -> Unit,
    private val onLogoChanged: () -> Unit,
    private val onToggleWakeWord: (Boolean) -> Unit,
    private val onTestGreeting: () -> Unit,
    private val onTestGeminiApi: (onResult: (Boolean, String) -> Unit) -> Unit,
    private val getInstalledTurkishVoices: () -> List<String>,
    private val onRequestKeyCapture: (listener: ((Int) -> Unit)?) -> Unit,
    private val onSaveCurrentSpot: (type: String, label: String) -> Unit,
    private val onPickLogoImage: () -> Unit,
    private val onPickHeroImage: () -> Unit,
    private val onPickM3uFile: () -> Unit,
    private val onPickEzanFile: () -> Unit,
    private val onRefreshData: () -> Unit,
    private val onGreetingChanged: () -> Unit,
    private val onShortcutSettingsChanged: () -> Unit,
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
            setPadding(UiFactory.dp(context, 10f), UiFactory.dp(context, 6f), UiFactory.dp(context, 10f), UiFactory.dp(context, 6f))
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
        addCatRow(area, "🎨", "#2563EB", "Görünüm", "Tema (${Themes.ALL.size} çeşit), ekran yönü, bölünmüş düzen, boyut ve logo/imza") { activeCategory = "gorunum"; render() }
        addCatRow(area, "🎙️", "#EA580C", "Asistan ve Ses", "Uyandırma kelimesi, Gemini API test, bayan/erkek ses ve direksiyon tuşu") { activeCategory = "asistan"; render() }
        addCatRow(area, "🗺️", "#16A34A", "Harita ve Konumlar", "Ev, iş ve araba park yerleri, 3D görünüm ve hız limiti") { activeCategory = "harita"; render() }
        addCatRow(area, "📺", "#0284C7", "TV ve IPTV", "mola.m3u adresi, ek liste ekleme ve yerel M3U dosyası") { activeCategory = "tv"; render() }
        addCatRow(area, "🕌", "#059669", "Namaz Vakitleri ve Ezan", "5 vakit makam ezanları (Sabâ, Rast, Hicaz, Segâh, Uşşak)") { activeCategory = "namaz"; render() }
        addCatRow(area, "▶️", "#DC2626", "YouTube ve Medya", "Hesap girişi, masaüstü modu ve yolculukta video izleme") { activeCategory = "youtube"; render() }
        addCatRow(area, "🚘", "#4F46E5", "Android Auto ve Sistem", "Android Auto durumu, yedekleme ve kart sıfırlama") { activeCategory = "sistem"; render() }
    }

    private fun renderAppearance(area: LinearLayout) {
        titleLabel?.text = "Görünüm & Düzen"
        addActionRow(area, "Kokpit Teması / Desen", "Seçili: ${currentTheme.name}") { showThemePicker() }
        addActionRow(area, "Ekran Yönü (Yatay / Dikey)", "Mevcut: ${orientationLabel(prefs.orientationMode)}") {
            showDarkChoiceDialog("Ekran Yönü", listOf("auto" to "Otomatik", "landscape" to "Yatay (Araba)", "portrait" to "Dikey (Tablet/Tel)")) {
                prefs.orientationMode = it; onLayoutChanged(); render()
            }
        }
        addActionRow(area, "Bölünmüş Ekran Düzeni", "Mevcut: ${layoutLabel(prefs.layoutMode)}") {
            showDarkChoiceDialog(
                "Ekran Düzeni",
                listOf(
                    "cockpit_home" to "Dinamik Vektör Kokpit (Bakır Düzeni - Önerilen)",
                    "auto" to "Otomatik (Dinamik Vektör Kokpit)",
                    "side" to "Solda Kartlar • Sağda Medya + Harita",
                    "kokpit" to "BMW Live / M Kokpit (Kavisli Çift Kadran)",
                    "stacked" to "Üstte Medya • Altta Harita",
                    "dashboard" to "Sadece Üst Medya + Alt Kartlar",
                    "map" to "Tam Ekran Harita"
                )
            ) { prefs.layoutMode = it; onLayoutChanged(); render() }
        }
        addSliderRow(area, "Gezinme Çubuğu Boyutu", prefs.navScale, 0.6f, 1.3f) { prefs.navScale = it; onLayoutChanged() }
        addSliderRow(area, "Kart ve Panel Boyutu", prefs.cardScale, 0.7f, 1.3f) { prefs.cardScale = it; onLayoutChanged() }
        addSliderRow(area, "Metin ve Simge Boyutu", prefs.textScale, 0.75f, 1.35f) { prefs.textScale = it; onLayoutChanged() }
        addSwitchRow(area, "Giriş Animasyonu", "Uygulama açılışında kokpit logosunu göster", prefs.introAnimation) { prefs.introAnimation = it }
        addSwitchRow(area, "Kaldığı Yerden Devam Et", "Son açılan ekran ve medyayı hatırla", prefs.resumeLastMedia) { prefs.resumeLastMedia = it }
        addTextEditRow(area, "Marka / Logo Adı", prefs.brandName) { prefs.brandName = it; onLogoChanged() }
        addTextEditRow(area, "İmza Yazısı (isteğe bağlı)", prefs.signatureText) { prefs.signatureText = it; onLogoChanged() }
        addActionRow(area, "Özel Logo Görseli Seç", if (prefs.customLogoUri.isNotBlank()) "Özel görsel seçili" else "Varsayılan Captur logosu") { onPickLogoImage() }
        addActionRow(area, "Ana Ekran Fotoğrafı", if (prefs.homeHeroImageUri.isNotBlank()) "Fotoğraf seçili — değiştirmek için dokunun" else "Gömülü Captur fotoğrafı kullanılıyor — değiştirmek için dokunun") { onPickHeroImage() }
        addTextEditRow(area, "Fotoğraf Üstü Karşılama Yazısı (isteğe bağlı)", prefs.homeGreetingText) {
            prefs.homeGreetingText = it
            onGreetingChanged()
        }
        val greetingColorLabel = if (prefs.homeGreetingColor == Int.MIN_VALUE) "Tema rengini kullan" else String.format("#%06X", 0xFFFFFF and prefs.homeGreetingColor)
        addActionRow(area, "Karşılama Yazısı Rengi", greetingColorLabel) {
            showDarkChoiceDialog(
                "Karşılama yazısı rengi",
                listOf(
                    "theme" to "Tema rengi (varsayılan)",
                    "#FFFFFF" to "Beyaz",
                    "#FFD166" to "Altın sarısı",
                    "#5EEAD4" to "Turkuaz",
                    "#FF8FA3" to "Pembe"
                )
            ) { choice ->
                prefs.homeGreetingColor = if (choice == "theme") Int.MIN_VALUE else Color.parseColor(choice)
                onGreetingChanged()
                render()
            }
        }
        addSliderRow(area, "Karşılama Yazısı Boyutu", prefs.homeGreetingSizeScale, 0.7f, 1.6f) {
            prefs.homeGreetingSizeScale = it
            onGreetingChanged()
        }
        addSwitchRow(area, "Kısayol Menüsü Kullanılsın", "Kapalıysa ekranda yalnızca açma tutamacı kalır", prefs.shortcutPanelEnabled) {
            prefs.shortcutPanelEnabled = it
            onShortcutSettingsChanged()
        }
        addSwitchRow(area, "Kısayollar Boşta Otomatik Gizlensin", "Kullanılmadığında birkaç saniye sonra daralıp menü tutamacına dönüşür", prefs.shortcutAutoHide) {
            prefs.shortcutAutoHide = it
            onShortcutSettingsChanged()
        }
        if (prefs.customLogoUri.isNotBlank()) {
            addActionRow(area, "Varsayılan Logoya Dön", "Özel görseli temizle") { prefs.customLogoUri = ""; onLogoChanged(); render() }
        }
    }

    private fun renderAssistant(area: LinearLayout) {
        titleLabel?.text = "Asistan ve Ses"
        addTextEditRow(area, "Adınız (Karşılama — örn: Halil)", prefs.userName) {
            prefs.userName = it
            onGreetingChanged()
        }
        addTextEditRow(area, "Uyandırma Kelimesi (örn: kaptur / hey kaptur / togg)", prefs.wakeWord) {
            prefs.wakeWord = it
            if (!prefs.continuousListening) {
                prefs.continuousListening = true
                onToggleWakeWord(true)
            } else {
                onToggleWakeWord(true)
            }
            Toast.makeText(context, "Uyandırma kelimesi kaydedildi & sürekli dinleme açıldı", Toast.LENGTH_SHORT).show()
        }
        addSwitchRow(
            area,
            "Sürekli Dinleme (Tam Kelime)",
            "Son duyulan: ${prefs.lastHeardDebug.ifBlank { "Henüz yok" }}",
            prefs.continuousListening
        ) {
            prefs.continuousListening = it
            onToggleWakeWord(it)
            render()
        }
        addSwitchRow(
            area,
            "Medya Çalarken Sürekli Dinlemeyi Duraklat",
            "TV/Radyo/YouTube açıkken 'dink din' sesi ve yayın kesilmesini önler",
            prefs.pauseWakeWhileMediaPlaying
        ) { prefs.pauseWakeWhileMediaPlaying = it }
        addSwitchRow(
            area,
            "Sessiz Dinleme Yeniden Başlatma",
            "Sürekli lıkır lıkır / bip sesi çıkarmadan dinler",
            prefs.silentRestartNoBeep
        ) { prefs.silentRestartNoBeep = it }
        addSwitchRow(
            area,
            "Telefon / Araç Kendi Sesli Asistanını Kullan",
            "Kapalıysa uygulama içi mikrofon ve kendi doğal sesi kullanılır (Gemini popup açılmaz)",
            prefs.useExternalVoiceAssistant
        ) { prefs.useExternalVoiceAssistant = it }

        addTextEditRow(area, "Gemini API Anahtarı (AIza...)", prefs.geminiApiKey, isSecret = true) { prefs.geminiApiKey = it }
        addActionRow(area, "🔌 Gemini API Anahtarını Test Et", "Bağlantı ve HTTP durumunu şimdi kontrol et") {
            Toast.makeText(context, "Gemini API test ediliyor...", Toast.LENGTH_SHORT).show()
            onTestGeminiApi { _, msg ->
                showDarkInfoDialog("Gemini API Test Sonucu", msg)
            }
        }
        addActionRow(
            area,
            "Asistan Sesi (Bayan / Erkek)",
            "Seçili: ${if (prefs.voiceGender == "male") "Erkek (Kalın & Doğal)" else "Bayan (İnce & Doğal)"}"
        ) {
            showDarkChoiceDialog("Asistan Sesi", listOf("female" to "Bayan (Doğal Ses)", "male" to "Erkek (Doğal Ses)")) {
                prefs.voiceGender = it
                render()
            }
        }
        addActionRow(
            area,
            "Cihaz Türkçe Ses Seçimi",
            prefs.androidTtsVoiceName.ifBlank { "Otomatik (Cinsiyete göre seç)" }
        ) {
            val voices = getInstalledTurkishVoices()
            if (voices.isEmpty()) {
                showDarkInfoDialog("Türkçe Sesler", "Cihazda yüklü ekstra Türkçe TTS sesi bulunamadı. Erkek/Bayan ton farkı otomatik uygulanıyor.")
            } else {
                val items = listOf("" to "Otomatik") + voices.map { it to it }
                showDarkChoiceDialog("Cihaz Türkçe Sesleri", items) { prefs.androidTtsVoiceName = it; render() }
            }
        }
        addSwitchRow(
            area,
            "Gemini Doğal Yapay Zeka Sesi",
            "API anahtarı çalışıyorsa Gemini TTS kullanır, yoksa cihaz Türkçe sesine geçer",
            prefs.useNaturalGeminiVoice
        ) { prefs.useNaturalGeminiVoice = it }
        addActionRow(area, "▶ Karşılamayı Test Et", "\"Merhaba ${prefs.userName.ifBlank { "Halil" }}, nasılsınız?\"") {
            onTestGreeting()
        }

        // Steering wheel / media button activation!
        val keyLabel = KeyEvent.keyCodeToString(prefs.mediaButtonTriggerKeyCode).removePrefix("KEYCODE_")
        addActionRow(
            area,
            "🚘 Araç Medya Tuşu Tıklama Sayısı",
            when (prefs.mediaButtonTriggerClicks) {
                0 -> "Kapalı"
                1 -> "1x Tıkla ($keyLabel)"
                2 -> "2x Peş Peşe Tıkla ($keyLabel)"
                else -> "${prefs.mediaButtonTriggerClicks}x Peş Peşe Tıkla ($keyLabel)"
            }
        ) {
            showDarkChoiceDialog(
                "Medya Tuşu Tetikleme",
                listOf("0" to "Kapalı", "1" to "1x Tek Tıkla", "2" to "2x Peş Peşe Tıkla (Önerilen)", "3" to "3x Peş Peşe Tıkla")
            ) { prefs.mediaButtonTriggerClicks = it.toInt(); render() }
        }
        addActionRow(
            area,
            "🎯 Araç / Direksiyon Tuşu Yakala ve Kaydet",
            "Mevcut tuş: $keyLabel (${prefs.mediaButtonTriggerKeyCode}) • Test etmek için dokunun"
        ) { showKeyCaptureDialog() }
    }

    private fun showKeyCaptureDialog() {
        var capturedCode = prefs.mediaButtonTriggerKeyCode
        val infoTv = TextView(context).apply {
            text = "Şimdi aracınızın direksiyon/medya tuşuna veya ses tuşuna basın...\n\nMevcut: ${KeyEvent.keyCodeToString(capturedCode)} ($capturedCode)"
            setTextColor(Color.parseColor("#F5F7FC"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(UiFactory.dp(context, 16f), UiFactory.dp(context, 18f), UiFactory.dp(context, 16f), UiFactory.dp(context, 18f))
        }
        val dlg = AlertDialog.Builder(context)
            .setTitle("Tuş Yakala & Test Et")
            .setView(infoTv)
            .setPositiveButton("Kaydet") { _, _ ->
                onRequestKeyCapture(null)
                prefs.mediaButtonTriggerKeyCode = capturedCode
                Toast.makeText(context, "Tuş kaydedildi: ${KeyEvent.keyCodeToString(capturedCode)}", Toast.LENGTH_SHORT).show()
                render()
            }
            .setNegativeButton("İptal") { _, _ -> onRequestKeyCapture(null) }
            .setOnCancelListener { onRequestKeyCapture(null) }
            .show()
        tintDialogDark(dlg)

        onRequestKeyCapture { code ->
            capturedCode = code
            infoTv.text = "Algılanan tuş ✓\n\n${KeyEvent.keyCodeToString(code)} (Kod: $code)\n\nKaydetmek için 'Kaydet' düğmesine basın."
        }
    }

    private fun renderMap(area: LinearLayout) {
        titleLabel?.text = "Harita ve Konumlar"
        addActionRow(area, "🏠 Ev Konumunu Kaydet (Mevcut GPS)", prefs.getPlace("home")?.address ?: "Henüz kaydedilmedi") { onSaveCurrentSpot("home", "Ev"); render() }
        addActionRow(area, "🏢 İş Konumunu Kaydet (Mevcut GPS)", prefs.getPlace("work")?.address ?: "Henüz kaydedilmedi") { onSaveCurrentSpot("work", "İş"); render() }
        addActionRow(area, "🚗 Araba Park Yerini Kaydet (Mevcut GPS)", prefs.getPlace("car")?.address ?: "Henüz kaydedilmedi") { onSaveCurrentSpot("car", "Arabam"); render() }
        addActionRow(area, "Varsayılan Harita Görünümü", "Seçili: ${prefs.mapStyle.uppercase()}") {
            showDarkChoiceDialog("Harita Stili", listOf("dark" to "Koyu (Gece 3D • Ücretsiz)", "light" to "Açık (OpenStreetMap)", "sat" to "Uydu Görünümü")) {
                prefs.mapStyle = it; onLayoutChanged(); render()
            }
        }
        addTextEditRow(area, "Hız Sınırı Göstergesi (km/s)", prefs.speedLimitKmh.toString()) {
            prefs.speedLimitKmh = it.toIntOrNull()?.coerceIn(20, 200) ?: 50
        }
    }

    private fun renderTv(area: LinearLayout) {
        titleLabel?.text = "TV ve IPTV"
        addTextEditRow(area, "Ana M3U Kaynak Adresi", prefs.m3uUrl) { prefs.m3uUrl = it; onRefreshData() }
        addActionRow(area, "Varsayılan mola.m3u Adresini Yükle", MOLA_URL) {
            prefs.m3uUrl = MOLA_URL; onRefreshData(); Toast.makeText(context, "mola.m3u yenileniyor...", Toast.LENGTH_SHORT).show(); render()
        }
        addActionRow(area, "Yerel M3U Dosyası İçe Aktar", "Telefon hafızasından .m3u dosyası seç") { onPickM3uFile() }
    }

    private fun renderPrayer(area: LinearLayout) {
        titleLabel?.text = "Namaz Vakitleri ve Ezan"
        addSwitchRow(area, "GPS ile Otomatik Konum", "Vakitleri Diyanet hesabıyla alır", prefs.prayerUseGps) { prefs.prayerUseGps = it; onRefreshData() }
        addTextEditRow(area, "Şehir (GPS kapalıysa)", prefs.prayerCity) { prefs.prayerCity = it; onRefreshData() }
        addSwitchRow(area, "Vakitlerde Ezan Oku", "Namaz vakti girdiğinde otomatik ezan başlatır", prefs.ezanEnabled) {
            prefs.ezanEnabled = it; EzanAlarmScheduler.scheduleNextAsync(context)
        }
        addSwitchRow(area, "Uygulama Kapalıyken Ezan Okunmasın", "Tamamen çıkış yapıldığında arka planda ezan çalmaz", prefs.ezanOnlyWhileAppOpen) {
            prefs.ezanOnlyWhileAppOpen = it
            if (it && prefs.appExplicitlyClosed) EzanAlarmScheduler.cancel(context)
        }
        addSwitchRow(area, "Vakitlere Göre Değişik Makamlar", "Sabâ (Sabah), Rast (Öğle), Hicaz (İkindi), Segâh (Akşam), Uşşak (Yatsı)", prefs.ezanMakamEnabled) {
            prefs.ezanMakamEnabled = it
        }
        EzanMakams.ALL.forEach { m ->
            addSwitchRow(area, "${m.prayer} • ${m.makamName}", "Bu vakitte otomatik okunsun", prefs.isPrayerEzanEnabled(m.prayer)) {
                prefs.setPrayerEzanEnabled(m.prayer, it); EzanAlarmScheduler.scheduleNextAsync(context)
            }
            addActionRow(area, "   ▶ ${m.prayer} Ezanını Dinle (${m.makamName})", "Ön izleme başlat") {
                context.startService(Intent(context, EzanService::class.java).putExtra(EzanService.EXTRA_PRAYER, m.prayer))
            }
        }
        addActionRow(area, "Özel Ezan MP3 Seç (Genel)", if (prefs.customEzanUri.isNotBlank()) "Özel ses seçili" else "Doğal makam sesleri aktif") { onPickEzanFile() }
        addActionRow(area, "⏹ Ezanı Durdur", "Çalan ezanı hemen sustur") {
            context.startService(Intent(context, EzanService::class.java).setAction(EzanService.ACTION_STOP))
        }
    }

    private fun renderYoutube(area: LinearLayout) {
        titleLabel?.text = "YouTube ve Medya"
        addSwitchRow(area, "Yolculukta Video İzleme Engellenmesin", "TV, IPTV, Medya ve YouTube hareket halinde kapanmaz", prefs.allowVideoWhileDriving) {
            prefs.allowVideoWhileDriving = it
        }
        addSwitchRow(area, "YouTube Masaüstü Modu", "Geniş araç ekranları için masaüstü arayüzünü kullan", prefs.youtubeDesktopMode) {
            prefs.youtubeDesktopMode = it
        }
        addActionRow(area, "Varsayılan YouTube Video Kalitesi", "Seçili: ${prefs.youtubePreferredQuality.uppercase()}") {
            showDarkChoiceDialog(
                "YouTube Video Kalitesi",
                listOf("auto" to "Otomatik", "1080p" to "1080p HD", "720p" to "720p HD", "480p" to "480p SD", "360p" to "360p", "240p" to "240p")
            ) { prefs.youtubePreferredQuality = it; render() }
        }
    }

    private fun renderSystem(area: LinearLayout) {
        titleLabel?.text = "Android Auto ve Sistem"
        addInfoCard(
            area,
            "Android Auto Bağlantısı",
            "Kaptur Kokpit hem MediaBrowserService hem CarAppService (POI) servislerini içerir.\n" +
                "Android Auto > Geliştirici Ayarları > \"Bilinmeyen kaynaklar\" seçeneğini açın."
        )
        addActionRow(area, "Ana Ekran Kartlarını Sıfırla", "Tüm kartları varsayılan düzene döndür") {
            prefs.resetDashboardCards(); onLayoutChanged(); Toast.makeText(context, "Kartlar sıfırlandı", Toast.LENGTH_SHORT).show()
        }
        addActionRow(area, "Ayar Yedeğini Göster (JSON)", "API anahtarı hariç ayarları görüntüle") {
            showDarkInfoDialog("Yedek JSON", prefs.exportBackupJson())
        }
        addActionRow(area, "⏻ Uygulamadan Tamamen Çıkış", "Yayını, mikrofonu, arka plan servislerini ve ezan alarmını durdurup kapatır") {
            val act = context as? android.app.Activity
            com.kaptur.kokpit.util.AppExitHelper.exitCompletely(context, act)
        }
    }

    private fun showThemePicker() {
        val listWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 10f), UiFactory.dp(context, 14f), UiFactory.dp(context, 10f))
        }
        val scroll = ScrollView(context).apply { addView(listWrap) }
        var dialogRef: AlertDialog? = null
        Themes.ALL.forEach { t ->
            val selected = t.id == prefs.themeId
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(UiFactory.dp(context, 12f), UiFactory.dp(context, 10f), UiFactory.dp(context, 12f), UiFactory.dp(context, 10f))
                background = UiFactory.beveledPanelBg(context, t, radiusDp = 12f, strokeDp = if (selected) 2f else 1.2f, highlighted = selected)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiFactory.dp(context, 7f)
                }
                setOnClickListener {
                    prefs.themeId = t.id
                    currentTheme = t
                    onThemeChanged(t)
                    dialogRef?.dismiss()
                    render()
                }
            }
            // Color swatch pair (primary accent + car/horizon accent)
            val swatch = View(context).apply {
                val sz = UiFactory.dp(context, 24f)
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = UiFactory.dp(context, 10f) }
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    intArrayOf(t.accentBright, t.accent, t.carColor)
                ).apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setStroke(UiFactory.dp(context, 1.5f), Color.WHITE)
                }
            }
            row.addView(swatch)
            row.addView(TextView(context).apply {
                text = t.name
                textSize = 13.5f
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(t.textPrimary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (selected) {
                row.addView(TextView(context).apply {
                    text = "✓"
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(t.accentBright)
                })
            }
            listWrap.addView(row)
        }
        val dlg = AlertDialog.Builder(context)
            .setTitle("Dinamik Vektör Kokpit Teması (${Themes.ALL.size})")
            .setView(scroll)
            .setNegativeButton("Kapat", null)
            .show()
        dialogRef = dlg
        tintDialogDark(dlg)
    }

    private fun showDarkChoiceDialog(title: String, items: List<Pair<String, String>>, onPick: (String) -> Unit) {
        val labels = items.map { it.second }.toTypedArray()
        val dlg = AlertDialog.Builder(context)
            .setTitle(title)
            .setItems(labels) { _, i -> onPick(items[i].first) }
            .show()
        tintDialogDark(dlg)
    }

    private fun showDarkInfoDialog(title: String, msg: String) {
        val tv = TextView(context).apply {
            text = msg
            setTextColor(Color.parseColor("#E8EEF7"))
            textSize = 13f
            setPadding(UiFactory.dp(context, 18f), UiFactory.dp(context, 14f), UiFactory.dp(context, 18f), UiFactory.dp(context, 10f))
        }
        val dlg = AlertDialog.Builder(context)
            .setTitle(title)
            .setView(tv)
            .setPositiveButton("Tamam", null)
            .show()
        tintDialogDark(dlg)
    }

    private fun addTextEditRow(area: LinearLayout, title: String, currentValue: String, isSecret: Boolean = false, onSave: (String) -> Unit) {
        val display = if (isSecret && currentValue.isNotBlank()) "••••••••${currentValue.takeLast(4)}" else currentValue.ifBlank { "Ayarlanmadı" }
        addActionRow(area, title, display) {
            val wrap = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(UiFactory.dp(context, 16f), UiFactory.dp(context, 10f), UiFactory.dp(context, 16f), UiFactory.dp(context, 4f))
            }
            val input = EditText(context).apply {
                setText(currentValue)
                setTextColor(Color.parseColor("#F8FAFC"))
                setHintTextColor(Color.parseColor("#8595AE"))
                highlightColor = currentTheme.accentSoft
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    setTextSelectHandle(android.graphics.drawable.ColorDrawable(currentTheme.accent))
                }
                hint = title
                textSize = 14f
                setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 12f), UiFactory.dp(context, 14f), UiFactory.dp(context, 12f))
                background = UiFactory.beveledPanelBg(context, currentTheme, 12f, 1.4f, fillOverride = currentTheme.cardBgAlt)
            }
            wrap.addView(input)
            val dlg = AlertDialog.Builder(context)
                .setTitle(title)
                .setView(wrap)
                .setPositiveButton("Kaydet") { _, _ ->
                    onSave(input.text.toString().trim())
                    render()
                }
                .setNegativeButton("İptal", null)
                .show()
            tintDialogDark(dlg)
        }
    }

    private fun tintDialogDark(dlg: AlertDialog) {
        dlg.window?.setBackgroundDrawable(
            UiFactory.beveledPanelBg(
                context,
                currentTheme,
                18f,
                1.6f,
                fillOverride = UiFactory.withAlpha(UiFactory.blend(currentTheme.bgTop, Color.BLACK, 0.35f), 246)
            )
        )
        dlg.findViewById<TextView>(android.R.id.title)?.setTextColor(currentTheme.accentBright)
        dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(currentTheme.accentBright)
        dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(currentTheme.textSecondary)
    }

    private fun addCatRow(area: LinearLayout, emoji: String, badgeColorHex: String, title: String, desc: String, onClick: () -> Unit) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 12f), UiFactory.dp(context, 12f), UiFactory.dp(context, 14f), UiFactory.dp(context, 12f))
            background = UiFactory.beveledPanelBg(context, currentTheme, 18f, 1.4f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = UiFactory.dp(context, 8f) }
            setOnClickListener { onClick() }
        }
        val badge = TextView(context).apply {
            text = emoji; textSize = 20f; gravity = Gravity.CENTER
            val sz = UiFactory.dp(context, 44f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            background = UiFactory.glassCardBg(context, Color.parseColor(badgeColorHex), Color.parseColor("#44FFFFFF"), 12f, 1f)
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 12f), 0, UiFactory.dp(context, 8f), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(context).apply { text = title; textSize = 14.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary) })
        texts.addView(TextView(context).apply { text = desc; textSize = 11.5f; setTextColor(currentTheme.textSecondary) })
        row.addView(badge); row.addView(texts); row.addView(TextView(context).apply { text = "›"; textSize = 22f; setTextColor(currentTheme.accentBright) })
        area.addView(row)
    }

    private fun addSwitchRow(area: LinearLayout, title: String, desc: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 10f), UiFactory.dp(context, 14f), UiFactory.dp(context, 10f))
            background = UiFactory.beveledPanelBg(context, currentTheme, 16f, 1.3f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = UiFactory.dp(context, 7f) }
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(context).apply { text = title; textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary) })
        texts.addView(TextView(context).apply { text = desc; textSize = 11f; setTextColor(currentTheme.textSecondary) })
        val sw = Switch(context).apply { isChecked = checked; setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) } }
        row.addView(texts); row.addView(sw)
        area.addView(row)
    }

    private fun addActionRow(area: LinearLayout, title: String, subtitle: String, onClick: () -> Unit) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 11f), UiFactory.dp(context, 14f), UiFactory.dp(context, 11f))
            background = UiFactory.beveledPanelBg(context, currentTheme, 16f, 1.3f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = UiFactory.dp(context, 7f) }
            setOnClickListener { onClick() }
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(context).apply { text = title; textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary) })
        texts.addView(TextView(context).apply { text = subtitle; textSize = 11f; setTextColor(currentTheme.textSecondary) })
        row.addView(texts); row.addView(TextView(context).apply { text = "›"; textSize = 20f; setTextColor(currentTheme.accentBright) })
        area.addView(row)
    }

    private fun addSliderRow(area: LinearLayout, title: String, value: Float, minVal: Float, maxVal: Float, onChanged: (Float) -> Unit) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 10f), UiFactory.dp(context, 14f), UiFactory.dp(context, 10f))
            background = UiFactory.beveledPanelBg(context, currentTheme, 16f, 1.3f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = UiFactory.dp(context, 7f) }
        }
        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val lbl = TextView(context).apply { text = title; textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary); layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        val valTv = TextView(context).apply { text = String.format("%.2f", value); textSize = 12f; setTextColor(currentTheme.accentBright) }
        top.addView(lbl); top.addView(valTv)
        val seek = SeekBar(context).apply {
            max = 100; progress = (((value - minVal) / (maxVal - minVal)) * 100).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = minVal + (p / 100f) * (maxVal - minVal)
                    valTv.text = String.format("%.2f", v)
                    if (fromUser) onChanged(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        box.addView(top); box.addView(seek); area.addView(box)
    }

    private fun addInfoCard(area: LinearLayout, title: String, body: String) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 12f), UiFactory.dp(context, 14f), UiFactory.dp(context, 12f))
            background = UiFactory.beveledPanelBg(context, currentTheme, 16f, 1.5f, highlighted = true, fillOverride = currentTheme.cardBgAlt)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = UiFactory.dp(context, 8f) }
        }
        box.addView(TextView(context).apply { text = title; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accentBright) })
        box.addView(TextView(context).apply { text = body; textSize = 11.5f; setTextColor(currentTheme.textSecondary); setPadding(0, UiFactory.dp(context, 4f), 0, 0) })
        area.addView(box)
    }

    private fun orientationLabel(v: String) = when (v) { "landscape" -> "Yatay"; "portrait" -> "Dikey"; else -> "Otomatik" }
    private fun layoutLabel(v: String) = when (v) {
        "cockpit_home" -> "Dinamik Vektör Kokpit (Bakır)"
        "side" -> "Yan Yana Split"
        "kokpit" -> "BMW Live / M Kokpit"
        "stacked" -> "Üst-Alt Split"
        "dashboard" -> "Üst Medya + Alt Kartlar"
        "map" -> "Tam Harita"
        else -> "Dinamik Vektör Kokpit"
    }

    companion object {
        const val MOLA_URL = "https://raw.githubusercontent.com/vavvmola/tv/refs/heads/main/mola.m3u"
    }
}
