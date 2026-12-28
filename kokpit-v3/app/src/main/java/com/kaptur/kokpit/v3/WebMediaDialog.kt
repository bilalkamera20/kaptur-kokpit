package com.kaptur.kokpit.v3

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WebMediaDialog(initialQuery: String, onClose: () -> Unit) {
    var musicMode by remember { mutableStateOf(initialQuery == "music" || initialQuery.startsWith("music:")) }
    var query by remember { mutableStateOf(if (initialQuery.startsWith("music:")) initialQuery.removePrefix("music:") else if (initialQuery.startsWith("video:")) initialQuery.removePrefix("video:") else "") }
    var webView by remember { mutableStateOf<WebView?>(null) }
    Dialog(onDismissRequest = onClose) {
        Surface(
            color = Color(0xFF180B10),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFFFF3347))
        ) {
            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                Text(if (musicMode) "YOUTUBE MUSIC" else "YOUTUBE", color = Color(0xFFFF6675))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Sesli arama metnini veya arama kelimesini yaz") }
                )
                Button(onClick = {
                    val base = if (musicMode) "https://music.youtube.com/search?q=" else "https://www.youtube.com/results?search_query="
                    webView?.loadUrl(base + android.net.Uri.encode(query))
                }, modifier = Modifier.fillMaxWidth()) { Text("YouTube'da Ara") }
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = true
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webChromeClient = WebChromeClient()
                            webViewClient = WebViewClient()
                            val base = if (musicMode) "https://music.youtube.com/" else "https://www.youtube.com/"
                            val initialUrl = if (query.isNotBlank()) base + "search?q=" + android.net.Uri.encode(query) else base
                            loadUrl(initialUrl)
                            webView = this
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(430.dp)
                )
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Kapat") }
            }
        }
    }
}
