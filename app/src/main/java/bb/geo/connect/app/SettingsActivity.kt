package bb.geo.connect.app

import android.os.Bundle
import android.text.InputType
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class SettingsActivity : BaseActivity() {
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
            setBackgroundColor(Ui.BG)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(list)
        }
        // top title bar
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }
        val bar = LinearLayout(this).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(12), dp(12))
            setBackgroundColor(Ui.SURFACE)
        }
        bar.addView(TextView(this).apply {
            text = "←  Settings"
            textSize = 18f
            setTextColor(Ui.TEXT)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(bar)
        root.addView(android.view.View(this).apply { setBackgroundColor(Ui.STROKE_DIM) }, -1, 1)
        root.addView(scroll, -1, -1)
        page(root)
        build()
    }

    private fun build() {
        list.removeAllViews()
        header("Security 🔐")
        action("App lock: set PIN") { askSecret(true) }
        action("App lock: set password") { askSecret(false) }
        if (Lock.enabled(this)) action("Turn app lock off") {
            prefs.edit().remove("hash").remove("salt").apply(); build()
        }
        toggle("Biometric unlock (auto)", "bio", true)
        toggle("Block screenshots / Recents preview", "secure", true)
        action("Auto-lock delay") {
            val names = arrayOf("Immediately", "30 seconds", "5 minutes", "15 minutes")
            val values = longArrayOf(0, 30_000, 300_000, 900_000)
            modernDialog().setItems(names) { _, i -> prefs.edit().putLong("timeout", values[i]).apply() }.show()
        }

        header("Theme 🎨")
        toggle("Follow system theme", "theme_system", true)
        toggle("Dark theme (when not following)", "theme_dark", true)
        toggle("Text color breathe / fade", "anim_text", true)
        toggle("Typewriter titles", "anim_type", true)

        header("Browsing 🌐")
        toggle("JavaScript enabled", "js", true)
        toggle("Hide \"get the app\" banners", "clean", true)
        toggle("Data saver (no images)", "saver", false)
        toggle("Dark web pages (Android 13+)", "dark", true)
        toggle("Desktop mode (default)", "desktop", false)
        toggle("Speed mode (use cache)", "speed", true)
        toggle("Open unknown links in browser", "external_links", true)
        toggle("Media needs tap to play", "media_gesture", true)
        toggle("Safe Browsing", "safe_browsing", true)
        toggle("Force HTTPS upgrades", "force_https", true)
        toggle("Block popups / extra windows", "block_popups", true)
        toggle("Disable autoplay media", "no_autoplay", true)
        toggle("Show page URL in title", "show_url_title", true)
        action("Default homepage for new tabs") {
            val input = modernInput("https://…")
            input.setText(prefs.getString("default_tab_url", "") ?: "")
            modernDialog().setTitle("New tab URL")
                .setView(input)
                .setPositiveButton("Save") { _, _ ->
                    val u = input.text.toString().trim()
                    if (u.isEmpty() || u.startsWith("https://"))
                        prefs.edit().putString("default_tab_url", u).apply()
                }.setNegativeButton("Cancel", null).show()
        }
        action("Text size (zoom %)") {
            val sizes = arrayOf("75%", "90%", "100%", "110%", "125%", "150%")
            val values = intArrayOf(75, 90, 100, 110, 125, 150)
            modernDialog().setTitle("Text zoom")
                .setItems(sizes) { _, i -> prefs.edit().putInt("text_zoom", values[i]).apply(); toast("Zoom ${sizes[i]} — reopen pages") }
                .show()
        }

        header("Login & Captcha 🔑")
        toggle("Login-safe mode (fix captcha / Google)", "login_safe", true)
        toggle("Allow third-party cookies (needed for Google)", "cookies_3p", true)
        toggle("Accept cookies", "cookies_accept", true)
        toggle("Allow geolocation for login flows", "geo_allow", false)
        action("Tip: Google login") {
            modernDialog().setTitle("Google login tip")
                .setMessage("Keep Login-safe ON and third-party cookies ON.\nIf captcha still fails: turn Ads block OFF temporarily, or open the site in an external browser from ⋮ menu.")
                .setPositiveButton("OK", null).show()
        }

        header("Block lists 📋")
        action("Choose & download host list") { chooseAndDownload() }
        action("Download custom URL (ads)") { downloadList(true) }
        action("Download custom URL (trackers)") { downloadList(false) }
        action("Load full ads pack (built-in file)") {
            val n = BlockList.loadFullAssetPack(this, true)
            toast("Ads pack · $n hosts")
        }
        action("Load full trackers pack (built-in file)") {
            val n = BlockList.loadFullAssetPack(this, false)
            toast("Trackers pack · $n hosts")
        }
        action("Edit custom ads hosts") { editList(true) }
        action("Edit custom tracker hosts") { editList(false) }
        action("Clear custom ads list") { BlockList.clearCustom(this, true); toast("Cleared") }
        action("Clear custom trackers list") { BlockList.clearCustom(this, false); toast("Cleared") }
        action("Show list sizes") {
            modernDialog().setTitle("Block lists")
                .setMessage(
                    "Ads built-in: ${BlockList.BUILTIN_ADS.size}\n" +
                    "Ads asset file: ${BlockList.assetHosts(this, true).size}\n" +
                    "Ads custom: ${BlockList.customAds(this).size}\n" +
                    "Ads total active: ${BlockList.allAds(this).size}\n\n" +
                    "Trackers built-in: ${BlockList.BUILTIN_TRACKERS.size}\n" +
                    "Trackers asset file: ${BlockList.assetHosts(this, false).size}\n" +
                    "Trackers custom: ${BlockList.customTrackers(this).size}\n" +
                    "Trackers total active: ${BlockList.allTrackers(this).size}"
                )
                .setPositiveButton("OK", null).show()
        }

        header("Ads & Privacy 🛡️")
        toggle("Block ads", "ads", true)
        toggle("Block trackers", "trackers", true)
        toggle("Do Not Track (DNT)", "dnt", true)
        toggle("Hide cookie consent banners", "cookie_banner", false)
        action("Update ad-block resources") {
            prefs.edit().putLong("adblock_updated", System.currentTimeMillis()).apply()
            toast("Ad-block list refreshed. Open a page to apply.")
        }

        header("Cards 🧩")
        action("Show / hide cards") { chooseCards() }
        action("Add a website") { addSite() }
        action("Reset card order") {
            prefs.edit().remove("order").apply(); toast("Order reset")
        }
        if (customSites().isNotEmpty()) action("Remove added websites") {
            prefs.edit().remove("custom").apply(); build(); toast("Custom sites cleared")
        }

        header("Privacy 🧹")
        action("Sign out everywhere & clear data") {
            modernDialog().setMessage("Clear all cookies, site data and cache?")
                .setPositiveButton("Clear") { _, _ ->
                    CookieManager.getInstance().removeAllCookies(null)
                    WebStorage.getInstance().deleteAllData()
                    WebView(this).apply { clearCache(true); destroy() }
                    val edit = prefs.edit()
                    prefs.all.keys.filter { it.startsWith("last_") }.forEach { edit.remove(it) }
                    edit.apply()
                    toast("Cleared")
                }.setNegativeButton("Cancel", null).show()
        }
        action("Clear WebView cache only") {
            WebView(this).apply { clearCache(true); destroy() }
            toast("Cache cleared")
        }

        header("Tools 🛠️")
        action("Open WebView diagnostics") {
            modernDialog().setTitle("Diagnostics")
                .setMessage(
                    "Ads hosts: ${BlockList.allAds(this).size}\n" +
                    "Tracker hosts: ${BlockList.allTrackers(this).size}\n" +
                    "Custom sites: ${customSites().size}\n" +
                    "Hidden cards: ${prefs.getStringSet("hidden", emptySet())?.size ?: 0}\n" +
                    "JS: ${flag("js", true)} · Speed: ${flag("speed", true)}\n" +
                    "Login-safe: ${flag("login_safe", true)}"
                ).setPositiveButton("OK", null).show()
        }
        action("Reset all browsing toggles") {
            modernDialog().setTitle("Reset toggles?")
                .setPositiveButton("Reset") { _, _ ->
                    val keys = listOf(
                        "js","clean","saver","dark","desktop","speed","external_links",
                        "media_gesture","safe_browsing","ads","trackers","dnt","cookie_banner",
                        "login_safe","cookies_3p","cookies_accept","geo_allow","force_https",
                        "block_popups","no_autoplay","show_url_title","anim_text","anim_type"
                    )
                    val e = prefs.edit()
                    keys.forEach { e.remove(it) }
                    e.apply()
                    build()
                    toast("Reset")
                }.setNegativeButton("Cancel", null).show()
        }
        action("Export protection summary") {
            val msg =
                "GEO-CONNECT protection\n" +
                "Ads total: ${BlockList.allAds(this).size}\n" +
                "Trackers total: ${BlockList.allTrackers(this).size}\n" +
                "Ads custom: ${BlockList.customAds(this).size}\n" +
                "Trackers custom: ${BlockList.customTrackers(this).size}"
            val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, msg)
            startActivity(android.content.Intent.createChooser(send, "Export"))
        }

        header("About")
        action("Version & build info") {
            modernDialog().setTitle("GEO-CONNECT 4.7.0")
                .setMessage("GEOCENTRIX-LK\nOwner: BIG BOSS\nPackage: bb.geo.connect.app\nAndroid 10 – 18+\n\n4.3: Modern UI · long-press cards (edit / delete / move) · home toolbar")
                .setPositiveButton("OK", null).show()
        }
    }

    private fun header(t: String) = list.addView(sectionTitle(t))

    private fun action(t: String, run: () -> Unit) {
        list.addView(modernButton(t, accent = false, onClick = run).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        })
    }

    private fun toggle(t: String, key: String, def: Boolean) {
        list.addView(Switch(this).apply {
            text = t
            isChecked = flag(key, def)
            setTextColor(Ui.TEXT)
            setPadding(dp(4), dp(14), dp(4), dp(14))
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key, on).apply() }
        })
    }

    private fun field(hintText: String, type: Int) = modernInput(hintText, type)

    private fun form(title: String, a: android.widget.EditText, b: android.widget.EditText, save: () -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(a)
            addView(android.view.View(this@SettingsActivity), -1, dp(8))
            addView(b)
        }
        modernDialog().setTitle(title).setView(box)
            .setPositiveButton("Save") { _, _ -> save() }.setNegativeButton("Cancel", null).show()
    }

    private fun askSecret(numeric: Boolean) {
        val type = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val min = if (numeric) 4 else 6
        val first = field("At least $min characters", type)
        val second = field("Repeat", type)
        form(if (numeric) "New PIN" else "New password", first, second) {
            val s = first.text.toString()
            if (s.length < min || s != second.text.toString()) toast("Too short or not matching")
            else { Lock.save(this, s, numeric); build() }
        }
    }

    private fun chooseCards() {
        val sites = allSites()
        val hidden = prefs.getStringSet("hidden", emptySet()).orEmpty().toMutableSet()
        modernDialog()
            .setTitle("Show / hide cards")
            .setMultiChoiceItems(sites.map { it.label }.toTypedArray(),
                BooleanArray(sites.size) { sites[it].id !in hidden }) { _, which, checked ->
                if (checked) hidden.remove(sites[which].id) else hidden.add(sites[which].id)
            }
            .setPositiveButton("Save") { _, _ ->
                prefs.edit().putStringSet("hidden", hidden).apply()
                toast("Saved")
            }.setNegativeButton("Cancel", null).show()
    }

    private fun addSite() {
        val name = field("Name", InputType.TYPE_CLASS_TEXT)
        val url = field("https://…", InputType.TYPE_TEXT_VARIATION_URI)
        form("Add website", name, url) {
            val n = name.text.toString().trim()
            val u = url.text.toString().trim()
            if (n.isEmpty() || !u.startsWith("https://")) {
                toast("Need name and https:// URL"); return@form
            }
            val set = prefs.getStringSet("custom", emptySet()).orEmpty().toMutableSet()
            set.add("$n\n$u")
            prefs.edit().putStringSet("custom", set).apply()
            toast("Added $n")
            build()
        }
    }
    private fun downloadList(ads: Boolean) {
        val input = modernInput("https://…/hosts.txt")
        modernDialog().setTitle(if (ads) "Download ads list" else "Download trackers list")
            .setMessage("Plain text, one host per line")
            .setView(input)
            .setPositiveButton("Download") { _, _ ->
                val u = input.text.toString().trim()
                if (!u.startsWith("https://")) { toast("Need https URL"); return@setPositiveButton }
                toast("Downloading…")
                BlockList.downloadAndMerge(this, ads, u) { ok, msg ->
                    toast(if (ok) "OK · $msg" else "Fail · $msg")
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun editList(ads: Boolean) {
        val text = BlockList.exportText(this, ads)
        val input = modernInput("host per line").apply {
            setText(text)
            minLines = 6
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        modernDialog().setTitle(if (ads) "Custom ads hosts" else "Custom tracker hosts")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                BlockList.setFromText(this, ads, input.text.toString())
                toast("Saved")
            }.setNegativeButton("Cancel", null).show()
    }

    private fun chooseAndDownload() {
        val names = BlockList.PRESETS.map { it.name }.toTypedArray()
        modernDialog().setTitle("Choose host list")
            .setItems(names) { _, i ->
                val src = BlockList.PRESETS[i]
                val kind = if (src.ads) "ads" else "trackers"
                modernDialog().setTitle(src.name)
                    .setMessage(src.url + "\n\nMerge into " + kind + " custom list?")
                    .setPositiveButton("Download") { _, _ ->
                        toast("Downloading…")
                        BlockList.downloadAndMerge(this, src.ads, src.url) { ok, msg ->
                            toast(if (ok) "OK · $msg" else "Fail · $msg")
                        }
                    }.setNegativeButton("Cancel", null).show()
            }.setNegativeButton("Close", null).show()
    }

}
