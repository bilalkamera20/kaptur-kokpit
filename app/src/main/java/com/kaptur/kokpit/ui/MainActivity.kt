package com.kaptur.kokpit.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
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
import android.speech.RecognizerIntent
import android.view.Gravity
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

    private var currentTheme: ThemePalette = Themes.byId("gold")
    private var currentScreen: AppScreen = AppScreen.DASHBOARD
    private var currentStreet = "Mevcut Yol"

    // Root views
    private lateinit var rootFrame: FrameLayout
    private lateinit var bgView: PatternBackgroundView
    private lateinit var shellContainer: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bodyContainer: LinearLayout
    private lateinit var leftSplitHolder: FrameLayout
    private lateinit var rightSplitHolder: FrameLayout
    private lateinit var dockBar: LinearLayout

    // Live header/dock widgets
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

    // Controllers
    private lateinit var dashboardCtrl: DashboardController
    private lateinit var mapCtrl: MapController
    private lateinit var tvCtrl: TvController
    private lateinit var radioCtrl: RadioController
    private lateinit var mediaCtrl: MediaController
    private lateinit var ytCtrl: WebMediaController
    private lateinit var ymCtrl: WebMediaController
    private lateinit var settingsCtrl: SettingsController

    private var dashboardView: View? = null
    private var mapView: View? = null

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

    private val voicePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                processVoiceCommand(spoken)
            } else {
                hideVoiceOverlay()
                resumeWakeWordIfEnabled()
            }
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
        // Keep car cockpit screen awake — NO driving video restrictions!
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

        // Register wake word broadcast receiver
        val filter = IntentFilter(WakeWordService.BROADCAST_WAKE_DETECTED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(wakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(wakeReceiver, filter)
        }

        if (prefs.continuousListening) setWakeWordService(true)

        // Handle Android Auto intent screen jump
        intent?.getStringExtra("open_screen")?.let { jump ->
            handleExternalJump(jump)
        }

        if (prefs.introAnimation) showIntroSplash()
    }

    private fun initControllers() {
        dashboardCtrl = DashboardController(
            context = this,
            onOpenScreen = { navigateTo(it) },
            onMicClick = { triggerManualVoice() },
            onQuickNavigate = { type ->
                navigateTo(AppScreen.MAP)
                mapCtrl.navigateSaved(type)
            },
            getPlaybackService = { playbackService }
        )
        mapCtrl = MapController(this, locationHelper, scope)
        tvCtrl = TvController(this, scope, { playbackService }) { navigateTo(AppScreen.DASHBOARD) }
        radioCtrl = RadioController(this, scope, { playbackService }, { navigateTo(AppScreen.DASHBOARD) }, { triggerManualVoice() })
        mediaCtrl = MediaController(this, scope, { playbackService }, {
            mediaFilePicker.launch(arrayOf("audio/*", "video/*"))
        }) { navigateTo(AppScreen.DASHBOARD) }
        ytCtrl = WebMediaController(this, false, { navigateTo(AppScreen.DASHBOARD) }, { triggerManualVoice() })
        ymCtrl = WebMediaController(this, true, { navigateTo(AppScreen.DASHBOARD) }, { triggerManualVoice() })
        settingsCtrl = SettingsController(
            context = this,
            onThemeChanged = { applyTheme(it) },
            onLayoutChanged = { applyOrientationPreference(); rebuildLayoutSplit() },
            onLogoChanged = { refreshBrandHeader() },
            onToggleWakeWord = { setWakeWordService(it) },
            onTestGreeting = {
                val g = gemini.personalizedGreeting()
                showVoiceOverlay(g)
                tts.speak(g) { runOnUiThread { hideVoiceOverlay() } }
            },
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
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        bgView = PatternBackgroundView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            applyTheme(currentTheme)
        }
        rootFrame.addView(bgView)

        shellContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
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
            setPadding(UiFactory.dp(this@MainActivity, 10f), UiFactory.dp(this@MainActivity, 6f), UiFactory.dp(this@MainActivity, 10f), UiFactory.dp(this@MainActivity, 6f))
            background = UiFactory.glassCardBg(this@MainActivity, currentTheme.cardBg, currentTheme.cardStroke, 0f, 0.8f)
        }

        // Custom Brand Logo + Name + Signature
        val brandBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { navigateTo(AppScreen.DASHBOARD) }
        }
        val logoImg = ImageView(this).apply {
            val sz = UiFactory.dp(this@MainActivity, 38f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        brandLogoImg = logoImg
        val brandTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(this@MainActivity, 8f), 0, UiFactory.dp(this@MainActivity, 10f), 0)
        }
        brandTitleLabel = TextView(this).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.accent)
        }
        brandSignLabel = TextView(this).apply {
            textSize = 10f
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            setTextColor(currentTheme.textSecondary)
        }
        brandTexts.addView(brandTitleLabel)
        brandTexts.addView(brandSignLabel)
        brandBox.addView(logoImg)
        brandBox.addView(brandTexts)
        refreshBrandHeader()
        bar.addView(brandBox)

        // Horizontal linear speedometer matching Photo 3!
        val hs = SpeedometerView(this).apply {
            style = SpeedometerView.STYLE_LINEAR
            accentColor = currentTheme.accent
            secondaryColor = currentTheme.accentSecondary
            layoutParams = LinearLayout.LayoutParams(0, UiFactory.dp(this@MainActivity, 42f), 1f).apply {
                marginStart = UiFactory.dp(this@MainActivity, 6f)
                marginEnd = UiFactory.dp(this@MainActivity, 8f)
            }
        }
        headerSpeedView = hs
        bar.addView(hs)

        // Digital Clock + Date
        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(0, 0, UiFactory.dp(this@MainActivity, 10f), 0)
        }
        clockLabel = TextView(this).apply {
            text = "00:00:00"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.textPrimary)
        }
        dateLabel = TextView(this).apply {
            textSize = 10f
            setTextColor(currentTheme.textSecondary)
        }
        clockBox.addView(clockLabel)
        clockBox.addView(dateLabel)
        bar.addView(clockBox)

        // Quick Layout toggle & Settings gear
        bar.addView(UiFactory.pillButton(this, "⇄", currentTheme) {
            val order = listOf("auto", "side", "stacked", "dashboard", "map")
            val next = order[(order.indexOf(prefs.layoutMode) + 1) % order.size]
            prefs.layoutMode = next
            rebuildLayoutSplit()
            Toast.makeText(this, "Düzen: $next", Toast.LENGTH_SHORT).show()
        })
        bar.addView(space(5f))
        bar.addView(UiFactory.pillButton(this, "⚙", currentTheme) { navigateTo(AppScreen.SETTINGS) })
        return bar
    }

    private fun buildBottomDock(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(this@MainActivity, 8f), UiFactory.dp(this@MainActivity, 6f), UiFactory.dp(this@MainActivity, 8f), UiFactory.dp(this@MainActivity, 6f))
            background = UiFactory.glassCardBg(this@MainActivity, currentTheme.cardBg, currentTheme.cardStroke, 0f, 0.8f)
        }
        // Theme quick picker
        bar.addView(UiFactory.roundIconBtn(this, "🎨", currentTheme, 38f) { cycleThemeQuick() })
        bar.addView(space(5f))
        // Prev / Play / Next
        bar.addView(UiFactory.roundIconBtn(this, "⏮", currentTheme, 36f) { playbackService?.skipPrev() })
        bar.addView(space(4f))
        val pBtn = UiFactory.roundIconBtn(this, "▶", currentTheme, 42f, highlighted = true) {
            playbackService?.togglePlayPause()
        }
        dockPlayBtn = pBtn
        bar.addView(pBtn)
        bar.addView(space(4f))
        bar.addView(UiFactory.roundIconBtn(this, "⏭", currentTheme, 36f) { playbackService?.skipNext() })
        bar.addView(space(8f))

        // Active media label
        val mediaBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (playbackService?.currentIsRadio == true) navigateTo(AppScreen.RADIO) else navigateTo(AppScreen.TV)
            }
        }
        dockTrackTitle = TextView(this).apply {
            text = "♪ Radyom Hazır"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.textPrimary)
            maxLines = 1
        }
        dockTrackSub = TextView(this).apply {
            text = "Çalmak için dokunun"
            textSize = 10f
            setTextColor(currentTheme.textSecondary)
            maxLines = 1
        }
        mediaBox.addView(dockTrackTitle)
        mediaBox.addView(dockTrackSub)
        bar.addView(mediaBox)

        // Current street pill
        dockStreetLabel = TextView(this).apply {
            text = "📍 Mevcut Yol"
            textSize = 11f
            setTextColor(currentTheme.accentSecondary)
            maxLines = 1
            setPadding(UiFactory.dp(this@MainActivity, 8f), 0, UiFactory.dp(this@MainActivity, 8f), 0)
            setOnClickListener { navigateTo(AppScreen.MAP) }
        }
        bar.addView(dockStreetLabel)

        // Quick module chips
        bar.addView(UiFactory.pillButton(this, "TV", currentTheme) { navigateTo(AppScreen.TV) })
        bar.addView(space(4f))
        bar.addView(UiFactory.pillButton(this, "YT", currentTheme) { navigateTo(AppScreen.YOUTUBE) })
        bar.addView(space(4f))
        bar.addView(UiFactory.pillButton(this, "YM", currentTheme) { navigateTo(AppScreen.YM) })
        bar.addView(space(5f))

        // Prominent Mic Button
        bar.addView(UiFactory.roundIconBtn(this, "🎙", currentTheme, 42f, highlighted = true) { triggerManualVoice() })
        return bar
    }

    private fun buildVoiceOverlay() {
        voiceOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(UiFactory.dp(this@MainActivity, 24f), UiFactory.dp(this@MainActivity, 18f), UiFactory.dp(this@MainActivity, 24f), UiFactory.dp(this@MainActivity, 18f))
            background = UiFactory.glassCardBg(this@MainActivity, Color.parseColor("#EC080D16"), currentTheme.accent, 24f, 2f)
            layoutParams = FrameLayout.LayoutParams(
                UiFactory.dp(this@MainActivity, 360f),
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        voiceOverlay?.addView(TextView(this).apply { text = "🎙️ ${prefs.brandName} Asistan"; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accent) })
        voiceStatusText = TextView(this).apply {
            text = "Sizi dinliyorum..."
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, UiFactory.dp(this@MainActivity, 8f), 0, UiFactory.dp(this@MainActivity, 8f))
        }
        voiceOverlay?.addView(voiceStatusText)
        voiceOverlay?.addView(UiFactory.pillButton(this, "Kapat", currentTheme) {
            tts.stop()
            hideVoiceOverlay()
            resumeWakeWordIfEnabled()
        })
        rootFrame.addView(voiceOverlay)
    }

    private fun showIntroSplash() {
        val splash = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F506080C"))
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        val img = ImageView(this).apply {
            setImageResource(R.drawable.kaptur_emblem)
            val sz = UiFactory.dp(this@MainActivity, 130f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
        }
        val title = TextView(this).apply {
            text = prefs.brandName
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.accent)
            setPadding(0, UiFactory.dp(this@MainActivity, 12f), 0, 0)
        }
        val greet = if (prefs.userName.isNotBlank()) "Hoş geldiniz, ${prefs.userName}" else prefs.signatureText
        val sub = TextView(this).apply { text = greet; textSize = 14f; setTextColor(currentTheme.textSecondary) }
        splash.addView(img); splash.addView(title); splash.addView(sub)
        rootFrame.addView(splash)
        splash.animate().alpha(0f).setStartDelay(1100L).setDuration(450L).withEndAction {
            rootFrame.removeView(splash)
        }.start()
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
            AppScreen.TV -> tvCtrl.createView(currentTheme, "TR Ulusal")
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
        (mapView?.parent as? ViewGroup)?.removeView(mapView)
        leftSplitHolder.removeAllViews()
        rightSplitHolder.removeAllViews()

        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val effectiveMode = when (prefs.layoutMode) {
            "auto" -> if (isLandscape) "side" else "stacked"
            else -> prefs.layoutMode
        }

        val dash = dashboardView ?: dashboardCtrl.createView(currentTheme).also { dashboardView = it }
        val mp = mapView ?: mapCtrl.createView(currentTheme).also { mapView = it }
        dashboardCtrl.refreshLayout()

        when (effectiveMode) {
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
                bodyContainer.addView(leftSplitHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.56f))
                bodyContainer.addView(rightSplitHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.44f))
            }
            "map" -> {
                bodyContainer.orientation = LinearLayout.VERTICAL
                bodyContainer.addView(mp, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT))
            }
            else -> { // dashboard only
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
            try {
                brandLogoImg?.setImageURI(Uri.parse(custom))
                return
            } catch (_: Exception) {}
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

    // Voice & Gemini AI Assistant
    private fun handleWakeWordTriggered(trailingCommand: String) {
        if (trailingCommand.isNotBlank()) {
            processVoiceCommand(trailingCommand)
        } else {
            val greet = gemini.personalizedGreeting()
            showVoiceOverlay(greet)
            tts.speak(greet) {
                runOnUiThread { launchSpeechRecognizerForCommand() }
            }
        }
    }

    private fun triggerManualVoice() {
        pauseWakeWordService()
        showVoiceOverlay("Sizi dinliyorum...")
        launchSpeechRecognizerForCommand()
    }

    private fun launchSpeechRecognizerForCommand() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Komutunuzu söyleyin...")
            }
            voicePicker.launch(intent)
        } catch (_: Exception) {
            hideVoiceOverlay()
            Toast.makeText(this, "Cihazda ses tanıma servisi bulunamadı", Toast.LENGTH_SHORT).show()
            resumeWakeWordIfEnabled()
        }
    }

    private fun processVoiceCommand(spoken: String) {
        showVoiceOverlay("\"$spoken\"\nDüşünüyorum...")
        scope.launch {
            val result = gemini.processCommand(spoken)
            showVoiceOverlay(result.reply)
            tts.speak(result.reply) {
                runOnUiThread {
                    hideVoiceOverlay()
                    resumeWakeWordIfEnabled()
                }
            }
            when (result.action) {
                "youtube" -> {
                    navigateTo(AppScreen.YOUTUBE)
                    ytCtrl.searchAndPlay(result.query)
                }
                "ym" -> {
                    navigateTo(AppScreen.YM)
                    ymCtrl.searchAndPlay(result.query)
                }
                "tv" -> {
                    navigateTo(AppScreen.TV)
                    if (result.query.isNotBlank()) tvCtrl.playByQuery(result.query)
                }
                "radio" -> {
                    navigateTo(AppScreen.RADIO)
                    if (result.query.isNotBlank()) radioCtrl.playByQuery(result.query)
                }
                "navigate" -> {
                    navigateTo(AppScreen.MAP)
                    if (result.query.isNotBlank()) mapCtrl.navigateToQuery(result.query)
                }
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

    private fun showVoiceOverlay(text: String) {
        voiceStatusText?.text = text
        voiceOverlay?.visibility = View.VISIBLE
    }

    private fun hideVoiceOverlay() {
        voiceOverlay?.visibility = View.GONE
    }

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
        if (prefs.continuousListening) {
            startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_PAUSE))
        }
    }

    private fun resumeWakeWordIfEnabled() {
        if (prefs.continuousListening) {
            startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_RESUME))
        }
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
                if (city.isNotBlank() && prefs.prayerUseGps) {
                    prefs.prayerCity = city
                }
            }
        }
        locationHelper.start(prefs.cachedLat, prefs.cachedLon)
    }

    private fun refreshWeatherAndPrayer() {
        scope.launch {
            val w = app.weatherRepo.fetch(locationHelper.lastLat, locationHelper.lastLon, prefs.prayerCity)
            dashboardCtrl.updateWeather(w)
            val p = app.prayerRepo.getToday(locationHelper.lastLat, locationHelper.lastLon)
            dashboardCtrl.updatePrayer(p)
        }
    }

    private fun handleExternalJump(screenName: String) {
        when (screenName) {
            "RADIO" -> navigateTo(AppScreen.RADIO)
            "TV" -> navigateTo(AppScreen.TV)
            "MAP" -> navigateTo(AppScreen.MAP)
            "VOICE" -> triggerManualVoice()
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
        val missing = wanted.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
        }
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
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(wakeReceiver) } catch (_: Exception) {}
        if (serviceBound) {
            try { unbindService(serviceConn) } catch (_: Exception) {}
        }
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
