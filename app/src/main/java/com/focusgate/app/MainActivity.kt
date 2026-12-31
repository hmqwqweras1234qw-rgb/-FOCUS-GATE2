package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import java.util.Locale

class MainActivity : Activity() {

    private val navy = Color.rgb(17, 25, 45)
    private val sky = Color.rgb(135, 206, 250)
    private val white = Color.WHITE

    private val prefs by lazy {
        getSharedPreferences("FOCUS_GATE", Context.MODE_PRIVATE)
    }

    private lateinit var rootLayout: LinearLayout

    private var timer: CountDownTimer? = null
    private var remainingTime = 25 * 60_000L
    private var isRunning = false
    private var isFocus = true

    private var focusMinutes = 25
    private var breakMinutes = 5

    private var focusTotalMs = 0L
    private var longRestUnlocked = false
    private var longRestMinutes = 30
    private var longRestThresholdHours = 3

    private var longRestActive = false
    private var longRestEndTime = 0L

    private var resetHour = 0
    private var resetMinute = 0
    private var lastResetDate = ""

    private var currentMode = "기본 모드"
    private var autoLinkMode = "always"
    private var linkAllowedMinutes = 5

    private val selectedApps = mutableSetOf<String>()
    private val linkedApps = mutableMapOf<String, String>()

    private var timerEndTime = 0L

    private val resetHandler = Handler(Looper.getMainLooper())

    private val resetChecker = object : Runnable {
        override fun run() {
            checkDailyReset()
            syncTimerState()
            checkLongRestExpiration()
            resetHandler.postDelayed(this, 1000L)
        }
    }

    private data class LinkTarget(
        val label: String,
        val packageName: String
    )

    private data class InstalledApp(
        val label: String,
        val packageName: String
    )

