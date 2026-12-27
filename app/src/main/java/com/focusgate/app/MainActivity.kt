package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import android.Manifest
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest


class MainActivity : Activity() {

    private lateinit var prefs: android.content.SharedPreferences

    private val selectedApps = mutableSetOf<String>()
    private val linkedApps = mutableMapOf<String, MutableSet<String>>()
    private val customModes = mutableSetOf<String>()

    private var timer: CountDownTimer? = null
    private var remainingTime = 0L
    private var isRunning = false
    private var isRest = false
    private var restActive = false

    private var focusTotalMs = 0L
    private var focusProgressMs = 0L
    private var shortRestMs = 0L
    private var longRestUnlocked = false

    private var focusMinutes = 10
private var breakMinutes = 3
private var longRestMinutes = 30
    private var longRestUnlockHours = 5
    
    private var currentMode = "기본 모드"
    private var autoLinkMode = "always"
    private var sharedLinkOnlyEnabled = false
private var pendingSharedUrl: String? = null
private var linkWebView: WebView? = null


    private var lastTickTime = 0L

    private lateinit var rootLayout: LinearLayout
    private lateinit var timerDisplay: TextView

    private val navy = Color.rgb(17, 25, 45)
    private val sky = Color.rgb(135, 206, 250)
    private val lightText = Color.rgb(240, 245, 255)
    private val mutedText = Color.rgb(170, 185, 205)

    private val notificationChannel = "focus_gate_channel"

    data class AppEntry(
        val name: String,
        val packageName: String
    )
        override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences("FOCUS_GATE", MODE_PRIVATE)

        loadSettings()
        loadLinkedApps()

        focusTotalMs = prefs.getLong("focus_total_ms", 0L)
        focusProgressMs = prefs.getLong("focus_progress_ms", 0L)
        shortRestMs = prefs.getLong("short_rest_ms", 0L)
        longRestUnlocked = prefs.getBoolean("long_rest_unlocked", false)
        longRestMinutes = prefs.getInt("long_rest_minutes", 30)

        isRest = prefs.getBoolean("is_rest", false)
        restActive = prefs.getBoolean("rest_active", false)
        isRunning = prefs.getBoolean("timer_running", false)
        remainingTime = prefs.getLong("remaining_time", 0L)

        createNotificationChannel()
        requestNotificationPermission()

        createRootLayout()
        showHome()
        override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences("FOCUS_GATE", MODE_PRIVATE)

        loadSettings()
        loadLinkedApps()

        focusTotalMs = prefs.getLong("focus_total_ms", 0L)
        focusProgressMs = prefs.getLong("focus_progress_ms", 0L)
        shortRestMs = prefs.getLong("short_rest_ms", 0L)
        longRestUnlocked = prefs.getBoolean("long_rest_unlocked", false)
        longRestMinutes = prefs.getInt("long_rest_minutes", 30)

        isRest = prefs.getBoolean("is_rest", false)
        restActive = prefs.getBoolean("rest_active", false)
        isRunning = prefs.getBoolean("timer_running", false)
        remainingTime = prefs.getLong("remaining_time", 0L)

        createNotificationChannel()
        requestNotificationPermission()

        createRootLayout()
        showHome()

                if (isRunning) {
            isRunning = false
            startTimer()
        }

        val targetPackage = intent.getStringExtra("launch_target")

