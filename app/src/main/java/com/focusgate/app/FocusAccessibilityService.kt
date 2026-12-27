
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
        val now = System.currentTimeMillis()

        // 일반 휴식 중에는 제한하지 않음
        if (prefs.getBoolean("rest_active", false)) return

        // 긴 휴식 확인
        if (prefs.getBoolean("long_rest_active", false)) {
            val endTime = prefs.getLong("long_rest_end_time", 0L)

            if (now < endTime) return

            prefs.edit()
                .putBoolean("long_rest_active", false)
                .putLong("long_rest_end_time", 0L)
                .apply()
        }

        // 링크를 통해 임시 허용된 앱 확인
        val allowedPackage = prefs.getString(
            "link_allowed_package", ""
        ) ?: ""

        val allowedUntil = prefs.getLong(
            "link_allowed_until", 0L
        )

        if (allowedPackage == openedPackage && now < allowedUntil) {
            return
        }

        // 임시 허용 시간 만료
        if (allowedPackage.isNotEmpty() && now >= allowedUntil) {
            prefs.edit()
                .remove("link_allowed_package")
                .putLong("link_allowed_until", 0L)
                .apply()
        }

        // 자동 연결 설정
        val autoLinkMode = prefs.getString(
            "auto_link_mode", "always"
        ) ?: "always"

        val isFocus = prefs.getBoolean("is_focus", true)

        val shouldActivate = when (autoLinkMode) {
            "always" -> true
            "focus" -> isFocus
            else -> false
        }

        if (!shouldActivate) return

        // 제한 앱 확인
        val selectedApps = prefs.getStringSet(
            "selected_apps", emptySet()
        ) ?: emptySet()

        if (!selectedApps.contains(openedPackage)) return

        // 연결 앱 확인
        val linkedApps = prefs.getStringSet(
            "linked_$openedPackage", emptySet()
        ) ?: emptySet()

        val targetPackage = linkedApps.firstOrNull() ?: return

        // 중복 실행 방지
        if (
            lastBlockedPackage == openedPackage &&
            now - lastLaunchTime < 2000L
        ) {
            return
        }

        lastBlockedPackage = openedPackage
        lastLaunchTime = now

        prefs.edit()
            .putBoolean("timer_running", true)
            .putBoolean("is_focus", true)
            .putBoolean("is_rest", false)
            .putBoolean("rest_active", false)
            .apply()

        val launchIntent = Intent(
            this,
            MainActivity::class.java
        ).apply {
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
