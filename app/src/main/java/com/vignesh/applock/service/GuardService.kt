package com.vignesh.applock.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.vignesh.applock.App
import com.vignesh.applock.LockEngine
import com.vignesh.applock.R
import com.vignesh.applock.data.Prefs
import com.vignesh.applock.ui.MainActivity

/**
 * Backup detector + keep-alive.
 * 1) Its small notification stops OnePlus/OxygenOS from killing AppLock.
 * 2) If the Accessibility service is ever off, it checks the open app every 0.3 s
 *    using Usage Access, so locks still work.
 */
class GuardService : Service() {

    companion object {
        private const val NOTIF_ID = 1001

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, GuardService::class.java))
            } catch (_: Exception) { }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastPkg: String? = null

    private val poll = object : Runnable {
        override fun run() {
            var delay = 2000L
            try {
                if (!LockAccessibilityService.running && Perms.usageAccess(this@GuardService)) {
                    val pm = getSystemService(PowerManager::class.java)
                    if (pm.isInteractive) {
                        delay = 300L
                        val pkg = foregroundPkg()
                        if (pkg != null && pkg != lastPkg) {
                            lastPkg = pkg
                            LockEngine.onForeground(this@GuardService, pkg)
                        }
                    }
                }
            } catch (_: Exception) { }
            handler.postDelayed(this, delay)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
        } catch (_: Exception) {
            stopSelf()
            return
        }
        handler.post(poll)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            getSystemService(android.app.NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
        } catch (_: Exception) { }
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val count = Prefs.apps(this).size
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, App.CH_GUARD)
            .setSmallIcon(R.drawable.ic_lock)
            .setContentTitle("AppLock is on")
            .setContentText("Protecting $count app${if (count == 1) "" else "s"}")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pi)
            .build()
    }

    private fun foregroundPkg(): String? {
        val usm = getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(now - 10_000, now)
        val e = UsageEvents.Event()
        var last: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            // 1 = ACTIVITY_RESUMED (MOVE_TO_FOREGROUND on older Android)
            if (e.eventType == 1) last = e.packageName
        }
        return last
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