        if (!targetPackage.isNullOrEmpty()) {
            val targetIntent = packageManager
                .getLaunchIntentForPackage(targetPackage)

            targetIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            if (targetIntent != null) {
                startActivity(targetIntent)
            }
        }

        }
        
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                notificationChannel,
                "FOCUS GATE 알림",
                NotificationManager.IMPORTANCE_DEFAULT
            )

            channel.description = "집중 시간과 휴식 적립 알림"

            val manager = getSystemService(
                NOTIFICATION_SERVICE
            ) as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

                if (isRunning) {
            isRunning = false
            startTimer()
        }

        val targetPackage = intent.getStringExtra("launch_target")

        if (!targetPackage.isNullOrEmpty()) {
            val targetIntent = packageManager
                .getLaunchIntentForPackage(targetPackage)

            targetIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            if (targetIntent != null) {
                startActivity(targetIntent)
            }
        }

        }
        
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                notificationChannel,
                "FOCUS GATE 알림",
                NotificationManager.IMPORTANCE_DEFAULT
            )

            channel.description = "집중 시간과 휴식 적립 알림"

            val manager = getSystemService(
                NOTIFICATION_SERVICE
            ) as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    100
                )
            }
        }
    }

    private fun sendNotification(title: String, message: String) {
        val manager = getSystemService(
            NOTIFICATION_SERVICE
        ) as NotificationManager

        val intent = Intent(this, MainActivity::class.java)

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val builder = Notification.Builder(
            this,
            notificationChannel
        )

        val notification = builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            manager.notify(
                (System.currentTimeMillis() % 100000).toInt(),
                notification
            )
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }
    private fun createRootLayout() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 30, 24, 30)
            setBackgroundColor(navy)
        }

        setContentView(rootLayout)
    }

    private fun resetScreen() {
        rootLayout.removeAllViews()
        rootLayout.gravity = Gravity.TOP
    }

    private fun addTitle(text: String) {
        val title = TextView(this).apply {
            this.text = text
            textSize = 25f
            setTextColor(lightText)
            gravity = Gravity.CENTER
            setPadding(0, 15, 0, 25)
        }

        rootLayout.addView(title)
    }

    private fun addButton(text: String, action: () -> Unit) {
        val button = Button(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(navy)
            setBackgroundColor(sky)
            setOnClickListener { action() }
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 7, 0, 7)
        rootLayout.addView(button, params)
    }

    private fun addText(text: String, size: Float = 16f) {
        val view = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(mutedText)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 8)
        }

        rootLayout.addView(view)
    }

    private fun styleInput(input: EditText) {
        input.setTextColor(Color.rgb(32, 38, 51))
        input.setHintTextColor(Color.rgb(133, 139, 150))

        input.background =
            android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                setStroke(2, Color.rgb(170, 179, 194))
                cornerRadius = 14f
            }

        input.setPadding(24, 18, 24, 18)
    }

    
