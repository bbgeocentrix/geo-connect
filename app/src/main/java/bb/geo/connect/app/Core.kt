package bb.geo.connect.app

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

val Context.prefs get() = getSharedPreferences("geo", Context.MODE_PRIVATE)
fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.flag(key: String, def: Boolean = false) = prefs.getBoolean(key, def)

object Ui {
    // Dynamic theme — updated by Theme.sync()
    var BG = 0xFF0A0B0F.toInt()
    var SURFACE = 0xFF12141A.toInt()
    var SURFACE2 = 0xFF1A1D26.toInt()
    var CARD = 0xFF141820.toInt()
    var STROKE = 0xFF1F51FF.toInt()
    var STROKE_DIM = 0xFF2A2F3A.toInt()
    var ACCENT = 0xFF1F51FF.toInt()
    var ACCENT2 = 0xFF4169E1.toInt()
    var TEXT = 0xFFF2F4F8.toInt()
    var TEXT_DIM = 0xFF9AA3B2.toInt()
    var DANGER = 0xFFE5484D.toInt()
    var OK = 0xFF30A46C.toInt()
    var PROGRESS_GLOW = 0xFF5B8CFF.toInt()

    fun cardBg(radius: Float, stroke: Int = STROKE_DIM, strokeW: Int = 2, fill: Int = CARD) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radius
            setStroke(strokeW, stroke)
        }

    fun outlined(radius: Float, stroke: Int = ACCENT, strokeW: Int = 2, fill: Int = Color.TRANSPARENT) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radius
            setStroke(strokeW, stroke)
        }

    fun pill(radius: Float, fill: Int = SURFACE2) =
        GradientDrawable().apply { setColor(fill); cornerRadius = radius }

    fun roundBtn(radius: Float = 14f, fill: Int = ACCENT, stroke: Int = ACCENT2, strokeW: Int = 2) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radius
            setStroke(strokeW, stroke)
        }
}

/** Theme sync — dark (default) or follow system night mode when enabled. */
object Theme {
    fun sync(c: Context) {
        val follow = c.flag("theme_system", true)
        val night = if (follow) {
            val ui = c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
            ui == android.content.res.Configuration.UI_MODE_NIGHT_YES ||
                ui == android.content.res.Configuration.UI_MODE_NIGHT_UNDEFINED
        } else c.flag("theme_dark", true)

        if (night) {
            Ui.BG = 0xFF0A0B0F.toInt()
            Ui.SURFACE = 0xFF12141A.toInt()
            Ui.SURFACE2 = 0xFF1A1D26.toInt()
            Ui.CARD = 0xFF141820.toInt()
            Ui.STROKE = 0xFF1F51FF.toInt()
            Ui.STROKE_DIM = 0xFF2A2F3A.toInt()
            Ui.ACCENT = 0xFF1F51FF.toInt()
            Ui.ACCENT2 = 0xFF4169E1.toInt()
            Ui.TEXT = 0xFFF2F4F8.toInt()
            Ui.TEXT_DIM = 0xFF9AA3B2.toInt()
            Ui.PROGRESS_GLOW = 0xFF5B8CFF.toInt()
        } else {
            Ui.BG = 0xFFF5F6FA.toInt()
            Ui.SURFACE = 0xFFFFFFFF.toInt()
            Ui.SURFACE2 = 0xFFEEF0F5.toInt()
            Ui.CARD = 0xFFFFFFFF.toInt()
            Ui.STROKE = 0xFF1F51FF.toInt()
            Ui.STROKE_DIM = 0xFFD0D5E0.toInt()
            Ui.ACCENT = 0xFF1F51FF.toInt()
            Ui.ACCENT2 = 0xFF0F52BA.toInt()
            Ui.TEXT = 0xFF12141A.toInt()
            Ui.TEXT_DIM = 0xFF5C6578.toInt()
            Ui.PROGRESS_GLOW = 0xFF4169E1.toInt()
        }
    }
}

// —— Animations ——
object Anim {
    private val main = Handler(Looper.getMainLooper())

    fun fadeIn(v: View, duration: Long = 420, from: Float = 0f) {
        v.alpha = from
        v.animate().alpha(1f).setDuration(duration).setInterpolator(DecelerateInterpolator()).start()
    }

