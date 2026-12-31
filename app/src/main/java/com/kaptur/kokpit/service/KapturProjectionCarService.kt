package com.kaptur.kokpit.service

import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.android.apps.auto.sdk.CarActivity
import com.google.android.apps.auto.sdk.CarActivityService
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.R
import com.kaptur.kokpit.data.AppScreen
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.data.Themes
import com.kaptur.kokpit.ui.controllers.DashboardController
import com.kaptur.kokpit.ui.controllers.MapController
import com.kaptur.kokpit.ui.controllers.MapMediaControls
import com.kaptur.kokpit.ui.controllers.MediaController
import com.kaptur.kokpit.ui.controllers.RadioController
import com.kaptur.kokpit.ui.controllers.TvController
import com.kaptur.kokpit.ui.controllers.WebMediaController
import com.kaptur.kokpit.ui.views.CockpitTileIconView
import com.kaptur.kokpit.ui.views.PatternBackgroundView
import com.kaptur.kokpit.ui.views.SpeedometerView
import com.kaptur.kokpit.ui.views.UiFactory
import com.kaptur.kokpit.util.AppExitHelper
import com.kaptur.kokpit.util.LocationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * REAL Android Auto Projection Service matching moris545454/araba- (Andro Mola / Fermata Auto)!
 * Renders the FULL Kaptur Kokpit UI (Live TV Video, Radyo + Real FFT Winamp Visualizer,
 * YouTube, YM, Live Map, Speedometer, Namaz Vakitleri, BMW Curved Kokpit) directly on the car display!
 */
class KapturProjectionCarService : CarActivityService() {
    override fun getCarActivity(): Class<out CarActivity> = KapturProjectionCarActivity::class.java
}

class KapturProjectionCarActivity : CarActivity() {

    private val app get() = KapturApp.instance
    private val prefs get() = app.prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var locationHelper: LocationHelper
    private var currentTheme: ThemePalette = Themes.byId("gold")
    private var currentScreen: AppScreen = AppScreen.DASHBOARD
    private var lastActiveMediaScreen: AppScreen = AppScreen.RADIO
    private var currentStreet = "Mevcut Yol"

    private lateinit var rootFrame: FrameLayout
    private lateinit var bodyContainer: LinearLayout
    private var topHeader: View? = null
    private var contentRow: LinearLayout? = null
    private var shortcutRail: View? = null
    private var clockLabel: TextView? = null
    private var dateLabel: TextView? = null
    private var headerSpeedView: SpeedometerView? = null
    private data class CarShortcutRef(
        val screen: AppScreen?,
        val box: LinearLayout,
        val icon: CockpitTileIconView,
        val label: TextView?
    )
    private val shortcutItems = mutableListOf<CarShortcutRef>()

    private lateinit var dashboardCtrl: DashboardController
    private lateinit var mapCtrl: MapController
    private lateinit var tvCtrl: TvController
    private lateinit var radioCtrl: RadioController
    private lateinit var mediaCtrl: MediaController
    private lateinit var ytCtrl: WebMediaController
    private lateinit var ymCtrl: WebMediaController

    private var mapView: View? = null
    private var tvView: View? = null
    private var cockpitHomeView: View? = null

