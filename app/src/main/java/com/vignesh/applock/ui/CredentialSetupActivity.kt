package com.vignesh.applock.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import com.vignesh.applock.R
import com.vignesh.applock.data.LockType
import com.vignesh.applock.data.Prefs
import com.vignesh.applock.data.Secret
import com.vignesh.applock.lock.InputPanel

/** Create a PIN / pattern / password: enter it, then confirm it. */
class CredentialSetupActivity : SecureActivity() {

    companion object {
        const val EXTRA_TYPE = "type"
        const val EXTRA_MASTER = "master"   // true = save as the main code; false = return it (own code for one app)
        const val EXTRA_TITLE = "title"
        const val RESULT_SECRET = "secret"
    }

    private lateinit var type: LockType
    private var master = true
    private var first: String? = null
    private lateinit var panel: InputPanel
    private lateinit var subtitle: TextView
    private lateinit var error: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_lock)
        type = runCatching { LockType.valueOf(intent.getStringExtra(EXTRA_TYPE)!!) }.getOrDefault(LockType.PIN)
        master = intent.getBooleanExtra(EXTRA_MASTER, true)

        findViewById<TextView>(R.id.lockTitle).text = intent.getStringExtra(EXTRA_TITLE) ?: "Create ${type.label}"
        subtitle = findViewById(R.id.lockSubtitle)
        error = findViewById(R.id.lockError)
        findViewById<View>(R.id.fakeCrash).visibility = View.GONE

        panel = InputPanel(this, findViewById<FrameLayout>(R.id.inputContainer), type, 0, null) { onInput(it) }
        showStep()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (first != null) { first = null; error.text = ""; panel.clear(); showStep() }
                else { setResult(RESULT_CANCELED); finish() }
            }
        })
    }

    private fun showStep() {
        val what = when (type) {
            LockType.PIN -> "Enter a 4–8 digit PIN"
            LockType.PATTERN -> "Draw a pattern (connect at least 4 dots)"
            else -> "Type a password (at least 4 characters)"
        }
        subtitle.text = if (first == null) what else "Do it again to confirm"
    }

    private fun onInput(input: String) {
        if (first == null) {
            val problem = validate(input)
            if (problem != null) { error.text = problem; panel.showError(); return }
            first = input
            error.text = ""
            panel.clear()
            showStep()
        } else {
            if (input != first) {
                first = null
                error.text = "Didn't match. Start again."
                panel.showError()
                showStep()
                return
            }
            val secret = Secret.make(input)
            panel.hideKeyboard()
            if (master) {
                Prefs.setMaster(this, type, secret)
                setResult(RESULT_OK)
            } else {
                setResult(RESULT_OK, Intent().putExtra(RESULT_SECRET, secret))
            }
            finish()
        }
    }

    private fun validate(s: String): String? = when (type) {
        LockType.PIN -> if (s.length < 4 || s.length > 8 || !s.all { it.isDigit() }) "PIN must be 4 to 8 digits" else null
        LockType.PATTERN -> if (s.split("-").size < 4) "Connect at least 4 dots" else null
        else -> if (s.length < 4) "Use at least 4 characters" else null
    }
}
