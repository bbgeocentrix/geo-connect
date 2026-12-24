package bb.geo.connect.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Base64
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

val Context.prefs get() = getSharedPreferences("geo", Context.MODE_PRIVATE)
fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.flag(key: String, def: Boolean = false) = prefs.getBoolean(key, def)

fun Activity.page(content: View) {
    val root = FrameLayout(this)
    root.fitsSystemWindows = true
    root.setBackgroundColor(getColor(R.color.black2))
    root.addView(content)
    setContentView(root)
}

/** Custom sites are stored as "name\nhttps://url". */
fun Context.customSites(): List<SocialMediaItem> =
    prefs.getStringSet("custom", emptySet()).orEmpty().sorted().map {
        val (name, url) = it.split("\n", limit = 2)
        SocialMediaItem("c_$name", name, R.drawable.ic_globe, url,
            listOf(android.net.Uri.parse(url).host.orEmpty().removePrefix("www.")), "")
    }

fun Context.allSites() = SocialMediaRepository.all() + customSites()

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

/** Every screen except the lock screen extends this. */
open class BaseActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(getColor(R.color.black2)))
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