private fun showSharedLinkPage(url: String) {
    val uri = Uri.parse(url)
    val allowedHost = uri.host

    if (uri.scheme !in listOf("http", "https") ||
        allowedHost.isNullOrBlank()
    ) {
        Toast.makeText(this, "올바르지 않은 링크야.", Toast.LENGTH_SHORT).show()
        return
    }

    resetScreen()
    addTitle("공유받은 링크")

    val webView = WebView(this)
    linkWebView = webView

    webView.settings.javaScriptEnabled = true

    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            val nextUri = request.url

            return nextUri.scheme !in listOf("http", "https") ||
                !nextUri.host.equals(allowedHost, ignoreCase = true)
        }

        override fun shouldOverrideUrlLoading(
            view: WebView,
            url: String
        ): Boolean {
            val nextUri = Uri.parse(url)

            return nextUri.scheme !in listOf("http", "https") ||
                !nextUri.host.equals(allowedHost, ignoreCase = true)
        }
    }

    rootLayout.addView(
        webView,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        )
    )

    webView.loadUrl(url)

    addButton("링크 닫기") {
        webView.stopLoading()
        webView.destroy()
        linkWebView = null
        showHome()
    }
}


    private fun showHome() {
        resetScreen()

        addTitle("FOCUS GATE")

        addText(
            if (isRest) "휴식 시간" else "집중 시간",
            18f
        )

        addText(currentMode, 14f)

        timerDisplay = TextView(this).apply {
            textSize = 55f
            setTextColor(sky)
            gravity = Gravity.CENTER
            setPadding(0, 25, 0, 25)
        }

        updateTimerText()
        rootLayout.addView(timerDisplay)

        if (isRest) {
            addText("휴식 중에는 제한 앱을 자유롭게 사용할 수 있어.")
        } else {
            addText("누적 집중: ${formatTime(focusTotalMs)}")
addText("짧은 휴식 보유: ${shortRestMs / 60000L}분")

val unlockRemaining = (
    longRestUnlockHours * 60 * 60 * 1000L - focusTotalMs
).coerceAtLeast(0L)

if (longRestUnlocked) {
    addText("장시간 휴식 사용 가능")
} else {
    addText("장시간 휴식까지 ${formatTime(unlockRemaining)}")
}
        }

        addButton(
            if (isRunning) "일시정지" else "시작"
        ) {
            if (isRunning) {
                pauseTimer()
            } else {
                startTimer()
            }
            showHome()
        }

        if (!isRest && shortRestMs >= 60000L) {
            addButton("짧은 휴식 시작") {
                startRest(false)
            }
        }

        if (!isRest && longRestUnlocked) {
            addButton("장시간 휴식 시작") {
                startRest(true)
            }
        }

        addButton("설정") {
            showSettings()
        }
    }

    private fun formatTime(milliseconds: Long): String {
        val totalSeconds = milliseconds / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        return String.format(
            "%02d:%02d:%02d",
            hours,
            minutes,
            seconds
        )
    }

        private fun updateTimerText() {
        if (!isRest) {
            timerDisplay.text = formatTime(focusTotalMs)
        } else {
            val totalSeconds = remainingTime / 1000L
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L

            timerDisplay.text = String.format(
                "%02d:%02d",
                minutes,
                seconds
            )
        }
        }
    


    private fun addFocusTime(elapsed: Long) {
    if (isRest || !isRunning) return

    focusTotalMs += elapsed
    focusProgressMs += elapsed

    val focusInterval = focusMinutes * 60 * 1000L
    val restEarned = breakMinutes * 60 * 1000L
    val maxShortRest = 30 * 60 * 1000L

    while (focusProgressMs >= focusInterval) {
        focusProgressMs -= focusInterval

        val previousBalance = shortRestMs
        shortRestMs = (shortRestMs + restEarned)
            .coerceAtMost(maxShortRest)

        if (shortRestMs > previousBalance) {
            sendNotification(
                "짧은 휴식 적립!",
                "휴식 시간이 ${breakMinutes}분 추가되었어."
            )
        }
    }

    val fiveHours = 5 * 60 * 60 * 1000L

    if (!longRestUnlocked && focusTotalMs >= fiveHours) {
        longRestUnlocked = true

        sendNotification(
            "장시간 휴식 해금!",
            "집중 누적 5시간을 달성했어. 장시간 휴식을 사용할 수 있어!"
        )
    }

    saveFocusProgress()
    }

   

 

    private fun pauseTimer() {
        if (isRunning && !isRest) {
            val now = System.currentTimeMillis()
            val elapsed = (now - lastTickTime).coerceAtLeast(0L)
            addFocusTime(elapsed)
        }

        timer?.cancel()
        timer = null
        isRunning = false

        saveTimerState()
    }

    private fun saveFocusProgress() {
        prefs.edit()
            .putLong("focus_total_ms", focusTotalMs)
            .putLong("focus_progress_ms", focusProgressMs)
            .putLong("short_rest_ms", shortRestMs)
            .putBoolean("long_rest_unlocked", longRestUnlocked)
            .apply()
    }

 private fun saveTimerState() {
        prefs.edit()
            .putLong("remaining_time", remainingTime)
            .putBoolean("timer_running", isRunning)
            .putBoolean("is_rest", isRest)
            .putBoolean("rest_active", restActive)
            .apply()
    }


    private fun startTimer() {
        if (isRunning) return

        isRunning = true
        saveTimerState()

        if (isRest) {
            startRestCountdown()
        } else {
            lastTickTime = System.currentTimeMillis()
            startFocusTick()
        }
    }


private fun startFocusTick() {
    if (!isRunning || isRest) return

    timer?.cancel()

    timer = object : CountDownTimer(1000L, 1000L) {
        override fun onTick(millisUntilFinished: Long) {}

        override fun onFinish() {
            if (!isRunning || isRest) return

            val now = System.currentTimeMillis()
            val elapsed = (now - lastTickTime).coerceAtLeast(0L)

            lastTickTime = now
            accrueFocusTime(elapsed)

            if (shortRestMs >= 60_000L) {
                sendNotification(
                    "집중 완료!",
                    "수고했어! 이제 휴식 시간이야."
                )

                startRest(false)
                return
            }

            updateTimerText()
            saveTimerState()
            startFocusTick()
        }
    }.start()
}

