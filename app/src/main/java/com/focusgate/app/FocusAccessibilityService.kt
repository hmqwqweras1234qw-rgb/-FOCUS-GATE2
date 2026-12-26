
package com.focusgate.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

class FocusAccessibilityService : AccessibilityService() {

    private var lastBlockedPackage = ""
    private var lastLaunchTime = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }

        val openedPackage = event.packageName?.toString() ?: return

        if (openedPackage == packageName) return

        val prefs = getSharedPreferences("FOCUS_GATE", MODE_PRIVATE)

        // 휴식 중에는 제한 기능을 항상 해제
        val restActive = prefs.getBoolean("rest_active", false)
        if (restActive) return

        val selectedApps = prefs.getStringSet(
            "selected_apps",
            emptySet()
        ) ?: emptySet()

        if (!selectedApps.contains(openedPackage)) return

        val autoLinkMode = prefs.getString(
            "auto_link_mode",
            "always"
        ) ?: "always"

        val shouldActivate = when (autoLinkMode) {
            "always" -> true
            "focus" -> true
            else -> false
        }

        if (!shouldActivate) return

        val linkedApps = prefs.getStringSet(
            "linked_$openedPackage",
            emptySet()
        ) ?: emptySet()

        val targetPackage = linkedApps.firstOrNull() ?: return

        val now = System.currentTimeMillis()

        if (lastBlockedPackage == openedPackage &&
            now - lastLaunchTime < 2000L
        ) {
            return
        }

        val launchIntent = packageManager
            .getLaunchIntentForPackage(targetPackage)
            ?: return

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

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
