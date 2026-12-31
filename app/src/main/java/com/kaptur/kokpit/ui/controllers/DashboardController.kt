package com.kaptur.kokpit.ui.controllers

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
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
import com.kaptur.kokpit.data.WeatherData
import com.kaptur.kokpit.service.EzanMakams
import com.kaptur.kokpit.service.PlaybackService
import com.kaptur.kokpit.ui.views.SpeedometerView
import com.kaptur.kokpit.ui.views.SpectrumView
import com.kaptur.kokpit.ui.views.UiFactory
import java.util.Collections

/**
 * Provides TWO independent views so MainActivity can place:
 * - LEFT  : Scrollable Cards Grid (all 6 prayer times visible, weather, IPTV, voice, speed!)
 * - RIGHT TOP : BIG Live Media Stage directly embedding LIVE TV / Radio Winamp / Media / YouTube / YM!
 */
class DashboardController(
    private val context: Context,
    private val onOpenScreen: (AppScreen) -> Unit,
    private val onMicClick: () -> Unit,
    private val onQuickNavigate: (String) -> Unit,
    private val getPlaybackService: () -> PlaybackService?,
    private val getLiveWebView: (isMusic: Boolean) -> View
) {
    private val prefs = KapturApp.instance.prefs
    private var editMode = false
    var activeHeroTab = "tv" // tv, radio, media, youtube, ym
        private set

    private var heroStage: LinearLayout? = null
    private var heroTabsBar: LinearLayout? = null
    private var heroContent: FrameLayout? = null
    private var gridContainer: GridLayout? = null
    private var editBar: LinearLayout? = null
    private var currentTheme: ThemePalette = com.kaptur.kokpit.data.Themes.byId(prefs.themeId)

    private var weatherData: WeatherData? = null
    private var prayerData: PrayerTimesData? = null
    private var currentSpeed: Float = 0f
    private var currentCompass: String = "K"
    private var currentStreet: String = "Konum aranıyor..."

    private var miniSpeedView: SpeedometerView? = null
    private var heroSpectrumView: SpectrumView? = null
    private var heroPlayerView: PlayerView? = null
    private var heroMediaLabel: TextView? = null

    /**
     * BIG Live Media Stage for TOP-RIGHT (TV, Radyo, Medya, YouTube, YM directly playable inline!)
     */
    fun createMediaStageView(theme: ThemePalette): View {
        currentTheme = theme
        val stage = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            background = UiFactory.glassCardBg(context, currentTheme.cardBg, currentTheme.accent, 14f, 1.4f)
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
        rebuildHero()
        return stage
    }

    /**
     * Scrollable Cards Grid for LEFT panel (Weather, Prayer Times with all 6 rows, IPTV, Voice, Speed, Map)
     */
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

    private fun rebuildHero() {
        val tabs = heroTabsBar ?: return
        val content = heroContent ?: return
        tabs.removeAllViews()
        content.removeAllViews()
        heroSpectrumView = null
        heroPlayerView = null
        heroMediaLabel = null

        heroStage?.background = UiFactory.glassCardBg(context, currentTheme.cardBg, currentTheme.accent, 14f, 1.4f)
        val tabItems = listOf(
            "tv" to "📺TV",
            "radio" to "📻Radyo",
            "media" to "🎬Medya",
            "youtube" to "▶YT",
            "ym" to "🎵YM"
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
                    text = if (svc?.currentIsVideo == true && svc.currentUrl.isNotBlank()) "📺 ${svc.currentTitle}" else "📺 Canlı TV (mola.m3u)"
                    textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                heroMediaLabel = lbl
                bar.addView(lbl)
                bar.addView(UiFactory.pillButton(context, "⛶ Liste", currentTheme, true) { onOpenScreen(AppScreen.TV) }.apply {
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
                    text = if (svc?.currentIsRadio == true && svc.currentUrl.isNotBlank()) "♪ ${svc.currentTitle} • ${SpectrumView.styleName(prefs.spectrumStyle)}" else "📻 ${SpectrumView.styleName(prefs.spectrumStyle)}"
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
                    primaryColor = currentTheme.accentSecondary
                    secondaryColor = currentTheme.accent
                    if (svc != null) attachAudioSession(svc.exoPlayer.audioSessionId)
                    isAnimating = svc?.exoPlayer?.isPlaying == true && svc.currentIsRadio
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                    setOnClickListener {
                        val nextName = cycleStyle()
                        prefs.spectrumStyle = visualizerStyle
                        heroMediaLabel?.text = "✦ $nextName (Dokun Değiştir)"
                    }
                }
                heroSpectrumView = spec
                wrap.addView(spec)
                content.addView(wrap)
            }
            "youtube" -> {
                // Directly embed the LIVE YouTube WebView right inside the home screen stage!
                val liveYt = getLiveWebView(false)
                (liveYt.parent as? ViewGroup)?.removeView(liveYt)
                content.addView(liveYt, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                addInlineExpandBtn(content, "⛶ Tam YouTube") { onOpenScreen(AppScreen.YOUTUBE) }
            }
            "ym" -> {
                // Directly embed the LIVE YouTube Müzik WebView right inside the home screen stage!
                val liveYm = getLiveWebView(true)
                (liveYm.parent as? ViewGroup)?.removeView(liveYm)
                content.addView(liveYm, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                addInlineExpandBtn(content, "⛶ Tam YM") { onOpenScreen(AppScreen.YM) }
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
                    text = "🎬 Yerel Medya"; textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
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

    fun updateTheme(theme: ThemePalette) {
        currentTheme = theme
        rebuildHero()
        rebuildEditBar()
        rebuildGrid()
    }

    fun updateWeather(data: WeatherData?) { weatherData = data; rebuildGrid() }
    fun updatePrayer(data: PrayerTimesData?) { prayerData = data; rebuildGrid() }
    fun updateLocation(speedKmh: Float, compass: String, street: String) {
        currentSpeed = speedKmh; currentCompass = compass; currentStreet = street
        miniSpeedView?.speedKmh = speedKmh; miniSpeedView?.compass = compass
    }

    fun updatePlaybackState(title: String, subtitle: String, isPlaying: Boolean, isVideo: Boolean) {
        heroSpectrumView?.isAnimating = isPlaying
        if (activeHeroTab != "youtube" && activeHeroTab != "ym") {
            heroMediaLabel?.text = "$title • $subtitle"
        }
        val svc = getPlaybackService()
        if ((activeHeroTab == "tv" || activeHeroTab == "media") && isVideo && svc != null && heroPlayerView != null) {
            if (heroPlayerView?.player != svc.exoPlayer) heroPlayerView?.player = svc.exoPlayer
        }
    }

    fun clearVideoPlayer() {
        heroPlayerView?.player = null
    }

    fun refreshLayout() { rebuildHero(); rebuildGrid() }

    private fun rebuildGrid() {
        val grid = gridContainer ?: return
        grid.removeAllViews()
        miniSpeedView = null
        // 1 crisp stacked column inside the narrow LEFT panel so ALL 6 prayer times & cards fit cleanly!
        grid.columnCount = if (currentTheme.id == "electric_blue") 3 else 1

        val heroIds = setOf("tv", "radio", "media", "youtube", "ym", "map")
        val cards = prefs.dashboardCards.toMutableList()
        val visibleCards = if (editMode) cards else cards.filter { it.enabled && it.id !in heroIds }
        val baseH = UiFactory.dp(context, if (currentTheme.id == "electric_blue") 68f else (86f * prefs.cardScale).coerceIn(70f, 120f))
        val margin = UiFactory.dp(context, 3f)

        visibleCards.forEach { card ->
            val realIdx = cards.indexOfFirst { it.id == card.id }
            // Give Namaz Vakitleri extra height so ALL 6 times are always visible!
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
            val topTint = when (card.id) {
                "weather" -> Color.parseColor("#D63A2B16")
                "prayer" -> Color.parseColor("#D6102920")
                "voice" -> t.accentSoft
                else -> t.cardBg
            }
            background = UiFactory.gradientCardBg(context, topTint, t.cardBg, if (card.id == "voice" || card.id == "prayer") t.accent else t.cardStroke, 13f)
            setOnLongClickListener { editMode = true; rebuildEditBar(); rebuildGrid(); true }
            setOnClickListener { if (!editMode) handleCardClick(card.id) }
        }
        when (card.id) {
            "weather" -> {
                box.gravity = Gravity.CENTER
                val w = weatherData
                box.addView(TextView(context).apply { text = w?.city ?: prefs.prayerCity; textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.accent); maxLines = 1 })
                box.addView(TextView(context).apply { text = if (w != null) "${w.emoji} ${w.tempC}°C" else "⛅ --°C"; textSize = 19f; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.textPrimary) })
                box.addView(TextView(context).apply { text = if (w != null) "${w.condition} • %${w.humidity}" else "Yükleniyor..."; textSize = 9.5f; setTextColor(t.textSecondary); maxLines = 1 })
            }
            "prayer" -> {
                val p = prayerData
                box.addView(TextView(context).apply { text = "🕌 NAMAZ"; textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.accent); gravity = Gravity.CENTER })
                if (p != null) {
                    val (nextName, diffStr, _) = KapturApp.instance.prayerRepo.getNextPrayerCountdown(p)
                    box.addView(TextView(context).apply {
                        text = "$nextName: $diffStr"
                        textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.accentSecondary); gravity = Gravity.CENTER; maxLines = 1
                    })
                    box.addView(TextView(context).apply {
                        text = EzanMakams.labelFor(nextName)
                        textSize = 8.5f; setTextColor(t.textSecondary); gravity = Gravity.CENTER; maxLines = 1
                    })
                    val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
                    for ((name, time) in p.list()) {
                        val isNext = name == nextName
                        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                        row.addView(TextView(context).apply {
                            text = name; textSize = 9.5f; typeface = if (isNext) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                            setTextColor(if (isNext) t.accent else t.textSecondary); layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        })
                        row.addView(TextView(context).apply { text = time; textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(if (isNext) t.accent else t.textPrimary) })
                        rows.addView(row)
                    }
                    box.addView(rows)
                } else {
                    box.addView(TextView(context).apply { text = "Yükleniyor..."; textSize = 10f; setTextColor(t.textSecondary); gravity = Gravity.CENTER })
                }
            }
            "speed" -> {
                val sv = SpeedometerView(context).apply {
                    style = SpeedometerView.STYLE_ARC; accentColor = t.accent; secondaryColor = t.accentSecondary
                    speedKmh = currentSpeed; compass = currentCompass
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                }
                miniSpeedView = sv; box.addView(sv)
            }
            else -> {
                box.gravity = Gravity.CENTER
                box.addView(TextView(context).apply { text = card.icon; textSize = 20f; gravity = Gravity.CENTER })
                box.addView(TextView(context).apply { text = card.title; textSize = 12f; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.textPrimary); gravity = Gravity.CENTER; maxLines = 1 })
                box.addView(TextView(context).apply { text = card.subtitle; textSize = 9f; setTextColor(t.textSecondary); gravity = Gravity.CENTER; maxLines = 1 })
            }
        }
        if (editMode && realIdx >= 0) {
            val ctrl = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, UiFactory.dp(context, 3f), 0, 0) }
            listOf(
                smallChip("▲") { if (realIdx > 0) { Collections.swap(allCards, realIdx, realIdx - 1); prefs.dashboardCards = allCards; rebuildGrid() } },
                smallChip("▼") { if (realIdx < allCards.size - 1) { Collections.swap(allCards, realIdx, realIdx + 1); prefs.dashboardCards = allCards; rebuildGrid() } },
                smallChip(if (card.enabled) "👁" else "🚫") { card.enabled = !card.enabled; prefs.dashboardCards = allCards; rebuildGrid() }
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
            "tv" -> { activeHeroTab = "tv"; rebuildHero() }
            "iptv" -> onOpenScreen(AppScreen.IPTV)
            "radio" -> { activeHeroTab = "radio"; rebuildHero() }
            "media" -> { activeHeroTab = "media"; rebuildHero() }
            "youtube" -> { activeHeroTab = "youtube"; rebuildHero() }
            "ym" -> { activeHeroTab = "ym"; rebuildHero() }
            "map" -> onOpenScreen(AppScreen.MAP)
            "voice" -> onMicClick()
            "prayer" -> prayerData?.let { p ->
                val (n, d, _) = KapturApp.instance.prayerRepo.getNextPrayerCountdown(p)
                Toast.makeText(context, "$n: $d kaldı • ${EzanMakams.labelFor(n)}", Toast.LENGTH_LONG).show()
            }
            "weather" -> weatherData?.let { Toast.makeText(context, "${it.city}: ${it.tempC}°C ${it.condition}", Toast.LENGTH_LONG).show() }
            "speed" -> onOpenScreen(AppScreen.MAP)
        }
    }
}
