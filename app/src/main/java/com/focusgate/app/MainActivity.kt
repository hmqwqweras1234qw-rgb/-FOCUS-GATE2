package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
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

    private var resetHour = 0
    private var resetMinute = 0
    private var lastResetDate = ""

    private var currentMode = "기본 모드"
    private var autoLinkMode = "always"

    private val selectedApps = mutableSetOf<String>()
    private val linkedApps = mutableMapOf<String, String>()
    private val customModes = mutableMapOf<String, Pair<Int, Int>>()

    private var timerEndTime = 0L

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

        if (isRunning && timerEndTime > System.currentTimeMillis()) {
            remainingTime = timerEndTime - System.currentTimeMillis()
            startTimer()
        } else if (isRunning) {
            isRunning = false
            remainingTime = if (isFocus) {
                focusMinutes * 60_000L
            } else {
                breakMinutes * 60_000L
            }
            saveTimerState()
        }

        showHome()
    }
    private val resetHandler = android.os.Handler(
    android.os.Looper.getMainLooper()
)

private val resetChecker = object : Runnable {
    override fun run() {
        checkDailyReset()
        resetHandler.postDelayed(this, 1000L)
    }
}

override fun onResume() {
    super.onResume()
    resetHandler.removeCallbacks(resetChecker)
    resetHandler.post(resetChecker)
}