    fun fadeOut(v: View, duration: Long = 280, end: (() -> Unit)? = null) {
        v.animate().alpha(0f).setDuration(duration).withEndAction { end?.invoke() }.start()
    }

    fun pulseOutline(v: View, cycles: Int = 2) {
        val start = v.alpha
        val a = ObjectAnimator.ofFloat(v, View.ALPHA, start, 0.45f, 1f).apply {
            duration = 700
            repeatCount = cycles
            interpolator = AccelerateDecelerateInterpolator()
        }
        a.start()
    }

    fun scalePop(v: View) {
        v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(50).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
        }.start()
    }

    /** Typewriter text into a TextView */
    fun typewrite(tv: TextView, full: String, speedMs: Long = 28, onDone: (() -> Unit)? = null) {
        tv.text = ""
        tv.alpha = 1f
        var i = 0
        val h = Handler(Looper.getMainLooper())
        val step = object : Runnable {
            override fun run() {
                if (i <= full.length) {
                    tv.text = full.substring(0, i)
                    i++
                    h.postDelayed(this, speedMs)
                } else onDone?.invoke()
            }
        }
        h.post(step)
    }

    /** Fade + slight rise for titles */
    fun titleIn(tv: TextView, delay: Long = 0) {
        tv.alpha = 0f
        tv.translationY = 12f
        tv.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(480)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    /** Soft color shift loop on text (theme accent pulse) */
    fun colorBreathe(tv: TextView, c1: Int = Ui.TEXT, c2: Int = Ui.ACCENT2, period: Long = 3200) {
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = period
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                tv.setTextColor(blend(c1, c2, t * 0.35f))
            }
        }
        anim.start()
        tv.tag = anim // allow cancel later
    }

    fun blend(a: Int, b: Int, t: Float): Int {
        val tt = t.coerceIn(0f, 1f)
        val ar = Color.red(a); val ag = Color.green(a); val ab = Color.blue(a)
        val br = Color.red(b); val bg = Color.green(b); val bb = Color.blue(b)
        return Color.rgb(
            (ar + (br - ar) * tt).toInt(),
            (ag + (bg - ag) * tt).toInt(),
            (ab + (bb - ab) * tt).toInt()
        )
    }

    fun progressGlow(bar: ProgressBar, outline: View) {
        outline.alpha = 0.3f
        val glow = ObjectAnimator.ofFloat(outline, View.ALPHA, 0.25f, 0.85f, 0.25f).apply {
            duration = 1400
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        glow.start()
        outline.tag = glow
    }

    fun staggerFade(views: List<View>, gap: Long = 40, base: Long = 80) {
        views.forEachIndexed { i, v ->
            v.alpha = 0f
            v.animate().alpha(1f).setStartDelay(base + i * gap).setDuration(320).start()
        }
    }
}

fun Activity.page(content: View) {
    Theme.sync(this)
    val root = FrameLayout(this)
    root.fitsSystemWindows = true
    root.setBackgroundColor(Ui.BG)
    root.addView(content)
    setContentView(root)
    Anim.fadeIn(root, 300)
}

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun Context.modernDialog(): AlertDialog.Builder =
    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)

fun Context.modernInput(hint: String, type: Int = android.text.InputType.TYPE_CLASS_TEXT): EditText =
    EditText(this).apply {
        this.hint = hint
        inputType = type
        setTextColor(Ui.TEXT)
        setHintTextColor(Ui.TEXT_DIM)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = Ui.outlined(dp(12).toFloat(), Ui.STROKE_DIM, 2, Ui.SURFACE2)
    }

fun Context.modernButton(label: String, accent: Boolean = true, onClick: () -> Unit): Button =
    Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(if (accent) Color.WHITE else Ui.TEXT)
        background = if (accent) Ui.roundBtn(dp(14).toFloat(), Ui.ACCENT, Ui.ACCENT2, 2)
        else Ui.outlined(dp(14).toFloat(), Ui.STROKE_DIM, 2, Ui.SURFACE2)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        setOnClickListener {
            Anim.scalePop(this)
            onClick()
        }
    }

fun Context.sectionTitle(text: String): TextView =
    TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(Ui.ACCENT2)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(20), 0, dp(10))
        letterSpacing = 0.04f
        Anim.titleIn(this)
    }

