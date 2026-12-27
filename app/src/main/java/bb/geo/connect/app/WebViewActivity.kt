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

/** Keep these in-app so login / captcha / consent can finish. */
private val LOGIN_HOSTS = setOf(
    "accounts.google.com", "consent.google.com", "consent.youtube.com",
    "appleid.apple.com", "login.microsoftonline.com", "login.live.com",
    "auth.facebook.com", "www.facebook.com", "m.facebook.com",
    "accounts.youtube.com", "myaccount.google.com", "id.linkedin.com",
    "login.yahoo.com", "api.twitter.com", "api.x.com"
)

/** Never block these — required for reCAPTCHA, Google login, fonts, etc. */
private val SAFE_HOSTS = listOf(
    "google.com", "gstatic.com", "googleapis.com", "googleusercontent.com",
    "recaptcha.net", "g.co", "youtube.com", "ytimg.com", "ggpht.com",
    "facebook.com", "fbcdn.net", "account.google.com", "ssl.gstatic.com",
    "www.gstatic.com", "fonts.gstatic.com", "accounts.youtube.com"
)

private val DESKTOP_SITES = setOf("whatsapp", "messenger", "discord")

class WebViewActivity : BaseActivity() {
    private val tabs = mutableListOf<WebView>()
    private var current = 0
    private val web get() = tabs.getOrNull(current)
    private lateinit var holder: FrameLayout
    private lateinit var title: TextView
    private lateinit var progress: ProgressBar
    private lateinit var progressOutline: View
    private lateinit var loader: LinearLayout
    private val cleanup by lazy {
        try { resources.openRawResource(R.raw.webview_inject).bufferedReader().use { it.readText() } }
        catch (_: Exception) { "" }
    }
    private lateinit var site: SocialMediaItem
    private var failedUrl: String? = null
    private var files: ValueCallback<Array<Uri>>? = null
    private var destroyed = false
    /** True while current page is a login / captcha flow — relax blockers. */
    private var loginMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            window.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            )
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
                show(savedInstanceState.getInt("current").coerceIn(0, tabs.lastIndex.coerceAtLeast(0)))
            }
        } catch (e: Exception) {
            toast("Open failed: ${e.message?.take(40)}")
            finish()
        }
    }

    private fun buildUi() {
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(4), 0)
            setBackgroundColor(Ui.SURFACE)
        }
        title = TextView(this).apply { setTextColor(Ui.TEXT); textSize = 13f; isSingleLine = true }
        bar.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        fun iconBtn(res: Int, about: String, run: () -> Unit) {
            val b = ImageView(this).apply {
                setImageResource(res)
                contentDescription = about
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = Ui.outlined(dp(20).toFloat(), Ui.STROKE_DIM, 1, android.graphics.Color.TRANSPARENT)
                setOnClickListener { if (!destroyed) { Anim.scalePop(this); run() } }
            }
            bar.addView(b, dp(40), dp(40))
        }
        iconBtn(R.drawable.ic_tb_home, "Home") { goHome() }
        iconBtn(R.drawable.ic_tb_reload, "Reload") { web?.reload() }
        iconBtn(R.drawable.ic_tb_tabs, "Tabs") { showTabs() }
        iconBtn(R.drawable.ic_tb_share, "Share") { share() }
        iconBtn(R.drawable.ic_tb_menu, "Menu") { showModernMenu() }
        holder = FrameLayout(this)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progressDrawable?.setColorFilter(Ui.ACCENT, android.graphics.PorterDuff.Mode.SRC_IN) }
        loader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(getColor(R.color.black2))
            val icon = ImageView(context).apply { setImageResource(site.iconRes) }
            addView(icon, dp(56), dp(56))
            addView(ProgressBar(context), dp(32), dp(32))
            ObjectAnimator.ofFloat(icon, View.ALPHA, 1f, 0.4f).apply {
                duration = 500; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start()
            }
        }
        val frame = FrameLayout(this)
        frame.addView(holder, -1, -1)
        frame.addView(loader, -1, -1)
        // Progress track + glow outline
        val progressWrap = FrameLayout(this)
        progressOutline = View(this).apply {
            background = Ui.outlined(dp(2).toFloat(), Ui.PROGRESS_GLOW, dp(2), android.graphics.Color.TRANSPARENT)
            alpha = 0.35f
        }
        progressWrap.addView(progressOutline, FrameLayout.LayoutParams(-1, dp(6), Gravity.TOP))
        progressWrap.addView(progress, FrameLayout.LayoutParams(-1, dp(3), Gravity.CENTER_VERTICAL))
        frame.addView(progressWrap, FrameLayout.LayoutParams(-1, dp(8), Gravity.TOP))
        column.addView(bar, -1, dp(40))
        column.addView(View(this).apply { setBackgroundColor(Ui.STROKE_DIM) }, -1, 1)
        column.addView(frame, -1, -1)
        page(column)
        Anim.progressGlow(progress, progressOutline)
        title.alpha = 0f
        Anim.titleIn(title, 80)
    }

    private fun goHome() {
        try {
            startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            finish()
        } catch (_: Exception) { finish() }
    }

    private fun showModernMenu() {
        if (destroyed) return
        val scroll = android.widget.ScrollView(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(10))
            setBackgroundColor(Ui.SURFACE)
        }
        data class Row(val icon: Int, val label: String, val action: () -> Unit)
        lateinit var dlg: android.app.AlertDialog
        val rows = listOf(
            Row(R.drawable.ic_tb_home, "Home") { goHome() },
            Row(R.drawable.ic_mn_find, "Find in page") { findInPage() },
            Row(R.drawable.ic_mn_desktop, "Desktop / Mobile") {
                prefs.edit().putBoolean("desktop", !flag("desktop")).apply(); web?.reload()
            },
            Row(R.drawable.ic_mn_ads, "Ads block · ${if (flag("ads", true)) "ON" else "OFF"}") {
                prefs.edit().putBoolean("ads", !flag("ads", true)).apply(); injectNow()
            },
            Row(R.drawable.ic_mn_track, "Trackers · ${if (flag("trackers", true)) "ON" else "OFF"}") {
                prefs.edit().putBoolean("trackers", !flag("trackers", true)).apply(); injectNow()
            },
            Row(R.drawable.ic_mn_dnt, "DNT · ${if (flag("dnt", true)) "ON" else "OFF"}") {
                prefs.edit().putBoolean("dnt", !flag("dnt", true)).apply()
            },
            Row(R.drawable.ic_mn_cookie, "Cookies") { cookieDialog() },
            Row(R.drawable.ic_mn_list, "Block lists / Settings") {
                startActivity(Intent(this, SettingsActivity::class.java))
            },
            Row(R.drawable.ic_mn_list, "Load ads pack") {
                toast("Ads · ${BlockList.loadFullAssetPack(this, true)}")
            },
            Row(R.drawable.ic_mn_list, "Load trackers pack") {
                toast("Trackers · ${BlockList.loadFullAssetPack(this, false)}")
            },
            Row(R.drawable.ic_mn_ads, "Re-inject blockers") { injectNow(); toast("Injected") },
            Row(R.drawable.ic_mn_clear, "Clear site data") {
                try {
                    CookieManager.getInstance().removeAllCookies(null)
                    web?.clearCache(true); web?.clearHistory(); web?.reload()
                } catch (_: Exception) {}
            },
            Row(R.drawable.ic_mn_browser, "Open in browser") {
                web?.url?.let { openInBrowser(Uri.parse(it)) }
            },
            Row(R.drawable.ic_mn_copy, "Copy URL") {
                val url = web?.url ?: return@Row
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("url", url))
            },
            Row(R.drawable.ic_tb_share, "Share page") { share() },
            Row(R.drawable.ic_tb_tabs, "Tabs") { showTabs() },
            Row(R.drawable.ic_tb_reload, "Hard reload") {
                web?.clearCache(true); web?.reload()
            },
            Row(R.drawable.ic_mn_desktop, "Request desktop site") {
                prefs.edit().putBoolean("desktop", true).apply(); web?.reload()
            },
            Row(R.drawable.ic_mn_find, "Stop loading") { web?.stopLoading() }
        )
        rows.forEach { row ->
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(11), dp(12), dp(11))
                background = Ui.outlined(dp(12).toFloat(), Ui.STROKE_DIM, 1, Ui.CARD)
            }
            val ic = ImageView(this).apply {
                setImageResource(row.icon)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }
            val tv = TextView(this).apply {
                text = row.label
                setTextColor(Ui.TEXT)
                textSize = 14f
                setPadding(dp(14), 0, 0, 0)
            }
            line.addView(ic, dp(24), dp(24))
            line.addView(tv, LinearLayout.LayoutParams(0, -2, 1f))
            val wrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, dp(7))
            }
            wrap.addView(line, -1, -2)
            line.setOnClickListener {
                Anim.scalePop(line)
                dlg.dismiss()
                row.action()
            }
            list.addView(wrap, -1, -2)
        }
        scroll.addView(list)
        dlg = modernDialog().setTitle("Menu").setView(scroll).create()
        dlg.show()
    }

    private fun findInPage() {
        val input = android.widget.EditText(this).apply { hint = "Search text" }
        AlertDialog.Builder(this).setTitle("Find in page").setView(input)
            .setPositiveButton("Find") { _, _ ->
                val q = input.text.toString()
                if (q.isNotBlank()) {
                    @Suppress("DEPRECATION")
                    web?.findAllAsync(q)
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun cookieDialog() {
        val cm = CookieManager.getInstance()
        val accept = flag("cookies_accept", true)
        val third = flag("cookies_3p", true) // default true for login/captcha
        AlertDialog.Builder(this).setTitle("Cookie controls")
            .setMessage("Accept cookies: ${if (accept) "ON" else "OFF"}\nThird-party: ${if (third) "ON" else "OFF"}")
            .setPositiveButton("Toggle accept") { _, _ ->
                prefs.edit().putBoolean("cookies_accept", !accept).apply()
                cm.setAcceptCookie(!accept)
                toast("Cookies accept: ${!accept}")
            }
            .setNeutralButton("Toggle 3rd-party") { _, _ ->
                val next = !third
                prefs.edit().putBoolean("cookies_3p", next).apply()
                tabs.forEach { try { cm.setAcceptThirdPartyCookies(it, next) } catch (_: Exception) {} }
                toast("Third-party: $next")
            }
            .setNegativeButton("Clear all") { _, _ ->
                cm.removeAllCookies(null)
                cm.flush()
                toast("Cookies cleared")
            }.show()
    }

    private fun injectNow() {
        if (loginMode && flag("login_safe", true)) return // don't inject on login/captcha
        val w = web ?: return
        val cfg = "window.__geoCfg={ads:${flag("ads", true)},trackers:${flag("trackers", true)},cookies:${flag("cookie_banner", false)},clean:${flag("clean", true)}};window.__geo=false;"
        try { w.evaluateJavascript(cfg + cleanup, null) } catch (_: Exception) {}
    }

    private fun addTab(url: String) {
        if (destroyed) return
        try {
            val view = WebView(this)
            setup(view)
            holder.addView(view, -1, -1)
            tabs.add(view)
            show(tabs.lastIndex)
            loader.animate().cancel()
            loader.alpha = 1f
            loader.visibility = View.VISIBLE
            view.loadUrl(url)
        } catch (_: Exception) {
            toast("Tab failed")
        }
    }

    private fun show(index: Int) {
        if (tabs.isEmpty() || destroyed) return
        current = index.coerceIn(0, tabs.lastIndex)
        tabs.forEachIndexed { i, v -> v.visibility = if (i == current) View.VISIBLE else View.GONE }
        web?.let {
            it.alpha = 0f
            it.animate().alpha(1f).setDuration(120).start()
            title.text = try { Uri.parse(it.url ?: site.webUrl).host } catch (_: Exception) { site.label }
        }
        progress.visibility = View.GONE
        hideLoader()
    }

    private fun hideLoader() {
        if (loader.visibility != View.VISIBLE) return
        loader.animate().alpha(0f).setDuration(150).withEndAction {
            if (!destroyed) loader.visibility = View.GONE
        }.start()
    }

    private fun closeTab() {
        if (tabs.size <= 1) { finish(); return }
        try {
            val view = tabs.removeAt(current)
            holder.removeView(view)
            view.destroy()
            show(current.coerceAtMost(tabs.lastIndex))
        } catch (_: Exception) { finish() }
    }

    private fun showTabs() {
        if (tabs.isEmpty()) return
        val names = tabs.mapIndexed { i, v ->
            (if (i == current) "● " else "○ ") + (v.title?.takeIf { it.isNotBlank() } ?: "Tab ${i + 1}")
        }
        AlertDialog.Builder(this).setTitle(site.label)
            .setItems(names.toTypedArray()) { _, i -> show(i) }
            .setPositiveButton("New tab") { _, _ ->
                if (tabs.size < MAX_TABS) addTab(site.webUrl) else toast("Max $MAX_TABS tabs")
            }
            .setNegativeButton("Close this tab") { _, _ -> closeTab() }
            .show()
    }

    private val socialHosts by lazy {
        allSites().flatMap { it.allowedHosts } + listOf(
            "fb.com", "m.me", "google.com", "gstatic.com", "youtube.com", "github.com", "recaptcha.net"
        )
    }

    private fun isSocial(host: String) = socialHosts.any { host == it || host.endsWith(".$it") }

    private fun isSafeHost(host: String) =
        SAFE_HOSTS.any { host == it || host.endsWith(".$it") } || host in LOGIN_HOSTS

    private fun isLoginHost(host: String) =
        host in LOGIN_HOSTS || host.endsWith(".google.com") || host.contains("recaptcha") ||
            host.endsWith(".gstatic.com") || host == "accounts.google.com"

    private fun openInBrowser(url: Uri) {
        val view = Intent(Intent.ACTION_VIEW, url)
        view.selector = Intent(Intent.ACTION_VIEW, Uri.parse("https:")).addCategory(Intent.CATEGORY_BROWSABLE)
        try { startActivity(view) } catch (_: Exception) { toast("No browser") }
    }

    private fun share() {
        val url = web?.url?.takeIf { it.startsWith("https://") } ?: return
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
        startActivity(Intent.createChooser(send, "Share"))
    }

    private fun toast(message: String) {
        if (!destroyed) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun download(url: String, agent: String, disposition: String, mime: String) {
        if (!url.startsWith("https://")) { toast("Download type not supported"); return }
        try {
            val name = URLUtil.guessFileName(url, disposition, mime)
            val request = DownloadManager.Request(Uri.parse(url))
                .setMimeType(mime)
                .addRequestHeader("User-Agent", agent)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
            getSystemService(DownloadManager::class.java).enqueue(request)
            toast("Downloading $name")
        } catch (_: Exception) { toast("Download failed") }
    }

    private fun allowed(host: String) = site.allowedHosts.any { host == it || host.endsWith(".$it") }

    private fun shouldBlockHost(host: String): Boolean {
        if (isSafeHost(host) || isLoginHost(host)) return false
        if (loginMode && flag("login_safe", true)) return false
        val h = host.lowercase()
        if (flag("ads", true) && BlockList.allAds(this).any { h == it || h.endsWith(".$it") }) return true
        if (flag("trackers", true) && BlockList.allTrackers(this).any { h == it || h.endsWith(".$it") }) return true
        return false
    }

    private fun chromeUa(desktop: Boolean): String {
        val base = WebSettings.getDefaultUserAgent(this)
        val chrome = Regex("Chrome/[\\d.]+").find(base)?.value ?: "Chrome/131.0.0.0"
        return if (desktop) {
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
        } else {
            // Real Chrome Mobile UA without ; wv (WebView marker) — critical for Google login + captcha
            "Mozilla/5.0 (Linux; Android ${Build.VERSION.RELEASE}; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Mobile Safari/537.36"
        }
    }

    private fun setup(web: WebView) {
        web.setBackgroundColor(getColor(R.color.black2))
        web.setLayerType(View.LAYER_TYPE_HARDWARE, null)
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
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE // helps some login iframes
            loadsImagesAutomatically = !flag("saver")
            mediaPlaybackRequiresUserGesture = flag("media_gesture", true) || flag("no_autoplay", true)
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            if (Build.VERSION.SDK_INT >= 26) safeBrowsingEnabled = flag("safe_browsing", true)
            if (Build.VERSION.SDK_INT >= 33) isAlgorithmicDarkeningAllowed = flag("dark", true)
            cacheMode = if (flag("speed", true)) WebSettings.LOAD_CACHE_ELSE_NETWORK else WebSettings.LOAD_DEFAULT
            textZoom = prefs.getInt("text_zoom", 100).coerceIn(50, 200)
            userAgentString = chromeUa(flag("desktop") || site.id in DESKTOP_SITES)
        }
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(flag("cookies_accept", true))
        // Third-party cookies ON by default — required for Google / captcha
        val third = flag("cookies_3p", true)
        cm.setAcceptThirdPartyCookies(web, third)
        web.setDownloadListener { url, agent, disposition, mime, _ -> download(url, agent, disposition, mime) }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                try {
                    val url = request.url
                    if (url.scheme == "geoconnect") { view.loadUrl(failedUrl ?: site.webUrl); return true }
                    if (url.scheme == "http" && flag("force_https", true)) {
                        view.loadUrl(url.buildUpon().scheme("https").build().toString())
                        return true
                    }
                    if (url.scheme != "https") return true
                    val host = url.host.orEmpty()
                    if (host == "play.google.com") return true
                    // Always stay in-app for login, captcha, Google, social
                    if (!request.isForMainFrame || isLoginHost(host) || isSafeHost(host) || isSocial(host) ||
                        host.endsWith(".google.com") || host.endsWith(".youtube.com") ||
                        host.endsWith(".github.com") || host.contains("recaptcha")) {
                        return false
                    }
                    // Optional: open non-social external links in browser
                    if (flag("external_links", true)) {
                        openInBrowser(url)
                        return true
                    }
                    return false
                } catch (_: Exception) { return true }
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                try {
                    val host = request.url.host.orEmpty()
                    // Never block captcha / Google login assets
                    if (isSafeHost(host) || isLoginHost(host) || host.contains("recaptcha")) {
                        return super.shouldInterceptRequest(view, request)
                    }
                    if (shouldBlockHost(host)) {
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                } catch (_: Exception) {}
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (destroyed || view !== web) return
                if (url.startsWith("https://")) {
                    try {
                        val host = Uri.parse(url).host.orEmpty()
                        title.text = host
                        loginMode = isLoginHost(host) || host.contains("recaptcha") || host.contains("accounts.google")
                        // On login pages: force 3P cookies + full Chrome UA
                        if (loginMode) {
                            CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
                            view.settings.userAgentString = chromeUa(false)
                        }
                    } catch (_: Exception) {}
                }
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                if (!destroyed) hideLoader()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && request.url.scheme == "https") {
                    // Don't replace login pages with error on minor failures
                    val host = request.url.host.orEmpty()
                    if (isLoginHost(host) || isSafeHost(host)) return
                    failedUrl = request.url.toString()
                    try { view.loadUrl(ERROR_PAGE) } catch (_: Exception) {}
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (destroyed || !url.startsWith("https://")) return
                try {
                    val host = Uri.parse(url).host.orEmpty()
                    loginMode = isLoginHost(host) || host.contains("recaptcha")
                    if (allowed(host) || host in LOGIN_HOSTS) {
                        prefs.edit().putString("last_${site.id}", url).apply()
                    }
                    // Skip ad/banner inject on login & captcha (fixes blank captcha)
                    if (!(loginMode && flag("login_safe", true))) {
                        val cfg = "window.__geoCfg={ads:${flag("ads", true)},trackers:${flag("trackers", true)},cookies:${flag("cookie_banner", false)},clean:${flag("clean", true)}};window.__geo=false;"
                        view.evaluateJavascript(cfg + cleanup, null)
                    }
                    if (flag("dnt", true) && !loginMode) {
                        view.evaluateJavascript(
                            "try{Object.defineProperty(navigator,'doNotTrack',{get:function(){return '1'}});Object.defineProperty(navigator,'globalPrivacyControl',{get:function(){return true}})}catch(e){}",
                            null
                        )
                    }
                } catch (_: Exception) {}
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                try { finish() } catch (_: Exception) {}
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                if (destroyed || view !== web) return
                // smooth slow progress animation
                val cur = progress.progress
                if (p > cur) {
                    val anim = android.animation.ObjectAnimator.ofInt(progress, "progress", cur, p)
                    anim.duration = 280L.coerceAtLeast(((p - cur) * 12).toLong())
                    anim.interpolator = android.view.animation.DecelerateInterpolator()
                    anim.start()
                } else progress.progress = p
                progress.visibility = if (p in 1..99) View.VISIBLE else View.GONE
                progressOutline.visibility = progress.visibility
                if (p in 1..99) progressOutline.alpha = 0.25f + (p / 100f) * 0.6f
                if (p >= 75) hideLoader()
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                try {
                    val origin = request.origin?.host.orEmpty()
                    if (isSocial(origin) || isLoginHost(origin) || isSafeHost(origin)) request.grant(request.resources)
                    else request.deny()
                } catch (_: Exception) { request.deny() }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: android.webkit.GeolocationPermissions.Callback?
            ) {
                // Some captcha / login flows ask; allow if login-safe
                if (flag("geo_allow", false) || loginMode) callback?.invoke(origin, true, false)
                else callback?.invoke(origin, false, false)
            }

            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                files?.onReceiveValue(null)
                files = callback
                return try {
                    val pick = params.createIntent()
                    if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    startActivityForResult(pick, PICK_FILE)
                    true
                } catch (_: Exception) {
                    files = null
                    false
                }
            }
        }
    }

    @Deprecated("Platform callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == PICK_FILE) {
            try {
                files?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            } catch (_: Exception) {}
            files = null
        }
    }

    @Deprecated("Predictive back is disabled in the manifest")
    override fun onBackPressed() {
        val w = web ?: run { finish(); return }
        try {
            val onError = w.url == ERROR_PAGE
            val steps = if (onError) -2 else -1
            if (w.canGoBackOrForward(steps)) { w.goBackOrForward(steps); return }
        } catch (_: Exception) {}
        AlertDialog.Builder(this).setTitle("No previous page")
            .setMessage(if (tabs.size > 1) "Close this tab?" else "Close ${site.label} and go home?")
            .setPositiveButton("Close") { _, _ -> closeTab() }
            .setNegativeButton("Stay", null)
            .setNeutralButton("Home") { _, _ -> goHome() }
            .show()
    }

    override fun onPause() {
        super.onPause()
        try {
            CookieManager.getInstance().flush()
            tabs.forEach { it.onPause() }
            tabs.firstOrNull()?.pauseTimers()
        } catch (_: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        if (destroyed) return
        try {
            tabs.forEach { it.onResume() }
            tabs.firstOrNull()?.resumeTimers()
        } catch (_: Exception) {}
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        try {
            outState.putStringArrayList("tabs", ArrayList(tabs.map { v ->
                v.url?.takeIf { it.startsWith("https://") } ?: site.webUrl
            }))
            outState.putInt("current", current)
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        destroyed = true
        try {
            tabs.forEach {
                try {
                    holder.removeView(it)
                    it.stopLoading()
                    it.loadUrl("about:blank")
                    it.destroy()
                } catch (_: Exception) {}
            }
            tabs.clear()
        } catch (_: Exception) {}
        super.onDestroy()
    }
}
