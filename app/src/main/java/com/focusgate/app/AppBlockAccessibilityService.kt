
package com.focusgate.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.content.Intent
import android.os.SystemClock

class AppBlockAccessibilityService : AccessibilityService() {

    private var lastLaunchTime = 0L
    private var lastBlockedPackage = ""

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null ||
            event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) return

        val openedPackage = event.packageName?.toString() ?: return

        if (openedPackage == packageName) return

        val prefs = getSharedPreferences("focus_gate", MODE_PRIVATE)

        val autoMode = prefs.getString("auto_link_mode", "off") ?: "off"

        if (autoMode == "off") return

        if (autoMode == "focus") {
            val timerRunning = prefs.getBoolean("timer_running", false)
            val timerType = prefs.getString("timer_type", "focus")

            if (!timerRunning || timerType != "focus") return
        }

        val selectedApps = prefs.getStringSet("selected_apps", emptySet())
            ?: emptySet()

        if (openedPackage !in selectedApps) return

        val now = SystemClock.elapsedRealtime()

        if (openedPackage == lastBlockedPackage &&
            now - lastLaunchTime < 2500
        ) return

        val linkedApps = prefs.getStringSet(
            "linked_$openedPackage",
            emptySet()
        ) ?: emptySet()

        val targetPackage = linkedApps.firstOrNull() ?: return

        val launchIntent = packageManager
            .getLaunchIntentForPackage(targetPackage) ?: return

        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP
        )

        lastBlockedPackage = openedPackage
        lastLaunchTime = now

        try {
            startActivity(launchIntent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onInterrupt() {
    }
}
