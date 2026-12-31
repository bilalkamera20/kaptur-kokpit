package com.kaptur.kokpit.service

import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.car.app.versioning.CarAppApiLevels
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.R
import com.kaptur.kokpit.data.AppScreen
import com.kaptur.kokpit.data.ChannelItem
import com.kaptur.kokpit.data.PrayerTimesData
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

private const val TAG = "KapturCarAppService"

/**
 * Full Android Auto Car App Library integration using NavigationTemplate + Action.PAN +
 * SurfaceCallback rendering the Kaptur Kokpit UI inside a VirtualDisplay/Presentation
 * with complete touch gesture forwarding (click, scroll, fling, scale/pinch).
 *
 * Also retains native ListTemplate sub-screens accessible via the "Menü" action.
 */
class KapturCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = KapturCarSession()
}

class KapturCarSession : Session() {
    private var surfaceController: KapturCarSurfaceController? = null

    override fun onCreateScreen(intent: Intent): Screen {
        val controller = KapturCarSurfaceController(carContext)
        surfaceController = controller
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                try {
                    carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
                } catch (_: Throwable) {}
                controller.release()
                if (surfaceController === controller) {
                    surfaceController = null
                }
            }
        })
        try {
            carContext.getCarService(AppManager::class.java).setSurfaceCallback(controller)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to register SurfaceCallback", t)
        }
        controller.handleNavigationIntent(intent)
        return KapturNavigationCarScreen(carContext, controller)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        surfaceController?.handleNavigationIntent(intent)
    }
}

/**
 * Manages the Android Auto VirtualDisplay + Presentation lifecycle and forwards
 * SurfaceCallback gestures (onClick, onScroll, onFling, onScale) as MotionEvents
 * directly into the Presentation view hierarchy.
 */
