package bb.geo.connect.app

import android.app.Activity
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class LockActivity : Activity() {
    private var cancel: CancellationSignal? = null
    private var asked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(32), dp(32), dp(32))
            setBackgroundColor(Ui.BG)
        }
        val badge = TextView(this).apply {
            text = "🔒"
            textSize = 36f
            gravity = Gravity.CENTER
        }
        val info = TextView(this).apply {
            text = ""
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, dp(12), 0, dp(8))
        }
        val hint = TextView(this).apply {
            text = "Enter PIN or password"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT_DIM)
            setPadding(0, 0, 0, dp(16))
        }
        val input = EditText(this).apply {
            inputType = if (flag("numeric", true))
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.TEXT_DIM)
            background = Ui.cardBg(dp(14).toFloat(), Ui.STROKE_DIM, 1, Ui.SURFACE2)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val ok = Button(this).apply {
            text = "Unlock"
            isAllCaps = false
            setTextColor(android.graphics.Color.WHITE)
            background = Ui.roundBtn(dp(14).toFloat(), Ui.ACCENT)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        ok.setOnClickListener {
            val now = System.currentTimeMillis()
            val until = prefs.getLong("until", 0)
            if (now < until) {
                info.text = "Wait ${(until - now) / 1000 + 1}s"
            } else if (Lock.check(this, input.text.toString())) {
                unlock()
            } else {
                val fails = prefs.getInt("fails", 0) + 1
                prefs.edit().putInt("fails", fails)
                    .putLong("until", if (fails >= 5) now + 30_000 else 0).apply()
                info.text = "Wrong, try again"
                input.text.clear()
            }
        }
        box.addView(badge)
        box.addView(info)
        box.addView(hint)
        box.addView(input, -1, -2)
        box.addView(android.view.View(this), -1, dp(12))
        box.addView(ok, -1, -2)
        setContentView(box)
        Anim.fadeIn(box, 400)
        Anim.typewrite(info, "GEO-CONNECT locked", 36) {
            Anim.fadeIn(hint, 400)
            if (flag("anim_text", true)) Anim.colorBreathe(info, Ui.TEXT, Ui.ACCENT2, 3000)
        }
        input.background = Ui.outlined(dp(14).toFloat(), Ui.STROKE_DIM, 2, Ui.SURFACE2)
        ok.background = Ui.roundBtn(dp(14).toFloat(), Ui.ACCENT, Ui.ACCENT2, 2)
    }

    private fun unlock() {
        prefs.edit().remove("fails").remove("until").apply()
        Lock.unlocked = true
        Lock.leftAt = 0
        finish()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || asked || !flag("bio", true)) return
        asked = true
        val signal = CancellationSignal()
        cancel = signal
        BiometricPrompt.Builder(this)
            .setTitle("Unlock GEO-CONNECT")
            .setNegativeButton("Use PIN / password", mainExecutor) { _, _ -> }
            .build()
            .authenticate(signal, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = unlock()
            })
    }

    override fun onStop() {
        super.onStop()
        cancel?.cancel()
    }
}