private fun accrueFocusTime(elapsed: Long) {
    val oldProgress = focusProgressMs

    focusTotalMs += elapsed
    focusProgressMs += elapsed

    val interval = focusMinutes * 60 * 1000L
    val earned = focusProgressMs / interval
    val previousEarned = oldProgress / interval

    if (earned > previousEarned) {
        val added = (earned - previousEarned) *
            breakMinutes * 60 * 1000L

        val before = shortRestMs

        shortRestMs = (shortRestMs + added)
            .coerceAtMost(30 * 60 * 1000L)

        if (shortRestMs > before) {
            sendNotification(
                "짧은 휴식 적립!",
                "휴식 시간이 ${shortRestMs / 60000L}분 쌓였어."
            )
        }
    }

    focusProgressMs %= interval

    val unlockTime =
        longRestUnlockHours * 60 * 60 * 1000L

    if (!longRestUnlocked && focusTotalMs >= unlockTime) {
        longRestUnlocked = true

        prefs.edit()
            .putBoolean("long_rest_unlocked", true)
            .apply()

        sendNotification(
            "장시간 휴식 해금!",
            "${longRestUnlockHours}시간 집중을 달성했어. 장시간 휴식을 사용할 수 있어!"
        )
    }

    saveFocusData()
}


    private fun startRest(isLong: Boolean) {
        if (isRunning) {
            pauseTimer()
        }

        if (isLong) {
            if (!longRestUnlocked) return

            longRestUnlocked = false
            remainingTime = longRestMinutes * 60_000L
        } else {
            if (shortRestMs < 60_000L) return

            remainingTime = shortRestMs
            shortRestMs = 0L
        }

        isRest = true
        restActive = true
        isRunning = false

        prefs.edit()
            .putBoolean("rest_active", true)
            .putBoolean("is_rest", true)
            .putBoolean("long_rest_unlocked", longRestUnlocked)
            .putLong("short_rest_ms", shortRestMs)
            .putLong("remaining_time", remainingTime)
            .apply()

        showHome()
        startTimer()
    }

    private fun startRestCountdown() {
        timer?.cancel()

        timer = object : CountDownTimer(
            remainingTime,
            1000L
        ) {
            override fun onTick(millisUntilFinished: Long) {
                remainingTime = millisUntilFinished
                updateTimerText()
                saveTimerState()
            }

            override fun onFinish() {
                remainingTime = 0L
                finishRest()
            }
        }.start()
    }

        
private fun finishRest() {
    timer?.cancel()
    timer = null

    isRest = false
    restActive = false
    isRunning = true

    remainingTime = focusProgressMs
    lastTickTime = System.currentTimeMillis()

    saveTimerState()

    sendNotification(
        "휴식 종료!",
        "다시 집중할 시간이야."
    )

    showHome()
    startFocusTick()
}



    private fun saveFocusData() {
        prefs.edit()
            .putLong("focus_total_ms", focusTotalMs)
            .putLong("focus_progress_ms", focusProgressMs)
            .putLong("short_rest_ms", shortRestMs)
            .putBoolean("long_rest_unlocked", longRestUnlocked)
            .apply()
    }



    private fun loadSettings() {
        focusMinutes = prefs.getInt("focus_minutes", 25)
breakMinutes = prefs.getInt("break_minutes", 5)
longRestMinutes = prefs.getInt("long_rest_minutes", 30)
longRestUnlockHours = prefs.getInt("long_rest_unlock_hours", 5)
        
                autoLinkMode = prefs.getString(
            "auto_link_mode",
            "always"
        ) ?: "always"

        sharedLinkOnlyEnabled = prefs.getBoolean(
            "shared_link_only_enabled",
            false
        )

        selectedApps.clear()
        selectedApps.addAll(
            prefs.getStringSet("selected_apps", emptySet())
                ?: emptySet()
        )

        customModes.clear()
        customModes.addAll(
            prefs.getStringSet("custom_modes", emptySet())
                ?: emptySet()
        )
    }

    private fun saveSettings() {
    prefs.edit()
        .putInt("focus_minutes", focusMinutes)
        .putInt("break_minutes", breakMinutes)
        .putInt("long_rest_minutes", longRestMinutes)
        .putInt("long_rest_unlock_hours", longRestUnlockHours)
        .putString("auto_link_mode", autoLinkMode)
        .putBoolean("shared_link_only_enabled", sharedLinkOnlyEnabled)
        .putString("current_mode", currentMode)
        .putStringSet("selected_apps", selectedApps.toSet())
        .putStringSet("custom_modes", customModes.toSet())
        .apply()
    }

    private fun loadLinkedApps() {
        linkedApps.clear()

        for ((key, value) in prefs.all) {
            if (key.startsWith("linked_") && value is Set<*>) {
                val source = key.removePrefix("linked_")
                val apps = value
                    .filterIsInstance<String>()
                    .toMutableSet()

                linkedApps[source] = apps
            }
        }
    }

    private fun saveLinkedApps() {
        val editor = prefs.edit()

        prefs.all.keys
            .filter { it.startsWith("linked_") }
            .forEach { editor.remove(it) }

        linkedApps.forEach { (source, apps) ->
            editor.putStringSet(
                "linked_$source",
                apps.toSet()
            )
        }

        editor.apply()
    }

    private fun packageNameForSelf(): String {
        return packageName
    }

    private fun getAppName(packageName: String): String {
        return try {
            val info = packageManager.getApplicationInfo(
                packageName,
                0
            )

            packageManager.getApplicationLabel(info).toString()
        } catch (e: Exception) {
            packageName
        }
    }
    private fun showSettings() {
        resetScreen()
        addTitle("설정")

        addButton("제한할 앱 선택") {
            showAppSettings()
        }

        addButton("연결 앱 설정") {
            showLinkSettings()
        }

        addButton("저장된 연결 확인") {
            showSavedConnections()
        }

        addButton("집중·휴식 시간 설정") {
            showTimeSettings()
        }

        addButton("모드 설정") {
            showModeSettings()
        }

        addButton("자동 연결 설정") {
            showAutoLinkModeSettings()
        }
        addButton("다른 사람이 보낸 링크만 허용") {
    showSharedLinkSettings()
        }

        addButton("메인 화면으로") {
            showHome()
        }
    }



