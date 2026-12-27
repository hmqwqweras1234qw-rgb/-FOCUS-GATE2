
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

        // FOCUS GATE 자체가 열린 경우 무시
        if (openedPackage == packageName) return

        val prefs = getSharedPreferences("FOCUS_GATE", MODE_PRIVATE)

        // 일반 휴식 중에는 자동 연결하지 않음
        if (prefs.getBoolean("rest_active", false)) return

        // 긴 휴식 중인지 확인
        val longRestActive = prefs.getBoolean("long_rest_active", false)
        val longRestEndTime = prefs.getLong("long_rest_end_time", 0L)
        val now = System.currentTimeMillis()

        if (longRestActive) {
            if (now < longRestEndTime) {
                // 긴 휴식 시간이 남아 있으면 제한 앱 자유 사용
                return
            } else {
                // 긴 휴식 시간이 끝났으면 상태 초기화
                prefs.edit()
                    .putBoolean("long_rest_active", false)
                    .putLong("long_rest_end_time", 0L)
                    .apply()
            }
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
            "off" -> false
            else -> false
        }

        if (!shouldActivate) return

        // 제한할 앱 목록 확인
        val selectedApps = prefs.getStringSet(
            "selected_apps",
            emptySet()
        ) ?: emptySet()

        if (!selectedApps.contains(openedPackage)) return

        // 해당 앱에 연결된 앱 확인
        val linkedApps = prefs.getStringSet(
            "linked_$openedPackage",
            emptySet()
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

        // 집중 타이머 시작 상태 저장
        prefs.edit()
            .putBoolean("timer_running", true)
            .putBoolean("is_focus", true)
            .putBoolean("is_rest", false)
            .putBoolean("rest_active", false)
            .apply()

        // FOCUS GATE를 열어 타이머 시작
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
