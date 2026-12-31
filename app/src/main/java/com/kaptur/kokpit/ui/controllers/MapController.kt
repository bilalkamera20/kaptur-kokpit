package com.kaptur.kokpit.ui.controllers

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.gson.Gson
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.data.RouteInfo
import com.kaptur.kokpit.data.SavedPlace
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.ui.views.UiFactory
import com.kaptur.kokpit.ui.views.SpectrumView
import com.kaptur.kokpit.util.LocationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class MapMediaControls(
    val sourceLabel: String = "",
    val title: String = "",
    val isPlaying: Boolean = false,
    val audioSessionId: Int? = null,
    val onPrevious: () -> Unit = {},
    val onToggle: () -> Unit = {},
    val onNext: () -> Unit = {}
)

class MapController(
    private val context: Context,
    private val locationHelper: LocationHelper,
    private val scope: CoroutineScope,
    private val getMediaControls: () -> MapMediaControls? = { null },
    private val onBackToCockpit: () -> Unit = {}
) {
    private val prefs = KapturApp.instance.prefs
    private val gson = Gson()
    private var webView: WebView? = null
    private var previewWebView: WebView? = null
    private var homePreviewSpeedDial: com.kaptur.kokpit.ui.views.SpeedometerView? = null
    private var mapReady = false
    private var previewMapReady = false
    private var activeRoute: RouteInfo? = null

    private var streetLabel: TextView? = null
    private var speedPill: TextView? = null
    private var mapSpeedDial: com.kaptur.kokpit.ui.views.SpeedometerView? = null
    private var tripPill: TextView? = null
    private var routeCard: LinearLayout? = null
    private var routeTitle: TextView? = null
    private var routeDetail: TextView? = null
    private var searchInput: EditText? = null
    private var mapSpectrum: SpectrumView? = null
    private var mapSpectrumPanel: FrameLayout? = null
    private var mediaControlsActive = false
    private var currentTheme: ThemePalette = com.kaptur.kokpit.data.Themes.byId(prefs.themeId)

    /** A separate, compact WebView for the dashboard; never reparent the full-screen map WebView. */
    @SuppressLint("SetJavaScriptEnabled")
    fun createHomePreviewView(theme: ThemePalette): View {
        previewMapReady = false
        val preview = WebView(context).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            setBackgroundColor(Color.parseColor("#0B1220"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            addJavascriptInterface(object {
                @JavascriptInterface
                fun onMapReady() {
                    post {
                        previewMapReady = true
                        evalPreview("setMapStyle('${prefs.mapStyle}')")
                        evalPreview("set3D(false)")
                        evalPreview("updateLocation(${locationHelper.lastLat}, ${locationHelper.lastLon}, ${locationHelper.lastBearing}, ${locationHelper.speedKmh})")
                        pushSavedPlaces()
                        activeRoute?.let { renderRouteOnPreview(it) }
                        postDelayed({ evalPreview("invalidate()") }, 250L)
                    }
                }
            }, "KapturMap")
            loadUrl("file:///android_asset/map.html?preview=1")
        }
        previewWebView?.let { old ->
            try { old.stopLoading(); old.loadUrl("about:blank"); old.destroy() } catch (_: Throwable) {}
        }
        previewWebView = preview
        preview.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            preview.postDelayed({ if (previewMapReady) evalPreview("invalidate()") }, 250L)
        }
        val container = FrameLayout(context)
        container.addView(preview)
        val previewDial = com.kaptur.kokpit.ui.views.SpeedometerView(context).apply {
            style = com.kaptur.kokpit.ui.views.SpeedometerView.STYLE_ARC
            accentColor = theme.accent
            accentBrightColor = theme.accentBright
            secondaryColor = theme.accentSecondary
            trackColor = theme.gaugeTrack
            speedKmh = locationHelper.speedKmh
            compass = locationHelper.compassText()
            alpha = 0.34f
            val size = UiFactory.dp(context, 92f)
            layoutParams = FrameLayout.LayoutParams(size, size, Gravity.END or Gravity.BOTTOM).apply {
                setMargins(0, 0, UiFactory.dp(context, 5f), UiFactory.dp(context, 5f))
            }
        }
        homePreviewSpeedDial = previewDial
        container.addView(previewDial)
        return container
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun createView(theme: ThemePalette): View {
        currentTheme = theme
        val root = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#0B1220"))
        }

        val wv = WebView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            addJavascriptInterface(object {
                @JavascriptInterface
                fun onMapReady() {
                    post {
                        mapReady = true
                        eval("setMapStyle('${prefs.mapStyle}')")
                        eval("set3D(${prefs.map3D})")
                        eval("updateLocation(${locationHelper.lastLat}, ${locationHelper.lastLon}, ${locationHelper.lastBearing}, ${locationHelper.speedKmh})")
                        pushSavedPlaces()
                        activeRoute?.let { renderRouteOnMap(it) }
                    }
                }
            }, "KapturMap")
            loadUrl("file:///android_asset/map.html")
        }
        webView = wv
        root.addView(wv)

        // Top search bar overlay
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 10f), UiFactory.dp(context, 6f), UiFactory.dp(context, 8f), UiFactory.dp(context, 6f))
            background = UiFactory.beveledPanelBg(context, theme, 24f, 1.4f, fillOverride = UiFactory.withAlpha(theme.bgTop, 224))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ).apply { setMargins(UiFactory.dp(context, 10f), UiFactory.dp(context, 10f), UiFactory.dp(context, 10f), 0) }
        }
        val input = EditText(context).apply {
            hint = "Gitmek istediğiniz yeri yazın..."
            setHintTextColor(theme.textSecondary)
            setTextColor(theme.textPrimary)
            highlightColor = theme.accentSoft
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            textSize = 13f
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    navigateToQuery(text.toString())
                    true
                } else false
            }
        }
        searchInput = input
        topBar.addView(input)
        topBar.addView(UiFactory.pillButton(context, "🏠", theme) { navigateSaved("home") }.apply {
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 5f), UiFactory.dp(context, 8f), UiFactory.dp(context, 5f))
        })
        topBar.addView(space(4f))
        topBar.addView(UiFactory.pillButton(context, "🚗", theme) { navigateSaved("car") }.apply {
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 5f), UiFactory.dp(context, 8f), UiFactory.dp(context, 5f))
        })
        topBar.addView(space(4f))
        topBar.addView(UiFactory.pillButton(context, "⌂ Kokpit", theme, true) { onBackToCockpit() })
        topBar.addView(space(4f))
        topBar.addView(UiFactory.pillButton(context, "Ara", theme, true) { navigateToQuery(input.text.toString()) })
        root.addView(topBar)

        // Route / Directions card (hidden until active)
        routeCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(UiFactory.dp(context, 12f), UiFactory.dp(context, 9f), UiFactory.dp(context, 12f), UiFactory.dp(context, 9f))
            background = UiFactory.beveledPanelBg(context, theme, 16f, 1.5f, highlighted = true, fillOverride = UiFactory.withAlpha(theme.bgTop, 238))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ).apply { setMargins(UiFactory.dp(context, 10f), UiFactory.dp(context, 64f), UiFactory.dp(context, 10f), 0) }
        }
        routeTitle = TextView(context).apply {
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        routeDetail = TextView(context).apply {
            textSize = 12f
            setTextColor(theme.accentSecondary)
        }
        val routeBtns = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiFactory.dp(context, 6f), 0, 0)
        }
        routeBtns.addView(UiFactory.pillButton(context, "Google Maps'te Aç", theme, true) {
            activeRoute?.let { r ->
                val uri = Uri.parse("google.navigation:q=${r.destLat},${r.destLon}")
                val intent = Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.apps.maps")
                try { context.startActivity(intent) } catch (_: Exception) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?daddr=${r.destLat},${r.destLon}")))
                }
            }
        })
        routeBtns.addView(space(6f))
        routeBtns.addView(UiFactory.pillButton(context, "Rotayı Temizle", theme) { clearRoute() })
        routeCard?.addView(routeTitle)
        routeCard?.addView(routeDetail)
        routeCard?.addView(routeBtns)
        root.addView(routeCard)

        // Bottom Controls Overlay
        val bottomWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply { setMargins(UiFactory.dp(context, 8f), 0, UiFactory.dp(context, 8f), UiFactory.dp(context, 8f)) }
        }

        // Trip stats + toolbar
        val toolbar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, UiFactory.dp(context, 6f))
        }
        tripPill = TextView(context).apply {
            text = "0.0 km • 0dk • Ort 0 • 0.00G"
            textSize = 11f
            setTextColor(theme.textPrimary)
            setPadding(UiFactory.dp(context, 10f), UiFactory.dp(context, 6f), UiFactory.dp(context, 10f), UiFactory.dp(context, 6f))
            background = UiFactory.beveledPanelBg(context, theme, 18f, 1.2f, fillOverride = UiFactory.withAlpha(theme.bgTop, 224))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        toolbar.addView(tripPill)
        toolbar.addView(space(4f))
        toolbar.addView(smallMapBtn("3D") {
            prefs.map3D = !prefs.map3D
            eval("set3D(${prefs.map3D})")
        })
        toolbar.addView(space(4f))
        toolbar.addView(smallMapBtn("Gece/Uydu") {
            val next = when (prefs.mapStyle) {
                "dark" -> "light"
                "light" -> "sat"
                else -> "dark"
            }
            prefs.mapStyle = next
            eval("setMapStyle('$next')")
            evalPreview("setMapStyle('$next')")
        })
        toolbar.addView(space(4f))
        toolbar.addView(smallMapBtn("−") { eval("zoomOut()") })
        toolbar.addView(space(3f))
        toolbar.addView(smallMapBtn("◎") { eval("recenter()") })
        toolbar.addView(space(3f))
        toolbar.addView(smallMapBtn("+") { eval("zoomIn()") })
        bottomWrap.addView(toolbar)

        // Bottom info bar (Speed + Limit + Current Road + Save Car Spot)
        val infoBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 10f), UiFactory.dp(context, 7f), UiFactory.dp(context, 10f), UiFactory.dp(context, 7f))
            background = UiFactory.beveledPanelBg(context, theme, 20f, 1.4f, fillOverride = UiFactory.withAlpha(theme.bgTop, 228))
        }
        speedPill = TextView(context).apply {
            text = "0 km/h"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(theme.accentBright)
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 3f), UiFactory.dp(context, 8f), UiFactory.dp(context, 3f))
        }
        val limitBadge = TextView(context).apply {
            text = prefs.speedLimitKmh.toString()
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            val sz = UiFactory.dp(context, 30f)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.WHITE)
                setStroke(UiFactory.dp(context, 3f), Color.RED)
            }
        }
        streetLabel = TextView(context).apply {
            text = "Mevcut Yol"
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(theme.textPrimary)
            maxLines = 1
            setPadding(UiFactory.dp(context, 8f), 0, UiFactory.dp(context, 8f), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val saveCarBtn = UiFactory.pillButton(context, "📍 Park Et", theme) {
            saveCurrentLocation("car", "Arabam")
        }
        infoBar.addView(speedPill)
        infoBar.addView(space(4f))
        infoBar.addView(limitBadge)
        infoBar.addView(streetLabel)
        infoBar.addView(saveCarBtn)
        bottomWrap.addView(infoBar)

        root.addView(bottomWrap)

        // Decorative spectrum only: no radio/source/title/transport media card on the map.
        val screenWidthDp = context.resources.displayMetrics.widthPixels /
            context.resources.displayMetrics.density
        val spectrumPanel = FrameLayout(context).apply {
            setPadding(UiFactory.dp(context, 6f), UiFactory.dp(context, 4f), UiFactory.dp(context, 6f), UiFactory.dp(context, 4f))
            background = UiFactory.beveledPanelBg(context, theme, 14f, 0.8f, fillOverride = UiFactory.withAlpha(theme.bgTop, 132))
            layoutParams = FrameLayout.LayoutParams(
                UiFactory.dp(context, screenWidthDp.coerceAtMost(168f).coerceAtLeast(124f)),
                UiFactory.dp(context, 48f),
                Gravity.END or Gravity.TOP
            ).apply { setMargins(0, UiFactory.dp(context, 72f), UiFactory.dp(context, 8f), 0) }
        }
        val spectrum = SpectrumView(context).apply {
            visualizerStyle = prefs.navigationSpectrumStyle
            primaryColor = theme.accentBright
            secondaryColor = theme.accentSecondary
            alpha = 0.86f
            contentDescription = "Navigasyon spektrumu: ${SpectrumView.styleName(visualizerStyle)}. Stili değiştirmek için dokunun"
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setOnClickListener {
                val nextName = cycleStyle()
                prefs.navigationSpectrumStyle = visualizerStyle
                contentDescription = "Navigasyon spektrumu: $nextName. Stili değiştirmek için dokunun"
                Toast.makeText(context, "Navigasyon spektrumu: $nextName", Toast.LENGTH_SHORT).show()
            }
        }
        spectrumPanel.addView(spectrum)
        mapSpectrum = spectrum
        mapSpectrumPanel = spectrumPanel
        root.addView(spectrumPanel)

        // Subdued analog speedometer at lower-right, clear of the map's bottom controls.
        val dialSizeDp = (screenWidthDp * 0.38f).coerceIn(136f, 176f)
        val dial = com.kaptur.kokpit.ui.views.SpeedometerView(context).apply {
            style = com.kaptur.kokpit.ui.views.SpeedometerView.STYLE_ARC
            accentColor = theme.accent
            accentBrightColor = theme.accentBright
            secondaryColor = theme.accentSecondary
            trackColor = theme.gaugeTrack
            speedKmh = locationHelper.speedKmh
            compass = locationHelper.compassText()
            alpha = 0.42f
            val sz = UiFactory.dp(context, dialSizeDp)
            layoutParams = FrameLayout.LayoutParams(sz, sz, Gravity.END or Gravity.BOTTOM).apply {
                setMargins(0, 0, UiFactory.dp(context, 8f), UiFactory.dp(context, 112f))
            }
        }
        mapSpeedDial = dial
        root.addView(dial)

        refreshMediaControls()
        return root
    }

    private fun smallMapBtn(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        textSize = 11.5f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(currentTheme.textPrimary)
        setPadding(UiFactory.dp(context, 9f), UiFactory.dp(context, 6f), UiFactory.dp(context, 9f), UiFactory.dp(context, 6f))
        background = UiFactory.beveledPanelBg(context, currentTheme, 14f, 1.2f, fillOverride = UiFactory.withAlpha(currentTheme.bgTop, 224))
        setOnClickListener { onClick() }
    }

    private fun space(dpVal: Float) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, dpVal), 1)
    }

    fun updateLocation(lat: Double, lon: Double, speedKmh: Float, bearing: Float, street: String) {
        speedPill?.text = "${speedKmh.toInt()} km/h"
        mapSpeedDial?.speedKmh = speedKmh
        mapSpeedDial?.compass = locationHelper.compassText()
        homePreviewSpeedDial?.speedKmh = speedKmh
        homePreviewSpeedDial?.compass = locationHelper.compassText()
        streetLabel?.text = street
        tripPill?.text = String.format(
            "%.1f km • %s • Ort %d • Maks %d • %.2fG",
            locationHelper.tripDistanceKm,
            locationHelper.tripDurationFormatted(),
            locationHelper.avgSpeedKmh(),
            locationHelper.maxSpeedKmh.toInt(),
            locationHelper.gForce
        )
        if (mapReady) eval("updateLocation($lat, $lon, $bearing, $speedKmh)")
        if (previewMapReady) evalPreview("updateLocation($lat, $lon, $bearing, $speedKmh)")
        refreshMediaControls()
    }

    /** Updates the map's decorative audio spectrum; no media source/title/transport controls are shown here. */
    fun refreshMediaControls() {
        val controls = getMediaControls()
        mapSpectrum?.apply {
            attachAudioSession(controls?.audioSessionId ?: 0)
            isAnimating = mediaControlsActive
        }
    }

    fun setMediaControlsActive(active: Boolean) {
        if (mediaControlsActive == active) return
        mediaControlsActive = active
        refreshMediaControls()
    }

    fun invalidateMapSize() {
        if (mapReady) eval("invalidate()")
        if (previewMapReady) evalPreview("invalidate()")
    }

    fun saveCurrentLocation(type: String, label: String) {
        val place = SavedPlace(
            type = type,
            label = label,
            lat = locationHelper.lastLat,
            lon = locationHelper.lastLon,
            address = streetLabel?.text?.toString().orEmpty()
        )
        prefs.upsertPlace(place)
        pushSavedPlaces()
        Toast.makeText(context, "$label konumu kaydedildi!", Toast.LENGTH_SHORT).show()
    }

    fun pushSavedPlaces() {
        if (!mapReady && !previewMapReady) return
        val json = gson.toJson(prefs.savedPlaces).replace("'", "\\'")
        if (mapReady) eval("setSavedPlaces('$json')")
        if (previewMapReady) evalPreview("setSavedPlaces('$json')")
    }

    fun navigateSaved(type: String) {
        val place = prefs.getPlace(type)
        if (place == null) {
            val label = when (type) { "home" -> "Ev"; "work" -> "İş"; else -> "Araba" }
            Toast.makeText(context, "$label konumu kayıtlı değil. Mevcut konumu kaydetmek için Ayarlar > Harita bölümünü kullanabilirsiniz.", Toast.LENGTH_LONG).show()
            return
        }
        startRouteTo(place.lat, place.lon, place.label)
    }

    fun navigateToQuery(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        when (q.lowercase()) {
            "ev", "home", "eve" -> { navigateSaved("home"); return }
            "iş", "is", "ofis", "work" -> { navigateSaved("work"); return }
            "araba", "arabam", "car", "park" -> { navigateSaved("car"); return }
        }
        searchInput?.setText(q)
        scope.launch(Dispatchers.Main) {
            val found = locationHelper.searchPlace(q)
            if (found != null) {
                startRouteTo(found.second, found.third, found.first)
            } else {
                Toast.makeText(context, "'$q' bulunamadı", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startRouteTo(lat: Double, lon: Double, label: String) {
        scope.launch(Dispatchers.Main) {
            Toast.makeText(context, "$label için rota hesaplanıyor...", Toast.LENGTH_SHORT).show()
            val route = locationHelper.calculateRoute(lat, lon, label)
            if (route != null) {
                activeRoute = route
                renderRouteOnMap(route)
            } else {
                Toast.makeText(context, "Rota hesaplanamadı", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderRouteOnMap(route: RouteInfo) {
        routeCard?.visibility = View.VISIBLE
        setSpectrumTopMargin(142f)
        routeTitle?.text = String.format("🏁 %s • %.1f km • %d dk", route.destName, route.distanceKm, route.durationMin)
        routeDetail?.text = route.nextInstruction
        val json = gson.toJson(route.coordinates)
        val safeName = route.destName.replace("'", "\\'")
        eval("drawRoute('$json', ${route.destLat}, ${route.destLon}, '$safeName')")
        renderRouteOnPreview(route)
    }

    private fun renderRouteOnPreview(route: RouteInfo) {
        val json = gson.toJson(route.coordinates)
        val safeName = route.destName.replace("'", "\\'")
        evalPreview("drawRoute('$json', ${route.destLat}, ${route.destLon}, '$safeName')")
    }

    fun clearRoute() {
        activeRoute = null
        routeCard?.visibility = View.GONE
        setSpectrumTopMargin(72f)
        eval("clearRoute()")
        evalPreview("clearRoute()")
    }

    private fun setSpectrumTopMargin(marginDp: Float) {
        val panel = mapSpectrumPanel ?: return
        val params = panel.layoutParams as? FrameLayout.LayoutParams ?: return
        params.topMargin = UiFactory.dp(context, marginDp)
        panel.layoutParams = params
    }

    private fun eval(js: String) {
        webView?.post { webView?.evaluateJavascript(js, null) }
    }

    private fun evalPreview(js: String) {
        previewWebView?.post { previewWebView?.evaluateJavascript(js, null) }
    }

    fun destroy() {
        webView?.destroy()
        webView = null
        mapReady = false
        previewWebView?.destroy()
        previewWebView = null
        homePreviewSpeedDial = null
        previewMapReady = false
    }
}
