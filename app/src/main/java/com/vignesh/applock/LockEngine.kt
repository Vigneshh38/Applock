package com.vignesh.applock

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import com.vignesh.applock.data.Prefs
import com.vignesh.applock.lock.LockActivity

/**
 * The brain. Every time the phone shows a new app, [onForeground] is called.
 * Rule used: "lock every time it opens" — an unlocked app stays unlocked only
 * until you switch to any other app, go home, or turn the screen off.
 */
object LockEngine {
    const val GUARD = "__guard__"

    /** The one app that is unlocked right now (null = none). */
    @Volatile var unlockedPkg: String? = null
    /** The app on screen right now (best guess). */
    @Volatile var currentPkg: String? = null

    /** AppLock's own screens are unlocked. */
    @Volatile var selfUnlocked = false
    /** We sent the user to a system settings page on purpose; don't relock AppLock / guard until this time. */
    @Volatile var expectReturnUntil = 0L
    /** Uninstall/turn-off protection was unlocked; stays open until the user leaves Settings. */
    @Volatile var guardUnlocked = false

    @Volatile var lockVisible = false

    private var lastShowKey: String? = null
    private var lastShowAt = 0L

    private val ignored = setOf(
        "com.android.systemui",
        "android",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
    )

    private var imeCache: Set<String> = emptySet()
    private var imeCacheAt = 0L

    private fun isIme(ctx: Context, pkg: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - imeCacheAt > 30_000) {
            imeCache = try {
                val imm = ctx.getSystemService(InputMethodManager::class.java)
                imm.enabledInputMethodList.map { it.packageName }.toSet()
            } catch (e: Exception) { emptySet() }
            imeCacheAt = now
        }
        return pkg in imeCache
    }

    fun isGuardPkg(pkg: String) =
        pkg.contains("settings") || pkg.contains("packageinstaller")

    fun onForeground(ctx: Context, pkg: String) {
        if (pkg == ctx.packageName || pkg in ignored || isIme(ctx, pkg)) return

        // Leaving the unlocked app locks it again.
        if (pkg != unlockedPkg) unlockedPkg = null
        if (!isGuardPkg(pkg)) guardUnlocked = false
        currentPkg = pkg

        if (!Prefs.setupDone(ctx)) return
        Prefs.appConfig(ctx, pkg) ?: return
        if (unlockedPkg == pkg) return
        show(ctx, pkg, LockActivity.MODE_APP)
    }

    /** Called when Settings / installer shows a page that could remove or turn off AppLock. */
    fun onGuardHit(ctx: Context) {
        if (guardUnlocked || !Prefs.setupDone(ctx)) return
        if (SystemClock.elapsedRealtime() < expectReturnUntil) return
        show(ctx, GUARD, LockActivity.MODE_GUARD)
    }

    fun show(ctx: Context, pkg: String, mode: Int) {
        val now = SystemClock.elapsedRealtime()
        val key = "$mode/$pkg"
        if (key == lastShowKey && now - lastShowAt < 500 && lockVisible) return
        lastShowKey = key
        lastShowAt = now
        try {
            ctx.startActivity(LockActivity.intent(ctx, pkg, mode).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { }
    }

    fun onUnlocked(pkg: String) {
        unlockedPkg = pkg
        lastShowKey = null
    }

    /** Screen off = everything locks again. Put the lock on top now so nothing flashes when you come back. */
    fun onScreenOff(ctx: Context) {
        unlockedPkg = null
        guardUnlocked = false
        if (SystemClock.elapsedRealtime() > expectReturnUntil) selfUnlocked = false
        lastShowKey = null
        val cur = currentPkg ?: return
        if (Prefs.setupDone(ctx) && Prefs.appConfig(ctx, cur) != null) show(ctx, cur, LockActivity.MODE_APP)
    }

    /** Phone unlocked: double-check the app on screen is covered. */
    fun onUserPresent(ctx: Context) {
        val cur = currentPkg ?: return
        if (unlockedPkg == cur || lockVisible) return
        if (Prefs.setupDone(ctx) && Prefs.appConfig(ctx, cur) != null) {
            lastShowKey = null
            show(ctx, cur, LockActivity.MODE_APP)
        }
    }

    /** Call before opening a system settings page from inside AppLock. */
    fun expectReturn() {
        expectReturnUntil = SystemClock.elapsedRealtime() + 3 * 60_000
    }
}
