package com.roamies.screenpets.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import com.roamies.screenpets.data.PetPreferences

/**
 * Automatically resumes floating pets after reboot when the user opted in.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") return

        val prefs = PetPreferences(context)
        val settings = prefs.loadSettings()
        val canOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
        if (settings.startOnBoot && prefs.isServiceEnabled && canOverlay) {
            PetOverlayService.start(context)
        }
    }
}
