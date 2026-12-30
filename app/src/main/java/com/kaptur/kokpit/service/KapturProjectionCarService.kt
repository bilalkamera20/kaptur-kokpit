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
import com.kaptur.kokpit.ui.controllers.MediaController
import com.kaptur.kokpit.ui.controllers.RadioController
import com.kaptur.kokpit.ui.controllers.TvController
import com.kaptur.kokpit.ui.controllers.WebMediaController
import com.kaptur.kokpit.ui.views.KokpitClusterView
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
    private var currentStreet = "Mevcut Yol"

    private lateinit var rootFrame: FrameLayout
    private lateinit var bodyContainer: LinearLayout
    private var clockLabel: TextView? = null
    private var dateLabel: TextView? = null
    private var headerSpeedView: SpeedometerView? = null
    private var kokpitClusterView: KokpitClusterView? = null
    private var dockTrackTitle: TextView? = null
    private var dockTrackSub: TextView? = null
    private var dockPlayBtn: TextView? = null
    private var dockStreetLabel: TextView? = null

    private lateinit var dashboardCtrl: DashboardController
    private lateinit var mapCtrl: MapController
    private lateinit var tvCtrl: TvController
    private lateinit var radioCtrl: RadioController
    private lateinit var mediaCtrl: MediaController
    private lateinit var ytCtrl: WebMediaController
    private lateinit var ymCtrl: WebMediaController

    private var cardsView: View? = null
    private var stageView: View? = null
    private var mapView: View? = null
    private var tvView: View? = null
    private var cockpitHomeView: View? = null

    private val themePreferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "theme_id") refreshThemeFromPreferences()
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
            carUiController?.menuController?.hideMenuButton()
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
                dockTrackTitle?.text = "♪ $title"
                dockTrackSub?.text = sub
                dockPlayBtn?.text = if (playing) "⏸" else "▶"
                dashboardCtrl.updatePlaybackState(title, sub, playing, isVideo)
                radioCtrl.updatePlaybackState(title, playing)
            }
        }
    }

    private fun refreshThemeFromPreferences() {
        val updatedTheme = Themes.byId(prefs.themeId)
        if (updatedTheme.id == currentTheme.id || !::rootFrame.isInitialized) return
        val screenToRestore = currentScreen
        currentTheme = updatedTheme
        cardsView = null
        stageView = null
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
            }
        )
        mapCtrl = MapController(this, locationHelper, scope)
        tvCtrl = TvController(this, scope, { PlaybackService.activeInstance }) { navigateTo(AppScreen.DASHBOARD) }
        radioCtrl = RadioController(this, scope, { PlaybackService.activeInstance }, { navigateTo(AppScreen.DASHBOARD) }) {}
        mediaCtrl = MediaController(this, scope, { PlaybackService.activeInstance }, {}) { navigateTo(AppScreen.DASHBOARD) }
        ytCtrl = WebMediaController(this, false, { navigateTo(AppScreen.DASHBOARD) }) {}
        ymCtrl = WebMediaController(this, true, { navigateTo(AppScreen.DASHBOARD) }) {}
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

        top.addView(UiFactory.roundIconBtn(this, "🏠", currentTheme, 36f) { navigateTo(AppScreen.DASHBOARD) })
        top.addView(space(4f))
        top.addView(UiFactory.roundIconBtn(this, "⏻", currentTheme, 36f) {
            AppExitHelper.exitCompletely(this, null)
            try { onBackPressed() } catch (_: Throwable) {}
            handler.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 200L)
        })
        shell.addView(top)

        bodyContainer = LinearLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        shell.addView(bodyContainer)

        // Bottom Dock
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(this@KapturProjectionCarActivity, 8f), UiFactory.dp(this@KapturProjectionCarActivity, 6f), UiFactory.dp(this@KapturProjectionCarActivity, 8f), UiFactory.dp(this@KapturProjectionCarActivity, 6f))
            background = UiFactory.glassCardBg(this@KapturProjectionCarActivity, currentTheme.cardBg, currentTheme.cardStroke, 0f, 0.8f)
        }
        dock.addView(UiFactory.roundIconBtn(this, "⏮", currentTheme, 36f) { PlaybackService.activeInstance?.skipPrev() })
        dock.addView(space(4f))
        dockPlayBtn = UiFactory.roundIconBtn(this, "▶", currentTheme, 40f, true) { PlaybackService.activeInstance?.togglePlayPause() }
        dock.addView(dockPlayBtn)
        dock.addView(space(4f))
        dock.addView(UiFactory.roundIconBtn(this, "⏭", currentTheme, 36f) { PlaybackService.activeInstance?.skipNext() })
        dock.addView(space(8f))

        val mBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        dockTrackTitle = TextView(this).apply { text = "♪ Kaptur Kokpit"; textSize = 12.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary); maxLines = 1 }
        dockTrackSub = TextView(this).apply { text = "Android Auto Hazır"; textSize = 10f; setTextColor(currentTheme.textSecondary); maxLines = 1 }
        mBox.addView(dockTrackTitle); mBox.addView(dockTrackSub)
        dock.addView(mBox)

        dockStreetLabel = TextView(this).apply {
            text = "📍 Yol"; textSize = 11f; setTextColor(currentTheme.accentSecondary); maxLines = 1
            setPadding(UiFactory.dp(this@KapturProjectionCarActivity, 6f), 0, UiFactory.dp(this@KapturProjectionCarActivity, 6f), 0)
            setOnClickListener { navigateTo(AppScreen.MAP) }
        }
        dock.addView(dockStreetLabel)

        dock.addView(UiFactory.pillButton(this, "⇄", currentTheme) {
            val order = listOf("side", "kokpit", "map", "stacked")
            prefs.layoutMode = order[(order.indexOf(prefs.layoutMode) + 1) % order.size]
            navigateTo(AppScreen.DASHBOARD)
        })
        dock.addView(space(4f))
        dock.addView(UiFactory.pillButton(this, "TV", currentTheme) { navigateTo(AppScreen.TV) })
        dock.addView(space(4f))
        dock.addView(UiFactory.pillButton(this, "Radyo", currentTheme) { navigateTo(AppScreen.RADIO) })
        dock.addView(space(4f))
        dock.addView(UiFactory.pillButton(this, "YT", currentTheme) { navigateTo(AppScreen.YOUTUBE) })
        dock.addView(space(4f))
        dock.addView(UiFactory.pillButton(this, "YM", currentTheme) { navigateTo(AppScreen.YM) })
        shell.addView(dock)

        rootFrame.addView(shell)
        setContentView(rootFrame)

        cardsView = dashboardCtrl.createCardsGridView(currentTheme)
        stageView = dashboardCtrl.createMediaStageView(currentTheme)
        mapView = mapCtrl.createView(currentTheme)
        renderDashboard()
    }

    private fun navigateTo(screen: AppScreen) {
        currentScreen = screen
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
            else -> stageView ?: dashboardCtrl.createMediaStageView(currentTheme)
        }
        (view.parent as? ViewGroup)?.removeView(view)
        bodyContainer.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
        if (screen == AppScreen.MAP) mapCtrl.invalidateMapSize()
    }

    private fun renderDashboard() {
        bodyContainer.removeAllViews()
        if (prefs.layoutMode == "auto" || prefs.layoutMode == "cockpit_home") {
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
            return
        }
        val cards = cardsView ?: dashboardCtrl.createCardsGridView(currentTheme).also { cardsView = it }
        val stage = stageView ?: dashboardCtrl.createMediaStageView(currentTheme).also { stageView = it }
        val mp = mapView ?: mapCtrl.createView(currentTheme).also { mapView = it }
        (cards.parent as? ViewGroup)?.removeView(cards)
        (stage.parent as? ViewGroup)?.removeView(stage)
        (mp.parent as? ViewGroup)?.removeView(mp)
        dashboardCtrl.refreshLayout()

        when (prefs.layoutMode) {
            "kokpit" -> {
                bodyContainer.orientation = LinearLayout.VERTICAL
                val wrap = FrameLayout(this)
                val inner = FrameLayout(this).apply {
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                        setMargins(UiFactory.dp(this@KapturProjectionCarActivity, 72f), UiFactory.dp(this@KapturProjectionCarActivity, 22f), UiFactory.dp(this@KapturProjectionCarActivity, 72f), UiFactory.dp(this@KapturProjectionCarActivity, 22f))
                    }
                }
                inner.addView(stage)
                wrap.addView(inner)
                val gauge = KokpitClusterView(this).apply {
                    accentColor = currentTheme.accent
                    secondaryColor = currentTheme.accentSecondary
                    speedKmh = locationHelper.speedKmh
                }
                kokpitClusterView = gauge
                wrap.addView(gauge)
                bodyContainer.addView(wrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
            }
            "map" -> {
                bodyContainer.orientation = LinearLayout.VERTICAL
                bodyContainer.addView(mp, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
            }
            else -> {
                // Default split: Left Cards | Right (Big Live Media + Live Map w/ Speedometer Dial)
                bodyContainer.orientation = LinearLayout.HORIZONTAL
                bodyContainer.addView(cards, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.34f))
                val rightCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                }
                rightCol.addView(stage, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.56f).apply {
                    bottomMargin = UiFactory.dp(this@KapturProjectionCarActivity, 5f)
                })
                rightCol.addView(mp, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.44f))
                bodyContainer.addView(rightCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.66f))
            }
        }
        handler.postDelayed({ mapCtrl.invalidateMapSize() }, 350L)
    }

    private fun startLocationAndData() {
        locationHelper.onUpdate = { lat, lon, speed, bearing ->
            prefs.cachedLat = lat
            prefs.cachedLon = lon
            handler.post {
                val compass = locationHelper.compassText()
                headerSpeedView?.speedKmh = speed
                kokpitClusterView?.speedKmh = speed
                dashboardCtrl.updateLocation(speed, compass, currentStreet)
                radioCtrl.updateSpeed(speed, compass)
                mapCtrl.updateLocation(lat, lon, speed, bearing, currentStreet)
            }
        }
        locationHelper.onStreetNeedRefresh = { lat, lon ->
            scope.launch {
                val (road, city) = locationHelper.reverseGeocode(lat, lon)
                currentStreet = road
                dockStreetLabel?.text = "📍 $road"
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
        scope.cancel()
        super.onDestroy()
    }

    override fun onConfigurationChanged(configuration: Configuration) {
        super.onConfigurationChanged(configuration)
        if (currentScreen == AppScreen.DASHBOARD) {
            cockpitHomeView = null
            renderDashboard()
        }
    }

    private fun space(dpVal: Float) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(UiFactory.dp(this@KapturProjectionCarActivity, dpVal), 1)
    }
}
