package com.vignesh.applock.lock

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.vignesh.applock.LockEngine
import com.vignesh.applock.R
import com.vignesh.applock.data.LockType
import com.vignesh.applock.data.Prefs
import com.vignesh.applock.data.Secret

/** The lock screen shown on top of a locked app (also used to open AppLock itself). */
class LockActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PKG = "pkg"
        const val EXTRA_MODE = "mode"
        const val MODE_APP = 0      // locking another app
        const val MODE_SELF = 1     // opening AppLock
        const val MODE_GUARD = 2    // uninstall / turn-off protection

        fun intent(ctx: Context, pkg: String, mode: Int): Intent =
            Intent(ctx, LockActivity::class.java)
                .putExtra(EXTRA_PKG, pkg)
                .putExtra(EXTRA_MODE, mode)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)

        fun startSelf(a: Activity) {
            a.startActivity(intent(a, a.packageName, MODE_SELF))
            a.overridePendingTransition(0, 0)
        }
    }

    private var pkg = ""
    private var mode = MODE_APP
    private var type = LockType.PIN
    private var secret: String? = null
    private var appLabel = ""
    private var wrong = 0
    private var snapped = false
    private var lockoutUntil = 0L
    private var bioShownOnce = false
    private var panel: InputPanel? = null
    private lateinit var camera: IntruderCamera

    private lateinit var icon: ImageView
    private lateinit var title: TextView
    private lateinit var subtitle: TextView
    private lateinit var error: TextView
    private lateinit var footer: TextView
    private lateinit var container: FrameLayout
    private lateinit var fake: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_lock)
        icon = findViewById(R.id.lockIcon)
        title = findViewById(R.id.lockTitle)
        subtitle = findViewById(R.id.lockSubtitle)
        error = findViewById(R.id.lockError)
        footer = findViewById(R.id.lockFooter)
        container = findViewById(R.id.inputContainer)
        fake = findViewById(R.id.fakeCrash)
        camera = IntruderCamera(this)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = cancel()
        })
        findViewById<View>(R.id.fakeClose).setOnClickListener { cancel() }
        findViewById<View>(R.id.fakeInfo).setOnClickListener { cancel() }
        // Secret way past the fake crash box: long-press it.
        findViewById<View>(R.id.fakeCard).setOnLongClickListener {
            fake.visibility = View.GONE
            maybeAutoBio()
            true
        }
        setup(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val newPkg = intent.getStringExtra(EXTRA_PKG) ?: return
        val newMode = intent.getIntExtra(EXTRA_MODE, MODE_APP)
        if (newPkg != pkg || newMode != mode) {
            setIntent(intent)
            setup(intent)
        }
    }

    private fun setup(i: Intent) {
        pkg = i.getStringExtra(EXTRA_PKG) ?: packageName
        mode = i.getIntExtra(EXTRA_MODE, MODE_APP)
        wrong = 0
        snapped = false
        bioShownOnce = false
        error.text = ""

        var useFake = false
        var hasCustom = false
        if (mode == MODE_APP) {
            val cfg = Prefs.appConfig(this, pkg)
            if (cfg == null) { finishQuiet(); return }
            type = cfg.type
            secret = cfg.custom ?: Prefs.master(this, type)
            hasCustom = cfg.custom != null
            useFake = cfg.fakeCrash
        } else {
            type = Prefs.masterType(this)
            secret = Prefs.master(this, type)
        }

        // Fall back to the main PIN if the chosen type isn't ready.
        if (type == LockType.BIOMETRIC) {
            if (!Prefs.biometricAvailable(this)) type = LockType.PIN
            secret = Prefs.master(this, LockType.PIN)
        } else if (secret == null) {
            type = LockType.PIN
            secret = Prefs.master(this, LockType.PIN)
        }
        if (secret == null) { // nothing set up yet
            finishQuiet(); return
        }

        // Header
        when (mode) {
            MODE_APP -> {
                appLabel = try {
                    val ai = packageManager.getApplicationInfo(pkg, 0)
                    icon.setImageDrawable(ai.loadIcon(packageManager))
                    ai.loadLabel(packageManager).toString()
                } catch (e: Exception) { pkg }
            }
            MODE_SELF -> { icon.setImageResource(R.mipmap.ic_launcher); appLabel = getString(R.string.app_name) }
            else -> { icon.setImageResource(R.mipmap.ic_launcher); appLabel = "Protected setting" }
        }
        title.text = appLabel
        updateSubtitle()

        // Footer: way back to the main PIN if a different code is used.
        val canUseMaster = mode == MODE_APP && (hasCustom || type != LockType.PIN)
        footer.visibility = if (canUseMaster) View.VISIBLE else View.GONE
        footer.text = "Forgot? Use main PIN"
        footer.setOnClickListener {
            type = LockType.PIN
            secret = Prefs.master(this, LockType.PIN)
            footer.visibility = View.GONE
            updateSubtitle()
            buildPanel()
        }

        buildPanel()

        fake.visibility = if (useFake) View.VISIBLE else View.GONE
        if (useFake) {
            findViewById<TextView>(R.id.fakeTitle).text = "$appLabel keeps stopping"
        }
    }

    private fun updateSubtitle() {
        subtitle.text = when (type) {
            LockType.PIN -> "Enter PIN"
            LockType.PATTERN -> "Draw pattern"
            LockType.PASSWORD -> "Enter password"
            LockType.BIOMETRIC -> "Use fingerprint / face, or enter PIN"
        }
    }

    private fun bioAllowed(): Boolean {
        if (!Prefs.biometricAvailable(this)) return false
        if (type == LockType.BIOMETRIC) return true
        return Prefs.biometricEnabled(this) && Prefs.bioEverywhere(this)
    }

    private fun buildPanel() {
        val panelType = if (type == LockType.BIOMETRIC) LockType.PIN else type
        panel?.hideKeyboard()
        panel = InputPanel(
            this, container, panelType,
            pinLength = Secret.length(secret).coerceAtLeast(1),
            bioAction = if (bioAllowed()) ({ showBiometric() }) else null,
            onSubmit = { check(it) }
        )
    }

    override fun onStart() {
        super.onStart()
        LockEngine.lockVisible = true
    }

    override fun onResume() {
        super.onResume()
        maybeAutoBio()
    }

    override fun onStop() {
        super.onStop()
        LockEngine.lockVisible = false
    }

    private fun maybeAutoBio() {
        if (type == LockType.BIOMETRIC && !bioShownOnce && fake.visibility != View.VISIBLE) {
            bioShownOnce = true
            container.post { showBiometric() }
        }
    }

    private fun check(input: String) {
        val now = SystemClock.elapsedRealtime()
        if (now < lockoutUntil) {
            error.text = "Too many tries. Wait ${(lockoutUntil - now) / 1000 + 1} s"
            panel?.showError()
            return
        }
        if (Secret.verify(input, secret)) success() else wrongAttempt()
    }

    private fun wrongAttempt() {
        wrong++
        panel?.showError()
        error.text = if (wrong == 1) "Wrong, try again" else "Wrong ($wrong tries)"

        if (Prefs.intruderEnabled(this) && !snapped && wrong >= Prefs.intruderAttempts(this)) {
            snapped = true
            camera.snap(if (mode == MODE_GUARD) LockEngine.GUARD else pkg)
        }
        if (wrong % 5 == 0) {
            lockoutUntil = SystemClock.elapsedRealtime() + 30_000
            error.text = "Too many tries. Wait 30 s"
        }
    }

    private fun showBiometric() {
        if (!Prefs.biometricAvailable(this) || isFinishing) return
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    success()
                }

                override fun onAuthenticationFailed() {
                    wrongAttempt()
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock $appLabel")
            .setSubtitle("Use fingerprint or face")
            .setNegativeButtonText("Use PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        try { prompt.authenticate(info) } catch (_: Exception) { }
    }

    private fun success() {
        when (mode) {
            MODE_APP -> LockEngine.onUnlocked(pkg)
            MODE_SELF -> LockEngine.selfUnlocked = true
            MODE_GUARD -> LockEngine.guardUnlocked = true
        }
        finishQuiet()
    }

    /** Back / Close app: go to the home screen. */
    private fun cancel() {
        panel?.hideKeyboard()
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { }
        finishQuiet()
    }

    private fun finishQuiet() {
        panel?.hideKeyboard()
        finish()
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        camera.release()
        super.onDestroy()
    }
}