class KapturCarSurfaceController(
    private val carContext: CarContext
) : SurfaceCallback {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: KapturCarPresentation? = null

    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var surfaceDpi = 0
    private var visibleArea = Rect()
    private var stableArea = Rect()
    private var pendingScreen: AppScreen? = null
    private var pendingQuery: String? = null

    var isPanMode: Boolean = false
        private set

    var onStateChanged: (() -> Unit)? = null

    // Touch forwarding state
    private var isScrolling = false
    private var scrollDownTime = 0L
    private var scrollX = 0f
    private var scrollY = 0f
    private var lastScaleZoomAt = 0L
    private val scrollEndRunnable = Runnable { finishActiveScroll() }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun setPanMode(enabled: Boolean) {
        isPanMode = enabled
        if (!enabled) {
            runOnMain { finishActiveScroll() }
        }
    }

    fun navigateTo(screen: AppScreen) {
        runOnMain {
            val pres = presentation
            if (pres != null) {
                pres.navigateTo(screen)
            } else {
                pendingScreen = screen
            }
            onStateChanged?.invoke()
        }
    }

    fun currentScreen(): AppScreen = presentation?.currentScreen ?: pendingScreen ?: AppScreen.DASHBOARD

    fun recenterOrRefresh() {
        runOnMain {
            presentation?.recenterOrRefresh()
        }
    }

    fun handleNavigationIntent(intent: Intent?) {
        val data = intent?.data ?: return
        val action = intent.action ?: return
        if (action == CarContext.ACTION_NAVIGATE || action == Intent.ACTION_VIEW) {
            val query = when (data.scheme?.lowercase(Locale.ROOT)) {
                "geo" -> data.getQueryParameter("q")?.takeIf { it.isNotBlank() }
                    ?: data.schemeSpecificPart.substringBefore('?').takeIf { it.isNotBlank() }
                "google.navigation" -> data.getQueryParameter("q")?.takeIf { it.isNotBlank() }
                else -> null
            } ?: return
            runOnMain {
                val pres = presentation
                if (pres != null) {
                    pres.navigateTo(AppScreen.MAP)
                    pres.searchMapQuery(query)
                } else {
                    pendingScreen = AppScreen.MAP
                    pendingQuery = query
                }
            }
        }
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        runOnMain {
            val surface = surfaceContainer.surface
            val width = surfaceContainer.width
            val height = surfaceContainer.height
            val dpi = surfaceContainer.dpi.coerceAtLeast(120)

            if (surface == null || !surface.isValid || width <= 0 || height <= 0) {
                Log.w(TAG, "Ignoring invalid SurfaceContainer: ${width}x$height dpi=$dpi")
                return@runOnMain
            }

            // Tear down any previous display/presentation before binding the new surface.
            releaseInternal()

            try {
                val dm = carContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                val flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                val vd = dm.createVirtualDisplay(
                    "KapturKokpitCarDisplay",
                    width,
                    height,
                    dpi,
                    surface,
                    flags
                )
                virtualDisplay = vd
                surfaceWidth = width
                surfaceHeight = height
                surfaceDpi = dpi

                if (visibleArea.isEmpty) {
                    visibleArea = Rect(0, 0, width, height)
                }
                if (stableArea.isEmpty) {
                    stableArea = Rect(0, 0, width, height)
                }

                val pres = KapturCarPresentation(
                    outerContext = carContext,
                    display = vd.display,
                    carContext = carContext,
                    initialScreen = pendingScreen ?: AppScreen.DASHBOARD,
                    onScreenChanged = { onStateChanged?.invoke() }
                )
                pres.show()
                pres.applyVisibleArea(visibleArea, width, height)
                presentation = pres

                pendingQuery?.let { q ->
                    pendingQuery = null
                    pres.navigateTo(AppScreen.MAP)
                    pres.searchMapQuery(q)
                }
                pendingScreen = null
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to create VirtualDisplay/Presentation", t)
                releaseInternal()
            }
        }
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        runOnMain {
            this.visibleArea = Rect(visibleArea)
            presentation?.applyVisibleArea(this.visibleArea, surfaceWidth, surfaceHeight)
        }
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        runOnMain {
            this.stableArea = Rect(stableArea)
        }
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        runOnMain {
            releaseInternal()
        }
    }

    override fun onClick(x: Float, y: Float) {
        runOnMain {
            val pres = presentation ?: return@runOnMain
            finishActiveScroll()
            val tx = clampX(x)
            val ty = clampY(y)
            val downTime = SystemClock.uptimeMillis()
            dispatchSingleTouch(pres, downTime, downTime, MotionEvent.ACTION_DOWN, tx, ty)
            dispatchSingleTouch(pres, downTime, downTime + 25L, MotionEvent.ACTION_UP, tx, ty)
        }
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        runOnMain {
            val pres = presentation ?: return@runOnMain
            mainHandler.removeCallbacks(scrollEndRunnable)
            val now = SystemClock.uptimeMillis()
            if (!isScrolling) {
                scrollX = defaultAnchorX()
                scrollY = defaultAnchorY()
                scrollDownTime = now
                isScrolling = true
                dispatchSingleTouch(pres, scrollDownTime, now, MotionEvent.ACTION_DOWN, scrollX, scrollY)
            }
            // Car App SurfaceCallback follows GestureDetector convention: positive distance scrolls content
            // toward start, meaning the finger moved in the opposite direction.
            scrollX = clampX(scrollX - distanceX)
            scrollY = clampY(scrollY - distanceY)
            dispatchSingleTouch(pres, scrollDownTime, now, MotionEvent.ACTION_MOVE, scrollX, scrollY)
            mainHandler.postDelayed(scrollEndRunnable, 160L)
        }
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        runOnMain {
            val pres = presentation ?: return@runOnMain
            mainHandler.removeCallbacks(scrollEndRunnable)
            val now = SystemClock.uptimeMillis()
            val stepX = (velocityX * 0.04f).coerceIn(-160f, 160f)
            val stepY = (velocityY * 0.04f).coerceIn(-160f, 160f)
            if (isScrolling) {
                val endX = clampX(scrollX + stepX)
                val endY = clampY(scrollY + stepY)
                dispatchSingleTouch(pres, scrollDownTime, now, MotionEvent.ACTION_MOVE, endX, endY)
                dispatchSingleTouch(pres, scrollDownTime, now + 16L, MotionEvent.ACTION_UP, endX, endY)
                isScrolling = false
            } else {
                val startX = defaultAnchorX()
                val startY = defaultAnchorY()
                val endX = clampX(startX + stepX)
                val endY = clampY(startY + stepY)
                dispatchSingleTouch(pres, now, now, MotionEvent.ACTION_DOWN, startX, startY)
                dispatchSingleTouch(pres, now, now + 16L, MotionEvent.ACTION_MOVE, endX, endY)
                dispatchSingleTouch(pres, now, now + 32L, MotionEvent.ACTION_UP, endX, endY)
            }
        }
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        runOnMain {
            val pres = presentation ?: return@runOnMain
            if (!scaleFactor.isFinite() || scaleFactor <= 0f || scaleFactor == 1f) return@runOnMain
            val now = SystemClock.uptimeMillis()
            if (pres.currentScreen == AppScreen.MAP) {
                if (now - lastScaleZoomAt >= 200L) {
                    if (scaleFactor > 1.04f) {
                        pres.zoomMap(zoomIn = true)
                        lastScaleZoomAt = now
                    } else if (scaleFactor < 0.96f) {
                        pres.zoomMap(zoomIn = false)
                        lastScaleZoomAt = now
                    }
                }
                return@runOnMain
            }
            dispatchPinchGesture(pres, clampX(focusX), clampY(focusY), scaleFactor.coerceIn(0.5f, 2.0f), now)
        }
    }

    private fun finishActiveScroll() {
        mainHandler.removeCallbacks(scrollEndRunnable)
        if (!isScrolling) return
        val pres = presentation
        if (pres != null) {
            dispatchSingleTouch(
                pres,
                scrollDownTime,
                SystemClock.uptimeMillis(),
                MotionEvent.ACTION_UP,
                scrollX,
                scrollY
            )
        }
        isScrolling = false
    }

    private fun defaultAnchorX(): Float {
        return if (!visibleArea.isEmpty) visibleArea.exactCenterX() else (surfaceWidth / 2f)
    }

    private fun defaultAnchorY(): Float {
        return if (!visibleArea.isEmpty) visibleArea.exactCenterY() else (surfaceHeight / 2f)
    }

    private fun clampX(x: Float): Float {
        val max = (presentation?.touchWidth() ?: surfaceWidth).coerceAtLeast(1).toFloat()
        return x.coerceIn(0f, max)
    }

    private fun clampY(y: Float): Float {
        val max = (presentation?.touchHeight() ?: surfaceHeight).coerceAtLeast(1).toFloat()
        return y.coerceIn(0f, max)
    }

    private fun dispatchSingleTouch(
        pres: KapturCarPresentation,
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float
    ) {
        var event: MotionEvent? = null
        try {
            event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            pres.dispatchCarTouchEvent(event)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to dispatch touch action=$action at ($x,$y)", t)
        } finally {
            event?.recycle()
        }
    }

    private fun dispatchPinchGesture(
        pres: KapturCarPresentation,
        focusX: Float,
        focusY: Float,
        scaleFactor: Float,
        downTime: Long
    ) {
        val baseHalfSpan = 60f
        val endHalfSpan = (baseHalfSpan * scaleFactor).coerceIn(18f, 220f)
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            },
            MotionEvent.PointerProperties().apply {
                id = 1
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        )
        fun coords(halfSpan: Float): Array<MotionEvent.PointerCoords> = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = clampX(focusX - halfSpan)
                y = clampY(focusY)
                pressure = 1f
                size = 1f
            },
            MotionEvent.PointerCoords().apply {
                x = clampX(focusX + halfSpan)
                y = clampY(focusY)
                pressure = 1f
                size = 1f
            }
        )
        fun sendMulti(eventTime: Long, action: Int, c: Array<MotionEvent.PointerCoords>) {
            var ev: MotionEvent? = null
            try {
                ev = MotionEvent.obtain(
                    downTime, eventTime, action, 2, props, c,
                    0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
                )
                pres.dispatchCarTouchEvent(ev)
            } catch (_: Throwable) {
            } finally {
                ev?.recycle()
            }
        }
        val startCoords = coords(baseHalfSpan)
        val endCoords = coords(endHalfSpan)
        dispatchSingleTouch(pres, downTime, downTime, MotionEvent.ACTION_DOWN, startCoords[0].x, startCoords[0].y)
        sendMulti(downTime + 8L, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), startCoords)
        sendMulti(downTime + 24L, MotionEvent.ACTION_MOVE, endCoords)
        sendMulti(downTime + 40L, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), endCoords)
        dispatchSingleTouch(pres, downTime, downTime + 48L, MotionEvent.ACTION_UP, endCoords[0].x, endCoords[0].y)
    }

    fun release() {
        runOnMain {
            releaseInternal()
        }
    }

    private fun releaseInternal() {
        mainHandler.removeCallbacks(scrollEndRunnable)
        isScrolling = false
        try {
            presentation?.cleanup()
            presentation?.dismiss()
        } catch (_: Throwable) {}
        presentation = null
        try {
            virtualDisplay?.release()
        } catch (_: Throwable) {}
        virtualDisplay = null
        surfaceWidth = 0
        surfaceHeight = 0
        surfaceDpi = 0
    }
}