fun Context.customSites(): List<SocialMediaItem> =
    prefs.getStringSet("custom", emptySet()).orEmpty().sorted().map {
        val (name, url) = it.split("\n", limit = 2)
        SocialMediaItem("c_$name", name, R.drawable.ic_globe, url,
            listOf(android.net.Uri.parse(url).host.orEmpty().removePrefix("www.")), "")
    }

fun Context.allSites() = SocialMediaRepository.all() + customSites()

fun Context.orderedSites(): List<SocialMediaItem> {
    val hidden = prefs.getStringSet("hidden", emptySet()).orEmpty()
    val all = allSites().filter { it.id !in hidden }
    val order = prefs.getString("order", null)?.split(",")?.filter { it.isNotBlank() }
    if (order.isNullOrEmpty()) return all
    val map = all.associateBy { it.id }
    val ordered = order.mapNotNull { map[it] }.toMutableList()
    all.forEach { if (it.id !in order) ordered.add(it) }
    return ordered
}

fun Context.saveOrder(ids: List<String>) {
    prefs.edit().putString("order", ids.joinToString(",")).apply()
}

fun Context.moveSite(id: String, delta: Int) {
    val list = orderedSites().map { it.id }.toMutableList()
    val i = list.indexOf(id)
    if (i < 0) return
    val j = (i + delta).coerceIn(0, list.lastIndex)
    if (i == j) return
    val item = list.removeAt(i)
    list.add(j, item)
    saveOrder(list)
}

fun Context.hideSite(id: String) {
    val hidden = prefs.getStringSet("hidden", emptySet()).orEmpty().toMutableSet()
    hidden.add(id)
    prefs.edit().putStringSet("hidden", hidden).apply()
}

fun Context.unhideSite(id: String) {
    val hidden = prefs.getStringSet("hidden", emptySet()).orEmpty().toMutableSet()
    hidden.remove(id)
    prefs.edit().putStringSet("hidden", hidden).apply()
}

fun Context.deleteCustomSite(id: String) {
    if (!id.startsWith("c_")) return
    val name = id.removePrefix("c_")
    val set = prefs.getStringSet("custom", emptySet()).orEmpty().toMutableSet()
    set.removeAll { it.startsWith("$name\n") }
    prefs.edit().putStringSet("custom", set).apply()
    val order = prefs.getString("order", null)?.split(",")?.filter { it != id }
    if (order != null) prefs.edit().putString("order", order.joinToString(",")).apply()
    unhideSite(id)
}

fun Context.updateCustomSite(oldId: String, newName: String, newUrl: String) {
    if (!oldId.startsWith("c_")) return
    val oldName = oldId.removePrefix("c_")
    val set = prefs.getStringSet("custom", emptySet()).orEmpty().toMutableSet()
    set.removeAll { it.startsWith("$oldName\n") }
    set.add("$newName\n$newUrl")
    prefs.edit().putStringSet("custom", set).apply()
    val order = prefs.getString("order", null)?.split(",")?.toMutableList()
    if (order != null) {
        val i = order.indexOf(oldId)
        if (i >= 0) order[i] = "c_$newName"
        prefs.edit().putString("order", order.joinToString(",")).apply()
    }
}


