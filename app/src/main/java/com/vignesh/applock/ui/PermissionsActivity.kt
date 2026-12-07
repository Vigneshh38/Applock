package com.vignesh.applock.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import com.vignesh.applock.service.GuardService
import com.vignesh.applock.service.Perms

/** One screen with every permission, its status, and a button to fix it. */
class PermissionsActivity : SecureActivity() {

    companion object {
        const val EXTRA_FIRST = "first"
    }

    private lateinit var rows: Rows
    private val askPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Permissions & battery"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        rows = Rows(this)
        setContentView(rows.scroll)
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onResume() {
        super.onResume()
        GuardService.start(this)
        render()
    }

    private fun mark(ok: Boolean) = if (ok) "✅ " else "❌ "

    private fun appDetails() =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

    @SuppressLint("BatteryLife")
    private fun render() {
        rows.clear()
        if (intent.getBooleanExtra(EXTRA_FIRST, false)) {
            rows.note("Almost done! Turn on the items below. Step 1 is the most important. Then come back and switch on the apps you want to lock.")
        }

        rows.header("STEP 1 — REQUIRED")
        rows.note(
            "On Android 13+ a downloaded APK may show \"Restricted setting\" when you turn on Accessibility. " +
                "Fix: tap \"Open App info\" below → tap ⋮ (top right) → \"Allow restricted settings\" → then turn on Accessibility."
        )
        rows.row("Open App info (allow restricted settings)", "Only needed if Accessibility is greyed out") {
            openSystem(appDetails())
        }
        val acc = Perms.accessibility(this)
        rows.row(
            mark(acc) + "Accessibility",
            "Settings → Accessibility → Installed apps → AppLock → On. Shows the lock the instant an app opens."
        ) { openSystem(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

        rows.header("STEP 2 — MAKE IT NEVER FAIL")
        val bat = Perms.battery(this)
        rows.row(
            mark(bat) + "No battery limits",
            "Stops OnePlus from closing AppLock in the background"
        ) {
            openSystem(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
        val ov = Perms.overlay(this)
        rows.row(
            mark(ov) + "Display over other apps",
            "Lets the lock appear on top even from the backup checker"
        ) {
            openSystem(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        val usage = Perms.usageAccess(this)
        rows.row(
            mark(usage) + "Usage access",
            "Backup way to detect apps if Accessibility is ever turned off"
        ) { openSystem(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }

        if (Build.VERSION.SDK_INT >= 33) {
            val n = Perms.notifications(this)
            rows.row(mark(n) + "Notifications", "For intruder alerts and \"lock new app?\" prompts") {
                if (!n) askPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        val cam = Perms.camera(this)
        rows.row(mark(cam) + "Camera", "For intruder selfies") {
            if (!cam) askPerm.launch(Manifest.permission.CAMERA)
        }
        val admin = Perms.admin(this)
        rows.row(mark(admin) + "Uninstall protection", "Turn on in Settings → Protection") {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        rows.header("ONEPLUS TIPS (DO ONCE)")
        rows.note("1. Open Recents, long-press the AppLock card (or tap ⋮) and choose \"Lock\" so it is never cleared.")
        rows.note("2. Settings → Apps → AppLock → Battery → set \"Allow background activity\" / \"Unrestricted\" and allow Auto-launch if shown.")
        rows.row("Open AppLock battery settings") { openSystem(appDetails()) }
    }
}
