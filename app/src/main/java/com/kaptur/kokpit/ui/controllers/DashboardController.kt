package com.kaptur.kokpit.ui.controllers

import android.content.Context
import android.content.ClipData
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextUtils
import android.view.DragEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.media3.ui.PlayerView
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.data.AppScreen
import com.kaptur.kokpit.data.DashboardCardConfig
import com.kaptur.kokpit.data.PrayerTimesData
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.data.Themes
import com.kaptur.kokpit.data.WeatherData
import com.kaptur.kokpit.service.EzanMakams
import com.kaptur.kokpit.service.PlaybackService
import com.kaptur.kokpit.ui.views.CockpitTileIconView
import com.kaptur.kokpit.ui.views.DynamicVectorMediaStageView
import com.kaptur.kokpit.ui.views.SpeedometerView
import com.kaptur.kokpit.ui.views.SpectrumView
import com.kaptur.kokpit.ui.views.UiFactory
import java.util.Collections

/**
 * Provides:
 * 1) createCockpitHomeView(): 1:1 dynamic vector dashboard matching BOTH attached Bakır mockups
 *    (landscape: side-by-side heroes + 8x1 bottom tiles; portrait: stacked heroes + 4x2 bottom tiles)
 *    and transforming seamlessly across ALL 7 dynamic vector themes!
 * 2) createMediaStageView() & createCardsGridView(): preserved for legacy split layouts ("side", "kokpit", etc.)
 */
