package com.kaptur.kokpit.ui.controllers

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.ui.views.UiFactory

/**
 * Persistent YouTube & YouTube Müzik (YM) player:
 * - Keeps ONE live WebView instance alive so switching between Home Dashboard & fullscreen keeps playing!
 * - Robust polling auto-play (retries every 500ms up to 12s) so voice search like "YouTube derbeder aç" ALWAYS opens & plays the video!
 * - Built-in video quality selector (Auto / 1080p / 720p / 480p / 360p / 240p)
 * - Persistent Google/YouTube login cookies + NO driving video lock
 */
class WebMediaController(
    private val context: Context,
    private val isMusicMode: Boolean,
    private val onBack: () -> Unit,
    private val onMicClick: () -> Unit
) {
    private val prefs = KapturApp.instance.prefs
    private var rootView: LinearLayout? = null
    private var webView: WebView? = null
    private var headerBar: LinearLayout? = null
    private var pendingAutoPlay = false
    private var pendingSearchQuery = ""
    private var titleLabel: TextView? = null
    private var qualityBtn: TextView? = null
    private var currentTheme: ThemePalette = com.kaptur.kokpit.data.Themes.byId(prefs.themeId)

    private val homeUrl: String
        get() = if (isMusicMode) "https://music.youtube.com" else "https://m.youtube.com"

    @SuppressLint("SetJavaScriptEnabled")
    fun createView(theme: ThemePalette, compact: Boolean = false): View {
        currentTheme = theme
        val existing = rootView
        if (existing != null && webView != null) {
            headerBar?.visibility = if (compact) View.GONE else View.VISIBLE
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        rootView = root

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = if (compact) View.GONE else View.VISIBLE
            setPadding(UiFactory.dp(context, 6f), UiFactory.dp(context, 5f), UiFactory.dp(context, 6f), UiFactory.dp(context, 5f))
            setBackgroundColor(Color.parseColor("#EE0B0E14"))
        }
        headerBar = top
        top.addView(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_arrow_back_24, theme, "Geri", 38f) { onBack() })
        top.addView(space(4f))
        top.addView(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_home_24, theme, "YouTube ana sayfası", 38f) { webView?.loadUrl(homeUrl) })
        top.addView(space(4f))
        top.addView(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_mic_24, theme, "Sesli arama", 38f) { onMicClick() })
        top.addView(space(5f))
        titleLabel = TextView(context).apply {
            text = if (isMusicMode) "YouTube Müzik" else "YouTube"
            textSize = 11.5f
            setTextColor(theme.textPrimary)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        top.addView(titleLabel)
        if (!isMusicMode) {
            qualityBtn = UiFactory.pillButton(context, qualityLabel(), theme) { showQualityPicker() }
            top.addView(qualityBtn)
            top.addView(space(4f))
        }
        top.addView(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_account_circle_24, theme, "Google ile giriş", 38f) {
            webView?.loadUrl("https://accounts.google.com/ServiceLogin?continue=" + Uri.encode(homeUrl))
        })
        top.addView(space(4f))
        top.addView(UiFactory.pillButton(context, if (prefs.youtubeDesktopMode) "Mob" else "PC", theme) {
            prefs.youtubeDesktopMode = !prefs.youtubeDesktopMode
            applyUserAgent()
            webView?.reload()
        })
        root.addView(top)

        val frame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setBackgroundColor(Color.BLACK)
        }

        val wv = WebView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            keepScreenOn = true
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = false
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            webChromeClient = object : WebChromeClient() {
                private var customView: View? = null
                private var customCallback: CustomViewCallback? = null
                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (view == null) return
                    customView = view
                    customCallback = callback
                    frame.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                    webView?.visibility = View.GONE
                    headerBar?.visibility = View.GONE
                }
                override fun onHideCustomView() {
                    customView?.let { frame.removeView(it) }
                    customView = null
                    customCallback?.onCustomViewHidden()
                    webView?.visibility = View.VISIBLE
                    headerBar?.visibility = View.VISIBLE
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    CookieManager.getInstance().flush()
                    if (pendingAutoPlay || (url != null && (url.contains("results?search_query=") || url.contains("music.youtube.com/search")))) {
                        if (pendingAutoPlay) {
                            pendingAutoPlay = false
                            injectRobustAutoPlay(view)
                        }
                    }
                    if (url != null && url.contains("watch?v=")) {
                        injectForcePlayAndQuality(view, prefs.youtubePreferredQuality)
                    }
                    injectQualityOfLifeHelpers(view)
                }
            }
        }
        webView = wv
        applyUserAgent()
        if (pendingSearchQuery.isNotBlank()) {
            val q = pendingSearchQuery
            pendingSearchQuery = ""
            searchAndPlay(q)
        } else {
            wv.loadUrl(homeUrl)
        }
        frame.addView(wv)
        root.addView(frame)
        return root
    }

    private fun qualityLabel(): String = when (prefs.youtubePreferredQuality) {
        "1080p" -> "1080p"
        "720p" -> "720p"
        "480p" -> "480p"
        "360p" -> "360p"
        "240p" -> "240p"
        else -> "Oto"
    }

    private fun showQualityPicker() {
        val opts = listOf(
            "auto" to "Otomatik",
            "1080p" to "1080p HD",
            "720p" to "720p HD",
            "480p" to "480p SD",
            "360p" to "360p (Düşük kota)",
            "240p" to "240p (Tasarruf)"
        )
        val labels = opts.map { it.second }.toTypedArray()
        val dlg = AlertDialog.Builder(context)
            .setTitle("YouTube Video Kalitesi")
            .setItems(labels) { _, i ->
                prefs.youtubePreferredQuality = opts[i].first
                qualityBtn?.text = qualityLabel()
                Toast.makeText(context, "Kalite: ${opts[i].second} olarak ayarlandı", Toast.LENGTH_SHORT).show()
                injectForcePlayAndQuality(webView, opts[i].first)
            }
            .show()
        dlg.window?.setBackgroundDrawable(
            UiFactory.beveledPanelBg(context, currentTheme, 18f, 1.5f, fillOverride = UiFactory.withAlpha(UiFactory.blend(currentTheme.bgTop, Color.BLACK, 0.35f), 246))
        )
        dlg.findViewById<TextView>(android.R.id.title)?.setTextColor(currentTheme.accentBright)
    }

    private fun applyUserAgent() {
        val wv = webView ?: return
        wv.settings.userAgentString = if (prefs.youtubeDesktopMode) {
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
        } else {
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
        }
    }

    fun searchAndPlay(query: String) {
        val q = query.trim()
        if (q.isEmpty()) {
            webView?.loadUrl(homeUrl)
            return
        }
        pendingAutoPlay = true
        if (webView == null) {
            pendingSearchQuery = q
            createView(currentTheme, compact = false)
            return
        }
        val url = if (isMusicMode) {
            "https://music.youtube.com/search?q=${Uri.encode(q)}"
        } else {
            "https://m.youtube.com/results?search_query=${Uri.encode(q)}"
        }
        webView?.post { webView?.loadUrl(url) }
        titleLabel?.text = "Ara: $q"
    }

    /**
     * Retries every 500ms up to 12 seconds until SPA renders real watch?v= links,
     * clicks the first playable video/track, AND unmutes/starts the HTML5 video element!
     */
    private fun injectRobustAutoPlay(wv: WebView?) {
        val js = if (isMusicMode) {
            """
            (function() {
              if (window._kAutoTimer) clearInterval(window._kAutoTimer);
              var tries = 0;
              window._kAutoTimer = setInterval(function() {
                tries++;
                var play = document.querySelector('ytmusic-card-shelf-renderer ytmusic-play-button-renderer, ytmusic-responsive-list-item-renderer a[href*="watch?v="], a[href*="watch?v="]');
                if (play) {
                  clearInterval(window._kAutoTimer);
                  play.click();
                  setTimeout(function() {
                    var v = document.querySelector('video');
                    if (v) { v.muted = false; v.play().catch(function(){}); }
                  }, 1200);
                } else if (tries > 24) {
                  clearInterval(window._kAutoTimer);
                }
              }, 500);
            })();
            """.trimIndent()
        } else {
            """
            (function() {
              if (window._kAutoTimer) clearInterval(window._kAutoTimer);
              var tries = 0;
              window._kAutoTimer = setInterval(function() {
                tries++;
                var links = document.querySelectorAll('ytm-video-with-context-renderer a.media-item-thumbnail-container, ytm-video-with-context-renderer a[href*="watch?v="], ytd-video-renderer a#thumbnail, a[href^="/watch?v="]');
                for (var i = 0; i < links.length; i++) {
                  var el = links[i];
                  var href = el.getAttribute('href') || '';
                  if (href.indexOf('watch?v=') !== -1 && href.indexOf('shorts') === -1) {
                    clearInterval(window._kAutoTimer);
                    el.click();
                    setTimeout(function() {
                      var v = document.querySelector('video');
                      if (v) { v.muted = false; v.play().catch(function(){}); }
                    }, 1500);
                    return;
                  }
                }
                if (tries > 24) clearInterval(window._kAutoTimer);
              }, 500);
            })();
            """.trimIndent()
        }
        wv?.evaluateJavascript(js, null)
    }

    private fun injectForcePlayAndQuality(wv: WebView?, targetQuality: String) {
        val playJs = """
        (function() {
          var vTries = 0;
          var t = setInterval(function() {
            vTries++;
            var v = document.querySelector('video');
            if (v) {
              v.muted = false;
              if (v.paused) { v.play().catch(function(){}); }
              var bigPlay = document.querySelector('.ytp-large-play-button, button[aria-label*="Oynat"], button[aria-label*="Play"]');
              if (bigPlay && v.paused) bigPlay.click();
              if (!v.paused || vTries > 12) clearInterval(t);
            } else if (vTries > 16) clearInterval(t);
          }, 500);
        })();
        """.trimIndent()
        wv?.evaluateJavascript(playJs, null)

        if (targetQuality != "auto" && !isMusicMode) {
            val qJs = """
            (function() {
              setTimeout(function() {
                var p = document.getElementById('movie_player');
                var map = {'1080p':'hd1080','720p':'hd720','480p':'large','360p':'medium','240p':'small'};
                var key = map['$targetQuality'];
                if (p && p.setPlaybackQualityRange && key) {
                  p.setPlaybackQualityRange(key, key);
                }
                if (p && p.setPlaybackQuality && key) {
                  p.setPlaybackQuality(key);
                }
              }, 1600);
            })();
            """.trimIndent()
            wv?.evaluateJavascript(qJs, null)
        }
    }

    private fun injectQualityOfLifeHelpers(wv: WebView?) {
        val js = """
        if (!window._kapturHelper) {
          window._kapturHelper = setInterval(function() {
            var skip = document.querySelector('.ytp-skip-ad-button, .ytp-ad-skip-button, .ytp-ad-skip-button-modern');
            if (skip) skip.click();
          }, 1200);
        }
        """.trimIndent()
        wv?.evaluateJavascript(js, null)
    }

    fun resumeLivePlayback() {
        webView?.post {
            webView?.onResume()
            webView?.evaluateJavascript(
                "var v=document.querySelector('video'); if(v){v.muted=false; v.play().catch(function(){});}",
                null
            )
        }
    }

    fun controlPlayback(action: String) {
        val script = when (action) {
            "toggle" -> "(function(){var v=document.querySelector('video');if(v){if(v.paused){v.play().catch(function(){});}else{v.pause();}}})();"
            "prev" -> "(function(){var b=document.querySelector('.ytp-prev-button,ytmusic-player-bar #previous-button,ytmusic-player-bar [aria-label*=\"Previous\"],ytmusic-player-bar [aria-label*=\"Önceki\"]');if(b){b.click();}else{var v=document.querySelector('video');if(v){v.currentTime=Math.max(0,v.currentTime-10);}}})();"
            "next" -> "(function(){var b=document.querySelector('.ytp-next-button,ytmusic-player-bar #next-button,ytmusic-player-bar [aria-label*=\"Next\"],ytmusic-player-bar [aria-label*=\"Sonraki\"]');if(b){b.click();}else{var v=document.querySelector('video');if(v){v.currentTime=Math.min(v.duration||v.currentTime+10,v.currentTime+10);}}})();"
            else -> return
        }
        webView?.post { webView?.evaluateJavascript(script, null) }
    }

    fun getLiveView(theme: ThemePalette): View = createView(theme, compact = true).also { resumeLivePlayback() }
    fun hasLoaded(): Boolean = webView != null
    fun canGoBack(): Boolean = webView?.canGoBack() == true
    fun goBack() { webView?.goBack() }

    private fun space(dpVal: Float) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, dpVal), 1)
    }

    fun destroy() {
        CookieManager.getInstance().flush()
        webView?.destroy()
        webView = null
        rootView = null
    }
}