    // --------------------------------------------------
    // 시작 및 상태 복원
    // --------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        loadSettings()

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 30, 24, 24)
            setBackgroundColor(navy)
        }

        setContentView(rootLayout)

        checkDailyReset()
        syncTimerState()

        showHome()

        handleIncomingLink(intent)
        handleLaunchTarget(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        loadSettings()
        syncTimerState()

        handleIncomingLink(intent)
        handleLaunchTarget(intent)
    }

    override fun onResume() {
        super.onResume()

        loadSettings()
        syncTimerState()

        resetHandler.removeCallbacks(resetChecker)
        resetHandler.post(resetChecker)

        if (::rootLayout.isInitialized) {
            showHome()
        }
    }

    override fun onPause() {
        super.onPause()
        resetHandler.removeCallbacks(resetChecker)
    }

    override fun onDestroy() {
        resetHandler.removeCallbacks(resetChecker)

        timer?.cancel()
        timer = null

        super.onDestroy()
    }

    // --------------------------------------------------
    // 설정 불러오기
    // --------------------------------------------------

    private fun loadSettings() {
        focusMinutes = prefs.getInt("focus_minutes", 25)
        breakMinutes = prefs.getInt("break_minutes", 5)

        remainingTime = prefs.getLong(
            "remaining_time",
            focusMinutes * 60_000L
        )

        isRunning = prefs.getBoolean("timer_running", false)
        isFocus = prefs.getBoolean("is_focus", true)
        timerEndTime = prefs.getLong("timer_end_time", 0L)

        focusTotalMs = prefs.getLong("focus_total_ms", 0L)

        longRestUnlocked = prefs.getBoolean(
            "long_rest_unlocked",
            false
        )

        longRestMinutes = prefs.getInt("long_rest_minutes", 30)

        longRestThresholdHours = prefs.getInt(
            "long_rest_threshold_hours",
            3
        )

        longRestActive = prefs.getBoolean(
            "long_rest_active",
            false
        )

        longRestEndTime = prefs.getLong(
            "long_rest_end_time",
            0L
        )

        resetHour = prefs.getInt("reset_hour", 0)
        resetMinute = prefs.getInt("reset_minute", 0)

        lastResetDate = prefs.getString(
            "last_reset_date",
            ""
        ) ?: ""

        currentMode = prefs.getString(
            "current_mode",
            "기본 모드"
        ) ?: "기본 모드"

        autoLinkMode = prefs.getString(
            "auto_link_mode",
            "always"
        ) ?: "always"

        linkAllowedMinutes = prefs.getInt(
            "link_allowed_minutes",
            5
        )

        selectedApps.clear()

        selectedApps.addAll(
            prefs.getStringSet(
                "selected_apps",
                emptySet()
            ) ?: emptySet()
        )

        linkedApps.clear()

        for (source in selectedApps) {
            val target = prefs.getString(
                "linked_$source",
                null
            )

            if (!target.isNullOrBlank()) {
                linkedApps[source] = target
            }
        }
    }

    // --------------------------------------------------
    // 타이머 동기화
    // --------------------------------------------------

    private fun syncTimerState() {
        val now = System.currentTimeMillis()

        longRestActive = prefs.getBoolean(
            "long_rest_active",
            false
        )

        longRestEndTime = prefs.getLong(
            "long_rest_end_time",
            0L
        )

        if (longRestActive) {
            val left = longRestEndTime - now

            if (left > 0L) {
                remainingTime = left
                isRunning = false

                saveLocalTimerState()
                startLongRestTimer()
                return
            }

            endLongRest()
            return
        }

        isRunning = prefs.getBoolean("timer_running", false)
        isFocus = prefs.getBoolean("is_focus", true)
        timerEndTime = prefs.getLong("timer_end_time", 0L)

        remainingTime = prefs.getLong(
            "remaining_time",
            focusMinutes * 60_000L
        )

        focusTotalMs = prefs.getLong("focus_total_ms", 0L)
        longRestUnlocked = prefs.getBoolean(
            "long_rest_unlocked",
            false
        )

        if (!isRunning) {
            timer?.cancel()
            timer = null
            return
        }

        if (timerEndTime <= 0L) {
            timer?.cancel()
            timer = null
            isRunning = false
            saveTimerState()
            return
        }

        // 집중 시간은 실제 경과 시간으로 누적
        if (isFocus) {
            accrueFocusTime(now)
        }

        val left = timerEndTime - now

        if (left > 0L) {
            remainingTime = left

            if (timer == null) {
                startTimerDisplay()
            }
        } else {
            timer?.cancel()
            timer = null

            finishCurrentPhase()
        }
    }

    private fun accrueFocusTime(now: Long) {
        val segmentStart = prefs.getLong(
            "focus_segment_start_time",
            0L
        )

        if (segmentStart <= 0L || timerEndTime <= 0L) return

        val effectiveNow = minOf(now, timerEndTime)

        if (effectiveNow <= segmentStart) return

        val added = effectiveNow - segmentStart

        focusTotalMs += added

        prefs.edit()
            .putLong("focus_total_ms", focusTotalMs)
            .putLong(
                "focus_segment_start_time",
                effectiveNow
            )
            .apply()

        checkLongRestUnlock()
    }

    private fun saveLocalTimerState() {
        prefs.edit()
            .putLong("remaining_time", remainingTime)
            .putBoolean("timer_running", isRunning)
            .putBoolean("is_focus", isFocus)
            .putLong("timer_end_time", timerEndTime)
            .apply()
    }

    // --------------------------------------------------
    // 연결 앱 실행 요청 처리
    // --------------------------------------------------

    private fun handleLaunchTarget(incoming: Intent?) {
        if (incoming == null) return

        val targetPackage = incoming.getStringExtra(
            "launch_target"
        ) ?: return

        loadSettings()
        syncTimerState()

        if (!longRestActive) {
            if (!isFocus) {
                timer?.cancel()
                timer = null

                isFocus = true
                isRunning = false
                timerEndTime = 0L
                remainingTime = focusMinutes * 60_000L

                prefs.edit()
                    .putLong("focus_segment_start_time", 0L)
                    .apply()

                saveTimerState()
            }

            if (!isRunning) {
                startTimer()
            }
        }

        try {
            val launchIntent =
                packageManager.getLaunchIntentForPackage(targetPackage)

            if (launchIntent != null) {
                launchIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )

                startActivity(launchIntent)
            } else {
                Toast.makeText(
                    this,
                    "연결 앱을 실행할 수 없어.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "연결 앱 실행에 실패했어.",
                Toast.LENGTH_SHORT
            ).show()
        }

        incoming.removeExtra("launch_target")
        setIntent(incoming)
    }

    // --------------------------------------------------
    // 링크 수신
    // --------------------------------------------------

    private fun handleIncomingLink(incoming: Intent?) {
        if (incoming == null) return

        val rawText = when (incoming.action) {
            Intent.ACTION_SEND ->
                incoming.getStringExtra(Intent.EXTRA_TEXT)

            Intent.ACTION_VIEW ->
                incoming.dataString

            else -> null
        } ?: return

        val url = Regex(
            """https?://[^\s]+""",
            RegexOption.IGNORE_CASE
        ).find(rawText)?.value
            ?.trimEnd('.', ',', ')', ']', '!', '?')

        if (url.isNullOrBlank()) {
            Toast.makeText(
                this,
                "열 수 있는 링크를 찾지 못했어.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        showLinkTargetPicker(url)
    }

    private fun showLinkTargetPicker(url: String) {
        val uri = Uri.parse(url)
        val viewIntent = Intent(Intent.ACTION_VIEW, uri)

        val candidates = packageManager
            .queryIntentActivities(
                viewIntent,
                PackageManager.MATCH_DEFAULT_ONLY
            )
            .mapNotNull { info ->
                val appPackage = info.activityInfo.packageName

                if (appPackage == packageName) {
                    null
                } else {
                    val label = packageManager.getApplicationLabel(
                        info.activityInfo.applicationInfo
                    ).toString()

                    LinkTarget(label, appPackage)
                }
            }
            .distinctBy { it.packageName }
            .sortedBy {
                it.label.lowercase(Locale.KOREA)
            }

        if (candidates.isEmpty()) {
            Toast.makeText(
                this,
                "이 링크를 열 수 있는 앱을 찾지 못했어.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("링크를 열 앱 선택")
            .setItems(
                candidates.map { it.label }.toTypedArray()
            ) { _, which ->
                openLinkWithTemporaryAccess(
                    uri,
                    candidates[which].packageName
                )
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun openLinkWithTemporaryAccess(
        uri: Uri,
        targetPackage: String
    ) {
        val allowedUntil =
            System.currentTimeMillis() +
                linkAllowedMinutes.toLong() * 60_000L

        prefs.edit()
            .putLong(
                "link_allowed_until_$targetPackage",
                allowedUntil
            )
            .putString("link_allowed_package", targetPackage)
            .putLong("link_allowed_until", allowedUntil)
            .apply()

        val launchIntent = Intent(
            Intent.ACTION_VIEW,
            uri
        ).apply {
            setPackage(targetPackage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            startActivity(launchIntent)

            Toast.makeText(
                this,
                "${linkAllowedMinutes}분 동안 사용할 수 있어!",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            prefs.edit()
                .remove("link_allowed_until_$targetPackage")
                .remove("link_allowed_package")
                .putLong("link_allowed_until", 0L)
                .apply()

            Toast.makeText(
                this,
                "앱을 열 수 없어.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun showLinkSettings() {
        AlertDialog.Builder(this)
            .setTitle("링크 임시 허용 설정")
            .setItems(
                arrayOf(
                    "링크 허용 시간 설정: ${linkAllowedMinutes}분"
                )
            ) { _, _ ->
                showNumberInput(
                    "링크 허용 시간(분)",
                    linkAllowedMinutes
                ) { value ->
                    linkAllowedMinutes = value

                    prefs.edit()
                        .putInt("link_allowed_minutes", value)
                        .apply()

                    showSettings()
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    // --------------------------------------------------
    // 접근성 관리
    // --------------------------------------------------

    private fun isAccessibilityEnabled(): Boolean {
        val expected =
            "$packageName/${FocusAccessibilityService::class.java.name}"

        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        return enabled.split(":").any {
            it.equals(expected, ignoreCase = true)
        }
    }

    private fun showAccessibilitySettings() {
        val enabled = isAccessibilityEnabled()

        AlertDialog.Builder(this)
            .setTitle("접근성 서비스")
            .setMessage(
                if (enabled) {
                    "접근성 서비스가 켜져 있어.\nFOCUS GATE가 작동할 수 있어."
                } else {
                    "접근성 서비스가 꺼져 있어.\n설정 화면에서 FOCUS GATE를 직접 켜 줘."
                }
            )
            .setPositiveButton(
                if (enabled) "확인" else "설정 열기"
            ) { _, _ ->
                if (!enabled) {
                    try {
                        startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        )
                    } catch (e: Exception) {
                        Toast.makeText(
                            this,
                            "접근성 설정을 열 수 없어.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    // --------------------------------------------------
    // 메인 화면
    // --------------------------------------------------

    private fun showHome() {
        if (!::rootLayout.isInitialized) return

        rootLayout.removeAllViews()

        val accessibilityText = makeText(
            if (isAccessibilityEnabled()) {
                "접근성: 켜짐"
            } else {
                "접근성: 꺼짐 - 설정 필요"
            },
            14f,
            if (isAccessibilityEnabled()) sky else Color.YELLOW
        )

        accessibilityText.gravity = Gravity.CENTER
        rootLayout.addView(accessibilityText)

        addSpace(rootLayout, 15)

        val modeText = makeText(currentMode, 16f, white)
        modeText.gravity = Gravity.CENTER
        rootLayout.addView(modeText)

        addSpace(rootLayout, 20)

        val status = when {
            longRestActive -> "긴 휴식 중"
            isFocus -> "집중 시간"
            else -> "휴식 시간"
        }

        val statusText = makeText(status, 22f, sky)
        statusText.gravity = Gravity.CENTER
        rootLayout.addView(statusText)

        addSpace(rootLayout, 10)

        val timerText = makeText(
            formatTime(remainingTime),
            52f,
            white
        )

        timerText.gravity = Gravity.CENTER
        rootLayout.addView(timerText)

        addSpace(rootLayout, 25)

        if (longRestActive) {
            val restText = makeText(
                "제한 앱 자유 사용 가능",
                15f,
                sky
            )

            restText.gravity = Gravity.CENTER
            rootLayout.addView(restText)
        } else {
            val startButton = makeButton(
                if (isRunning) "일시정지" else "시작"
            )

            startButton.setOnClickListener {
                if (isRunning) {
                    pauseTimer()
                } else {
                    startTimer()
                }
            }

            rootLayout.addView(startButton)
        }

        addSpace(rootLayout, 15)

        val settingsButton = makeButton("설정")

        settingsButton.setOnClickListener {
            showSettings()
        }

        rootLayout.addView(settingsButton)

        addSpace(rootLayout, 20)

        val totalText = makeText(
            "오늘의 누적 집중 시간: ${formatTime(focusTotalMs)}",
            15f,
            white
        )

        totalText.gravity = Gravity.CENTER
        rootLayout.addView(totalText)

        if (longRestUnlocked) {
            addSpace(rootLayout, 10)

            val useButton = makeButton("긴 휴식 사용하기")

            useButton.setOnClickListener {
                useLongRest()
            }

            rootLayout.addView(useButton)
        }
    }

    private fun makeText(
        value: String,
        size: Float,
        color: Int
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 8, 8, 8)
        }
    }

    private fun makeButton(value: String): Button {
        return Button(this).apply {
            text = value
            textSize = 16f
            setTextColor(navy)
            setBackgroundColor(sky)
            isAllCaps = false
        }
    }

    private fun addSpace(
        layout: LinearLayout,
        height: Int
    ) {
        layout.addView(
            View(this).apply {
                layoutParams = LinearLayout.LayoutParams(1, height)
            }
        )
    }

    private fun formatTime(milliseconds: Long): String {
        val totalSeconds =
            (milliseconds / 1000).coerceAtLeast(0)

        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60

        return if (hours > 0) {
            String.format(
                Locale.KOREA,
                "%02d:%02d:%02d",
                hours,
                minutes,
                seconds
            )
        } else {
            String.format(
                Locale.KOREA,
                "%02d:%02d",
                minutes,
                seconds
            )
        }
    }

    private fun formatResetTime(): String {
        val amPm = if (resetHour < 12) "오전" else "오후"
        val hour = if (resetHour % 12 == 0) 12 else resetHour % 12

        return "$amPm $hour:${String.format("%02d", resetMinute)}"
    }

    // --------------------------------------------------
    // 타이머 저장 및 실행
    // --------------------------------------------------

    private fun saveTimerState() {
        prefs.edit()
            .putLong("remaining_time", remainingTime)
            .putBoolean("timer_running", isRunning)
            .putBoolean("is_focus", isFocus)
            .putLong("timer_end_time", timerEndTime)
            .apply()
    }

    private fun saveFocusData() {
        prefs.edit()
            .putLong("focus_total_ms", focusTotalMs)
            .putBoolean("long_rest_unlocked", longRestUnlocked)
            .apply()
    }

    private fun startTimer() {
        if (isRunning || longRestActive) return

        if (remainingTime <= 0L) {
            remainingTime = if (isFocus) {
                focusMinutes * 60_000L
            } else {
                breakMinutes * 60_000L
            }
        }

        val now = System.currentTimeMillis()

        isRunning = true
        timerEndTime = now + remainingTime

        if (isFocus) {
            prefs.edit()
                .putLong("focus_segment_start_time", now)
                .apply()
        } else {
            prefs.edit()
                .putLong("focus_segment_start_time", 0L)
                .apply()
        }

        saveTimerState()
        startTimerDisplay()
        showHome()
    }

    private fun startTimerDisplay() {
        timer?.cancel()
        timer = null

        if (!isRunning || timerEndTime <= 0L) return

        val left = (
            timerEndTime - System.currentTimeMillis()
        ).coerceAtLeast(0L)

        if (left <= 0L) {
            finishCurrentPhase()
            return
        }

        timer = object : CountDownTimer(left, 1000L) {

            override fun onTick(millisUntilFinished: Long) {
                remainingTime = (
                    timerEndTime - System.currentTimeMillis()
                ).coerceAtLeast(0L)

                if (isFocus) {
                    accrueFocusTime(System.currentTimeMillis())
                }

                saveTimerState()
                showHome()
            }

            override fun onFinish() {
                timer = null
                finishCurrentPhase()
            }
        }.start()
    }

    private fun finishCurrentPhase() {
        timer?.cancel()
        timer = null

        if (isFocus) {
            accrueFocusTime(timerEndTime)

            isFocus = false
            remainingTime = breakMinutes * 60_000L

            Toast.makeText(
                this,
                "집중 완료! 휴식 시간이야.",
                Toast.LENGTH_LONG
            ).show()
        } else {
            isFocus = true
            remainingTime = focusMinutes * 60_000L

            Toast.makeText(
                this,
                "휴식 완료! 다시 집중해 보자.",
                Toast.LENGTH_LONG
            ).show()
        }

        isRunning = false
        timerEndTime = 0L

        prefs.edit()
            .putLong("focus_segment_start_time", 0L)
            .apply()

        saveTimerState()

        showHome()

        // 집중과 휴식 자동 반복
        startTimer()
    }

    private fun pauseTimer() {
        if (longRestActive) return

        if (isFocus && isRunning) {
            accrueFocusTime(System.currentTimeMillis())
        }

        timer?.cancel()
        timer = null

        isRunning = false
        timerEndTime = 0L
        remainingTime = prefs.getLong(
            "remaining_time",
            remainingTime
        )

        prefs.edit()
            .putLong("focus_segment_start_time", 0L)
            .apply()

        saveTimerState()
        saveFocusData()

        showHome()
    }

    private fun checkLongRestUnlock() {
        val requiredTime =
            longRestThresholdHours.toLong() *
                60L * 60L * 1000L

        if (
            !longRestUnlocked &&
            focusTotalMs >= requiredTime
        ) {
            longRestUnlocked = true
            saveFocusData()

            Toast.makeText(
                this,
                "긴 휴식이 열렸어!",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // --------------------------------------------------
    // 긴 휴식
    // --------------------------------------------------

    private fun useLongRest() {
        if (!longRestUnlocked) return

        timer?.cancel()
        timer = null

        isRunning = false
        timerEndTime = 0L
        longRestUnlocked = false
        longRestActive = true

        remainingTime = longRestMinutes.toLong() * 60_000L

        longRestEndTime =
            System.currentTimeMillis() + remainingTime

        prefs.edit()
            .putBoolean("long_rest_active", true)
            .putLong("long_rest_end_time", longRestEndTime)
            .putBoolean("long_rest_unlocked", false)
            .putLong("focus_segment_start_time", 0L)
            .apply()

        saveFocusData()
        saveTimerState()

        startLongRestTimer()
    }

    private fun startLongRestTimer() {
        timer?.cancel()
        timer = null

        longRestActive = true
        isRunning = false

        remainingTime = (
            longRestEndTime - System.currentTimeMillis()
        ).coerceAtLeast(0L)

        if (remainingTime <= 0L) {
            endLongRest()
            return
        }

        timer = object : CountDownTimer(
            remainingTime,
            1000L
        ) {
            override fun onTick(millisUntilFinished: Long) {
                remainingTime = (
                    longRestEndTime - System.currentTimeMillis()
                ).coerceAtLeast(0L)

                showHome()
            }

            override fun onFinish() {
                timer = null
                endLongRest()
            }
        }.start()

        showHome()
    }

    private fun checkLongRestExpiration() {
        if (
            longRestActive &&
            System.currentTimeMillis() >= longRestEndTime
        ) {
            endLongRest()
        }
    }

    private fun endLongRest() {
        timer?.cancel()
        timer = null

        longRestActive = false
        longRestEndTime = 0L

        remainingTime = focusMinutes * 60_000L
        isFocus = true
        isRunning = false
        timerEndTime = 0L

        prefs.edit()
            .putBoolean("long_rest_active", false)
            .putLong("long_rest_end_time", 0L)
            .putLong("focus_segment_start_time", 0L)
            .apply()

        saveTimerState()

        Toast.makeText(
            this,
            "긴 휴식이 끝났어. 다시 집중해 보자!",
            Toast.LENGTH_LONG
        ).show()

        showHome()
    }

    // --------------------------------------------------
    // 하루 초기화
    // --------------------------------------------------

    private fun getResetCycleDate(): String {
        val calendar = Calendar.getInstance()

        val currentHour = calendar.get(Calendar.HOUR_OF_DAY)
        val currentMinute = calendar.get(Calendar.MINUTE)

        val beforeResetTime =
            currentHour < resetHour ||
                (
                    currentHour == resetHour &&
                        currentMinute < resetMinute
                    )

        if (beforeResetTime) {
            calendar.add(Calendar.DAY_OF_MONTH, -1)
        }

        return String.format(
            Locale.KOREA,
            "%04d-%02d-%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun checkDailyReset() {
        val targetDate = getResetCycleDate()

        if (lastResetDate.isEmpty()) {
            lastResetDate = targetDate

            prefs.edit()
                .putString("last_reset_date", targetDate)
                .apply()

            return
        }

        if (lastResetDate != targetDate) {
            focusTotalMs = 0L
            longRestUnlocked = false
            lastResetDate = targetDate

            prefs.edit()
                .putLong("focus_total_ms", 0L)
                .putBoolean("long_rest_unlocked", false)
                .putString("last_reset_date", targetDate)
                .apply()

            Toast.makeText(
                this,
                "오늘의 집중 기록이 초기화됐어!",
                Toast.LENGTH_LONG
            ).show()

            if (::rootLayout.isInitialized) {
                showHome()
            }
        }
    }

    // --------------------------------------------------
    // 설정 저장 및 화면
    // --------------------------------------------------

    private fun saveSettings() {
        prefs.edit()
            .putInt("reset_hour", resetHour)
            .putInt("reset_minute", resetMinute)
            .putString("last_reset_date", lastResetDate)
            .putLong("focus_total_ms", focusTotalMs)
            .putBoolean("long_rest_unlocked", longRestUnlocked)
            .putInt("focus_minutes", focusMinutes)
            .putInt("break_minutes", breakMinutes)
            .putInt("long_rest_minutes", longRestMinutes)
            .putInt(
                "long_rest_threshold_hours",
                longRestThresholdHours
            )
            .putString("current_mode", currentMode)
            .putString("auto_link_mode", autoLinkMode)
            .putStringSet("selected_apps", selectedApps.toSet())
            .putInt("link_allowed_minutes", linkAllowedMinutes)
            .apply()

        for ((source, target) in linkedApps) {
            prefs.edit()
                .putString("linked_$source", target)
                .apply()
        }
    }

    private fun showSettings() {
        rootLayout.removeAllViews()

        rootLayout.addView(
            makeText("설정", 26f, sky)
        )

        addSettingButton("접근성 서비스 관리") {
            showAccessibilitySettings()
        }

        addSettingButton("링크 임시 허용 설정") {
            showLinkSettings()
        }

        addSettingButton(
            "하루 초기화 시간: ${formatResetTime()}"
        ) {
            showResetTimeSettings()
        }

        addSettingButton("집중·휴식 시간 설정") {
            showTimeSettings()
        }

        addSettingButton("긴 휴식 설정") {
            showLongRestSettings()
        }

        addSettingButton("제한할 앱 선택") {
            showAppSelection()
        }

        addSettingButton("연결 앱 설정") {
            showLinkedAppSettings()
        }

        addSettingButton("저장된 연결 확인") {
            showSavedLinks()
        }

        addSettingButton("모드 설정") {
            showModeSettings()
        }

        addSettingButton("자동 연결 설정") {
            showAutoLinkSettings()
        }

        addSpace(rootLayout, 20)

        addSettingButton("메인 화면으로 돌아가기") {
            showHome()
        }
    }

    private fun addSettingButton(
        label: String,
        action: () -> Unit
    ) {
        val button = makeButton(label)

        button.setOnClickListener {
            action()
        }

        rootLayout.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 8
            }
        )
    }

    private fun showResetTimeSettings() {
        TimePickerDialog(
            this,
            { _, hour, minute ->
                resetHour = hour
                resetMinute = minute
                lastResetDate = getResetCycleDate()

                saveSettings()
                checkDailyReset()
                showSettings()
            },
            resetHour,
            resetMinute,
            false
        ).show()
    }

    private fun showTimeSettings() {
        val options = arrayOf(
            "집중 시간: ${focusMinutes}분",
            "휴식 시간: ${breakMinutes}분"
        )

        AlertDialog.Builder(this)
            .setTitle("집중·휴식 시간 설정")
            .setItems(options) { _, which ->
                showNumberInput(
                    if (which == 0) {
                        "집중 시간(분)"
                    } else {
                        "휴식 시간(분)"
                    },
                    if (which == 0) {
                        focusMinutes
                    } else {
                        breakMinutes
                    }
                ) { value ->
                    if (which == 0) {
                        focusMinutes = value

                        if (
                            isFocus &&
                            !isRunning &&
                            !longRestActive
                        ) {
                            remainingTime = focusMinutes * 60_000L
                        }
                    } else {
                        breakMinutes = value

                        if (
                            !isFocus &&
                            !isRunning &&
                            !longRestActive
                        ) {
                            remainingTime = breakMinutes * 60_000L
                        }
                    }

                    saveSettings()
                    saveTimerState()
                    showSettings()
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showLongRestSettings() {
        val options = arrayOf(
            "긴 휴식 해금 기준: ${longRestThresholdHours}시간",
            "긴 휴식 시간: ${longRestMinutes}분",
            "긴 휴식 사용하기"
        )

        AlertDialog.Builder(this)
            .setTitle("긴 휴식 설정")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showNumberInput(
                        "긴 휴식 해금 기준(시간)",
                        longRestThresholdHours
                    ) { value ->
                        longRestThresholdHours = value
                        checkLongRestUnlock()
                        saveSettings()
                        showSettings()
                    }

                    1 -> showNumberInput(
                        "긴 휴식 시간(분)",
                        longRestMinutes
                    ) { value ->
                        longRestMinutes = value
                        saveSettings()
                        showSettings()
                    }

                    2 -> useLongRest()
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showNumberInput(
        title: String,
        currentValue: Int,
        onSaved: (Int) -> Unit
    ) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(currentValue.toString())
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.WHITE)
            setPadding(20, 12, 20, 12)
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("저장") { _, _ ->
                val value = input.text.toString().toIntOrNull()

                if (value == null || value <= 0) {
                    Toast.makeText(
                        this,
                        "1 이상의 숫자를 입력해 줘.",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    onSaved(value)
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // --------------------------------------------------
    // 설치된 앱 목록
    // --------------------------------------------------

    private fun getInstalledApps(): List<InstalledApp> {
        val apps = mutableListOf<InstalledApp>()

        val installed = packageManager.getInstalledApplications(
            PackageManager.GET_META_DATA
        )

        for (app in installed) {
            if (app.packageName == packageName) continue

            val label = packageManager
                .getApplicationLabel(app)
                .toString()

            apps.add(
                InstalledApp(
                    label,
                    app.packageName
                )
            )
        }

        return apps.sortedBy {
            it.label.lowercase(Locale.KOREA)
        }
    }

    // --------------------------------------------------
    // 제한 앱 선택
    // --------------------------------------------------

    private fun showAppSelection() {
        val allApps = getInstalledApps()

        if (allApps.isEmpty()) {
            Toast.makeText(
                this,
                "설치된 앱을 찾을 수 없어.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 12, 20, 8)
        }

        val searchInput = EditText(this).apply {
            hint = "앱 검색"
            textSize = 16f
            setTextColor(Color.BLACK)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setPadding(18, 12, 18, 12)
        }

        container.addView(searchInput)

        val listView = ListView(this).apply {
            choiceMode = ListView.CHOICE_MODE_MULTIPLE
            dividerHeight = 1
        }

        container.addView(
            listView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                440
            )
        )

        var displayedApps = allApps.toList()

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_multiple_choice,
            displayedApps.map { it.label }.toMutableList()
        )

        listView.adapter = adapter

        fun refreshAppList(query: String) {
            val filtered = allApps.filter { app ->
                app.label.contains(query, ignoreCase = true) ||
                    app.packageName.contains(query, ignoreCase = true)
            }.sortedWith(
                compareByDescending<InstalledApp> {
                    selectedApps.contains(it.packageName)
                }.thenBy {
                    it.label.lowercase(Locale.KOREA)
                }
            )

            displayedApps = filtered

            adapter.clear()
            adapter.addAll(filtered.map { it.label })
            adapter.notifyDataSetChanged()

            listView.clearChoices()

            filtered.forEachIndexed { index, app ->
                listView.setItemChecked(
                    index,
                    selectedApps.contains(app.packageName)
                )
            }
        }

        refreshAppList("")

        listView.setOnItemClickListener { _, _, position, _ ->
            if (position !in displayedApps.indices) {
                return@setOnItemClickListener
            }

            val app = displayedApps[position]

            if (selectedApps.contains(app.packageName)) {
                selectedApps.remove(app.packageName)
                linkedApps.remove(app.packageName)

                prefs.edit()
                    .remove("linked_${app.packageName}")
                    .apply()
            } else {
                selectedApps.add(app.packageName)
            }

            refreshAppList(searchInput.text.toString())
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                refreshAppList(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        val dialog = AlertDialog.Builder(this)
            .setTitle("제한할 앱 선택")
            .setView(container)
            .setPositiveButton("저장", null)
            .setNegativeButton("취소", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {
                    saveSettings()
                    dialog.dismiss()
                    showSettings()
                }
        }

        dialog.show()
    }

    // --------------------------------------------------
    // 연결 앱 설정
    // --------------------------------------------------

    private fun showLinkedAppSettings() {
        if (selectedApps.isEmpty()) {
            Toast.makeText(
                this,
                "먼저 제한할 앱을 선택해 줘.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val allApps = getInstalledApps()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 12, 20, 8)
        }

        val searchInput = EditText(this).apply {
            hint = "제한 앱 검색"
            setTextColor(Color.BLACK)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.WHITE)
            setSingleLine(true)
            setPadding(18, 12, 18, 12)
        }

        container.addView(searchInput)

        val listView = ListView(this)

        container.addView(
            listView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                400
            )
        )

        var displayedApps: List<InstalledApp> = emptyList()

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            mutableListOf<String>()
        )

        listView.adapter = adapter

        fun refresh(query: String) {
            displayedApps = selectedApps
                .mapNotNull { appPackage ->
                    allApps.find {
                        it.packageName == appPackage
                    }
                }
                .filter {
                    it.label.contains(query, true) ||
                        it.packageName.contains(query, true)
                }
                .sortedBy {
                    it.label.lowercase(Locale.KOREA)
                }

            adapter.clear()
            adapter.addAll(displayedApps.map { it.label })
            adapter.notifyDataSetChanged()
        }

        refresh("")

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                refresh(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        listView.setOnItemClickListener { _, _, position, _ ->
            if (position in displayedApps.indices) {
                showTargetAppSelection(
                    displayedApps[position].packageName
                )
            }
        }

        AlertDialog.Builder(this)
            .setTitle("연결할 제한 앱 검색")
            .setView(container)
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showTargetAppSelection(source: String) {
        val allApps = getInstalledApps()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 12, 20, 8)
        }

        val searchInput = EditText(this).apply {
            hint = "연결 앱 검색"
            setTextColor(Color.BLACK)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.WHITE)
            setSingleLine(true)
            setPadding(18, 12, 18, 12)
        }

        container.addView(searchInput)

        val listView = ListView(this)

        container.addView(
            listView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                440
            )
        )

        var displayedApps = allApps.toList()

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            mutableListOf<String>()
        )

        listView.adapter = adapter

        fun refresh(query: String) {
            displayedApps = allApps
                .filter {
                    it.label.contains(query, ignoreCase = true) ||
                        it.packageName.contains(query, ignoreCase = true)
                }
                .sortedWith(
                    compareByDescending<InstalledApp> {
                        it.packageName == linkedApps[source]
                    }.thenBy {
                        it.label.lowercase(Locale.KOREA)
                    }
                )

            adapter.clear()

            adapter.addAll(
                displayedApps.map {
                    if (it.packageName == linkedApps[source]) {
                        "✓ ${it.label} (현재 연결)"
                    } else {
                        it.label
                    }
                }
            )

            adapter.notifyDataSetChanged()
        }

        refresh("")

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                refresh(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        listView.setOnItemClickListener { _, _, position, _ ->
            if (position !in displayedApps.indices) {
                return@setOnItemClickListener
            }

            val selected = displayedApps[position]

            linkedApps[source] = selected.packageName
            saveSettings()

            Toast.makeText(
                this,
                "${selected.label} 연결 완료!",
                Toast.LENGTH_SHORT
            ).show()

            showLinkedAppSettings()
        }

        AlertDialog.Builder(this)
            .setTitle("연결 앱 검색 및 선택")
            .setView(container)
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showSavedLinks() {
        val apps = getInstalledApps().associateBy {
            it.packageName
        }

        val lines = selectedApps.map { source ->
            val sourceName = apps[source]?.label ?: source

            val targetName = apps[linkedApps[source]]?.label
                ?: "연결 안 됨"

            "$sourceName → $targetName"
        }

        AlertDialog.Builder(this)
            .setTitle("저장된 연결")
            .setMessage(
                if (lines.isEmpty()) {
                    "저장된 연결이 없어."
                } else {
                    lines.joinToString("\n\n")
                }
            )
            .setPositiveButton("확인", null)
            .show()
    }

    // --------------------------------------------------
    // 모드 설정
    // --------------------------------------------------

    private fun showModeSettings() {
        val savedModes = prefs.getStringSet(
            "custom_modes",
            emptySet()
        ) ?: emptySet()

        val modes = mutableListOf(
            "기본 모드",
            "사용자 지정 모드 추가"
        )

        modes.addAll(savedModes.sorted())

        AlertDialog.Builder(this)
            .setTitle("모드 설정")
            .setItems(modes.toTypedArray()) { _, which ->
                when (which) {
                    0 -> {
                        currentMode = "기본 모드"
                        focusMinutes = 25
                        breakMinutes = 5
                        updateTimerForNewMode()
                    }

                    1 -> showCreateModeDialog()

                    else -> {
                        val name = modes[which]

                        currentMode = name

                        focusMinutes = prefs.getInt(
                            "mode_focus_$name",
                            25
                        )

                        breakMinutes = prefs.getInt(
                            "mode_break_$name",
                            5
                        )

                        updateTimerForNewMode()
                    }
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showCreateModeDialog() {
        val nameInput = EditText(this).apply {
            hint = "모드 이름"
            setTextColor(Color.BLACK)
            setHintTextColor(Color.GRAY)
        }

        val focusInput = EditText(this).apply {
            hint = "집중 시간(분)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("25")
            setTextColor(Color.BLACK)
        }

        val breakInput = EditText(this).apply {
            hint = "휴식 시간(분)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("5")
            setTextColor(Color.BLACK)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 12)
            addView(nameInput)
            addView(focusInput)
            addView(breakInput)
        }

        AlertDialog.Builder(this)
            .setTitle("사용자 지정 모드 만들기")
            .setView(layout)
            .setPositiveButton("저장") { _, _ ->
                val name = nameInput.text.toString().trim()
                val focus = focusInput.text.toString().toIntOrNull()
                val rest = breakInput.text.toString().toIntOrNull()

                if (
                    name.isBlank() ||
                    focus == null || focus <= 0 ||
                    rest == null || rest <= 0
                ) {
                    Toast.makeText(
                        this,
                        "이름과 시간을 올바르게 입력해 줘.",
                        Toast.LENGTH_SHORT
                    ).show()

                    return@setPositiveButton
                }

                val modes = prefs.getStringSet(
                    "custom_modes",
                    emptySet()
                )?.toMutableSet() ?: mutableSetOf()

                modes.add(name)

                prefs.edit()
                    .putStringSet("custom_modes", modes)
                    .putInt("mode_focus_$name", focus)
                    .putInt("mode_break_$name", rest)
                    .apply()

                currentMode = name
                focusMinutes = focus
                breakMinutes = rest

                updateTimerForNewMode()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun updateTimerForNewMode() {
        timer?.cancel()
        timer = null

        isRunning = false
        isFocus = true
        remainingTime = focusMinutes * 60_000L
        timerEndTime = 0L

        prefs.edit()
            .putLong("focus_segment_start_time", 0L)
            .apply()

        saveSettings()
        saveTimerState()

        showHome()

        Toast.makeText(
            this,
            "$currentMode 적용 완료!",
            Toast.LENGTH_SHORT
        ).show()
    }

    // --------------------------------------------------
    // 자동 연결 설정
    // --------------------------------------------------

    private fun showAutoLinkSettings() {
        val options = arrayOf(
            "항상 활성화",
            "집중 시간에만 활성화",
            "사용 안 함"
        )

        val selected = when (autoLinkMode) {
            "always" -> 0
            "focus" -> 1
            else -> 2
        }

        AlertDialog.Builder(this)
            .setTitle("자동 연결 설정")
            .setSingleChoiceItems(
                options,
                selected
            ) { dialog, which ->
                autoLinkMode = when (which) {
                    0 -> "always"
                    1 -> "focus"
                    else -> "off"
                }

                saveSettings()
                dialog.dismiss()
                showSettings()

                Toast.makeText(
                    this,
                    "${options[which]} 적용 완료!",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // --------------------------------------------------
    // 뒤로 가기
    // --------------------------------------------------

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        showHome()
    }
}