class DashboardController(
    private val context: Context,
    private val onOpenScreen: (AppScreen) -> Unit,
    private val onMicClick: () -> Unit,
    private val onQuickNavigate: (String) -> Unit,
    private val getPlaybackService: () -> PlaybackService?,
    private val getLiveWebView: (isMusic: Boolean) -> View,
    private val controlWebMedia: (isMusic: Boolean, action: String) -> Unit,
    private val getMapPreviewView: (ThemePalette) -> View,
    private val onOpenFullscreenScreen: (AppScreen) -> Unit = onOpenScreen
) {
    private val prefs = KapturApp.instance.prefs
    private var editMode = false
    private var cockpitEditMode = false
    private var cockpitDraftCards: MutableList<DashboardCardConfig>? = null
    private var cockpitDraftHeroOrder: MutableList<String>? = null
    var activeHeroTab = prefs.lastHomeMediaMode // vector, tv, radio, media, youtube, ym
        private set

    // Dynamic Cockpit Home references
    private var cockpitRoot: LinearLayout? = null
    private var vectorMediaStage: DynamicVectorMediaStageView? = null
    private var inlineStageFrame: FrameLayout? = null
    private var inlineLiveContainer: FrameLayout? = null
    private var inlineModeBadge: TextView? = null
    private var bottomTilesHost: LinearLayout? = null
    private var cockpitEditorBar: LinearLayout? = null
    private var cockpitHeroWrap: LinearLayout? = null
    private var cockpitMediaFrame: FrameLayout? = null
    private var cockpitNavFrame: FrameLayout? = null
    private var cockpitMediaHandle: TextView? = null
    private var cockpitNavHandle: TextView? = null
    private var weatherCardViews: WeatherRefs? = null
    private var prayerCardViews: PrayerRefs? = null
    private var lastIsLandscape: Boolean = true

    // Legacy split layout references
    private var heroStage: LinearLayout? = null
    private var heroTabsBar: LinearLayout? = null
    private var heroContent: FrameLayout? = null
    private var gridContainer: GridLayout? = null
    private var editBar: LinearLayout? = null
    private var currentTheme: ThemePalette = Themes.byId(prefs.themeId)

    private var weatherData: WeatherData? = null
    private var prayerData: PrayerTimesData? = null
    private var currentSpeed: Float = 0f
    private var currentBearing: Float = 28f
    private var currentCompass: String = "K"
    private var currentStreet: String = "Konum aranıyor..."
    private var currentPlayingTitle: String = ""
    private var currentPlayingSub: String = ""
    private var currentIsPlaying: Boolean = false

    private var miniSpeedView: SpeedometerView? = null
    private var heroSpectrumView: SpectrumView? = null
    private var heroSpectrumMode: String? = null
    private var homeImageSpectrumView: SpectrumView? = null
    private var heroPlayerView: PlayerView? = null
    private var heroMediaLabel: TextView? = null
    private var homeInlineTitle: TextView? = null

    private data class WeatherRefs(
        val title: TextView,
        val icon: CockpitTileIconView,
        val temp: TextView,
        val cond: TextView,
        val humidity: TextView
    )

    private data class PrayerRefs(
        val header: TextView,
        val mosque: CockpitTileIconView,
        val countdown: TextView,
        val makam: TextView,
        val rowsBox: LinearLayout
    )

    // =========================================================================
    //  NEW 1:1 DYNAMIC VECTOR COCKPIT HOME (Landscape 8x1 / Portrait 4x2)
    // =========================================================================

    fun createCockpitHomeView(theme: ThemePalette, isLandscape: Boolean): View {
        currentTheme = theme
        lastIsLandscape = isLandscape

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(
                UiFactory.dp(context, 4f),
                UiFactory.dp(context, 2f),
                UiFactory.dp(context, 4f),
                UiFactory.dp(context, 2f)
            )
        }
        cockpitRoot = root

        // Top section: Media Stage + Navigation Card
        val heroWrap = LinearLayout(context).apply {
            orientation = if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                if (isLandscape) 0.72f else 0.70f
            )
        }

        val mediaFrame = buildCockpitMediaFrame(theme)
        val navFrame = buildCockpitNavFrame(theme)

        cockpitHeroWrap = heroWrap
        cockpitMediaFrame = mediaFrame
        cockpitNavFrame = navFrame
        installHeroDragTargets(mediaFrame, "media")
        installHeroDragTargets(navFrame, "navigation")
        arrangeCockpitHeroes(prefs.cockpitHeroOrder)
        root.addView(heroWrap)

        // Glowing metallic copper/accent horizontal divider
        val div = UiFactory.glowDividerH(context, theme)
        div.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiFactory.dp(context, 2.5f)).apply {
            val m = UiFactory.dp(context, 6f)
            setMargins(m, UiFactory.dp(context, 4f), m, UiFactory.dp(context, 4f))
        }
        root.addView(div)

        // Bottom tiles host: compact in-place editor plus responsive 8/4-column card grid.
        val tilesHost = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                if (isLandscape) 0.28f else 0.30f
            )
        }
        bottomTilesHost = tilesHost
        val editorBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiFactory.dp(context, 28f)
            )
            setPadding(UiFactory.dp(context, 2f), 0, UiFactory.dp(context, 2f), UiFactory.dp(context, 2f))
        }
        cockpitEditorBar = editorBar
        tilesHost.addView(editorBar)
        renderCockpitEditorBar()
        rebuildBottomTiles(isLandscape)
        root.addView(tilesHost)

        syncVectorHeroState()
        return root
    }

    private fun renderCockpitEditorBar() {
        val bar = cockpitEditorBar ?: return
        bar.removeAllViews()
        if (cockpitEditMode) {
            bar.addView(UiFactory.pillButton(context, "✓", currentTheme, true) {
                saveCockpitDraft()
            }.apply { textSize = 15f; setPadding(UiFactory.dp(context, 9f), 0, UiFactory.dp(context, 9f), 0) })
            bar.addView(UiFactory.pillButton(context, "✕", currentTheme) {
                cancelCockpitDraft()
            }.apply {
                textSize = 14f
                setPadding(UiFactory.dp(context, 9f), 0, UiFactory.dp(context, 9f), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = UiFactory.dp(context, 5f) }
            })
        } else {
            bar.addView(UiFactory.pillButton(context, "✎", currentTheme) {
                beginCockpitEdit()
            }.apply {
                contentDescription = "Düzenle"
                textSize = 15f
                setPadding(UiFactory.dp(context, 9f), 0, UiFactory.dp(context, 9f), 0)
            })
        }
    }

    private fun beginCockpitEdit() {
        cockpitDraftCards = prefs.dashboardCards.map { it.copy() }.toMutableList()
        cockpitDraftHeroOrder = prefs.cockpitHeroOrder.toMutableList()
        cockpitEditMode = true
        renderCockpitEditorBar()
        updateCockpitEditChrome()
        rebuildBottomTiles(lastIsLandscape)
    }

    private fun saveCockpitDraft() {
        val cards = cockpitDraftCards ?: prefs.dashboardCards.toMutableList()
        val heroOrder = cockpitDraftHeroOrder ?: prefs.cockpitHeroOrder.toMutableList()
        prefs.dashboardCards = cards.toList()
        prefs.cockpitHeroOrder = heroOrder.toList()
        cockpitDraftCards = null
        cockpitDraftHeroOrder = null
        cockpitEditMode = false
        renderCockpitEditorBar()
        updateCockpitEditChrome()
        arrangeCockpitHeroes(prefs.cockpitHeroOrder)
        rebuildBottomTiles(lastIsLandscape)
    }

    private fun cancelCockpitDraft() {
        cockpitDraftCards = null
        cockpitDraftHeroOrder = null
        cockpitEditMode = false
        renderCockpitEditorBar()
        updateCockpitEditChrome()
        arrangeCockpitHeroes(prefs.cockpitHeroOrder)
        rebuildBottomTiles(lastIsLandscape)
    }

    private fun updateCockpitEditChrome() {
        val visibility = if (cockpitEditMode) View.VISIBLE else View.GONE
        cockpitMediaHandle?.visibility = visibility
        cockpitNavHandle?.visibility = visibility
    }

    private fun arrangeCockpitHeroes(order: List<String>) {
        val wrap = cockpitHeroWrap ?: return
        val media = cockpitMediaFrame ?: return
        val nav = cockpitNavFrame ?: return
        val ordered = (order.filter { it == "media" || it == "navigation" } + listOf("media", "navigation"))
            .distinct().take(2)
        wrap.removeAllViews()
        ordered.forEachIndexed { index, id ->
            val frame = if (id == "media") media else nav
            val params = if (lastIsLandscape) {
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (index == 0) marginEnd = UiFactory.dp(context, 4f)
                    else marginStart = UiFactory.dp(context, 4f)
                }
            } else {
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    if (id == "media") 0.52f else 0.48f
                ).apply {
                    if (index == 0) bottomMargin = UiFactory.dp(context, 5f)
                }
            }
            wrap.addView(frame, params)
        }
        updateCockpitEditChrome()
    }

    private fun installHeroDragTargets(frame: FrameLayout, heroId: String) {
        val handle = TextView(context).apply {
            text = "⠿"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(currentTheme.textPrimary)
            setPadding(UiFactory.dp(context, 6f), 0, UiFactory.dp(context, 6f), 0)
            background = UiFactory.glassCardBg(context, Color.parseColor("#CC0A0E16"), currentTheme.accent, 7f, 1f)
            visibility = if (cockpitEditMode) View.VISIBLE else View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                UiFactory.dp(context, 28f),
                Gravity.TOP or Gravity.START
            ).apply { setMargins(UiFactory.dp(context, 5f), UiFactory.dp(context, 5f), 0, 0) }
            setOnLongClickListener { startCockpitDrag(this, "hero:$heroId"); true }
            if (heroId == "navigation") setOnClickListener { onOpenScreen(AppScreen.MAP) }
            if (heroId == "navigation") setOnClickListener {
                if (!cockpitEditMode) onOpenScreen(AppScreen.MAP)
            }
        }
        frame.addView(handle)
        if (heroId == "media") cockpitMediaHandle = handle else cockpitNavHandle = handle
        installHeroDropTargets(frame, heroId)
    }

    private fun installHeroDropTargets(view: View, heroId: String) {
        view.setOnDragListener { _, event ->
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> (event.localState as? String)?.startsWith("hero:") == true
                DragEvent.ACTION_DROP -> {
                    val source = (event.localState as? String)?.removePrefix("hero:")
                    if (source != null && source != heroId) swapCockpitHeroes(source, heroId)
                    true
                }
                else -> true
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) installHeroDropTargets(view.getChildAt(index), heroId)
        }
    }

    private fun startCockpitDrag(view: View, payload: String) {
        view.startDrag(ClipData.newPlainText("cockpit", payload), View.DragShadowBuilder(view), payload, 0)
    }

    private fun swapCockpitHeroes(source: String, target: String) {
        val order = cockpitDraftHeroOrder ?: return
        val from = order.indexOf(source)
        val to = order.indexOf(target)
        if (from >= 0 && to >= 0) {
            Collections.swap(order, from, to)
            arrangeCockpitHeroes(order)
        }
    }

    private fun buildCockpitMediaFrame(theme: ThemePalette): FrameLayout {
        val frame = FrameLayout(context).apply {
            background = UiFactory.beveledPanelBg(context, theme, radiusDp = 16f, strokeDp = 1.8f)
            val pad = UiFactory.dp(context, 3f)
            setPadding(pad, pad, pad, pad)
        }
        inlineStageFrame = frame

        val vStage = DynamicVectorMediaStageView(context).apply {
            this.theme = theme
            speedKmh = currentSpeed
            isPlaying = currentIsPlaying
            homeImageUri = prefs.homeHeroImageUri
            greetingName = prefs.userName
            greetingText = prefs.homeGreetingText
            greetingColor = prefs.homeGreetingColor.takeIf { it != Int.MIN_VALUE } ?: Color.TRANSPARENT
            greetingSizeScale = prefs.homeGreetingSizeScale
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            onPrevClick = {
                if (activeHeroTab == "youtube" || activeHeroTab == "ym") controlWebMedia(activeHeroTab == "ym", "prev")
                else getPlaybackService()?.skipPrev()
            }
            onPlayPauseClick = {
                if (activeHeroTab == "youtube" || activeHeroTab == "ym") {
                    controlWebMedia(activeHeroTab == "ym", "toggle")
                } else {
                    val svc = getPlaybackService()
                    if (svc != null && svc.currentUrl.isNotBlank()) svc.togglePlayPause()
                    else onOpenScreen(AppScreen.RADIO)
                }
            }
            onNextClick = {
                if (activeHeroTab == "youtube" || activeHeroTab == "ym") controlWebMedia(activeHeroTab == "ym", "next")
                else getPlaybackService()?.skipNext()
            }
            onStageClick = {
                // Clicking hero opens inline TV/Radio picker or Radio screen cleanly
                if (getPlaybackService()?.currentIsVideo == true) toggleInlineMedia("tv")
                else onOpenScreen(AppScreen.RADIO)
            }
        }
        vectorMediaStage = vStage
        frame.addView(vStage)

        val photoSpectrum = SpectrumView(context).apply {
            primaryColor = theme.accentBright
            secondaryColor = theme.accent
            layoutParams = FrameLayout.LayoutParams(
                UiFactory.dp(context, 150f),
                UiFactory.dp(context, 52f),
                Gravity.TOP or Gravity.END
            ).apply {
                setMargins(0, UiFactory.dp(context, 48f), UiFactory.dp(context, 6f), 0)
            }
            alpha = 0.56f
            setFixedHomeMediaSpectrum(this)
        }
        homeImageSpectrumView = photoSpectrum
        bindHomeSpectrumSource(photoSpectrum, activeHeroTab, getPlaybackService())
        frame.addView(photoSpectrum)
        fun resizePhotoSpectrum() {
            val contentWidth = frame.width - frame.paddingLeft - frame.paddingRight
            val contentHeight = frame.height - frame.paddingTop - frame.paddingBottom
            if (contentWidth <= 0 || contentHeight <= 0) return
            val endMargin = (contentWidth * 0.03f).toInt()
            val width = (contentWidth * 0.43f).toInt().coerceAtMost((contentWidth - endMargin).coerceAtLeast(1))
            val height = (contentHeight * 0.13f).toInt()
                .coerceIn(UiFactory.dp(context, 30f), UiFactory.dp(context, 52f))
                .coerceAtMost(contentHeight)
            val topMargin = (contentHeight * 0.25f).toInt().coerceAtMost((contentHeight - height).coerceAtLeast(0))
            val params = photoSpectrum.layoutParams as? FrameLayout.LayoutParams ?: return
            if (params.width != width || params.height != height || params.topMargin != topMargin || params.marginEnd != endMargin) {
                params.width = width
                params.height = height
                params.topMargin = topMargin
                params.marginEnd = endMargin
                photoSpectrum.layoutParams = params
            }
        }
        frame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> resizePhotoSpectrum() }

        val liveBox = FrameLayout(context).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        inlineLiveContainer = liveBox
        frame.addView(liveBox)

        // Subtle translucent corner switch chip (Kokpit <-> Canlı TV/Spektrum)
        val badge = TextView(context).apply {
            text = "Canlı"
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(theme.accentBright)
            setPadding(UiFactory.dp(context, 7f), UiFactory.dp(context, 3f), UiFactory.dp(context, 7f), UiFactory.dp(context, 3f))
            background = UiFactory.glassCardBg(context, Color.parseColor("#99090604"), UiFactory.withAlpha(theme.accent, 180), 10f, 1f)
            alpha = 0.85f
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply { setMargins(UiFactory.dp(context, 6f), UiFactory.dp(context, 6f), 0, 0) }
            setOnClickListener {
                if (activeHeroTab == "vector") {
                    val svc = getPlaybackService()
                    if (svc?.currentIsVideo == true) toggleInlineMedia("tv")
                    else toggleInlineMedia("radio")
                } else {
                    toggleInlineMedia("vector")
                }
            }
        }
        inlineModeBadge = badge
        frame.addView(badge)

        val svc = getPlaybackService()
        val homeMode = when {
            activeHeroTab == "youtube" || activeHeroTab == "ym" -> activeHeroTab
            activeHeroTab == "vector" && svc != null && svc.currentIsVideo && svc.currentUrl.isNotBlank() -> "tv"
            else -> activeHeroTab
        }
        if (homeMode != "vector") renderInlineMode(homeMode)
        return frame
    }

    private fun toggleInlineMedia(mode: String) {
        activeHeroTab = mode
        prefs.lastHomeMediaMode = mode
        renderInlineMode(mode)
    }

    fun refreshGreetingSettings() {
        vectorMediaStage?.apply {
            if (homeImageUri != prefs.homeHeroImageUri) homeImageUri = prefs.homeHeroImageUri
            greetingName = prefs.userName
            greetingText = prefs.homeGreetingText
            greetingColor = prefs.homeGreetingColor.takeIf { it != Int.MIN_VALUE } ?: Color.TRANSPARENT
            greetingSizeScale = prefs.homeGreetingSizeScale
        }
    }

    fun refreshHomeMediaMode() {
        val mode = prefs.lastHomeMediaMode
        activeHeroTab = mode
        renderInlineMode(mode)
    }

    private fun bindHomeSpectrumSource(view: SpectrumView?, requestedMode: String, svc: PlaybackService?) {
        if (view == null) return
        val sourceMode = if (requestedMode == "vector") {
            when {
                svc?.currentIsRadio == true -> "radio"
                svc?.currentUrl?.isNotBlank() == true -> "media"
                else -> "vector"
            }
        } else requestedMode
        val matchesActiveSource = svc?.let {
            it.currentUrl.isNotBlank() && when (sourceMode) {
                "radio" -> it.currentIsRadio
                "tv", "media" -> !it.currentIsRadio
                else -> false
            }
        } == true
        view.useRealPcm = matchesActiveSource
        view.attachAudioSession(if (matchesActiveSource) svc!!.exoPlayer.audioSessionId else 0)
        view.isAnimating = true
    }

    private fun setFixedHomeMediaSpectrum(view: SpectrumView) {
        view.visualizerStyle = SpectrumView.STYLE_MEDIA_WATERMARK
        view.contentDescription = "Sabit bakır dalga medya ses spektrumu"
        view.isClickable = false
        view.isFocusable = false
        view.setOnClickListener(null)
    }

    private fun usableMediaTitle(title: String): String? = title.trim().takeIf {
        it.isNotBlank() && it !in setOf("Kaptur Kokpit", "Radyom Hazır")
    }

    private fun renderInlineMode(mode: String) {
        val vStage = vectorMediaStage ?: return
        val liveBox = inlineLiveContainer ?: return
        liveBox.removeAllViews()
        heroPlayerView = null
        heroSpectrumView = null
        heroSpectrumMode = null
        homeInlineTitle = null
        homeImageSpectrumView?.visibility = if (mode == "vector" || mode == "radio") View.VISIBLE else View.GONE
        bindHomeSpectrumSource(homeImageSpectrumView, mode, getPlaybackService())

        if (mode == "vector" || mode == "radio") {
            liveBox.visibility = View.GONE
            vStage.visibility = View.VISIBLE
            inlineModeBadge?.text = if (mode == "radio") "Radyo" else "Canlı"
            syncVectorHeroState()
            return
        }

        vStage.visibility = View.GONE
        liveBox.visibility = View.VISIBLE
        inlineModeBadge?.text = "Kokpit"
        val svc = getPlaybackService()

        when (mode) {
            "tv", "media" -> {
                val pv = android.view.LayoutInflater.from(context)
                    .inflate(com.kaptur.kokpit.R.layout.kaptur_player_view, liveBox, false) as PlayerView
                pv.apply {
                    useController = false
                    keepScreenOn = true
                    player = if (svc?.currentIsVideo == true) svc.exoPlayer else null
                }
                heroPlayerView = pv
                val title = usableMediaTitle(svc?.currentTitle.orEmpty())
                    ?: if (mode == "media") "Son Medya" else "Canlı Yayın"
                liveBox.addView(buildHomeInlineStage(pv, mode, title, false))
            }
            "radio" -> {
                val wrap = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundColor(Color.parseColor("#E6070403"))
                    setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 8f), UiFactory.dp(context, 8f), UiFactory.dp(context, 8f))
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                }
                val spec = SpectrumView(context).apply {
                    primaryColor = currentTheme.accentBright
                    secondaryColor = currentTheme.accent
                    bindHomeSpectrumSource(this, mode, svc)
                    layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, 150f), UiFactory.dp(context, 52f)).apply {
                        gravity = Gravity.END
                    }
                    alpha = 0.56f
                    setFixedHomeMediaSpectrum(this)
                }
                heroSpectrumView = spec
                heroSpectrumMode = mode
                wrap.addView(spec)
                liveBox.addView(wrap)
            }
            "youtube", "ym" -> {
                val web = getLiveWebView(mode == "ym")
                (web.parent as? ViewGroup)?.removeView(web)
                liveBox.addView(buildHomeInlineStage(web, mode, if (mode == "ym") "YouTube Müzik" else "YouTube", true))
            }
            else -> {
                liveBox.visibility = View.GONE
                vStage.visibility = View.VISIBLE
                activeHeroTab = "vector"
            }
        }
    }

    private fun buildHomeInlineStage(content: View, mode: String, title: String, isWeb: Boolean): View {
        var onStageTouched: (() -> Unit)? = null
        var onVideoDoubleTap: (() -> Unit)? = null
        var controlsOverlay: View? = null
        val controlHitZones = mutableListOf<View>()
        var lastTapAt = 0L
        var lastTapWasVideo = false
        var consumeDoubleTap = false
        val stage = object : FrameLayout(context) {
            private fun hitsControl(event: MotionEvent): Boolean {
                if (controlsOverlay?.visibility != View.VISIBLE) return false
                val stageLocation = IntArray(2)
                getLocationOnScreen(stageLocation)
                val x = stageLocation[0] + event.x.toInt()
                val y = stageLocation[1] + event.y.toInt()
                return controlHitZones.any { zone ->
                    val bounds = Rect()
                    zone.visibility == View.VISIBLE && zone.getGlobalVisibleRect(bounds) && bounds.contains(x, y)
                }
            }

            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val hitControls = hitsControl(event)
                    val now = android.os.SystemClock.uptimeMillis()
                    if (!hitControls && lastTapWasVideo && now - lastTapAt <= 360L) {
                        lastTapAt = 0L
                        lastTapWasVideo = false
                        consumeDoubleTap = true
                        onVideoDoubleTap?.invoke()
                        return true
                    }
                    if (hitControls) {
                        lastTapAt = 0L
                        lastTapWasVideo = false
                    }
                }
                if (consumeDoubleTap) {
                    if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        consumeDoubleTap = false
                    }
                    return true
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) onStageTouched?.invoke()
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val hitControls = hitsControl(event)
                    lastTapAt = android.os.SystemClock.uptimeMillis()
                    lastTapWasVideo = !hitControls
                }
                return super.dispatchTouchEvent(event)
            }
        }.apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            setBackgroundColor(Color.BLACK)
            isClickable = true
            isFocusable = true
        }
        (content.parent as? ViewGroup)?.removeView(content)
        stage.addView(content, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val overlay = buildHomeMediaInfoPanel(mode, title, isWeb, controlHitZones) as FrameLayout
        controlsOverlay = overlay.findViewWithTag("home_media_controls") as View
        stage.addView(
            overlay,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        val hideOverlay = Runnable {
            controlsOverlay?.animate()?.cancel()
            controlsOverlay?.animate()?.alpha(0f)?.setDuration(220L)?.withEndAction {
                controlsOverlay?.visibility = View.GONE
            }?.start()
        }
        fun revealOverlay() {
            val controls = controlsOverlay ?: return
            controls.removeCallbacks(hideOverlay)
            controls.animate().cancel()
            controls.visibility = View.VISIBLE
            controls.alpha = 1f
            controls.postDelayed(hideOverlay, 4000L)
        }
        val updateWebTitle = object : Runnable {
            override fun run() {
                if (!isWeb || !stage.isAttachedToWindow) return
                val webTitle = (content as? android.webkit.WebView)?.title?.trim().orEmpty()
                if (webTitle.isNotBlank() && webTitle !in setOf("YouTube", "YouTube Music")) {
                    homeInlineTitle?.text = webTitle
                }
                stage.postDelayed(this, 1_000L)
            }
        }
        onStageTouched = { revealOverlay() }
        onVideoDoubleTap = {
            val target = when (mode) {
                "media" -> AppScreen.MEDIA
                "youtube" -> AppScreen.YOUTUBE
                "ym" -> AppScreen.YM
                else -> AppScreen.TV
            }
            onOpenScreen(target)
        }
        stage.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                revealOverlay()
                if (isWeb) stage.post(updateWebTitle)
            }
            override fun onViewDetachedFromWindow(view: View) {
                controlsOverlay?.removeCallbacks(hideOverlay)
                controlsOverlay?.animate()?.cancel()
                stage.removeCallbacks(updateWebTitle)
            }
        })
        return stage
    }

    private fun buildHomeMediaInfoPanel(
        mode: String,
        title: String,
        isWeb: Boolean,
        controlHitZones: MutableList<View>
    ): View {
        val panel = FrameLayout(context)
        val spectrum = SpectrumView(context).apply {
            primaryColor = currentTheme.accentBright
            secondaryColor = currentTheme.accent
            bindHomeSpectrumSource(this, mode, getPlaybackService())
            alpha = 0.56f
            layoutParams = FrameLayout.LayoutParams(UiFactory.dp(context, 150f), UiFactory.dp(context, 42f), Gravity.TOP or Gravity.END).apply {
                setMargins(0, UiFactory.dp(context, 46f), UiFactory.dp(context, 6f), 0)
            }
            setFixedHomeMediaSpectrum(this)
        }
        heroSpectrumView = spectrum
        heroSpectrumMode = mode
        panel.addView(spectrum)
        val titleLabel = TextView(context).apply {
            text = usableMediaTitle(title).orEmpty()
            textSize = 15.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.accentBright)
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, UiFactory.dp(context, 2f), UiFactory.dp(context, 6f), UiFactory.dp(context, 2f))
            setShadowLayer(UiFactory.dp(context, 3f).toFloat(), 0f, UiFactory.dp(context, 1f).toFloat(), Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(UiFactory.dp(context, 150f), UiFactory.dp(context, 28f), Gravity.TOP or Gravity.END).apply {
                setMargins(0, UiFactory.dp(context, 12f), UiFactory.dp(context, 6f), 0)
            }
        }
        homeInlineTitle = titleLabel
        val controlsDock = FrameLayout(context).apply {
            tag = "home_media_controls"
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        controlsDock.addView(titleLabel)
        val transport = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            tag = "home_media_transport"
        }
        fun addTransportButton(button: View) {
            transport.addView(button, LinearLayout.LayoutParams(UiFactory.dp(context, 40f), UiFactory.dp(context, 40f)).apply {
                marginStart = UiFactory.dp(context, 3f)
                marginEnd = UiFactory.dp(context, 3f)
            })
        }
        addTransportButton(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_media_previous_24, currentTheme, "Önceki") {
            if (isWeb) controlWebMedia(mode == "ym", "prev") else getPlaybackService()?.skipPrev()
        })
        val toggleButton = UiFactory.mediaIconButton(
            context,
            if (getPlaybackService()?.exoPlayer?.isPlaying == true) com.kaptur.kokpit.R.drawable.ic_media_pause_24 else com.kaptur.kokpit.R.drawable.ic_media_play_24,
            currentTheme,
            "Oynat veya duraklat",
            sizeDp = 44f
        ) {}
        toggleButton.setOnClickListener {
            if (isWeb) {
                controlWebMedia(mode == "ym", "toggle")
            } else {
                getPlaybackService()?.let { svc ->
                    svc.togglePlayPause()
                    toggleButton.setImageResource(
                        if (svc.exoPlayer.isPlaying) com.kaptur.kokpit.R.drawable.ic_media_pause_24
                        else com.kaptur.kokpit.R.drawable.ic_media_play_24
                    )
                }
            }
        }
        addTransportButton(toggleButton)
        addTransportButton(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_media_next_24, currentTheme, "Sonraki") {
            if (isWeb) controlWebMedia(mode == "ym", "next") else getPlaybackService()?.skipNext()
        })
        controlsDock.addView(transport, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = UiFactory.dp(context, 5f) })
        controlHitZones.add(transport)

        if (!isWeb && (mode == "tv" || mode == "media")) {
            val playerView = heroPlayerView
            if (playerView != null) {
                var fitToView = true
                val actions = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    tag = "home_media_actions"
                }
                val fitButton = UiFactory.mediaIconButton(
                    context,
                    com.kaptur.kokpit.R.drawable.ic_fit_screen_24,
                    currentTheme,
                    "Görüntüyü sığdır veya doldur"
                ) {}
                fitButton.setOnClickListener {
                    fitToView = !fitToView
                    playerView.resizeMode = if (fitToView) {
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    } else {
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
                    fitButton.contentDescription = if (fitToView) "Görüntüyü sığdır" else "Görüntüyü doldur"
                }
                val fullscreenButton = UiFactory.mediaIconButton(
                    context,
                    com.kaptur.kokpit.R.drawable.ic_fullscreen_24,
                    currentTheme,
                    "Tam ekran aç"
                ) {
                    onOpenFullscreenScreen(if (mode == "media") AppScreen.MEDIA else AppScreen.TV)
                }
                actions.addView(fitButton, LinearLayout.LayoutParams(UiFactory.dp(context, 40f), UiFactory.dp(context, 40f)).apply {
                    marginStart = UiFactory.dp(context, 2f)
                    marginEnd = UiFactory.dp(context, 2f)
                })
                actions.addView(fullscreenButton, LinearLayout.LayoutParams(UiFactory.dp(context, 40f), UiFactory.dp(context, 40f)).apply {
                    marginStart = UiFactory.dp(context, 2f)
                    marginEnd = UiFactory.dp(context, 2f)
                })
                controlsDock.addView(actions, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.END
                ).apply {
                    bottomMargin = UiFactory.dp(context, 5f)
                    marginEnd = UiFactory.dp(context, 5f)
                })
                controlHitZones.add(actions)
            }
        }
        panel.addView(controlsDock)
        fun resizeMediaOverlay() {
            val contentWidth = panel.width - panel.paddingLeft - panel.paddingRight
            val contentHeight = panel.height - panel.paddingTop - panel.paddingBottom
            if (contentWidth <= 0 || contentHeight <= 0) return
            val endMargin = (contentWidth * 0.03f).toInt()
            val overlayWidth = (contentWidth * 0.43f).toInt()
                .coerceAtMost((contentWidth - endMargin).coerceAtLeast(1))
            val titleHeight = (contentHeight * 0.14f).toInt()
                .coerceIn(UiFactory.dp(context, 18f), UiFactory.dp(context, 30f))
                .coerceAtMost(contentHeight)
            val titleTop = (contentHeight * 0.065f).toInt()
                .coerceAtMost((contentHeight - titleHeight).coerceAtLeast(0))
            val spectrumHeight = (contentHeight * 0.13f).toInt()
                .coerceIn(UiFactory.dp(context, 28f), UiFactory.dp(context, 50f))
                .coerceAtMost(contentHeight)
            val spectrumTop = maxOf(titleTop + titleHeight + UiFactory.dp(context, 2f), (contentHeight * 0.23f).toInt())
                .coerceAtMost((contentHeight - spectrumHeight).coerceAtLeast(0))
            val titleParams = titleLabel.layoutParams as? FrameLayout.LayoutParams
            if (titleParams != null && (titleParams.width != overlayWidth || titleParams.height != titleHeight || titleParams.topMargin != titleTop || titleParams.marginEnd != endMargin)) {
                titleParams.width = overlayWidth
                titleParams.height = titleHeight
                titleParams.topMargin = titleTop
                titleParams.marginEnd = endMargin
                titleLabel.layoutParams = titleParams
            }
            val spectrumParams = spectrum.layoutParams as? FrameLayout.LayoutParams
            if (spectrumParams != null && (spectrumParams.width != overlayWidth || spectrumParams.height != spectrumHeight || spectrumParams.topMargin != spectrumTop || spectrumParams.marginEnd != endMargin)) {
                spectrumParams.width = overlayWidth
                spectrumParams.height = spectrumHeight
                spectrumParams.topMargin = spectrumTop
                spectrumParams.marginEnd = endMargin
                spectrum.layoutParams = spectrumParams
            }
        }
        panel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> resizeMediaOverlay() }
        spectrum.bringToFront()
        return panel
    }

    private fun buildCockpitNavFrame(theme: ThemePalette): FrameLayout {
        val frame = FrameLayout(context).apply {
            background = UiFactory.beveledPanelBg(context, theme, radiusDp = 16f, strokeDp = 1.8f)
            val pad = UiFactory.dp(context, 3f)
            setPadding(pad, pad, pad, pad)
            clipToOutline = true
            setOnClickListener { if (!cockpitEditMode) onOpenScreen(AppScreen.MAP) }
        }
        val mapPreview = getMapPreviewView(theme).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        frame.addView(mapPreview)
        frame.addView(View(context).apply {
            isClickable = true
            contentDescription = "Haritayı tam ekran aç"
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { if (!cockpitEditMode) onOpenScreen(AppScreen.MAP) }
        })
        return frame
    }

    private fun rebuildBottomTiles(isLandscape: Boolean) {
        val host = bottomTilesHost ?: return
        if (host.childCount > 1) host.removeViews(1, host.childCount - 1)
        weatherCardViews = null
        prayerCardViews = null

        val gap = UiFactory.dp(context, 5f)
        val activeCards = if (cockpitEditMode) cockpitDraftCards ?: prefs.dashboardCards else prefs.dashboardCards
        val configById = activeCards.associateBy { it.id }
        val rankById = activeCards.mapIndexed { index, card -> card.id to index }.toMap()
        val specs = cockpitTileSpecs().sortedBy { rankById[it.id] ?: Int.MAX_VALUE }
        val visibleSpecs = if (cockpitEditMode) specs else specs.filter { configById[it.id]?.enabled != false }
        val columns = if (isLandscape) 8 else 4
        val compact = isLandscape
        val rows = mutableListOf<MutableList<Pair<TileSpec, DashboardCardConfig?>>>()
        var usedColumns = 0
        visibleSpecs.forEach { spec ->
            val config = configById[spec.id]
            val span = (config?.span ?: 1).coerceIn(1, 2).coerceAtMost(columns)
            if (rows.isEmpty() || usedColumns + span > columns) {
                rows.add(mutableListOf())
                usedColumns = 0
            }
            rows.last().add(spec to config)
            usedColumns += span
        }

        if (rows.isEmpty()) {
            host.addView(TextView(context).apply {
                text = "Gösterilecek kart yok"
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(currentTheme.textSecondary)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            })
        } else {
            rows.forEachIndexed { rowIndex, rowItems ->
                val rowHeightWeight = rowItems.maxOf { (it.second?.heightScale ?: 1).coerceIn(1, 2) }.toFloat()
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        0,
                        rowHeightWeight
                    ).apply {
                        if (rowIndex > 0) topMargin = gap
                    }
                }
                rowItems.forEachIndexed { itemIndex, (spec, config) ->
                    val span = (config?.span ?: 1).coerceIn(1, 2).coerceAtMost(columns)
                    val tile = buildSingleCockpitTile(spec, compact)
                    row.addView(tile, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, span.toFloat()).apply {
                        if (itemIndex > 0) marginStart = gap
                    })
                }
                val occupiedColumns = rowItems.sumOf { (_, config) ->
                    (config?.span ?: 1).coerceIn(1, 2).coerceAtMost(columns)
                }
                if (occupiedColumns < columns) {
                    row.addView(View(context), LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        (columns - occupiedColumns).toFloat()
                    ))
                }
                host.addView(row)
            }
        }
        refreshWeatherCardUi()
        refreshPrayerCardUi()
    }

    private fun cockpitTileSpecs(): List<TileSpec> = listOf(
        TileSpec("tv", "TV", "Canlı Yayın", CockpitTileIconView.ICON_TV) { onOpenScreen(AppScreen.TV) },
        TileSpec("radio", "Radyo", "Online FM", CockpitTileIconView.ICON_RADIO) { onOpenScreen(AppScreen.RADIO) },
        TileSpec("youtube", "YouTube", "Video", CockpitTileIconView.ICON_YOUTUBE) { onOpenScreen(AppScreen.YOUTUBE) },
        TileSpec("ym", "YouTube Müzik", "YM • Müzik Listeleri", CockpitTileIconView.ICON_YM) { onOpenScreen(AppScreen.YM) },
        TileSpec("iptv", "IPTV", "Listeniz", CockpitTileIconView.ICON_IPTV) { onOpenScreen(AppScreen.IPTV) },
        TileSpec("media", "Medya", "Cihaz İçi Video & Müzik", CockpitTileIconView.ICON_MEDIA) { onOpenScreen(AppScreen.MEDIA) },
        TileSpec("weather", "Hava", "", CockpitTileIconView.ICON_WEATHER) { handleCardClick("weather") },
        TileSpec("prayer", "Namaz Vakitleri", "", CockpitTileIconView.ICON_PRAYER_MOSQUE) { handleCardClick("prayer") }
    )

    private fun swapCockpitCards(sourceId: String, targetId: String) {
        val cards = cockpitDraftCards ?: return
        val from = cards.indexOfFirst { it.id == sourceId }
        val to = cards.indexOfFirst { it.id == targetId }
        if (from >= 0 && to >= 0 && from != to) {
            Collections.swap(cards, from, to)
            rebuildBottomTiles(lastIsLandscape)
        }
    }

    private data class TileSpec(
        val id: String,
        val title: String,
        val subtitle: String,
        val iconType: String,
        val onClick: () -> Unit
    )

    private fun buildSingleCockpitTile(spec: TileSpec, compact: Boolean): View {
        val t = currentTheme
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (spec.id == "prayer" || spec.id == "weather") Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.CENTER
            background = UiFactory.beveledPanelBg(context, t, radiusDp = 14f, strokeDp = 1.6f)
            val padH = UiFactory.dp(context, if (compact) 4f else 5f)
            val padV = UiFactory.dp(context, if (compact) 6f else 6f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener { if (!cockpitEditMode) spec.onClick() }
        }

        when (spec.id) {
            "weather" -> {
                val titleTv = TextView(context).apply {
                    textSize = if (compact) 9.5f else 10f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(t.accentBright)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                val icon = CockpitTileIconView(context).apply {
                    iconType = CockpitTileIconView.ICON_WEATHER
                    accentColor = t.accent
                    accentBrightColor = t.accentBright
                    secondaryColor = t.accentSecondary
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        0,
                        1f
                    )
                }
                val tempTv = TextView(context).apply {
                    textSize = if (compact) 18f else 21f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    maxLines = 1
                }
                val condTv = TextView(context).apply {
                    textSize = if (compact) 8.5f else 9.5f
                    setTextColor(t.textPrimary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                val humTv = TextView(context).apply {
                    textSize = if (compact) 8f else 9f
                    setTextColor(t.textSecondary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                }
                box.addView(titleTv)
                box.addView(icon)
                box.addView(tempTv)
                box.addView(condTv)
                box.addView(humTv)
                weatherCardViews = WeatherRefs(titleTv, icon, tempTv, condTv, humTv)
            }
            "prayer" -> {
                val header = TextView(context).apply {
                    text = "Namaz Vakitleri"
                    textSize = if (compact) 9.2f else 9.8f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(t.accentBright)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                val mosqueSz = UiFactory.dp(context, if (compact) 20f else 22f)
                val mosque = CockpitTileIconView(context).apply {
                    iconType = CockpitTileIconView.ICON_PRAYER_MOSQUE
                    accentColor = t.accent
                    accentBrightColor = t.accentBright
                    secondaryColor = t.accentSecondary
                    layoutParams = LinearLayout.LayoutParams(mosqueSz, mosqueSz).apply {
                        topMargin = UiFactory.dp(context, 1f)
                    }
                }
                val countdown = TextView(context).apply {
                    textSize = if (compact) 8.2f else 8.8f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(t.accentSecondary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                val makam = TextView(context).apply {
                    textSize = if (compact) 7.4f else 8f
                    setTextColor(t.textSecondary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, 0, 0, UiFactory.dp(context, 2f))
                }
                val scroll = ScrollView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                    isVerticalScrollBarEnabled = false
                }
                val rowsBox = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                scroll.addView(rowsBox)
                box.addView(header)
                box.addView(mosque)
                box.addView(countdown)
                box.addView(makam)
                box.addView(scroll)
                prayerCardViews = PrayerRefs(header, mosque, countdown, makam, rowsBox)
            }
            else -> {
                val iconSz = UiFactory.dp(context, if (compact) 46f else 50f)
                val icon = CockpitTileIconView(context).apply {
                    iconType = spec.iconType
                    accentColor = t.accent
                    accentBrightColor = t.accentBright
                    secondaryColor = t.accentSecondary
                    layoutParams = LinearLayout.LayoutParams(iconSz, iconSz).apply {
                        bottomMargin = UiFactory.dp(context, 4f)
                    }
                }
                val titleTv = TextView(context).apply {
                    text = spec.title
                    textSize = if (compact) 11.2f else 11.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                val subTv = TextView(context).apply {
                    text = spec.subtitle
                    textSize = if (compact) 8.2f else 8.6f
                    setTextColor(t.textSecondary)
                    gravity = Gravity.CENTER
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }
                box.addView(icon)
                box.addView(titleTv)
                box.addView(subTv)
            }
        }
        if (cockpitEditMode) {
            val draft = cockpitDraftCards?.firstOrNull { it.id == spec.id }
            if (draft != null) {
                box.alpha = if (draft.enabled) 1f else 0.38f
                val controls = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                }
                fun compactChip(label: String, action: () -> Unit) = smallChip(label, action).apply {
                    textSize = 8f
                    setPadding(UiFactory.dp(context, 2f), UiFactory.dp(context, 1f), UiFactory.dp(context, 2f), UiFactory.dp(context, 1f))
                }
                controls.addView(compactChip(if (draft.enabled) "✓" else "○") {
                    draft.enabled = !draft.enabled
                    rebuildBottomTiles(lastIsLandscape)
                })
                controls.addView(compactChip("⠿") {}.apply {
                    contentDescription = "Kartı taşı"
                    setOnLongClickListener { startCockpitDrag(this, "tile:${spec.id}"); true }
                }, compactControlParams())
                controls.addView(compactChip("W${draft.span.coerceIn(1, 2)}") {
                    draft.span = if (draft.span >= 2) 1 else 2
                    rebuildBottomTiles(lastIsLandscape)
                }, compactControlParams())
                controls.addView(compactChip("H${draft.heightScale.coerceIn(1, 2)}") {
                    draft.heightScale = if (draft.heightScale >= 2) 1 else 2
                    rebuildBottomTiles(lastIsLandscape)
                }, compactControlParams())
                box.addView(controls, 0, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ))
                box.setOnLongClickListener { startCockpitDrag(box, "tile:${spec.id}"); true }
                installTileDropTargets(box, spec.id)
            }
        } else {
            val saved = prefs.dashboardCards.firstOrNull { it.id == spec.id }
            box.alpha = if (saved?.enabled == false) 0.38f else 1f
        }
        return box
    }

    private fun compactControlParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { marginStart = UiFactory.dp(context, 2f) }

    private fun installTileDropTargets(view: View, targetId: String) {
        view.setOnDragListener { _, event ->
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> (event.localState as? String)?.startsWith("tile:") == true
                DragEvent.ACTION_DROP -> {
                    val source = (event.localState as? String)?.removePrefix("tile:")
                    if (source != null && source != targetId) swapCockpitCards(source, targetId)
                    true
                }
                else -> true
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) installTileDropTargets(view.getChildAt(index), targetId)
        }
    }

    private fun refreshWeatherCardUi() {
        val refs = weatherCardViews ?: return
        val w = weatherData
        val city = w?.city ?: prefs.prayerCity.ifBlank { "Denizli" }
        refs.title.text = "Hava • $city"
        refs.icon.weatherCondition = w?.condition ?: "Parçalı Bulutlu"
        refs.temp.text = if (w != null) "${w.tempC}°C" else "--°C"
        refs.cond.text = w?.condition ?: "Yükleniyor..."
        refs.humidity.text = if (w != null) "Nem: %${w.humidity}" else "Nem: --"
    }

    private fun refreshPrayerCardUi() {
        val refs = prayerCardViews ?: return
        val p = prayerData
        val t = currentTheme
        refs.rowsBox.removeAllViews()
        if (p == null) {
            refs.countdown.text = "Yükleniyor..."
            refs.makam.text = ""
            return
        }
        val (nextName, diffStr, _) = KapturApp.instance.prayerRepo.getNextPrayerCountdown(p)
        refs.countdown.text = "$nextName: $diffStr"
        refs.makam.text = "(${EzanMakams.labelFor(nextName)})"
        for ((name, time) in p.list()) {
            val isNext = name == nextName
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(UiFactory.dp(context, 2f), 0, UiFactory.dp(context, 2f), 0)
            }
            row.addView(TextView(context).apply {
                text = name
                textSize = if (lastIsLandscape) 8.3f else 9f
                typeface = if (isNext) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (isNext) t.accentBright else t.textPrimary)
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(context).apply {
                text = time
                textSize = if (lastIsLandscape) 8.3f else 9f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (isNext) t.accentBright else t.accent)
                maxLines = 1
            })
            refs.rowsBox.addView(row)
        }
    }

    fun tickPrayerCountdown() {
        if (prayerData != null) {
            refreshPrayerCardUi()
            rebuildGrid()
        }
    }

    private fun syncVectorHeroState() {
        val svc = getPlaybackService()
        val vStage = vectorMediaStage
        if (vStage != null) {
            vStage.theme = currentTheme
            vStage.speedKmh = currentSpeed
            val playing = currentIsPlaying || (svc?.exoPlayer?.isPlaying == true)
            vStage.isPlaying = playing
            val title = currentPlayingTitle.ifBlank { svc?.currentTitle.orEmpty() }
            vStage.radioLabel = usableMediaTitle(title)
                ?: if (activeHeroTab == "radio") "Radyo" else ""
            vStage.radioFreq = "89.5 MHz"
        }
        homeImageSpectrumView?.apply {
            setFixedHomeMediaSpectrum(this)
            primaryColor = currentTheme.accentBright
            secondaryColor = currentTheme.accent
        }
    }

    // =========================================================================
    //  LEGACY SPLIT LAYOUT VIEWS (side / kokpit / stacked / dashboard)
    // =========================================================================

    fun createMediaStageView(theme: ThemePalette): View {
        currentTheme = theme
        val stage = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            background = UiFactory.beveledPanelBg(context, currentTheme, 14f, 1.4f)
            setPadding(UiFactory.dp(context, 6f), UiFactory.dp(context, 6f), UiFactory.dp(context, 6f), UiFactory.dp(context, 6f))
        }
        heroStage = stage
        heroTabsBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, UiFactory.dp(context, 5f))
        }
        heroContent = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            background = UiFactory.glassCardBg(context, Color.parseColor("#CC05080F"), currentTheme.cardStroke, 12f, 1f)
        }
        stage.addView(heroTabsBar)
        stage.addView(heroContent)
        if (activeHeroTab == "vector") activeHeroTab = "tv"
        rebuildHero()
        return stage
    }

    fun createCardsGridView(theme: ThemePalette): View {
        currentTheme = theme
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(UiFactory.dp(context, 4f), UiFactory.dp(context, 2f), UiFactory.dp(context, 4f), UiFactory.dp(context, 2f))
        }
        editBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 2f), 0, UiFactory.dp(context, 2f), UiFactory.dp(context, 4f))
        }
        outer.addView(editBar)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        gridContainer = GridLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        scroll.addView(gridContainer)
        outer.addView(scroll)
        rebuildEditBar()
        rebuildGrid()
        return outer
    }

    fun selectMediaTab(tabId: String) {
        activeHeroTab = tabId
        prefs.lastHomeMediaMode = tabId
        rebuildHero()
    }

    fun setHomeWebMediaMode(mode: String) {
        activeHeroTab = mode.takeIf { it in setOf("vector", "radio", "tv", "media", "youtube", "ym") } ?: "vector"
        prefs.lastHomeMediaMode = activeHeroTab
    }

    private fun rebuildHero() {
        val tabs = heroTabsBar ?: return
        val content = heroContent ?: return
        tabs.removeAllViews()
        content.removeAllViews()
        heroSpectrumView = null
        heroSpectrumMode = null
        heroPlayerView = null
        heroMediaLabel = null

        heroStage?.background = UiFactory.beveledPanelBg(context, currentTheme, 14f, 1.4f)
        val tabItems = listOf(
            Triple("tv", "TV", com.kaptur.kokpit.R.drawable.ic_live_tv_24),
            Triple("radio", "Radyo", com.kaptur.kokpit.R.drawable.ic_radio_24),
            Triple("media", "Medya", com.kaptur.kokpit.R.drawable.ic_movie_24),
            Triple("youtube", "YT", com.kaptur.kokpit.R.drawable.ic_smart_display_24),
            Triple("ym", "YM", com.kaptur.kokpit.R.drawable.ic_music_note_24)
        )
        tabItems.forEachIndexed { idx, (id, label, iconRes) ->
            val pill = UiFactory.mediaPillButton(context, iconRes, label, currentTheme, highlighted = (activeHeroTab == id)) {
                activeHeroTab = id
                prefs.lastHomeMediaMode = id
                rebuildHero()
            }.apply {
                textSize = 10.5f
                maxLines = 1
                setPadding(UiFactory.dp(context, 4f), UiFactory.dp(context, 5f), UiFactory.dp(context, 4f), UiFactory.dp(context, 5f))
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (idx > 0) lp.marginStart = UiFactory.dp(context, 3f)
            tabs.addView(pill, lp)
        }

        val svc = getPlaybackService()
        when (activeHeroTab) {
            "tv" -> {
                val pv = android.view.LayoutInflater.from(context)
                    .inflate(com.kaptur.kokpit.R.layout.kaptur_player_view, content, false) as PlayerView
                pv.apply {
                    useController = true
                    keepScreenOn = true
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                    if (svc != null && svc.currentIsVideo) player = svc.exoPlayer
                }
                heroPlayerView = pv
                content.addView(pv)
                val bar = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 4f), UiFactory.dp(context, 8f), UiFactory.dp(context, 4f))
                    setBackgroundColor(Color.parseColor("#88000000"))
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP)
                }
                val lbl = TextView(context).apply {
                    text = if (svc != null && svc.currentIsVideo && svc.currentUrl.isNotBlank()) svc.currentTitle else "Canlı TV (mola.m3u)"
                    textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                heroMediaLabel = lbl
                bar.addView(lbl)
                bar.addView(UiFactory.mediaPillButton(context, com.kaptur.kokpit.R.drawable.ic_playlist_play_24, "Liste", currentTheme, true) { onOpenScreen(AppScreen.TV) }.apply {
                    textSize = 10f; setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 3f), UiFactory.dp(context, 8f), UiFactory.dp(context, 3f))
                })
                content.addView(bar)
            }
            "radio" -> {
                val wrap = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    setPadding(UiFactory.dp(context, 6f), UiFactory.dp(context, 6f), UiFactory.dp(context, 6f), UiFactory.dp(context, 6f))
                }
                val topRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val lbl = TextView(context).apply {
                    text = if (svc != null && svc.currentIsRadio && svc.currentUrl.isNotBlank()) usableMediaTitle(svc.currentTitle) ?: "Radyo" else "Radyo"
                    textSize = 10.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accentSecondary); maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                heroMediaLabel = lbl
                topRow.addView(lbl)
                topRow.addView(UiFactory.mediaPillButton(context, com.kaptur.kokpit.R.drawable.ic_playlist_play_24, "Liste", currentTheme, true) { onOpenScreen(AppScreen.RADIO) }.apply {
                    textSize = 10f; setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 3f), UiFactory.dp(context, 8f), UiFactory.dp(context, 3f))
                })
                wrap.addView(topRow)

                val spec = SpectrumView(context).apply {
                    primaryColor = currentTheme.accentBright
                    secondaryColor = currentTheme.accent
                    bindHomeSpectrumSource(this, activeHeroTab, svc)
                    layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, 150f), UiFactory.dp(context, 52f))
                    alpha = 0.56f
                    setFixedHomeMediaSpectrum(this)
                }
                heroSpectrumView = spec
                heroSpectrumMode = activeHeroTab
                wrap.addView(spec)
                content.addView(wrap)
            }
            "youtube" -> {
                val liveYt = getLiveWebView(false)
                (liveYt.parent as? ViewGroup)?.removeView(liveYt)
                content.addView(liveYt, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                addInlineExpandBtn(content, "Tam YouTube") { onOpenScreen(AppScreen.YOUTUBE) }
            }
            "ym" -> {
                val liveYm = getLiveWebView(true)
                (liveYm.parent as? ViewGroup)?.removeView(liveYm)
                content.addView(liveYm, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                addInlineExpandBtn(content, "Tam YM") { onOpenScreen(AppScreen.YM) }
            }
            "media" -> {
                val pv = PlayerView(context).apply {
                    useController = true
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                    if (svc != null && svc.currentIsVideo) player = svc.exoPlayer
                }
                heroPlayerView = pv
                content.addView(pv)
                val bar = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 4f), UiFactory.dp(context, 8f), UiFactory.dp(context, 4f))
                    setBackgroundColor(Color.parseColor("#88000000"))
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP)
                }
                bar.addView(TextView(context).apply {
                    text = "Yerel Medya"; textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                bar.addView(UiFactory.mediaPillButton(context, com.kaptur.kokpit.R.drawable.ic_folder_open_24, "Dosyalar", currentTheme, true) { onOpenScreen(AppScreen.MEDIA) }.apply {
                    textSize = 10f; setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 3f), UiFactory.dp(context, 8f), UiFactory.dp(context, 3f))
                })
                content.addView(bar)
            }
        }
    }

    private fun addInlineExpandBtn(content: FrameLayout, label: String, onClick: () -> Unit) {
        val iconRes = if (label.contains("YM", ignoreCase = true)) com.kaptur.kokpit.R.drawable.ic_music_note_24 else com.kaptur.kokpit.R.drawable.ic_smart_display_24
        val btn = UiFactory.mediaPillButton(context, iconRes, label, currentTheme, true, onClick).apply {
            textSize = 9.5f
            alpha = 0.88f
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 4f), UiFactory.dp(context, 8f), UiFactory.dp(context, 4f))
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
                setMargins(0, UiFactory.dp(context, 4f), UiFactory.dp(context, 4f), 0)
            }
        }
        content.addView(btn)
    }

    private fun rebuildEditBar() {
        val bar = editBar ?: return
        bar.removeAllViews()
        bar.addView(TextView(context).apply {
            text = if (editMode) "Taşı • Gizle" else "Kartlar"
            textSize = 10.5f; setTextColor(currentTheme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        bar.addView(UiFactory.pillButton(context, if (editMode) "✓" else "⊞", currentTheme, editMode) {
            editMode = !editMode; rebuildEditBar(); rebuildGrid()
        }.apply { textSize = 11f; setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 3f), UiFactory.dp(context, 8f), UiFactory.dp(context, 3f)) })
        if (editMode) {
            bar.addView(UiFactory.pillButton(context, "↺", currentTheme) {
                prefs.resetDashboardCards(); rebuildGrid()
            }.apply {
                textSize = 11f; setPadding(UiFactory.dp(context, 7f), UiFactory.dp(context, 3f), UiFactory.dp(context, 7f), UiFactory.dp(context, 3f))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = UiFactory.dp(context, 3f) }
            })
        }
    }

    fun setHomeHeroImageUri(uri: String) {
        prefs.homeHeroImageUri = uri
        vectorMediaStage?.homeImageUri = uri
    }

    fun updateTheme(theme: ThemePalette) {
        currentTheme = theme
        vectorMediaStage?.theme = theme
        inlineStageFrame?.background = UiFactory.beveledPanelBg(context, theme, radiusDp = 16f, strokeDp = 1.8f)
        cockpitNavFrame?.background = UiFactory.beveledPanelBg(context, theme, radiusDp = 16f, strokeDp = 1.8f)
        inlineModeBadge?.setTextColor(theme.accentBright)
        inlineModeBadge?.background = UiFactory.glassCardBg(context, Color.parseColor("#99090604"), UiFactory.withAlpha(theme.accent, 180), 10f, 1f)
        renderCockpitEditorBar()
        rebuildBottomTiles(lastIsLandscape)
        rebuildHero()
        rebuildEditBar()
        rebuildGrid()
    }

    fun updateWeather(data: WeatherData?) {
        weatherData = data
        refreshWeatherCardUi()
        rebuildGrid()
    }

    fun updatePrayer(data: PrayerTimesData?) {
        prayerData = data
        refreshPrayerCardUi()
        rebuildGrid()
    }

    fun updateLocation(speedKmh: Float, compass: String, street: String, bearing: Float = currentBearing) {
        currentSpeed = speedKmh
        currentCompass = compass
        currentStreet = street
        currentBearing = bearing
        miniSpeedView?.speedKmh = speedKmh
        miniSpeedView?.compass = compass
        vectorMediaStage?.speedKmh = speedKmh
    }

    fun updatePlaybackState(title: String, subtitle: String, isPlaying: Boolean, isVideo: Boolean) {
        val safeTitle = usableMediaTitle(title).orEmpty()
        currentPlayingTitle = safeTitle
        currentPlayingSub = subtitle
        currentIsPlaying = isPlaying
        heroSpectrumView?.isAnimating = true
        if (safeTitle.isNotBlank() && activeHeroTab != "youtube" && activeHeroTab != "ym") {
            heroMediaLabel?.text = if (subtitle.isNotBlank()) "$safeTitle • $subtitle" else safeTitle
            homeInlineTitle?.text = safeTitle
        }
        val svc = getPlaybackService()
        if ((activeHeroTab == "tv" || activeHeroTab == "media") && isVideo && svc != null && heroPlayerView != null) {
            if (heroPlayerView?.player != svc.exoPlayer) heroPlayerView?.player = svc.exoPlayer
        }
        bindHomeSpectrumSource(heroSpectrumView, heroSpectrumMode ?: activeHeroTab, svc)
        bindHomeSpectrumSource(homeImageSpectrumView, activeHeroTab, svc)
        syncVectorHeroState()
    }

    fun clearVideoPlayer() {
        heroPlayerView?.player = null
    }

    fun refreshLayout() { rebuildHero(); rebuildGrid() }

    private fun rebuildGrid() {
        val grid = gridContainer ?: return
        grid.removeAllViews()
        miniSpeedView = null
        grid.columnCount = 1

        val heroIds = setOf("tv", "radio", "media", "youtube", "ym", "map")
        val cards = prefs.dashboardCards.toMutableList()
        val visibleCards = if (editMode) cards else cards.filter { it.enabled && it.id !in heroIds }
        val baseH = UiFactory.dp(context, (86f * prefs.cardScale).coerceIn(70f, 120f))
        val margin = UiFactory.dp(context, 3f)

        visibleCards.forEach { card ->
            val realIdx = cards.indexOfFirst { it.id == card.id }
            val heightPx = when (card.id) {
                "prayer" -> UiFactory.dp(context, (152f * prefs.cardScale).coerceIn(136f, 200f))
                "speed" -> UiFactory.dp(context, (108f * prefs.cardScale).coerceIn(92f, 145f))
                else -> baseH
            }
            val view = buildCard(card, cards, realIdx)
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = heightPx
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1, 1f)
                setMargins(margin, margin, margin, margin)
            }
            view.layoutParams = lp
            grid.addView(view)
        }
    }

    private fun buildCard(card: DashboardCardConfig, allCards: MutableList<DashboardCardConfig>, realIdx: Int): View {
        val t = currentTheme
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 7f), UiFactory.dp(context, 8f), UiFactory.dp(context, 7f))
            alpha = if (card.enabled) 1f else 0.45f
            background = UiFactory.beveledPanelBg(context, t, 13f, 1.4f, highlighted = (card.id == "voice" || card.id == "prayer"))
            setOnLongClickListener { editMode = true; rebuildEditBar(); rebuildGrid(); true }
            setOnClickListener { if (!editMode) handleCardClick(card.id) }
        }
        when (card.id) {
            "weather" -> {
                box.gravity = Gravity.CENTER
                val w = weatherData
                box.addView(TextView(context).apply { text = "Hava • ${w?.city ?: prefs.prayerCity}"; textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.accentBright); maxLines = 1 })
                box.addView(TextView(context).apply { text = if (w != null) "${w.emoji} ${w.tempC}°C" else "⛅ --°C"; textSize = 19f; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.textPrimary) })
                box.addView(TextView(context).apply { text = if (w != null) "${w.condition} • Nem: %${w.humidity}" else "Yükleniyor..."; textSize = 9.5f; setTextColor(t.textSecondary); maxLines = 1 })
            }
            "prayer" -> {
                val p = prayerData
                box.addView(TextView(context).apply { text = "NAMAZ VAKİTLERİ"; textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.accentBright); gravity = Gravity.CENTER })
                if (p != null) {
                    val (nextName, diffStr, _) = KapturApp.instance.prayerRepo.getNextPrayerCountdown(p)
                    box.addView(TextView(context).apply {
                        text = "$nextName: $diffStr"
                        textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.accentSecondary); gravity = Gravity.CENTER; maxLines = 1
                    })
                    box.addView(TextView(context).apply {
                        text = "(${EzanMakams.labelFor(nextName)})"
                        textSize = 8.5f; setTextColor(t.textSecondary); gravity = Gravity.CENTER; maxLines = 1
                    })
                    val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
                    for ((name, time) in p.list()) {
                        val isNext = name == nextName
                        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                        row.addView(TextView(context).apply {
                            text = name; textSize = 9.5f; typeface = if (isNext) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                            setTextColor(if (isNext) t.accentBright else t.textSecondary); layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        })
                        row.addView(TextView(context).apply { text = time; textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(if (isNext) t.accentBright else t.textPrimary) })
                        rows.addView(row)
                    }
                    box.addView(rows)
                } else {
                    box.addView(TextView(context).apply { text = "Yükleniyor..."; textSize = 10f; setTextColor(t.textSecondary); gravity = Gravity.CENTER })
                }
            }
            "speed" -> {
                val sv = SpeedometerView(context).apply {
                    style = SpeedometerView.STYLE_ARC
                    accentColor = t.accent
                    accentBrightColor = t.accentBright
                    secondaryColor = t.accentSecondary
                    trackColor = t.gaugeTrack
                    speedKmh = currentSpeed; compass = currentCompass
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                }
                miniSpeedView = sv; box.addView(sv)
            }
            else -> {
                box.gravity = Gravity.CENTER
                val iconType = when (card.id) {
                    "iptv" -> CockpitTileIconView.ICON_IPTV
                    "voice" -> CockpitTileIconView.SIDE_MIC
                    else -> CockpitTileIconView.ICON_MEDIA
                }
                val icSz = UiFactory.dp(context, 34f)
                box.addView(CockpitTileIconView(context).apply {
                    this.iconType = iconType
                    accentColor = t.accent
                    accentBrightColor = t.accentBright
                    secondaryColor = t.accentSecondary
                    layoutParams = LinearLayout.LayoutParams(icSz, icSz)
                })
                box.addView(TextView(context).apply { text = card.title; textSize = 12f; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.textPrimary); gravity = Gravity.CENTER; maxLines = 1 })
                box.addView(TextView(context).apply { text = card.subtitle; textSize = 9f; setTextColor(t.textSecondary); gravity = Gravity.CENTER; maxLines = 1 })
            }
        }
        if (editMode && realIdx >= 0) {
            val ctrl = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, UiFactory.dp(context, 3f), 0, 0) }
            listOf(
                smallChip("▲") { if (realIdx > 0) { Collections.swap(allCards, realIdx, realIdx - 1); prefs.dashboardCards = allCards; rebuildGrid() } },
                smallChip("▼") { if (realIdx < allCards.size - 1) { Collections.swap(allCards, realIdx, realIdx + 1); prefs.dashboardCards = allCards; rebuildGrid() } },
                smallChip(if (card.enabled) "Göster" else "Gizli") { card.enabled = !card.enabled; prefs.dashboardCards = allCards; rebuildGrid() }
            ).forEachIndexed { i, v ->
                ctrl.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (i > 0) marginStart = UiFactory.dp(context, 4f) })
            }
            box.addView(ctrl)
        }
        return box
    }

    private fun smallChip(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label; textSize = 9.5f; setTextColor(currentTheme.textPrimary)
        setPadding(UiFactory.dp(context, 6f), UiFactory.dp(context, 2f), UiFactory.dp(context, 6f), UiFactory.dp(context, 2f))
        background = UiFactory.glassCardBg(context, Color.parseColor("#CC0A0E16"), currentTheme.accent, 7f, 1f)
        setOnClickListener { onClick() }
    }

    private fun handleCardClick(id: String) {
        when (id) {
            "tv" -> onOpenScreen(AppScreen.TV)
            "iptv" -> onOpenScreen(AppScreen.IPTV)
            "radio" -> onOpenScreen(AppScreen.RADIO)
            "media" -> onOpenScreen(AppScreen.MEDIA)
            "youtube" -> onOpenScreen(AppScreen.YOUTUBE)
            "ym" -> onOpenScreen(AppScreen.YM)
            "map" -> onOpenScreen(AppScreen.MAP)
            "voice" -> onMicClick()
            "prayer" -> prayerData?.let { p ->
                val (n, d, _) = KapturApp.instance.prayerRepo.getNextPrayerCountdown(p)
                val summary = p.list().joinToString(" • ") { "${it.first} ${it.second}" }
                Toast.makeText(context, "$n: $d kaldı (${EzanMakams.labelFor(n)})\n$summary", Toast.LENGTH_LONG).show()
            }
            "weather" -> weatherData?.let {
                Toast.makeText(context, "${it.city}: ${it.tempC}°C ${it.condition} • Nem: %${it.humidity} • Rüzgar: ${it.windKmh} km/s", Toast.LENGTH_LONG).show()
            }
            "speed" -> onOpenScreen(AppScreen.MAP)
        }
    }
}
