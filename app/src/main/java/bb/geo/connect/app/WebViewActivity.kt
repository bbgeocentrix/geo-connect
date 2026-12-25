package bb.geo.connect.app

import android.app.ActivityManager
import android.widget.Toast
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.ImageView
import android.webkit.URLUtil
import android.os.Environment
import android.graphics.Color
import android.app.DownloadManager
import android.app.AlertDialog
import android.animation.ValueAnimator
import android.animation.ObjectAnimator
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.PopupMenu
import java.io.ByteArrayInputStream

private const val ERROR_PAGE = "file:///android_asset/error.html"
private const val PICK_FILE = 1
private const val MAX_TABS = 6
// Sign-in and consent pages must stay in the app, or login cannot finish.
private val LOGIN_HOSTS = setOf(
    "accounts.google.com", "consent.google.com", "consent.youtube.com",
    "appleid.apple.com", "login.microsoftonline.com", "login.live.com",
    "auth.facebook.com", "www.facebook.com", "m.facebook.com",
    "accounts.youtube.com", "myaccount.google.com"
)
private val DESKTOP_SITES = setOf("whatsapp", "messenger", "discord")
// Common tracker / ad hosts blocked at network level when trackers/ads enabled
private val BLOCK_HOSTS = listOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com",
    "adservice.google.com", "pagead2.googlesyndication.com",
    "google-analytics.com", "googletagmanager.com", "googletagservices.com",
    "facebook.net", "connect.facebook.net", "static.ads-twitter.com",
    "ads-twitter.com", "scorecardresearch.com", "hotjar.com", "clarity.ms",
    "segment.io", "segment.com", "mixpanel.com", "amplitude.com",
    "taboola.com", "outbrain.com", "criteo.com", "adnxs.com", "adsrvr.org"
)

class WebViewActivity : BaseActivity() {
    private val tabs = mutableListOf<WebView>()
    private var current = 0
    private val web get() = tabs[current]
    private lateinit var holder: FrameLayout
    private lateinit var title: TextView
    private lateinit var progress: ProgressBar
    private lateinit var loader: LinearLayout
    private val cleanup by lazy { resources.openRawResource(R.raw.webview_inject).bufferedReader().use { it.readText() } }
    private lateinit var site: SocialMediaItem
    private var failedUrl: String? = null
    private var files: ValueCallback<Array<Uri>>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.data?.lastPathSegment
        val found = allSites().firstOrNull { it.id == id }
        if (found == null) { finish(); return }
        site = found
        @Suppress("DEPRECATION")
        setTaskDescription(ActivityManager.TaskDescription(site.label))

