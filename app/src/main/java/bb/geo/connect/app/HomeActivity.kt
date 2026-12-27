package bb.geo.connect.app

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.GridLayoutAnimationController
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView

private class SquareCard(c: Context) : LinearLayout(c) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, w)
}

class HomeActivity : BaseActivity() {
    private lateinit var grid: GridView
    private lateinit var subtitle: TextView
    private lateinit var title: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Theme.sync(this)
        window.setFlags(
            android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        )
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }

        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(10), dp(10))
            setBackgroundColor(Ui.SURFACE)
            background = Ui.outlined(0f, Ui.STROKE_DIM, 0, Ui.SURFACE)
        }
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        title = TextView(this).apply {
            textSize = 20f
            setTextColor(Ui.TEXT)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.02f
        }
        subtitle = TextView(this).apply {
            textSize = 11f
            setTextColor(Ui.TEXT_DIM)
            setPadding(0, dp(2), 0, 0)
            alpha = 0f
        }
        titleBox.addView(title)
        titleBox.addView(subtitle)
        val menu = ImageButton(this).apply {
            setImageResource(R.drawable.ic_menu)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Menu"
            setColorFilter(Ui.ACCENT2)
            background = Ui.outlined(dp(22).toFloat(), Ui.STROKE_DIM, 1, Color.TRANSPARENT)
            setOnClickListener { Anim.scalePop(this); showMenu(it) }
        }
        bar.addView(titleBox, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(menu, dp(44), dp(44))

        grid = GridView(this).apply {
            numColumns = 4
            horizontalSpacing = dp(10)
            verticalSpacing = dp(10)
            setPadding(dp(12), dp(12), dp(12), dp(16))
            clipToPadding = false
            setBackgroundColor(Ui.BG)
            layoutAnimation = GridLayoutAnimationController(
                AnimationUtils.loadAnimation(context, android.R.anim.fade_in), 0.04f, 0.04f)
            isFastScrollEnabled = true
            setScrollingCacheEnabled(true)
        }
        column.addView(bar)
        column.addView(View(this).apply { setBackgroundColor(Ui.STROKE_DIM) }, -1, 1)
        column.addView(grid, -1, -1)
        page(column)

        // Title typewriter + subtitle fade + color breathe
        Anim.typewrite(title, "GEO-CONNECT", 32) {
            Anim.fadeIn(subtitle, 500)
            if (flag("anim_text", true)) Anim.colorBreathe(title, Ui.TEXT, Ui.ACCENT2, 3600)
        }
    }

    override fun onResume() {
        super.onResume()
        Theme.sync(this)
        val sites = orderedSites()
        subtitle.text = "${sites.size} · long-press"
        grid.adapter = Cards(sites)
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        listOf(
            "Settings",
            "Add website",
            "Reset card order",
            "Show hidden cards",
            "Protection status",
            "Load full ads pack",
            "Load full trackers pack",
            "Choose host list download",
            "Toggle ads block",
            "Toggle trackers block",
            "Lock now",
            "Clear browsing data",
            "Clear cache only",
            "About"
        ).forEach { popup.menu.add(it) }
        popup.setOnMenuItemClickListener {
            when (it.title) {
                "Settings" -> startActivity(Intent(this, SettingsActivity::class.java))
                "Add website" -> promptAddSite()
                "Reset card order" -> { prefs.edit().remove("order").apply(); onResume() }
                "Show hidden cards" -> showHidden()
                "Protection status" -> {
                    modernDialog().setTitle("Protection")
                        .setMessage(
                            "Ads: ${if (flag("ads", true)) "ON" else "OFF"}\n" +
                            "Trackers: ${if (flag("trackers", true)) "ON" else "OFF"}\n" +
                            "DNT: ${if (flag("dnt", true)) "ON" else "OFF"}\n" +
                            "Ads hosts: ${BlockList.allAds(this).size}\n" +
                            "Tracker hosts: ${BlockList.allTrackers(this).size}"
                        ).setPositiveButton("OK", null).show()
                }
                "Load full ads pack" -> toast("Ads pack · ${BlockList.loadFullAssetPack(this, true)} hosts")
                "Load full trackers pack" -> toast("Trackers · ${BlockList.loadFullAssetPack(this, false)} hosts")
                "Choose host list download" -> startActivity(Intent(this, SettingsActivity::class.java))
                "Toggle ads block" -> {
                    prefs.edit().putBoolean("ads", !flag("ads", true)).apply()
                    toast("Ads ${if (flag("ads", true)) "ON" else "OFF"}")
                }
                "Toggle trackers block" -> {
                    prefs.edit().putBoolean("trackers", !flag("trackers", true)).apply()
                    toast("Trackers ${if (flag("trackers", true)) "ON" else "OFF"}")
                }
                "Lock now" -> if (Lock.enabled(this)) {
                    Lock.unlocked = false
                    startActivity(Intent(this, LockActivity::class.java))
                } else startActivity(Intent(this, SettingsActivity::class.java))
                "Clear browsing data" -> {
                    try {
                        android.webkit.CookieManager.getInstance().removeAllCookies(null)
                        android.webkit.WebStorage.getInstance().deleteAllData()
                        android.webkit.WebView(this).apply { clearCache(true); destroy() }
                        toast("Cleared")
                    } catch (_: Exception) {}
                }
                "Clear cache only" -> {
                    try {
                        android.webkit.WebView(this).apply { clearCache(true); destroy() }
                        toast("Cache cleared")
                    } catch (_: Exception) {}
                }
                else -> modernDialog().setTitle("GEO-CONNECT 4.7.0")
                    .setMessage("GEOCENTRIX-LK · BIG BOSS")
                    .setPositiveButton("OK", null).show()
            }
            true
        }
        popup.show()
    }

    private fun showHidden() {
        val hidden = prefs.getStringSet("hidden", emptySet()).orEmpty()
        if (hidden.isEmpty()) return
        val sites = allSites().filter { it.id in hidden }
        modernDialog().setTitle("Hidden")
            .setItems(sites.map { it.label }.toTypedArray()) { _, i ->
                unhideSite(sites[i].id); onResume()
            }.setNegativeButton("Close", null).show()
    }

    private fun promptAddSite() {
        val name = modernInput("Name")
        val url = modernInput("https://…", InputType.TYPE_TEXT_VARIATION_URI)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(name); addView(View(this@HomeActivity), -1, dp(8)); addView(url)
        }
        modernDialog().setTitle("Add")
            .setView(box)
            .setPositiveButton("Add") { _, _ ->
                val n = name.text.toString().trim()
                val u = url.text.toString().trim()
                if (n.isEmpty() || !u.startsWith("https://")) return@setPositiveButton
                val set = prefs.getStringSet("custom", emptySet()).orEmpty().toMutableSet()
                set.add("$n\n$u")
                prefs.edit().putStringSet("custom", set).apply()
                onResume()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun open(item: SocialMediaItem) {
        try {
            val slide = ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out)
            startActivity(Intent(this, WebViewActivity::class.java)
                .setData(Uri.parse("geo://site/" + Uri.encode(item.id))), slide.toBundle())
        } catch (_: Exception) {}
    }

    private fun cardLongPress(item: SocialMediaItem) {
        val isCustom = item.id.startsWith("c_")
        val options = mutableListOf(
            "Open", "Move left ←", "Move right →", "Move to start", "Move to end",
            "Hide from home", "Share link", "Copy URL"
        )
        if (isCustom) { options.add("Edit website"); options.add("Delete website") }
        modernDialog().setTitle(item.label)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Open" -> open(item)
                    "Move left ←" -> { moveSite(item.id, -1); onResume() }
                    "Move right →" -> { moveSite(item.id, 1); onResume() }
                    "Move to start" -> {
                        val ids = orderedSites().map { it.id }.toMutableList()
                        ids.remove(item.id); ids.add(0, item.id); saveOrder(ids); onResume()
                    }
                    "Move to end" -> {
                        val ids = orderedSites().map { it.id }.toMutableList()
                        ids.remove(item.id); ids.add(item.id); saveOrder(ids); onResume()
                    }
                    "Hide from home" -> { hideSite(item.id); onResume() }
                    "Share link" -> {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, item.webUrl)
                        startActivity(Intent.createChooser(send, "Share"))
                    }
                    "Copy URL" -> {
                        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("url", item.webUrl))
                    }
                    "Edit website" -> editCustom(item)
                    "Delete website" -> modernDialog().setTitle(item.label)
                        .setPositiveButton("Delete") { _, _ -> deleteCustomSite(item.id); onResume() }
                        .setNegativeButton("Cancel", null).show()
                }
            }.setNegativeButton("Close", null).show()
    }

    private fun editCustom(item: SocialMediaItem) {
        if (!item.id.startsWith("c_")) return
        val name = modernInput("Name").apply { setText(item.label) }
        val url = modernInput("https://…", InputType.TYPE_TEXT_VARIATION_URI).apply { setText(item.webUrl) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(name); addView(View(this@HomeActivity), -1, dp(8)); addView(url)
        }
        modernDialog().setTitle("Edit").setView(box)
            .setPositiveButton("Save") { _, _ ->
                val n = name.text.toString().trim()
                val u = url.text.toString().trim()
                if (n.isEmpty() || !u.startsWith("https://")) return@setPositiveButton
                updateCustomSite(item.id, n, u); onResume()
            }.setNegativeButton("Cancel", null).show()
    }

    @Deprecated("Predictive back is disabled in the manifest")
    override fun onBackPressed() {
        modernDialog().setTitle("Exit?")
            .setPositiveButton("Exit") { _, _ -> finish() }
            .setNegativeButton("Stay", null).show()
    }

    private inner class Cards(val items: List<SocialMediaItem>) : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = items[position]
            val card = convertView as? LinearLayout ?: SquareCard(this@HomeActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(10), dp(6), dp(8))
                addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE }, dp(34), dp(34))
                addView(TextView(context).apply {
                    textSize = 10.5f
                    setTextColor(Ui.TEXT)
                    gravity = Gravity.CENTER
                    maxLines = 2
                    setPadding(0, dp(6), 0, 0)
                }, -1, -2)
                // outlined card
                background = Ui.cardBg(dp(14).toFloat(), Ui.STROKE_DIM, dp(2), Ui.CARD)
                elevation = dp(3).toFloat()
                alpha = 0f
            }
            (card.getChildAt(0) as ImageView).setImageResource(item.iconRes)
            (card.getChildAt(1) as TextView).apply {
                text = item.label
                setTextColor(Ui.TEXT)
            }
            // staggered fade-in for visible cells
            if (card.alpha < 1f) {
                card.animate().alpha(1f).setStartDelay((position % 8) * 35L).setDuration(280).start()
            }
            card.setOnClickListener {
                Anim.scalePop(card)
                open(item)
            }
            card.setOnLongClickListener {
                card.background = Ui.cardBg(dp(14).toFloat(), Ui.ACCENT, dp(2), Ui.SURFACE2)
                Anim.pulseOutline(card, 1)
                cardLongPress(item)
                card.postDelayed({
                    card.background = Ui.cardBg(dp(14).toFloat(), Ui.STROKE_DIM, dp(2), Ui.CARD)
                }, 450)
                true
            }
            return card
        }
    }
}
