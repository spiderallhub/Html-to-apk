package com.studio.spiderallsiteallinonew

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var swipeRefresh: SwipeRefreshLayout? = null
    private var splashOverlay: LinearLayout? = null
    private var splashDismissed = false

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraImageUri: Uri? = null
    private var cameraVideoUri: Uri? = null
    private var pendingWebPermissionRequest: PermissionRequest? = null
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null
    private var pendingGeoOrigin: String? = null

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = filePathCallback ?: return@registerForActivityResult
            var results: Array<Uri>? = null

            if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val clip = data?.clipData
                if (clip != null && clip.itemCount > 0) {
                    val uris = ArrayList<Uri>(clip.itemCount)
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i)?.uri?.let { uris.add(it) }
                    }
                    if (uris.isNotEmpty()) {
                        results = uris.toTypedArray()
                    }
                } else if (data?.data != null) {
                    results = arrayOf(data.data!!)
                } else if (cameraImageUri != null) {
                    results = arrayOf(cameraImageUri!!)
                } else if (cameraVideoUri != null) {
                    results = arrayOf(cameraVideoUri!!)
                }
            }

            filePathCallback = null
            cameraImageUri = null
            cameraVideoUri = null
            callback.onReceiveValue(results)
        }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            pendingWebPermissionRequest?.let { req ->
                val grantedResources = ArrayList<String>()
                for (resource in req.resources) {
                    when (resource) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                            if (grants[Manifest.permission.CAMERA] == true ||
                                hasPermission(Manifest.permission.CAMERA)
                            ) {
                                grantedResources.add(resource)
                            }
                        }
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                            if (grants[Manifest.permission.RECORD_AUDIO] == true ||
                                hasPermission(Manifest.permission.RECORD_AUDIO)
                            ) {
                                grantedResources.add(resource)
                            }
                        }
                        else -> grantedResources.add(resource)
                    }
                }
                if (grantedResources.isNotEmpty()) {
                    req.grant(grantedResources.toTypedArray())
                } else {
                    req.deny()
                }
                pendingWebPermissionRequest = null
            }

            pendingGeoCallback?.let { geoCb ->
                val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                    hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
                    hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                geoCb.invoke(pendingGeoOrigin, ok, false)
                pendingGeoCallback = null
                pendingGeoOrigin = null
            }
        }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val launchColor = Color.parseColor("#0B1120")
        val fgColor = ContextCompat.getColor(this, R.color.launch_fg)
        val subColor = ContextCompat.getColor(this, R.color.launch_sub)

        window.setBackgroundDrawable(ColorDrawable(launchColor))
        // Auto sensor orientation
        // Normal screen sleep behavior

        val fullscreenMode = false
        if (fullscreenMode) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            enableEdgeToEdge()
            @Suppress("DEPRECATION")
            window.statusBarColor = launchColor
            @Suppress("DEPRECATION")
            window.navigationBarColor = launchColor
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }

        val rootLayout = FrameLayout(this).apply {
            setBackgroundColor(launchColor)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val safeContentFrame = FrameLayout(this).apply {
            setBackgroundColor(launchColor)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val contentView: View = if (false) {
            SwipeRefreshLayout(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                setOnRefreshListener {
                    webView.reload()
                }
                addView(webView)
                swipeRefresh = this
            }
        } else {
            webView
        }

        safeContentFrame.addView(contentView)
        rootLayout.addView(safeContentFrame)

        if (true) {
            val splash = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(launchColor)
                setPadding(dp(32), dp(32), dp(32), dp(32))
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )

                val iconView = ImageView(context).apply {
                    setImageResource(R.mipmap.ic_launcher_round)
                    layoutParams = LinearLayout.LayoutParams(dp(88), dp(88)).apply {
                        bottomMargin = dp(18)
                    }
                }
                addView(iconView)

                val titleView = TextView(context).apply {
                    text = "SpiderAllSite – All-in-One Website Discovery Dir"
                    textSize = 20f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(fgColor)
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(8)
                    }
                }
                addView(titleView)

                val subtitleView = TextView(context).apply {
                    text = "Loading experience..."
                    textSize = 13f
                    setTextColor(subColor)
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(20)
                    }
                }
                addView(subtitleView)

                val spinner = ProgressBar(context).apply {
                    isIndeterminate = true
                    layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
                }
                addView(spinner)
            }
            splashOverlay = splash
            rootLayout.addView(splash)

            Handler(Looper.getMainLooper()).postDelayed({
                dismissSplashOverlay()
            }, 2800)
        }

        setContentView(rootLayout)

        if (!fullscreenMode) {
            ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, windowInsets ->
                val insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout() or
                        WindowInsetsCompat.Type.ime()
                )
                view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
                WindowInsetsCompat.CONSUMED
            }
            ViewCompat.requestApplyInsets(rootLayout)
        }

        WebView.setWebContentsDebuggingEnabled(true)

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            // Default Android WebView User-Agent
        }

        if (true) {
            webView.addJavascriptInterface(AndroidDownloadBridge(), "AndroidDownloader")

            webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                if (url.isNullOrBlank()) return@setDownloadListener
                val guessedName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                when {
                    url.startsWith("blob:") -> {
                        val safeJsUrl = url.replace("\\", "\\\\").replace("'", "\\'")
                        val safeJsName = guessedName.replace("\\", "\\\\").replace("'", "\\'")
                        val safeJsMime = (mimetype ?: "application/octet-stream").replace("'", "\\'")
                        val js = """
                            (function() {
                              fetch('$safeJsUrl')
                                .then(function(r) { return r.blob(); })
                                .then(function(blob) {
                                  var reader = new FileReader();
                                  reader.onloadend = function() {
                                    if (window.AndroidDownloader) {
                                      window.AndroidDownloader.saveBase64File(reader.result, '$safeJsName', blob.type || '$safeJsMime');
                                    }
                                  };
                                  reader.readAsDataURL(blob);
                                })
                                .catch(function(err) {
                                  if (window.AndroidDownloader) {
                                    window.AndroidDownloader.onDownloadFailed(String(err));
                                  }
                                });
                            })();
                        """.trimIndent()
                        webView.evaluateJavascript(js, null)
                    }
                    url.startsWith("data:") -> {
                        saveBase64DataToDownloads(url, guessedName, mimetype ?: "application/octet-stream")
                    }
                    url.startsWith("http://") || url.startsWith("https://") -> {
                        try {
                            val req = DownloadManager.Request(Uri.parse(url)).apply {
                                setMimeType(mimetype)
                                CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                                addRequestHeader("User-Agent", userAgent)
                                setTitle(guessedName)
                                setDescription("Downloading file...")
                                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, guessedName)
                            }
                            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                            dm.enqueue(req)
                            Toast.makeText(this, "Downloading $guessedName...", Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (!true) {
                    filePathCallback?.onReceiveValue(null)
                    return false
                }
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback

                val allowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                val mimeTypes = resolveMimeTypes(fileChooserParams?.acceptTypes)

                val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    if (allowMultiple) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                    if (mimeTypes.isNotEmpty() && !mimeTypes.contains("*/*")) {
                        putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
                    }
                }

                val extraIntents = ArrayList<Intent>()
                val wantsImage = mimeTypes.isEmpty() || mimeTypes.any { it.startsWith("image/") || it == "*/*" }
                val wantsVideo = mimeTypes.isEmpty() || mimeTypes.any { it.startsWith("video/") || it == "*/*" }

                if (hasPermission(Manifest.permission.CAMERA) && (fileChooserParams?.isCaptureEnabled == true || wantsImage || wantsVideo)) {
                    if (wantsImage) {
                        createCameraPhotoIntent()?.let { extraIntents.add(it) }
                    }
                    if (wantsVideo) {
                        createCameraVideoIntent()?.let { extraIntents.add(it) }
                    }
                }

                val chooser = Intent.createChooser(contentIntent, "Choose File").apply {
                    if (extraIntents.isNotEmpty()) {
                        putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents.toTypedArray())
                    }
                }

                return try {
                    fileChooserLauncher.launch(chooser)
                    true
                } catch (_: Exception) {
                    this@MainActivity.filePathCallback = null
                    filePathCallback?.onReceiveValue(null)
                    false
                }
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                runOnUiThread {
                    val needed = ArrayList<String>()
                    val immediate = ArrayList<String>()
                    for (res in request.resources) {
                        when (res) {
                            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                                if (hasPermission(Manifest.permission.CAMERA)) {
                                    immediate.add(res)
                                } else {
                                    needed.add(Manifest.permission.CAMERA)
                                }
                            }
                            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                                if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
                                    immediate.add(res)
                                } else {
                                    needed.add(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                            else -> immediate.add(res)
                        }
                    }

                    if (needed.isEmpty()) {
                        request.grant(request.resources)
                    } else {
                        pendingWebPermissionRequest = request
                        permissionLauncher.launch(needed.distinct().toTypedArray())
                    }
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                if (callback == null) return
                if (hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
                    hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                ) {
                    callback.invoke(origin, true, false)
                } else {
                    pendingGeoOrigin = origin
                    pendingGeoCallback = callback
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            }
            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("SpiderAllSite – All-in-One Website Discovery Dir")
                    .setMessage(message ?: "")
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("SpiderAllSite – All-in-One Website Discovery Dir")
                    .setMessage(message ?: "")
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean {
                val input = EditText(this@MainActivity).apply {
                    setText(defaultValue ?: "")
                }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("SpiderAllSite – All-in-One Website Discovery Dir")
                    .setMessage(message ?: "")
                    .setView(input)
                    .setPositiveButton("OK") { _, _ -> result?.confirm(input.text.toString()) }
                    .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                val url = request.url
                if (url.host != "appassets.androidplatform.net") {
                    return null
                }

                val headers = hashMapOf(
                    "Access-Control-Allow-Origin" to "*",
                    "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS",
                    "Access-Control-Allow-Headers" to "*",
                    "Cache-Control" to "no-cache"
                )

                if (request.method.equals("OPTIONS", ignoreCase = true)) {
                    return WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        200,
                        "OK",
                        headers,
                        ByteArrayInputStream(ByteArray(0))
                    )
                }

                val rawDecoded = Uri.decode(url.path ?: "/") ?: "/"
                val cleanPath = rawDecoded
                    .replace("\\", "/")
                    .replace(Regex("/+"), "/")
                    .removePrefix("/")
                    .removeSuffix("/")

                val resolved = openBundledAsset(cleanPath, request.isForMainFrame) ?: return null
                val (matchedPath, stream) = resolved
                val mime = guessWebMimeType(matchedPath.lowercase()) ?: "application/octet-stream"
                return WebResourceResponse(
                    mime,
                    "utf-8",
                    200,
                    "OK",
                    headers,
                    stream
                )
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                dismissSplashOverlay()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                swipeRefresh?.isRefreshing = false
                dismissSplashOverlay()
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                dismissSplashOverlay()
                view?.reload()
                return true
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url.toString()
                if (url.startsWith("https://appassets.androidplatform.net/") ||
                    url.startsWith("about:") ||
                    url.startsWith("blob:") ||
                    url.startsWith("data:")
                ) {
                    return false
                }
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    if (false) {
                        return false
                    }
                    return try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    true
                } catch (_: Exception) {
                    true
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        webView.loadUrl("https://appassets.androidplatform.net/index.html")
    }

    private fun openBundledAsset(cleanPath: String, isMainFrame: Boolean): Pair<String, InputStream>? {
        val candidates = ArrayList<String>()
        if (cleanPath.isEmpty()) {
            candidates.add("index.html")
        } else {
            candidates.add(cleanPath)
            if (cleanPath.startsWith("assets/")) {
                candidates.add(cleanPath.removePrefix("assets/"))
            }
            candidates.add("$cleanPath/index.html")
            if (isMainFrame) {
                candidates.add("index.html")
            }
        }

        for (candidate in candidates) {
            val normalized = candidate.removePrefix("/")
            if (normalized.isEmpty()) continue
            try {
                val stream = assets.open(normalized)
                return Pair(normalized, stream)
            } catch (_: Exception) {
                // try next candidate
            }
        }
        return null
    }

    private fun dismissSplashOverlay() {
        if (splashDismissed) return
        splashDismissed = true
        val splash = splashOverlay ?: return
        splash.animate()
            .alpha(0f)
            .setDuration(240)
            .withEndAction {
                splash.visibility = View.GONE
            }
            .start()
    }

    private fun resolveMimeTypes(acceptTypes: Array<String>?): List<String> {
        if (acceptTypes == null || acceptTypes.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        val mimeMap = MimeTypeMap.getSingleton()
        for (raw in acceptTypes) {
            for (token in raw.split(",")) {
                val t = token.trim().lowercase()
                if (t.isEmpty()) continue
                if (t.contains("/")) {
                    out.add(t)
                } else if (t.startsWith(".")) {
                    val ext = t.removePrefix(".")
                    val mapped = mimeMap.getMimeTypeFromExtension(ext) ?: fallbackExtensionMime(ext)
                    if (mapped != null) out.add(mapped)
                }
            }
        }
        return out.toList()
    }

    private fun fallbackExtensionMime(ext: String): String? = when (ext) {
        "pdf" -> "application/pdf"
        "zip" -> "application/zip"
        "json" -> "application/json"
        "csv" -> "text/csv"
        "txt" -> "text/plain"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "apk" -> "application/vnd.android.package-archive"
        else -> null
    }

    private fun guessWebMimeType(lowerPath: String): String? = when {
        lowerPath.endsWith(".html") || lowerPath.endsWith(".htm") -> "text/html"
        lowerPath.endsWith(".js") || lowerPath.endsWith(".mjs") || lowerPath.endsWith(".cjs") -> "application/javascript"
        lowerPath.endsWith(".css") -> "text/css"
        lowerPath.endsWith(".json") || lowerPath.endsWith(".map") || lowerPath.endsWith(".webmanifest") -> "application/json"
        lowerPath.endsWith(".svg") -> "image/svg+xml"
        lowerPath.endsWith(".png") -> "image/png"
        lowerPath.endsWith(".jpg") || lowerPath.endsWith(".jpeg") -> "image/jpeg"
        lowerPath.endsWith(".webp") -> "image/webp"
        lowerPath.endsWith(".gif") -> "image/gif"
        lowerPath.endsWith(".ico") -> "image/x-icon"
        lowerPath.endsWith(".woff") -> "font/woff"
        lowerPath.endsWith(".woff2") -> "font/woff2"
        lowerPath.endsWith(".ttf") -> "font/ttf"
        lowerPath.endsWith(".otf") -> "font/otf"
        lowerPath.endsWith(".mp3") -> "audio/mpeg"
        lowerPath.endsWith(".wav") -> "audio/wav"
        lowerPath.endsWith(".ogg") -> "audio/ogg"
        lowerPath.endsWith(".mp4") -> "video/mp4"
        lowerPath.endsWith(".webm") -> "video/webm"
        lowerPath.endsWith(".wasm") -> "application/wasm"
        lowerPath.endsWith(".pdf") -> "application/pdf"
        lowerPath.endsWith(".txt") -> "text/plain"
        lowerPath.endsWith(".xml") -> "application/xml"
        else -> null
    }

    private fun createCameraPhotoIntent(): Intent? {
        return try {
            val file = File.createTempFile("capture_", ".jpg", cacheDir)
            val uri = FileProvider.getUriForFile(this, "${applicationContext.packageName}.fileprovider", file)
            cameraImageUri = uri
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun createCameraVideoIntent(): Intent? {
        return try {
            val file = File.createTempFile("video_", ".mp4", cacheDir)
            val uri = FileProvider.getUriForFile(this, "${applicationContext.packageName}.fileprovider", file)
            cameraVideoUri = uri
            Intent(MediaStore.ACTION_VIDEO_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveBase64DataToDownloads(dataUrl: String, fileName: String, mimeType: String) {
        try {
            val commaIdx = dataUrl.indexOf(',')
            val cleanBase64 = if (commaIdx >= 0) dataUrl.substring(commaIdx + 1) else dataUrl
            val bytes = Base64.decode(cleanBase64, Base64.DEFAULT)
            val safeFileName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "download.bin" }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeFileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, safeFileName)
                FileOutputStream(outFile).use { it.write(bytes) }
            }

            runOnUiThread {
                Toast.makeText(this, "Saved to Downloads: $safeFileName", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            runOnUiThread {
                Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    inner class AndroidDownloadBridge {
        @JavascriptInterface
        fun saveBase64File(dataUrl: String, fileName: String, mimeType: String) {
            saveBase64DataToDownloads(dataUrl, fileName, mimeType)
        }

        @JavascriptInterface
        fun onDownloadFailed(message: String) {
            runOnUiThread {
                Toast.makeText(this@MainActivity, "Download error: $message", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
