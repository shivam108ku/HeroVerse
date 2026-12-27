package com.roamies.screenpets.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlin.math.abs

/**
 * Privacy-safe, battery-light opt-in AccessibilityService that detects ONLY
 * visible home-screen app-icon bounding boxes so Hero Verse characters can crawl,
 * sit, sleep, leap between, and peek/hide BEHIND real app icons on ANY phone!
 *
 * Strictly reads ONLY screen Rect coordinates on launcher packages:
 *   - ZERO text/content reading
 *   - ZERO password/typing/notification access
 *   - ZERO network usage
 */
class IconBoundsAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var homePackages: Set<String> = emptySet()
    private var lastScanMs = 0L
    private var pendingScan = false

    private val scanRunnable = Runnable {
        pendingScan = false
        scanCurrentWindow()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        IconBoundsRepository.isServiceConnected = true
        IconBoundsRepository.scanNowCallback = { scanCurrentWindow() }
        refreshHomePackages()
        scheduleScan(120L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return

        // Ignore our own overlay window & transient system UI / OS chrome (never wipe cached icon bounds!)
        if (pkg == packageName || pkg in IGNORED_TRANSIENT_PKGS ||
            pkg.startsWith("com.android.systemui") || pkg.startsWith("com.oplus.notification")
        ) return

        if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            // Only record a timestamp ping for Spider-Sense reaction — ZERO text read!
            IconBoundsRepository.lastNotificationAtMs = System.currentTimeMillis()
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (homePackages.isEmpty()) refreshHomePackages()
            if (isLauncherPackage(pkg)) {
                scheduleScan(120L)
            } else {
                // Only clear icon bounds when a REAL non-launcher app window is focused (never on toasts/popups!)
                val rootPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Exception) { null }
                if (rootPkg != null && rootPkg != packageName && !isLauncherPackage(rootPkg) &&
                    rootPkg !in IGNORED_TRANSIENT_PKGS
                ) {
                    IconBoundsRepository.clear()
                    IconBoundsRepository.lastAppOpenedAtMs = System.currentTimeMillis()
                }
            }
        } else if (isLauncherPackage(pkg) &&
            (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED)
        ) {
            val now = System.currentTimeMillis()
            if (now - lastScanMs > 320L) {
                scheduleScan(100L)
            }
        }
    }

    override fun onInterrupt() {
        IconBoundsRepository.clear()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        IconBoundsRepository.scanNowCallback = null
        IconBoundsRepository.isServiceConnected = false
        IconBoundsRepository.clear()
        super.onDestroy()
    }

    private fun refreshHomePackages() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val pkgs = mutableSetOf<String>()
        try {
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).forEach { ri ->
                ri.activityInfo?.packageName?.let { pkgs.add(it) }
            }
        } catch (_: Exception) {
        }
        try {
            packageManager.queryIntentActivities(intent, 0).forEach { ri ->
                ri.activityInfo?.packageName?.let { pkgs.add(it) }
            }
        } catch (_: Exception) {
        }
        homePackages = pkgs
    }

    private fun isLauncherPackage(pkg: String): Boolean {
        if (pkg in homePackages) return true
        val lower = pkg.lowercase()
        return LAUNCHER_HINTS.any { lower.contains(it) }
    }

    private fun scheduleScan(delayMs: Long) {
        if (pendingScan) return
        pendingScan = true
        handler.postDelayed(scanRunnable, delayMs)
    }

    private fun resolveLauncherRoot(): AccessibilityNodeInfo? {
        val direct = try { rootInActiveWindow } catch (_: Exception) { null }
        val directPkg = direct?.packageName?.toString()
        if (direct != null && directPkg != null && directPkg != packageName && isLauncherPackage(directPkg)) {
            return direct
        }
        // Fallback: inspect interactive windows list so our overlay window never hides the launcher!
        val wins = try { windows } catch (_: Exception) { null } ?: return direct
        for (w in wins) {
            if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                val r = try { w.root } catch (_: Exception) { null } ?: continue
                val rp = r.packageName?.toString() ?: continue
                if (rp != packageName && isLauncherPackage(rp)) return r
            }
        }
        return direct
    }

    private fun scanCurrentWindow() {
        lastScanMs = System.currentTimeMillis()
        val root = resolveLauncherRoot() ?: return
        val rootPkg = root.packageName?.toString()
        if (rootPkg == null || rootPkg == packageName || !isLauncherPackage(rootPkg)) {
            if (rootPkg != null && rootPkg != packageName && rootPkg !in IGNORED_TRANSIENT_PKGS &&
                !rootPkg.startsWith("com.android.systemui")
            ) {
                IconBoundsRepository.clear()
            }
            return
        }

        val dm = resources.displayMetrics
        val minIcon = dm.density * 36f
        val maxIcon = dm.density * 140f
        val screenW = dm.widthPixels.toFloat()
        val screenH = dm.heightPixels.toFloat()

        val found = mutableListOf<RectF>()
        val temp = Rect()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 20 || found.size >= 45) return
            if (node.isVisibleToUser && (node.isClickable || node.isLongClickable)) {
                node.getBoundsInScreen(temp)
                val w = temp.width().toFloat()
                val h = temp.height().toFloat()
                val aspect = if (h > 0f) w / h else 0f
                val insideScreen = temp.left >= -6 && temp.top >= (screenH * 0.04f) &&
                    temp.right <= screenW + 6 && temp.bottom <= screenH - (dm.density * 10f)
                if (insideScreen && w in minIcon..maxIcon && h in minIcon..(maxIcon * 1.38f) && aspect in 0.50f..1.50f) {
                    val candidate = RectF(temp.left.toFloat(), temp.top.toFloat(), temp.right.toFloat(), temp.bottom.toFloat())
                    val overlaps = found.any { existing ->
                        abs(existing.centerX() - candidate.centerX()) < dm.density * 22f &&
                            abs(existing.centerY() - candidate.centerY()) < dm.density * 22f
                    }
                    if (!overlaps) {
                        found.add(candidate)
                        return
                    }
                }
            }
            val count = node.childCount
            for (i in 0 until count) {
                val child = try { node.getChild(i) } catch (_: Exception) { null }
                walk(child, depth + 1)
            }
        }

        try {
            walk(root, 0)
        } catch (_: Exception) {
        }

        IconBoundsRepository.updateIcons(found, onHome = found.isNotEmpty())
    }

    companion object {
        private val IGNORED_TRANSIENT_PKGS = setOf(
            "android",
            "com.android.systemui",
            "com.google.android.inputmethod.latin",
            "com.oplus.gesture",
            "com.oplus.safecenter",
            "com.coloros.floatassistant"
        )

        private val LAUNCHER_HINTS = listOf(
            "launcher", "miui.home", "trebuchet", "quickstep", "nexuslauncher",
            "sec.android.app.launcher", "oppo.launcher", "oplus.launcher",
            "coloros", "realme", "bbk.launcher", "vivo", "huawei.android.launcher",
            "hihonor", "nova", "lawnchair", "smartlauncher", "niagara"
        )
    }
}
