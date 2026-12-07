package com.vignesh.applock.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.vignesh.applock.LockEngine
import com.vignesh.applock.R
import com.vignesh.applock.data.Prefs

/**
 * Main detector. Android tells this service the moment any app window opens,
 * so the lock appears instantly. It also watches Settings / the uninstaller for
 * pages that would remove or turn off AppLock.
 */
class LockAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var running = false
    }

    private val activityCache = HashMap<String, Boolean>()
    private var lastScan = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = true
        GuardService.start(this)
        NewAppChecker.check(this)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        e ?: return
        val pkg = e.packageName?.toString() ?: return
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val cls = e.className?.toString()
                if (isActivity(pkg, cls) || activeWindowPkg() == pkg) {
                    LockEngine.onForeground(this, pkg)
                }
                if (Prefs.uninstallProtect(this) && LockEngine.isGuardPkg(pkg)) scanGuard(true)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                if (Prefs.uninstallProtect(this) && LockEngine.isGuardPkg(pkg)) scanGuard(false)
            }
        }
    }

    /** True if this window is a real full screen of an app (not a popup or a floating bubble). */
    private fun isActivity(pkg: String, cls: String?): Boolean {
        if (cls.isNullOrEmpty()) return false
        val key = "$pkg/$cls"
        activityCache[key]?.let { return it }
        val result = try {
            packageManager.getActivityInfo(ComponentName(pkg, cls), 0)
            true
        } catch (e: Exception) {
            false
        }
        if (activityCache.size > 500) activityCache.clear()
        activityCache[key] = result
        return result
    }

    private fun activeWindowPkg(): String? = try {
        rootInActiveWindow?.packageName?.toString()
    } catch (e: Exception) {
        null
    }

    /** Look for "AppLock" + an uninstall / force stop / deactivate / turn-off word on the screen. */
    private fun scanGuard(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastScan < 300) return
        lastScan = now
        if (LockEngine.guardUnlocked || LockEngine.lockVisible) return

        val root = try { rootInActiveWindow } catch (e: Exception) { null } ?: return
        val rootPkg = root.packageName?.toString() ?: return
        if (!LockEngine.isGuardPkg(rootPkg)) return

        val texts = ArrayList<String>()
        collect(root, texts, 0)
        val label = getString(R.string.app_name).lowercase()
        val hasLabel = texts.any { it.contains(label) }
        if (!hasLabel) return
        val keywords = listOf(
            "uninstall", "force stop", "deactivate", "clear storage", "clear data",
            "use $label", "$label shortcut"
        )
        val hasKeyword = texts.any { t -> keywords.any { k -> t.contains(k) } }
        if (hasKeyword) LockEngine.onGuardHit(this)
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 25 || out.size > 400) return
        node.text?.let { out.add(it.toString().lowercase()) }
        node.contentDescription?.let { out.add(it.toString().lowercase()) }
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (e: Exception) { null }
            collect(child, out, depth + 1)
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }
}