private fun showTimeSettings() {
    val focusInput = EditText(this).apply {
        hint = "집중시간 (분)"
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
        setText(focusMinutes.toString())
    }

    val breakInput = EditText(this).apply {
        hint = "짧은 휴식시간 (분)"
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
        setText(breakMinutes.toString())
    }

    val longInput = EditText(this).apply {
        hint = "장시간 휴식시간 (분)"
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
        setText(longRestMinutes.toString())
    }

    val unlockInput = EditText(this).apply {
        hint = "장시간 휴식 해금 기준 (시간)"
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
        setText(longRestUnlockHours.toString())
    }

    styleInput(focusInput)
    styleInput(breakInput)
    styleInput(longInput)
    styleInput(unlockInput)

    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(30, 20, 30, 0)
        addView(focusInput)
        addView(breakInput)
        addView(longInput)
        addView(unlockInput)
    }

    AlertDialog.Builder(this)
        .setTitle("집중·휴식 시간 설정")
        .setView(container)
        .setPositiveButton("저장") { _, _ ->
            focusMinutes = focusInput.text.toString()
                .toIntOrNull()?.coerceIn(1, 300) ?: 10

            breakMinutes = breakInput.text.toString()
                .toIntOrNull()?.coerceIn(1, 120) ?: 3

            longRestMinutes = longInput.text.toString()
                .toIntOrNull()?.coerceIn(1, 300) ?: 30

            longRestUnlockHours = unlockInput.text.toString()
                .toIntOrNull()?.coerceIn(1, 24) ?: 5

            saveSettings()
            showSettings()
        }
        .setNegativeButton("취소", null)
        .show()
}



    
private fun showSharedLinkSettings() {
    val options = arrayOf(
        "ON - 공유받은 링크만 허용",
        "OFF - 링크 제한 사용 안 함"
    )

    val checked = if (sharedLinkOnlyEnabled) 0 else 1

    AlertDialog.Builder(this)
        .setTitle("다른 사람이 보낸 링크만 허용")
        .setSingleChoiceItems(options, checked) { dialog, which ->
            sharedLinkOnlyEnabled = (which == 0)

            prefs.edit()
                .putBoolean(
                    "shared_link_only_enabled",
                    sharedLinkOnlyEnabled
                )
                .apply()

            dialog.dismiss()
            showSettings()
        }
        .setNegativeButton("취소", null)
        .show()
}