/**
 * Primary Android Auto screen backed by NavigationTemplate.
 * Renders the full Kaptur Kokpit UI onto the host-provided surface via VirtualDisplay/Presentation
 * and exposes Action.PAN + quick cockpit/map/menu controls.
 */
class KapturNavigationCarScreen(
    carContext: CarContext,
    private val surfaceController: KapturCarSurfaceController
) : Screen(carContext) {

    init {
        surfaceController.onStateChanged = {
            try { invalidate() } catch (_: Throwable) {}
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                surfaceController.onStateChanged = null
            }
        })
    }

    override fun onGetTemplate(): Template {
        return try {
            val actionStripBuilder = ActionStrip.Builder()
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle("Menü")
                    .setOnClickListener {
                        try {
                            screenManager.push(KapturMainCarScreen(carContext))
                        } catch (_: Throwable) {}
                    }
                    .build()
            )

            val activeScreen = surfaceController.currentScreen()
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle(if (activeScreen == AppScreen.MAP) "Kokpit" else "Harita")
                    .setOnClickListener {
                        val target = if (surfaceController.currentScreen() == AppScreen.MAP) {
                            AppScreen.DASHBOARD
                        } else {
                            AppScreen.MAP
                        }
                        surfaceController.navigateTo(target)
                    }
                    .build()
            )

            val svc = PlaybackService.activeInstance
            if (svc != null && svc.currentUrl.isNotBlank()) {
                val playing = try { svc.exoPlayer.isPlaying } catch (_: Throwable) { false }
                val iconRes = if (playing) R.drawable.ic_media_pause_24 else R.drawable.ic_media_play_24
                actionStripBuilder.addAction(
                    Action.Builder()
                        .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, iconRes)).build())
                        .setOnClickListener {
                            try {
                                svc.togglePlayPause()
                                invalidate()
                            } catch (_: Throwable) {}
                        }
                        .build()
                )
            }

            val builder = NavigationTemplate.Builder()
                .setActionStrip(actionStripBuilder.build())
                .setBackgroundColor(CarColor.createCustom(0xFF080B10.toInt(), 0xFF080B10.toInt()))

            if (carContext.carAppApiLevel >= CarAppApiLevels.LEVEL_2) {
                val mapActionStrip = ActionStrip.Builder()
                    .addAction(Action.PAN)
                    .addAction(
                        Action.Builder()
                            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_home_24)).build())
                            .setOnClickListener { surfaceController.navigateTo(AppScreen.DASHBOARD) }
                            .build()
                    )
                    .addAction(
                        Action.Builder()
                            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_refresh_24)).build())
                            .setOnClickListener { surfaceController.recenterOrRefresh() }
                            .build()
                    )
                    .build()
                builder.setMapActionStrip(mapActionStrip)
                builder.setPanModeListener { isInPanMode ->
                    surfaceController.setPanMode(isInPanMode)
                    invalidate()
                }
            }

            builder.build()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to build NavigationTemplate, using fallback", t)
            NavigationTemplate.Builder()
                .setActionStrip(
                    ActionStrip.Builder()
                        .addAction(
                            Action.Builder()
                                .setTitle("Menü")
                                .setOnClickListener {
                                    try { screenManager.push(KapturMainCarScreen(carContext)) } catch (_: Throwable) {}
                                }
                                .build()
                        )
                        .build()
                )
                .build()
        }
    }
}