        buildUi()
        val saved = savedInstanceState?.getStringArrayList("tabs")
        if (saved.isNullOrEmpty()) addTab(prefs.getString("last_${site.id}", null) ?: site.webUrl)
        else {
            saved.forEach { addTab(it) }
            show(savedInstanceState.getInt("current").coerceIn(0, tabs.lastIndex))
        }
    }

    private fun buildUi() {
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, 0, 0) }
        title = TextView(this).apply { setTextColor(Color.WHITE); textSize = 14f; isSingleLine = true }
        bar.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        fun button(label: String, about: String, run: () -> Unit) = bar.addView(TextView(this).apply {
            text = label; contentDescription = about; textSize = 20f; gravity = Gravity.CENTER
            setTextColor(0xFF1F51FF.toInt())
            setOnClickListener { run() }
        }, dp(44), dp(44))
        button("↻", "Reload") { web.reload() }
        button("⧉", "Tabs") { showTabs() }
        button("⤴", "Share") { share() }
        // Top-right 3-dot menu with extra tools
        button("⋮", "More tools") { showToolsMenu(bar) }
        holder = FrameLayout(this)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        loader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(getColor(R.color.black2))
            val icon = ImageView(context).apply { setImageResource(site.iconRes) }
            addView(icon, dp(64), dp(64))
            addView(ProgressBar(context), dp(36), dp(36))
            ObjectAnimator.ofFloat(icon, View.ALPHA, 1f, 0.35f).apply {
                duration = 700; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start()
            }
        }
        val frame = FrameLayout(this)
        frame.addView(holder, -1, -1)
        frame.addView(loader, -1, -1)
        frame.addView(progress, FrameLayout.LayoutParams(-1, dp(3), Gravity.TOP))
        column.addView(bar, -1, dp(44))
        column.addView(frame, -1, -1)
        page(column)
    }

    private fun showToolsMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val items = listOf(
            "Find in page", "Desktop / Mobile mode", "Block ads (toggle)",
            "Block trackers (toggle)", "Do Not Track (toggle)", "Cookie controls",
            "Clear site data", "Open in browser", "Copy URL", "Request desktop site",
            "Reload no cache", "About this page"
        )
        items.forEach { popup.menu.add(it) }
        popup.setOnMenuItemClickListener {
            when (it.title) {
                "Find in page" -> findInPage()
                "Desktop / Mobile mode" -> {
                    prefs.edit().putBoolean("desktop", !flag("desktop")).apply()
                    toast(if (flag("desktop")) "Desktop mode ON — reload" else "Mobile mode — reload")
                    web.reload()
                }
                "Block ads (toggle)" -> {
                    val on = !flag("ads", true)
                    prefs.edit().putBoolean("ads", on).apply()
                    toast(if (on) "Ads block ON" else "Ads block OFF")
                    injectNow()
                }
                "Block trackers (toggle)" -> {
                    val on = !flag("trackers", true)
                    prefs.edit().putBoolean("trackers", on).apply()
                    toast(if (on) "Trackers block ON" else "Trackers block OFF")
                    injectNow()
                }
                "Do Not Track (toggle)" -> {
                    val on = !flag("dnt", true)
                    prefs.edit().putBoolean("dnt", on).apply()
                    toast(if (on) "DNT ON — reload pages" else "DNT OFF")
                }
                "Cookie controls" -> cookieDialog()
                "Clear site data" -> {
                    CookieManager.getInstance().removeAllCookies(null)
                    web.clearCache(true)
                    web.clearHistory()
                    toast("Site data cleared")
                    web.reload()
                }
                "Open in browser" -> web.url?.let { openInBrowser(Uri.parse(it)) }
                "Copy URL" -> {
                    val url = web.url ?: return@setOnMenuItemClickListener true
                    val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("url", url))
                    toast("URL copied")
                }
                "Request desktop site" -> {
                    prefs.edit().putBoolean("desktop", true).apply()
                    web.reload()
                }
                "Reload no cache" -> {
                    web.clearCache(true)
                    web.reload()
                }
                else -> {
                    AlertDialog.Builder(this).setTitle(site.label)
                        .setMessage("URL: ${web.url ?: "-"}\nTitle: ${web.title ?: "-"}\nGEO-CONNECT tools")
                        .setPositiveButton("OK", null).show()
                }
            }
            true
        }
        popup.show()
    }

    private fun findInPage() {
        val input = android.widget.EditText(this).apply { hint = "Search text" }
        AlertDialog.Builder(this).setTitle("Find in page").setView(input)
            .setPositiveButton("Find") { _, _ ->
                val q = input.text.toString()
                if (q.isNotBlank()) {
                    @Suppress("DEPRECATION")
                    web.findAllAsync(q)
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun cookieDialog() {
        val cm = CookieManager.getInstance()
        val accept = flag("cookies_accept", true)
        val third = flag("cookies_3p", false)
        AlertDialog.Builder(this).setTitle("Cookie controls")
            .setMessage("Accept cookies: ${if (accept) "ON" else "OFF"}\nThird-party cookies: ${if (third) "ON" else "OFF"}")
            .setPositiveButton("Toggle accept") { _, _ ->
                prefs.edit().putBoolean("cookies_accept", !accept).apply()
                cm.setAcceptCookie(!accept)
                toast("Cookies accept: ${!accept}")
            }
            .setNeutralButton("Toggle 3rd-party") { _, _ ->
                val next = !third
                prefs.edit().putBoolean("cookies_3p", next).apply()
                tabs.forEach { cm.setAcceptThirdPartyCookies(it, next) }
                toast("Third-party cookies: $next")
            }
            .setNegativeButton("Clear all cookies") { _, _ ->
                cm.removeAllCookies(null)
                cm.flush()
                toast("All cookies cleared")
            }.show()
    }

    private fun injectNow() {
        val cfg = """
            window.__geoCfg={ads:${flag("ads", true)},trackers:${flag("trackers", true)},cookies:${flag("cookie_banner", false)},clean:${flag("clean", true)}};
            window.__geo=false;
        """.trimIndent()
        web.evaluateJavascript(cfg + cleanup, null)
    }

    private fun addTab(url: String) {
        val view = WebView(this)
        setup(view)
        holder.addView(view, -1, -1)
        tabs.add(view)
        show(tabs.lastIndex)
        loader.animate().cancel()
        loader.alpha = 1f
        loader.visibility = View.VISIBLE
        view.loadUrl(url)
    }

    private fun show(index: Int) {
        current = index
        tabs.forEachIndexed { i, v -> v.visibility = if (i == index) View.VISIBLE else View.GONE }
        web.alpha = 0f
        web.animate().alpha(1f).setDuration(180).start()
        title.text = Uri.parse(web.url ?: site.webUrl).host
        progress.visibility = View.GONE
        hideLoader()
    }

    private fun hideLoader() {
        if (loader.visibility != View.VISIBLE) return
        loader.animate().alpha(0f).setDuration(200).withEndAction { loader.visibility = View.GONE }.start()
    }

    private fun closeTab() {
        if (tabs.size == 1) { finish(); return }
        val view = tabs.removeAt(current)
        holder.removeView(view)
        view.destroy()
        show(current.coerceAtMost(tabs.lastIndex))
    }

    private fun showTabs() {
        val names = tabs.mapIndexed { i, v -> (if (i == current) "● " else "○ ") + (v.title?.takeIf { it.isNotBlank() } ?: "Tab ${i + 1}") }
        AlertDialog.Builder(this).setTitle(site.label)
            .setItems(names.toTypedArray()) { _, i -> show(i) }
            .setPositiveButton("New tab") { _, _ ->
                if (tabs.size < MAX_TABS) addTab(site.webUrl) else toast("Maximum $MAX_TABS tabs")
            }
            .setNegativeButton("Close this tab") { _, _ -> closeTab() }
            .show()
    }

    /** Hosts of every card (built in or added by the user). */
    private val socialHosts by lazy { allSites().flatMap { it.allowedHosts } + "fb.com" + "m.me" + "google.com" + "gstatic.com" + "youtube.com" }

    private fun isSocial(host: String) = socialHosts.any { host == it || host.endsWith(".$it") }

    /** The selector limits the choice to web browsers, never another app. */
    private fun openInBrowser(url: Uri) {
        val view = Intent(Intent.ACTION_VIEW, url)
        view.selector = Intent(Intent.ACTION_VIEW, Uri.parse("https:")).addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(view)
        } catch (e: android.content.ActivityNotFoundException) {
            toast("No web browser installed")
        }
    }

    private fun share() {
        val url = web.url?.takeIf { it.startsWith("https://") } ?: return
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
        startActivity(Intent.createChooser(send, "Share"))
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun download(url: String, agent: String, disposition: String, mime: String) {
        if (!url.startsWith("https://")) { toast("This download type is not supported"); return }
        val name = URLUtil.guessFileName(url, disposition, mime)
        val request = DownloadManager.Request(Uri.parse(url))
            .setMimeType(mime)
            .addRequestHeader("User-Agent", agent)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
        getSystemService(DownloadManager::class.java).enqueue(request)
        toast("Downloading $name")
    }

    private fun allowed(host: String) = site.allowedHosts.any { host == it || host.endsWith(".$it") }

    private fun shouldBlockHost(host: String): Boolean {
        if (!flag("ads", true) && !flag("trackers", true)) return false
        return BLOCK_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    private fun setup(web: WebView) {
        web.setBackgroundColor(getColor(R.color.black2))
        web.settings.apply {
            javaScriptEnabled = flag("js", true)
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            loadsImagesAutomatically = !flag("saver")
            mediaPlaybackRequiresUserGesture = false
            if (Build.VERSION.SDK_INT >= 33) isAlgorithmicDarkeningAllowed = flag("dark", true)
            // Browser-style user agent (drops the WebView markers) — improves Google sign-in.
            val base = WebSettings.getDefaultUserAgent(this@WebViewActivity)
            userAgentString = if (flag("desktop") || site.id in DESKTOP_SITES) {
                val chrome = Regex("Chrome/[\\d.]+").find(base)?.value ?: "Chrome/131.0.0.0"
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
            } else {
                base.replace("; wv", "").replace("Version/4.0 ", "")
                    .replace("Mobile Safari", "Mobile Safari") // keep mobile identity
            }
            // Cache for speed
            cacheMode = if (flag("speed", true)) WebSettings.LOAD_DEFAULT else WebSettings.LOAD_NO_CACHE
        }
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(flag("cookies_accept", true))
        cm.setAcceptThirdPartyCookies(web, flag("cookies_3p", false) || site.id in listOf("facebook", "messenger", "instagram", "youtube", "x"))
        web.setDownloadListener { url, agent, disposition, mime, _ -> download(url, agent, disposition, mime) }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme == "geoconnect") { view.loadUrl(failedUrl ?: site.webUrl); return true }
                // Everything stays in the app: app-launch schemes and store links are blocked.
                if (url.scheme == "http") { view.loadUrl(url.buildUpon().scheme("https").build().toString()); return true }
                if (url.scheme != "https") return true
                val host = url.host.orEmpty()
                if (host == "play.google.com") return true
                // Keep Google / Apple / Microsoft login flows inside WebView (crash fix)
                if (!request.isForMainFrame || host in LOGIN_HOSTS || isSocial(host) || host.endsWith(".google.com") || host.endsWith(".youtube.com")) return false
                openInBrowser(url)
                return true
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val host = request.url.host.orEmpty()
                if (shouldBlockHost(host)) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (view === tabs.getOrNull(current) && url.startsWith("https://")) title.text = Uri.parse(url).host
            }

            override fun onPageCommitVisible(view: WebView, url: String) = hideLoader()

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && request.url.scheme == "https") {
                    failedUrl = request.url.toString()
                    view.loadUrl(ERROR_PAGE)
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (!url.startsWith("https://")) return
                if (allowed(Uri.parse(url).host.orEmpty()) || Uri.parse(url).host.orEmpty() in LOGIN_HOSTS) {
                    prefs.edit().putString("last_${site.id}", url).apply()
                }
                // Inject config + cleanup (ads / trackers / banners)
                val cfg = "window.__geoCfg={ads:${flag("ads", true)},trackers:${flag("trackers", true)},cookies:${flag("cookie_banner", false)},clean:${flag("clean", true)}};window.__geo=false;"
                view.evaluateJavascript(cfg + cleanup, null)
                // Do Not Track via JS when enabled
                if (flag("dnt", true)) {
                    view.evaluateJavascript("Object.defineProperty(navigator,'doNotTrack',{get:function(){return '1'}});Object.defineProperty(navigator,'globalPrivacyControl',{get:function(){return true}});", null)
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                finish() // low memory: close this page instead of crashing the app
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, progress: Int) {
                if (view !== tabs.getOrNull(current)) return
                this@WebViewActivity.progress.setProgress(progress, true)
                this@WebViewActivity.progress.visibility = if (progress < 100) View.VISIBLE else View.GONE
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                // Allow only for known social hosts when user has media; otherwise deny (privacy)
                val origin = request.origin?.host.orEmpty()
                if (isSocial(origin) || origin in LOGIN_HOSTS) {
                    request.grant(request.resources)
                } else request.deny()
            }

            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                files?.onReceiveValue(null)
                files = callback
                return try {
                    val pick = params.createIntent()
                    if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    startActivityForResult(pick, PICK_FILE)
                    true
                } catch (e: android.content.ActivityNotFoundException) {
                    files = null
                    false
                }
            }
        }
    }

    @Deprecated("Platform callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == PICK_FILE) {
            files?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            files = null
        }
    }

    @Deprecated("Predictive back is disabled in the manifest")
    override fun onBackPressed() {
        val onError = web.url == ERROR_PAGE
        val steps = if (onError) -2 else -1
        if (web.canGoBackOrForward(steps)) { web.goBackOrForward(steps); return }
        AlertDialog.Builder(this).setTitle("No previous page")
            .setMessage(if (tabs.size > 1) "Close this tab?" else "Close ${site.label} and go home?")
            .setPositiveButton("Close") { _, _ -> closeTab() }
            .setNegativeButton("Stay", null).show()
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
        // No background activity: freeze pages and their timers.
        tabs.forEach { it.onPause() }
        tabs.firstOrNull()?.pauseTimers()
    }

    override fun onResume() {
        super.onResume()
        tabs.forEach { it.onResume() }
        tabs.firstOrNull()?.resumeTimers()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("tabs", ArrayList(tabs.map { v ->
            v.url?.takeIf { it.startsWith("https://") } ?: site.webUrl
        }))
        outState.putInt("current", current)
    }

    override fun onDestroy() {
        tabs.forEach { holder.removeView(it); it.destroy() }
        tabs.clear()
        super.onDestroy()
    }
}
