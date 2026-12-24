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
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(32), dp(32), dp(32))
        }
        val info = TextView(this).apply { text = "GEO-CONNECT locked 🔒"; textSize = 20f; gravity = Gravity.CENTER }
        val input = EditText(this).apply {
            inputType = if (flag("numeric", true))
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            gravity = Gravity.CENTER
        }
        val ok = Button(this).apply { text = "Unlock" }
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
        box.addView(info)
        box.addView(input)
        box.addView(ok)
        page(box)
    }

    private fun unlock() {
        prefs.edit().remove("fails").remove("until").apply()
        Lock.unlocked = true
        Lock.leftAt = 0
        finish()
    }

    /** Biometric prompt opens by itself, no button tap needed. */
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
        asked = false
    }

    @Deprecated("Back must not bypass the lock")
    override fun onBackPressed() {
        moveTaskToBack(true)
    }
}
