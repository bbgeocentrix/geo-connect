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
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar

private const val ERROR_PAGE = "file:///android_asset/error.html"
private const val PICK_FILE = 1
private const val MAX_TABS = 4
// Sign-in and consent pages must stay in the app, or login cannot finish.
private val LOGIN_HOSTS = setOf("accounts.google.com", "consent.google.com", "consent.youtube.com", "appleid.apple.com")
private val DESKTOP_SITES = setOf("whatsapp", "messenger", "discord")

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
        }, dp(48), dp(44))
        button("↻", "Reload") { web.reload() }
        button("⧉", "Tabs") { showTabs() }
        button("⤴", "Share") { share() }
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
    private val socialHosts by lazy { allSites().flatMap { it.allowedHosts } + "fb.com" + "m.me" }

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

    private fun setup(web: WebView) {
        web.setBackgroundColor(getColor(R.color.black2))
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            loadsImagesAutomatically = !flag("saver")
            if (Build.VERSION.SDK_INT >= 33) isAlgorithmicDarkeningAllowed = flag("dark", true)
            // Browser-style user agent (drops the WebView markers).
            val base = WebSettings.getDefaultUserAgent(this@WebViewActivity)
            userAgentString = if (flag("desktop") || site.id in DESKTOP_SITES) {
                val chrome = Regex("Chrome/[\\d.]+").find(base)?.value ?: "Chrome/140.0.0.0"
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
            } else base.replace("; wv", "").replace("Version/4.0 ", "")
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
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
                if (!request.isForMainFrame || host in LOGIN_HOSTS || isSocial(host)) return false
                openInBrowser(url)
                return true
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
                if (allowed(Uri.parse(url).host.orEmpty())) prefs.edit().putString("last_${site.id}", url).apply()
                if (flag("clean", true)) {
                    view.evaluateJavascript(cleanup, null)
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

            override fun onPermissionRequest(request: PermissionRequest) = request.deny()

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
