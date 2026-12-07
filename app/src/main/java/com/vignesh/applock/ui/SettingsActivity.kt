package com.vignesh.applock.ui

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.vignesh.applock.R
import com.vignesh.applock.data.LockType
import com.vignesh.applock.data.Prefs
import com.vignesh.applock.service.AdminReceiver
import com.vignesh.applock.service.Perms

class SettingsActivity : SecureActivity() {

    private lateinit var rows: Rows

    private val setCode = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { render() }
    private val cameraPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) Toast.makeText(this, "Camera is needed for intruder photos", Toast.LENGTH_LONG).show()
        render()
    }
    private val adminResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        Prefs.setUninstallProtect(this, Perms.admin(this))
        render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Settings"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        rows = Rows(this)
        setContentView(rows.scroll)
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onResume() {
        super.onResume()
        // Keep the switch honest if device admin was turned off in system settings.
        if (Prefs.uninstallProtect(this) && !Perms.admin(this)) Prefs.setUninstallProtect(this, false)
        render()
    }

    private fun render() {
        rows.clear()

        rows.header("YOUR LOCK CODES")
        rows.row("Main PIN", "Change the PIN (also your backup for every lock)") { create(LockType.PIN) }
        rows.row(
            "Pattern",
            if (Prefs.master(this, LockType.PATTERN) != null) "Set — tap to change" else "Not set — tap to create"
        ) { create(LockType.PATTERN) }
        rows.row(
            "Password",
            if (Prefs.master(this, LockType.PASSWORD) != null) "Set — tap to change" else "Not set — tap to create"
        ) { create(LockType.PASSWORD) }
        val bioOk = Prefs.biometricAvailable(this)
        rows.row(
            "Fingerprint / Face",
            if (bioOk) "Use the fingers/face saved in your phone" else "Add a fingerprint in phone Settings first",
            checked = Prefs.biometricEnabled(this) && bioOk,
            enabled = bioOk
        ) { Prefs.setBiometricEnabled(this, !Prefs.biometricEnabled(this)); render() }
        if (Prefs.biometricEnabled(this) && bioOk) {
            rows.row(
                "Fingerprint button on every lock",
                "Also show the fingerprint button on PIN, pattern and password locks",
                checked = Prefs.bioEverywhere(this)
            ) { Prefs.setBioEverywhere(this, !Prefs.bioEverywhere(this)); render() }
        }

        rows.header("DEFAULTS")
        rows.row("Lock to open AppLock", Prefs.masterType(this).label) {
            chooseType("Lock to open AppLock", Prefs.masterType(this)) { Prefs.setMasterType(this, it) }
        }
        rows.row("Lock type for newly locked apps", Prefs.defaultType(this).label) {
            chooseType("Default lock type", Prefs.defaultType(this)) { Prefs.setDefaultType(this, it) }
        }

        rows.header("INTRUDER SELFIE")
        rows.row(
            "Take a photo after wrong tries",
            if (Perms.camera(this)) "Front camera, silent. Photos stay on this phone."
            else "Needs camera permission — tap to allow",
            checked = Prefs.intruderEnabled(this) && Perms.camera(this)
        ) {
            if (!Perms.camera(this)) { Prefs.setIntruderEnabled(this, true); cameraPerm.launch(Manifest.permission.CAMERA) }
            else { Prefs.setIntruderEnabled(this, !Prefs.intruderEnabled(this)); render() }
        }
        rows.row("Wrong tries before photo", "${Prefs.intruderAttempts(this)}") {
            val opts = arrayOf(1, 2, 3, 5)
            MaterialAlertDialogBuilder(this)
                .setTitle("Take photo after")
                .setSingleChoiceItems(opts.map { "$it wrong ${if (it == 1) "try" else "tries"}" }.toTypedArray(),
                    opts.indexOf(Prefs.intruderAttempts(this))) { d, w ->
                    Prefs.setIntruderAttempts(this, opts[w]); d.dismiss(); render()
                }.show()
        }
        rows.row("See intruder photos") { startActivity(Intent(this, IntrudersActivity::class.java)) }

        rows.header("PROTECTION")
        rows.row(
            "Uninstall protection",
            "Nobody can uninstall, force stop or turn off AppLock without your lock",
            checked = Prefs.uninstallProtect(this) && Perms.admin(this)
        ) { toggleUninstall() }
        rows.row(
            "Ask to lock new apps",
            "Shows a notification when you install an app",
            checked = Prefs.newAppPrompt(this)
        ) { Prefs.setNewAppPrompt(this, !Prefs.newAppPrompt(this)); render() }
        rows.row("Permissions & battery", "Check everything AppLock needs") {
            startActivity(Intent(this, PermissionsActivity::class.java))
        }

        rows.header("ABOUT")
        val v = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "" }
        rows.note("${getString(R.string.app_name)} $v · Every app asks again each time it opens, and after the screen turns off.")
    }

    private fun create(t: LockType) {
        setCode.launch(
            Intent(this, CredentialSetupActivity::class.java)
                .putExtra(CredentialSetupActivity.EXTRA_TYPE, t.name)
                .putExtra(CredentialSetupActivity.EXTRA_MASTER, true)
                .putExtra(CredentialSetupActivity.EXTRA_TITLE, "New ${t.label.lowercase()}")
        )
    }

    private fun chooseType(title: String, current: LockType, onPick: (LockType) -> Unit) {
        val types = LockType.values()
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setSingleChoiceItems(types.map {
                it.label + if (Prefs.isReady(this, it)) "" else "  (not set)"
            }.toTypedArray(), types.indexOf(current)) { d, w ->
                val t = types[w]
                d.dismiss()
                if (!Prefs.isReady(this, t)) {
                    if (t == LockType.BIOMETRIC) {
                        if (Prefs.biometricAvailable(this)) { Prefs.setBiometricEnabled(this, true); onPick(t) }
                        else Toast.makeText(this, "Add a fingerprint in phone Settings first", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this, "Create your ${t.label.lowercase()} first", Toast.LENGTH_SHORT).show()
                        create(t)
                    }
                } else onPick(t)
                render()
            }.show()
    }

    private fun toggleUninstall() {
        val admin = ComponentName(this, AdminReceiver::class.java)
        if (Prefs.uninstallProtect(this) && Perms.admin(this)) {
            val dpm = getSystemService(DevicePolicyManager::class.java)
            try { dpm.removeActiveAdmin(admin) } catch (_: Exception) { }
            Prefs.setUninstallProtect(this, false)
            render()
            return
        }
        Prefs.setUninstallProtect(this, true)
        if (Perms.admin(this)) { render(); return }
        com.vignesh.applock.LockEngine.expectReturn()
        adminResult.launch(
            Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_desc))
        )
    }
}
