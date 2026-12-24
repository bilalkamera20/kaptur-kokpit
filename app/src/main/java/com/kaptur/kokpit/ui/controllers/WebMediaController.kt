package com.kaptur.kokpit.ui.controllers

import android.annotation.SuppressLint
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
import androidx.appcompat.app.AlertDialog
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.ui.views.UiFactory

/**
 * Embedded YouTube & YouTube Müzik (YM) browser with:
 * - Persistent Google/YouTube login cookies (user signs in with their OWN membership/Premium!)
 * - Voice search directly opening & auto-playing the first matching video/song
 * - NO driving video lock
 * - Optional desktop/mobile switch and clean dark automotive header bar
 */
class WebMediaController(
    private val context: Context,
    private val isMusicMode: Boolean,
    private val onBack: () -> Unit,
    private val onMicClick: () -> Unit
) {
    private val prefs = KapturApp.instance.prefs
    private var webView: WebView? = null
    private var pendingAutoPlay = false
    private var titleLabel: TextView? = null
    private var currentTheme: ThemePalette = com.kaptur.kokpit.data.Themes.byId(prefs.themeId)

    private val homeUrl: String
        get() = if (isMusicMode) "https://music.youtube.com" else "https://m.youtube.com"

    @SuppressLint("SetJavaScriptEnabled")
    fun createView(theme: ThemePalette): View {
        currentTheme = theme
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 5f), UiFactory.dp(context, 8f), UiFactory.dp(context, 5f))
            setBackgroundColor(Color.parseColor("#EE0B0E14"))
        }
        top.addView(UiFactory.pillButton(context, "← Geri", theme) { onBack() })
        top.addView(space(5f))
        top.addView(UiFactory.pillButton(context, "🏠", theme) { webView?.loadUrl(homeUrl) })
        top.addView(space(5f))
        top.addView(UiFactory.pillButton(context, "🎙 Ara", theme, true) { onMicClick() })
        top.addView(space(6f))
        titleLabel = TextView(context).apply {
            text = if (isMusicMode) "🎵 YouTube Müzik (YM) • Hesabınızla Giriş Yapın" else "▶️ YouTube • Üyeliğinizle Giriş Yapın"
            textSize = 12f
            setTextColor(theme.textPrimary)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        top.addView(titleLabel)
        top.addView(UiFactory.pillButton(context, "👤 Giriş", theme) {
            webView?.loadUrl("https://accounts.google.com/ServiceLogin?continue=" + Uri.encode(homeUrl))
        })
        top.addView(space(4f))
        top.addView(UiFactory.pillButton(context, if (prefs.youtubeDesktopMode) "Mobil" else "Masaüstü", theme) {
            prefs.youtubeDesktopMode = !prefs.youtubeDesktopMode
            applyUserAgent()
            webView?.reload()
        })
        if (!isMusicMode) {
            top.addView(space(4f))
            top.addView(UiFactory.pillButton(context, "⚙ Kalite", theme) { showQualityMenu() })
        }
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
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = false
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    CookieManager.getInstance().flush()
                    if (pendingAutoPlay) {
                        pendingAutoPlay = false
                        injectAutoPlayFirstResult(view)
                    }
                    injectQualityOfLifeHelpers(view)
                }
            }
        }
        webView = wv
        applyUserAgent()
        wv.loadUrl(homeUrl)
        frame.addView(wv)
        root.addView(frame)
        return root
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
        val url = if (isMusicMode) {
            "https://music.youtube.com/search?q=${Uri.encode(q)}"
        } else {
            "https://m.youtube.com/results?search_query=${Uri.encode(q)}"
        }
        webView?.post { webView?.loadUrl(url) }
        titleLabel?.text = "Aranıyor: $q"
    }

    private fun injectAutoPlayFirstResult(wv: WebView?) {
        // Resolve a real watch URL from the first result; YouTube's DOM changes often.
        val js = if (isMusicMode) {
            """
            (function() {
              var selectors = [
                'ytmusic-responsive-list-item-renderer a[href*="/watch"]',
                'ytmusic-shelf-renderer a[href*="/watch"]',
                'a[href*="/watch?v="]'
              ];
              var link = null;
              for (var i = 0; i < selectors.length && !link; i++) link = document.querySelector(selectors[i]);
              if (link && link.href) { window.location.href = link.href; return; }
              var btn = document.querySelector('ytmusic-play-button-renderer, tp-yt-paper-icon-button[aria-label*="Play"]');
              if (btn) btn.click();
            })();
            """.trimIndent()
        } else {
            """
            (function() {
              var selectors = [
                'a#video-title[href*="/watch"]',
                'ytd-video-renderer a#thumbnail[href*="/watch"]',
                'ytm-video-with-context-renderer a[href*="/watch"]',
                'a[href*="/watch?v="]'
              ];
              var link = null;
              for (var i = 0; i < selectors.length && !link; i++) link = document.querySelector(selectors[i]);
              if (link && link.href) { window.location.href = link.href; return; }
              var btn = document.querySelector('ytd-video-renderer a#thumbnail, ytm-video-with-context-renderer a');
              if (btn) btn.click();
            })();
            """.trimIndent()
        }
        wv?.evaluateJavascript(js, null)
    }

    private fun showQualityMenu() {
        val labels = arrayOf("Otomatik", "1080p", "720p", "480p", "360p")
        val values = arrayOf("auto", "hd1080", "hd720", "large", "medium")
        AlertDialog.Builder(context)
            .setTitle("YouTube video kalitesi")
            .setItems(labels) { _, which -> applyVideoQuality(values[which], labels[which]) }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun applyVideoQuality(value: String, label: String) {
        val js = """
            (function() {
              var settings = document.querySelector('.ytp-settings-button');
              if (!settings) return;
              settings.click();
              setTimeout(function() {
                var items = Array.from(document.querySelectorAll('.ytp-menuitem'));
                var quality = items.find(function(el) {
                  return /quality|kalite/i.test(el.innerText || el.getAttribute('aria-label') || '');
                });
                if (!quality) return;
                quality.click();
                setTimeout(function() {
                  var choices = Array.from(document.querySelectorAll('.ytp-menuitem'));
                  var target = choices.find(function(el) {
                    var t = (el.innerText || '').toLowerCase().replace(/\s/g, '');
                    return t.indexOf('\${value}') >= 0 ||
                      ('\${value}' === 'auto' && /auto|otomatik/i.test(t)) ||
                      ('\${value}' === 'hd1080' && /1080/.test(t)) ||
                      ('\${value}' === 'hd720' && /720/.test(t)) ||
                      ('\${value}' === 'large' && /480/.test(t)) ||
                      ('\${value}' === 'medium' && /360/.test(t));
                  });
                  if (target) target.click();
                }, 250);
              }, 250);
            })();
        """.trimIndent()
        webView?.evaluateJavascript(js, null)
        titleLabel?.text = "Kalite: $label (oynatıcı destekliyorsa)"
    }

    private fun injectQualityOfLifeHelpers(wv: WebView?) {
        // Gentle helper: never block video while driving; auto-skip skippable ad button if visible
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

    fun canGoBack(): Boolean = webView?.canGoBack() == true
    fun goBack() { webView?.goBack() }

    private fun space(dpVal: Float) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, dpVal), 1)
    }

    fun destroy() {
        CookieManager.getInstance().flush()
        webView?.destroy()
        webView = null
    }
}
