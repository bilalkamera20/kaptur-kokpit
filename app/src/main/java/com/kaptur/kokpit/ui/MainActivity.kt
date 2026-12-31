package com.kaptur.kokpit.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.R
import com.kaptur.kokpit.data.AppScreen
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.data.Themes
import com.kaptur.kokpit.service.EzanAlarmScheduler
import com.kaptur.kokpit.service.GeminiAssistant
import com.kaptur.kokpit.service.NaturalTtsManager
import com.kaptur.kokpit.service.PlaybackService
import com.kaptur.kokpit.service.WakeWordService
import com.kaptur.kokpit.ui.controllers.DashboardController
import com.kaptur.kokpit.ui.controllers.MapController
import com.kaptur.kokpit.ui.controllers.MapMediaControls
import com.kaptur.kokpit.ui.controllers.MediaController
import com.kaptur.kokpit.ui.controllers.RadioController
import com.kaptur.kokpit.ui.controllers.SettingsController
import com.kaptur.kokpit.ui.controllers.TvController
import com.kaptur.kokpit.ui.controllers.WebMediaController
import com.kaptur.kokpit.ui.views.CockpitTileIconView
import com.kaptur.kokpit.ui.views.PatternBackgroundView
import com.kaptur.kokpit.ui.views.SpeedometerView
import com.kaptur.kokpit.ui.views.UiFactory
import com.kaptur.kokpit.util.LocationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val app get() = KapturApp.instance
    private val prefs get() = app.prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var locationHelper: LocationHelper
    private lateinit var gemini: GeminiAssistant
    private lateinit var tts: NaturalTtsManager

    private var playbackService: PlaybackService? = null
    private var serviceBound = false
    private var inAppRecognizer: SpeechRecognizer? = null

    private var keyCaptureListener: ((Int) -> Unit)? = null
    private var lastHardwareTapMs = 0L
    private var hardwareTapCount = 0

    private var currentTheme: ThemePalette = Themes.byId("copper")
    private var currentScreen: AppScreen = AppScreen.DASHBOARD
    private var lastActiveMediaScreen: AppScreen = AppScreen.RADIO
    private var preMapDockVisibility: Int? = null
    private var currentStreet = "Mevcut Yol"
    private var currentBearing = 28f

    private lateinit var rootFrame: FrameLayout
    private lateinit var bgView: PatternBackgroundView
    private lateinit var shellContainer: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var contentRow: LinearLayout
    private lateinit var contentHost: FrameLayout
    private lateinit var sidebarPanel: LinearLayout
    private lateinit var sidebarHandle: TextView
    private lateinit var bodyContainer: LinearLayout
    private lateinit var leftSplitHolder: FrameLayout
    private lateinit var rightSplitHolder: FrameLayout
    private lateinit var dockBar: LinearLayout

    private data class SidebarItemRef(
        val id: String,
        val screen: AppScreen?,
        val box: LinearLayout,
        val icon: CockpitTileIconView,
        val label: TextView?
    )
    private val sidebarItems = mutableListOf<SidebarItemRef>()

    private var clockLabel: TextView? = null
    private var dateLabel: TextView? = null
    private var brandTitleLabel: TextView? = null
    private var brandSignLabel: TextView? = null
    private var brandLogoImg: ImageView? = null
    private var headerSpeedView: SpeedometerView? = null
    private var dockTrackTitle: TextView? = null
    private var dockTrackSub: TextView? = null
    private var dockPlayBtn: TextView? = null
    private var dockStreetLabel: TextView? = null
    private var voiceOverlay: LinearLayout? = null
    private var voiceStatusText: TextView? = null

    private lateinit var dashboardCtrl: DashboardController
    private lateinit var mapCtrl: MapController
    private lateinit var tvCtrl: TvController
    private lateinit var radioCtrl: RadioController
    private lateinit var mediaCtrl: MediaController
    private lateinit var ytCtrl: WebMediaController
    private lateinit var ymCtrl: WebMediaController
    private lateinit var settingsCtrl: SettingsController

    private var cockpitHomeView: View? = null
    private var dashboardView: View? = null
    private var mediaStageView: View? = null
    private var mapView: View? = null
    private var tvView: View? = null
    private var lastPartialText: String = ""
    private var voiceManualInput: android.widget.EditText? = null
    private var voiceSubmitted: Boolean = false
    private var sidebarExpanded: Boolean = true
    private var mapChromeHidden: Boolean = false
    private var sidebarDragStartX = 0f
    private var sidebarDragStartY = 0f
    private var sidebarStartLeft = 0
    private var sidebarStartTop = 0
    private var sidebarDragged = false
    private val sidebarAutoHideRunnable = Runnable {
        if (prefs.shortcutAutoHide && currentScreen != AppScreen.MAP) {
            sidebarExpanded = false
            applyShortcutVisibility()
        }
    }
    private val voiceWatchdog = Runnable {
        if (voiceOverlay?.visibility == View.VISIBLE && !voiceSubmitted) {
            if (lastPartialText.isNotBlank()) {
                val cmd = lastPartialText
                lastPartialText = ""
                voiceSubmitted = true
                stopInAppRecognizer()
                processVoiceCommand(cmd)
            } else {
                voiceStatusText?.text = "Süre doldu. Tekrar konuşun veya yazın."
                stopInAppRecognizer()
            }
        }
    }

    private val serviceConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val svc = (binder as PlaybackService.LocalBinder).getService()
            playbackService = svc
            serviceBound = true
            svc.onStateChanged = { title, sub, playing, isVideo ->
                runOnUiThread {
                    dockTrackTitle?.text = "♪ $title"
                    dockTrackSub?.text = sub
                    dockPlayBtn?.text = if (playing) "⏸" else "▶"
                    dashboardCtrl.updatePlaybackState(title, sub, playing, isVideo)
                    radioCtrl.updatePlaybackState(title, playing)
                    mapCtrl.refreshMediaControls()
                }
            }
            svc.onError = { msg ->
                runOnUiThread { Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show() }
            }
            // Immediately sync active playback state when re-binding!
            val curTitle = svc.currentTitle
            if (curTitle.isNotBlank()) {
                val isPlaying = svc.exoPlayer.isPlaying
                dockTrackTitle?.text = "♪ $curTitle"
                dockPlayBtn?.text = if (isPlaying) "⏸" else "▶"
                dashboardCtrl.updatePlaybackState(curTitle, if (isPlaying) "CANLI" else "Duraklatıldı", isPlaying, svc.currentIsVideo)
                dashboardCtrl.refreshHomeMediaMode()
                radioCtrl.updatePlaybackState(curTitle, isPlaying)
            }
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            playbackService = null
            serviceBound = false
        }
    }

    private val wakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val trailing = intent?.getStringExtra(WakeWordService.EXTRA_COMMAND).orEmpty()
            handleWakeWordTriggered(trailing)
        }
    }

    private val externalVoicePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) processVoiceCommand(spoken)
            else { hideVoiceOverlay(); resumeWakeWordIfEnabled() }
        } else {
            hideVoiceOverlay()
            resumeWakeWordIfEnabled()
        }
    }

    private val logoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            try { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            prefs.customLogoUri = it.toString()
            refreshBrandHeader()
            Toast.makeText(this, "Özel logo kaydedildi!", Toast.LENGTH_SHORT).show()
        }
    }

    private val homeHeroImagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            try { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            prefs.homeHeroImageUri = it.toString()
            dashboardCtrl.setHomeHeroImageUri(it.toString())
            Toast.makeText(this, "Ana ekran fotoğrafı kaydedildi!", Toast.LENGTH_SHORT).show()
        }
    }

    private val m3uPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            scope.launch {
                val txt = contentResolver.openInputStream(it)?.bufferedReader()?.readText().orEmpty()
                if (txt.isNotBlank()) {
                    app.m3uRepo.saveLocalImport(txt)
                    app.m3uRepo.loadChannels(forceRefresh = true)
                    Toast.makeText(this@MainActivity, "Yerel M3U içe aktarıldı!", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private val ezanPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            try { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            prefs.customEzanUri = it.toString()
            Toast.makeText(this, "Özel ezan sesi seçildi!", Toast.LENGTH_SHORT).show()
        }
    }

    private val mediaFilePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            try { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            val isVid = contentResolver.getType(it)?.startsWith("video") == true
            mediaCtrl.playUri(it.lastPathSegment ?: "Medya", it.toString(), isVid)
        }
    }

    private val clockTicker = object : Runnable {
        override fun run() {
            val now = Date()
            clockLabel?.text = SimpleDateFormat("HH:mm:ss", Locale("tr")).format(now)
            dateLabel?.text = SimpleDateFormat("d MMMM EEEE", Locale("tr")).format(now)
            if (Calendar.getInstance().get(Calendar.SECOND) == 0) {
                dashboardCtrl.tickPrayerCountdown()
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs.appExplicitlyClosed = false
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyOrientationPreference()

        currentTheme = Themes.byId(prefs.themeId)
        lastActiveMediaScreen = when (prefs.lastHomeMediaMode) {
            "tv" -> AppScreen.TV
            "media" -> AppScreen.MEDIA
            "youtube" -> AppScreen.YOUTUBE
            "ym" -> AppScreen.YM
            "radio" -> AppScreen.RADIO
            else -> AppScreen.RADIO
        }
        locationHelper = LocationHelper(this)
        gemini = GeminiAssistant(prefs)
        tts = NaturalTtsManager(this, prefs)

        initControllers()
        buildShellUi()
        bindServices()
        requestNeededPermissions()
        startLocationTracking()
        refreshWeatherAndPrayer()
        handler.post(clockTicker)

        val filter = IntentFilter(WakeWordService.BROADCAST_WAKE_DETECTED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(wakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(wakeReceiver, filter)
        }

        if (prefs.continuousListening) setWakeWordService(true)
        intent?.getStringExtra("open_screen")?.let { handleExternalJump(it) }
        if (prefs.introAnimation) showIntroSplash()
    }

    private fun initControllers() {
        dashboardCtrl = DashboardController(
            context = this,
            onOpenScreen = { navigateTo(it) },
            onMicClick = { triggerVoiceInput() },
            onQuickNavigate = { type -> navigateTo(AppScreen.MAP); mapCtrl.navigateSaved(type) },
            getPlaybackService = { playbackService },
            getLiveWebView = { isMusic -> if (isMusic) ymCtrl.getLiveView(currentTheme) else ytCtrl.getLiveView(currentTheme) },
            controlWebMedia = { isMusic, action -> if (isMusic) ymCtrl.controlPlayback(action) else ytCtrl.controlPlayback(action) },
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
        tvCtrl = TvController(this, scope, { playbackService }) { navigateTo(AppScreen.DASHBOARD) }
        radioCtrl = RadioController(this, scope, { playbackService }, { navigateTo(AppScreen.DASHBOARD) }, { triggerVoiceInput() })
        mediaCtrl = MediaController(this, scope, { playbackService }, { mediaFilePicker.launch(arrayOf("audio/*", "video/*")) }) { navigateTo(AppScreen.DASHBOARD) }
        ytCtrl = WebMediaController(this, false, { navigateTo(AppScreen.DASHBOARD) }, { triggerVoiceInput() })
        ymCtrl = WebMediaController(this, true, { navigateTo(AppScreen.DASHBOARD) }, { triggerVoiceInput() })
        settingsCtrl = SettingsController(
            context = this,
            onThemeChanged = { applyTheme(it) },
            onLayoutChanged = { applyOrientationPreference(); rebuildShortcutRail(); rebuildLayoutSplit() },
            onLogoChanged = { refreshBrandHeader() },
            onToggleWakeWord = { setWakeWordService(it) },
            onTestGreeting = {
                val g = gemini.personalizedGreeting()
                showVoiceOverlay(g)
                tts.speak(g) {
                    runOnUiThread {
                        if (tts.lastTtsStatus.isNotBlank()) Toast.makeText(this, tts.lastTtsStatus, Toast.LENGTH_SHORT).show()
                        hideVoiceOverlay()
                    }
                }
            },
            onTestGeminiApi = { cb ->
                scope.launch {
                    val (ok, msg) = gemini.testApiKey()
                    cb(ok, msg)
                }
            },
            getInstalledTurkishVoices = { tts.getInstalledTurkishVoices() },
            onRequestKeyCapture = { listener -> keyCaptureListener = listener },
            onSaveCurrentSpot = { type, label -> mapCtrl.saveCurrentLocation(type, label) },
            onPickLogoImage = { logoPicker.launch(arrayOf("image/*")) },
            onPickHeroImage = { homeHeroImagePicker.launch(arrayOf("image/*")) },
            onPickM3uFile = { m3uPicker.launch(arrayOf("*/*")) },
            onPickEzanFile = { ezanPicker.launch(arrayOf("audio/*")) },
            onRefreshData = {
                refreshWeatherAndPrayer()
                EzanAlarmScheduler.scheduleNextAsync(this)
                scope.launch { app.m3uRepo.loadChannels(forceRefresh = true) }
            },
            onGreetingChanged = { dashboardCtrl.refreshGreetingSettings() },
            onShortcutSettingsChanged = { applyShortcutSettings() },
            onBack = { navigateTo(AppScreen.DASHBOARD) }
        )
    }

    private fun currentMapMediaControls(): MapMediaControls {
        val screen = lastActiveMediaScreen
        val isWeb = screen == AppScreen.YOUTUBE || screen == AppScreen.YM
        val service = playbackService ?: PlaybackService.activeInstance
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

    private fun buildShellUi() {
        rootFrame = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        bgView = PatternBackgroundView(this).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            applyTheme(currentTheme)
        }
        rootFrame.addView(bgView)

        shellContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }

        // Apply Android system bar / cutout insets cleanly
        ViewCompat.setOnApplyWindowInsetsListener(shellContainer) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        topBar = buildTopHeader()
        contentHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            clipChildren = false
            clipToPadding = false
        }
        contentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            setPadding(
                UiFactory.dp(this@MainActivity, 5f),
                UiFactory.dp(this@MainActivity, 3f),
                UiFactory.dp(this@MainActivity, 5f),
                UiFactory.dp(this@MainActivity, 4f)
            )
        }
        bodyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
        }
        contentRow.addView(bodyContainer)
        contentHost.addView(contentRow)
        sidebarPanel = buildLeftSidebar()
        sidebarHandle = buildShortcutHandle()
        contentHost.addView(sidebarPanel)
        contentHost.addView(sidebarHandle)

        leftSplitHolder = FrameLayout(this)
        rightSplitHolder = FrameLayout(this)
        dockBar = buildBottomDock().apply { visibility = View.GONE }

        shellContainer.addView(topBar)
        shellContainer.addView(contentHost)
        shellContainer.addView(dockBar)
        rootFrame.addView(shellContainer)

        buildVoiceOverlay()
        setContentView(rootFrame)

        dashboardView = dashboardCtrl.createCardsGridView(currentTheme)
        mediaStageView = dashboardCtrl.createMediaStageView(currentTheme)
        mapView = mapCtrl.createView(currentTheme)
        rebuildLayoutSplit()
        contentHost.post {
            applyShortcutPosition()
            applyShortcutVisibility()
            scheduleShortcutAutoHide()
        }
        updateSidebarHighlights()
    }

    private fun buildTopHeader(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                UiFactory.dp(this@MainActivity, 10f),
                UiFactory.dp(this@MainActivity, 5f),
                UiFactory.dp(this@MainActivity, 10f),
                UiFactory.dp(this@MainActivity, 5f)
            )
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                val m = UiFactory.dp(this@MainActivity, 5f)
                setMargins(m, UiFactory.dp(this@MainActivity, 4f), m, UiFactory.dp(this@MainActivity, 2f))
            }
            background = UiFactory.beveledPanelBg(this@MainActivity, currentTheme, radiusDp = 16f, strokeDp = 1.6f)
        }

        // Brand Logo + KAPTUR / Kokpit (tap = Home, long-press = quick cycle theme!)
        val brandBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { navigateTo(AppScreen.DASHBOARD) }
            setOnLongClickListener { cycleThemeQuick(); true }
        }
        brandLogoImg = ImageView(this).apply {
            val sz = UiFactory.dp(this@MainActivity, 40f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val brandTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(this@MainActivity, 6f), 0, UiFactory.dp(this@MainActivity, 8f), 0)
        }
        brandTitleLabel = TextView(this).apply {
            textSize = 15.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.accentBright)
            letterSpacing = 0.04f
            maxLines = 1
        }
        brandSignLabel = TextView(this).apply {
            textSize = 10f
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            setTextColor(currentTheme.textSecondary)
            maxLines = 1
        }
        brandTexts.addView(brandTitleLabel)
        brandTexts.addView(brandSignLabel)
        brandBox.addView(brandLogoImg)
        brandBox.addView(brandTexts)
        refreshBrandHeader()
        bar.addView(brandBox)

        // Center: Segmented Horizontal Speedometer Gauge (0..240 km/s) visible in BOTH landscape & portrait!
        headerSpeedView = SpeedometerView(this).apply {
            style = SpeedometerView.STYLE_LINEAR
            accentColor = currentTheme.accent
            accentBrightColor = currentTheme.accentBright
            secondaryColor = currentTheme.accentSecondary
            trackColor = currentTheme.gaugeTrack
            layoutParams = LinearLayout.LayoutParams(0, UiFactory.dp(this@MainActivity, 38f), 1f).apply {
                marginStart = UiFactory.dp(this@MainActivity, 4f)
                marginEnd = UiFactory.dp(this@MainActivity, 8f)
            }
        }
        bar.addView(headerSpeedView)

        // Right: Live Clock + Turkish Date
        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(UiFactory.dp(this@MainActivity, 4f), 0, UiFactory.dp(this@MainActivity, 2f), 0)
        }
        clockLabel = TextView(this).apply {
            text = SimpleDateFormat("HH:mm:ss", Locale("tr")).format(Date())
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.textPrimary)
            maxLines = 1
        }
        dateLabel = TextView(this).apply {
            text = SimpleDateFormat("d MMMM EEEE", Locale("tr")).format(Date())
            textSize = 9.5f
            setTextColor(currentTheme.textSecondary)
            maxLines = 1
        }
        clockBox.addView(clockLabel)
        clockBox.addView(dateLabel)
        bar.addView(clockBox)
        return bar
    }

    private fun buildLeftSidebar(): LinearLayout {
        sidebarItems.clear()
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val sbW = UiFactory.dp(this, (if (isLand) 70f else 66f) * prefs.navScale)
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(sbW, 0)
            background = UiFactory.sidebarBg(this@MainActivity, currentTheme, radiusDp = 18f)
            setPadding(
                UiFactory.dp(this@MainActivity, 3f),
                UiFactory.dp(this@MainActivity, 3f),
                UiFactory.dp(this@MainActivity, 3f),
                UiFactory.dp(this@MainActivity, 3f)
            )
        }

        val railHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiFactory.dp(this@MainActivity, 30f))
        }
        val dragGrip = TextView(this).apply {
            text = "☰ MENÜ"
            textSize = if (isLand) 8f else 9f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            setTextColor(currentTheme.accentBright)
            contentDescription = "Kısayol menüsünü sürükle"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        installShortcutDrag(dragGrip)
        val hideButton = TextView(this).apply {
            text = "×"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(currentTheme.textPrimary)
            contentDescription = "Kısayol menüsünü gizle"
            layoutParams = LinearLayout.LayoutParams(UiFactory.dp(this@MainActivity, 24f), LinearLayout.LayoutParams.MATCH_PARENT)
            setOnClickListener {
                prefs.shortcutPanelEnabled = false
                sidebarExpanded = false
                applyShortcutVisibility()
            }
        }
        railHeader.addView(dragGrip)
        railHeader.addView(hideButton)
        rail.addView(railHeader)

        data class RailDef(val id: String, val label: String?, val iconType: String, val screen: AppScreen?, val action: () -> Unit)
        val defs = listOf(
            RailDef("home", "Ana\nMenü", CockpitTileIconView.SIDE_HOME, AppScreen.DASHBOARD) { navigateTo(AppScreen.DASHBOARD) },
            RailDef("radio", "Radyo", CockpitTileIconView.SIDE_RADIO, AppScreen.RADIO) { navigateTo(AppScreen.RADIO) },
            RailDef("tv", "TV", CockpitTileIconView.SIDE_TV, AppScreen.TV) { navigateTo(AppScreen.TV) },
            RailDef("nav", "Navigasyon", CockpitTileIconView.SIDE_NAV, AppScreen.MAP) { navigateTo(AppScreen.MAP) },
            RailDef("media", "Medya", CockpitTileIconView.SIDE_MEDIA, AppScreen.MEDIA) { navigateTo(AppScreen.MEDIA) },
            RailDef("settings", "Ayarlar", CockpitTileIconView.SIDE_SETTINGS, AppScreen.SETTINGS) { navigateTo(AppScreen.SETTINGS) },
            RailDef("mic", null, CockpitTileIconView.SIDE_MIC, null) { triggerVoiceInput() },
            RailDef("power", null, CockpitTileIconView.SIDE_POWER, null) {
                com.kaptur.kokpit.util.AppExitHelper.exitCompletely(this, this)
            }
        )

        defs.forEach { d ->
            val itemBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                    val verticalGap = if (isLand) 0.5f else 1.5f
                    setMargins(UiFactory.dp(this@MainActivity, 2f), UiFactory.dp(this@MainActivity, verticalGap), UiFactory.dp(this@MainActivity, 2f), UiFactory.dp(this@MainActivity, verticalGap))
                }
                setOnClickListener { d.action() }
            }
            val iconSz = UiFactory.dp(this, when (d.id) {
                "power" -> if (isLand) 34f else 40f
                "mic" -> if (isLand) 22f else 30f
                else -> if (isLand) 20f else 26f
            })
            val iconView = CockpitTileIconView(this).apply {
                iconType = d.iconType
                accentColor = currentTheme.accent
                accentBrightColor = currentTheme.accentBright
                secondaryColor = currentTheme.accentSecondary
                layoutParams = LinearLayout.LayoutParams(iconSz, iconSz)
            }
            itemBox.addView(iconView)
            var lblView: TextView? = null
            if (d.label != null) {
                lblView = TextView(this).apply {
                    text = d.label
                    textSize = if (isLand) 7.2f else 8.4f
                    gravity = Gravity.CENTER
                    setTextColor(currentTheme.textPrimary)
                    maxLines = 2
                    includeFontPadding = false
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setLineSpacing(0f, if (isLand) 0.78f else 0.9f)
                    setPadding(0, UiFactory.dp(this@MainActivity, if (isLand) 0f else 1.5f), 0, 0)
                }
                itemBox.addView(lblView)
            }
            rail.addView(itemBox)
            sidebarItems.add(SidebarItemRef(d.id, d.screen, itemBox, iconView, lblView))
        }
        return rail
    }

    private fun buildShortcutHandle(): TextView = TextView(this).apply {
        text = "☰\nMENÜ"
        textSize = 9f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setTextColor(currentTheme.accentBright)
        contentDescription = "Kısayol menüsünü açmak için dokunun veya çekin"
        background = UiFactory.sidebarBg(this@MainActivity, currentTheme, radiusDp = 14f)
        elevation = UiFactory.dp(this@MainActivity, 7f).toFloat()
        layoutParams = FrameLayout.LayoutParams(UiFactory.dp(this@MainActivity, 56f), UiFactory.dp(this@MainActivity, 50f))
        setOnClickListener { openShortcutPanel() }
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    val lp = view.layoutParams as FrameLayout.LayoutParams
                    sidebarDragStartX = event.rawX
                    sidebarDragStartY = event.rawY
                    sidebarStartLeft = lp.leftMargin
                    sidebarStartTop = lp.topMargin
                    sidebarDragged = false
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - sidebarDragStartX
                    val dy = event.rawY - sidebarDragStartY
                    if (!sidebarDragged && (kotlin.math.abs(dx) > UiFactory.dp(this@MainActivity, 8f) || kotlin.math.abs(dy) > UiFactory.dp(this@MainActivity, 8f))) sidebarDragged = true
                    if (sidebarDragged) {
                        val lp = view.layoutParams as FrameLayout.LayoutParams
                        val bounded = boundedShortcutPosition(sidebarStartLeft + dx.toInt(), sidebarStartTop + dy.toInt(), shortcutPanelWidth(), shortcutPanelHeight())
                        lp.leftMargin = bounded.first
                        lp.topMargin = bounded.second
                        view.layoutParams = lp
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    if (sidebarDragged) {
                        val lp = view.layoutParams as FrameLayout.LayoutParams
                        saveShortcutPosition(lp.leftMargin, lp.topMargin)
                        applyShortcutPosition()
                    }
                    performClick()
                    true
                }
                android.view.MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
    }

    private fun installShortcutDrag(grip: View) {
        grip.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    val lp = sidebarPanel.layoutParams as? FrameLayout.LayoutParams ?: return@setOnTouchListener false
                    sidebarDragStartX = event.rawX
                    sidebarDragStartY = event.rawY
                    sidebarStartLeft = lp.leftMargin
                    sidebarStartTop = lp.topMargin
                    sidebarDragged = false
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - sidebarDragStartX
                    val dy = event.rawY - sidebarDragStartY
                    if (!sidebarDragged && (kotlin.math.abs(dx) > UiFactory.dp(this, 6f) || kotlin.math.abs(dy) > UiFactory.dp(this, 6f))) sidebarDragged = true
                    if (sidebarDragged) {
                        val lp = sidebarPanel.layoutParams as? FrameLayout.LayoutParams ?: return@setOnTouchListener true
                        val bounded = boundedShortcutPosition(sidebarStartLeft + dx.toInt(), sidebarStartTop + dy.toInt(), lp.width, lp.height)
                        lp.leftMargin = bounded.first
                        lp.topMargin = bounded.second
                        sidebarPanel.layoutParams = lp
                        (sidebarHandle.layoutParams as? FrameLayout.LayoutParams)?.let { handleLp ->
                            handleLp.leftMargin = bounded.first
                            handleLp.topMargin = bounded.second
                            sidebarHandle.layoutParams = handleLp
                        }
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    if (sidebarDragged) {
                        val lp = sidebarPanel.layoutParams as? FrameLayout.LayoutParams
                        if (lp != null) saveShortcutPosition(lp.leftMargin, lp.topMargin)
                    }
                    true
                }
                android.view.MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
    }

    private fun shortcutPanelWidth(): Int = UiFactory.dp(
        this,
        (if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 70f else 66f) * prefs.navScale
    )

    private fun shortcutPanelHeight(): Int {
        val available = contentHost.height.takeIf { it > 0 }
            ?: UiFactory.dp(this, (resources.configuration.screenHeightDp.takeIf { it > 0 } ?: 600).toFloat())
        val ratio = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 0.84f else 0.76f
        return (available - UiFactory.dp(this, 12f)).coerceAtLeast(UiFactory.dp(this, 140f)).let { minOf(it, (available * ratio).toInt()) }
    }

    private fun boundedShortcutPosition(left: Int, top: Int, width: Int, height: Int): Pair<Int, Int> {
        val maxLeft = (contentHost.width - width).coerceAtLeast(0)
        val maxTop = (contentHost.height - height).coerceAtLeast(0)
        return left.coerceIn(0, maxLeft) to top.coerceIn(0, maxTop)
    }

    private fun applyShortcutPosition() {
        if (!::contentHost.isInitialized || !::sidebarPanel.isInitialized || !::sidebarHandle.isInitialized) return
        if (contentHost.width <= 0 || contentHost.height <= 0) {
            contentHost.post { applyShortcutPosition() }
            return
        }
        val width = shortcutPanelWidth()
        val height = shortcutPanelHeight()
        val maxLeft = (contentHost.width - width).coerceAtLeast(0)
        val maxTop = (contentHost.height - height).coerceAtLeast(0)
        val left = (prefs.shortcutPositionX * maxLeft).toInt().coerceIn(0, maxLeft)
        val top = (prefs.shortcutPositionY * maxTop).toInt().coerceIn(0, maxTop)
        sidebarPanel.layoutParams = FrameLayout.LayoutParams(width, height).apply { leftMargin = left; topMargin = top }
        sidebarHandle.layoutParams = FrameLayout.LayoutParams(UiFactory.dp(this, 56f), UiFactory.dp(this, 50f)).apply {
            leftMargin = left.coerceIn(0, (contentHost.width - widthOfHandle()).coerceAtLeast(0))
            topMargin = top.coerceIn(0, (contentHost.height - UiFactory.dp(this@MainActivity, 50f)).coerceAtLeast(0))
        }
    }

    private fun widthOfHandle(): Int = UiFactory.dp(this, 56f)

    private fun saveShortcutPosition(left: Int, top: Int) {
        if (contentHost.width <= 0 || contentHost.height <= 0) return
        val width = sidebarPanel.layoutParams.width.takeIf { it > 0 } ?: shortcutPanelWidth()
        val height = sidebarPanel.layoutParams.height.takeIf { it > 0 } ?: shortcutPanelHeight()
        val bounded = boundedShortcutPosition(left, top, width, height)
        prefs.shortcutPositionX = if (contentHost.width > width) bounded.first.toFloat() / (contentHost.width - width) else 0f
        prefs.shortcutPositionY = if (contentHost.height > height) bounded.second.toFloat() / (contentHost.height - height) else 0f
    }

    private fun openShortcutPanel() {
        prefs.shortcutPanelEnabled = true
        sidebarExpanded = true
        applyShortcutPosition()
        applyShortcutVisibility()
        scheduleShortcutAutoHide()
    }

    private fun applyShortcutSettings() {
        if (prefs.shortcutPanelEnabled) sidebarExpanded = true else sidebarExpanded = false
        applyShortcutVisibility()
        scheduleShortcutAutoHide()
    }

    private fun rebuildShortcutRail() {
        if (!::contentHost.isInitialized || !::sidebarPanel.isInitialized || !::sidebarHandle.isInitialized) return
        contentHost.removeView(sidebarPanel)
        contentHost.removeView(sidebarHandle)
        sidebarPanel = buildLeftSidebar()
        sidebarHandle = buildShortcutHandle()
        contentHost.addView(sidebarPanel)
        contentHost.addView(sidebarHandle)
        contentHost.post {
            applyShortcutPosition()
            applyShortcutVisibility()
        }
    }

    private fun applyShortcutVisibility() {
        if (!::sidebarPanel.isInitialized || !::sidebarHandle.isInitialized) return
        val immersive = mapChromeHidden || currentScreen == AppScreen.MAP
        sidebarPanel.visibility = if (!immersive && prefs.shortcutPanelEnabled && sidebarExpanded) View.VISIBLE else View.GONE
        sidebarHandle.visibility = if (!immersive && (!prefs.shortcutPanelEnabled || !sidebarExpanded)) View.VISIBLE else View.GONE
    }

    private fun scheduleShortcutAutoHide() {
        handler.removeCallbacks(sidebarAutoHideRunnable)
        if (prefs.shortcutAutoHide && prefs.shortcutPanelEnabled && sidebarExpanded && currentScreen != AppScreen.MAP) {
            handler.postDelayed(sidebarAutoHideRunnable, 5000L)
        }
    }

    private fun updateSidebarHighlights() {
        val t = currentTheme
        sidebarPanel.background = UiFactory.sidebarBg(this, t, radiusDp = 18f)
        sidebarItems.forEach { item ->
            val active = item.screen != null && item.screen == currentScreen
            item.icon.accentColor = t.accent
            item.icon.accentBrightColor = if (active) Color.WHITE else t.accentBright
            item.icon.secondaryColor = t.accentSecondary
            item.label?.setTextColor(if (active) t.accentBright else t.textPrimary)
            item.box.background = if (active) {
                UiFactory.glassCardBg(this, UiFactory.withAlpha(t.accent, 65), UiFactory.withAlpha(t.accentBright, 190), 12f, 1.1f)
            } else null
        }
    }

    private fun buildBottomDock(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(this@MainActivity, 8f), UiFactory.dp(this@MainActivity, 5f), UiFactory.dp(this@MainActivity, 8f), UiFactory.dp(this@MainActivity, 5f))
            background = UiFactory.glassCardBg(this@MainActivity, currentTheme.cardBg, currentTheme.cardStroke, 0f, 0.8f)
        }
        bar.addView(UiFactory.roundIconBtn(this, "🎨", currentTheme, 34f) { cycleThemeQuick() })
        bar.addView(space(4f))
        bar.addView(UiFactory.roundIconBtn(this, "⏮", currentTheme, 34f) { playbackService?.skipPrev() })
        bar.addView(space(4f))
        dockPlayBtn = UiFactory.roundIconBtn(this, "▶", currentTheme, 38f, highlighted = true) { playbackService?.togglePlayPause() }
        bar.addView(dockPlayBtn)
        bar.addView(space(4f))
        bar.addView(UiFactory.roundIconBtn(this, "⏭", currentTheme, 34f) { playbackService?.skipNext() })
        bar.addView(space(6f))

        val mediaBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (playbackService?.currentIsRadio == true) navigateTo(AppScreen.RADIO) else navigateTo(AppScreen.TV)
            }
        }
        dockTrackTitle = TextView(this).apply { text = "♪ Radyom Hazır"; textSize = 12f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary); maxLines = 1 }
        dockTrackSub = TextView(this).apply { text = "Çalmak için dokunun"; textSize = 9.5f; setTextColor(currentTheme.textSecondary); maxLines = 1 }
        mediaBox.addView(dockTrackTitle)
        mediaBox.addView(dockTrackSub)
        bar.addView(mediaBox)

        dockStreetLabel = TextView(this).apply {
            text = "📍 Yol"
            textSize = 10.5f
            setTextColor(currentTheme.accentSecondary)
            maxLines = 1
            setPadding(UiFactory.dp(this@MainActivity, 4f), 0, UiFactory.dp(this@MainActivity, 4f), 0)
            setOnClickListener { navigateTo(AppScreen.MAP) }
        }
        bar.addView(dockStreetLabel)

        bar.addView(UiFactory.pillButton(this, "⇄", currentTheme) {
            val order = listOf("side", "kokpit", "stacked", "dashboard", "map")
            prefs.layoutMode = order[(order.indexOf(prefs.layoutMode) + 1) % order.size]
            if (currentScreen == AppScreen.DASHBOARD) rebuildLayoutSplit()
            else navigateTo(AppScreen.DASHBOARD)
        })
        bar.addView(space(3f))
        bar.addView(UiFactory.pillButton(this, "TV", currentTheme) { navigateTo(AppScreen.TV) })
        bar.addView(space(3f))
        bar.addView(UiFactory.pillButton(this, "YT", currentTheme) { navigateTo(AppScreen.YOUTUBE) })
        bar.addView(space(3f))
        bar.addView(UiFactory.pillButton(this, "YM", currentTheme) { navigateTo(AppScreen.YM) })
        return bar
    }

    private fun buildVoiceOverlay() {
        voiceOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(UiFactory.dp(this@MainActivity, 18f), UiFactory.dp(this@MainActivity, 16f), UiFactory.dp(this@MainActivity, 18f), UiFactory.dp(this@MainActivity, 16f))
            background = UiFactory.beveledPanelBg(this@MainActivity, currentTheme, radiusDp = 22f, strokeDp = 2f, fillOverride = Color.parseColor("#F50A0604"))
            layoutParams = FrameLayout.LayoutParams(UiFactory.dp(this@MainActivity, 330f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }
        voiceOverlay?.addView(TextView(this).apply { text = "🎙️ ${prefs.brandName} Asistan"; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accentBright) })
        voiceStatusText = TextView(this).apply {
            text = "Sizi dinliyorum..."
            textSize = 13.5f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(0, UiFactory.dp(this@MainActivity, 8f), 0, UiFactory.dp(this@MainActivity, 8f))
        }
        voiceOverlay?.addView(voiceStatusText)
        val input = android.widget.EditText(this).apply {
            hint = "Veya buraya yazın (örn: YouTube derbeder aç)"
            setHintTextColor(Color.parseColor("#8595AE"))
            setTextColor(Color.parseColor("#F8FAFC"))
            highlightColor = Color.parseColor("#4428C8F0")
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            textSize = 12.5f
            isSingleLine = true
            setPadding(UiFactory.dp(this@MainActivity, 12f), UiFactory.dp(this@MainActivity, 8f), UiFactory.dp(this@MainActivity, 12f), UiFactory.dp(this@MainActivity, 8f))
            background = UiFactory.glassCardBg(this@MainActivity, Color.parseColor("#1A2334"), currentTheme.cardStroke, 12f, 1.2f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = UiFactory.dp(this@MainActivity, 8f) }
        }
        voiceManualInput = input
        voiceOverlay?.addView(input)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        btnRow.addView(UiFactory.pillButton(this, "Gönder", currentTheme, true) {
            val txt = input.text.toString().trim().ifBlank { lastPartialText }
            if (txt.isNotBlank()) {
                input.setText("")
                stopInAppRecognizer()
                handler.removeCallbacks(voiceWatchdog)
                processVoiceCommand(txt)
            }
        })
        btnRow.addView(space(5f))
        btnRow.addView(UiFactory.pillButton(this, "🔄 Dinle", currentTheme) {
            startInAppListening()
        })
        btnRow.addView(space(5f))
        btnRow.addView(UiFactory.pillButton(this, "Kapat", currentTheme) {
            handler.removeCallbacks(voiceWatchdog)
            stopInAppRecognizer()
            tts.stop()
            hideVoiceOverlay()
            resumeWakeWordIfEnabled()
        })
        voiceOverlay?.addView(btnRow)
        rootFrame.addView(voiceOverlay)
    }

    private fun showIntroSplash() {
        val splash = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(UiFactory.withAlpha(currentTheme.bgBottom, 248))
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        splash.addView(ImageView(this).apply {
            setImageResource(if (currentTheme.isCopperLogo) R.drawable.kaptur_emblem_copper else R.drawable.kaptur_emblem)
            val sz = UiFactory.dp(this@MainActivity, 140f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
        })
        splash.addView(TextView(this).apply { text = prefs.brandName; textSize = 26f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accentBright); setPadding(0, UiFactory.dp(this@MainActivity, 10f), 0, 0) })
        val greet = if (prefs.userName.isNotBlank()) "Hoş geldiniz, ${prefs.userName}" else prefs.signatureText
        splash.addView(TextView(this).apply { text = greet; textSize = 14f; setTextColor(currentTheme.textSecondary) })
        rootFrame.addView(splash)
        splash.animate().alpha(0f).setStartDelay(950L).setDuration(400L).withEndAction { rootFrame.removeView(splash) }.start()
    }

    private fun navigateTo(screen: AppScreen) {
        currentScreen = screen
        mapCtrl.setMediaControlsActive(screen == AppScreen.MAP)
        if (screen == AppScreen.RADIO || screen == AppScreen.TV || screen == AppScreen.IPTV ||
            screen == AppScreen.MEDIA || screen == AppScreen.YOUTUBE || screen == AppScreen.YM
        ) lastActiveMediaScreen = screen
        prefs.lastScreen = screen.name
        when (screen) {
            AppScreen.RADIO -> dashboardCtrl.setHomeWebMediaMode("radio")
            AppScreen.TV, AppScreen.IPTV -> dashboardCtrl.setHomeWebMediaMode("tv")
            AppScreen.MEDIA -> dashboardCtrl.setHomeWebMediaMode("media")
            AppScreen.YOUTUBE -> dashboardCtrl.setHomeWebMediaMode("youtube")
            AppScreen.YM -> dashboardCtrl.setHomeWebMediaMode("ym")
            else -> Unit
        }
        updateSidebarHighlights()
        setMapImmersiveChrome(screen == AppScreen.MAP)
        if (screen != AppScreen.MAP) {
            applyShortcutVisibility()
            scheduleShortcutAutoHide()
        }
        if (screen == AppScreen.DASHBOARD) {
            dashboardCtrl.refreshHomeMediaMode()
            rebuildLayoutSplit()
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
            AppScreen.SETTINGS -> settingsCtrl.createView(currentTheme)
            AppScreen.DASHBOARD -> cockpitHomeView ?: dashboardCtrl.createCockpitHomeView(currentTheme, resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        }
        (view.parent as? ViewGroup)?.removeView(view)
        bodyContainer.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
        if (screen == AppScreen.MAP) {
            mapCtrl.refreshMediaControls()
            mapCtrl.invalidateMapSize()
        }
    }

    private fun setMapImmersiveChrome(immersive: Boolean) {
        if (!::topBar.isInitialized || !::contentRow.isInitialized || !::sidebarPanel.isInitialized) return
        mapChromeHidden = immersive
        topBar.visibility = if (immersive) View.GONE else View.VISIBLE
        applyShortcutVisibility()
        if (immersive) {
            if (preMapDockVisibility == null && ::dockBar.isInitialized) preMapDockVisibility = dockBar.visibility
            if (::dockBar.isInitialized) dockBar.visibility = View.GONE
            contentRow.setPadding(0, 0, 0, 0)
            (bodyContainer.layoutParams as? LinearLayout.LayoutParams)?.apply {
                marginStart = 0
                topMargin = 0
                bottomMargin = 0
            }
            WindowCompat.getInsetsController(window, shellContainer).apply {
                systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        } else {
            contentRow.setPadding(
                UiFactory.dp(this, 5f), UiFactory.dp(this, 3f),
                UiFactory.dp(this, 5f), UiFactory.dp(this, 4f)
            )
            (bodyContainer.layoutParams as? LinearLayout.LayoutParams)?.apply {
                marginStart = UiFactory.dp(this@MainActivity, 4f)
            }
            preMapDockVisibility?.let { if (::dockBar.isInitialized) dockBar.visibility = it }
            preMapDockVisibility = null
            WindowCompat.getInsetsController(window, shellContainer).show(WindowInsetsCompat.Type.systemBars())
            applyShortcutPosition()
        }
        contentRow.requestLayout()
    }

    private var kokpitClusterView: com.kaptur.kokpit.ui.views.KokpitClusterView? = null

    private fun rebuildLayoutSplit() {
        if (currentScreen != AppScreen.DASHBOARD) {
            navigateTo(currentScreen)
            return
        }
        bodyContainer.removeAllViews()
        (cockpitHomeView?.parent as? ViewGroup)?.removeView(cockpitHomeView)
        (dashboardView?.parent as? ViewGroup)?.removeView(dashboardView)
        (mediaStageView?.parent as? ViewGroup)?.removeView(mediaStageView)
        (mapView?.parent as? ViewGroup)?.removeView(mapView)
        leftSplitHolder.removeAllViews()
        rightSplitHolder.removeAllViews()

        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val effectiveMode = when (prefs.layoutMode) {
            "auto", "cockpit_home" -> "cockpit_home"
            else -> prefs.layoutMode
        }

        // Hide redundant bottom dock on the clean 1:1 cockpit home screen
        dockBar.visibility = if (effectiveMode == "cockpit_home") View.GONE else View.VISIBLE

        if (effectiveMode == "cockpit_home") {
            bodyContainer.orientation = LinearLayout.VERTICAL
            val home = dashboardCtrl.createCockpitHomeView(currentTheme, isLandscape)
            cockpitHomeView = home
            bodyContainer.addView(home, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
            updateSidebarHighlights()
            return
        }

        val cards = dashboardView ?: dashboardCtrl.createCardsGridView(currentTheme).also { dashboardView = it }
        val stage = mediaStageView ?: dashboardCtrl.createMediaStageView(currentTheme).also { mediaStageView = it }
        val mp = mapView ?: mapCtrl.createView(currentTheme).also { mapView = it }
        dashboardCtrl.refreshLayout()

        when (effectiveMode) {
            "kokpit" -> {
                bodyContainer.orientation = LinearLayout.VERTICAL
                val clusterWrap = FrameLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
                    setPadding(UiFactory.dp(this@MainActivity, 6f), UiFactory.dp(this@MainActivity, 4f), UiFactory.dp(this@MainActivity, 6f), UiFactory.dp(this@MainActivity, 4f))
                }
                val innerStage = FrameLayout(this).apply {
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                        val sidePad = UiFactory.dp(this@MainActivity, if (isLandscape) 86f else 42f)
                        val vPad = UiFactory.dp(this@MainActivity, 26f)
                        setMargins(sidePad, vPad, sidePad, vPad)
                    }
                }
                innerStage.addView(stage)
                clusterWrap.addView(innerStage)
                val gauge = com.kaptur.kokpit.ui.views.KokpitClusterView(this).apply {
                    accentColor = currentTheme.accent
                    accentBrightColor = currentTheme.accentBright
                    secondaryColor = currentTheme.accentSecondary
                    speedKmh = locationHelper.speedKmh
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                }
                kokpitClusterView = gauge
                clusterWrap.addView(gauge)
                bodyContainer.addView(clusterWrap)
            }
            "side" -> {
                bodyContainer.orientation = LinearLayout.HORIZONTAL
                leftSplitHolder.addView(cards)
                val rightCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                }
                val stageLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, if (isLandscape) 0.56f else 0.58f).apply {
                    bottomMargin = UiFactory.dp(this@MainActivity, 5f)
                }
                val mapLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, if (isLandscape) 0.44f else 0.42f)
                rightCol.addView(stage, stageLp)
                rightCol.addView(mp, mapLp)
                rightSplitHolder.addView(rightCol)

                val leftW = if (isLandscape) 0.34f else 0.39f
                val rightW = 1f - leftW
                bodyContainer.addView(leftSplitHolder, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, leftW))
                bodyContainer.addView(rightSplitHolder, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, rightW))
            }
            "stacked" -> {
                bodyContainer.orientation = LinearLayout.VERTICAL
                leftSplitHolder.addView(stage)
                rightSplitHolder.addView(mp)
                bodyContainer.addView(leftSplitHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.56f))
                bodyContainer.addView(rightSplitHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.44f))
            }
            "map" -> {
                bodyContainer.orientation = LinearLayout.VERTICAL
                bodyContainer.addView(mp, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
            }
            else -> {
                bodyContainer.orientation = LinearLayout.VERTICAL
                bodyContainer.addView(stage, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.55f))
                bodyContainer.addView(cards, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.45f))
            }
        }
        updateSidebarHighlights()
        handler.postDelayed({ mapCtrl.invalidateMapSize() }, 350L)
    }

    private fun refreshBrandHeader() {
        brandTitleLabel?.text = prefs.brandName
        brandSignLabel?.text = prefs.signatureText.ifBlank { "Kokpit" }
        val custom = prefs.customLogoUri
        if (custom.isNotBlank()) {
            try { brandLogoImg?.setImageURI(Uri.parse(custom)); return } catch (_: Exception) {}
        }
        brandLogoImg?.setImageResource(
            if (currentTheme.isCopperLogo) R.drawable.kaptur_emblem_copper else R.drawable.kaptur_emblem
        )
    }

    private fun applyTheme(theme: ThemePalette) {
        currentTheme = theme
        bgView.applyTheme(theme)
        headerSpeedView?.accentColor = theme.accent
        headerSpeedView?.accentBrightColor = theme.accentBright
        headerSpeedView?.secondaryColor = theme.accentSecondary
        headerSpeedView?.trackColor = theme.gaugeTrack
        kokpitClusterView?.accentColor = theme.accent
        kokpitClusterView?.accentBrightColor = theme.accentBright
        kokpitClusterView?.secondaryColor = theme.accentSecondary
        topBar.background = UiFactory.beveledPanelBg(this, theme, radiusDp = 16f, strokeDp = 1.6f)
        dockBar.background = UiFactory.beveledPanelBg(this, theme, radiusDp = 14f, strokeDp = 1.2f)
        brandTitleLabel?.setTextColor(theme.accentBright)
        brandSignLabel?.setTextColor(theme.textSecondary)
        clockLabel?.setTextColor(theme.textPrimary)
        dateLabel?.setTextColor(theme.textSecondary)
        dockTrackTitle?.setTextColor(theme.textPrimary)
        dockTrackSub?.setTextColor(theme.textSecondary)
        dockStreetLabel?.setTextColor(theme.accentSecondary)
        voiceOverlay?.background = UiFactory.beveledPanelBg(this, theme, radiusDp = 22f, strokeDp = 2f, fillOverride = Color.parseColor("#F50A0604"))
        if (::sidebarHandle.isInitialized) {
            sidebarHandle.setTextColor(theme.accentBright)
            sidebarHandle.background = UiFactory.sidebarBg(this, theme, radiusDp = 14f)
        }
        refreshBrandHeader()
        updateSidebarHighlights()
        tvView = null
        dashboardCtrl.updateTheme(theme)
    }

    private fun cycleThemeQuick() {
        val idx = Themes.ALL.indexOfFirst { it.id == currentTheme.id }
        val next = Themes.ALL[(idx + 1) % Themes.ALL.size]
        prefs.themeId = next.id
        applyTheme(next)
        Toast.makeText(this, "Tema: ${next.name}", Toast.LENGTH_SHORT).show()
    }

    private fun applyOrientationPreference() {
        requestedOrientation = when (prefs.orientationMode) {
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Steering wheel / media button capture & multi-click activation
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        keyCaptureListener?.let { listener ->
            if (keyCode != KeyEvent.KEYCODE_BACK) {
                listener(keyCode)
                return true
            }
        }
        if (event?.repeatCount == 0 && prefs.mediaButtonTriggerClicks > 0 && keyCode == prefs.mediaButtonTriggerKeyCode) {
            val now = System.currentTimeMillis()
            if (now - lastHardwareTapMs > 900L) hardwareTapCount = 0
            lastHardwareTapMs = now
            hardwareTapCount++
            if (hardwareTapCount >= prefs.mediaButtonTriggerClicks) {
                hardwareTapCount = 0
                triggerVoiceInput()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    // Voice & Gemini AI Assistant — uses IN-APP SpeechRecognizer by default (no Google Gemini popup!)
    private fun handleWakeWordTriggered(trailingCommand: String) {
        if (trailingCommand.isNotBlank()) {
            processVoiceCommand(trailingCommand)
        } else {
            val greet = gemini.personalizedGreeting()
            showVoiceOverlay(greet)
            tts.speak(greet) { runOnUiThread { startInAppListening() } }
        }
    }

    private fun triggerVoiceInput() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        pauseWakeWordService()
        tts.stop()
        if (prefs.useExternalVoiceAssistant) {
            // Optional: user explicitly chose phone/car's own voice assistant
            try {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Komutunuzu söyleyin...")
                }
                externalVoicePicker.launch(intent)
            } catch (_: Exception) {
                startInAppListening()
            }
        } else {
            // Wait 450ms so WakeWordService releases the hardware microphone cleanly!
            showVoiceOverlay("🎙️ Mikrofon hazırlanıyor...")
            handler.postDelayed({ startInAppListening() }, 450L)
        }
    }

    private fun startInAppListening() {
        stopInAppRecognizer()
        handler.removeCallbacks(voiceWatchdog)
        lastPartialText = ""
        voiceSubmitted = false
        showVoiceOverlay("🎙️ Sizi dinliyorum...\n(Örn: YouTube derbeder aç / TRT 1 aç / Kral FM)")
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            voiceStatusText?.text = "Ses tanıma servisi bulunamadı.\nAşağıdan yazarak komut verebilirsiniz."
            return
        }
        handler.postDelayed(voiceWatchdog, 11000L)
        try {
            inAppRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { voiceStatusText?.text = "🎙️ Dinliyorum, konuşun..." }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { voiceStatusText?.text = "⏳ Komut çözülüyor..." }
                    override fun onError(error: Int) {
                        handler.removeCallbacks(voiceWatchdog)
                        if (voiceSubmitted) return
                        // HUGE FIX: If we already captured partial words before timeout/no-match, USE them!
                        if (lastPartialText.isNotBlank()) {
                            val cmd = lastPartialText
                            lastPartialText = ""
                            voiceSubmitted = true
                            stopInAppRecognizer()
                            processVoiceCommand(cmd)
                            return
                        }
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "Anlaşılamadı. Tekrar konuşun veya yazın."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Ses algılanmadı. 'Dinle'ye basın veya yazın."
                            SpeechRecognizer.ERROR_AUDIO -> "Mikrofon hatası. 'Dinle' ile tekrar deneyin."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Mikrofon meşgul. 1 sn sonra 'Dinle'ye basın."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "İnternet yok veya yavaş."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofon izni verilmedi."
                            else -> "Ses hatası (kod $error). Tekrar deneyin."
                        }
                        voiceStatusText?.text = msg
                        stopInAppRecognizer()
                    }
                    override fun onResults(results: Bundle?) {
                        handler.removeCallbacks(voiceWatchdog)
                        if (voiceSubmitted) return
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                            .ifBlank { lastPartialText }
                        if (spoken.isNotBlank()) {
                            voiceSubmitted = true
                            lastPartialText = ""
                            processVoiceCommand(spoken)
                        } else {
                            voiceStatusText?.text = "Komut boş geldi. Tekrar deneyin."
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        if (p.isNotBlank()) {
                            lastPartialText = p
                            voiceStatusText?.text = "🗣️ \"$p\""
                        }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            }
            inAppRecognizer?.startListening(intent)
        } catch (e: Exception) {
            handler.removeCallbacks(voiceWatchdog)
            voiceStatusText?.text = "Dinleyici başlatılamadı: ${e.message}"
        }
    }

    private fun stopInAppRecognizer() {
        try { inAppRecognizer?.stopListening() } catch (_: Exception) {}
        try { inAppRecognizer?.cancel() } catch (_: Exception) {}
        try { inAppRecognizer?.destroy() } catch (_: Exception) {}
        inAppRecognizer = null
    }

    private fun processVoiceCommand(spoken: String) {
        showVoiceOverlay("\"$spoken\"\nDüşünüyorum...")
        scope.launch {
            val result = gemini.processCommand(spoken)
            val errSuffix = if (result.apiError.isNotBlank()) "\n(${result.apiError})" else ""
            showVoiceOverlay("${result.reply}$errSuffix")
            tts.speak(result.reply) {
                runOnUiThread {
                    hideVoiceOverlay()
                    resumeWakeWordIfEnabled()
                }
            }
            when (result.action) {
                "youtube" -> { navigateTo(AppScreen.YOUTUBE); ytCtrl.searchAndPlay(result.query) }
                "ym" -> { navigateTo(AppScreen.YM); ymCtrl.searchAndPlay(result.query) }
                "tv" -> { navigateTo(AppScreen.TV); if (result.query.isNotBlank()) tvCtrl.playByQuery(result.query) }
                "radio" -> { navigateTo(AppScreen.RADIO); if (result.query.isNotBlank()) radioCtrl.playByQuery(result.query) }
                "navigate" -> { navigateTo(AppScreen.MAP); if (result.query.isNotBlank()) mapCtrl.navigateToQuery(result.query) }
                "media" -> navigateTo(AppScreen.MEDIA)
                "prayer" -> {
                    val data = app.prayerRepo.getToday(locationHelper.lastLat, locationHelper.lastLon)
                    val (n, d, _) = app.prayerRepo.getNextPrayerCountdown(data)
                    val msg = "Sıradaki vakit $n. $d kaldı."
                    showVoiceOverlay(msg)
                    tts.speak(msg) { runOnUiThread { hideVoiceOverlay(); resumeWakeWordIfEnabled() } }
                }
                "weather" -> {
                    val w = app.weatherRepo.fetch(locationHelper.lastLat, locationHelper.lastLon, prefs.prayerCity)
                    if (w != null) {
                        val msg = "${w.city} şu an ${w.tempC} derece ve ${w.condition}."
                        showVoiceOverlay(msg)
                        tts.speak(msg) { runOnUiThread { hideVoiceOverlay(); resumeWakeWordIfEnabled() } }
                    }
                }
                "stop" -> playbackService?.exoPlayer?.pause()
            }
        }
    }

    private fun showVoiceOverlay(text: String) { voiceStatusText?.text = text; voiceOverlay?.visibility = View.VISIBLE }
    private fun hideVoiceOverlay() { voiceOverlay?.visibility = View.GONE }

    private fun setWakeWordService(enabled: Boolean) {
        if (enabled && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        val intent = Intent(this, WakeWordService::class.java)
        if (enabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        } else {
            stopService(intent)
        }
    }

    private fun pauseWakeWordService() {
        if (prefs.continuousListening) startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_PAUSE))
    }

    private fun resumeWakeWordIfEnabled() {
        if (prefs.continuousListening) startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_RESUME))
    }

    private fun startLocationTracking() {
        locationHelper.onUpdate = { lat, lon, speed, bearing ->
            prefs.cachedLat = lat
            prefs.cachedLon = lon
            currentBearing = bearing
            runOnUiThread {
                val compass = locationHelper.compassText()
                headerSpeedView?.speedKmh = speed
                kokpitClusterView?.speedKmh = speed
                dashboardCtrl.updateLocation(speed, compass, currentStreet, bearing)
                radioCtrl.updateSpeed(speed, compass)
                mapCtrl.updateLocation(lat, lon, speed, bearing, currentStreet)
            }
        }
        locationHelper.onStreetNeedRefresh = { lat, lon ->
            scope.launch {
                val (road, city) = locationHelper.reverseGeocode(lat, lon)
                currentStreet = road
                dockStreetLabel?.text = "📍 $road"
                dashboardCtrl.updateLocation(locationHelper.speedKmh, locationHelper.compassText(), road, currentBearing)
                if (city.isNotBlank() && prefs.prayerUseGps) prefs.prayerCity = city
            }
        }
        locationHelper.start(prefs.cachedLat, prefs.cachedLon)
    }

    private fun refreshWeatherAndPrayer() {
        scope.launch {
            dashboardCtrl.updateWeather(app.weatherRepo.fetch(locationHelper.lastLat, locationHelper.lastLon, prefs.prayerCity))
            dashboardCtrl.updatePrayer(app.prayerRepo.getToday(locationHelper.lastLat, locationHelper.lastLon))
        }
    }

    private fun handleExternalJump(screenName: String) {
        when (screenName) {
            "RADIO" -> navigateTo(AppScreen.RADIO)
            "TV" -> navigateTo(AppScreen.TV)
            "MAP" -> navigateTo(AppScreen.MAP)
            "VOICE" -> triggerVoiceInput()
            else -> navigateTo(AppScreen.DASHBOARD)
        }
    }

    private fun bindServices() {
        val intent = Intent(this, PlaybackService::class.java)
        startService(intent)
        bindService(intent, serviceConn, Context.BIND_AUTO_CREATE)
    }

    private fun requestNeededPermissions() {
        val wanted = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.RECORD_AUDIO
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            wanted.add(Manifest.permission.POST_NOTIFICATIONS)
            wanted.add(Manifest.permission.READ_MEDIA_AUDIO)
            wanted.add(Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            wanted.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missing = wanted.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (currentScreen == AppScreen.TV) tvView = null
        rebuildShortcutRail()
        updateSidebarHighlights()
        if (currentScreen == AppScreen.DASHBOARD) rebuildLayoutSplit() else navigateTo(currentScreen)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        scheduleShortcutAutoHide()
    }

    @SuppressLint("MissingSuperCall")
    override fun onBackPressed() {
        when {
            currentScreen == AppScreen.YOUTUBE && ytCtrl.canGoBack() -> ytCtrl.goBack()
            currentScreen == AppScreen.YM && ymCtrl.canGoBack() -> ymCtrl.goBack()
            currentScreen != AppScreen.DASHBOARD -> navigateTo(AppScreen.DASHBOARD)
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        stopInAppRecognizer()
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(wakeReceiver) } catch (_: Exception) {}
        if (serviceBound) { try { unbindService(serviceConn) } catch (_: Exception) {} }
        locationHelper.stop()
        mapCtrl.destroy()
        ytCtrl.destroy()
        ymCtrl.destroy()
        tts.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun space(dpVal: Float) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(UiFactory.dp(this@MainActivity, dpVal), 1)
    }
}
