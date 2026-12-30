
package com.focusgate.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class FocusAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    private var currentPackage = ""
    private var pendingPackage = ""
    private var lastRedirectedToPackage = ""

    private val entryDelay = 5_000L

    private val urlRegex = Regex(
        """https?://[^\s<>"']+|www\.[^\s<>"']+""",
        RegexOption.IGNORE_CASE
    )

    private val showBlockRunnable = Runnable {
        if (
            pendingPackage.isNotBlank() &&
            currentPackage == pendingPackage &&
            !isTemporarilyAllowed(pendingPackage)
        ) {
            showBlockScreen(pendingPackage)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val openedPackage = event.packageName?.toString() ?: return

        if (openedPackage == packageName) return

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

        val prefs = getSharedPreferences(
            "FOCUS_GATE",
            MODE_PRIVATE
        )

        val now = System.currentTimeMillis()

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

        if (!selectedApps.contains(openedPackage)) {
            if (
                event.eventType ==
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            ) {
                currentPackage = openedPackage
                handler.removeCallbacks(showBlockRunnable)
                hideBlockScreen()
            }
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
            handler.removeCallbacks(showBlockRunnable)
            hideBlockScreen()
            return
        }

        // 링크 클릭 감지
        if (
            event.eventType ==
            AccessibilityEvent.TYPE_VIEW_CLICKED
        ) {
            if (openedPackage != currentPackage) return

            val clickedUrl = findClickedUrl(event)

            if (clickedUrl != null) {
                grantTemporaryAccess(openedPackage)
            }

            return
        }

        if (
            event.eventType !=
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) return

        currentPackage = openedPackage

        // 임시 허용 중이면 제한하지 않음
        if (isTemporarilyAllowed(openedPackage)) {
            handler.removeCallbacks(showBlockRunnable)
            hideBlockScreen()
            return
        }

        // 집중 타이머 시작
        startFocusTimer(prefs, now)

        // 연결 앱 확인
        val linkedPackage = prefs.getString(
            "linked_$openedPackage",
            ""
        ) ?: ""

        // 연결 앱이 설정되어 있으면 즉시 이동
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

        // 연결 앱이 없으면 기존 5초 대기 후 차단
        pendingPackage = openedPackage

        handler.removeCallbacks(showBlockRunnable)
        handler.postDelayed(
            showBlockRunnable,
            entryDelay
        )
    }

    private fun openLinkedApp(
        targetPackage: String
    ): Boolean {

        if (targetPackage == packageName) {
            return false
        }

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

    private fun isTemporarilyAllowed(
        appPackage: String
    ): Boolean {

        val prefs = getSharedPreferences(
            "FOCUS_GATE",
            MODE_PRIVATE
        )

        val now = System.currentTimeMillis()

        val appAllowedUntil = prefs.getLong(
            "link_allowed_until_$appPackage",
            0L
        )

        val legacyPackage = prefs.getString(
            "link_allowed_package",
            ""
        ) ?: ""

        val legacyUntil = prefs.getLong(
            "link_allowed_until",
            0L
        )

        return now < appAllowedUntil ||
            (
                legacyPackage == appPackage &&
                now < legacyUntil
            )
    }

    private fun grantTemporaryAccess(
        appPackage: String
    ) {

        val prefs = getSharedPreferences(
            "FOCUS_GATE",
            MODE_PRIVATE
        )

        val minutes = prefs.getInt(
            "link_allowed_minutes",
            5
        ).coerceAtLeast(1)

        val allowedUntil =
            System.currentTimeMillis() +
                minutes * 60_000L

        prefs.edit()
            .putLong(
                "link_allowed_until_$appPackage",
                allowedUntil
            )
            .putString(
                "link_allowed_package",
                appPackage
            )
            .putLong(
                "link_allowed_until",
                allowedUntil
            )
            .apply()

        handler.removeCallbacks(showBlockRunnable)
        hideBlockScreen()
    }

    private fun showBlockScreen(
        appPackage: String
    ) {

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
            if (
                android.provider.Settings.canDrawOverlays(this)
            ) {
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
            if (match != null) return match.value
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
        val description =
            node.contentDescription?.toString()

        text?.let {
            urlRegex.find(it)?.let { match ->
                return match.value
            }
        }

        description?.let {
            urlRegex.find(it)?.let { match ->
                return match.value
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
