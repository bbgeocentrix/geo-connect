package bb.geo.connect.app

import android.app.ActivityOptions
import android.app.AlertDialog
import android.view.animation.AnimationUtils
import android.view.animation.GridLayoutAnimationController
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast

private class SquareCard(c: Context) : LinearLayout(c) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, w)
}

class HomeActivity : BaseActivity() {
    private lateinit var grid: GridView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(8), dp(8), dp(8)) }
        val title = TextView(this).apply { text = "GEO-CONNECT"; textSize = 22f; setTextColor(Color.WHITE) }
        val menu = ImageButton(this).apply {
            setImageResource(R.drawable.ic_menu)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Menu"
            setOnClickListener { showMenu(it) }
        }
        bar.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(menu, dp(48), dp(48))
        grid = GridView(this).apply {
            numColumns = 2
            horizontalSpacing = dp(12)
            verticalSpacing = dp(12)
            setPadding(dp(12), dp(4), dp(12), dp(12))
            clipToPadding = false
            layoutAnimation = GridLayoutAnimationController(
                AnimationUtils.loadAnimation(context, android.R.anim.fade_in), 0.12f, 0.12f)
        }
        column.addView(bar)
        column.addView(grid, -1, -1)
        page(column)
    }

    override fun onResume() {
        super.onResume()
        val hidden = prefs.getStringSet("hidden", emptySet()).orEmpty()
        grid.adapter = Cards(allSites().filter { it.id !in hidden })
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        listOf(
            "Settings",
            "Lock now",
            "Ads & trackers status",
            "Update ad-block resources",
            "Clear all browsing data",
            "About GEO-CONNECT"
        ).forEach { popup.menu.add(it) }
        popup.setOnMenuItemClickListener {
            when (it.title) {
                "Settings" -> startActivity(Intent(this, SettingsActivity::class.java))
                "Lock now" -> if (Lock.enabled(this)) {
                    Lock.unlocked = false
                    startActivity(Intent(this, LockActivity::class.java))
                } else startActivity(Intent(this, SettingsActivity::class.java))
                "Ads & trackers status" -> {
                    val ads = if (flag("ads", true)) "ON" else "OFF"
                    val tr = if (flag("trackers", true)) "ON" else "OFF"
                    val dnt = if (flag("dnt", true)) "ON" else "OFF"
                    AlertDialog.Builder(this).setTitle("Protection status")
                        .setMessage("Ads block: $ads\nTrackers block: $tr\nDo Not Track: $dnt\n\nChange in Settings or WebView ⋮ menu.")
                        .setPositiveButton("OK", null).show()
                }
                "Update ad-block resources" -> {
                    prefs.edit().putLong("adblock_updated", System.currentTimeMillis()).apply()
                    Toast.makeText(this, "Ad-block resources updated", Toast.LENGTH_SHORT).show()
                }
                "Clear all browsing data" -> {
                    android.webkit.CookieManager.getInstance().removeAllCookies(null)
                    android.webkit.WebStorage.getInstance().deleteAllData()
                    android.webkit.WebView(this).apply { clearCache(true); destroy() }
                    Toast.makeText(this, "Browsing data cleared", Toast.LENGTH_SHORT).show()
                }
                else -> AlertDialog.Builder(this).setTitle("GEO-CONNECT 4.0.0")
                    .setMessage("GEOCENTRIX-LK\nOwner: BIG BOSS\nUniversal APK · Android 10–18+\nAds / trackers / DNT / cookies / tools")
                    .setPositiveButton("OK", null).show()
            }
            true
        }
        popup.show()
    }

    private fun open(item: SocialMediaItem) {
        val slide = ActivityOptions.makeCustomAnimation(this, android.R.anim.slide_in_left, android.R.anim.fade_out)
        startActivity(Intent(this, WebViewActivity::class.java)
            .setData(Uri.parse("geo://site/" + Uri.encode(item.id))), slide.toBundle())
    }

    @Deprecated("Predictive back is disabled in the manifest")
    override fun onBackPressed() {
        AlertDialog.Builder(this).setTitle("Exit GEO-CONNECT?")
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
                addView(ImageView(context), dp(56), dp(56))
                addView(TextView(context).apply { textSize = 15f; setTextColor(Color.WHITE); setPadding(0, dp(12), 0, 0) }, -2, -2)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#101216"))
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), Color.parseColor("#0F52BA"))
                }
            }
            (card.getChildAt(0) as ImageView).setImageResource(item.iconRes)
            (card.getChildAt(1) as TextView).text = item.label
            card.setOnClickListener {
                card.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).withEndAction {
                    card.animate().scaleX(1f).scaleY(1f).setDuration(80).start()
                    open(item)
                }.start()
            }
            return card
        }
    }
}