    private val themePreferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "theme_id" -> refreshThemeFromPreferences()
            "home_hero_image_uri", "home_greeting_text", "home_greeting_color", "home_greeting_size_scale", "user_name" -> {
                if (::dashboardCtrl.isInitialized) handler.post { dashboardCtrl.refreshGreetingSettings() }
            }
        }
    }

    private val clockTicker = object : Runnable {
        override fun run() {
            val now = Date()
            clockLabel?.text = SimpleDateFormat("HH:mm:ss", Locale("tr")).format(now)
            dateLabel?.text = SimpleDateFormat("d MMMM EEEE", Locale("tr")).format(now)
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            setIgnoreConfigChanges(0xFFFFFFFF.toInt())
            carUiController?.statusBarController?.hideAppHeader()
        } catch (_: Throwable) {}

        prefs.appExplicitlyClosed = false
        currentTheme = Themes.byId(prefs.themeId)

        // Ensure PlaybackService is running directly for car speakers
        try { startService(Intent(this, PlaybackService::class.java)) } catch (_: Throwable) {}

        locationHelper = LocationHelper(this)
        initControllers()
        buildCarUi()
        getSharedPreferences("kaptur_kokpit_prefs", MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(themePreferenceListener)
        startLocationAndData()
        handler.post(clockTicker)

        // Hook PlaybackService live state
        handler.postDelayed({ bindPlaybackCallbacks() }, 400L)
    }

    private fun bindPlaybackCallbacks() {
        val svc = PlaybackService.activeInstance ?: return
        svc.onStateChanged = { title, sub, playing, isVideo ->
            handler.post {
                dashboardCtrl.updatePlaybackState(title, sub, playing, isVideo)
                radioCtrl.updatePlaybackState(title, playing)
                mapCtrl.refreshMediaControls()
            }
        }
    }

    private fun refreshThemeFromPreferences() {
        val updatedTheme = Themes.byId(prefs.themeId)
        if (updatedTheme.id == currentTheme.id || !::rootFrame.isInitialized) return
        val screenToRestore = currentScreen
        currentTheme = updatedTheme
        mapView = null
        tvView = null
        cockpitHomeView = null
        buildCarUi()
        if (screenToRestore != AppScreen.DASHBOARD) navigateTo(screenToRestore)
    }

    private fun initControllers() {
        dashboardCtrl = DashboardController(
            context = this,
            onOpenScreen = { navigateTo(it) },
            onMicClick = { Toast.makeText(this, "Sesli komut için direksiyon tuşu veya telefon mikrofonu", Toast.LENGTH_SHORT).show() },
            onQuickNavigate = { type -> navigateTo(AppScreen.MAP); mapCtrl.navigateSaved(type) },
            getPlaybackService = { PlaybackService.activeInstance },
            getLiveWebView = { isMusic -> if (isMusic) ymCtrl.getLiveView(currentTheme) else ytCtrl.getLiveView(currentTheme) },
            controlWebMedia = { isMusic, action ->
                if (isMusic) ymCtrl.controlPlayback(action) else ytCtrl.controlPlayback(action)
            },
            getMapPreviewView = { theme -> mapCtrl.createHomePreviewView(theme) },
            onOpenFullscreenScreen = { screen ->
                navigateTo(screen)
                when (screen) {
                    AppScreen.TV, AppScreen.IPTV -> tvCtrl.enterFullscreen()
                    AppScreen.MEDIA -> mediaCtrl.enterFullscreen()
                    else -> Unit
                }
            }
        )
        mapCtrl = MapController(
            this, locationHelper, scope,
            getMediaControls = { currentMapMediaControls() },
            onBackToCockpit = { navigateTo(AppScreen.DASHBOARD) }
        )
        tvCtrl = TvController(this, scope, { PlaybackService.activeInstance }) { navigateTo(AppScreen.DASHBOARD) }
        radioCtrl = RadioController(this, scope, { PlaybackService.activeInstance }, { navigateTo(AppScreen.DASHBOARD) }) {}
        mediaCtrl = MediaController(this, scope, { PlaybackService.activeInstance }, {}) { navigateTo(AppScreen.DASHBOARD) }
        ytCtrl = WebMediaController(this, false, { navigateTo(AppScreen.DASHBOARD) }) {}
        ymCtrl = WebMediaController(this, true, { navigateTo(AppScreen.DASHBOARD) }) {}
    }

    private fun currentMapMediaControls(): MapMediaControls {
        val screen = lastActiveMediaScreen
        val isWeb = screen == AppScreen.YOUTUBE || screen == AppScreen.YM
        val service = PlaybackService.activeInstance
        val source = when (screen) {
            AppScreen.TV -> "TV"
            AppScreen.IPTV -> "IPTV"
            AppScreen.MEDIA -> "Medya"
            AppScreen.YOUTUBE -> "YouTube"
            AppScreen.YM -> "YouTube Müzik"
            else -> "Radyo"
        }
        val title = if (isWeb) source else service?.currentTitle?.takeIf { it.isNotBlank() } ?: source
        return MapMediaControls(
            sourceLabel = source,
            title = title,
            isPlaying = if (isWeb) true else service?.exoPlayer?.isPlaying == true,
            audioSessionId = if (isWeb) null else service?.exoPlayer?.audioSessionId,
            onPrevious = {
                if (isWeb) (if (screen == AppScreen.YM) ymCtrl else ytCtrl).controlPlayback("prev")
                else service?.skipPrev()
            },
            onToggle = {
                if (isWeb) (if (screen == AppScreen.YM) ymCtrl else ytCtrl).controlPlayback("toggle")
                else service?.togglePlayPause()
            },
            onNext = {
                if (isWeb) (if (screen == AppScreen.YM) ymCtrl else ytCtrl).controlPlayback("next")
                else service?.skipNext()
            }
        )
    }

    private fun buildCarUi() {
        rootFrame = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val bg = PatternBackgroundView(this).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            applyTheme(currentTheme)
        }
        rootFrame.addView(bg)

        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }

        // Top Header Bar
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(this@KapturProjectionCarActivity, 10f), UiFactory.dp(this@KapturProjectionCarActivity, 6f), UiFactory.dp(this@KapturProjectionCarActivity, 10f), UiFactory.dp(this@KapturProjectionCarActivity, 6f))
            background = UiFactory.glassCardBg(this@KapturProjectionCarActivity, currentTheme.cardBg, currentTheme.cardStroke, 0f, 0.8f)
        }
        topHeader = top
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.kaptur_emblem)
            val sz = UiFactory.dp(this@KapturProjectionCarActivity, 36f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
        }
        top.addView(logo)
        val brand = TextView(this).apply {
            text = " ${prefs.brandName}"
            textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accent)
            setPadding(UiFactory.dp(this@KapturProjectionCarActivity, 4f), 0, UiFactory.dp(this@KapturProjectionCarActivity, 8f), 0)
            setOnClickListener { navigateTo(AppScreen.DASHBOARD) }
            setOnLongClickListener { cycleCarTheme(); true }
        }
        top.addView(brand)

        headerSpeedView = SpeedometerView(this).apply {
            style = SpeedometerView.STYLE_LINEAR
            accentColor = currentTheme.accent
            secondaryColor = currentTheme.accentSecondary
            layoutParams = LinearLayout.LayoutParams(0, UiFactory.dp(this@KapturProjectionCarActivity, 34f), 1f)
        }
        top.addView(headerSpeedView)

        val cBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.END
            setPadding(UiFactory.dp(this@KapturProjectionCarActivity, 8f), 0, UiFactory.dp(this@KapturProjectionCarActivity, 8f), 0)
        }
        clockLabel = TextView(this).apply { text = "00:00:00"; textSize = 14.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary) }
        dateLabel = TextView(this).apply { textSize = 9.5f; setTextColor(currentTheme.textSecondary) }
        cBox.addView(clockLabel); cBox.addView(dateLabel)
        top.addView(cBox)
        top.addView(UiFactory.roundIconBtn(this, "🎨", currentTheme, 34f) { cycleCarTheme() })
        shell.addView(top)

        val contentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(UiFactory.dp(this@KapturProjectionCarActivity, 5f), UiFactory.dp(this@KapturProjectionCarActivity, 3f), UiFactory.dp(this@KapturProjectionCarActivity, 5f), UiFactory.dp(this@KapturProjectionCarActivity, 4f))
        }
        this.contentRow = contentRow
        val rail = buildShortcutRail()
        shortcutRail = rail
        contentRow.addView(rail)
        bodyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = UiFactory.dp(this@KapturProjectionCarActivity, 4f)
            }
        }
        contentRow.addView(bodyContainer)
        shell.addView(contentRow)

        rootFrame.addView(shell)
        setContentView(rootFrame)

        renderDashboard()
    }

    private fun buildShortcutRail(): LinearLayout {
        shortcutItems.clear()
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(UiFactory.dp(this@KapturProjectionCarActivity, if (isLandscape) 66f else 62f), LinearLayout.LayoutParams.MATCH_PARENT)
            background = UiFactory.sidebarBg(this@KapturProjectionCarActivity, currentTheme, radiusDp = 18f)
            setPadding(UiFactory.dp(this@KapturProjectionCarActivity, 3f), UiFactory.dp(this@KapturProjectionCarActivity, if (isLandscape) 3f else 8f), UiFactory.dp(this@KapturProjectionCarActivity, 3f), UiFactory.dp(this@KapturProjectionCarActivity, if (isLandscape) 3f else 8f))
        }
        data class ShortcutDef(val label: String?, val iconType: String, val screen: AppScreen?, val action: () -> Unit)
        val shortcuts = listOf(
            ShortcutDef("Ana\nMenü", CockpitTileIconView.SIDE_HOME, AppScreen.DASHBOARD) { navigateTo(AppScreen.DASHBOARD) },
            ShortcutDef("Radyo", CockpitTileIconView.SIDE_RADIO, AppScreen.RADIO) { navigateTo(AppScreen.RADIO) },
            ShortcutDef("TV", CockpitTileIconView.SIDE_TV, AppScreen.TV) { navigateTo(AppScreen.TV) },
            ShortcutDef("Navigasyon", CockpitTileIconView.SIDE_NAV, AppScreen.MAP) { navigateTo(AppScreen.MAP) },
            ShortcutDef("Medya", CockpitTileIconView.SIDE_MEDIA, AppScreen.MEDIA) { navigateTo(AppScreen.MEDIA) },
            ShortcutDef("Ayarlar", CockpitTileIconView.SIDE_SETTINGS, AppScreen.SETTINGS) { navigateTo(AppScreen.SETTINGS) },
            ShortcutDef(null, CockpitTileIconView.SIDE_MIC, null) { Toast.makeText(this, "Sesli komut için direksiyon tuşunu kullanın", Toast.LENGTH_SHORT).show() },
            ShortcutDef(null, CockpitTileIconView.SIDE_POWER, null) { closeProjectionApp() }
        )
        shortcuts.forEach { shortcut ->
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                    val gap = if (isLandscape) 0.5f else 1.5f
                    setMargins(UiFactory.dp(this@KapturProjectionCarActivity, 2f), UiFactory.dp(this@KapturProjectionCarActivity, gap), UiFactory.dp(this@KapturProjectionCarActivity, 2f), UiFactory.dp(this@KapturProjectionCarActivity, gap))
                }
                setOnClickListener { shortcut.action() }
            }
            val iconSize = UiFactory.dp(this, when (shortcut.iconType) {
                CockpitTileIconView.SIDE_POWER -> if (isLandscape) 34f else 40f
                CockpitTileIconView.SIDE_MIC -> if (isLandscape) 22f else 30f
                else -> if (isLandscape) 20f else 26f
            })
            val icon = CockpitTileIconView(this).apply {
                iconType = shortcut.iconType
                accentColor = currentTheme.accent
                accentBrightColor = currentTheme.accentBright
                secondaryColor = currentTheme.accentSecondary
                layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
            }
            box.addView(icon)
            val label = shortcut.label?.let { text ->
                TextView(this).apply {
                    this.text = text
                    textSize = if (isLandscape) 7.2f else 8.4f
                    gravity = Gravity.CENTER
                    setTextColor(currentTheme.textPrimary)
                    maxLines = 2
                    includeFontPadding = false
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setLineSpacing(0f, if (isLandscape) 0.78f else 0.9f)
                }.also { box.addView(it) }
            }
            rail.addView(box)
            shortcutItems.add(CarShortcutRef(shortcut.screen, box, icon, label))
        }
        updateShortcutHighlights()
        return rail
    }

    private fun updateShortcutHighlights() {
        shortcutItems.forEach { item ->
            val active = item.screen != null && item.screen == currentScreen
            item.icon.accentColor = currentTheme.accent
            item.icon.accentBrightColor = if (active) Color.WHITE else currentTheme.accentBright
            item.icon.secondaryColor = currentTheme.accentSecondary
            item.label?.setTextColor(if (active) currentTheme.accentBright else currentTheme.textPrimary)
            item.box.background = if (active) {
                UiFactory.glassCardBg(this, UiFactory.withAlpha(currentTheme.accent, 65), UiFactory.withAlpha(currentTheme.accentBright, 190), 12f, 1.1f)
            } else null
        }
    }

    private fun cycleCarTheme() {
        val index = Themes.ALL.indexOfFirst { it.id == prefs.themeId }
        val nextTheme = Themes.ALL[(index + 1) % Themes.ALL.size]
        prefs.themeId = nextTheme.id
        Toast.makeText(this, "Tema: ${nextTheme.name}", Toast.LENGTH_SHORT).show()
    }

    private fun createCarSettingsView(): View {
        val scroll = android.widget.ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(this@KapturProjectionCarActivity, 14f), UiFactory.dp(this@KapturProjectionCarActivity, 12f), UiFactory.dp(this@KapturProjectionCarActivity, 14f), UiFactory.dp(this@KapturProjectionCarActivity, 12f))
        }
        content.addView(TextView(this).apply {
            text = "Görünüm ve Tema"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.accentBright)
            setPadding(0, 0, 0, UiFactory.dp(this@KapturProjectionCarActivity, 8f))
        })
        content.addView(TextView(this).apply {
            text = "Tema seçimi telefon ve araç kokpitine birlikte uygulanır."
            textSize = 12f
            setTextColor(currentTheme.textSecondary)
            setPadding(0, 0, 0, UiFactory.dp(this@KapturProjectionCarActivity, 10f))
        })
        Themes.ALL.forEach { theme ->
            val selected = theme.id == prefs.themeId
            content.addView(
                UiFactory.pillButton(this, (if (selected) "✓  " else "") + theme.name, currentTheme, selected) {
                    prefs.themeId = theme.id
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiFactory.dp(this@KapturProjectionCarActivity, 6f)
                }
            )
        }
        scroll.addView(content)
        return scroll
    }

    private fun navigateTo(screen: AppScreen) {
        currentScreen = screen
        mapCtrl.setMediaControlsActive(screen == AppScreen.MAP)
        if (screen == AppScreen.RADIO || screen == AppScreen.TV || screen == AppScreen.IPTV ||
            screen == AppScreen.MEDIA || screen == AppScreen.YOUTUBE || screen == AppScreen.YM
        ) lastActiveMediaScreen = screen
        updateShortcutHighlights()
        setMapImmersiveChrome(screen == AppScreen.MAP)
        if (screen == AppScreen.DASHBOARD) {
            renderDashboard()
            return
        }
        if (screen == AppScreen.TV || screen == AppScreen.IPTV || screen == AppScreen.MEDIA) {
            dashboardCtrl.clearVideoPlayer()
        }
        bodyContainer.removeAllViews()
        bodyContainer.orientation = LinearLayout.VERTICAL
        val view = when (screen) {
            AppScreen.MAP -> mapView ?: mapCtrl.createView(currentTheme).also { mapView = it }
            AppScreen.TV -> (tvView ?: tvCtrl.createView(currentTheme, "TR Ulusal").also { tvView = it }).also { tvCtrl.reattachPlayer() }
            AppScreen.IPTV -> tvCtrl.createView(currentTheme, "Tümü")
            AppScreen.RADIO -> radioCtrl.createView(currentTheme)
            AppScreen.MEDIA -> mediaCtrl.createView(currentTheme)
            AppScreen.YOUTUBE -> ytCtrl.createView(currentTheme)
            AppScreen.YM -> ymCtrl.createView(currentTheme)
            AppScreen.SETTINGS -> createCarSettingsView()
            AppScreen.DASHBOARD -> dashboardCtrl.createCockpitHomeView(
                currentTheme,
                resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            )
        }
        (view.parent as? ViewGroup)?.removeView(view)
        bodyContainer.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
        if (screen == AppScreen.MAP) {
            mapCtrl.refreshMediaControls()
            mapCtrl.invalidateMapSize()
        }
    }

    private fun setMapImmersiveChrome(immersive: Boolean) {
        topHeader?.visibility = if (immersive) View.GONE else View.VISIBLE
        shortcutRail?.visibility = View.VISIBLE
        val row = contentRow ?: return
        if (immersive) {
            row.setPadding(0, 0, 0, 0)
            (bodyContainer.layoutParams as? LinearLayout.LayoutParams)?.apply {
                marginStart = 0
                topMargin = 0
                bottomMargin = 0
            }
        } else {
            row.setPadding(
                UiFactory.dp(this, 5f), UiFactory.dp(this, 3f),
                UiFactory.dp(this, 5f), UiFactory.dp(this, 4f)
            )
            (bodyContainer.layoutParams as? LinearLayout.LayoutParams)?.apply {
                marginStart = UiFactory.dp(this@KapturProjectionCarActivity, 4f)
            }
        }
        row.requestLayout()
    }

    private fun closeProjectionApp() {
        AppExitHelper.exitCompletely(this)
        try {
            super.onBackPressed()
        } catch (_: Exception) {
        }
    }

    private fun renderDashboard() {
        bodyContainer.removeAllViews()
        bodyContainer.orientation = LinearLayout.VERTICAL
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val home = cockpitHomeView
            ?: dashboardCtrl.createCockpitHomeView(currentTheme, isLandscape).also { cockpitHomeView = it }
        (home.parent as? ViewGroup)?.removeView(home)
        bodyContainer.addView(
            home,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
        )
        handler.postDelayed({ mapCtrl.invalidateMapSize() }, 350L)
    }

    private fun startLocationAndData() {
        locationHelper.onUpdate = { lat, lon, speed, bearing ->
            prefs.cachedLat = lat
            prefs.cachedLon = lon
            handler.post {
                val compass = locationHelper.compassText()
                headerSpeedView?.speedKmh = speed
                dashboardCtrl.updateLocation(speed, compass, currentStreet)
                radioCtrl.updateSpeed(speed, compass)
                mapCtrl.updateLocation(lat, lon, speed, bearing, currentStreet)
            }
        }
        locationHelper.onStreetNeedRefresh = { lat, lon ->
            scope.launch {
                val (road, city) = locationHelper.reverseGeocode(lat, lon)
                currentStreet = road
                if (city.isNotBlank() && prefs.prayerUseGps) prefs.prayerCity = city
            }
        }
        locationHelper.start(prefs.cachedLat, prefs.cachedLon)
        scope.launch {
            dashboardCtrl.updateWeather(app.weatherRepo.fetch(locationHelper.lastLat, locationHelper.lastLon, prefs.prayerCity))
            dashboardCtrl.updatePrayer(app.prayerRepo.getToday(locationHelper.lastLat, locationHelper.lastLon))
        }
    }

    override fun onBackPressed() {
        if (currentScreen != AppScreen.DASHBOARD) navigateTo(AppScreen.DASHBOARD)
        else super.onBackPressed()
    }

    override fun onStop() {
        handler.removeCallbacksAndMessages(null)
        locationHelper.stop()
        super.onStop()
    }

    override fun onDestroy() {
        getSharedPreferences("kaptur_kokpit_prefs", MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(themePreferenceListener)
        if (::mapCtrl.isInitialized) mapCtrl.destroy()
        scope.cancel()
        super.onDestroy()
    }

    override fun onConfigurationChanged(configuration: Configuration) {
        super.onConfigurationChanged(configuration)
        val screenToRestore = currentScreen
        cockpitHomeView = null
        tvView = null
        buildCarUi()
        if (screenToRestore != AppScreen.DASHBOARD) navigateTo(screenToRestore)
    }
}
