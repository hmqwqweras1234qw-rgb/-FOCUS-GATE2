
package com.focusgate.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class FocusAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    private var currentPackage = ""
    private var pendingPackage = ""
    private var lastRedirectedToPackage = ""

    private val entryDelay = 5_000L
    private val linkDetectionWindow = 15_000L

    private val kakaoPackage = "com.kakao.talk"

    private val urlRegex = Regex(
        """https?://[^\s<>"']+|www\.[^\s<>"']+""",
        RegexOption.IGNORE_CASE
    )

    private val showBlockRunnable = Runnable {
        if (
            pendingPackage.isNotBlank() &&
            currentPackage == pendingPackage
        ) {
            showBlockScreen(pendingPackage)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val openedPackage = event.packageName?.toString() ?: return

        if (openedPackage == packageName) return

        val prefs = getSharedPreferences(
            "FOCUS_GATE",
            MODE_PRIVATE
        )

        val now = System.currentTimeMillis()

        // 카카오톡에서 클릭한 경우 링크 진입 대기 기록
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {

            if (openedPackage == kakaoPackage) {
                rememberKakaoClick(event, now, prefs)
            }

            return
        }

        if (
            event.eventType !=
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) return

        // 연결 앱으로 이동한 직후에는 다시 제한하지 않음
        if (openedPackage == lastRedirectedToPackage) {
            currentPackage = openedPackage
            handler.removeCallbacks(showBlockRunnable)
            hideBlockScreen()
            return
        }

        if (openedPackage != currentPackage) {
            lastRedirectedToPackage = ""
        }

        // 긴 휴식 확인
        if (prefs.getBoolean("long_rest_active", false)) {
            val endTime = prefs.getLong(
                "long_rest_end_time",
                0L
            )

            if (now < endTime) {
                currentPackage = openedPackage
                handler.removeCallbacks(showBlockRunnable)
                hideBlockScreen()
                return
            }

            prefs.edit()
                .putBoolean("long_rest_active", false)
                .putLong("long_rest_end_time", 0L)
                .apply()
        }

        val selectedApps = prefs.getStringSet(
            "selected_apps",
            emptySet()
        ) ?: emptySet()

        // 제한 앱이 아니면 링크 세션 종료
        if (!selectedApps.contains(openedPackage)) {
            if (currentPackage != openedPackage) {
                clearLinkSession(prefs)
            }

            currentPackage = openedPackage
            handler.removeCallbacks(showBlockRunnable)
            hideBlockScreen()
            return
        }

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

        if (!shouldActivate) {
            currentPackage = openedPackage
            clearLinkSession(prefs)
            handler.removeCallbacks(showBlockRunnable)
            hideBlockScreen()
            return
        }

        currentPackage = openedPackage

        startFocusTimer(prefs, now)

        // 카카오톡 클릭 직후 진입한 앱이면 임시 허용
        if (consumeLinkEntry(openedPackage, now, prefs)) {
            handler.removeCallbacks(showBlockRunnable)
            hideBlockScreen()
            return
        }

        // 이미 허용된 링크 세션인지 확인
        val sessionPackage = prefs.getString(
            "link_session_package",
            ""
        ) ?: ""

        val sessionUntil = prefs.getLong(
            "link_session_until",
            0L
        )

        if (
            sessionPackage == openedPackage &&
            now < sessionUntil
        ) {
            handler.removeCallbacks(showBlockRunnable)
            hideBlockScreen()
            return
        }

        // 직접 실행한 경우 기존 임시 허용 기록 제거
        prefs.edit()
            .remove("link_allowed_until_$openedPackage")
            .apply()

        val legacyPackage = prefs.getString(
            "link_allowed_package",
            ""
        ) ?: ""

        if (legacyPackage == openedPackage) {
            prefs.edit()
                .remove("link_allowed_package")
                .putLong("link_allowed_until", 0L)
                .apply()
        }

        // 연결 앱 확인
        val linkedPackage = prefs.getString(
            "linked_$openedPackage",
            ""
        ) ?: ""

        if (linkedPackage.isNotBlank()) {
            handler.removeCallbacks(showBlockRunnable)
            hideBlockScreen()

            if (openLinkedApp(linkedPackage)) {
                lastRedirectedToPackage = linkedPackage
            } else {
                showBlockScreen(openedPackage)
            }

            return
        }

        // 연결 앱이 없으면 5초 대기 후 차단
        pendingPackage = openedPackage

        handler.removeCallbacks(showBlockRunnable)
        handler.postDelayed(
            showBlockRunnable,
            entryDelay
        )
    }

    private fun rememberKakaoClick(
        event: AccessibilityEvent,
        now: Long,
        prefs: android.content.SharedPreferences
    ) {
        val selectedApps = prefs.getStringSet(
            "selected_apps",
            emptySet()
        ) ?: emptySet()

        if (selectedApps.isEmpty()) return

        // URL이 보이면 우선 해당 URL의 앱을 찾음
        val clickedUrl = findClickedUrl(event)

        var targets: Set<String> = emptySet()

        if (!clickedUrl.isNullOrBlank()) {
            val normalizedUrl = if (clickedUrl.startsWith("www.")) {
                "https://$clickedUrl"
            } else {
                clickedUrl
            }

            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse(normalizedUrl)
            )

            targets = try {
                packageManager.queryIntentActivities(
                    intent,
                    android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
                )
                    .map { it.activityInfo.packageName }
                    .filter { selectedApps.contains(it) }
                    .toSet()
            } catch (e: Exception) {
                emptySet()
            }
        }

        // URL을 못 읽거나 앱 연결을 찾지 못하면
        // 선택된 제한 앱 전체를 진입 후보로 사용
        if (targets.isEmpty()) {
            targets = selectedApps.toSet()
        }

        prefs.edit()
            .putStringSet("pending_link_packages", targets)
            .putLong("pending_link_time", now)
            .apply()
    }

    private fun consumeLinkEntry(
        appPackage: String,
        now: Long,
        prefs: android.content.SharedPreferences
    ): Boolean {

        val pendingTime = prefs.getLong(
            "pending_link_time",
            0L
        )

        val targets = prefs.getStringSet(
            "pending_link_packages",
            emptySet()
        ) ?: emptySet()

        if (
            pendingTime == 0L ||
            now - pendingTime > linkDetectionWindow ||
            now < pendingTime ||
            !targets.contains(appPackage)
        ) {
            return false
        }

        val minutes = prefs.getInt(
            "link_allowed_minutes",
            5
        ).coerceAtLeast(1)

        val allowedUntil = now + minutes * 60_000L

        prefs.edit()
            .putString("link_session_package", appPackage)
            .putLong("link_session_until", allowedUntil)
            .remove("pending_link_packages")
            .putLong("pending_link_time", 0L)
            .apply()

        return true
    }

    private fun clearLinkSession(
        prefs: android.content.SharedPreferences
    ) {
        prefs.edit()
            .remove("link_session_package")
            .putLong("link_session_until", 0L)
            .apply()
    }

    private fun openLinkedApp(
        targetPackage: String
    ): Boolean {

        if (targetPackage == packageName) return false

        val launchIntent =
            packageManager.getLaunchIntentForPackage(targetPackage)
                ?: return false

        return try {
            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )

            startActivity(launchIntent)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun showBlockScreen(appPackage: String) {
        val intent = Intent(
            this,
            SpyOverlayService::class.java
        ).apply {
            action = SpyOverlayService.ACTION_SHOW
            putExtra(
                SpyOverlayService.EXTRA_PACKAGE,
                appPackage
            )
        }

        try {
            if (android.provider.Settings.canDrawOverlays(this)) {
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(intent)
                } else {
                    startService(intent)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun hideBlockScreen() {
        val intent = Intent(
            this,
            SpyOverlayService::class.java
        ).apply {
            action = SpyOverlayService.ACTION_HIDE
        }

        try {
            startService(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun startFocusTimer(
        prefs: android.content.SharedPreferences,
        now: Long
    ) {
        if (prefs.getBoolean("timer_running", false)) return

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

        prefs.edit()
            .putBoolean("timer_running", true)
            .putBoolean("is_focus", true)
            .putBoolean("rest_active", false)
            .putLong("remaining_time", timeToUse)
            .putLong("timer_end_time", now + timeToUse)
            .apply()
    }

    private fun findClickedUrl(
        event: AccessibilityEvent
    ): String? {
        for (text in event.text) {
            val match = urlRegex.find(text.toString())
            if (match != null) {
                return match.value.trimEnd('.', ',', ')', ']', '!', '?')
            }
        }

        return try {
            findUrlInNode(event.source, 0)
        } catch (e: Exception) {
            null
        }
    }

    private fun findUrlInNode(
        node: AccessibilityNodeInfo?,
        depth: Int
    ): String? {
        if (node == null || depth > 5) return null

        val text = node.text?.toString()
        val description = node.contentDescription?.toString()

        text?.let {
            urlRegex.find(it)?.let { match ->
                return match.value.trimEnd('.', ',', ')', ']', '!', '?')
            }
        }

        description?.let {
            urlRegex.find(it)?.let { match ->
                return match.value.trimEnd('.', ',', ')', ']', '!', '?')
            }
        }

        for (i in 0 until node.childCount) {
            val result = findUrlInNode(
                node.getChild(i),
                depth + 1
            )

            if (result != null) return result
        }

        return null
    }

    override fun onInterrupt() {
        handler.removeCallbacks(showBlockRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacks(showBlockRunnable)
        super.onDestroy()
    }
}
