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
import com.kaptur.kokpit.service.PlaybackService
import com.kaptur.kokpit.ui.views.SpeedometerView
import com.kaptur.kokpit.ui.views.SpectrumView
import com.kaptur.kokpit.ui.views.UiFactory
import java.util.Collections

class DashboardController(
    private val context: Context,
    private val onOpenScreen: (AppScreen) -> Unit,
    private val onMicClick: () -> Unit,
    private val onQuickNavigate: (String) -> Unit,
    private val getPlaybackService: () -> PlaybackService?
) {
    private val prefs = KapturApp.instance.prefs
    private var editMode = false
    private var rootScroll: ScrollView? = null
    private var gridContainer: GridLayout? = null
    private var editBar: LinearLayout? = null
    private var currentTheme: ThemePalette = com.kaptur.kokpit.data.Themes.byId(prefs.themeId)

    private var weatherData: WeatherData? = null
    private var prayerData: PrayerTimesData? = null
    private var currentSpeed: Float = 0f
    private var currentCompass: String = "K"
    private var currentStreet: String = "Konum aranıyor..."

    private var miniSpeedView: SpeedometerView? = null
    private var miniSpectrumView: SpectrumView? = null
    private var miniPlayerView: PlayerView? = null
    private var miniMediaLabel: TextView? = null

    fun createView(theme: ThemePalette): View {
        currentTheme = theme
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 4f), UiFactory.dp(context, 8f), UiFactory.dp(context, 6f))
        }

        // Top subtle edit bar
        editBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 4f), 0, UiFactory.dp(context, 4f), UiFactory.dp(context, 6f))
        }
        rebuildEditBar()
        outer.addView(editBar)

        rootScroll = ScrollView(context).apply {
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
        rootScroll?.addView(gridContainer)
        outer.addView(rootScroll)

        rebuildGrid()
        return outer
    }

    private fun rebuildEditBar() {
        val bar = editBar ?: return
        bar.removeAllViews()
        val hint = TextView(context).apply {
            text = if (editMode) "Kartları taşı (◀ ▶), boyutlandır (⤢) veya gizle/göster" else "Ana Kokpit • Kartlara uzun basarak düzenleyebilirsiniz"
            textSize = 11f
            setTextColor(currentTheme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        bar.addView(hint)

        val btnEdit = UiFactory.pillButton(
            context,
            if (editMode) "✓ Bitti" else "⊞ Kartları Düzenle",
            currentTheme,
            highlighted = editMode
        ) {
            editMode = !editMode
            rebuildEditBar()
            rebuildGrid()
        }
        bar.addView(btnEdit)

        if (editMode) {
            val btnReset = UiFactory.pillButton(context, "↺ Sıfırla", currentTheme) {
                prefs.resetDashboardCards()
                Toast.makeText(context, "Kart düzeni sıfırlandı", Toast.LENGTH_SHORT).show()
                rebuildGrid()
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.marginStart = UiFactory.dp(context, 6f)
            bar.addView(btnReset, lp)
        }
    }

    fun updateTheme(theme: ThemePalette) {
        currentTheme = theme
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
        miniSpectrumView?.isAnimating = isPlaying
        miniMediaLabel?.text = "$title • $subtitle"
        val svc = getPlaybackService()
        if (isVideo && isPlaying && svc != null && miniPlayerView != null) {
            miniPlayerView?.visibility = View.VISIBLE
            if (miniPlayerView?.player != svc.exoPlayer) {
                miniPlayerView?.player = svc.exoPlayer
            }
        } else {
            miniPlayerView?.visibility = View.GONE
        }
    }

    fun refreshLayout() {
        rebuildGrid()
    }

    private fun rebuildGrid() {
        val grid = gridContainer ?: return
        grid.removeAllViews()
        miniSpeedView = null
        miniSpectrumView = null
        miniPlayerView = null
        miniMediaLabel = null

        val dm = context.resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val colCount = when {
            widthDp >= 860f -> 4
            widthDp >= 600f -> 3
            else -> 2
        }
        grid.columnCount = colCount

        val cards = prefs.dashboardCards.toMutableList()
        val visibleCards = if (editMode) cards else cards.filter { it.enabled }
        val cardBaseH = UiFactory.dp(context, (118f * prefs.cardScale).coerceIn(92f, 165f))
        val margin = UiFactory.dp(context, 5f)

        visibleCards.forEachIndexed { idx, card ->
            val realIdx = cards.indexOfFirst { it.id == card.id }
            val span = card.span.coerceIn(1, colCount)
            val heightPx = if (card.heightScale > 1) (cardBaseH * 1.55f).toInt() else cardBaseH

            val cardView = buildCard(card, cards, realIdx, idx, visibleCards.size)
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

    private fun buildCard(
        card: DashboardCardConfig,
        allCards: MutableList<DashboardCardConfig>,
        realIdx: Int,
        visIdx: Int,
        visCount: Int
    ): View {
        val t = currentTheme
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 12f), UiFactory.dp(context, 10f), UiFactory.dp(context, 12f), UiFactory.dp(context, 10f))
            alpha = if (card.enabled) 1f else 0.45f

            val topTint = when (card.id) {
                "weather" -> Color.parseColor("#D63A2B16")
                "youtube" -> Color.parseColor("#D63A1215")
                "ym" -> Color.parseColor("#D62B122C")
                "radio" -> Color.parseColor("#D60E273D")
                "tv", "iptv" -> Color.parseColor("#D617243A")
                "prayer" -> Color.parseColor("#D6102920")
                "voice" -> t.accentSoft
                else -> t.cardBg
            }
            background = UiFactory.gradientCardBg(
                context,
                topTint,
                t.cardBg,
                if (card.id == "voice" || card.id == "prayer") t.accent else t.cardStroke,
                16f
            )
            setOnLongClickListener {
                editMode = true
                rebuildEditBar()
                rebuildGrid()
                true
            }
            setOnClickListener {
                if (editMode) return@setOnClickListener
                handleCardClick(card.id)
            }
        }

        // Card-specific live content!
        when (card.id) {
            "weather" -> buildWeatherContent(box, t)
            "prayer" -> buildPrayerContent(box, t)
            "speed" -> buildSpeedContent(box, t)
            "radio" -> buildRadioContent(box, t)
            "tv" -> buildTvPreviewContent(box, t)
            "map" -> buildMapPreviewContent(box, t)
            else -> buildStandardContent(box, card, t)
        }

        if (editMode && realIdx >= 0) {
            val ctrl = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, UiFactory.dp(context, 4f), 0, 0)
            }
            val moveL = smallChip("◀") {
                if (realIdx > 0) {
                    Collections.swap(allCards, realIdx, realIdx - 1)
                    prefs.dashboardCards = allCards
                    rebuildGrid()
                }
            }
            val moveR = smallChip("▶") {
                if (realIdx < allCards.size - 1) {
                    Collections.swap(allCards, realIdx, realIdx + 1)
                    prefs.dashboardCards = allCards
                    rebuildGrid()
                }
            }
            val resizeW = smallChip(if (card.span > 1) "⤡ Dar" else "⤢ Geniş") {
                card.span = if (card.span > 1) 1 else 2
                prefs.dashboardCards = allCards
                rebuildGrid()
            }
            val resizeH = smallChip(if (card.heightScale > 1) "↕ Kısa" else "↕ Uzun") {
                card.heightScale = if (card.heightScale > 1) 1 else 2
                prefs.dashboardCards = allCards
                rebuildGrid()
            }
            val toggle = smallChip(if (card.enabled) "👁" else "🚫") {
                card.enabled = !card.enabled
                prefs.dashboardCards = allCards
                rebuildGrid()
            }
            listOf(moveL, moveR, resizeW, resizeH, toggle).forEachIndexed { i, v ->
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                if (i > 0) lp.marginStart = UiFactory.dp(context, 4f)
                ctrl.addView(v, lp)
            }
            box.addView(ctrl)
        }

        return box
    }

    private fun smallChip(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        textSize = 10f
        setTextColor(currentTheme.textPrimary)
        setPadding(UiFactory.dp(context, 6f), UiFactory.dp(context, 3f), UiFactory.dp(context, 6f), UiFactory.dp(context, 3f))
        background = UiFactory.glassCardBg(context, Color.parseColor("#CC0A0E16"), currentTheme.accent, 8f, 1f)
        setOnClickListener { onClick() }
    }

    private fun buildStandardContent(box: LinearLayout, card: DashboardCardConfig, t: ThemePalette) {
        box.gravity = Gravity.CENTER
        val icon = TextView(context).apply {
            text = card.icon
            textSize = 26f * prefs.textScale
            gravity = Gravity.CENTER
        }
        val title = TextView(context).apply {
            text = card.title
            textSize = 14.5f * prefs.textScale
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(t.textPrimary)
            gravity = Gravity.CENTER
        }
        val sub = TextView(context).apply {
            text = card.subtitle
            textSize = 11f * prefs.textScale
            setTextColor(t.textSecondary)
            gravity = Gravity.CENTER
            maxLines = 1
        }
        box.addView(icon)
        box.addView(title)
        box.addView(sub)
    }

    private fun buildWeatherContent(box: LinearLayout, t: ThemePalette) {
        box.gravity = Gravity.CENTER
        val w = weatherData
        val header = TextView(context).apply {
            text = "HAVA DURUMU • ${w?.city ?: prefs.prayerCity}"
            textSize = 10f * prefs.textScale
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(t.accent)
        }
        val temp = TextView(context).apply {
            text = if (w != null) "${w.emoji} ${w.tempC}°C" else "⛅ --°C"
            textSize = 23f * prefs.textScale
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(t.textPrimary)
        }
        val detail = TextView(context).apply {
            text = if (w != null) "${w.condition} • Rüzgar ${w.windKmh} km/s • Nem %${w.humidity}" else "Yükleniyor..."
            textSize = 10.5f * prefs.textScale
            setTextColor(t.textSecondary)
            gravity = Gravity.CENTER
        }
        box.addView(header)
        box.addView(temp)
        box.addView(detail)
    }

    private fun buildPrayerContent(box: LinearLayout, t: ThemePalette) {
        val p = prayerData
        val head = TextView(context).apply {
            text = "🕌 NAMAZ VAKİTLERİ"
            textSize = 10.5f * prefs.textScale
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(t.accent)
            gravity = Gravity.CENTER
        }
        box.addView(head)
        if (p != null) {
            val (nextName, diffStr, _) = KapturApp.instance.prayerRepo.getNextPrayerCountdown(p)
            val cd = TextView(context).apply {
                text = "$nextName: $diffStr"
                textSize = 11.5f * prefs.textScale
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(t.accentSecondary)
                gravity = Gravity.CENTER
            }
            box.addView(cd)

            val rows = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            for ((name, time) in p.list()) {
                val isNext = name == nextName
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                val tvN = TextView(context).apply {
                    text = name
                    textSize = 10f * prefs.textScale
                    typeface = if (isNext) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    setTextColor(if (isNext) t.accent else t.textSecondary)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val tvT = TextView(context).apply {
                    text = time
                    textSize = 10f * prefs.textScale
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (isNext) t.accent else t.textPrimary)
                }
                row.addView(tvN)
                row.addView(tvT)
                rows.addView(row)
            }
            box.addView(rows)
        } else {
            box.addView(TextView(context).apply {
                text = "Diyanet vakitleri yükleniyor..."
                textSize = 11f
                setTextColor(t.textSecondary)
                gravity = Gravity.CENTER
            })
        }
    }

    private fun buildSpeedContent(box: LinearLayout, t: ThemePalette) {
        box.gravity = Gravity.CENTER
        val sv = SpeedometerView(context).apply {
            style = SpeedometerView.STYLE_ARC
            accentColor = t.accent
            secondaryColor = t.accentSecondary
            speedKmh = currentSpeed
            compass = currentCompass
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        miniSpeedView = sv
        box.addView(sv)
    }

    private fun buildRadioContent(box: LinearLayout, t: ThemePalette) {
        box.gravity = Gravity.CENTER
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val spec = SpectrumView(context).apply {
            primaryColor = t.accentSecondary
            secondaryColor = t.accent
            isAnimating = getPlaybackService()?.exoPlayer?.isPlaying == true && getPlaybackService()?.currentIsRadio == true
            val sz = UiFactory.dp(context, 42f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
        }
        miniSpectrumView = spec
        val info = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiFactory.dp(context, 8f), 0, 0, 0)
        }
        info.addView(TextView(context).apply {
            text = "Radyo"
            textSize = 14f * prefs.textScale
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(t.textPrimary)
        })
        val lbl = TextView(context).apply {
            val svc = getPlaybackService()
            text = if (svc?.currentIsRadio == true && svc.currentUrl.isNotBlank()) svc.currentTitle else "Canlı FM • Spektrum"
            textSize = 10.5f * prefs.textScale
            setTextColor(t.textSecondary)
            maxLines = 1
        }
        miniMediaLabel = lbl
        info.addView(lbl)
        topRow.addView(spec)
        topRow.addView(info)
        box.addView(topRow)
    }

    private fun buildTvPreviewContent(box: LinearLayout, t: ThemePalette) {
        val header = TextView(context).apply {
            text = "📺 TV • Canlı Ön İzleme"
            textSize = 12f * prefs.textScale
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(t.textPrimary)
        }
        val pv = PlayerView(context).apply {
            useController = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            visibility = View.GONE
        }
        miniPlayerView = pv
        val svc = getPlaybackService()
        if (svc != null && svc.currentIsVideo && svc.exoPlayer.isPlaying) {
            pv.visibility = View.VISIBLE
            pv.player = svc.exoPlayer
        }
        val sub = TextView(context).apply {
            text = "mola.m3u • Dokun ve tam ekran izle"
            textSize = 10.5f * prefs.textScale
            setTextColor(t.textSecondary)
        }
        box.addView(header)
        box.addView(pv)
        box.addView(sub)
    }

    private fun buildMapPreviewContent(box: LinearLayout, t: ThemePalette) {
        box.gravity = Gravity.CENTER
        box.addView(TextView(context).apply {
            text = "🗺️ Harita"
            textSize = 14f * prefs.textScale
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(t.textPrimary)
        })
        box.addView(TextView(context).apply {
            text = currentStreet
            textSize = 10.5f * prefs.textScale
            setTextColor(t.textSecondary)
            maxLines = 1
        })
        val quickRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, UiFactory.dp(context, 6f), 0, 0)
        }
        quickRow.addView(smallChip("🏠 Ev") { onQuickNavigate("home") })
        val sp = View(context).apply { layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, 6f), 1) }
        quickRow.addView(sp)
        quickRow.addView(smallChip("🚗 Araba") { onQuickNavigate("car") })
        box.addView(quickRow)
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
            "prayer" -> {
                val p = prayerData
                if (p != null) {
                    val (n, d, _) = KapturApp.instance.prayerRepo.getNextPrayerCountdown(p)
                    Toast.makeText(context, "Sıradaki vakit: $n ($d kaldı) • Ezan: ${if (prefs.ezanEnabled) "Açık" else "Kapalı"}", Toast.LENGTH_LONG).show()
                }
            }
            "weather" -> {
                weatherData?.let {
                    Toast.makeText(context, "${it.city}: ${it.tempC}°C ${it.condition}, hissedilen ${it.feelsLikeC}°C", Toast.LENGTH_LONG).show()
                }
            }
            "speed" -> onOpenScreen(AppScreen.MAP)
        }
    }
}
