package com.example.player

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Color
import android.graphics.Outline
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.example.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

class YouTubePlayerController(
    private val onRequestNextTrack: () -> Unit,
    private val onPlaybackError: (Song?, Int) -> Unit = { _, _ -> },
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var webViewContextWrapper: MutableContextWrapper? = null
    private var hostContainer: FrameLayout? = null
    private var hostCornerRadiusDp: Float = 20f
    private var webView: WebView? = null
    private var isPlayerReady = false
    private var isPageLoaded = false
    private var isInSignInFlow = false
    private var pendingVideoId: String? = null
    private var pendingStartSeconds: Int = 0
    private var currentVolumePercent: Int = 100
    private var currentPlaybackRate: Float = 1.0f
    private var hasRetriedEmbedLoad = false

    private val readyWatchdogRunnable = Runnable {
        if (!isPlayerReady && !isInSignInFlow && !pendingVideoId.isNullOrBlank()) {
            val wv = webView
            if (wv != null && !hasRetriedEmbedLoad) {
                hasRetriedEmbedLoad = true
                loadEmbedHtml(wv)
                scheduleReadyWatchdog()
            } else {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = "Video took too long to load. Tap Play to retry.",
                    )
                }
            }
        }
    }

    private fun scheduleReadyWatchdog() {
        mainHandler.removeCallbacks(readyWatchdogRunnable)
        mainHandler.postDelayed(readyWatchdogRunnable, READY_WATCHDOG_MS)
    }

    private fun cancelReadyWatchdog() {
        mainHandler.removeCallbacks(readyWatchdogRunnable)
    }

    fun getOrCreateHostContainer(context: Context, cornerRadiusDp: Float = 20f): FrameLayout {
        hostCornerRadiusDp = cornerRadiusDp
        val container = hostContainer?.also { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
        } ?: FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
            clipToOutline = cornerRadiusDp > 0f
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val radiusPx = (hostCornerRadiusDp * view.resources.displayMetrics.density)
                        .coerceAtLeast(0f)
                    outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                }
            }
            hostContainer = this
        }

        val childView = getOrCreateWebView(context)
        if (childView.parent !== container) {
            (childView.parent as? ViewGroup)?.removeView(childView)
            container.removeAllViews()
            container.addView(
                childView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        val shouldClip = cornerRadiusDp > 0f
        if (container.clipToOutline != shouldClip) {
            container.clipToOutline = shouldClip
        }
        if (shouldClip) {
            container.invalidateOutline()
        }
        return container
    }

    fun updateHostContainer(container: FrameLayout, cornerRadiusDp: Float, visible: Boolean) {
        if (hostCornerRadiusDp != cornerRadiusDp) {
            hostCornerRadiusDp = cornerRadiusDp
            container.clipToOutline = cornerRadiusDp > 0f
            runCatching { container.invalidateOutline() }
        }
        val desiredVisibility = if (visible) View.VISIBLE else View.INVISIBLE
        val visibilityChanged = container.visibility != desiredVisibility
        if (visibilityChanged) {
            container.visibility = desiredVisibility
            if (visible) {
                runCatching {
                    webView?.let { wv ->
                        wv.onResume()
                        wv.resumeTimers()
                        if (isPlayerReady && !pendingVideoId.isNullOrBlank()) {
                            wv.evaluateJavascript("window.kfEnsureAutoplay();", null)
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(context: Context): View {
        webView?.let { existing ->
            runCatching {
                webViewContextWrapper?.baseContext = context
                existing.onResume()
                existing.resumeTimers()
            }
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }

        val appContext = context.applicationContext
        val wrapper = MutableContextWrapper(context)
        val created = runCatching {
            WebView(wrapper).apply {
                setBackgroundColor(Color.BLACK)
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    @Suppress("DEPRECATION")
                    databaseEnabled = true
                    @Suppress("DEPRECATION")
                    setRenderPriority(WebSettings.RenderPriority.HIGH)
                    loadsImagesAutomatically = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    cacheMode = WebSettings.LOAD_DEFAULT
                    useWideViewPort = false
                    loadWithOverviewMode = false
                    builtInZoomControls = false
                    displayZoomControls = false
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    runCatching {
                        val defaultUa = WebSettings.getDefaultUserAgent(appContext)
                        userAgentString = sanitizeUserAgent(defaultUa)
                    }
                }
                runCatching {
                    CookieManager.getInstance().let { cookieManager ->
                        cookieManager.setAcceptCookie(true)
                        cookieManager.setAcceptThirdPartyCookies(this, true)
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onCreateWindow(
                        view: WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: Message?,
                    ): Boolean {
                        val hitUrl = view?.hitTestResult?.extra.orEmpty()
                        if (isAuthOrSignInUrl(hitUrl)) {
                            enterSignInFlow(hitUrl)
                        }
                        return false
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        runCatching { CookieManager.getInstance().flush() }
                        if (!isInSignInFlow) {
                            isPageLoaded = true
                        } else if (isPostSignInYouTubeLanding(url.orEmpty())) {
                            restoreEmbedPlayer()
                        }
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val uri = request?.url ?: return false
                        val urlStr = uri.toString()
                        val host = uri.host.orEmpty().lowercase()

                        if (isAuthOrSignInUrl(urlStr)) {
                            if (!isInSignInFlow) {
                                enterSignInFlow(urlStr)
                                return true
                            }
                            return false
                        }

                        if (isInSignInFlow) {
                            if (isPostSignInYouTubeLanding(urlStr)) {
                                runCatching { CookieManager.getInstance().flush() }
                                restoreEmbedPlayer()
                                return true
                            }
                            return uri.scheme != "https"
                        }

                        // Never bounce the user out of the app for iframe sub-frame or player URLs
                        if (request.isForMainFrame != true) {
                            return false
                        }

                        if (uri.scheme == "https" &&
                            (host == "www.youtube.com" || host == "youtube.com" || host == "m.youtube.com" || host == "youtu.be" || host == "www.youtube-nocookie.com")
                        ) {
                            val path = uri.path.orEmpty()
                            return !(path.startsWith("/embed/") || path.startsWith("/iframe_api"))
                        }
                        return uri.scheme != "https"
                    }

                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: RenderProcessGoneDetail?,
                    ): Boolean {
                        mainHandler.post {
                            cancelReadyWatchdog()
                            if (view == webView) {
                                val container = hostContainer
                                runCatching {
                                    (view?.parent as? ViewGroup)?.removeView(view)
                                    view?.destroy()
                                }
                                webView = null
                                isPlayerReady = false
                                isPageLoaded = false
                                if (container != null) {
                                    val replacement = getOrCreateWebView(container.context)
                                    container.removeAllViews()
                                    container.addView(
                                        replacement,
                                        FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                        ),
                                    )
                                    if (!pendingVideoId.isNullOrBlank()) {
                                        scheduleReadyWatchdog()
                                        _state.update { it.copy(isPlaying = false, isBuffering = true, errorMessage = null) }
                                        return@post
                                    }
                                }
                            }
                            _state.update {
                                it.copy(
                                    isPlaying = false,
                                    isBuffering = false,
                                    errorMessage = "Video player restarted. Tap Play to retry.",
                                )
                            }
                        }
                        return true
                    }
                }
                addJavascriptInterface(PlayerJsBridge(), "AndroidBridge")
                loadEmbedHtml(this)
            }
        }.getOrNull()

        if (created == null) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Video player unavailable on this device",
                )
            }
            return FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }
        }

        webViewContextWrapper = wrapper
        webView = created
        return created
    }

    private fun loadEmbedHtml(targetWebView: WebView) {
        isPageLoaded = false
        isPlayerReady = false
        runCatching {
            targetWebView.onResume()
            targetWebView.resumeTimers()
            targetWebView.loadDataWithBaseURL(
                "$APP_EMBED_ORIGIN/",
                IFRAME_PLAYER_HTML,
                "text/html",
                "utf-8",
                null,
            )
        }
    }

    private fun enterSignInFlow(authUrl: String) {
        mainHandler.post {
            val wv = webView ?: return@post
            cancelReadyWatchdog()
            isInSignInFlow = true
            isPlayerReady = false
            isPageLoaded = false
            _state.update { it.copy(isBuffering = false, errorMessage = null) }
            wv.loadUrl(authUrl)
        }
    }

    private fun restoreEmbedPlayer() {
        mainHandler.post {
            val wv = webView ?: return@post
            if (!isInSignInFlow) return@post
            isInSignInFlow = false
            loadEmbedHtml(wv)
        }
    }

    fun playSong(
        displaySong: Song,
        videoId: String,
        queue: List<Song>,
        index: Int,
        startPositionMs: Long = 0L,
    ) {
        val currentVol = _state.value.volume
        _state.update {
            it.copy(
                currentSong = displaySong,
                queue = queue,
                currentIndex = index,
                isPlaying = false,
                isBuffering = true,
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = displaySong.durationMs,
                volume = currentVol,
                errorMessage = null,
            )
        }

        val cleanId = videoId.trim()
        if (cleanId.isBlank()) {
            cancelReadyWatchdog()
            _state.update { it.copy(isBuffering = false, errorMessage = "Invalid video ID") }
            return
        }

        hasRetriedEmbedLoad = false
        val startSec = (startPositionMs.coerceAtLeast(0L) / 1000L).toInt()
        pendingVideoId = cleanId
        pendingStartSeconds = startSec
        mainHandler.post {
            runCatching {
                webView?.let { wv ->
                    wv.onResume()
                    wv.resumeTimers()
                }
            }
        }
        if (isInSignInFlow) {
            restoreEmbedPlayer()
            scheduleReadyWatchdog()
        } else if (isPlayerReady) {
            cancelReadyWatchdog()
            evalJs("window.kfLoadVideo(${JSONObject.quote(cleanId)}, $startSec);")
        } else {
            scheduleReadyWatchdog()
        }
    }

    fun playSong(song: Song, queue: List<Song>, index: Int, startPositionMs: Long = 0L) {
        playSong(
            displaySong = song,
            videoId = song.id,
            queue = queue,
            index = index,
            startPositionMs = startPositionMs,
        )
    }

    fun hasLoadedMedia(): Boolean = _state.value.currentSong != null

    fun togglePlayPause() {
        val song = _state.value.currentSong ?: return
        if (_state.value.isPlaying) {
            pause()
        } else {
            if (!isPlayerReady && pendingVideoId.isNullOrBlank()) {
                pendingVideoId = song.id
            }
            if (!isPlayerReady) {
                hasRetriedEmbedLoad = false
                webView?.let { wv ->
                    loadEmbedHtml(wv)
                    scheduleReadyWatchdog()
                }
                _state.update { it.copy(isBuffering = true, errorMessage = null) }
            } else {
                play()
            }
        }
    }

    fun play() {
        if (_state.value.currentSong == null) return
        evalJs("window.kfPlay();")
    }

    fun pause() {
        evalJs("window.kfPause();")
        _state.update { it.copy(isPlaying = false) }
    }

    fun stopAndReset() {
        cancelReadyWatchdog()
        pendingVideoId = null
        pendingStartSeconds = 0
        if (isInSignInFlow) {
            restoreEmbedPlayer()
        } else {
            evalJs("window.kfStop();")
        }
        _state.value = PlayerState(volume = _state.value.volume)
    }

    fun seekTo(positionMs: Long) {
        val dur = _state.value.durationMs
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        _state.update { it.copy(positionMs = clamped) }
        val seconds = clamped / 1000.0
        evalJs("window.kfSeekTo($seconds);")
    }

    fun seekBy(deltaMs: Long) {
        seekTo(_state.value.positionMs + deltaMs)
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        currentVolumePercent = (clamped * 100f).toInt().coerceIn(0, 100)
        _state.update { it.copy(volume = clamped) }
        evalJs("window.kfSetVolume($currentVolumePercent);")
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        currentPlaybackRate = clamped
        evalJs("window.kfSetPlaybackRate($clamped);")
    }

    fun updateQueueContextOnly(queue: List<Song>, index: Int) {
        _state.update {
            it.copy(
                queue = queue,
                currentIndex = index.coerceIn(0, (queue.size - 1).coerceAtLeast(0)),
                currentSong = queue.getOrNull(index) ?: it.currentSong,
            )
        }
    }

    fun onHostStop() {
        if (_state.value.isPlaying) {
            pause()
        }
        mainHandler.post { runCatching { webView?.onPause() } }
    }

    fun onHostStart() {
        mainHandler.post {
            runCatching {
                webView?.let { wv ->
                    wv.onResume()
                    wv.resumeTimers()
                }
            }
        }
    }

    fun release() {
        cancelReadyWatchdog()
        mainHandler.post {
            runCatching {
                webView?.apply {
                    stopLoading()
                    removeJavascriptInterface("AndroidBridge")
                    (parent as? ViewGroup)?.removeView(this)
                    loadUrl("about:blank")
                    destroy()
                }
                hostContainer?.let { container ->
                    container.removeAllViews()
                    (container.parent as? ViewGroup)?.removeView(container)
                }
            }
            webView = null
            hostContainer = null
            webViewContextWrapper = null
            isPlayerReady = false
            isPageLoaded = false
            pendingVideoId = null
            pendingStartSeconds = 0
        }
    }

    private fun evalJs(script: String) {
        mainHandler.post {
            val wv = webView ?: return@post
            if (isPageLoaded || isPlayerReady) {
                runCatching { wv.evaluateJavascript(script, null) }
            }
        }
    }

    private inner class PlayerJsBridge {
        @JavascriptInterface
        fun onReady() {
            mainHandler.post {
                cancelReadyWatchdog()
                isPlayerReady = true
                evalJs("window.kfSetVolume($currentVolumePercent);")
                evalJs("window.kfSetPlaybackRate($currentPlaybackRate);")
                val videoToLoad = pendingVideoId
                val startSec = pendingStartSeconds
                if (!videoToLoad.isNullOrBlank()) {
                    evalJs("window.kfLoadVideo(${JSONObject.quote(videoToLoad)}, $startSec);")
                }
            }
        }

        @JavascriptInterface
        fun onStateChange(stateCode: Int, positionMs: Long, durationMs: Long) {
            mainHandler.post {
                val safeDur = if (durationMs > 0L) durationMs else _state.value.durationMs
                val safePos = positionMs.coerceAtLeast(0L)
                when (stateCode) {
                    STATE_PLAYING -> {
                        cancelReadyWatchdog()
                        _state.update {
                            it.copy(
                                isPlaying = true,
                                isBuffering = false,
                                positionMs = safePos,
                                durationMs = safeDur,
                                errorMessage = null,
                            )
                        }
                    }
                    STATE_PAUSED -> {
                        _state.update {
                            it.copy(
                                isPlaying = false,
                                isBuffering = false,
                                positionMs = safePos,
                                durationMs = safeDur,
                            )
                        }
                    }
                    STATE_BUFFERING -> {
                        _state.update {
                            it.copy(
                                isBuffering = true,
                                positionMs = safePos,
                                durationMs = safeDur,
                            )
                        }
                    }
                    STATE_CUED -> {
                        _state.update {
                            it.copy(
                                isPlaying = false,
                                isBuffering = false,
                                durationMs = safeDur,
                            )
                        }
                    }
                    STATE_ENDED -> {
                        _state.update {
                            it.copy(
                                isPlaying = false,
                                isBuffering = false,
                                positionMs = safeDur,
                                durationMs = safeDur,
                            )
                        }
                        onRequestNextTrack()
                    }
                }
            }
        }

        @JavascriptInterface
        fun onProgress(positionMs: Long, durationMs: Long) {
            mainHandler.post {
                _state.update { current ->
                    current.copy(
                        positionMs = positionMs.coerceAtLeast(0L),
                        durationMs = if (durationMs > 0L) durationMs else current.durationMs,
                    )
                }
            }
        }

        @JavascriptInterface
        fun onError(errorCode: Int) {
            mainHandler.post {
                cancelReadyWatchdog()
                val message = mapYouTubeErrorMessage(errorCode)
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = message,
                    )
                }
                onPlaybackError(_state.value.currentSong, errorCode)
            }
        }
    }

    companion object {
        private const val APP_EMBED_ORIGIN = "https://com.aistudio.aethertv.kxmzqr"
        private const val READY_WATCHDOG_MS = 9_000L
        private const val STATE_ENDED = 0
        private const val STATE_PLAYING = 1
        private const val STATE_PAUSED = 2
        private const val STATE_BUFFERING = 3
        private const val STATE_CUED = 5

        fun mapYouTubeErrorMessage(code: Int): String = when (code) {
            2 -> "Invalid video parameter"
            5 -> "HTML5 player error"
            100 -> "Video unavailable or removed"
            101, 150, 152, 153 -> "Embedding restricted by video owner"
            else -> "Playback unavailable ($code)"
        }

        internal fun sanitizeUserAgent(defaultUa: String): String {
            return defaultUa
                .replace(Regex(""";\s*wv\b"""), "")
                .replace("Version/4.0 ", "")
                .trim()
        }

        internal fun isAuthOrSignInUrl(url: String): Boolean {
            val lower = url.trim().lowercase()
            if (!lower.startsWith("https://")) return false
            val host = runCatching { java.net.URI(lower).host.orEmpty() }.getOrDefault("")
            if (host == "accounts.google.com" ||
                host == "accounts.youtube.com" ||
                host == "gds.google.com" ||
                host == "consent.youtube.com" ||
                host == "consent.google.com" ||
                host == "myaccount.google.com"
            ) {
                return true
            }
            if (host == "www.youtube.com" || host == "youtube.com" || host == "m.youtube.com") {
                val path = runCatching { java.net.URI(lower).path.orEmpty() }.getOrDefault("")
                return path.startsWith("/signin") ||
                    path.startsWith("/servicelogin") ||
                    path.startsWith("/accountchooser")
            }
            return false
        }

        internal fun isPostSignInYouTubeLanding(url: String): Boolean {
            val lower = url.trim().lowercase()
            if (!lower.startsWith("https://")) return false
            val uri = runCatching { java.net.URI(lower) }.getOrNull() ?: return false
            val host = uri.host.orEmpty()
            val path = uri.path.orEmpty()
            val isYouTubeHost = host == "www.youtube.com" || host == "m.youtube.com" || host == "youtube.com"
            if (!isYouTubeHost) return false
            return !path.startsWith("/signin") &&
                !path.startsWith("/servicelogin") &&
                !path.startsWith("/accountchooser") &&
                !path.startsWith("/embed/") &&
                !path.startsWith("/iframe_api") &&
                !lower.contains("accounts.google")
        }

        internal val IFRAME_PLAYER_HTML = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="referrer" content="strict-origin-when-cross-origin" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
              <style>
                html, body {
                  margin: 0;
                  padding: 0;
                  width: 100%;
                  height: 100%;
                  background: #000000;
                  overflow: hidden;
                }
                #player {
                  position: absolute;
                  top: 0;
                  left: 0;
                  width: 100%;
                  height: 100%;
                }
              </style>
            </head>
            <body>
              <div id="player"></div>
              <script src="https://www.youtube.com/iframe_api"></script>
              <script>
                var player = null;
                var progressTimer = null;
                var autoplayTimer = null;
                var pendingId = null;
                var pendingStart = 0;
                var pendingVol = 100;
                var wantAutoplay = false;
                var autoplayRetries = 0;
                var lastSentPosMs = -1;

                function enforceHighQuality() {
                  if (!player) return;
                  try {
                    if (typeof player.setPlaybackQualityRange === 'function') {
                      player.setPlaybackQualityRange('hd720', 'hd1080');
                    }
                    if (typeof player.setPlaybackQuality === 'function') {
                      player.setPlaybackQuality('hd1080');
                    }
                  } catch (e) {}
                }

                function startProgressTimer() {
                  stopProgressTimer();
                  progressTimer = setInterval(function() {
                    if (!player || typeof player.getCurrentTime !== 'function') return;
                    if (typeof player.getPlayerState === 'function' && player.getPlayerState() !== 1) return;
                    var pos = Math.max(0, Math.floor((player.getCurrentTime() || 0) * 1000));
                    if (lastSentPosMs >= 0 && Math.abs(pos - lastSentPosMs) < 400) return;
                    lastSentPosMs = pos;
                    var dur = Math.max(0, Math.floor((player.getDuration() || 0) * 1000));
                    if (window.AndroidBridge) {
                      window.AndroidBridge.onProgress(pos, dur);
                    }
                  }, 650);
                }

                function stopProgressTimer() {
                  if (progressTimer !== null) {
                    clearInterval(progressTimer);
                    progressTimer = null;
                  }
                }

                function scheduleAutoplayRetry() {
                  if (autoplayTimer !== null) {
                    clearTimeout(autoplayTimer);
                    autoplayTimer = null;
                  }
                  if (!wantAutoplay || autoplayRetries >= 5) return;
                  autoplayRetries++;
                  autoplayTimer = setTimeout(function() {
                    autoplayTimer = null;
                    window.kfEnsureAutoplay();
                  }, 320);
                }

                function onYouTubeIframeAPIReady() {
                  player = new YT.Player('player', {
                    width: '100%',
                    height: '100%',
                    videoId: pendingId || '',
                    playerVars: {
                      autoplay: 1,
                      playsinline: 1,
                      controls: 1,
                      rel: 0,
                      modestbranding: 1,
                      iv_load_policy: 3,
                      vq: 'hd1080',
                      hd: 1,
                      enablejsapi: 1,
                      origin: '$APP_EMBED_ORIGIN',
                      widget_referrer: '$APP_EMBED_ORIGIN'
                    },
                    events: {
                      onReady: function() {
                        try { player.setVolume(pendingVol); } catch (e) {}
                        enforceHighQuality();
                        if (window.AndroidBridge) {
                          pendingId = null;
                          pendingStart = 0;
                          window.AndroidBridge.onReady();
                        } else if (pendingId) {
                          var idToPlay = pendingId;
                          var startSec = pendingStart || 0;
                          pendingId = null;
                          pendingStart = 0;
                          wantAutoplay = true;
                          player.loadVideoById({ videoId: idToPlay, startSeconds: startSec, suggestedQuality: 'hd1080' });
                          enforceHighQuality();
                          try { player.playVideo(); } catch (e) {}
                          scheduleAutoplayRetry();
                        }
                      },
                      onStateChange: function(event) {
                        var st = event.data;
                        var pos = Math.max(0, Math.floor((player.getCurrentTime() || 0) * 1000));
                        var dur = Math.max(0, Math.floor((player.getDuration() || 0) * 1000));
                        if (st === 1) {
                          wantAutoplay = false;
                          enforceHighQuality();
                          startProgressTimer();
                        } else {
                          if (st === 3 || st === 5) {
                            enforceHighQuality();
                          }
                          stopProgressTimer();
                          if ((st === 5 || st === -1) && wantAutoplay) {
                            try { player.playVideo(); } catch (e) {}
                            scheduleAutoplayRetry();
                          }
                        }
                        if (window.AndroidBridge) {
                          window.AndroidBridge.onStateChange(st, pos, dur);
                        }
                      },
                      onError: function(event) {
                        wantAutoplay = false;
                        stopProgressTimer();
                        if (window.AndroidBridge) {
                          window.AndroidBridge.onError(event.data || -1);
                        }
                      }
                    }
                  });
                  try {
                    var ifr = document.querySelector('#player iframe') || (player && player.getIframe && player.getIframe());
                    if (ifr) {
                      if (!ifr.getAttribute('referrerpolicy')) {
                        ifr.setAttribute('referrerpolicy', 'strict-origin-when-cross-origin');
                      }
                      var allow = ifr.getAttribute('allow') || '';
                      if (allow.indexOf('autoplay') === -1) {
                        ifr.setAttribute('allow', allow ? (allow + '; autoplay; encrypted-media') : 'autoplay; encrypted-media');
                      }
                    }
                  } catch (e) {}
                }

                window.kfEnsureAutoplay = function() {
                  if (!wantAutoplay || !player || typeof player.getPlayerState !== 'function') return;
                  try {
                    var st = player.getPlayerState();
                    if (st === 5 || st === 2 || st === -1) {
                      player.playVideo();
                    }
                  } catch (e) {}
                };

                window.kfLoadVideo = function(videoId, startSeconds) {
                  if (!videoId) return;
                  var startSec = Math.max(0, startSeconds || 0);
                  wantAutoplay = true;
                  autoplayRetries = 0;
                  lastSentPosMs = -1;
                  if (player && typeof player.loadVideoById === 'function') {
                    player.loadVideoById({ videoId: videoId, startSeconds: startSec, suggestedQuality: 'hd1080' });
                    enforceHighQuality();
                    try { player.playVideo(); } catch (e) {}
                    scheduleAutoplayRetry();
                  } else {
                    pendingId = videoId;
                    pendingStart = startSec;
                  }
                };

                window.kfPlay = function() {
                  wantAutoplay = true;
                  if (player && typeof player.playVideo === 'function') {
                    player.playVideo();
                  }
                };

                window.kfPause = function() {
                  wantAutoplay = false;
                  if (player && typeof player.pauseVideo === 'function') {
                    player.pauseVideo();
                  }
                };

                window.kfStop = function() {
                  wantAutoplay = false;
                  stopProgressTimer();
                  pendingId = null;
                  pendingStart = 0;
                  if (player && typeof player.stopVideo === 'function') {
                    player.stopVideo();
                  }
                };

                window.kfSeekTo = function(seconds) {
                  if (player && typeof player.seekTo === 'function') {
                    player.seekTo(seconds, true);
                  }
                };

                window.kfSetVolume = function(percent) {
                  pendingVol = percent;
                  if (player && typeof player.setVolume === 'function') {
                    player.setVolume(percent);
                  }
                };

                window.kfSetPlaybackRate = function(rate) {
                  if (player && typeof player.setPlaybackRate === 'function') {
                    try { player.setPlaybackRate(rate); } catch (e) {}
                  }
                };
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
