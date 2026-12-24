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
import com.kaptur.kokpit.ui.controllers.MediaController
import com.kaptur.kokpit.ui.controllers.RadioController
import com.kaptur.kokpit.ui.controllers.SettingsController
import com.kaptur.kokpit.ui.controllers.TvController
import com.kaptur.kokpit.ui.controllers.WebMediaController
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

    private var currentTheme: ThemePalette = Themes.byId("gold")
    private var currentScreen: AppScreen = AppScreen.DASHBOARD
    private var currentStreet = "Mevcut Yol"

    private lateinit var rootFrame: FrameLayout
    private lateinit var bgView: PatternBackgroundView
    private lateinit var shellContainer: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bodyContainer: LinearLayout
    private lateinit var leftSplitHolder: FrameLayout
    private lateinit var rightSplitHolder: FrameLayout
    private lateinit var dockBar: LinearLayout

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

    private var dashboardView: View? = null
    private var cockpitView: View? = null
    private var mapView: View? = null
    private var tvView: View? = null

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
                }
            }
            svc.onError = { msg ->
                runOnUiThread { Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show() }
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
            val isVid = contentResolver.getType(it)?.startsWith("video") == true
            mediaCtrl.playUri(it.lastPathSegment ?: "Medya", it.toString(), isVid)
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
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyOrientationPreference()

        currentTheme = Themes.byId(prefs.themeId)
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("open_screen")?.let { handleExternalJump(it) }
    }

    private fun initControllers() {
        dashboardCtrl = DashboardController(
            context = this,
            onOpenScreen = { navigateTo(it) },
            onMicClick = { triggerVoiceInput() },
            onQuickNavigate = { type -> navigateTo(AppScreen.MAP); mapCtrl.navigateSaved(type) },
            getPlaybackService = { playbackService }
        )
        mapCtrl = MapController(this, locationHelper, scope)
        tvCtrl = TvController(this, scope, { playbackService }) { navigateTo(AppScreen.DASHBOARD) }
        radioCtrl = RadioController(this, scope, { playbackService }, { navigateTo(AppScreen.DASHBOARD) }, { triggerVoiceInput() })
        mediaCtrl = MediaController(this, scope, { playbackService }, { mediaFilePicker.launch(arrayOf("audio/*", "video/*")) }) { navigateTo(AppScreen.DASHBOARD) }
        ytCtrl = WebMediaController(this, false, { navigateTo(AppScreen.DASHBOARD) }, { triggerVoiceInput() })
        ymCtrl = WebMediaController(this, true, { navigateTo(AppScreen.DASHBOARD) }, { triggerVoiceInput() })
        dashboardCtrl.setWebMediaViewProvider { musicMode ->
            if (musicMode) ymCtrl.createView(currentTheme) else ytCtrl.createView(currentTheme)
        }
        settingsCtrl = SettingsController(
            context = this,
            onThemeChanged = { applyTheme(it) },
            onLayoutChanged = { applyOrientationPreference(); rebuildLayoutSplit() },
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
            onPickM3uFile = { m3uPicker.launch(arrayOf("*/*")) },
            onPickEzanFile = { ezanPicker.launch(arrayOf("audio/*")) },
            onRefreshData = {
                refreshWeatherAndPrayer()
                EzanAlarmScheduler.scheduleNextAsync(this)
                scope.launch { app.m3uRepo.loadChannels(forceRefresh = true) }
            },
            onBack = { navigateTo(AppScreen.DASHBOARD) }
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

        // Apply Android system bar / cutout insets so < O ||| buttons NEVER overlap our dock or right edge!
        ViewCompat.setOnApplyWindowInsetsListener(shellContainer) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        topBar = buildTopHeader()
        bodyContainer = LinearLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        leftSplitHolder = FrameLayout(this)
        rightSplitHolder = FrameLayout(this)
        dockBar = buildBottomDock()

        shellContainer.addView(topBar)
        shellContainer.addView(bodyContainer)
        shellContainer.addView(dockBar)
        rootFrame.addView(shellContainer)

        buildVoiceOverlay()
        setContentView(rootFrame)

        dashboardView = dashboardCtrl.createView(currentTheme)
        mapView = mapCtrl.createView(currentTheme)
        rebuildLayoutSplit()
    }

    private fun buildTopHeader(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(this@MainActivity, 8f), UiFactory.dp(this@MainActivity, 5f), UiFactory.dp(this@MainActivity, 8f), UiFactory.dp(this@MainActivity, 5f))
            background = UiFactory.glassCardBg(this@MainActivity, currentTheme.cardBg, currentTheme.cardStroke, 0f, 0.8f)
        }

        // Brand Logo + Name + Signature (tapping returns Home)
        val brandBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { navigateTo(AppScreen.DASHBOARD) }
        }
        brandLogoImg = ImageView(this).apply {
            val sz = UiFactory.dp(this@MainActivity, 34f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        val brandTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(this@MainActivity, 6f), 0, UiFactory.dp(this@MainActivity, 6f), 0)
        }
        brandTitleLabel = TextView(this).apply { textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accent); maxLines = 1 }
        brandSignLabel = TextView(this).apply { textSize = 9.5f; typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC); setTextColor(currentTheme.textSecondary); maxLines = 1 }
        brandTexts.addView(brandTitleLabel)
        brandTexts.addView(brandSignLabel)
        brandBox.addView(brandLogoImg)
        brandBox.addView(brandTexts)
        refreshBrandHeader()
        bar.addView(brandBox)

        // Speedometer bar
        headerSpeedView = SpeedometerView(this).apply {
            style = SpeedometerView.STYLE_LINEAR
            accentColor = currentTheme.accent
            secondaryColor = currentTheme.accentSecondary
            layoutParams = LinearLayout.LayoutParams(0, UiFactory.dp(this@MainActivity, 36f), 1f).apply {
                marginStart = UiFactory.dp(this@MainActivity, 4f)
                marginEnd = UiFactory.dp(this@MainActivity, 6f)
            }
        }
        bar.addView(headerSpeedView)

        // Clock
        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(0, 0, UiFactory.dp(this@MainActivity, 6f), 0)
        }
        clockLabel = TextView(this).apply { text = "00:00:00"; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.textPrimary) }
        dateLabel = TextView(this).apply { textSize = 9f; setTextColor(currentTheme.textSecondary) }
        clockBox.addView(clockLabel)
        clockBox.addView(dateLabel)
        bar.addView(clockBox)

        // ALWAYS-VISIBLE Home + Mic + Settings buttons on EVERY screen!
        bar.addView(UiFactory.roundIconBtn(this, "🏠", currentTheme, 34f) { navigateTo(AppScreen.DASHBOARD) })
        bar.addView(space(4f))
        bar.addView(UiFactory.roundIconBtn(this, "🎙", currentTheme, 34f, highlighted = true) { triggerVoiceInput() })
        bar.addView(space(4f))
        bar.addView(UiFactory.roundIconBtn(this, "⚙", currentTheme, 34f) { navigateTo(AppScreen.SETTINGS) })
        return bar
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
            val order = listOf("auto", "cockpit", "side", "stacked", "dashboard", "map")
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
            setPadding(UiFactory.dp(this@MainActivity, 22f), UiFactory.dp(this@MainActivity, 16f), UiFactory.dp(this@MainActivity, 22f), UiFactory.dp(this@MainActivity, 16f))
            background = UiFactory.glassCardBg(this@MainActivity, Color.parseColor("#F0080E18"), currentTheme.accent, 22f, 2f)
            layoutParams = FrameLayout.LayoutParams(UiFactory.dp(this@MainActivity, 330f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }
        voiceOverlay?.addView(TextView(this).apply { text = "🎙️ ${prefs.brandName} Asistan"; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accent) })
        voiceStatusText = TextView(this).apply {
            text = "Sizi dinliyorum..."
            textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(0, UiFactory.dp(this@MainActivity, 8f), 0, UiFactory.dp(this@MainActivity, 10f))
        }
        voiceOverlay?.addView(voiceStatusText)
        voiceOverlay?.addView(UiFactory.pillButton(this, "Kapat", currentTheme) {
            stopInAppRecognizer()
            tts.stop()
            hideVoiceOverlay()
            resumeWakeWordIfEnabled()
        })
        rootFrame.addView(voiceOverlay)
    }

    private fun showIntroSplash() {
        val splash = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F506080C"))
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        splash.addView(ImageView(this).apply { setImageResource(R.drawable.kaptur_emblem); val sz = UiFactory.dp(this@MainActivity, 120f); layoutParams = LinearLayout.LayoutParams(sz, sz) })
        splash.addView(TextView(this).apply { text = prefs.brandName; textSize = 24f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accent); setPadding(0, UiFactory.dp(this@MainActivity, 10f), 0, 0) })
        val greet = if (prefs.userName.isNotBlank()) "Hoş geldiniz, ${prefs.userName}" else prefs.signatureText
        splash.addView(TextView(this).apply { text = greet; textSize = 14f; setTextColor(currentTheme.textSecondary) })
        rootFrame.addView(splash)
        splash.animate().alpha(0f).setStartDelay(950L).setDuration(400L).withEndAction { rootFrame.removeView(splash) }.start()
    }

    private fun navigateTo(screen: AppScreen) {
        currentScreen = screen
        prefs.lastScreen = screen.name
        if (screen == AppScreen.DASHBOARD) {
            rebuildLayoutSplit()
            return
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
            AppScreen.DASHBOARD -> dashboardView ?: dashboardCtrl.createView(currentTheme)
        }
        (view.parent as? ViewGroup)?.removeView(view)
        bodyContainer.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
        if (screen == AppScreen.MAP) mapCtrl.invalidateMapSize()
    }

    private fun rebuildLayoutSplit() {
        if (currentScreen != AppScreen.DASHBOARD) {
            navigateTo(currentScreen)
            return
        }
        bodyContainer.removeAllViews()
        (dashboardView?.parent as? ViewGroup)?.removeView(dashboardView)
        (cockpitView?.parent as? ViewGroup)?.removeView(cockpitView)
        (mapView?.parent as? ViewGroup)?.removeView(mapView)
        leftSplitHolder.removeAllViews()
        rightSplitHolder.removeAllViews()

        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val effectiveMode = when (prefs.layoutMode) {
            "auto" -> if (isLandscape) "cockpit" else "dashboard"
            else -> prefs.layoutMode
        }

        val dash = dashboardView ?: dashboardCtrl.createView(currentTheme).also { dashboardView = it }
        val mp = mapView ?: mapCtrl.createView(currentTheme).also { mapView = it }
        dashboardCtrl.refreshLayout()

        when (effectiveMode) {
            "cockpit" -> {
                bodyContainer.orientation = LinearLayout.HORIZONTAL
                val cockpit = dashboardCtrl.createCockpitView(currentTheme, mp)
                cockpitView = cockpit
                dashboardView = null
                bodyContainer.addView(cockpit, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT
                ))
            }
            "side" -> {
                bodyContainer.orientation = LinearLayout.HORIZONTAL
                leftSplitHolder.addView(dash)
                rightSplitHolder.addView(mp)
                bodyContainer.addView(leftSplitHolder, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.56f))
                bodyContainer.addView(rightSplitHolder, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.44f))
            }
            "stacked" -> {
                bodyContainer.orientation = LinearLayout.VERTICAL
                leftSplitHolder.addView(dash)
                rightSplitHolder.addView(mp)
                bodyContainer.addView(leftSplitHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.60f))
                bodyContainer.addView(rightSplitHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.40f))
            }
            "map" -> {
                bodyContainer.orientation = LinearLayout.VERTICAL
                bodyContainer.addView(mp, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
            }
            else -> {
                bodyContainer.orientation = LinearLayout.VERTICAL
                bodyContainer.addView(dash, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
            }
        }
        handler.postDelayed({ mapCtrl.invalidateMapSize() }, 300L)
    }

    private fun refreshBrandHeader() {
        brandTitleLabel?.text = prefs.brandName
        brandSignLabel?.text = prefs.signatureText
        val custom = prefs.customLogoUri
        if (custom.isNotBlank()) {
            try { brandLogoImg?.setImageURI(Uri.parse(custom)); return } catch (_: Exception) {}
        }
        brandLogoImg?.setImageResource(R.drawable.kaptur_emblem)
    }

    private fun applyTheme(theme: ThemePalette) {
        currentTheme = theme
        bgView.applyTheme(theme)
        headerSpeedView?.accentColor = theme.accent
        headerSpeedView?.secondaryColor = theme.accentSecondary
        topBar.background = UiFactory.glassCardBg(this, theme.cardBg, theme.cardStroke, 0f, 0.8f)
        dockBar.background = UiFactory.glassCardBg(this, theme.cardBg, theme.cardStroke, 0f, 0.8f)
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
            startInAppListening()
        }
    }

    private fun startInAppListening() {
        stopInAppRecognizer()
        showVoiceOverlay("Sizi dinliyorum...\n(Konuşun: örn. TRT 1 aç / Kral FM çal / Eve git)")
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            hideVoiceOverlay()
            Toast.makeText(this, "Cihazda ses tanıma servisi bulunamadı", Toast.LENGTH_SHORT).show()
            resumeWakeWordIfEnabled()
            return
        }
        try {
            inAppRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { voiceStatusText?.text = "🎙️ Dinliyorum..." }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { voiceStatusText?.text = "⏳ İşleniyor..." }
                    override fun onError(error: Int) {
                        hideVoiceOverlay()
                        resumeWakeWordIfEnabled()
                    }
                    override fun onResults(results: Bundle?) {
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        if (spoken.isNotBlank()) processVoiceCommand(spoken)
                        else { hideVoiceOverlay(); resumeWakeWordIfEnabled() }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        if (p.isNotBlank()) voiceStatusText?.text = "\"$p\""
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            inAppRecognizer?.startListening(intent)
        } catch (_: Exception) {
            hideVoiceOverlay()
            resumeWakeWordIfEnabled()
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
            runOnUiThread {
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
                dockStreetLabel?.text = "📍 $road"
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
        if (currentScreen == AppScreen.DASHBOARD) rebuildLayoutSplit()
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
