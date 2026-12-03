package com.ardy.zerotrace

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.doAfterTextChanged
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.ardy.zerotrace.databinding.ActivityMainBinding
import com.ardy.zerotrace.databinding.BottomSheetMenuBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private var currentEngine: SearchEngine = SearchEngine.GOOGLE
    private var isDesktopMode: Boolean = false
    private var isForceDarkMode: Boolean = false
    private var isOnHomeScreen: Boolean = true

    private var defaultMobileUserAgent: String = ""
    private val desktopUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    // Fullscreen video state
    private var customVideoView: View? = null
    private var customVideoCallback: WebChromeClient.CustomViewCallback? = null
    private var isVideoLandscapeForced: Boolean = false

    // File upload callback
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    // Pending legacy download if storage permission needed on Android <= 9
    private var pendingDownload: PendingDownload? = null

    private data class PendingDownload(
        val url: String,
        val userAgent: String,
        val contentDisposition: String?,
        val mimeType: String?
    )

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val result = if (uris.isNullOrEmpty()) null else uris.toTypedArray()
        filePathCallback?.onReceiveValue(result)
        filePathCallback = null
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingDownload
        pendingDownload = null
        if (granted && pending != null) {
            DownloadHelper.enqueueDownload(
                this,
                pending.url,
                pending.userAgent,
                pending.contentDisposition,
                pending.mimeType
            )
        } else if (!granted) {
            Toast.makeText(this, "Izin penyimpanan ditolak", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        AdBlocker.init(applicationContext)
        setupWebView()
        setupBottomBar()
        setupHomeShortcuts()
        setupSwipeRefresh()
        setupBackNavigation()

        val incomingUri = intent?.data
        if (incomingUri != null) {
            loadInputOrUrl(incomingUri.toString())
        } else {
            showHomeScreen()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.toString()?.let { url ->
            if (url.isNotBlank()) {
                loadInputOrUrl(url)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val webView = binding.webView
        val settings = webView.settings

        defaultMobileUserAgent = settings.userAgentString
            .replace("; wv", "")
            .replace("Version/4.0 ", "")
        settings.userAgentString = defaultMobileUserAgent

        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = false
        settings.allowContentAccess = true
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.cacheMode = WebSettings.LOAD_NO_CACHE

        @Suppress("DEPRECATION")
        settings.saveFormData = false

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, false)

        webView.addJavascriptInterface(DownloadHelper.BlobBridge(this), "ZeroTraceBlobDownloader")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString()
                if (AdBlocker.isAdRequest(url)) {
                    return AdBlocker.emptyResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val url = uri.toString()
                val scheme = uri.scheme?.lowercase() ?: return false

                if (scheme == "http" || scheme == "https") {
                    val cleaned = PrivacyCleaner.stripTrackingParams(url)
                    if (cleaned != url) {
                        view?.loadUrl(cleaned)
                        return true
                    }
                    return false
                }

                return handleExternalScheme(url)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (url != null && url != "about:blank") {
                    hideHomeScreen()
                    binding.progressBar.visibility = View.VISIBLE
                    binding.progressBar.progress = 10
                    if (!binding.etUrl.hasFocus()) {
                        binding.etUrl.setText(url)
                    }
                }
                updateNavigationState()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                binding.progressBar.visibility = View.GONE
                binding.swipeRefresh.isRefreshing = false

                if (url != null && url != "about:blank") {
                    if (!binding.etUrl.hasFocus()) {
                        binding.etUrl.setText(url)
                    }
                    if (AdBlocker.isEnabled) {
                        view?.evaluateJavascript(AdBlocker.COSMETIC_FILTER_JS, null)
                    }
                }
                updateNavigationState()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (isOnHomeScreen) return
                binding.progressBar.progress = newProgress
                if (newProgress >= 100) {
                    binding.progressBar.visibility = View.GONE
                    binding.swipeRefresh.isRefreshing = false
                } else if (binding.progressBar.visibility != View.VISIBLE) {
                    binding.progressBar.visibility = View.VISIBLE
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                // Single-stream browser: route target="_blank" / new windows into the same WebView
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val tempWebView = WebView(this@MainActivity)
                tempWebView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        v: WebView?,
                        req: WebResourceRequest?
                    ): Boolean {
                        val targetUrl = req?.url?.toString()
                        if (!targetUrl.isNullOrBlank()) {
                            loadInputOrUrl(targetUrl)
                        }
                        tempWebView.destroy()
                        return true
                    }
                }
                transport.webView = tempWebView
                resultMsg.sendToTarget()
                return true
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) return
                if (customVideoView != null) {
                    callback?.onCustomViewHidden()
                    return
                }

                customVideoView = view
                customVideoCallback = callback
                isVideoLandscapeForced = false

                binding.mainContainer.visibility = View.GONE
                binding.fullscreenContainer.removeAllViews()
                binding.fullscreenContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )

                // Add subtle floating rotate button so user can toggle Landscape <-> Portrait even if system rotation is locked
                val rotateBtn = ImageButton(this@MainActivity).apply {
                    setImageResource(R.drawable.ic_rotate)
                    setBackgroundResource(R.drawable.bg_floating_pill)
                    setColorFilter(ContextCompat.getColor(context, android.R.color.white))
                    contentDescription = "Putar Layar Video"
                    alpha = 0.72f
                    setPadding(24, 24, 24, 24)
                    setOnClickListener {
                        isVideoLandscapeForced = !isVideoLandscapeForced
                        requestedOrientation = if (isVideoLandscapeForced) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }
                }
                val btnParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.END
                    topMargin = 36
                    marginEnd = 36
                }
                binding.fullscreenContainer.addView(rotateBtn, btnParams)
                binding.fullscreenContainer.visibility = View.VISIBLE

                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
                enterImmersiveMode()
            }

            override fun onHideCustomView() {
                exitFullscreenVideo()
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                val acceptTypes = fileChooserParams?.acceptTypes
                    ?.filter { it.isNotBlank() }
                    ?.toTypedArray()
                    ?: arrayOf("*/*")
                return try {
                    fileChooserLauncher.launch(if (acceptTypes.isEmpty()) arrayOf("*/*") else acceptTypes)
                    true
                } catch (_: Exception) {
                    this@MainActivity.filePathCallback = null
                    false
                }
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            startFileDownload(url, userAgent, contentDisposition, mimeType)
        }

        ContextMenuHelper.attach(
            webView,
            ContextMenuHelper.Callbacks(
                onOpenUrl = { targetUrl ->
                    if (targetUrl.startsWith("data:") || targetUrl.startsWith("blob:")) {
                        hideHomeScreen()
                        binding.webView.loadUrl(targetUrl)
                    } else {
                        loadInputOrUrl(targetUrl)
                    }
                },
                onDownloadUrl = { downloadUrl, mimeType ->
                    startFileDownload(
                        url = downloadUrl,
                        userAgent = binding.webView.settings.userAgentString,
                        contentDisposition = null,
                        mimeType = mimeType
                    )
                }
            )
        )
    }

    private fun startFileDownload(
        url: String,
        userAgent: String,
        contentDisposition: String?,
        mimeType: String?
    ) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownload = PendingDownload(url, userAgent, contentDisposition, mimeType)
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }

        val jsToInject = DownloadHelper.enqueueDownload(
            this,
            url,
            userAgent,
            contentDisposition,
            mimeType
        )
        if (!jsToInject.isNullOrBlank()) {
            binding.webView.evaluateJavascript(jsToInject, null)
        }
    }

    private fun handleExternalScheme(url: String): Boolean {
        return try {
            val intent = if (url.startsWith("intent://")) {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
            }
            intent.addCategory(Intent.CATEGORY_BROWSABLE)
            startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            if (url.startsWith("intent://")) {
                try {
                    val parsed = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                    val fallbackUrl = parsed.getStringExtra("browser_fallback_url")
                    if (!fallbackUrl.isNullOrBlank()) {
                        loadInputOrUrl(fallbackUrl)
                        return true
                    }
                    val pkg = parsed.`package`
                    if (!pkg.isNullOrBlank()) {
                        startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://play.google.com/store/apps/details?id=$pkg")
                            )
                        )
                        return true
                    }
                } catch (_: Exception) {
                }
            }
            Toast.makeText(this, "Aplikasi tujuan tidak terpasang", Toast.LENGTH_SHORT).show()
            true
        } catch (_: Exception) {
            true
        }
    }

    private fun setupBottomBar() {
        updateSearchEngineBadge()

        binding.btnEngineSwitch.setOnClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            currentEngine = currentEngine.next()
            updateSearchEngineBadge()
            Toast.makeText(
                this,
                "Mesin pencari: ${currentEngine.displayName}",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.etUrl.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                binding.etUrl.post { binding.etUrl.selectAll() }
                binding.btnClearUrl.visibility =
                    if (binding.etUrl.text.isNullOrEmpty()) View.GONE else View.VISIBLE
            } else {
                binding.btnClearUrl.visibility = View.GONE
            }
        }

        binding.etUrl.doAfterTextChanged { editable ->
            if (binding.etUrl.hasFocus()) {
                binding.btnClearUrl.visibility =
                    if (editable.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
        }

        binding.etUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH) {
                val input = binding.etUrl.text?.toString().orEmpty()
                if (input.isNotBlank()) {
                    loadInputOrUrl(input)
                    hideKeyboard()
                    binding.etUrl.clearFocus()
                }
                true
            } else {
                false
            }
        }

        binding.btnClearUrl.setOnClickListener {
            binding.etUrl.setText("")
            binding.etUrl.requestFocus()
        }

        binding.btnBack.setOnClickListener {
            handleStepBack()
        }

        binding.btnBurn.setOnClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            burnSessionNow()
        }

        binding.btnMenu.setOnClickListener {
            showQuickMenu()
        }
    }

    private fun setupHomeShortcuts() {
        binding.chipShortcutGoogle.setOnClickListener { loadInputOrUrl("https://www.google.com") }
        binding.chipShortcutDdg.setOnClickListener { loadInputOrUrl("https://duckduckgo.com") }
        binding.chipShortcutYoutube.setOnClickListener { loadInputOrUrl("https://m.youtube.com") }
        binding.chipShortcutWiki.setOnClickListener { loadInputOrUrl("https://id.m.wikipedia.org") }
        binding.chipShortcutGithub.setOnClickListener { loadInputOrUrl("https://github.com") }
    }

    private fun setupSwipeRefresh() {
        binding.swipeRefresh.setColorSchemeColors(
            ContextCompat.getColor(this, R.color.accent_emerald)
        )
        binding.swipeRefresh.setProgressBackgroundColorSchemeColor(
            ContextCompat.getColor(this, R.color.surface_card)
        )
        binding.swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            isOnHomeScreen || binding.webView.scrollY > 0
        }
        binding.swipeRefresh.setOnRefreshListener {
            if (isOnHomeScreen) {
                binding.swipeRefresh.isRefreshing = false
            } else {
                binding.webView.reload()
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customVideoView != null) {
                    exitFullscreenVideo()
                    return
                }
                if (binding.etUrl.hasFocus()) {
                    binding.etUrl.clearFocus()
                    hideKeyboard()
                    return
                }
                handleStepBack()
            }
        })
    }

    private fun handleStepBack() {
        if (!isOnHomeScreen && binding.webView.canGoBack()) {
            binding.webView.goBack()
        } else if (!isOnHomeScreen) {
            showHomeScreen()
        } else {
            finish()
        }
    }

    private fun loadInputOrUrl(rawInput: String) {
        val resolved = SearchEngine.resolveInput(rawInput, currentEngine)
        if (resolved.isBlank()) return
        hideHomeScreen()
        binding.etUrl.setText(resolved)
        binding.webView.loadUrl(resolved)
    }

    private fun showHomeScreen() {
        isOnHomeScreen = true
        binding.webView.stopLoading()
        binding.webView.loadUrl("about:blank")
        binding.homeContainer.visibility = View.VISIBLE
        binding.webView.visibility = View.GONE
        binding.progressBar.visibility = View.GONE
        binding.swipeRefresh.isRefreshing = false
        binding.etUrl.setText("")
        updateHomeStats()
        updateNavigationState()
    }

    private fun hideHomeScreen() {
        if (!isOnHomeScreen) return
        isOnHomeScreen = false
        binding.homeContainer.visibility = View.GONE
        binding.webView.visibility = View.VISIBLE
    }

    private fun updateHomeStats() {
        val adStatus = if (AdBlocker.isEnabled) {
            "AdBlock Aktif (${AdBlocker.getBlockedCount()} iklan diblokir)"
        } else {
            "AdBlock Dijeda"
        }
        binding.tvHomePrivacyStats.text = "$adStatus  •  Engine: ${currentEngine.displayName}"
    }

    private fun updateSearchEngineBadge() {
        binding.btnEngineSwitch.text = currentEngine.badgeText
        binding.etUrl.hint = "Cari di ${currentEngine.displayName} atau ketik URL..."
        if (isOnHomeScreen) {
            updateHomeStats()
        }
    }

    private fun updateNavigationState() {
        val canGoBack = !isOnHomeScreen
        binding.btnBack.alpha = if (canGoBack) 1.0f else 0.45f
    }

    private fun burnSessionNow() {
        if (customVideoView != null) {
            exitFullscreenVideo()
        }
        PrivacyCleaner.wipeAll(applicationContext, binding.webView)
        AdBlocker.resetCounter()
        showHomeScreen()
        Toast.makeText(
            this,
            "Sesi dibersihkan! Semua jejak, cookie & riwayat dihapus.",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun showQuickMenu() {
        val dialog = BottomSheetDialog(this, R.style.Theme_ZeroTrace_BottomSheet)
        val sheetBinding = BottomSheetMenuBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        val currentUrl = binding.webView.url.orEmpty()
        val hasActivePage = !isOnHomeScreen && currentUrl.isNotBlank() && currentUrl != "about:blank"

        sheetBinding.btnSheetForward.isEnabled = hasActivePage && binding.webView.canGoForward()
        sheetBinding.btnSheetForward.alpha = if (sheetBinding.btnSheetForward.isEnabled) 1f else 0.4f
        sheetBinding.btnSheetForward.setOnClickListener {
            binding.webView.goForward()
            dialog.dismiss()
        }

        sheetBinding.btnSheetReload.isEnabled = hasActivePage
        sheetBinding.btnSheetReload.alpha = if (hasActivePage) 1f else 0.4f
        sheetBinding.btnSheetReload.setOnClickListener {
            binding.webView.reload()
            dialog.dismiss()
        }

        sheetBinding.btnSheetHome.setOnClickListener {
            showHomeScreen()
            dialog.dismiss()
        }

        sheetBinding.btnSheetShare.isEnabled = hasActivePage
        sheetBinding.btnSheetShare.alpha = if (hasActivePage) 1f else 0.4f
        sheetBinding.btnSheetShare.setOnClickListener {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, currentUrl)
            }
            startActivity(Intent.createChooser(shareIntent, "Bagikan URL"))
            dialog.dismiss()
        }

        // AdBlock switch
        sheetBinding.tvAdblockSubtitle.text =
            "${AdBlocker.getBlockedCount()} iklan & pelacak diblokir sesi ini"
        sheetBinding.switchAdblock.isChecked = AdBlocker.isEnabled
        sheetBinding.switchAdblock.setOnCheckedChangeListener { _, isChecked ->
            AdBlocker.isEnabled = isChecked
            updateHomeStats()
            if (hasActivePage) {
                binding.webView.reload()
            }
        }

        // Desktop mode switch
        sheetBinding.switchDesktop.isChecked = isDesktopMode
        sheetBinding.switchDesktop.setOnCheckedChangeListener { _, isChecked ->
            isDesktopMode = isChecked
            binding.webView.settings.userAgentString =
                if (isDesktopMode) desktopUserAgent else defaultMobileUserAgent
            if (hasActivePage) {
                binding.webView.reload()
            }
        }

        // Force Dark switch
        sheetBinding.switchForceDark.isChecked = isForceDarkMode
        sheetBinding.switchForceDark.setOnCheckedChangeListener { _, isChecked ->
            isForceDarkMode = isChecked
            applyForceDark(isChecked)
            if (hasActivePage) {
                binding.webView.reload()
            }
        }

        sheetBinding.rowBurnAll.setOnClickListener {
            dialog.dismiss()
            burnSessionNow()
        }

        sheetBinding.rowAboutDev.setOnClickListener {
            dialog.dismiss()
            MaterialAlertDialogBuilder(this)
                .setTitle("ZeroTrace Browser v1.1")
                .setMessage(
                    "Browser Android ringan berbasis mode anonim penuh. Seluruh riwayat, cookie, dan cache otomatis dimusnahkan setiap kali keluar aplikasi atau menekan tombol Sapu Bersih.\n\n" +
                    "Developer:\nARDY LASRO GANDA SIHOMBING"
                )
                .setPositiveButton("Tutup", null)
                .show()
        }

        dialog.show()
    }

    private fun applyForceDark(enable: Boolean) {
        val settings = binding.webView.settings
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, enable)
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            @Suppress("DEPRECATION")
            WebSettingsCompat.setForceDark(
                settings,
                if (enable) WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF
            )
        }
    }

    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, binding.fullscreenContainer)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun exitFullscreenVideo() {
        if (customVideoView == null) return
        binding.fullscreenContainer.removeAllViews()
        binding.fullscreenContainer.visibility = View.GONE
        binding.mainContainer.visibility = View.VISIBLE

        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

        WindowCompat.setDecorFitsSystemWindows(window, true)
        val controller = WindowInsetsControllerCompat(window, binding.mainContainer)
        controller.show(WindowInsetsCompat.Type.systemBars())

        customVideoCallback?.onCustomViewHidden()
        customVideoView = null
        customVideoCallback = null
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etUrl.windowToken, 0)
    }

    override fun onDestroy() {
        if (isFinishing) {
            PrivacyCleaner.wipeAll(applicationContext, binding.webView)
        }
        binding.webView.destroy()
        super.onDestroy()
    }
}