override fun onPause() {
    super.onPause()
    resetHandler.removeCallbacks(resetChecker)
}

    private fun loadSettings() {
        focusMinutes = prefs.getInt("focus_minutes", 25)
        breakMinutes = prefs.getInt("break_minutes", 5)

        remainingTime = prefs.getLong(
            "remaining_time",
            focusMinutes * 60_000L
        )

        isRunning = prefs.getBoolean("timer_running", false)
        isFocus = prefs.getBoolean("is_focus", true)

        focusTotalMs = prefs.getLong("focus_total_ms", 0L)
        longRestUnlocked = prefs.getBoolean("long_rest_unlocked", false)
        longRestMinutes = prefs.getInt("long_rest_minutes", 30)
        longRestThresholdHours = prefs.getInt("long_rest_threshold_hours", 3)

        resetHour = prefs.getInt("reset_hour", 0)
        resetMinute = prefs.getInt("reset_minute", 0)
        lastResetDate = prefs.getString("last_reset_date", "") ?: ""

        currentMode = prefs.getString("current_mode", "기본 모드") ?: "기본 모드"
        autoLinkMode = prefs.getString("auto_link_mode", "always") ?: "always"

        selectedApps.clear()
        selectedApps.addAll(
            prefs.getStringSet("selected_apps", emptySet()) ?: emptySet()
        )

        linkedApps.clear()
        for (source in selectedApps) {
            val target = prefs.getString("linked_$source", null)
            if (!target.isNullOrBlank()) {
                linkedApps[source] = target
            }
        }
    }

    private fun showHome() {
        rootLayout.removeAllViews()

        val title = makeText("FOCUS GATE", 28f, sky)
        title.gravity = Gravity.CENTER
        rootLayout.addView(title)

        addSpace(rootLayout, 35)

        val modeText = makeText(currentMode, 16f, white)
        modeText.gravity = Gravity.CENTER
        rootLayout.addView(modeText)

        addSpace(rootLayout, 25)

        val status = if (isFocus) "집중 시간" else "휴식 시간"
        val statusText = makeText(status, 22f, sky)
        statusText.gravity = Gravity.CENTER
        rootLayout.addView(statusText)

        addSpace(rootLayout, 10)

        val timerText = makeText(formatTime(remainingTime), 52f, white)
        timerText.gravity = Gravity.CENTER
        rootLayout.addView(timerText)

        addSpace(rootLayout, 30)

        val startButton = makeButton(
            if (isRunning) "일시정지" else "시작"
        )

        startButton.setOnClickListener {
            if (isRunning) {
                pauseTimer()
            } else {
                startTimer()
            }
            showHome()
        }
        rootLayout.addView(startButton)

        addSpace(rootLayout, 15)

        val settingsButton = makeButton("설정")
        settingsButton.setOnClickListener {
            showSettings()
        }
        rootLayout.addView(settingsButton)

        addSpace(rootLayout, 25)

        val totalText = makeText(
            "오늘의 누적 집중 시간: ${formatTime(focusTotalMs)}",
            15f,
            white
        )
        totalText.gravity = Gravity.CENTER
        rootLayout.addView(totalText)

        if (longRestUnlocked) {
            val unlockText = makeText("긴 휴식 사용 가능!", 15f, sky)
            unlockText.gravity = Gravity.CENTER
            rootLayout.addView(unlockText)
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
        layout.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                1,
                height
            )
        })
    }

    private fun formatTime(milliseconds: Long): String {
        val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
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
        val hour = when (resetHour % 12) {
            0 -> 12
            else -> resetHour % 12
        }

        return "$amPm ${hour}:${String.format("%02d", resetMinute)}"
    }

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
    }    private fun startTimer() {
        if (isRunning) return

        if (remainingTime <= 0L) {
            remainingTime = if (isFocus) {
                focusMinutes * 60_000L
            } else {
                breakMinutes * 60_000L
            }
        }

        isRunning = true
        timerEndTime = System.currentTimeMillis() + remainingTime
        saveTimerState()

        timer?.cancel()
        timer = object : CountDownTimer(remainingTime, 1000L) {

            override fun onTick(millisUntilFinished: Long) {
                remainingTime = millisUntilFinished

                if (isFocus) {
                    focusTotalMs += 1000L
                    checkLongRestUnlock()
                    saveFocusData()
                }

                timerEndTime = System.currentTimeMillis() + remainingTime
                saveTimerState()

                showHome()
            }

            override fun onFinish() {
                timer = null
                remainingTime = 0L
                isRunning = false
                timerEndTime = 0L

                if (isFocus) {
                    isFocus = false
                    remainingTime = breakMinutes * 60_000L
                    Toast.makeText(
                        this@MainActivity,
                        "집중 완료! 휴식 시간이야.",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    isFocus = true
                    remainingTime = focusMinutes * 60_000L
                    Toast.makeText(
                        this@MainActivity,
                        "휴식 완료! 다시 집중해 보자.",
                        Toast.LENGTH_LONG
                    ).show()
                }

                saveTimerState()
                showHome()
                startTimer()
            }
        }.start()

        showHome()
    }

    private fun pauseTimer() {
        timer?.cancel()
        timer = null

        isRunning = false
        timerEndTime = 0L

        saveTimerState()
        saveFocusData()
        showHome()
    }

    private fun checkLongRestUnlock() {
        val requiredTime =
            longRestThresholdHours * 60L * 60L * 1000L

        if (!longRestUnlocked && focusTotalMs >= requiredTime) {
            longRestUnlocked = true
            saveFocusData()

            Toast.makeText(
                this,
                "긴 휴식이 열렸어!",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun useLongRest() {
        if (!longRestUnlocked) {
            Toast.makeText(
                this,
                "아직 긴 휴식을 사용할 수 없어.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        timer?.cancel()
        timer = null

        isRunning = false
        isFocus = false
        remainingTime = longRestMinutes * 60_000L
        timerEndTime = 0L

        longRestUnlocked = false

        saveFocusData()
        saveTimerState()

        Toast.makeText(
            this,
            "긴 휴식을 시작할게!",
            Toast.LENGTH_SHORT
        ).show()

        startTimer()
    }    private fun getResetCycleDate(): String {
        val calendar = Calendar.getInstance()

        val currentHour = calendar.get(Calendar.HOUR_OF_DAY)
        val currentMinute = calendar.get(Calendar.MINUTE)

        val beforeResetTime =
            currentHour < resetHour ||
            (currentHour == resetHour && currentMinute < resetMinute)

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
            .putInt("long_rest_threshold_hours", longRestThresholdHours)
            .putString("current_mode", currentMode)
            .putString("auto_link_mode", autoLinkMode)
            .putStringSet("selected_apps", selectedApps.toSet())
            .apply()

        for ((source, target) in linkedApps) {
            prefs.edit()
                .putString("linked_$source", target)
                .apply()
        }
    }

    private fun showSettings() {
        rootLayout.removeAllViews()

        val title = makeText("설정", 26f, sky)
        rootLayout.addView(title)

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
                showMinuteInput(
                    if (which == 0) "집중 시간(분)" else "휴식 시간(분)",
                    if (which == 0) focusMinutes else breakMinutes
                ) { value ->
                    if (which == 0) {
                        focusMinutes = value
                        if (isFocus && !isRunning) {
                            remainingTime = focusMinutes * 60_000L
                        }
                    } else {
                        breakMinutes = value
                        if (!isFocus && !isRunning) {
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
                    0 -> showMinuteInput(
                        "긴 휴식 해금 기준(시간)",
                        longRestThresholdHours
                    ) { value ->
                        longRestThresholdHours = value
                        checkLongRestUnlock()
                        saveSettings()
                        showSettings()
                    }

                    1 -> showMinuteInput(
                        "긴 휴식 시간(분)",
                        longRestMinutes
                    ) { value ->
                        longRestMinutes = value
                        saveSettings()
                        showSettings()
                    }

                    2 -> {
                        useLongRest()
                    }
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showMinuteInput(
        title: String,
        currentValue: Int,
        onSaved: (Int) -> Unit
    ) {
        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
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