/**
 * Interactive Kaptur Kokpit Presentation rendered inside the Android Auto VirtualDisplay.
 * Mirrors KapturProjectionCarActivity so the Car App Library surface shows the full cockpit UI.
 */
class KapturCarPresentation(
    outerContext: Context,
    display: Display,
    private val carContext: CarContext,
    private val initialScreen: AppScreen = AppScreen.DASHBOARD,
    private val onScreenChanged: () -> Unit = {}
) : Presentation(outerContext, display, R.style.Theme_KapturKokpit) {

    private val app get() = KapturApp.instance
    private val prefs get() = app.prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var locationHelper: LocationHelper
    private var currentTheme: ThemePalette = Themes.byId("gold")
    var currentScreen: AppScreen = initialScreen
        private set
    private var lastActiveMediaScreen: AppScreen = AppScreen.RADIO
    private var currentStreet = "Mevcut Yol"
    private var cleanedUp = false

    private lateinit var rootFrame: FrameLayout
    private lateinit var shellLayout: LinearLayout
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
        prefs.appExplicitlyClosed = false
        currentTheme = Themes.byId(prefs.themeId)

        try {
            carContext.startService(Intent(carContext, PlaybackService::class.java))
        } catch (_: Throwable) {}

        locationHelper = LocationHelper(context)
        initControllers()
        buildCarUi()
        if (initialScreen != AppScreen.DASHBOARD) {
            navigateTo(initialScreen)
        }

        context.getSharedPreferences("kaptur_kokpit_prefs", Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(themePreferenceListener)
        startLocationAndData()
        handler.post(clockTicker)
        handler.postDelayed({ bindPlaybackCallbacks() }, 400L)
    }

    fun dispatchCarTouchEvent(event: MotionEvent): Boolean {
        val target = window?.decorView ?: if (::rootFrame.isInitialized) rootFrame else return false
        return target.dispatchTouchEvent(event)
    }

    fun touchWidth(): Int {
        val target = window?.decorView
        return target?.width?.takeIf { it > 0 } ?: if (::rootFrame.isInitialized) rootFrame.width else 0
    }

    fun touchHeight(): Int {
        val target = window?.decorView
        return target?.height?.takeIf { it > 0 } ?: if (::rootFrame.isInitialized) rootFrame.height else 0
    }

    fun applyVisibleArea(visibleArea: Rect, surfaceWidth: Int, surfaceHeight: Int) {
        if (!::shellLayout.isInitialized || visibleArea.isEmpty || surfaceWidth <= 0 || surfaceHeight <= 0) return
        val maxPadX = (surfaceWidth * 0.25f).toInt()
        val maxPadY = (surfaceHeight * 0.25f).toInt()
        val padLeft = visibleArea.left.coerceIn(0, maxPadX)
        val padTop = visibleArea.top.coerceIn(0, maxPadY)
        val padRight = (surfaceWidth - visibleArea.right).coerceIn(0, maxPadX)
        val padBottom = (surfaceHeight - visibleArea.bottom).coerceIn(0, maxPadY)
        shellLayout.setPadding(padLeft, padTop, padRight, padBottom)
        shellLayout.requestLayout()
        if (::mapCtrl.isInitialized) {
            handler.postDelayed({ mapCtrl.invalidateMapSize() }, 150L)
        }
    }

    fun zoomMap(zoomIn: Boolean) {
        if (!::mapCtrl.isInitialized) return
        if (zoomIn) mapCtrl.zoomIn() else mapCtrl.zoomOut()
    }

    fun searchMapQuery(query: String) {
        if (::mapCtrl.isInitialized) {
            mapCtrl.navigateToQuery(query)
        }
    }

    fun recenterOrRefresh() {
        if (!::mapCtrl.isInitialized) return
        if (currentScreen == AppScreen.MAP) {
            mapCtrl.recenter()
            mapCtrl.invalidateMapSize()
        } else {
            mapCtrl.invalidateMapSize()
        }
    }

    private fun bindPlaybackCallbacks() {
        val svc = PlaybackService.activeInstance ?: return
        svc.onStateChanged = { title, sub, playing, isVideo ->
            handler.post {
                if (::dashboardCtrl.isInitialized) dashboardCtrl.updatePlaybackState(title, sub, playing, isVideo)
                if (::radioCtrl.isInitialized) radioCtrl.updatePlaybackState(title, playing)
                if (::mapCtrl.isInitialized) mapCtrl.refreshMediaControls()
                onScreenChanged()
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
            context = context,
            onOpenScreen = { navigateTo(it) },
            onMicClick = { safeToast(carContext, "Sesli komut için direksiyon tuşunu kullanın") },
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
            context,
            locationHelper,
            scope,
            getMediaControls = { currentMapMediaControls() },
            onBackToCockpit = { navigateTo(AppScreen.DASHBOARD) }
        )
        tvCtrl = TvController(context, scope, { PlaybackService.activeInstance }) { navigateTo(AppScreen.DASHBOARD) }
        radioCtrl = RadioController(context, scope, { PlaybackService.activeInstance }, { navigateTo(AppScreen.DASHBOARD) }) {}
        mediaCtrl = MediaController(context, scope, { PlaybackService.activeInstance }, {}) { navigateTo(AppScreen.DASHBOARD) }
        ytCtrl = WebMediaController(context, false, { navigateTo(AppScreen.DASHBOARD) }) {}
        ymCtrl = WebMediaController(context, true, { navigateTo(AppScreen.DASHBOARD) }) {}
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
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
        rootFrame = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val bg = PatternBackgroundView(context).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            applyTheme(currentTheme)
        }
        rootFrame.addView(bg)

        val shell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        shellLayout = shell

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                UiFactory.dp(context, 10f), UiFactory.dp(context, 6f),
                UiFactory.dp(context, 10f), UiFactory.dp(context, 6f)
            )
            background = UiFactory.glassCardBg(context, currentTheme.cardBg, currentTheme.cardStroke, 0f, 0.8f)
        }
        topHeader = top
        val logo = ImageView(context).apply {
            setImageResource(R.drawable.kaptur_emblem)
            val sz = UiFactory.dp(context, 36f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
        }
        top.addView(logo)
        val brand = TextView(context).apply {
            text = " ${prefs.brandName}"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.accent)
            setPadding(UiFactory.dp(context, 4f), 0, UiFactory.dp(context, 8f), 0)
            setOnClickListener { navigateTo(AppScreen.DASHBOARD) }
            setOnLongClickListener { cycleCarTheme(); true }
        }
        top.addView(brand)

        headerSpeedView = SpeedometerView(context).apply {
            style = SpeedometerView.STYLE_LINEAR
            accentColor = currentTheme.accent
            secondaryColor = currentTheme.accentSecondary
            layoutParams = LinearLayout.LayoutParams(0, UiFactory.dp(context, 34f), 1f)
        }
        top.addView(headerSpeedView)

        val cBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(UiFactory.dp(context, 8f), 0, UiFactory.dp(context, 8f), 0)
        }
        clockLabel = TextView(context).apply {
            text = "00:00:00"
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.textPrimary)
        }
        dateLabel = TextView(context).apply {
            textSize = 9.5f
            setTextColor(currentTheme.textSecondary)
        }
        cBox.addView(clockLabel)
        cBox.addView(dateLabel)
        top.addView(cBox)
        top.addView(UiFactory.roundIconBtn(context, "🎨", currentTheme, 34f) { cycleCarTheme() })
        shell.addView(top)

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(
                UiFactory.dp(context, 5f), UiFactory.dp(context, 3f),
                UiFactory.dp(context, 5f), UiFactory.dp(context, 4f)
            )
        }
        contentRow = row
        val rail = buildShortcutRail()
        shortcutRail = rail
        row.addView(rail)
        bodyContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = UiFactory.dp(context, 4f)
            }
        }
        row.addView(bodyContainer)
        shell.addView(row)

        rootFrame.addView(shell)
        setContentView(rootFrame)
        renderDashboard()
    }

    private fun buildShortcutRail(): LinearLayout {
        shortcutItems.clear()
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val rail = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                UiFactory.dp(context, if (isLandscape) 66f else 62f),
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            background = UiFactory.sidebarBg(context, currentTheme, radiusDp = 18f)
            setPadding(
                UiFactory.dp(context, 3f), UiFactory.dp(context, if (isLandscape) 3f else 8f),
                UiFactory.dp(context, 3f), UiFactory.dp(context, if (isLandscape) 3f else 8f)
            )
        }
        data class ShortcutDef(val label: String?, val iconType: String, val screen: AppScreen?, val action: () -> Unit)
        val shortcuts = listOf(
            ShortcutDef("Ana\nMenü", CockpitTileIconView.SIDE_HOME, AppScreen.DASHBOARD) { navigateTo(AppScreen.DASHBOARD) },
            ShortcutDef("Radyo", CockpitTileIconView.SIDE_RADIO, AppScreen.RADIO) { navigateTo(AppScreen.RADIO) },
            ShortcutDef("TV", CockpitTileIconView.SIDE_TV, AppScreen.TV) { navigateTo(AppScreen.TV) },
            ShortcutDef("Navigasyon", CockpitTileIconView.SIDE_NAV, AppScreen.MAP) { navigateTo(AppScreen.MAP) },
            ShortcutDef("Medya", CockpitTileIconView.SIDE_MEDIA, AppScreen.MEDIA) { navigateTo(AppScreen.MEDIA) },
            ShortcutDef("Ayarlar", CockpitTileIconView.SIDE_SETTINGS, AppScreen.SETTINGS) { navigateTo(AppScreen.SETTINGS) },
            ShortcutDef(null, CockpitTileIconView.SIDE_MIC, null) { safeToast(carContext, "Sesli komut için direksiyon tuşunu kullanın") },
            ShortcutDef(null, CockpitTileIconView.SIDE_POWER, null) { closeCarApp() }
        )
        shortcuts.forEach { shortcut ->
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                    val gap = if (isLandscape) 0.5f else 1.5f
                    setMargins(
                        UiFactory.dp(context, 2f), UiFactory.dp(context, gap),
                        UiFactory.dp(context, 2f), UiFactory.dp(context, gap)
                    )
                }
                setOnClickListener { shortcut.action() }
            }
            val iconSize = UiFactory.dp(
                context,
                when (shortcut.iconType) {
                    CockpitTileIconView.SIDE_POWER -> if (isLandscape) 34f else 40f
                    CockpitTileIconView.SIDE_MIC -> if (isLandscape) 22f else 30f
                    else -> if (isLandscape) 20f else 26f
                }
            )
            val icon = CockpitTileIconView(context).apply {
                iconType = shortcut.iconType
                accentColor = currentTheme.accent
                accentBrightColor = currentTheme.accentBright
                secondaryColor = currentTheme.accentSecondary
                layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
            }
            box.addView(icon)
            val label = shortcut.label?.let { text ->
                TextView(context).apply {
                    this.text = text
                    textSize = if (isLandscape) 7.2f else 8.4f
                    gravity = Gravity.CENTER
                    setTextColor(currentTheme.textPrimary)
                    maxLines = 2
                    includeFontPadding = false
                    ellipsize = TextUtils.TruncateAt.END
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
                UiFactory.glassCardBg(
                    context,
                    UiFactory.withAlpha(currentTheme.accent, 65),
                    UiFactory.withAlpha(currentTheme.accentBright, 190),
                    12f,
                    1.1f
                )
            } else null
        }
    }

    private fun cycleCarTheme() {
        val index = Themes.ALL.indexOfFirst { it.id == prefs.themeId }
        val nextTheme = Themes.ALL[(index + 1) % Themes.ALL.size]
        prefs.themeId = nextTheme.id
        Toast.makeText(context, "Tema: ${nextTheme.name}", Toast.LENGTH_SHORT).show()
    }

    private fun createCarSettingsView(): View {
        val scroll = ScrollView(context)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                UiFactory.dp(context, 14f), UiFactory.dp(context, 12f),
                UiFactory.dp(context, 14f), UiFactory.dp(context, 12f)
            )
        }
        content.addView(TextView(context).apply {
            text = "Görünüm ve Tema"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.accentBright)
            setPadding(0, 0, 0, UiFactory.dp(context, 8f))
        })
        content.addView(TextView(context).apply {
            text = "Tema seçimi telefon ve araç kokpitine birlikte uygulanır."
            textSize = 12f
            setTextColor(currentTheme.textSecondary)
            setPadding(0, 0, 0, UiFactory.dp(context, 10f))
        })
        Themes.ALL.forEach { theme ->
            val selected = theme.id == prefs.themeId
            content.addView(
                UiFactory.pillButton(context, (if (selected) "✓  " else "") + theme.name, currentTheme, selected) {
                    prefs.themeId = theme.id
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiFactory.dp(context, 6f)
                }
            )
        }
        scroll.addView(content)
        return scroll
    }

    fun navigateTo(screen: AppScreen) {
        if (!::bodyContainer.isInitialized) return
        currentScreen = screen
        mapCtrl.setMediaControlsActive(screen == AppScreen.MAP)
        if (screen == AppScreen.RADIO || screen == AppScreen.TV || screen == AppScreen.IPTV ||
            screen == AppScreen.MEDIA || screen == AppScreen.YOUTUBE || screen == AppScreen.YM
        ) {
            lastActiveMediaScreen = screen
        }
        updateShortcutHighlights()
        setMapImmersiveChrome(screen == AppScreen.MAP)
        if (screen == AppScreen.DASHBOARD) {
            renderDashboard()
            onScreenChanged()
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
                context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            )
        }
        (view.parent as? ViewGroup)?.removeView(view)
        bodyContainer.addView(
            view,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
        )
        if (screen == AppScreen.MAP) {
            mapCtrl.refreshMediaControls()
            mapCtrl.invalidateMapSize()
        }
        onScreenChanged()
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
                UiFactory.dp(context, 5f), UiFactory.dp(context, 3f),
                UiFactory.dp(context, 5f), UiFactory.dp(context, 4f)
            )
            (bodyContainer.layoutParams as? LinearLayout.LayoutParams)?.apply {
                marginStart = UiFactory.dp(context, 4f)
            }
        }
        row.requestLayout()
    }

    private fun closeCarApp() {
        try {
            AppExitHelper.exitCompletely(carContext, null)
            safeToast(carContext, "Kaptur Kokpit durduruldu")
            carContext.finishCarApp()
        } catch (_: Throwable) {}
    }

    private fun renderDashboard() {
        bodyContainer.removeAllViews()
        bodyContainer.orientation = LinearLayout.VERTICAL
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val home = cockpitHomeView
            ?: dashboardCtrl.createCockpitHomeView(currentTheme, isLandscape).also { cockpitHomeView = it }
        (home.parent as? ViewGroup)?.removeView(home)
        bodyContainer.addView(
            home,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
        )
        handler.postDelayed({ if (::mapCtrl.isInitialized) mapCtrl.invalidateMapSize() }, 350L)
    }

    private fun startLocationAndData() {
        locationHelper.onUpdate = { lat, lon, speed, bearing ->
            prefs.cachedLat = lat
            prefs.cachedLon = lon
            handler.post {
                val compass = locationHelper.compassText()
                headerSpeedView?.speedKmh = speed
                if (::dashboardCtrl.isInitialized) dashboardCtrl.updateLocation(speed, compass, currentStreet)
                if (::radioCtrl.isInitialized) radioCtrl.updateSpeed(speed, compass)
                if (::mapCtrl.isInitialized) mapCtrl.updateLocation(lat, lon, speed, bearing, currentStreet)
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

    override fun onStop() {
        cleanup()
        super.onStop()
    }

    fun cleanup() {
        if (cleanedUp) return
        cleanedUp = true
        handler.removeCallbacksAndMessages(null)
        try {
            context.getSharedPreferences("kaptur_kokpit_prefs", Context.MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(themePreferenceListener)
        } catch (_: Throwable) {}
        if (::locationHelper.isInitialized) {
            try { locationHelper.stop() } catch (_: Throwable) {}
        }
        if (::mapCtrl.isInitialized) {
            try { mapCtrl.destroy() } catch (_: Throwable) {}
        }
        scope.cancel()
    }
}

private fun ensurePlaybackService(carContext: CarContext, onReady: (PlaybackService) -> Unit) {
    val existing = PlaybackService.activeInstance
    if (existing != null) {
        onReady(existing)
        return
    }
    try {
        carContext.startService(Intent(carContext, PlaybackService::class.java))
    } catch (_: Exception) {}
    Handler(Looper.getMainLooper()).postDelayed({
        val svc = PlaybackService.activeInstance
        if (svc != null) {
            onReady(svc)
        } else {
            try {
                CarToast.makeText(carContext, "Oynatıcı hazırlanıyor, tekrar dokunun.", CarToast.LENGTH_SHORT).show()
            } catch (_: Exception) {}
        }
    }, 350L)
}

private fun safeToast(carContext: CarContext, msg: String) {
    try {
        CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
    } catch (_: Exception) {}
}

class KapturMainCarScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val prefs = KapturApp.instance.prefs
        val list = ItemList.Builder()
        val svc = PlaybackService.activeInstance

        try {
            if (svc != null && svc.currentUrl.isNotBlank()) {
                val playing = try { svc.exoPlayer.isPlaying } catch (_: Exception) { false }
                list.addItem(
                    Row.Builder()
                        .setTitle(if (playing) "⏸ Duraklat: ${svc.currentTitle}" else "▶ Devam Et: ${svc.currentTitle}")
                        .addText("Sonraki/Önceki için Medya sekmesini de kullanabilirsiniz")
                        .setOnClickListener {
                            try {
                                svc.togglePlayPause()
                                invalidate()
                            } catch (_: Exception) {}
                        }
                        .build()
                )
            }

            list.addItem(
                Row.Builder()
                    .setTitle("📻 Canlı Radyo")
                    .addText("KRAL FM, TRT FM, Power POP ve fazlası")
                    .setBrowsable(true)
                    .setOnClickListener {
                        try { screenManager.push(KapturRadioCarScreen(carContext)) } catch (_: Exception) {}
                    }
                    .build()
            )
            list.addItem(
                Row.Builder()
                    .setTitle("📺 Canlı TV & IPTV")
                    .addText("mola.m3u Türkçe kanallar (canlı ses)")
                    .setBrowsable(true)
                    .setOnClickListener {
                        try { screenManager.push(KapturTvGroupsCarScreen(carContext)) } catch (_: Exception) {}
                    }
                    .build()
            )
            list.addItem(
                Row.Builder()
                    .setTitle("🕌 Namaz Vakitleri")
                    .addText("${prefs.prayerCity} • Ezan: ${if (prefs.ezanEnabled) "Açık" else "Kapalı"}")
                    .setBrowsable(true)
                    .setOnClickListener {
                        try { screenManager.push(KapturPrayerCarScreen(carContext)) } catch (_: Exception) {}
                    }
                    .build()
            )
            list.addItem(
                Row.Builder()
                    .setTitle("🗺️ Kayıtlı Konumlar")
                    .addText("Ev, İş, Araba park yerine rota başlat")
                    .setBrowsable(true)
                    .setOnClickListener {
                        try { screenManager.push(KapturPlacesCarScreen(carContext)) } catch (_: Exception) {}
                    }
                    .build()
            )
            list.addItem(
                Row.Builder()
                    .setTitle("⏻ Tamamen Çıkış")
                    .addText("Yayını ve arka plan servislerini durdur")
                    .setOnClickListener {
                        try {
                            AppExitHelper.exitCompletely(carContext, null)
                            safeToast(carContext, "Kaptur Kokpit durduruldu")
                            carContext.finishCarApp()
                        } catch (_: Exception) {}
                    }
                    .build()
            )
        } catch (_: Throwable) {
            list.addItem(
                Row.Builder()
                    .setTitle("Kaptur Kokpit Hazır")
                    .addText("Radyo ve TV için Medya sekmesini de kullanabilirsiniz")
                    .build()
            )
        }

        val headerAction = if (screenManager.stackSize > 1) Action.BACK else Action.APP_ICON
        return ListTemplate.Builder()
            .setTitle("${prefs.brandName} Kokpit")
            .setHeaderAction(headerAction)
            .setSingleList(list.build())
            .build()
    }
}

class KapturRadioCarScreen(carContext: CarContext) : Screen(carContext) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var stations: List<ChannelItem> = KapturApp.instance.radioRepo.builtInStations
    private var loadedExtra = false

    override fun onGetTemplate(): Template {
        if (!loadedExtra) {
            loadedExtra = true
            scope.launch {
                try {
                    val m3u = KapturApp.instance.m3uRepo.loadChannels(false)
                    stations = KapturApp.instance.radioRepo.getAllStations(m3u).take(35)
                    invalidate()
                } catch (_: Exception) {}
            }
        }
        val list = ItemList.Builder()
        stations.take(25).forEach { st ->
            val isCurrent = PlaybackService.activeInstance?.currentUrl == st.url
            list.addItem(
                Row.Builder()
                    .setTitle(if (isCurrent) "♪ ${st.name}" else st.name)
                    .addText(if (isCurrent) "Oynatılıyor" else st.group)
                    .setOnClickListener {
                        ensurePlaybackService(carContext) { svc ->
                            svc.playStream(st.name, st.url, isRadio = true, isVideo = false, list = stations)
                            safeToast(carContext, "♪ ${st.name} açılıyor")
                            invalidate()
                        }
                    }
                    .build()
            )
        }
        return ListTemplate.Builder()
            .setTitle("Canlı Radyo")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

class KapturTvGroupsCarScreen(carContext: CarContext) : Screen(carContext) {
    private val groups = listOf(
        "TR Ulusal",
        "TR Haber",
        "TR Spor",
        "TR Film",
        "TR Belgesel",
        "TR Müzik",
        "TR Çocuk",
        "TR Dini",
        "Favoriler"
    )

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        groups.forEach { g ->
            list.addItem(
                Row.Builder()
                    .setTitle(g)
                    .addText("Canlı yayın sesini aç")
                    .setBrowsable(true)
                    .setOnClickListener {
                        try { screenManager.push(KapturTvChannelsCarScreen(carContext, g)) } catch (_: Exception) {}
                    }
                    .build()
            )
        }
        return ListTemplate.Builder()
            .setTitle("TV & IPTV Kategorileri")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

class KapturTvChannelsCarScreen(carContext: CarContext, private val group: String) : Screen(carContext) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var channels: List<ChannelItem> = emptyList()
    private var loading = true

    override fun onGetTemplate(): Template {
        if (loading) {
            scope.launch {
                try {
                    val all = KapturApp.instance.m3uRepo.loadChannels(false)
                    channels = if (group == "Favoriler") {
                        val favs = KapturApp.instance.prefs.favoriteChannels
                        all.filter { it.url in favs }.take(30)
                    } else {
                        all.filter { !it.isRadio && it.group.equals(group, ignoreCase = true) }.take(30)
                    }
                } catch (_: Exception) {
                    channels = emptyList()
                }
                loading = false
                invalidate()
            }
            return ListTemplate.Builder()
                .setTitle(group)
                .setHeaderAction(Action.BACK)
                .setLoading(true)
                .build()
        }

        val list = ItemList.Builder()
        if (channels.isEmpty()) {
            list.addItem(
                Row.Builder()
                    .setTitle("Kanal bulunamadı")
                    .addText("Telefondan listeyi yenileyin")
                    .build()
            )
        } else {
            channels.take(25).forEach { ch ->
                val isCurrent = PlaybackService.activeInstance?.currentUrl == ch.url
                list.addItem(
                    Row.Builder()
                        .setTitle(if (isCurrent) "♪ ${ch.name}" else ch.name)
                        .addText(ch.group)
                        .setOnClickListener {
                            ensurePlaybackService(carContext) { svc ->
                                svc.playStream(ch.name, ch.url, isRadio = false, isVideo = false, list = channels)
                                safeToast(carContext, "📺 ${ch.name} açılıyor")
                                invalidate()
                            }
                        }
                        .build()
                )
            }
        }
        return ListTemplate.Builder()
            .setTitle(group)
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

class KapturPrayerCarScreen(carContext: CarContext) : Screen(carContext) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var data: PrayerTimesData? = null
    private var fetched = false

    override fun onGetTemplate(): Template {
        val app = KapturApp.instance
        if (!fetched) {
            fetched = true
            scope.launch {
                try {
                    data = app.prayerRepo.getToday(app.prefs.cachedLat, app.prefs.cachedLon)
                    invalidate()
                } catch (_: Exception) {}
            }
        }
        val list = ItemList.Builder()
        val p = data
        if (p != null) {
            val (nextName, diff, _) = app.prayerRepo.getNextPrayerCountdown(p)
            list.addItem(
                Row.Builder()
                    .setTitle("Sıradaki: $nextName ($diff kaldı)")
                    .addText("${p.city} • ${EzanMakams.labelFor(nextName)}")
                    .build()
            )
            p.list().forEach { (name, time) ->
                list.addItem(
                    Row.Builder()
                        .setTitle("$name — $time")
                        .addText(EzanMakams.labelFor(name))
                        .setOnClickListener {
                            try {
                                val svc = Intent(carContext, EzanService::class.java).putExtra(EzanService.EXTRA_PRAYER, name)
                                carContext.startService(svc)
                                safeToast(carContext, "$name ezanı (${EzanMakams.labelFor(name)})")
                            } catch (_: Exception) {}
                        }
                        .build()
                )
            }
        } else {
            list.addItem(Row.Builder().setTitle("Vakitler yükleniyor...").build())
        }
        list.addItem(
            Row.Builder()
                .setTitle("⏹ Ezanı Sustur")
                .addText("Çalan ezanı durdur")
                .setOnClickListener {
                    try {
                        carContext.startService(Intent(carContext, EzanService::class.java).setAction(EzanService.ACTION_STOP))
                    } catch (_: Exception) {}
                }
                .build()
        )
        return ListTemplate.Builder()
            .setTitle("Namaz Vakitleri")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

class KapturPlacesCarScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val prefs = KapturApp.instance.prefs
        val list = ItemList.Builder()
        val saved = listOfNotNull(
            prefs.getPlace("home"),
            prefs.getPlace("work"),
            prefs.getPlace("car")
        ) + prefs.savedPlaces.filter { it.type !in setOf("home", "work", "car") }

        if (saved.isEmpty()) {
            list.addItem(
                Row.Builder()
                    .setTitle("Kayıtlı konum yok")
                    .addText("Telefondan Ayarlar > Harita bölümünden Ev/İş/Araba kaydedin")
                    .build()
            )
        } else {
            saved.take(15).forEach { pl ->
                val emoji = when (pl.type) { "home" -> "🏠"; "work" -> "🏢"; "car" -> "🚗"; else -> "📍" }
                list.addItem(
                    Row.Builder()
                        .setTitle("$emoji ${pl.label}")
                        .addText(pl.address.ifBlank { "${pl.lat}, ${pl.lon}" })
                        .setOnClickListener {
                            try {
                                val navIntent = Intent(
                                    CarContext.ACTION_NAVIGATE,
                                    Uri.parse("geo:${pl.lat},${pl.lon}?q=${Uri.encode(pl.label)}")
                                )
                                carContext.startCarApp(navIntent)
                            } catch (_: Exception) {
                                safeToast(carContext, "Navigasyon başlatılamadı")
                            }
                        }
                        .build()
                )
            }
        }
        return ListTemplate.Builder()
            .setTitle("Kayıtlı Konumlar")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}