private fun showAutoLinkModeSettings() {
    val options = arrayOf(
        "항상 활성화",
        "집중 시간에만 활성화",
        "사용 안 함"
    )

    val values = arrayOf("always", "focus", "off")
    val checked = values.indexOf(autoLinkMode).coerceAtLeast(0)

    AlertDialog.Builder(this)
        .setTitle("자동 연결 설정")
        .setSingleChoiceItems(options, checked) { dialog, which ->
            autoLinkMode = values[which]
            saveSettings()
            dialog.dismiss()
            showSettings()
        }
        .setNegativeButton("취소", null)
        .show()
}


    private fun showModeSettings() {
        val options = mutableListOf("기본 모드")
        options.addAll(customModes)
        options.add("사용자 모드 만들기")

        AlertDialog.Builder(this)
            .setTitle("모드 설정")
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> {
                        currentMode = "기본 모드"
                        saveSettings()
                        showSettings()
                    }

                    options.size - 1 -> createCustomMode()

                    else -> {
                        currentMode = options[which]
                        saveSettings()
                        showSettings()
                    }
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun createCustomMode() {
        val input = EditText(this).apply {
            hint = "새 모드 이름"
        }

        styleInput(input)

        AlertDialog.Builder(this)
            .setTitle("사용자 모드 만들기")
            .setView(input)
            .setPositiveButton("만들기") { _, _ ->
                val name = input.text.toString().trim()

                if (name.isNotEmpty()) {
                    customModes.add(name)
                    currentMode = name
                    saveSettings()
                }

                showSettings()
            }
            .setNegativeButton("취소") { _, _ ->
                showSettings()
            }
            .show()
    }

    private fun showAppSettings() {
        showSearchableAppPicker(
            "제한할 앱 선택",
            selectedApps.toMutableSet(),
            null
        ) { result ->
            selectedApps.clear()
            selectedApps.addAll(result)

            linkedApps.keys.retainAll(selectedApps)

            saveSettings()
            saveLinkedApps()
            showSettings()
        }
    }

    private fun showLinkSettings() {
        if (selectedApps.isEmpty()) {
            Toast.makeText(
                this,
                "먼저 제한할 앱을 선택해 줘.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val apps = selectedApps.toList()
        val names = apps.map { getAppName(it) }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("연결할 앱을 설정할 앱 선택")
            .setItems(names) { _, which ->
                showLinkedAppPicker(apps[which])
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showLinkedAppPicker(source: String) {
        val current = linkedApps[source]?.toMutableSet()
            ?: mutableSetOf()

        showSearchableAppPicker(
            "${getAppName(source)}의 연결 앱",
            current,
            source
        ) { result ->
            if (result.isEmpty()) {
                linkedApps.remove(source)
            } else {
                linkedApps[source] = result
            }

            saveLinkedApps()
            showSettings()
        }
    }

    private fun showSearchableAppPicker(
        title: String,
        initiallySelected: MutableSet<String>,
        excludePackage: String?,
        onDone: (MutableSet<String>) -> Unit
    ) {
        val selected = initiallySelected.toMutableSet()

        val installedApps = packageManager
            .getInstalledApplications(PackageManager.GET_META_DATA)
            .mapNotNull { info ->
                val appPackage = info.packageName

                if (appPackage == packageName ||
                    appPackage == excludePackage
                ) {
                    return@mapNotNull null
                }

                if (packageManager.getLaunchIntentForPackage(
                        appPackage
                    ) == null
                ) {
                    return@mapNotNull null
                }

                AppEntry(
                    packageManager.getApplicationLabel(info).toString(),
                    appPackage
                )
            }
            .distinctBy { it.packageName }

        val searchInput = EditText(this).apply {
            hint = "앱 검색"
            setSingleLine(true)
        }

        styleInput(searchInput)

        val listView = ListView(this).apply {
            choiceMode = ListView.CHOICE_MODE_MULTIPLE
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 10, 20, 10)
            addView(searchInput)

            addView(
                listView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    500
                )
            )
        }

        var filteredApps = installedApps

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_multiple_choice,
            mutableListOf<String>()
        )

        listView.adapter = adapter

        fun refreshList(query: String) {
            filteredApps = installedApps
                .filter {
                    it.name.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
                }
                .sortedWith(
                    compareByDescending<AppEntry> {
                        selected.contains(it.packageName)
                    }.thenBy {
                        it.name.lowercase()
                    }
                )

            adapter.clear()
            adapter.addAll(filteredApps.map { it.name })
            adapter.notifyDataSetChanged()

            for (i in filteredApps.indices) {
                listView.setItemChecked(
                    i,
                    selected.contains(filteredApps[i].packageName)
                )
            }
        }

        refreshList("")

        listView.setOnItemClickListener { _, _, position, _ ->
            val appPackage = filteredApps[position].packageName

            if (selected.contains(appPackage)) {
                selected.remove(appPackage)
            } else {
                selected.add(appPackage)
            }

            refreshList(searchInput.text.toString())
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
                refreshList(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("확인") { _, _ ->
                onDone(selected)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showSavedConnections() {
        resetScreen()
        addTitle("저장된 연결")

        if (linkedApps.isEmpty()) {
            addText("저장된 연결이 없어.")
        } else {
            linkedApps.forEach { (source, targets) ->
                addText(getAppName(source), 18f)

                targets.forEach { target ->
                    addText("→ ${getAppName(target)}", 14f)
                }
            }
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (isRunning) {
            pauseTimer()
        }

        showHome()
    }

    override fun onDestroy() {
        timer?.cancel()
        timer = null
        super.onDestroy()
    }
}


