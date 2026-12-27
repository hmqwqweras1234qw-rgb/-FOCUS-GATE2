
package com.focusgate.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.provider.Settings

class FocusAccessibilityService : AccessibilityService() {

    private var lastBlockedPackage = ""
    private var lastLaunchTime = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val openedPackage = event.packageName?.toString() ?: return
        if (openedPackage == packageName) return

        val prefs = getSharedPreferences("FOCUS_GATE", MODE_PRIVATE)
        val now = System.currentTimeMillis()

        // 긴 휴식 중에는 제한하지 않음
        if (prefs.getBoolean("long_rest_active", false)) {
            val endTime = prefs.getLong("long_rest_end_time", 0L)

            if (now < endTime) return

            prefs.edit()
                .putBoolean("long_rest_active", false)
                .putLong("long_rest_end_time", 0L)
                .apply()
        }

        // 앱별 링크 허용 시간 확인
        val appAllowedUntil = prefs.getLong(
            "link_allowed_until_$openedPackage",
            0L
        )

        val legacyAllowedPackage = prefs.getString(
            "link_allowed_package",
            ""
        ) ?: ""

        val legacyAllowedUntil = prefs.getLong(
            "link_allowed_until",
            0L
        )

        val isTemporarilyAllowed =
            now < appAllowedUntil ||
            (
                legacyAllowedPackage == openedPackage &&
                now < legacyAllowedUntil
            )

        if (isTemporarilyAllowed) return

        // 만료된 허용 정보 정리
        if (appAllowedUntil > 0L && now >= appAllowedUntil) {
            prefs.edit()
                .remove("link_allowed_until_$openedPackage")
                .apply()
        }

        if (
            legacyAllowedPackage == openedPackage &&
            legacyAllowedUntil > 0L &&
            now >= legacyAllowedUntil
        ) {
            prefs.edit()
                .remove("link_allowed_package")
                .putLong("link_allowed_until", 0L)
                .apply()
        }

        // 자동 연결 설정 확인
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

        // 제한 앱 확인
        val selectedApps = prefs.getStringSet(
            "selected_apps",
            emptySet()
        ) ?: emptySet()

        if (!selectedApps.contains(openedPackage)) return

        // I SPY 눈 모양 자동 실행
        // 사용자가 눈 표시를 삭제했다면 다시 표시하지 않음
        val overlayHidden = prefs.getBoolean(
            "overlay_eye_hidden",
            false
        )

        if (!overlayHidden && Settings.canDrawOverlays(this)) {
            try {
                val overlayIntent = Intent(
                    this,
                    SpyOverlayService::class.java
                )

                startService(overlayIntent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // 연결 앱 확인
        val targetPackage = prefs.getString(
            "linked_$openedPackage",
            null
        ) ?: return

        if (targetPackage.isBlank()) return

        // 중복 실행 방지
        if (
            lastBlockedPackage == openedPackage &&
            now - lastLaunchTime < 2000L
        ) {
            return
        }

        lastBlockedPackage = openedPackage
        lastLaunchTime = now

        // 타이머 상태 저장
        val wasTimerRunning = prefs.getBoolean(
            "timer_running",
            false
        )

        val editor = prefs.edit()
            .putBoolean("timer_running", true)
            .putBoolean("is_focus", true)
            .putBoolean("rest_active", false)

        if (!wasTimerRunning) {
            val focusMinutes = prefs.getInt("focus_minutes", 25)
            val remaining = prefs.getLong(
                "remaining_time",
                focusMinutes * 60_000L
            )

            val timeToUse = if (remaining > 0L) {
                remaining
            } else {
                focusMinutes * 60_000L
            }

            editor
                .putLong("remaining_time", timeToUse)
                .putLong("timer_end_time", now + timeToUse)
        }

        editor.apply()

        // 연결 앱 실행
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
