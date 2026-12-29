
package com.focusgate.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class FocusAccessibilityService : AccessibilityService() {

    private var lastBlockedPackage = ""
    private var lastLaunchTime = 0L

    private val urlRegex = Regex(
        """https?://[^\s<>"']+|www\.[^\s<>"']+""",
        RegexOption.IGNORE_CASE
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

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

        // 링크 클릭 이벤트 감지
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {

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

            // 클릭한 항목에서 URL 찾기
            val clickedUrl = findClickedUrl(event)

            if (clickedUrl != null) {
                // 새 링크 클릭마다 허용 시간 갱신
                val allowedMinutes = prefs.getInt(
                    "link_allowed_minutes",
                    5
                )

                val allowedUntil =
                    now + allowedMinutes * 60_000L

                prefs.edit()
                    .putLong(
                        "link_allowed_until_$openedPackage",
                        allowedUntil
                    )
                    .putString(
                        "link_allowed_package",
                        openedPackage
                    )
                    .putLong(
                        "link_allowed_until",
                        allowedUntil
                    )
                    .apply()
            }

            return
        }

        // 화면 변경 이벤트만 아래에서 처리
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }

        // 앱별 링크 임시 허용 시간 확인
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

        // 눈 모양 오버레이 실행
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

        // 중복 타이머 실행 방지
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
            val focusMinutes = prefs.getInt(
                "focus_minutes",
                25
            )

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

        // 기존 연결 앱으로 강제 이동하는 기능 제거
        // 원래 앱 화면을 유지함
    }

    // 클릭한 항목과 주변 노드에서 URL 찾기
    private fun findClickedUrl(
        event: AccessibilityEvent
    ): String? {

        // 이벤트 자체에 포함된 텍스트 확인
        for (text in event.text) {
            val match = urlRegex.find(text.toString())
            if (match != null) return match.value
        }

        val source = event.source ?: return null

        return try {
            findUrlInNode(source, 0, 0)
        } catch (e: Exception) {
            null
        }
    }

    // 접근성 노드의 텍스트와 자식 노드 확인
    private fun findUrlInNode(
        node: AccessibilityNodeInfo?,
        depth: Int,
        visited: Int
    ): String? {

        if (node == null || depth > 5 || visited > 80) {
            return null
        }

        val nodeText = node.text?.toString()
        val description = node.contentDescription?.toString()

        if (!nodeText.isNullOrBlank()) {
            val match = urlRegex.find(nodeText)
            if (match != null) return match.value
        }

        if (!description.isNullOrBlank()) {
            val match = urlRegex.find(description)
            if (match != null) return match.value
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue

            val result = findUrlInNode(
                child,
                depth + 1,
                visited + i + 1
            )

            if (result != null) return result
        }

        return null
    }

    override fun onInterrupt() {
    }
}