/** Built-in + custom ad/tracker host lists (prefs). */
object BlockList {
    val BUILTIN_ADS = listOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "pagead2.googlesyndication.com",
        "static.ads-twitter.com", "ads-twitter.com", "taboola.com", "outbrain.com",
        "criteo.com", "adnxs.com", "adsrvr.org", "moatads.com", "amazon-adsystem.com",
        "advertising.com", "adsafeprotected.com", "pubmatic.com"
    )
    val BUILTIN_TRACKERS = listOf(
        "google-analytics.com", "googletagmanager.com", "googletagservices.com",
        "scorecardresearch.com", "hotjar.com", "clarity.ms", "segment.io", "segment.com",
        "mixpanel.com", "amplitude.com", "facebook.net", "connect.facebook.net"
    )

    fun customAds(c: Context): Set<String> =
        c.prefs.getStringSet("block_ads_custom", emptySet()).orEmpty()

    fun customTrackers(c: Context): Set<String> =
        c.prefs.getStringSet("block_tr_custom", emptySet()).orEmpty()

    fun allAds(c: Context): Set<String> = (BUILTIN_ADS + customAds(c)).toSet()
    fun allTrackers(c: Context): Set<String> = (BUILTIN_TRACKERS + customTrackers(c)).toSet()

    fun addCustom(c: Context, ads: Boolean, hosts: Collection<String>) {
        val key = if (ads) "block_ads_custom" else "block_tr_custom"
        val set = c.prefs.getStringSet(key, emptySet()).orEmpty().toMutableSet()
        hosts.map { it.trim().lowercase().removePrefix("www.") }.filter { it.contains(".") }.forEach { set.add(it) }
        c.prefs.edit().putStringSet(key, set).apply()
    }

    fun clearCustom(c: Context, ads: Boolean) {
        c.prefs.edit().remove(if (ads) "block_ads_custom" else "block_tr_custom").apply()
    }

    fun setFromText(c: Context, ads: Boolean, text: String) {
        val hosts = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val key = if (ads) "block_ads_custom" else "block_tr_custom"
        c.prefs.edit().putStringSet(key, hosts.map { it.lowercase().removePrefix("www.") }.toSet()).apply()
    }

    fun exportText(c: Context, ads: Boolean): String {
        val set = if (ads) customAds(c) else customTrackers(c)
        return set.sorted().joinToString("\n")
    }

    /** Download a plain host list (one host per line) and merge into custom list. */
    fun downloadAndMerge(c: Context, ads: Boolean, url: String, onDone: (Boolean, String) -> Unit) {
        Thread {
            try {
                val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 12000
                conn.readTimeout = 20000
                conn.requestMethod = "GET"
                conn.setRequestProperty("User-Agent", "GEO-CONNECT/4.5")
                val code = conn.responseCode
                if (code !in 200..299) {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        onDone(false, "HTTP $code")
                    }
                    return@Thread
                }
                val body = conn.inputStream.bufferedReader().readText()
                val hosts = body.lines().map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("!") }
                    .map { it.split(Regex("\\s+"))[0].lowercase().removePrefix("||").removePrefix("www.").trim('.') }
                    .filter { it.contains(".") && !it.contains("*") && !it.contains("/") }
                    .toSet()
                addCustom(c, ads, hosts)
                c.prefs.edit().putLong(if (ads) "ads_list_ts" else "tr_list_ts", System.currentTimeMillis()).apply()
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    onDone(true, "${hosts.size} hosts")
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    onDone(false, e.message?.take(60) ?: "fail")
                }
            }
        }.start()
    }
}

object Lock {
    var unlocked = false
    var leftAt = 0L
    var started = 0

    fun enabled(c: Context) = c.prefs.getString("hash", null) != null

    private fun hash(secret: String, salt: ByteArray): String {
        val spec = PBEKeySpec(secret.toCharArray(), salt, 60_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun save(c: Context, secret: String, numeric: Boolean) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        c.prefs.edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", hash(secret, salt)).putBoolean("numeric", numeric).apply()
        unlocked = true
    }

    fun check(c: Context, secret: String): Boolean {
        val salt = Base64.decode(c.prefs.getString("salt", ""), Base64.NO_WRAP)
        return hash(secret, salt) == c.prefs.getString("hash", null)
    }
}

open class BaseActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Theme.sync(this)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Ui.BG))
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            window.statusBarColor = Ui.BG
            window.navigationBarColor = Ui.BG
        }
    }

    override fun onStart() {
        super.onStart()
        Lock.started++
        val away = Lock.leftAt > 0 && Lock.started == 1 &&
            SystemClock.elapsedRealtime() - Lock.leftAt >= prefs.getLong("timeout", 0L)
        if (away) Lock.unlocked = false
        Lock.leftAt = 0
    }

    override fun onResume() {
        super.onResume()
        Theme.sync(this)
        if (flag("secure", true)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val locked = Lock.enabled(this) && !Lock.unlocked
        window.decorView.alpha = if (locked) 0f else 1f
        if (locked) startActivity(Intent(this, LockActivity::class.java))
    }

    override fun onStop() {
        super.onStop()
        Lock.started--
        if (Lock.started == 0 && !isChangingConfigurations) Lock.leftAt = SystemClock.elapsedRealtime()
    }
}
