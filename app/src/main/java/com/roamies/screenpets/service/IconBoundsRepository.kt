package com.roamies.screenpets.service

import android.graphics.RectF

/**
 * In-memory, strictly on-device snapshot of visible launcher app-icon screen rectangles
 * plus privacy-safe timestamp pings (ZERO text, ZERO notification contents, ZERO app names!).
 */
object IconBoundsRepository {

    @Volatile
    var icons: List<RectF> = emptyList()
        private set

    @Volatile
    var isOnHomeScreen: Boolean = false
        private set

    @Volatile
    var isServiceConnected: Boolean = false

    @Volatile
    var lastNotificationAtMs: Long = 0L

    @Volatile
    var lastAppOpenedAtMs: Long = 0L

    @Volatile
    var scanNowCallback: (() -> Unit)? = null

    fun refreshNow() {
        try {
            scanNowCallback?.invoke()
        } catch (_: Exception) {
        }
    }

    fun updateIcons(newIcons: List<RectF>, onHome: Boolean) {
        icons = newIcons
        isOnHomeScreen = onHome
    }

    fun clear() {
        icons = emptyList()
        isOnHomeScreen = false
    }
}
