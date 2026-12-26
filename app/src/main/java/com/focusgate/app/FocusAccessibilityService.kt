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

        if (prefs.getBoolean("rest_active", false)) return

        val selectedApps = prefs.getStringSet(
            "selected_apps",
            emptySet()
        ) ?: emptySet()

        if (!selectedApps.contains(openedPackage)) return

        val autoLinkMode = prefs.getString(
            "auto_link_mode",
            "always"
        ) ?: "always"

        val isFocus = prefs.getBoolean("is_focus", true)

        val shouldActivate = when (autoLinkMode) {
            "always" -> true
            "focus" -> isFocus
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

        lastBlockedPackage = openedPackage
        lastLaunchTime = now

        // 집중 타이머 시작 상태 저장
        prefs.edit()
            .putBoolean("timer_running", true)
            .putBoolean("is_focus", true)
            .putBoolean("is_rest", false)
            .apply()

        // FOCUS GATE를 먼저 열어 타이머를 시작하도록 전달
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK
            )
            putExtra("launch_target", targetPackage)
        }

        try {
            startActivity(launchIntent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onInterrupt() {
    }
}
