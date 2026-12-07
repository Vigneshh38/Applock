package com.vignesh.applock.service

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.vignesh.applock.App
import com.vignesh.applock.R
import com.vignesh.applock.ui.AppConfigActivity
import com.vignesh.applock.data.Prefs

/** Notices newly installed apps and asks "Lock it?". */
object NewAppChecker {

    fun launchablePkgs(ctx: Context): Set<String> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return ctx.packageManager.queryIntentActivities(i, 0)
            .map { it.activityInfo.packageName }
            .filter { it != ctx.packageName }
            .toSet()
    }

    /** Compare with the last saved list (catches installs that happened while AppLock was not running). */
    fun check(ctx: Context) {
        try {
            val now = launchablePkgs(ctx)
            val known = Prefs.knownPkgs(ctx)
            if (known.isNotEmpty()) {
                (now - known).forEach { notify(ctx, it) }
            }
            Prefs.setKnownPkgs(ctx, now)
        } catch (_: Exception) { }
    }

    fun onPackageAdded(ctx: Context, pkg: String, replacing: Boolean) {
        if (replacing || pkg == ctx.packageName) return
        val known = Prefs.knownPkgs(ctx)
        if (pkg in known) return
        Prefs.setKnownPkgs(ctx, known + pkg)
        val hasLauncher = ctx.packageManager.getLaunchIntentForPackage(pkg) != null
        if (hasLauncher) notify(ctx, pkg)
    }

    fun label(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
    } catch (e: Exception) {
        pkg
    }

    private fun notify(ctx: Context, pkg: String) {
        if (!Prefs.newAppPrompt(ctx) || !Prefs.setupDone(ctx)) return
        if (Prefs.appConfig(ctx, pkg) != null) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val name = label(ctx, pkg)
        val lockIntent = Intent(ctx, NotificationActionReceiver::class.java)
            .setAction(NotificationActionReceiver.ACTION_LOCK)
            .putExtra(NotificationActionReceiver.EXTRA_PKG, pkg)
        val lockPi = PendingIntent.getBroadcast(
            ctx, pkg.hashCode(), lockIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            ctx, pkg.hashCode(),
            Intent(ctx, AppConfigActivity::class.java).putExtra(AppConfigActivity.EXTRA_PKG, pkg),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, App.CH_ALERTS)
            .setSmallIcon(R.drawable.ic_lock)
            .setContentTitle("New app: $name")
            .setContentText("Do you want to lock $name?")
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, "Lock it", lockPi)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(pkg.hashCode(), n)
        } catch (_: SecurityException) { }
    }
}
