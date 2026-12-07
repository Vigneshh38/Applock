package com.vignesh.applock.service

import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import com.vignesh.applock.data.AppConfig
import com.vignesh.applock.data.Prefs

/** Starts protection after the phone restarts or AppLock is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        GuardService.start(context)
        NewAppChecker.check(context)
    }
}

/** Handles the "Lock it" button on the new-app notification. */
class NotificationActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_LOCK = "com.vignesh.applock.LOCK_NEW_APP"
        const val EXTRA_PKG = "pkg"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_LOCK) return
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: return
        if (Prefs.appConfig(context, pkg) == null) {
            Prefs.saveApp(context, AppConfig(pkg, Prefs.defaultType(context)))
        }
        NotificationManagerCompat.from(context).cancel(pkg.hashCode())
        val label = NewAppChecker.label(context, pkg)
        Toast.makeText(context, "$label is now locked", Toast.LENGTH_SHORT).show()
    }
}

/** Device admin: while active, Android will not let anyone uninstall AppLock. */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Turning this off removes AppLock's uninstall protection."

    override fun onDisabled(context: Context, intent: Intent) {
        Prefs.setUninstallProtect(context, false)
    }
}
