
package com.focusgate.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

class FocusAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    private var currentPackage = ""
    private var pendingPackage = ""
    private var lastRedirectedToPackage = ""

    private val entryDelay = 5_000L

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

        if (
            event.eventType !=
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) return

        val openedPackage = event.packageName?.toString() ?: return

        if (openedPackage == packageName) return

        val prefs = getSharedPreferences(
            "FOCUS_GATE",
            MODE_PRIVATE
        )

        val now = System.currentTimeMillis()

        // 연결 앱으로 이동한 직후에는 차단하지 않음
        if (openedPackage == lastRedirectedToPackage) {
            currentPackage = openedPackage
            handler.removeCallbacks(showBlockRunnable)
            hideBlockScreen()
            return
        }

        if (openedPackage != currentPackage) {
            lastRedirectedToPackage = ""
        }

        val previousPackage = currentPackage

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

        // 제한 앱이 아니면 기존 링크 세션 종료
        if (!selectedApps.contains(openedPackage)) {
            if (previousPackage != openedPackage) {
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

        // 기존 임시 허용 세션 확인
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

        // 만료된 세션 제거
        if (sessionPackage == openedPackage) {
            clearLinkSession(prefs)
        }

        // 이전 화면이 다른 일반 앱이면 링크 진입으로 간주
        val homePackage = getHomePackage()

        val enteredFromExternalApp =
            previousPackage.isNotBlank() &&
            previousPackage != packageName &&
            previousPackage != openedPackage &&
            previousPackage != homePackage &&
            !selectedApps.contains(previousPackage)

        if (enteredFromExternalApp) {
            allowLinkSession(openedPackage, now, prefs)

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

        // 연결 앱이 없으면 5초 후 차단
        pendingPackage = openedPackage

        handler.removeCallbacks(showBlockRunnable)
        handler.postDelayed(
            showBlockRunnable,
            entryDelay
        )
    }

    private fun getHomePackage(): String {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
            }

            packageManager.resolveActivity(
                intent,
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
            )?.activityInfo?.packageName ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    private fun allowLinkSession(
        appPackage: String,
        now: Long,
        prefs: android.content.SharedPreferences
    ) {
        val minutes = prefs.getInt(
            "link_allowed_minutes",
            5
        ).coerceAtLeast(1)

        val allowedUntil = now + minutes * 60_000L

        prefs.edit()
            .putString("link_session_package", appPackage)
            .putLong("link_session_until", allowedUntil)
            .apply()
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

    override fun onInterrupt() {
        handler.removeCallbacks(showBlockRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacks(showBlockRunnable)
        super.onDestroy()
    }
}
