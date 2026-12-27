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

        if (intent?.action == Intent.ACTION_SEND &&
            sharedLinkOnlyEnabled
        ) {
            handleSharedLink(intent)
        } else {
            showHome()
        }

        if (isRunning) {
            isRunning = false
            startTimer()
        }

        val targetPackage = intent.getStringExtra("launch_target")

        if (!targetPackage.isNullOrEmpty()) {
            val targetIntent =
                packageManager.getLaunchIntentForPackage(targetPackage)

            targetIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            if (targetIntent != null) {
                startActivity(targetIntent)
            }
        }
    }

    private fun handleSharedLink(receivedIntent: Intent) {
        val sharedText =
            receivedIntent.getStringExtra(Intent.EXTRA_TEXT)

        if (sharedText.isNullOrBlank()) {
            showHome()
            return
        }

        val matcher = android.util.Patterns.WEB_URL.matcher(sharedText)

        if (matcher.find()) {
            var sharedUrl = matcher.group() ?: ""

            sharedUrl = sharedUrl.trimEnd('.', ',', ')', ']', '!', '?')

            if (!sharedUrl.startsWith("http://") &&
                !sharedUrl.startsWith("https://")
            ) {
                sharedUrl = "https://$sharedUrl"
            }

            pendingSharedUrl = sharedUrl
            showSharedLinkPage(sharedUrl)
        } else {
            Toast.makeText(
                this,
                "공유된 내용에서 링크를 찾지 못했어.",
                Toast.LENGTH_SHORT
            ).show()

            showHome()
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

        val notificationIntent = Intent(this, MainActivity::class.java)

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val notification = Notification.Builder(
            this,
            notificationChannel
        )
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
            setPadding(24, 24, 24, 24)
            setBackgroundColor(navy)
        }

        setContentView(rootLayout)
    }

    private fun resetScreen() {
        linkWebView?.stopLoading()
        linkWebView?.destroy()
        linkWebView = null

        rootLayout.removeAllViews()
        rootLayout.gravity = Gravity.TOP
    }

    private fun addTitle(text: String) {
        val title = TextView(this).apply {
            this.text = text
            textSize = 26f
            setTextColor(sky)
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 30)
        }

        rootLayout.addView(
            title,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun addText(text: String, size: Float) {
        val view = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(lightText)
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 10)
        }

        rootLayout.addView(
            view,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun addButton(
        text: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            this.text = text
            setTextColor(navy)
            textSize = 16f
            setBackgroundColor(sky)
            setOnClickListener {
                action()
            }
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 8, 0, 8)

        rootLayout.addView(button, params)
    }

    private fun styleInput(editText: EditText) {
        editText.setTextColor(Color.DKGRAY)
        editText.setHintTextColor(Color.GRAY)
        editText.setBackgroundColor(Color.WHITE)
        editText.setPadding(20, 15, 20, 15)
    }

    private fun showSharedLinkPage(url: String) {
        val uri = Uri.parse(url)
        val allowedHost = uri.host

        if (
            (uri.scheme != "http" && uri.scheme != "https") ||
            allowedHost.isNullOrBlank()
        ) {
            Toast.makeText(
                this,
                "열 수 없는 링크야.",
                Toast.LENGTH_SHORT
            ).show()

            showHome()
            return
        }

        resetScreen()
        addTitle("공유받은 링크")

        val webView = WebView(this)
        linkWebView = webView

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val nextUri = request?.url ?: return true

                return nextUri.scheme != "http" &&
                    nextUri.scheme != "https" ||
                    nextUri.host != allowedHost
            }

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                nextUrl: String?
            ): Boolean {
                val nextUri = Uri.parse(nextUrl ?: return true)

                return nextUri.scheme != "http" &&
                    nextUri.scheme != "https" ||
                    nextUri.host != allowedHost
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
            linkWebView?.stopLoading()
            linkWebView?.destroy()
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

        rootLayout.addView(
            timerDisplay,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        updateTimerText()

        if (isRest) {
            addText("휴식 중", 16f)
        } else {
            addText(
                "집중 누적: ${formatTime(focusTotalMs)}",
                14f
            )

            addText(
                "짧은 휴식 적립: ${formatTime(shortRestMs)}",
                14f
            )

            if (longRestUnlocked) {
                addText("장시간 휴식을 사용할 수 있어!", 14f)
            }
        }

        if (isRunning) {
            addButton("일시정지") {
                pauseTimer()
                showHome()
            }
        } else {
            addButton("시작") {
                startTimer()
                showHome()
            }
        }

        if (!isRest) {
            if (shortRestMs >= 60_000L) {
                addButton("짧은 휴식 시작") {
                    startRest(false)
                }
            }

            if (longRestUnlocked) {
                addButton("장시간 휴식 시작") {
                    startRest(true)
                }
            }
        }

        addButton("설정") {
            showSettings()
        }
    }

    private fun formatTime(milliseconds: Long): String {
        val totalSeconds = (milliseconds / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60

        return String.format(
            "%02d:%02d",
            minutes,
            seconds
        )
    }

    private fun updateTimerText() {
        if (!::timerDisplay.isInitialized) return

        timerDisplay.text = if (isRest) {
            formatTime(remainingTime)
        } else {
            formatTime(focusProgressMs)
        }
    }

    private fun saveTimerState() {
        prefs.edit()
            .putLong("remaining_time", remainingTime)
            .putBoolean("timer_running", isRunning)
            .putBoolean("is_rest", isRest)
            .putBoolean("rest_active", restActive)
            .apply()
    }

    private fun saveFocusProgress() {
        prefs.edit()
            .putLong("focus_total_ms", focusTotalMs)
            .putLong("focus_progress_ms", focusProgressMs)
            .putLong("short_rest_ms", shortRestMs)
            .putBoolean("long_rest_unlocked", longRestUnlocked)
            .apply()
    }    private fun startTimer() {
        if (isRunning) return

        isRunning = true
        restActive = isRest
        lastTickTime = System.currentTimeMillis()

        if (isRest) {
            if (remainingTime <= 0L) {
                remainingTime = breakMinutes * 60_000L
            }
            startRestCountdown()
        } else {
            startFocusTick()
        }

        saveTimerState()
    }

    private fun pauseTimer() {
        if (!isRunning) return

        val now = System.currentTimeMillis()
        val elapsed = (now - lastTickTime).coerceAtLeast(0L)

        if (!isRest) {
            accrueFocusTime(elapsed)
        }

        timer?.cancel()
        timer = null

        isRunning = false
        saveFocusProgress()
        saveTimerState()
    }

    private fun startFocusTick() {
        timer?.cancel()

        lastTickTime = System.currentTimeMillis()

        timer = object : CountDownTimer(
            Long.MAX_VALUE,
            1000L
        ) {
            override fun onTick(millisUntilFinished: Long) {
                val now = System.currentTimeMillis()
                val elapsed = (now - lastTickTime).coerceAtLeast(0L)

                lastTickTime = now

                accrueFocusTime(elapsed)
                updateTimerText()

                if (shortRestMs >= 60_000L) {
                    startRest(false)
                    return
                }

                if (longRestUnlocked) {
                    updateTimerText()
                }

                saveTimerState()
            }

            override fun onFinish() {
                isRunning = false
                saveTimerState()
            }
        }.start()
    }

    private fun accrueFocusTime(elapsed: Long) {
        if (elapsed <= 0L) return

        focusTotalMs += elapsed
        focusProgressMs += elapsed

        val focusUnit = focusMinutes * 60_000L
        val breakUnit = breakMinutes * 60_000L

        if (focusUnit > 0L && breakUnit > 0L) {
            while (focusProgressMs >= focusUnit) {
                focusProgressMs -= focusUnit
                shortRestMs += breakUnit
            }
        }

        val shortRestLimit = 30L * 60_000L

        if (shortRestMs > shortRestLimit) {
            shortRestMs = shortRestLimit
        }

        val longRestTarget =
            longRestUnlockHours * 60L * 60_000L

        if (
            longRestTarget > 0L &&
            focusTotalMs >= longRestTarget
        ) {
            longRestUnlocked = true
        }

        saveFocusProgress()
    }

    private fun startRest(longRest: Boolean) {
        if (isRest) return

        timer?.cancel()
        timer = null

        if (longRest) {
            if (!longRestUnlocked) return

            remainingTime = longRestMinutes * 60_000L
            longRestUnlocked = false
        } else {
            if (shortRestMs < 60_000L) return

            remainingTime = shortRestMs
            shortRestMs = 0L
        }

        isRest = true
        restActive = true
        isRunning = true

        lastTickTime = System.currentTimeMillis()

        saveFocusProgress()
        saveTimerState()

        showHome()
        startRestCountdown()
    }

    private fun startRestCountdown() {
        timer?.cancel()

        if (remainingTime <= 0L) {
            finishRest()
            return
        }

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
        isRunning = false

        remainingTime = focusProgressMs

        saveTimerState()

        sendNotification(
            "휴식 종료!",
            "다시 집중할 시간이야."
        )

        showHome()
    }

    private fun saveFocusData() {
        saveFocusProgress()
        saveTimerState()
    }    private fun showSettings() {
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

        addButton("다른 앱에서 공유받은 링크만 허용") {
            showSharedLinkSettings()
        }

        addButton("메인 화면으로") {
            showHome()
        }
    }

    private fun showTimeSettings() {
        resetScreen()
        addTitle("집중·휴식 시간 설정")

        val focusInput = EditText(this).apply {
            hint = "집중 시간(분)"
            setText(focusMinutes.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            styleInput(this)
        }

        val breakInput = EditText(this).apply {
            hint = "짧은 휴식 시간(분)"
            setText(breakMinutes.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            styleInput(this)
        }

        val longRestInput = EditText(this).apply {
            hint = "장시간 휴식 시간(분)"
            setText(longRestMinutes.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            styleInput(this)
        }

        val unlockInput = EditText(this).apply {
            hint = "장시간 휴식 해금 집중 시간(시간)"
            setText(longRestUnlockHours.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            styleInput(this)
        }

        rootLayout.addView(focusInput)
        rootLayout.addView(breakInput)
        rootLayout.addView(longRestInput)
        rootLayout.addView(unlockInput)

        addButton("저장") {
            focusMinutes = focusInput.text.toString()
                .toIntOrNull()?.coerceAtLeast(1) ?: 10

            breakMinutes = breakInput.text.toString()
                .toIntOrNull()?.coerceAtLeast(1) ?: 3

            longRestMinutes = longRestInput.text.toString()
                .toIntOrNull()?.coerceAtLeast(1) ?: 30

            longRestUnlockHours = unlockInput.text.toString()
                .toIntOrNull()?.coerceAtLeast(1) ?: 5

            saveSettings()

            Toast.makeText(
                this,
                "시간 설정을 저장했어.",
                Toast.LENGTH_SHORT
            ).show()

            showSettings()
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun showSharedLinkSettings() {
        resetScreen()
        addTitle("공유 링크 설정")

        addText(
            if (sharedLinkOnlyEnabled) {
                "현재 기능이 켜져 있어."
            } else {
                "현재 기능이 꺼져 있어."
            },
            16f
        )

        addButton(
            if (sharedLinkOnlyEnabled) {
                "공유 링크 허용 끄기"
            } else {
                "공유 링크 허용 켜기"
            }
        ) {
            sharedLinkOnlyEnabled = !sharedLinkOnlyEnabled

            prefs.edit()
                .putBoolean(
                    "shared_link_only_enabled",
                    sharedLinkOnlyEnabled
                )
                .apply()

            showSharedLinkSettings()
        }

        addText(
            "다른 앱에서 공유 메뉴로 전달된 웹 링크를 FOCUS GATE 안에서 열어.",
            13f
        )

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun showAutoLinkModeSettings() {
        resetScreen()
        addTitle("자동 연결 설정")

        addButton("항상 활성화") {
            autoLinkMode = "always"
            saveSettings()
            showSettings()
        }

        addButton("집중 시간에만 활성화") {
            autoLinkMode = "focus"
            saveSettings()
            showSettings()
        }

        addButton("사용 안 함") {
            autoLinkMode = "off"
            saveSettings()
            showSettings()
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun showModeSettings() {
        resetScreen()
        addTitle("모드 설정")

        addButton("기본 모드") {
            currentMode = "기본 모드"
            saveSettings()
            showSettings()
        }

        for (mode in customModes.toList()) {
            addButton(mode) {
                currentMode = mode
                saveSettings()
                showSettings()
            }
        }

        addButton("새 모드 만들기") {
            createCustomMode()
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun createCustomMode() {
        val input = EditText(this).apply {
            hint = "모드 이름"
        }

        AlertDialog.Builder(this)
            .setTitle("새 모드 만들기")
            .setView(input)
            .setPositiveButton("저장") { _, _ ->
                val name = input.text.toString().trim()

                if (name.isNotEmpty()) {
                    customModes.add(name)
                    saveSettings()
                }

                showModeSettings()
            }
            .setNegativeButton("취소") { _, _ ->
                showModeSettings()
            }
            .show()
    }

    private fun showAppSettings() {
        resetScreen()
        addTitle("제한할 앱 선택")

        addText(
            "선택한 앱을 제한 대상으로 설정해.",
            14f
        )

        addButton("앱 선택하기") {
            showSearchableAppPicker(
                selectedApps,
                "제한할 앱 선택"
            ) {
                saveSettings()
                showAppSettings()
            }
        }

        addButton("선택된 앱 초기화") {
            selectedApps.clear()
            saveSettings()
            showAppSettings()
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun showLinkSettings() {
        resetScreen()
        addTitle("연결 앱 설정")

        if (selectedApps.isEmpty()) {
            addText(
                "먼저 제한할 앱을 선택해 줘.",
                15f
            )
        } else {
            for (source in selectedApps.toList()) {
                val sourceName = getAppName(source)

                addButton("$sourceName 연결 앱 설정") {
                    showLinkedAppPicker(source)
                }
            }
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun showLinkedAppPicker(sourcePackage: String) {
        val current = linkedApps.getOrPut(sourcePackage) {
            mutableSetOf()
        }

        showSearchableAppPicker(
            current,
            "${getAppName(sourcePackage)}의 연결 앱"
        ) {
            if (current.isEmpty()) {
                linkedApps.remove(sourcePackage)
            }

            saveLinkedApps()
            showLinkSettings()
        }
    }

    private fun showSearchableAppPicker(
        targetSet: MutableSet<String>,
        title: String,
        onDone: () -> Unit
    ) {
        resetScreen()
        addTitle(title)

        val searchInput = EditText(this).apply {
            hint = "앱 검색"
            styleInput(this)
        }

        rootLayout.addView(
            searchInput,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scrollView = ScrollView(this)
        scrollView.addView(listLayout)

        rootLayout.addView(
            scrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val apps = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(
                Intent.CATEGORY_LAUNCHER
            ),
            PackageManager.MATCH_ALL
        ).map {
            AppEntry(
                it.loadLabel(packageManager).toString(),
                it.activityInfo.packageName
            )
        }
            .filter {
                it.packageName != packageNameForSelf()
            }
            .distinctBy {
                it.packageName
            }
            .sortedBy {
                it.name.lowercase()
            }

        fun refreshList(query: String = "") {
            listLayout.removeAllViews()

            val filtered = apps
                .filter {
                    it.name.contains(
                        query,
                        ignoreCase = true
                    )
                }
                .sortedByDescending {
                    targetSet.contains(it.packageName)
                }

            for (app in filtered) {
                val button = Button(this).apply {
                    text = if (
                        targetSet.contains(app.packageName)
                    ) {
                        "✓ ${app.name}"
                    } else {
                        app.name
                    }

                    setTextColor(
                        if (targetSet.contains(app.packageName)) {
                            navy
                        } else {
                            lightText
                        }
                    )

                    setBackgroundColor(
                        if (targetSet.contains(app.packageName)) {
                            sky
                        } else {
                            Color.rgb(45, 55, 75)
                        }
                    )

                    setOnClickListener {
                        if (
                            targetSet.contains(app.packageName)
                        ) {
                            targetSet.remove(app.packageName)
                        } else {
                            targetSet.add(app.packageName)
                        }

                        refreshList(
                            searchInput.text.toString()
                        )
                    }
                }

                listLayout.addView(button)
            }
        }

        searchInput.addTextChangedListener(
            object : TextWatcher {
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

                override fun afterTextChanged(
                    s: Editable?
                ) {}
            }
        )

        refreshList()

        addButton("선택 완료") {
            onDone()
        }
    }

    private fun showSavedConnections() {
        resetScreen()
        addTitle("저장된 연결")

        if (linkedApps.isEmpty()) {
            addText(
                "저장된 연결이 없어.",
                15f
            )
        } else {
            for ((source, targets) in linkedApps) {
                addText(
                    getAppName(source),
                    17f
                )

                for (target in targets) {
                    addText(
                        "→ ${getAppName(target)}",
                        14f
                    )
                }
            }
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun loadSettings() {
        focusMinutes = prefs.getInt("focus_minutes", 10)
        breakMinutes = prefs.getInt("break_minutes", 3)
        longRestMinutes = prefs.getInt("long_rest_minutes", 30)
        longRestUnlockHours =
            prefs.getInt("long_rest_unlock_hours", 5)

        autoLinkMode =
            prefs.getString("auto_link_mode", "always")
                ?: "always"

        sharedLinkOnlyEnabled =
            prefs.getBoolean("shared_link_only_enabled", false)

        currentMode =
            prefs.getString("current_mode", "기본 모드")
                ?: "기본 모드"

        selectedApps.clear()
        selectedApps.addAll(
            prefs.getStringSet(
                "selected_apps",
                emptySet()
            ) ?: emptySet()
        )

        customModes.clear()
        customModes.addAll(
            prefs.getStringSet(
                "custom_modes",
                emptySet()
            ) ?: emptySet()
        )
    }

    private fun saveSettings() {
        prefs.edit()
            .putInt("focus_minutes", focusMinutes)
            .putInt("break_minutes", breakMinutes)
            .putInt("long_rest_minutes", longRestMinutes)
            .putInt(
                "long_rest_unlock_hours",
                longRestUnlockHours
            )
            .putString("auto_link_mode", autoLinkMode)
            .putBoolean(
                "shared_link_only_enabled",
                sharedLinkOnlyEnabled
            )
            .putString("current_mode", currentMode)
            .putStringSet(
                "selected_apps",
                selectedApps.toSet()
            )
            .putStringSet(
                "custom_modes",
                customModes.toSet()
            )
            .apply()
    }

    private fun loadLinkedApps() {
        linkedApps.clear()

        for (source in selectedApps) {
            val saved = prefs.getStringSet(
                "linked_$source",
                emptySet()
            ) ?: emptySet()

            if (saved.isNotEmpty()) {
                linkedApps[source] = saved.toMutableSet()
            }
        }
    }

    private fun saveLinkedApps() {
        val editor = prefs.edit()

        for (source in selectedApps) {
            editor.putStringSet(
                "linked_$source",
                linkedApps[source]?.toSet() ?: emptySet()
            )
        }

        editor.apply()
    }

    private fun packageNameForSelf(): String {
        return packageName
    }

    private fun getAppName(packageName: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(
                packageName,
                0
            )

            packageManager.getApplicationLabel(
                appInfo
            ).toString()
        } catch (e: Exception) {
            packageName
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (linkWebView != null) {
            linkWebView?.stopLoading()
            linkWebView?.destroy()
            linkWebView = null
            showHome()
            return
        }

        if (isRunning) {
            pauseTimer()
        }

        showHome()
    }

    override fun onDestroy() {
        timer?.cancel()
        timer = null

        linkWebView?.stopLoading()
        linkWebView?.destroy()
        linkWebView = null

        super.onDestroy()
    }
}
