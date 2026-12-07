package com.vignesh.applock

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.vignesh.applock.lock.LockActivity
import com.vignesh.applock.service.NewAppChecker

class App : Application() {

    private var startedScreens = 0

    override fun onCreate() {
        super.onCreate()
        createChannels()

        // Lock AppLock itself again when you leave it.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) {
                if (a !is LockActivity) startedScreens++
            }

            override fun onActivityStopped(a: Activity) {
                if (a is LockActivity) return
                startedScreens--
                if (startedScreens <= 0) {
                    startedScreens = 0
                    if (!a.isChangingConfigurations && SystemClock.elapsedRealtime() > LockEngine.expectReturnUntil) {
                        LockEngine.selfUnlocked = false
                    }
                }
            }

            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })

        // Screen on/off: relock everything.
        val screen = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    Intent.ACTION_SCREEN_OFF -> LockEngine.onScreenOff(c)
                    Intent.ACTION_USER_PRESENT -> LockEngine.onUserPresent(c)
                }
            }
        }
        val sf = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screen, sf, ContextCompat.RECEIVER_EXPORTED)

        // New app installed: ask to lock it.
        val pkgAdded = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val pkg = i.data?.schemeSpecificPart ?: return
                val replacing = i.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                NewAppChecker.onPackageAdded(c, pkg, replacing)
            }
        }
        val pf = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        ContextCompat.registerReceiver(this, pkgAdded, pf, ContextCompat.RECEIVER_EXPORTED)
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_GUARD, "Protection running", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Keeps AppLock running so locks always work"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERTS, "Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Intruder photos and new app prompts"
            }
        )
    }

    companion object {
        const val CH_GUARD = "guard"
        const val CH_ALERTS = "alerts"
    }
}
