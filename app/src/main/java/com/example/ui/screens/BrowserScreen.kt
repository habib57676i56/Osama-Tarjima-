package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.engine.StreamHeaderStore
import com.example.ui.strings.UiStrings
import java.net.URLEncoder

data class CapturedVideoStream(
    val url: String,
    val title: String,
    val headers: Map<String, String>
)

private data class QuickBookmark(val label: String, val url: String)

private val DEFAULT_BOOKMARKS = listOf(
    QuickBookmark("Archive.org", "https://archive.org/details/movies"),
    QuickBookmark("Wikimedia", "https://commons.wikimedia.org/wiki/Category:Videos"),
    QuickBookmark("TED", "https://www.ted.com/talks"),
    QuickBookmark("DuckDuckGo", "https://duckduckgo.com/")
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    strings: UiStrings,
    onOpenBrowserVideo: (url: String, title: String, headers: Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var urlInput by remember { mutableStateOf("https://archive.org/details/movies") }
    var currentPageUrl by remember { mutableStateOf("https://archive.org/details/movies") }
    var currentPageTitle by remember { mutableStateOf("") }
    var loadProgress by remember { mutableIntStateOf(100) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var autoTranslateOnPlay by remember { mutableStateOf(true) }
    var hasBlobStream by remember { mutableStateOf(false) }
    var showStreamPicker by remember { mutableStateOf(false) }

    val detectedStreams = remember { mutableStateListOf<CapturedVideoStream>() }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun normalizeAndLoad(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        focusManager.clearFocus()
        val target = when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
            else -> "https://duckduckgo.com/?q=" + URLEncoder.encode(trimmed, "UTF-8")
        }
        urlInput = target
        detectedStreams.clear()
        hasBlobStream = false
        webViewRef?.loadUrl(target)
    }

    fun buildHeadersForStream(streamUrl: String, pageUrl: String): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        headers["User-Agent"] = StreamHeaderStore.DEFAULT_USER_AGENT
        if (pageUrl.startsWith("http")) {
            headers["Referer"] = pageUrl
        }
        runCatching {
            CookieManager.getInstance().getCookie(streamUrl)
        }.getOrNull()?.takeIf { it.isNotBlank() }?.let { cookie ->
            headers["Cookie"] = cookie
        }
        return headers
    }

    fun recordDetectedStream(streamUrl: String, title: String, pageUrl: String) {
        if (!StreamHeaderStore.isLikelyVideoStreamUrl(streamUrl)) return
        val headers = buildHeadersForStream(streamUrl, pageUrl)
        StreamHeaderStore.putHeaders(streamUrl, headers)
        val cleanTitle = title.ifBlank {
            Uri.parse(streamUrl).lastPathSegment?.take(42) ?: "Web Video"
        }
        val existingIdx = detectedStreams.indexOfFirst { it.url == streamUrl }
        val item = CapturedVideoStream(url = streamUrl, title = cleanTitle, headers = headers)
        if (existingIdx >= 0) {
            detectedStreams[existingIdx] = item
        } else {
            detectedStreams.add(0, item)
        }
    }

    fun launchTranslatorForStream(stream: CapturedVideoStream) {
        webViewRef?.evaluateJavascript(
            "document.querySelectorAll('video').forEach(function(v){try{v.pause();}catch(e){}});",
            null
        )
        onOpenBrowserVideo(stream.url, stream.title, stream.headers)
    }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("OsamaBrowser")
                destroy()
            }
            webViewRef = null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Top Browser Bar & Navigation
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { webViewRef?.goBack() },
                        enabled = canGoBack,
                        modifier = Modifier.testTag("browser_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    IconButton(
                        onClick = { webViewRef?.goForward() },
                        enabled = canGoForward,
                        modifier = Modifier.testTag("browser_forward_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
                    }

                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        placeholder = { Text(strings.browserUrlHint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        trailingIcon = {
                            if (urlInput.isNotEmpty()) {
                                IconButton(onClick = { urlInput = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { normalizeAndLoad(urlInput) }),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("browser_url_input")
                    )

                    IconButton(
                        onClick = {
                            if (loadProgress in 1..99) {
                                webViewRef?.stopLoading()
                            } else {
                                webViewRef?.reload()
                            }
                        },
                        modifier = Modifier.testTag("browser_reload_btn")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Reload")
                    }
                }

                // Quick Sites & Auto-Translate on Play switch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DEFAULT_BOOKMARKS.forEach { bm ->
                        AssistChip(
                            onClick = { normalizeAndLoad(bm.url) },
                            label = { Text(bm.label, maxLines = 1) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Filled.Translate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.browserAutoTranslateOnPlay,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = autoTranslateOnPlay,
                        onCheckedChange = { autoTranslateOnPlay = it },
                        modifier = Modifier.testTag("browser_auto_translate_switch")
                    )
                }

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }
        }

        // Main WebView + Floating Detected-Video Bar
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.allowFileAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.userAgentString = StreamHeaderStore.DEFAULT_USER_AGENT
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true

                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onMediaSource(src: String?, pageTitle: String?, fromPlayEvent: Boolean) {
                                    val cleanSrc = src?.trim().orEmpty()
                                    if (cleanSrc.isEmpty()) return
                                    mainHandler.post {
                                        val title = pageTitle?.trim().takeIf { !it.isNullOrBlank() } ?: currentPageTitle
                                        if (cleanSrc.startsWith("blob:", ignoreCase = true)) {
                                            hasBlobStream = true
                                            if (fromPlayEvent && autoTranslateOnPlay && detectedStreams.isNotEmpty()) {
                                                launchTranslatorForStream(detectedStreams.first())
                                            }
                                            return@post
                                        }
                                        if (StreamHeaderStore.isLikelyVideoStreamUrl(cleanSrc)) {
                                            recordDetectedStream(cleanSrc, title, currentPageUrl)
                                            if (fromPlayEvent && autoTranslateOnPlay) {
                                                val match = detectedStreams.firstOrNull { it.url == cleanSrc }
                                                    ?: detectedStreams.firstOrNull()
                                                if (match != null) {
                                                    launchTranslatorForStream(match)
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            "OsamaBrowser"
                        )

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                            }

                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                if (!title.isNullOrBlank()) {
                                    currentPageTitle = title
                                }
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val reqUri = request?.url ?: return false
                                val scheme = reqUri.scheme?.lowercase() ?: ""
                                if (scheme == "http" || scheme == "https") {
                                    return false
                                }
                                return true
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString() ?: return null
                                val accept = request.requestHeaders?.get("Accept")
                                if (StreamHeaderStore.isLikelyVideoStreamUrl(reqUrl, accept)) {
                                    mainHandler.post {
                                        recordDetectedStream(reqUrl, currentPageTitle, currentPageUrl)
                                    }
                                }
                                return null
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (!url.isNullOrBlank()) {
                                    currentPageUrl = url
                                    urlInput = url
                                }
                                canGoBack = view?.canGoBack() == true
                                canGoForward = view?.canGoForward() == true
                                view?.evaluateJavascript(VIDEO_DETECTOR_JS, null)
                            }
                        }

                        webViewRef = this
                        loadUrl(currentPageUrl)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Bottom Floating Video Detection Banner / Honest Tip
            if (detectedStreams.isNotEmpty()) {
                val primary = detectedStreams.first()
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(12.dp)
                        .testTag("browser_detected_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${strings.browserDetectedCount} (${detectedStreams.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = primary.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (detectedStreams.size > 1) {
                            IconButton(
                                onClick = { showStreamPicker = true },
                                modifier = Modifier.testTag("browser_stream_list_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.List, contentDescription = strings.browserChooseStreamTitle)
                            }
                        }
                        Button(
                            onClick = { launchTranslatorForStream(primary) },
                            modifier = Modifier.testTag("browser_translate_now_btn")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(strings.browserTranslateNowBtn, maxLines = 1)
                        }
                    }
                }
            } else if (hasBlobStream) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.94f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            text = strings.browserBlobNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(10.dp)
                ) {
                    Text(
                        text = strings.browserNoVideoYetTip,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }

    if (showStreamPicker) {
        AlertDialog(
            onDismissRequest = { showStreamPicker = false },
            title = { Text(strings.browserChooseStreamTitle) },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(detectedStreams) { stream ->
                        OutlinedButton(
                            onClick = {
                                showStreamPicker = false
                                launchTranslatorForStream(stream)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(stream.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    stream.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStreamPicker = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

private const val VIDEO_DETECTOR_JS = """
(function() {
  if (window.__osamaVideoHooked) return;
  window.__osamaVideoHooked = true;
  function reportVideo(v, fromPlay) {
    if (!v) return;
    var src = v.currentSrc || v.src || '';
    if (!src) {
      var s = v.querySelector('source');
      if (s) src = s.src || '';
    }
    if (src && window.OsamaBrowser) {
      window.OsamaBrowser.onMediaSource(src, document.title || '', !!fromPlay);
    }
  }
  function scanAll() {
    var vids = document.querySelectorAll('video');
    for (var i = 0; i < vids.length; i++) {
      reportVideo(vids[i], false);
    }
  }
  document.addEventListener('play', function(e) {
    if (e && e.target && e.target.tagName === 'VIDEO') {
      reportVideo(e.target, true);
    }
  }, true);
  document.addEventListener('loadedmetadata', function(e) {
    if (e && e.target && e.target.tagName === 'VIDEO') {
      reportVideo(e.target, false);
    }
  }, true);
  scanAll();
  setInterval(scanAll, 2000);
})();
"""
