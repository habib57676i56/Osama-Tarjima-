package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.engine.BrowserAudioCaptureBus
import com.example.engine.StreamHeaderStore
import com.example.model.AppPreferences
import com.example.model.SubtitleStyle
import com.example.model.TargetLanguage
import com.example.model.VoiceGender
import com.example.ui.components.KeepScreenOnEffect
import com.example.ui.components.computeSubtitleDragFraction
import com.example.ui.components.studioGlassBorder
import com.example.ui.strings.UiStrings
import com.example.ui.viewmodel.BrowserLiveTranslationState
import java.io.File
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class CapturedVideoStream(
    val url: String,
    val title: String,
    val headers: Map<String, String>,
    val durationSec: Double = 0.0,
    val isLikelyAd: Boolean = false
)

private data class QuickBookmark(val label: String, val url: String)

private val DEFAULT_BOOKMARKS = listOf(
    QuickBookmark("Google", "https://www.google.com/"),
    QuickBookmark("YouTube", "https://m.youtube.com/"),
    QuickBookmark("Archive.org", "https://archive.org/details/movies"),
    QuickBookmark("Wikimedia", "https://commons.wikimedia.org/wiki/Category:Videos"),
    QuickBookmark("TED", "https://www.ted.com/talks")
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    strings: UiStrings,
    preferences: AppPreferences,
    liveState: BrowserLiveTranslationState,
    isWhisperReady: Boolean,
    onChromeVisibilityChange: (Boolean) -> Unit = {},
    onTargetLanguageChange: (TargetLanguage) -> Unit,
    onSubtitleStyleChange: (SubtitleStyle) -> Unit,
    onToggleBrowserDubbing: (Boolean) -> Unit,
    onToggleAutoSpeakerGender: (Boolean) -> Unit,
    onToggleNoiseSuppression: (Boolean) -> Unit,
    onStartMicFallback: () -> Unit,
    onStopLiveTranslation: () -> Unit,
    onNavigateToModels: () -> Unit,
    onOpenBrowserVideo: (url: String, title: String, headers: Map<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val headlessEmulator = remember { isHeadlessNoRenderNodeEmulator() }
    val defaultUrl = "https://www.google.com/"

    var urlInput by remember { mutableStateOf(defaultUrl) }
    var currentPageUrl by remember { mutableStateOf(defaultUrl) }
    var hasStartedBrowsing by remember { mutableStateOf(true) }
    var isChromeVisible by remember { mutableStateOf(true) }
    var urlFieldFocused by remember { mutableStateOf(false) }
    var hasVideoOnPage by remember { mutableStateOf(false) }
    var showVideoOptions by remember { mutableStateOf(false) }
    var lastAutoOptionsUrl by remember { mutableStateOf("") }
    var lastAutoHideChromeUrl by remember { mutableStateOf("") }
    var currentPageTitle by remember { mutableStateOf("") }
    var loadProgress by remember { mutableIntStateOf(100) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var isIncognito by remember { mutableStateOf(false) }
    var showStreamPicker by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var useSoftwareWebViewLayer by remember { mutableStateOf(headlessEmulator) }
    var rendererRecoveryNotice by remember { mutableStateOf(false) }

    val seenInterceptedUrls = remember {
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    }
    val detectedStreams = remember { mutableStateListOf<CapturedVideoStream>() }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Keep phone screen awake whenever user is browsing/watching or translating live
    KeepScreenOnEffect(enabled = hasStartedBrowsing || liveState.isCapturing)

    LaunchedEffect(isChromeVisible) {
        onChromeVisibilityChange(isChromeVisible)
    }

    LaunchedEffect(liveState.isCapturing) {
        if (liveState.isCapturing) {
            hasVideoOnPage = true
            showVideoOptions = true
        }
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            BrowserAudioCaptureBus.startProjectionCapture(context, result.resultCode, data)
        } else {
            // If internal capture prompt was declined, seamlessly fall back to live audio capture
            onStartMicFallback()
        }
    }

    fun launchMediaProjectionOrMic() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mgr = context.getSystemService(MediaProjectionManager::class.java)
            if (mgr != null) {
                projectionLauncher.launch(mgr.createScreenCaptureIntent())
                return
            }
        }
        onStartMicFallback()
    }

    val recordAudioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchMediaProjectionOrMic()
        }
    }

    fun requestLiveTranslationStart() {
        if (!isWhisperReady) {
            onNavigateToModels()
            return
        }
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            launchMediaProjectionOrMic()
        } else {
            recordAudioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun wipeWebViewSessionData(view: WebView?) {
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
        view?.apply {
            clearCache(true)
            clearHistory()
            clearFormData()
        }
    }

    fun toggleIncognitoMode() {
        val next = !isIncognito
        isIncognito = next
        wipeWebViewSessionData(webViewRef)
        webViewRef?.settings?.apply {
            cacheMode = if (next) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            @Suppress("DEPRECATION")
            saveFormData = !next
        }
        detectedStreams.clear()
        webViewRef?.reload()
    }

    fun normalizeAndLoad(raw: String) {
        val target = normalizeBrowserUrlOrSearch(raw)
        focusManager.clearFocus()
        urlInput = target
        currentPageUrl = target
        rendererRecoveryNotice = false
        seenInterceptedUrls.clear()
        detectedStreams.clear()
        val videoPage = isLikelyVideoPageUrl(target)
        hasVideoOnPage = videoPage || liveState.isCapturing
        showVideoOptions = videoPage || liveState.isCapturing
        lastAutoOptionsUrl = if (videoPage) target else ""
        lastAutoHideChromeUrl = ""
        isChromeVisible = true
        if (!hasStartedBrowsing) {
            hasStartedBrowsing = true
        } else {
            webViewRef?.loadUrl(target)
        }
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

    fun recordDetectedStream(
        streamUrl: String,
        title: String,
        pageUrl: String,
        durationSec: Double = 0.0
    ) {
        if (!StreamHeaderStore.isLikelyVideoStreamUrl(streamUrl)) return
        val headers = buildHeadersForStream(streamUrl, pageUrl)
        StreamHeaderStore.putHeaders(streamUrl, headers)
        val cleanTitle = title.ifBlank {
            Uri.parse(streamUrl).lastPathSegment?.take(42) ?: "Web Video"
        }
        val shortAd = durationSec in 0.5..39.0 && !StreamHeaderStore.isHlsUrl(streamUrl)
        val item = CapturedVideoStream(
            url = streamUrl,
            title = cleanTitle,
            headers = headers,
            durationSec = durationSec,
            isLikelyAd = shortAd
        )
        val existingIdx = detectedStreams.indexOfFirst { it.url == streamUrl }
        if (existingIdx >= 0) {
            val prev = detectedStreams[existingIdx]
            detectedStreams[existingIdx] = item.copy(
                durationSec = maxOf(prev.durationSec, durationSec),
                isLikelyAd = if (durationSec >= 40.0) false else prev.isLikelyAd && shortAd
            )
        } else {
            if (shortAd) {
                detectedStreams.add(item)
            } else {
                detectedStreams.add(0, item)
            }
        }
        // Keep full-length non-ad streams prioritized at top
        detectedStreams.sortWith(
            compareBy<CapturedVideoStream> { it.isLikelyAd }
                .thenByDescending { it.durationSec }
        )
        if (!shortAd) {
            hasVideoOnPage = true
            if (lastAutoOptionsUrl != currentPageUrl) {
                lastAutoOptionsUrl = currentPageUrl
                showVideoOptions = true
            }
        }
    }

    fun openStreamInStudio(stream: CapturedVideoStream) {
        onStopLiveTranslation()
        webViewRef?.evaluateJavascript(
            "document.querySelectorAll('video').forEach(function(v){try{v.pause();}catch(e){}});",
            null
        )
        onOpenBrowserVideo(stream.url, stream.title, stream.headers)
    }

    BackHandler(enabled = canGoBack) {
        isChromeVisible = true
        webViewRef?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            onChromeVisibilityChange(true)
            if (isIncognito) {
                wipeWebViewSessionData(webViewRef)
            }
            webViewRef = null
        }
    }

    val barContainerColor = if (isIncognito) {
        Color(0xFF1F1638)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Collapsible Top Browser Bar (hides automatically on scroll/video, reveals when swiping/scrolling up)
        AnimatedVisibility(
            visible = isChromeVisible,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                color = barContainerColor,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { webViewRef?.goBack() },
                            enabled = canGoBack,
                            modifier = Modifier.size(38.dp).testTag("browser_back_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = { webViewRef?.goForward() },
                            enabled = canGoForward,
                            modifier = Modifier.size(38.dp).testTag("browser_forward_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward", modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = { normalizeAndLoad(defaultUrl) },
                            modifier = Modifier.size(38.dp).testTag("browser_home_google_btn")
                        ) {
                            Icon(
                                Icons.Filled.Home,
                                contentDescription = strings.browserGoogleHomeDesc,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            placeholder = { Text(strings.browserUrlHint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isIncognito) Icons.Filled.PrivacyTip else Icons.Filled.Language,
                                    contentDescription = null,
                                    tint = if (isIncognito) Color(0xFFC084FC) else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            trailingIcon = {
                                if (urlInput.isNotEmpty()) {
                                    IconButton(onClick = { urlInput = "" }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { normalizeAndLoad(urlInput) }),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { urlFieldFocused = it.isFocused }
                                .testTag("browser_url_input")
                        )

                        IconButton(
                            onClick = {
                                if (!hasStartedBrowsing) {
                                    normalizeAndLoad(urlInput.ifBlank { defaultUrl })
                                } else if (loadProgress in 1..99) {
                                    webViewRef?.stopLoading()
                                } else {
                                    webViewRef?.reload()
                                }
                            },
                            modifier = Modifier.size(38.dp).testTag("browser_reload_btn")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Reload", modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                isChromeVisible = false
                            },
                            modifier = Modifier.size(38.dp).testTag("browser_hide_bars_btn")
                        ) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Hide bars", modifier = Modifier.size(20.dp))
                        }
                    }

                    // Quick Sites + Incognito Badge (clean Google browsing before video starts)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = isIncognito,
                            onClick = { toggleIncognitoMode() },
                            leadingIcon = {
                                Icon(Icons.Filled.PrivacyTip, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text(strings.browserIncognitoLabel, maxLines = 1) },
                            modifier = Modifier.testTag("browser_incognito_toggle")
                        )
                        DEFAULT_BOOKMARKS.forEach { bm ->
                            AssistChip(
                                onClick = { normalizeAndLoad(bm.url) },
                                label = { Text(bm.label, maxLines = 1) }
                            )
                        }
                    }

                    if (isIncognito) {
                        Text(
                            text = strings.browserIncognitoActiveBanner,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFD8B4FE),
                            modifier = Modifier.padding(horizontal = 4.dp)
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
        }

        // Main WebView (or Start Hub before first navigation) + Floating Subtitles & Stream Action
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (!hasStartedBrowsing) {
                BrowserStartHub(
                    strings = strings,
                    isIncognito = isIncognito,
                    onOpenBookmark = { bm -> normalizeAndLoad(bm.url) },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                key(webViewGeneration) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                if (useSoftwareWebViewLayer) {
                                    setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                                }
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
                                settings.setSupportZoom(true)
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                keepScreenOn = true
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    settings.offscreenPreRaster = false
                                }

                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                                        val dy = scrollY - oldScrollY
                                        if (dy > 16 && scrollY > 96 && !urlFieldFocused) {
                                            if (isChromeVisible) isChromeVisible = false
                                        } else if (dy < -14 || scrollY <= 20) {
                                            if (!isChromeVisible) isChromeVisible = true
                                        }
                                    }
                                }

                                addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun onMediaSource(src: String?, pageTitle: String?, durationSec: Double) {
                                            val cleanSrc = src?.trim().orEmpty()
                                            if (cleanSrc.isEmpty()) return
                                            // Never block on blob:/YouTube streams; only record direct http/https streams for optional Studio player
                                            if (cleanSrc.startsWith("blob:", ignoreCase = true)) return
                                            mainHandler.post {
                                                val title = pageTitle?.trim().takeIf { !it.isNullOrBlank() } ?: currentPageTitle
                                                if (StreamHeaderStore.isLikelyVideoStreamUrl(cleanSrc)) {
                                                    recordDetectedStream(cleanSrc, title, currentPageUrl, durationSec)
                                                }
                                            }
                                        }

                                        @JavascriptInterface
                                        fun onVideoState(hasVideo: Boolean, playing: Boolean) {
                                            mainHandler.post {
                                                val active = hasVideo ||
                                                    detectedStreams.any { !it.isLikelyAd } ||
                                                    liveState.isCapturing ||
                                                    isLikelyVideoPageUrl(currentPageUrl)
                                                hasVideoOnPage = active
                                                if (active && lastAutoOptionsUrl != currentPageUrl) {
                                                    lastAutoOptionsUrl = currentPageUrl
                                                    showVideoOptions = true
                                                }
                                                if (playing && lastAutoHideChromeUrl != currentPageUrl && !urlFieldFocused) {
                                                    lastAutoHideChromeUrl = currentPageUrl
                                                    isChromeVisible = false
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
                                        return scheme != "http" && scheme != "https"
                                    }

                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        val reqUrl = request?.url?.toString() ?: return null
                                        val accept = request.requestHeaders?.get("Accept")
                                        if (StreamHeaderStore.isLikelyVideoStreamUrl(reqUrl, accept) &&
                                            seenInterceptedUrls.size < 256 &&
                                            seenInterceptedUrls.add(reqUrl)
                                        ) {
                                            mainHandler.post {
                                                recordDetectedStream(reqUrl, currentPageTitle, currentPageUrl, 0.0)
                                            }
                                        }
                                        return null
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        if (!url.isNullOrBlank() && url != "about:blank") {
                                            val changedPage = url != currentPageUrl
                                            currentPageUrl = url
                                            urlInput = url
                                            if (changedPage) {
                                                val videoPage = isLikelyVideoPageUrl(url)
                                                hasVideoOnPage = videoPage || liveState.isCapturing
                                                showVideoOptions = videoPage || liveState.isCapturing
                                                if (videoPage) {
                                                    lastAutoOptionsUrl = url
                                                } else {
                                                    lastAutoOptionsUrl = ""
                                                    lastAutoHideChromeUrl = ""
                                                    isChromeVisible = true
                                                }
                                            }
                                        }
                                        canGoBack = view?.canGoBack() == true
                                        canGoForward = view?.canGoForward() == true
                                        if (url != "about:blank") {
                                            view?.evaluateJavascript(VIDEO_DETECTOR_JS, null)
                                        }
                                    }

                                    @Suppress("OVERRIDE_DEPRECATION")
                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: RenderProcessGoneDetail?
                                    ): Boolean {
                                        destroyWebViewSafely(view)
                                        if (webViewRef === view) {
                                            webViewRef = null
                                        }
                                        useSoftwareWebViewLayer = true
                                        rendererRecoveryNotice = true
                                        hasStartedBrowsing = false
                                        seenInterceptedUrls.clear()
                                        webViewGeneration++
                                        return true
                                    }
                                }

                                webViewRef = this
                                loadUrl(currentPageUrl)
                            }
                        },
                        onRelease = { view ->
                            destroyWebViewSafely(view)
                            if (webViewRef === view) {
                                webViewRef = null
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (rendererRecoveryNotice) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(10.dp)
                        .testTag("browser_renderer_recovered_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = strings.browserRendererRecoveredMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                rendererRecoveryNotice = false
                                normalizeAndLoad(currentPageUrl)
                            }
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { rendererRecoveryNotice = false }) {
                            Icon(Icons.Filled.Close, contentDescription = strings.cancel, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Long-Press Draggable Live Subtitle Overlay anywhere on screen
            val subStyle = preferences.subtitleStyle
            if (subStyle.enabled && !liveState.whisperMissing &&
                (liveState.isCapturing || liveState.translatedText.isNotBlank())
            ) {
                val density = LocalDensity.current
                val haptic = LocalHapticFeedback.current
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val containerHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(220f)
                    var subHeightPx by remember { mutableIntStateOf(110) }
                    var isDragging by remember { mutableStateOf(false) }
                    val baseFrac = remember(subStyle.dragVerticalFraction, subStyle.positionTop) {
                        if (subStyle.dragVerticalFraction in 0.04f..0.94f) {
                            subStyle.dragVerticalFraction
                        } else if (subStyle.positionTop) {
                            0.08f
                        } else {
                            0.74f
                        }
                    }
                    var dragFraction by remember(baseFrac) { mutableFloatStateOf(baseFrac) }
                    val availablePx = (containerHeightPx - subHeightPx - 16f).coerceAtLeast(0f)
                    val extraDpOffset = if (subStyle.dragVerticalFraction < 0f) {
                        with(density) { subStyle.verticalOffsetDp.dp.toPx() }
                    } else 0f
                    val yPx = ((availablePx * dragFraction) - extraDpOffset).coerceIn(8f, availablePx.coerceAtLeast(8f))

                    BrowserSubtitleOverlayBox(
                        liveState = liveState,
                        subStyle = subStyle,
                        strings = strings,
                        isDragging = isDragging,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset { IntOffset(0, yPx.roundToInt()) }
                            .fillMaxWidth(subStyle.maxWidthFraction.coerceIn(0.65f, 1.0f))
                            .padding(horizontal = 10.dp)
                            .onSizeChanged { subHeightPx = it.height }
                            .pointerInput(subStyle, containerHeightPx) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        isDragging = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragFraction = computeSubtitleDragFraction(
                                            currentFraction = dragFraction,
                                            positionTop = subStyle.positionTop,
                                            dragDeltaY = dragAmount.y,
                                            containerHeightPx = containerHeightPx
                                        )
                                    },
                                    onDragEnd = {
                                        isDragging = false
                                        onSubtitleStyleChange(
                                            subStyle.copy(
                                                dragVerticalFraction = dragFraction,
                                                positionTop = dragFraction < 0.35f,
                                                verticalOffsetDp = 0
                                            )
                                        )
                                    },
                                    onDragCancel = { isDragging = false }
                                )
                            }
                    )
                }
            }

            // Video Translation & Dubbing Options Panel — appears automatically once a video is placed/played
            val hasVideoReady = hasVideoOnPage || liveState.isCapturing || detectedStreams.any { !it.isLikelyAd }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = hasVideoReady && showVideoOptions,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)),
                    border = studioGlassBorder(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("browser_video_options_panel")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = strings.browserVideoOptionsTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { showVideoOptions = false },
                                modifier = Modifier.size(28.dp).testTag("browser_collapse_options_btn")
                            ) {
                                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = strings.cancel, modifier = Modifier.size(18.dp))
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (liveState.isCapturing) {
                                        onStopLiveTranslation()
                                    } else {
                                        requestLiveTranslationStart()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (liveState.isCapturing) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("browser_live_translate_btn")
                            ) {
                                Icon(
                                    imageVector = if (liveState.isCapturing) Icons.Filled.Stop else Icons.Filled.Translate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (liveState.isCapturing) strings.browserStopTranslateBtn else strings.browserLiveTranslateBtn,
                                    maxLines = 1
                                )
                            }

                            FilterChip(
                                selected = liveState.dubbingEnabled,
                                onClick = { onToggleBrowserDubbing(!liveState.dubbingEnabled) },
                                leadingIcon = {
                                    Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(strings.browserDubbingChip, maxLines = 1) },
                                modifier = Modifier.testTag("browser_dubbing_chip")
                            )

                            FilterChip(
                                selected = preferences.autoSpeakerGender,
                                onClick = { onToggleAutoSpeakerGender(!preferences.autoSpeakerGender) },
                                label = { Text("♂/♀", maxLines = 1) },
                                modifier = Modifier.testTag("browser_auto_gender_chip")
                            )

                            FilterChip(
                                selected = preferences.noiseSuppressionEnabled,
                                onClick = { onToggleNoiseSuppression(!preferences.noiseSuppressionEnabled) },
                                leadingIcon = {
                                    Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(strings.noiseSuppressionLabel, maxLines = 1) },
                                modifier = Modifier.testTag("browser_noise_filter_chip")
                            )

                            TargetLanguage.entries.forEach { tgt ->
                                FilterChip(
                                    selected = preferences.targetLanguage == tgt,
                                    onClick = { onTargetLanguageChange(tgt) },
                                    label = { Text(tgt.code.uppercase(), maxLines = 1) }
                                )
                            }

                            AssistChip(
                                onClick = { showSubtitleSheet = true },
                                leadingIcon = {
                                    Icon(Icons.Filled.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(strings.subtitleStyleBtn, maxLines = 1) },
                                modifier = Modifier.testTag("browser_subtitle_style_btn")
                            )
                        }
                    }
                }
                }
            }

            if (hasVideoReady && !showVideoOptions) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    border = studioGlassBorder(),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clickable { showVideoOptions = true }
                        .testTag("browser_expand_options_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Filled.Tune,
                            contentDescription = strings.browserVideoOptionsTitle,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = strings.browserVideoOptionsTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Bottom Overlay Stack: Whisper missing warning + Optional Studio Player Pill + Swipe-Up Reveal Handle
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (liveState.whisperMissing) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNavigateToModels() }
                    ) {
                        Text(
                            text = strings.whisperMissingAction,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                val nonAdStreams = detectedStreams.filter { !it.isLikelyAd }
                if (nonAdStreams.isNotEmpty()) {
                    val primary = nonAdStreams.first()
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("browser_detected_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${strings.browserDetectedCount} (${nonAdStreams.size})",
                                    style = MaterialTheme.typography.labelMedium,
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
                            if (nonAdStreams.size > 1) {
                                IconButton(
                                    onClick = { showStreamPicker = true },
                                    modifier = Modifier.testTag("browser_stream_list_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = strings.browserChooseStreamTitle)
                                }
                            }
                            Button(
                                onClick = { openStreamInStudio(primary) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("browser_translate_now_btn")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.browserOpenInPlayerBtn, maxLines = 1)
                            }
                        }
                    }
                }

                if (!isChromeVisible) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                        border = studioGlassBorder(),
                        modifier = Modifier
                            .pointerInput(Unit) {
                                detectVerticalDragGestures { _, dragAmount ->
                                    if (dragAmount < -10f) {
                                        isChromeVisible = true
                                    }
                                }
                            }
                            .clickable { isChromeVisible = true }
                            .testTag("browser_reveal_bars_handle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowUp,
                                contentDescription = strings.browserShowBarsHint,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = strings.browserShowBarsHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    if (showStreamPicker) {
        val listToPick = detectedStreams.filter { !it.isLikelyAd }.ifEmpty { detectedStreams }
        AlertDialog(
            onDismissRequest = { showStreamPicker = false },
            title = { Text(strings.browserChooseStreamTitle) },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(listToPick) { stream ->
                        OutlinedButton(
                            onClick = {
                                showStreamPicker = false
                                openStreamInStudio(stream)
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

    if (showSubtitleSheet) {
        SubtitleCustomizerSheet(
            style = preferences.subtitleStyle,
            strings = strings,
            onStyleChange = onSubtitleStyleChange,
            onDismiss = { showSubtitleSheet = false }
        )
    }
}

@Composable
private fun BrowserSubtitleOverlayBox(
    liveState: BrowserLiveTranslationState,
    subStyle: SubtitleStyle,
    strings: UiStrings,
    isDragging: Boolean = false,
    modifier: Modifier = Modifier
) {
    val bgColor = Color(subStyle.backgroundColorArgb).copy(alpha = subStyle.backgroundAlpha.coerceAtLeast(0.45f))
    val txtColor = Color(subStyle.textColorArgb)
    val maxLines = subStyle.maxLines.coerceIn(1, 5)
    val lineHeightSp = (subStyle.fontSizeSp * subStyle.lineSpacingMultiplier.coerceIn(1.0f, 1.6f)).sp

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .then(
                if (isDragging) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                else Modifier
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("browser_live_subtitle_overlay")
    ) {
        if (isDragging) {
            Icon(
                imageVector = Icons.Filled.DragIndicator,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
        if (liveState.detectedSpeakerGender != null && liveState.isCapturing) {
            val speakerLabel = if (liveState.detectedSpeakerGender == VoiceGender.FEMALE) {
                "♀ ${strings.detectedSpeakerFemale}"
            } else {
                "♂ ${strings.detectedSpeakerMale}"
            }
            Text(
                text = speakerLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
        if (liveState.translatedText.isNotBlank()) {
            val rtl = liveState.translatedText.any { Character.UnicodeBlock.of(it) == Character.UnicodeBlock.ARABIC }
            CompositionLocalProvider(
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                Text(
                    text = liveState.translatedText,
                    color = txtColor,
                    fontSize = subStyle.fontSizeSp.sp,
                    lineHeight = lineHeightSp,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (subStyle.boldShadow) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        shadow = if (subStyle.boldShadow) {
                            Shadow(color = Color.Black, offset = Offset(1.5f, 1.5f), blurRadius = 3f)
                        } else {
                            null
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (subStyle.showBilingual &&
                liveState.originalText.isNotBlank() &&
                liveState.originalText != liveState.translatedText
            ) {
                Spacer(Modifier.height(3.dp))
                val origRtl = liveState.originalText.any { Character.UnicodeBlock.of(it) == Character.UnicodeBlock.ARABIC }
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (origRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    Text(
                        text = liveState.originalText,
                        color = txtColor.copy(alpha = 0.82f),
                        fontSize = (subStyle.fontSizeSp * 0.76f).sp,
                        maxLines = maxLines.coerceAtMost(3),
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = strings.browserLiveListeningHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White
                )
            }
        }
    }
}

private const val VIDEO_DETECTOR_JS = """
(function() {
  if (window.__osamaVideoHooked) return;
  window.__osamaVideoHooked = true;
  function reportVideo(v) {
    if (!v) return;
    var src = v.currentSrc || v.src || '';
    if (!src) {
      var s = v.querySelector('source');
      if (s) src = s.src || '';
    }
    var dur = (typeof v.duration === 'number' && isFinite(v.duration)) ? v.duration : 0;
    if (src && window.OsamaBrowser) {
      window.OsamaBrowser.onMediaSource(src, document.title || '', dur);
    }
  }
  function scanAll() {
    var vids = document.querySelectorAll('video');
    var hasVid = false;
    var anyPlaying = false;
    for (var i = 0; i < vids.length; i++) {
      var v = vids[i];
      if ((v.currentSrc || v.src || v.readyState >= 1 || v.videoWidth > 0)) {
        hasVid = true;
      }
      if (!v.paused && !v.ended && v.readyState >= 2) {
        anyPlaying = true;
      }
      reportVideo(v);
    }
    if (window.OsamaBrowser && window.OsamaBrowser.onVideoState) {
      window.OsamaBrowser.onVideoState(hasVid, anyPlaying);
    }
  }
  document.addEventListener('play', function(e) {
    if (e && e.target && e.target.tagName === 'VIDEO') {
      reportVideo(e.target);
      if (window.OsamaBrowser && window.OsamaBrowser.onVideoState) {
        window.OsamaBrowser.onVideoState(true, true);
      }
    }
  }, true);
  document.addEventListener('playing', function(e) {
    if (e && e.target && e.target.tagName === 'VIDEO') {
      if (window.OsamaBrowser && window.OsamaBrowser.onVideoState) {
        window.OsamaBrowser.onVideoState(true, true);
      }
    }
  }, true);
  document.addEventListener('loadedmetadata', function(e) {
    if (e && e.target && e.target.tagName === 'VIDEO') {
      reportVideo(e.target);
      if (window.OsamaBrowser && window.OsamaBrowser.onVideoState) {
        window.OsamaBrowser.onVideoState(true, !e.target.paused);
      }
    }
  }, true);
  document.addEventListener('durationchange', function(e) {
    if (e && e.target && e.target.tagName === 'VIDEO') reportVideo(e.target);
  }, true);
  scanAll();
  setInterval(scanAll, 1500);
})();
"""

internal fun normalizeBrowserUrlOrSearch(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "https://www.google.com/"
    return when {
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
        else -> "https://www.google.com/search?q=" + URLEncoder.encode(trimmed, "UTF-8")
    }
}

internal fun isLikelyVideoPageUrl(url: String): Boolean {
    val lower = url.lowercase()
    if (lower.startsWith("https://www.google.") && !lower.contains("/video")) return false
    return lower.contains("/watch") ||
        lower.contains("youtu.be/") ||
        lower.contains("/shorts/") ||
        lower.contains("/video/") ||
        lower.contains("/videos/") ||
        lower.contains("vimeo.com/") ||
        lower.contains("dailymotion.com/video") ||
        lower.contains("twitch.tv/") ||
        lower.contains(".mp4") ||
        lower.contains(".m3u8") ||
        lower.contains(".webm") ||
        lower.contains(".mkv")
}

private fun isHeadlessNoRenderNodeEmulator(): Boolean {
    val hasDrmNode = runCatching {
        val driDir = File("/dev/dri")
        File("/dev/dri/renderD128").exists() ||
            File("/dev/dri/card0").exists() ||
            (driDir.isDirectory && (driDir.listFiles()?.any { it.name.startsWith("renderD") } == true))
    }.getOrDefault(false)
    if (hasDrmNode) return false

    val signature = listOf(
        Build.FINGERPRINT,
        Build.HARDWARE,
        Build.PRODUCT,
        Build.MODEL,
        Build.DEVICE,
        Build.BOARD,
        Build.BRAND,
        Build.MANUFACTURER
    ).joinToString(" ").lowercase()

    return signature.contains("ranchu") ||
        signature.contains("goldfish") ||
        signature.contains("cuttlefish") ||
        signature.contains("cutf") ||
        signature.contains("cf_") ||
        signature.contains("vsoc") ||
        signature.contains("gce") ||
        signature.contains("qemu") ||
        signature.contains("virtio") ||
        signature.contains("emulator") ||
        signature.contains("sdk_gphone") ||
        signature.contains("generic")
}

private fun destroyWebViewSafely(view: WebView?) {
    if (view == null) return
    runCatching { (view.parent as? ViewGroup)?.removeView(view) }
    runCatching { view.stopLoading() }
    runCatching { view.removeJavascriptInterface("OsamaBrowser") }
    runCatching { view.destroy() }
}

@Composable
private fun BrowserStartHub(
    strings: UiStrings,
    isIncognito: Boolean,
    onOpenBookmark: (QuickBookmark) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .background(
                if (isIncognito) Color(0xFF140E26) else MaterialTheme.colorScheme.background
            ),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = studioGlassBorder()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isIncognito) Icons.Filled.PrivacyTip else Icons.Filled.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = strings.browserQuickSitesLabel,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = strings.browserNoVideoYetTip,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        items(DEFAULT_BOOKMARKS) { bm ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = studioGlassBorder(),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenBookmark(bm) }
                    .testTag("browser_hub_${bm.label.lowercase()}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = bm.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = bm.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Translate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}
