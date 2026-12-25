package bb.geo.connect.app

import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : BaseActivity() {
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        page(ScrollView(this).apply { addView(list) })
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
            AlertDialog.Builder(this).setItems(names) { _, i -> prefs.edit().putLong("timeout", values[i]).apply() }.show()
        }

        header("Browsing 🌐")
        toggle("JavaScript enabled", "js", true)
        toggle("Hide \"get the app\" banners", "clean", true)
        toggle("Data saver (no images)", "saver", false)
        toggle("Dark web pages (Android 13+)", "dark", true)
        toggle("Desktop mode (default)", "desktop", false)
        toggle("Speed mode (use cache)", "speed", true)

        header("Ads & Privacy 🛡️")
        toggle("Block ads", "ads", true)
        toggle("Block trackers", "trackers", true)
        toggle("Do Not Track (DNT)", "dnt", true)
        toggle("Hide cookie consent banners", "cookie_banner", false)
        action("Update ad-block resources") {
            // Re-inject on next page load; resources are built-in + network host list
            prefs.edit().putLong("adblock_updated", System.currentTimeMillis()).apply()
            toast("Ad-block list refreshed (built-in + host block). Open a page to apply.")
        }
        toggle("Accept cookies", "cookies_accept", true)
        toggle("Allow third-party cookies", "cookies_3p", false)

        header("Cards 🧩")
        action("Show / hide cards") { chooseCards() }
        action("Add a website") { addSite() }
        if (customSites().isNotEmpty()) action("Remove added websites") {
            prefs.edit().remove("custom").apply(); build()
        }

        header("Privacy 🧹")
        action("Sign out everywhere & clear data") {
            AlertDialog.Builder(this).setMessage("Clear all cookies, site data and cache?")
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

        header("About")
        action("Version & build info") {
            AlertDialog.Builder(this).setTitle("GEO-CONNECT 4.0.0")
                .setMessage("GEOCENTRIX-LK\nOwner: BIG BOSS\nPackage: bb.geo.connect.app\nAndroid 10 – 18+\nUniversal APK (armeabi-v7a, arm64-v8a, x86, x86_64)\n\nFeatures: multi-tab, ads/tracker block, DNT, cookie controls, Google sign-in fix, advanced inject, tools menu.")
                .setPositiveButton("OK", null).show()
        }
    }

    private fun header(t: String) = list.addView(TextView(this).apply {
        text = t; textSize = 18f; setTextColor(0xFF1F51FF.toInt()); setPadding(0, dp(16), 0, dp(8))
    })

    private fun action(t: String, run: () -> Unit) = list.addView(Button(this).apply {
        text = t; isAllCaps = false; setOnClickListener { run() }
    })

    private fun toggle(t: String, key: String, def: Boolean) = list.addView(Switch(this).apply {
        text = t; isChecked = flag(key, def); setPadding(0, dp(12), 0, dp(12))
        setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key, on).apply() }
    })

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun field(hintText: String, type: Int) = EditText(this).apply { hint = hintText; inputType = type }

    private fun form(title: String, a: EditText, b: EditText, save: () -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(a); addView(b) }
        AlertDialog.Builder(this).setTitle(title).setView(box)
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
        AlertDialog.Builder(this)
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
                toast("Need name and https:// URL")
                return@form
            }
            val set = prefs.getStringSet("custom", emptySet()).orEmpty().toMutableSet()
            set.add("$n\n$u")
            prefs.edit().putStringSet("custom", set).apply()
            toast("Added $n")
            build()
        }
    }
}
