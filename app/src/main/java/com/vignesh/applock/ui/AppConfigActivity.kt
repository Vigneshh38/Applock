package com.vignesh.applock.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.vignesh.applock.data.AppConfig
import com.vignesh.applock.data.LockType
import com.vignesh.applock.data.Prefs
import com.vignesh.applock.lock.LockActivity
import com.vignesh.applock.service.GuardService

/** Lock settings for ONE app: lock type, its own code, fake crash, test. */
class AppConfigActivity : SecureActivity() {

    companion object {
        const val EXTRA_PKG = "pkg"
    }

    private lateinit var pkg: String
    private lateinit var label: String
    private lateinit var rows: Rows
    private var pendingType: LockType? = null

    /** Result of creating a main code for a type that wasn't set yet. */
    private val setMaster = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val t = pendingType
        pendingType = null
        if (r.resultCode == RESULT_OK && t != null) save(cfg().copy(type = t, custom = null))
        render()
    }

    /** Result of creating a code only for this app. */
    private val setCustom = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val secret = r.data?.getStringExtra(CredentialSetupActivity.RESULT_SECRET)
        if (r.resultCode == RESULT_OK && secret != null) save(cfg().copy(custom = secret))
        render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra(EXTRA_PKG) ?: run { finish(); return }
        label = try {
            packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString()
        } catch (e: Exception) { pkg }
        title = label
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        rows = Rows(this)
        setContentView(rows.scroll)
        // Opening this screen locks the app (if it wasn't already).
        if (Prefs.appConfig(this, pkg) == null) save(AppConfig(pkg, Prefs.defaultType(this)))
        render()
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onResume() {
        super.onResume()
        if (::rows.isInitialized) render()
    }

    private fun cfg(): AppConfig = Prefs.appConfig(this, pkg) ?: AppConfig(pkg, Prefs.defaultType(this))

    private fun save(c: AppConfig) {
        Prefs.saveApp(this, c)
        GuardService.start(this)
    }

    private fun render() {
        val c = cfg()
        rows.clear()
        rows.header("HOW TO UNLOCK $label".uppercase())
        LockType.values().forEach { t ->
            val ready = Prefs.isReady(this, t)
            val summary = when {
                t == LockType.BIOMETRIC && !Prefs.biometricAvailable(this) -> "No fingerprint/face set up in phone settings"
                !ready && t == LockType.BIOMETRIC -> "Tap to turn on"
                !ready -> "Not set yet — tap to create it"
                else -> null
            }
            rows.row(
                (if (c.type == t) "◉  " else "○  ") + t.label,
                summary,
                enabled = !(t == LockType.BIOMETRIC && !Prefs.biometricAvailable(this))
            ) { pickType(t) }
        }

        if (c.type != LockType.BIOMETRIC) {
            rows.header("OWN CODE")
            rows.row(
                "Use a different ${c.type.label.lowercase()} for this app",
                if (c.custom != null) "On — only this app uses it. Tap to turn off."
                else "Off — uses your main ${c.type.label.lowercase()}",
                checked = c.custom != null
            ) {
                if (c.custom != null) { save(c.copy(custom = null)); render() }
                else setCustom.launch(setupIntent(c.type, master = false))
            }
            if (c.custom != null) {
                rows.row("Change this app's ${c.type.label.lowercase()}") {
                    setCustom.launch(setupIntent(c.type, master = false))
                }
            }
        }

        rows.header("DISGUISE")
        rows.row(
            "Fake crash screen",
            "Shows \"$label keeps stopping\". Long-press that box to reach the real lock.",
            checked = c.fakeCrash
        ) { save(c.copy(fakeCrash = !c.fakeCrash)); render() }

        rows.header("OTHER")
        rows.row("Test the lock", "See exactly what others will see") {
            startActivity(LockActivity.intent(this, pkg, LockActivity.MODE_APP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        rows.row("Remove lock", "$label will open without a lock") {
            MaterialAlertDialogBuilder(this)
                .setTitle("Remove lock from $label?")
                .setPositiveButton("Remove") { _, _ ->
                    Prefs.removeApp(this, pkg); GuardService.start(this); finish()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun pickType(t: LockType) {
        val c = cfg()
        if (c.type == t) return
        if (Prefs.isReady(this, t)) {
            save(c.copy(type = t, custom = null)); render(); return
        }
        if (t == LockType.BIOMETRIC) {
            Prefs.setBiometricEnabled(this, true)
            save(c.copy(type = t, custom = null)); render(); return
        }
        pendingType = t
        setMaster.launch(setupIntent(t, master = true))
    }

    private fun setupIntent(t: LockType, master: Boolean) =
        Intent(this, CredentialSetupActivity::class.java)
            .putExtra(CredentialSetupActivity.EXTRA_TYPE, t.name)
            .putExtra(CredentialSetupActivity.EXTRA_MASTER, master)
            .putExtra(
                CredentialSetupActivity.EXTRA_TITLE,
                if (master) "Create your main ${t.label.lowercase()}" else "${t.label} only for $label"
            )
}
