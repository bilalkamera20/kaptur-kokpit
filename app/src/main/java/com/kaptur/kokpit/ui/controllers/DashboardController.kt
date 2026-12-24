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
 * Dashboard with a WIDE TOP MEDIA STAGE (TV | Radyo | Medya | YouTube | YM)
 * and customizable cards grid BELOW (Hava Durumu, Namaz Vakitleri, Harita, Sesli Komut, Hız, IPTV).
 */
class DashboardController(
    private val context: Context,
    private val onOpenScreen: (AppScreen) -> Unit,
    private val onMicClick: () -> Unit,
    private val onQuickNavigate: (String) -> Unit,
    private val getPlaybackService: () -> PlaybackService?
) {
    private val prefs = KapturApp.instance.prefs
    private var editMode = false
    private var activeHeroTab = "tv" // tv, radio, media, youtube, ym
    private var rootScroll: ScrollView? = null
    private var heroStage: LinearLayout? = null
    private var heroTabsBar: LinearLayout? = null
    private var heroContent: FrameLayout? = null
    private var gridContainer: GridLayout? = null
    private var editBar: LinearLayout? = null
    private var currentTheme: ThemePalette = com.kaptur.kokpit.data.Themes.byId(prefs.themeId)
    private var webMediaViewProvider: ((Boolean) -> View)? = null

    private var weatherData: WeatherData? = null
    private var prayerData: PrayerTimesData? = null
    private var currentSpeed: Float = 0f
    private var currentCompass: String = "K"
    private var currentStreet: String = "Konum aranıyor..."

    private var miniSpeedView: SpeedometerView? = null
    private var heroSpectrumView: SpectrumView? = null
    private var heroPlayerView: PlayerView? = null
    private var heroMediaLabel: TextView? = null

    fun setWebMediaViewProvider(provider: (Boolean) -> View) {
        webMediaViewProvider = provider
    }

    fun createView(theme: ThemePalette): View {
        currentTheme = theme
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 4f), UiFactory.dp(context, 8f), UiFactory.dp(context, 4f))
        }

        // Scrollable dashboard: Top wide media hero stage + customizable cards grid below
        rootScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val inner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // 1. TOP WIDE MEDIA STAGE (TV, Radyo, Medya, YouTube, YM)
        heroStage = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiFactory.dp(context, (186f * prefs.cardScale).coerceIn(150f, 250f))
            ).apply {
                bottomMargin = UiFactory.dp(context, 8f)
            }
            background = UiFactory.glassCardBg(context, currentTheme.cardBg, currentTheme.accent, 18f, 1.4f)
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 7f), UiFactory.dp(context, 8f), UiFactory.dp(context, 8f))
        }
        heroTabsBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, UiFactory.dp(context, 6f))
        }
        heroContent = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            background = UiFactory.glassCardBg(context, Color.parseColor("#B8060A12"), currentTheme.cardStroke, 14f, 1f)
        }
        heroStage?.addView(heroTabsBar)
        heroStage?.addView(heroContent)
        inner.addView(heroStage)

        // 2. Edit bar
        editBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 2f), 0, UiFactory.dp(context, 2f), UiFactory.dp(context, 4f))
        }
        inner.addView(editBar)

        // 3. CARDS BELOW
        gridContainer = GridLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        inner.addView(gridContainer)
        rootScroll?.addView(inner)
        outer.addView(rootScroll)

        rebuildHero()
        rebuildEditBar()
        rebuildGrid()
        return outer
    }


    /**
     * Wide automotive cockpit: cards stay in the left column; media controls and
     * the live map share the right column. The map is kept below the media stage.
     */
    fun createCockpitView(theme: ThemePalette, mapView: View): View {
        createView(theme)
        val hero = heroStage ?: return createView(theme)
        val edit = editBar ?: return createView(theme)
        val grid = gridContainer ?: return createView(theme)
        val oldParent = hero.parent as? ViewGroup
        oldParent?.removeView(hero)
        (edit.parent as? ViewGroup)?.removeView(edit)
        (grid.parent as? ViewGroup)?.removeView(grid)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(UiFactory.dp(context, 5f), UiFactory.dp(context, 3f), UiFactory.dp(context, 5f), UiFactory.dp(context, 3f))
        }
        val leftScroll = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.44f)
        }
        val leftContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        leftContent.addView(edit)
        leftContent.addView(grid)
        leftScroll.addView(leftContent)

        val right = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.56f)
            setPadding(UiFactory.dp(context, 5f), 0, 0, 0)
        }
        hero.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.44f
        ).apply { bottomMargin = UiFactory.dp(context, 6f) }
        right.addView(hero)
        right.addView(mapView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.56f
        ))
        root.addView(leftScroll)
        root.addView(right)
        return root
    }

    private fun rebuildHero() {
        val tabs = heroTabsBar ?: return
        val content = heroContent ?: return
        tabs.removeAllViews()
        content.removeAllViews()
        heroSpectrumView = null
        heroPlayerView = null
        heroMediaLabel = null

        heroStage?.background = UiFactory.glassCardBg(context, currentTheme.cardBg, currentTheme.accent, 18f, 1.4f)
        val tabItems = listOf(
            "tv" to "📺 TV",
            "radio" to "📻 Radyo",
            "media" to "🎬 Medya",
            "youtube" to "▶️ YouTube",
            "ym" to "🎵 YM"
        )
        tabItems.forEachIndexed { idx, (id, label) ->
            val pill = UiFactory.pillButton(context, label, currentTheme, highlighted = (activeHeroTab == id)) {
                activeHeroTab = id
                rebuildHero()
            }.apply {
                textSize = 11f
                setPadding(UiFactory.dp(context, 6f), UiFactory.dp(context, 5f), UiFactory.dp(context, 6f), UiFactory.dp(context, 5f))
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (idx > 0) lp.marginStart = UiFactory.dp(context, 4f)
            tabs.addView(pill, lp)
        }

        val svc = getPlaybackService()
        when (activeHeroTab) {
            "tv" -> {
                val pv = PlayerView(context).apply {
                    useController = false
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                    visibility = if (svc != null && svc.currentIsVideo && svc.exoPlayer.isPlaying) View.VISIBLE else View.GONE
                    if (svc != null && svc.currentIsVideo) player = svc.exoPlayer
                }
                heroPlayerView = pv
                content.addView(pv)
                val info = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(UiFactory.dp(context, 12f), UiFactory.dp(context, 10f), UiFactory.dp(context, 12f), UiFactory.dp(context, 10f))
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                    setOnClickListener { onOpenScreen(AppScreen.TV) }
                }
                val lbl = TextView(context).apply {
                    text = if (svc?.currentIsVideo == true && svc.currentUrl.isNotBlank()) "📺 ${svc.currentTitle} • Canlı" else "📺 Canlı TV • mola.m3u (8900+ kanal)"
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                }
                heroMediaLabel = lbl
                info.addView(lbl)
                info.addView(TextView(context).apply {
                    text = "Üstte geniş yayın & altta kaydırmalı liste için dokunun"
                    textSize = 11f
                    setTextColor(currentTheme.textSecondary)
                    gravity = Gravity.CENTER
                })
                content.addView(info)
            }
            "radio" -> {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(UiFactory.dp(context, 12f), UiFactory.dp(context, 8f), UiFactory.dp(context, 12f), UiFactory.dp(context, 8f))
                    setOnClickListener { onOpenScreen(AppScreen.RADIO) }
                }
                val spec = SpectrumView(context).apply {
                    visualizerStyle = prefs.spectrumStyle
                    primaryColor = currentTheme.accentSecondary
                    secondaryColor = currentTheme.accent
                    isAnimating = svc?.exoPlayer?.isPlaying == true && svc.currentIsRadio
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.55f)
                    setOnClickListener {
                        val name = cycleStyle()
                        prefs.spectrumStyle = visualizerStyle
                        heroMediaLabel?.text = "Stil: $name"
                    }
                }
                heroSpectrumView = spec
                val right = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.45f)
                    setPadding(UiFactory.dp(context, 10f), 0, 0, 0)
                }
                right.addView(TextView(context).apply {
                    text = if (svc?.currentIsRadio == true && svc.currentUrl.isNotBlank()) "♪ ${svc.currentTitle}" else "📻 Canlı Radyo"
                    textSize = 14.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                })
                val lbl = TextView(context).apply {
                    text = "Winamp spektrum • Dokun değiştir"
                    textSize = 10.5f; setTextColor(currentTheme.textSecondary); gravity = Gravity.CENTER
                }
                heroMediaLabel = lbl
                right.addView(lbl)
                right.addView(spaceV(6f))
                right.addView(UiFactory.pillButton(context, "Radyoyu Aç", currentTheme, true) { onOpenScreen(AppScreen.RADIO) })
                row.addView(spec)
                row.addView(right)
                content.addView(row)
            }
            "media" -> buildHeroAction(content, "🎬 Yerel Medya & Klipler", "Cihazınızdaki müzik ve videoları reklamsız oynatın", "Medyayı Aç") { onOpenScreen(AppScreen.MEDIA) }
            "youtube" -> {
                val embedded = webMediaViewProvider?.invoke(false)
                if (embedded != null) {
                    (embedded.parent as? ViewGroup)?.removeView(embedded)
                    content.addView(embedded, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                    ))
                } else buildHeroAction(content, "▶️ YouTube", "Kendi Google üyeliğinizle giriş yapıp izleyin", "YouTube'u Aç") { onOpenScreen(AppScreen.YOUTUBE) }
            }
            "ym" -> {
                val embedded = webMediaViewProvider?.invoke(true)
                if (embedded != null) {
                    (embedded.parent as? ViewGroup)?.removeView(embedded)
                    content.addView(embedded, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                    ))
                } else buildHeroAction(content, "🎵 YouTube Müzik (YM)", "Kendi listeleriniz ve Premium hesabınızla müzik dinleyin", "YM'yi Aç") { onOpenScreen(AppScreen.YM) }
            }
        }
    }

    private fun buildHeroAction(content: FrameLayout, title: String, sub: String, btnText: String, onClick: () -> Unit) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(UiFactory.dp(context, 14f), UiFactory.dp(context, 10f), UiFactory.dp(context, 14f), UiFactory.dp(context, 10f))
            setOnClickListener { onClick() }
        }
        box.addView(TextView(context).apply { text = title; textSize = 16f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER })
        box.addView(TextView(context).apply { text = sub; textSize = 11.5f; setTextColor(currentTheme.textSecondary); gravity = Gravity.CENTER; setPadding(0, UiFactory.dp(context, 3f), 0, UiFactory.dp(context, 8f)) })
        box.addView(UiFactory.pillButton(context, btnText, currentTheme, true) { onClick() })
        content.addView(box)
    }

    private fun rebuildEditBar() {
        val bar = editBar ?: return
        bar.removeAllViews()
        val hint = TextView(context).apply {
            text = if (editMode) "Kartları taşı (◀ ▶), boyutlandır (⤢) veya gizle" else "Alt Kartlar • Uzun basarak düzenleyin"
            textSize = 11f
            setTextColor(currentTheme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        bar.addView(hint)
        bar.addView(UiFactory.pillButton(
            context,
            if (editMode) "✓ Bitti" else "⊞ Kartları Düzenle",
            currentTheme,
            highlighted = editMode
        ) {
            editMode = !editMode
            rebuildEditBar()
            rebuildGrid()
        })
        if (editMode) {
            val btnReset = UiFactory.pillButton(context, "↺", currentTheme) {
                prefs.resetDashboardCards()
                Toast.makeText(context, "Kart düzeni sıfırlandı", Toast.LENGTH_SHORT).show()
                rebuildGrid()
            }
            bar.addView(btnReset, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = UiFactory.dp(context, 6f)
            })
        }
    }

    fun updateTheme(theme: ThemePalette) {
        currentTheme = theme
        rebuildHero()
        rebuildEditBar()
        rebuildGrid()
    }

    fun updateWeather(data: WeatherData?) {
        weatherData = data
        rebuildGrid()
    }

    fun updatePrayer(data: PrayerTimesData?) {
        prayerData = data
        rebuildGrid()
    }

    fun updateLocation(speedKmh: Float, compass: String, street: String) {
        currentSpeed = speedKmh
        currentCompass = compass
        currentStreet = street
        miniSpeedView?.speedKmh = speedKmh
        miniSpeedView?.compass = compass
    }

    fun updatePlaybackState(title: String, subtitle: String, isPlaying: Boolean, isVideo: Boolean) {
        heroSpectrumView?.isAnimating = isPlaying
        heroMediaLabel?.text = "$title • $subtitle"
        val svc = getPlaybackService()
        if (activeHeroTab == "tv" && isVideo && isPlaying && svc != null && heroPlayerView != null) {
            heroPlayerView?.visibility = View.VISIBLE
            if (heroPlayerView?.player != svc.exoPlayer) heroPlayerView?.player = svc.exoPlayer
        }
    }

    fun refreshLayout() {
        rebuildHero()
        rebuildGrid()
    }

    private fun rebuildGrid() {
        val grid = gridContainer ?: return
        grid.removeAllViews()
        miniSpeedView = null

        val dm = context.resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val colCount = when {
            widthDp >= 860f -> 4
            widthDp >= 600f -> 3
            else -> 2
        }
        grid.columnCount = colCount

        // Hide the 5 big hero modules from the lower grid unless user enters Edit mode
        val heroIds = setOf("tv", "radio", "media", "youtube", "ym")
        val cards = prefs.dashboardCards.toMutableList()
        val visibleCards = if (editMode) cards else cards.filter { it.enabled && it.id !in heroIds }
        val cardBaseH = UiFactory.dp(context, (112f * prefs.cardScale).coerceIn(88f, 158f))
        val margin = UiFactory.dp(context, 4f)

        visibleCards.forEach { card ->
            val realIdx = cards.indexOfFirst { it.id == card.id }
            val span = card.span.coerceIn(1, colCount)
            val heightPx = if (card.heightScale > 1) (cardBaseH * 1.48f).toInt() else cardBaseH

            val cardView = buildCard(card, cards, realIdx)
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = heightPx
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, span, span.toFloat())
                rowSpec = GridLayout.spec(GridLayout.UNDEFINED)
                setMargins(margin, margin, margin, margin)
            }
            cardView.layoutParams = params
            grid.addView(cardView)
        }
    }

    private fun buildCard(card: DashboardCardConfig, allCards: MutableList<DashboardCardConfig>, realIdx: Int): View {
        val t = currentTheme
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 10f), UiFactory.dp(context, 9f), UiFactory.dp(context, 10f), UiFactory.dp(context, 9f))
            alpha = if (card.enabled) 1f else 0.45f
            val topTint = when (card.id) {
                "weather" -> Color.parseColor("#D63A2B16")
                "prayer" -> Color.parseColor("#D6102920")
                "voice" -> t.accentSoft
                else -> t.cardBg
            }
            background = UiFactory.gradientCardBg(context, topTint, t.cardBg, if (card.id == "voice" || card.id == "prayer") t.accent else t.cardStroke, 16f)
            setOnLongClickListener {
                editMode = true; rebuildEditBar(); rebuildGrid(); true
            }
            setOnClickListener { if (!editMode) handleCardClick(card.id) }
        }

        when (card.id) {
            "weather" -> buildWeatherContent(box, t)
            "prayer" -> buildPrayerContent(box, t)
            "speed" -> buildSpeedContent(box, t)
            "map" -> buildMapPreviewContent(box, t)
            else -> {
                box.gravity = Gravity.CENTER
                box.addView(TextView(context).apply { text = card.icon; textSize = 24f * prefs.textScale; gravity = Gravity.CENTER })
                box.addView(TextView(context).apply { text = card.title; textSize = 13.5f * prefs.textScale; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.textPrimary); gravity = Gravity.CENTER })
                box.addView(TextView(context).apply { text = card.subtitle; textSize = 10f * prefs.textScale; setTextColor(t.textSecondary); gravity = Gravity.CENTER; maxLines = 1 })
            }
        }

        if (editMode && realIdx >= 0) {
            val ctrl = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, UiFactory.dp(context, 4f), 0, 0)
            }
            listOf(
                smallChip("◀") { if (realIdx > 0) { Collections.swap(allCards, realIdx, realIdx - 1); prefs.dashboardCards = allCards; rebuildGrid() } },
                smallChip("▶") { if (realIdx < allCards.size - 1) { Collections.swap(allCards, realIdx, realIdx + 1); prefs.dashboardCards = allCards; rebuildGrid() } },
                smallChip(if (card.span > 1) "⤡" else "⤢") { card.span = if (card.span > 1) 1 else 2; prefs.dashboardCards = allCards; rebuildGrid() },
                smallChip(if (card.enabled) "👁" else "🚫") { card.enabled = !card.enabled; prefs.dashboardCards = allCards; rebuildGrid() }
            ).forEachIndexed { i, v ->
                ctrl.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    if (i > 0) marginStart = UiFactory.dp(context, 4f)
                })
            }
            box.addView(ctrl)
        }
        return box
    }

    private fun smallChip(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label; textSize = 10f; setTextColor(currentTheme.textPrimary)
        setPadding(UiFactory.dp(context, 6f), UiFactory.dp(context, 3f), UiFactory.dp(context, 6f), UiFactory.dp(context, 3f))
        background = UiFactory.glassCardBg(context, Color.parseColor("#CC0A0E16"), currentTheme.accent, 8f, 1f)
        setOnClickListener { onClick() }
    }

    private fun buildWeatherContent(box: LinearLayout, t: ThemePalette) {
        box.gravity = Gravity.CENTER
        val w = weatherData
        box.addView(TextView(context).apply { text = "HAVA • ${w?.city ?: prefs.prayerCity}"; textSize = 9.5f * prefs.textScale; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.accent) })
        box.addView(TextView(context).apply { text = if (w != null) "${w.emoji} ${w.tempC}°C" else "⛅ --°C"; textSize = 21f * prefs.textScale; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.textPrimary) })
        box.addView(TextView(context).apply { text = if (w != null) "${w.condition} • %${w.humidity}" else "Yükleniyor..."; textSize = 10f * prefs.textScale; setTextColor(t.textSecondary); gravity = Gravity.CENTER })
    }

    private fun buildPrayerContent(box: LinearLayout, t: ThemePalette) {
        val p = prayerData
        box.addView(TextView(context).apply { text = "🕌 NAMAZ VAKİTLERİ"; textSize = 9.5f * prefs.textScale; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.accent); gravity = Gravity.CENTER })
        if (p != null) {
            val (nextName, diffStr, _) = KapturApp.instance.prayerRepo.getNextPrayerCountdown(p)
            box.addView(TextView(context).apply {
                text = "$nextName: $diffStr (${EzanMakams.labelFor(nextName)})"
                textSize = 9.5f * prefs.textScale; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.accentSecondary); gravity = Gravity.CENTER; maxLines = 1
            })
            val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
            for ((name, time) in p.list()) {
                val isNext = name == nextName
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(TextView(context).apply {
                    text = name; textSize = 9.5f * prefs.textScale; typeface = if (isNext) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    setTextColor(if (isNext) t.accent else t.textSecondary); layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(TextView(context).apply { text = time; textSize = 9.5f * prefs.textScale; typeface = Typeface.DEFAULT_BOLD; setTextColor(if (isNext) t.accent else t.textPrimary) })
                rows.addView(row)
            }
            box.addView(rows)
        } else {
            box.addView(TextView(context).apply { text = "Yükleniyor..."; textSize = 10.5f; setTextColor(t.textSecondary); gravity = Gravity.CENTER })
        }
    }

    private fun buildSpeedContent(box: LinearLayout, t: ThemePalette) {
        box.gravity = Gravity.CENTER
        val sv = SpeedometerView(context).apply {
            style = SpeedometerView.STYLE_ARC; accentColor = t.accent; secondaryColor = t.accentSecondary
            speedKmh = currentSpeed; compass = currentCompass
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        miniSpeedView = sv
        box.addView(sv)
    }

    private fun buildMapPreviewContent(box: LinearLayout, t: ThemePalette) {
        box.gravity = Gravity.CENTER
        box.addView(TextView(context).apply { text = "🗺️ Harita"; textSize = 13.5f * prefs.textScale; typeface = Typeface.DEFAULT_BOLD; setTextColor(t.textPrimary) })
        box.addView(TextView(context).apply { text = currentStreet; textSize = 10f * prefs.textScale; setTextColor(t.textSecondary); maxLines = 1 })
        val q = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, UiFactory.dp(context, 4f), 0, 0) }
        q.addView(smallChip("🏠 Ev") { onQuickNavigate("home") })
        q.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, 5f), 1) })
        q.addView(smallChip("🚗 Araba") { onQuickNavigate("car") })
        box.addView(q)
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
                Toast.makeText(context, "$n: $d kaldı • ${EzanMakams.labelFor(n)}", Toast.LENGTH_LONG).show()
            }
            "weather" -> weatherData?.let {
                Toast.makeText(context, "${it.city}: ${it.tempC}°C ${it.condition}", Toast.LENGTH_LONG).show()
            }
            "speed" -> onOpenScreen(AppScreen.MAP)
        }
    }

    private fun spaceV(dpVal: Float) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, UiFactory.dp(context, dpVal))
    }
}
