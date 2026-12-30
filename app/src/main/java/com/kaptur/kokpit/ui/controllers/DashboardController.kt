package com.kaptur.kokpit.ui.controllers

import android.content.Context
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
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
import com.kaptur.kokpit.ui.views.DynamicVectorNavCardView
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
    private val controlWebMedia: (isMusic: Boolean, action: String) -> Unit
) {
    private val prefs = KapturApp.instance.prefs
    private var editMode = false
    var activeHeroTab = "vector" // vector, tv, radio, media, youtube, ym
        private set

    // Dynamic Cockpit Home references
    private var cockpitRoot: LinearLayout? = null
    private var vectorMediaStage: DynamicVectorMediaStageView? = null
    private var vectorNavCard: DynamicVectorNavCardView? = null
    private var inlineStageFrame: FrameLayout? = null
    private var inlineLiveContainer: FrameLayout? = null
    private var inlineModeBadge: TextView? = null
    private var bottomTilesHost: LinearLayout? = null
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

        if (isLandscape) {
            heroWrap.addView(mediaFrame, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = UiFactory.dp(context, 4f)
            })
            heroWrap.addView(navFrame, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = UiFactory.dp(context, 4f)
            })
        } else {
            heroWrap.addView(mediaFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.52f).apply {
                bottomMargin = UiFactory.dp(context, 5f)
            })
            heroWrap.addView(navFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.48f))
        }
        root.addView(heroWrap)

        // Glowing metallic copper/accent horizontal divider
        val div = UiFactory.glowDividerH(context, theme)
        div.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiFactory.dp(context, 2.5f)).apply {
            val m = UiFactory.dp(context, 6f)
            setMargins(m, UiFactory.dp(context, 4f), m, UiFactory.dp(context, 4f))
        }
        root.addView(div)

        // Bottom tiles host: compact editor entry plus responsive 8/4-column card grid.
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
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiFactory.dp(context, 28f)
            )
            setPadding(UiFactory.dp(context, 2f), 0, UiFactory.dp(context, 2f), UiFactory.dp(context, 2f))
        }
        editorBar.addView(TextView(context).apply {
            text = "Kartlar"
            textSize = 9f
            setTextColor(theme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        editorBar.addView(UiFactory.pillButton(context, "Kartları Düzenle", theme) {
            showCockpitCardEditor()
        }.apply {
            textSize = 9f
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 3f), UiFactory.dp(context, 8f), UiFactory.dp(context, 3f))
        })
        tilesHost.addView(editorBar)
        rebuildBottomTiles(isLandscape)
        root.addView(tilesHost)

        syncVectorHeroState()
        return root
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
                Gravity.TOP or Gravity.END
            ).apply { setMargins(0, UiFactory.dp(context, 6f), UiFactory.dp(context, 6f), 0) }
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
        renderInlineMode(mode)
    }

    private fun renderInlineMode(mode: String) {
        val vStage = vectorMediaStage ?: return
        val liveBox = inlineLiveContainer ?: return
        liveBox.removeAllViews()
        heroPlayerView = null
        heroSpectrumView = null
        homeInlineTitle = null

        if (mode == "vector") {
            liveBox.visibility = View.GONE
            vStage.visibility = View.VISIBLE
            inlineModeBadge?.text = "Canlı"
            return
        }

        vStage.visibility = View.GONE
        liveBox.visibility = View.VISIBLE
        inlineModeBadge?.text = "Kokpit"
        val svc = getPlaybackService()

        when (mode) {
            "tv" -> {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                }
                val pv = PlayerView(context).apply {
                    useController = false
                    keepScreenOn = true
                    player = if (svc?.currentIsVideo == true) svc.exoPlayer else null
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.66f)
                }
                heroPlayerView = pv
                row.addView(pv)
                row.addView(buildHomeMediaInfoPanel("tv", svc?.currentTitle ?: "Canlı Yayın", false))
                liveBox.addView(row)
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
                    visualizerStyle = prefs.spectrumStyle
                    primaryColor = currentTheme.accentBright
                    secondaryColor = currentTheme.accent
                    if (svc != null) attachAudioSession(svc.exoPlayer.audioSessionId)
                    isAnimating = svc?.exoPlayer?.isPlaying == true
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                    setOnClickListener {
                        cycleStyle()
                        prefs.spectrumStyle = visualizerStyle
                    }
                }
                heroSpectrumView = spec
                wrap.addView(spec)
                liveBox.addView(wrap)
            }
            "youtube", "ym" -> {
                val web = getLiveWebView(mode == "ym")
                (web.parent as? ViewGroup)?.removeView(web)
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                }
                row.addView(web, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.66f))
                row.addView(buildHomeMediaInfoPanel(mode, if (mode == "ym") "YouTube Müzik" else "YouTube", true))
                liveBox.addView(row)
            }
            else -> {
                liveBox.visibility = View.GONE
                vStage.visibility = View.VISIBLE
                activeHeroTab = "vector"
            }
        }
    }

    private fun buildHomeMediaInfoPanel(mode: String, title: String, isWeb: Boolean): View {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(UiFactory.dp(context, 5f), UiFactory.dp(context, 4f), UiFactory.dp(context, 5f), UiFactory.dp(context, 4f))
            setBackgroundColor(Color.parseColor("#E6070B12"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.34f)
        }
        val label = TextView(context).apply {
            text = title
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(currentTheme.accentBright)
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        homeInlineTitle = label
        panel.addView(label)
        val spectrum = SpectrumView(context).apply {
            visualizerStyle = prefs.spectrumStyle
            primaryColor = currentTheme.accentBright
            secondaryColor = currentTheme.accent
            getPlaybackService()?.let { attachAudioSession(it.exoPlayer.audioSessionId) }
            isAnimating = getPlaybackService()?.exoPlayer?.isPlaying == true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        heroSpectrumView = spectrum
        panel.addView(spectrum)
        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun addControl(label: String, action: String) {
            controls.addView(UiFactory.pillButton(context, label, currentTheme, true) {
                if (isWeb) controlWebMedia(mode == "ym", action)
                else when (action) {
                    "prev" -> getPlaybackService()?.skipPrev()
                    "toggle" -> getPlaybackService()?.togglePlayPause()
                    "next" -> getPlaybackService()?.skipNext()
                }
            }.apply {
                textSize = 10f
                setPadding(UiFactory.dp(context, 5f), UiFactory.dp(context, 4f), UiFactory.dp(context, 5f), UiFactory.dp(context, 4f))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        addControl("⏮", "prev")
        addControl("⏯", "toggle")
        addControl("⏭", "next")
        panel.addView(controls)
        return panel
    }

    private fun buildCockpitNavFrame(theme: ThemePalette): FrameLayout {
        val frame = FrameLayout(context).apply {
            background = UiFactory.beveledPanelBg(context, theme, radiusDp = 16f, strokeDp = 1.8f)
            val pad = UiFactory.dp(context, 3f)
            setPadding(pad, pad, pad, pad)
            setOnClickListener { onOpenScreen(AppScreen.MAP) }
        }
        val nav = DynamicVectorNavCardView(context).apply {
            this.theme = theme
            bearingDeg = currentBearing
            streetName = currentStreet
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { onOpenScreen(AppScreen.MAP) }
        }
        vectorNavCard = nav
        frame.addView(nav)
        return frame
    }

    private fun rebuildBottomTiles(isLandscape: Boolean) {
        val host = bottomTilesHost ?: return
        if (host.childCount > 1) host.removeViews(1, host.childCount - 1)
        weatherCardViews = null
        prayerCardViews = null

        val gap = UiFactory.dp(context, 5f)
        val specs = cockpitTileSpecs()
        val configById = prefs.dashboardCards.associateBy { it.id }
        val visibleSpecs = specs.filter { configById[it.id]?.enabled != false }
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

    private fun showCockpitCardEditor() {
        val specs = cockpitTileSpecs()
        val savedCards = prefs.dashboardCards.map { it.copy() }
        val defaults = prefs.defaultDashboardCards().associateBy { it.id }
        val drafts = specs.associate { spec ->
            val base = savedCards.firstOrNull { it.id == spec.id } ?: defaults[spec.id]
                ?: DashboardCardConfig(spec.id, spec.title, spec.subtitle, spec.iconType)
            spec.id to base.copy()
        }.toMutableMap()

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 18f), UiFactory.dp(context, 4f), UiFactory.dp(context, 18f), UiFactory.dp(context, 4f))
        }
        specs.forEach { spec ->
            val draft = drafts.getValue(spec.id)
            val section = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, UiFactory.dp(context, 5f), 0, UiFactory.dp(context, 5f))
            }
            section.addView(CheckBox(context).apply {
                text = spec.title
                textSize = 14f
                setTextColor(currentTheme.textPrimary)
                isChecked = draft.enabled
                setOnCheckedChangeListener { _, checked -> draft.enabled = checked }
            })
            val controls = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(UiFactory.dp(context, 34f), 0, 0, 0)
            }
            val spanButton = smallChip(if (draft.span >= 2) "Geniş" else "Normal") {}.apply {
                setOnClickListener {
                    draft.span = if (draft.span >= 2) 1 else 2
                    text = if (draft.span >= 2) "Geniş" else "Normal"
                }
            }
            val heightButton = smallChip(if (draft.heightScale >= 2) "Yüksek" else "Normal yükseklik") {}.apply {
                setOnClickListener {
                    draft.heightScale = if (draft.heightScale >= 2) 1 else 2
                    text = if (draft.heightScale >= 2) "Yüksek" else "Normal yükseklik"
                }
            }
            controls.addView(spanButton)
            controls.addView(heightButton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = UiFactory.dp(context, 8f) })
            section.addView(controls)
            content.addView(section)
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(content)
        }
        AlertDialog.Builder(context)
            .setTitle("Kartları Düzenle")
            .setView(scroll)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Kaydet") { _, _ ->
                val updated = savedCards.toMutableList()
                specs.forEach { spec ->
                    val draft = drafts.getValue(spec.id).copy()
                    val index = updated.indexOfFirst { it.id == spec.id }
                    if (index >= 0) updated[index] = draft else updated.add(draft)
                }
                prefs.dashboardCards = updated
                rebuildBottomTiles(lastIsLandscape)
            }
            .show()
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
            setOnClickListener { spec.onClick() }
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
        return box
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
            if (title.isNotBlank() && title != "Radyom Hazır") {
                vStage.radioLabel = if (svc?.currentIsVideo == true) "Canlı TV" else title
                val freqMatch = Regex("""\d{2,3}\.\d""").find(title)
                vStage.radioFreq = if (freqMatch != null) "${freqMatch.value} MHz" else if (playing) "CANLI" else "Hazır"
            } else {
                vStage.radioLabel = "Radyo"
                vStage.radioFreq = "89.5 MHz"
            }
        }
        vectorNavCard?.let {
            it.theme = currentTheme
            it.bearingDeg = currentBearing
            it.streetName = currentStreet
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
        rebuildHero()
    }

    fun setHomeWebMediaMode(mode: String) {
        activeHeroTab = if (mode == "youtube" || mode == "ym") mode else "vector"
    }

    private fun rebuildHero() {
        val tabs = heroTabsBar ?: return
        val content = heroContent ?: return
        tabs.removeAllViews()
        content.removeAllViews()
        heroSpectrumView = null
        heroPlayerView = null
        heroMediaLabel = null

        heroStage?.background = UiFactory.beveledPanelBg(context, currentTheme, 14f, 1.4f)
        val tabItems = listOf(
            "tv" to "TV",
            "radio" to "Radyo",
            "media" to "Medya",
            "youtube" to "YT",
            "ym" to "YM"
        )
        tabItems.forEachIndexed { idx, (id, label) ->
            val pill = UiFactory.pillButton(context, label, currentTheme, highlighted = (activeHeroTab == id)) {
                activeHeroTab = id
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
                bar.addView(UiFactory.pillButton(context, "Liste", currentTheme, true) { onOpenScreen(AppScreen.TV) }.apply {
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
                    text = if (svc != null && svc.currentIsRadio && svc.currentUrl.isNotBlank()) "${svc.currentTitle} • ${SpectrumView.styleName(prefs.spectrumStyle)}" else SpectrumView.styleName(prefs.spectrumStyle)
                    textSize = 10.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(currentTheme.accentSecondary); maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                heroMediaLabel = lbl
                topRow.addView(lbl)
                topRow.addView(UiFactory.pillButton(context, "Liste", currentTheme, true) { onOpenScreen(AppScreen.RADIO) }.apply {
                    textSize = 10f; setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 3f), UiFactory.dp(context, 8f), UiFactory.dp(context, 3f))
                })
                wrap.addView(topRow)

                val spec = SpectrumView(context).apply {
                    visualizerStyle = prefs.spectrumStyle
                    primaryColor = currentTheme.accentBright
                    secondaryColor = currentTheme.accent
                    if (svc != null) attachAudioSession(svc.exoPlayer.audioSessionId)
                    isAnimating = svc != null && svc.exoPlayer.isPlaying && svc.currentIsRadio
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                    setOnClickListener {
                        val nextName = cycleStyle()
                        prefs.spectrumStyle = visualizerStyle
                        heroMediaLabel?.text = "$nextName (Dokun Değiştir)"
                    }
                }
                heroSpectrumView = spec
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
                bar.addView(UiFactory.pillButton(context, "Dosyalar", currentTheme, true) { onOpenScreen(AppScreen.MEDIA) }.apply {
                    textSize = 10f; setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 3f), UiFactory.dp(context, 8f), UiFactory.dp(context, 3f))
                })
                content.addView(bar)
            }
        }
    }

    private fun addInlineExpandBtn(content: FrameLayout, label: String, onClick: () -> Unit) {
        val btn = UiFactory.pillButton(context, label, currentTheme, true, onClick).apply {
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
        vectorNavCard?.theme = theme
        inlineStageFrame?.background = UiFactory.beveledPanelBg(context, theme, radiusDp = 16f, strokeDp = 1.8f)
        (vectorNavCard?.parent as? View)?.background = UiFactory.beveledPanelBg(context, theme, radiusDp = 16f, strokeDp = 1.8f)
        inlineModeBadge?.setTextColor(theme.accentBright)
        inlineModeBadge?.background = UiFactory.glassCardBg(context, Color.parseColor("#99090604"), UiFactory.withAlpha(theme.accent, 180), 10f, 1f)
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
        vectorNavCard?.bearingDeg = bearing
        vectorNavCard?.streetName = street
    }

    fun updatePlaybackState(title: String, subtitle: String, isPlaying: Boolean, isVideo: Boolean) {
        currentPlayingTitle = title
        currentPlayingSub = subtitle
        currentIsPlaying = isPlaying
        heroSpectrumView?.isAnimating = isPlaying
        if (title.isNotBlank() && activeHeroTab != "youtube" && activeHeroTab != "ym") {
            heroMediaLabel?.text = if (subtitle.isNotBlank()) "$title • $subtitle" else title
            homeInlineTitle?.text = title
        }
        val svc = getPlaybackService()
        if ((activeHeroTab == "tv" || activeHeroTab == "media") && isVideo && svc != null && heroPlayerView != null) {
            if (heroPlayerView?.player != svc.exoPlayer) heroPlayerView?.player = svc.exoPlayer
        }
        if (svc != null && heroSpectrumView != null) {
            heroSpectrumView?.attachAudioSession(svc.exoPlayer.audioSessionId)
        }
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
