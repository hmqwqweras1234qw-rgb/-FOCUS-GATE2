
package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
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
import java.util.Calendar

class MainActivity : Activity() {

    private lateinit var prefs: android.content.SharedPreferences

    private val selectedApps = mutableSetOf<String>()
    private val linkedApps = mutableMapOf<String, MutableSet<String>>()
    private val customModes = mutableSetOf<String>()

    private var timer: CountDownTimer? = null
    private var remainingTime = 10 * 60_000L
    private var isRunning = false
    private var isRest = false

    private var focusTotalMs = 0L
    private var longRestUnlocked = false

    private var focusMinutes = 10
    private var breakMinutes = 3
    private var longRestMinutes = 30
    private var longRestUnlockHours = 3

    private var currentMode = "기본 모드"
    private var autoLinkMode = "always"
    private var sharedLinkOnlyEnabled = false

    private var resetHour = 0
    private var resetMinute = 0
    private var lastResetDate = ""

    private var linkWebView: WebView? = null

    private lateinit var rootLayout: LinearLayout
    private lateinit var timerDisplay: TextView

    private val navy = Color.rgb(17, 25, 45)
    private val sky = Color.rgb(135, 206, 250)
    private val lightText = Color.rgb(240, 245, 255)

    private val notificationChannel = "focus_gate_channel"

    data class AppEntry(
        val name: String,
        val packageName: String
    )

    // 리셋 시간 자동 확인
    private val resetHandler = Handler(Looper.getMainLooper())

    private val resetChecker = object : Runnable {
        override fun run() {
            if (::prefs.isInitialized) {
                checkDailyReset()
            }

            resetHandler.postDelayed(this, 15_000L)
        }
    }

    // 설정 불러오기
    private fun loadSettings() {
        focusMinutes = prefs.getInt("focus_minutes", 10)
        breakMinutes = prefs.getInt("break_minutes", 3)
        longRestMinutes = prefs.getInt("long_rest_minutes", 30)
        longRestUnlockHours = prefs.getInt("long_rest_unlock_hours", 3)

        resetHour = prefs.getInt("reset_hour", 0).coerceIn(0, 23)
        resetMinute = prefs.getInt("reset_minute", 0).coerceIn(0, 59)

        currentMode = prefs.getString(
            "current_mode",
            "기본 모드"
        ) ?: "기본 모드"

        autoLinkMode = prefs.getString(
            "auto_link_mode",
            "always"
        ) ?: "always"

        sharedLinkOnlyEnabled = prefs.getBoolean(
            "shared_link_only_enabled",
            false
        )

        lastResetDate = prefs.getString(
            "last_reset_date",
            ""
        ) ?: ""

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

    // 연결 앱 불러오기
    private fun loadLinkedApps() {
        linkedApps.clear()

        selectedApps.forEach { source ->
            val targets = prefs.getStringSet(
                "linked_$source",
                emptySet()
            ) ?: emptySet()

            linkedApps[source] = targets.toMutableSet()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences("FOCUS_GATE", MODE_PRIVATE)

        loadSettings()
        loadLinkedApps()

        focusTotalMs = prefs.getLong("focus_total_ms", 0L)
        longRestUnlocked = prefs.getBoolean(
            "long_rest_unlocked",
            false
        )

        isRest = prefs.getBoolean("is_rest", false)
        isRunning = prefs.getBoolean("timer_running", false)

        remainingTime = prefs.getLong(
            "remaining_time",
            focusMinutes * 60_000L
        )

        createNotificationChannel()
        requestNotificationPermission()
        createRootLayout()

        checkDailyReset()

        if (isRunning) {
            isRunning = false
            startTimer()
        }

        if (
            intent?.action == Intent.ACTION_SEND &&
            sharedLinkOnlyEnabled
        ) {
            handleSharedLink(intent)
        } else {
            showHome()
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

    override fun onResume() {
        super.onResume()

        if (::prefs.isInitialized) {
            checkDailyReset()

            resetHandler.removeCallbacks(resetChecker)
            resetHandler.postDelayed(resetChecker, 15_000L)
        }
    }

    override fun onPause() {
        resetHandler.removeCallbacks(resetChecker)
        super.onPause()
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
            textSize = 16f
            setTextColor(navy)
            setBackgroundColor(sky)
            setOnClickListener { action() }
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

    private fun formatTime(milliseconds: Long): String {
        val totalSeconds =
            (milliseconds / 1000L).coerceAtLeast(0L)

        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60

        return String.format("%02d:%02d", minutes, seconds)
    }

    private fun updateTimerText() {
        if (!::timerDisplay.isInitialized) return
        timerDisplay.text = formatTime(remainingTime)
    }

    private fun saveTimerState() {
        prefs.edit()
            .putLong("remaining_time", remainingTime)
            .putBoolean("timer_running", isRunning)
            .putBoolean("is_rest", isRest)
            .apply()
    }

    private fun saveFocusData() {
        prefs.edit()
            .putLong("focus_total_ms", focusTotalMs)
            .putBoolean("long_rest_unlocked", longRestUnlocked)
            .apply()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                notificationChannel,
                "FOCUS GATE 알림",
                NotificationManager.IMPORTANCE_DEFAULT
            )

            channel.description = "집중 및 휴식 알림"

            val manager = getSystemService(
                NOTIFICATION_SERVICE
            ) as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (
                checkSelfPermission(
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

    private fun sendNotification(
        title: String,
        message: String
    ) {
        val manager = getSystemService(
            NOTIFICATION_SERVICE
        ) as NotificationManager

        val notificationIntent = Intent(
            this,
            MainActivity::class.java
        )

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

    private fun handleSharedLink(receivedIntent: Intent) {
        val sharedText =
            receivedIntent.getStringExtra(Intent.EXTRA_TEXT)

        if (sharedText.isNullOrBlank()) {
            showHome()
            return
        }

        val matcher =
            android.util.Patterns.WEB_URL.matcher(sharedText)

        if (matcher.find()) {
            var sharedUrl = matcher.group() ?: ""

            sharedUrl = sharedUrl.trimEnd(
                '.', ',', ')', ']', '!', '?'
            )

            if (
                !sharedUrl.startsWith("http://") &&
                !sharedUrl.startsWith("https://")
            ) {
                sharedUrl = "https://$sharedUrl"
            }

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

                return (
                    nextUri.scheme != "http" &&
                    nextUri.scheme != "https"
                ) || nextUri.host != allowedHost
            }

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                nextUrl: String?
            ): Boolean {
                val nextUri = Uri.parse(nextUrl ?: return true)

                return (
                    nextUri.scheme != "http" &&
                    nextUri.scheme != "https"
                ) || nextUri.host != allowedHost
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

        addText(
            "오늘 누적 집중: ${formatTime(focusTotalMs)}",
            14f
        )

        if (longRestUnlocked) {
            addText("장시간 휴식 해금 완료!", 15f)
        } else {
            val target = longRestUnlockHours * 60L * 60_000L
            val left = (target - focusTotalMs).coerceAtLeast(0L)

            addText(
                "장시간 휴식까지: ${formatTime(left)}",
                14f
            )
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

        if (!isRest && longRestUnlocked) {
            addButton("장시간 휴식 시작") {
                startRest(true)
            }
        }

        addButton("설정") {
            showSettings()
        }
    }

    // 타이머 시작
    private fun startTimer() {
        if (isRunning) return

        checkDailyReset()

        isRunning = true
        saveTimerState()

        if (isRest) {
            startRestCountdown()
        } else {
            if (remainingTime <= 0L) {
                remainingTime = focusMinutes * 60_000L
            }

            startFocusCountdown()
        }
    }

    // 집중 카운트다운
    private fun startFocusCountdown() {
        timer?.cancel()

        if (remainingTime <= 0L) {
            startRest(false)
            return
        }

        timer = object : CountDownTimer(
            remainingTime,
            1000L
        ) {
            override fun onTick(millisUntilFinished: Long) {
                remainingTime = millisUntilFinished
                focusTotalMs += 1000L

                checkLongRestUnlock()

                updateTimerText()
                saveFocusData()
                saveTimerState()
            }

            override fun onFinish() {
                remainingTime = 0L
                saveTimerState()

                sendNotification(
                    "집중 시간 종료!",
                    "짧은 휴식 시간이 시작돼."
                )

                startRest(false)
            }
        }.start()
    }

    // 짧은 휴식 또는 장시간 휴식 시작
    private fun startRest(longRest: Boolean) {
        timer?.cancel()
        timer = null

        if (longRest) {
            if (!longRestUnlocked) return

            remainingTime = longRestMinutes * 60_000L
            longRestUnlocked = false
        } else {
            remainingTime = breakMinutes * 60_000L
        }

        isRest = true
        isRunning = true

        saveFocusData()
        saveTimerState()

        showHome()
        startRestCountdown()
    }

    // 휴식 카운트다운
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
                finishRest()
            }
        }.start()
    }

    // 휴식 종료 후 집중 자동 시작
    private fun finishRest() {
        timer?.cancel()
        timer = null

        isRest = false
        isRunning = true

        remainingTime = focusMinutes * 60_000L

        saveTimerState()

        sendNotification(
            "휴식 종료!",
            "새로운 집중 시간이 시작돼."
        )

        showHome()
        startFocusCountdown()
    }

    // 일시정지
    private fun pauseTimer() {
        timer?.cancel()
        timer = null

        isRunning = false

        saveTimerState()
        saveFocusData()
    }

    // 장시간 휴식 해금 확인
    private fun checkLongRestUnlock() {
        val target =
            longRestUnlockHours * 60L * 60_000L

        if (
            !longRestUnlocked &&
            target > 0L &&
            focusTotalMs >= target
        ) {
            longRestUnlocked = true

            sendNotification(
                "장시간 휴식 해금!",
                "장시간 휴식을 사용할 수 있어."
            )

            saveFocusData()
        }
    }

    // 현재 리셋 기준 날짜 계산
    private fun getResetCycleDate(): String {
        val now = Calendar.getInstance()

        val resetToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, resetHour)
            set(Calendar.MINUTE, resetMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (now.before(resetToday)) {
            now.add(Calendar.DAY_OF_MONTH, -1)
        }

        return String.format(
            "%04d-%02d-%02d",
            now.get(Calendar.YEAR),
            now.get(Calendar.MONTH) + 1,
            now.get(Calendar.DAY_OF_MONTH)
        )
    }

    // 하루 기록 리셋
    private fun checkDailyReset() {
        val targetDate = getResetCycleDate()

        if (lastResetDate.isEmpty()) {
            lastResetDate = targetDate

            prefs.edit()
                .putString("last_reset_date", lastResetDate)
                .apply()

            return
        }

        if (lastResetDate != targetDate) {
            focusTotalMs = 0L
            longRestUnlocked = false
            lastResetDate = targetDate

            saveFocusData()

            prefs.edit()
                .putString("last_reset_date", lastResetDate)
                .apply()

            if (::rootLayout.isInitialized) {
                if (rootLayout.childCount > 0) {
                    showHome()
                }
            }
        }
    }

    // 설정 저장
    private fun saveSettings() {
        prefs.edit()
            .putInt("focus_minutes", focusMinutes)
            .putInt("break_minutes", breakMinutes)
            .putInt("long_rest_minutes", longRestMinutes)
            .putInt("long_rest_unlock_hours", longRestUnlockHours)
            .putInt("reset_hour", resetHour)
            .putInt("reset_minute", resetMinute)
            .putString("current_mode", currentMode)
            .putString("auto_link_mode", autoLinkMode)
            .putBoolean("shared_link_only_enabled", sharedLinkOnlyEnabled)
            .apply()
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

        addButton("하루 기록 리셋 시간 설정 (${String.format("%02d:%02d", resetHour, resetMinute)})") {
            showResetTimeSettings()
        }

        addButton("모드 설정") {
            showModeSettings()
        }

        addButton("자동 연결 설정") {
            showAutoLinkSettings()
        }

        addButton("외부 링크 설정") {
            showSharedLinkSettings()
        }

        addButton("메인 화면으로") {
            showHome()
        }
    }

    private fun showResetTimeSettings() {
        resetScreen()
        addTitle("하루 기록 리셋 시간 설정")

        addText(
            "현재 리셋 시간: ${String.format("%02d:%02d", resetHour, resetMinute)}",
            20f
        )

        addText(
            "설정한 시간이 되면 오늘의 집중 기록과 장시간 휴식 해제 상태가 초기화돼.",
            14f
        )

        addButton("시간 선택") {
            TimePickerDialog(
                this,
                { _, hour, minute ->
                    resetHour = hour
                    resetMinute = minute

                    // 변경한 리셋 시간 기준으로 현재 날짜 기록
                    lastResetDate = getResetCycleDate()

                    prefs.edit()
                        .putString("last_reset_date", lastResetDate)
                        .apply()

                    saveSettings()
                    checkDailyReset()
                    showResetTimeSettings()
                },
                resetHour,
                resetMinute,
                true
            ).show()
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun showTimeSettings() {
        resetScreen()
        addTitle("집중·휴식 시간 설정")

        val focusInput = EditText(this).apply {
            hint = "집중 시간(분)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(focusMinutes.toString())
        }

        val breakInput = EditText(this).apply {
            hint = "짧은 휴식 시간(분)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(breakMinutes.toString())
        }

        val longBreakInput = EditText(this).apply {
            hint = "장시간 휴식 시간(분)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(longRestMinutes.toString())
        }

        val unlockInput = EditText(this).apply {
            hint = "장시간 휴식 해제에 필요한 집중 시간(시간)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(longRestUnlockHours.toString())
        }

        listOf(
            focusInput,
            breakInput,
            longBreakInput,
            unlockInput
        ).forEach {
            styleInput(it)
            rootLayout.addView(it)
        }

        addButton("저장") {
            focusMinutes = focusInput.text.toString().toIntOrNull()
                ?.coerceAtLeast(1) ?: focusMinutes

            breakMinutes = breakInput.text.toString().toIntOrNull()
                ?.coerceAtLeast(1) ?: breakMinutes

            longRestMinutes = longBreakInput.text.toString().toIntOrNull()
                ?.coerceAtLeast(1) ?: longRestMinutes

            longRestUnlockHours = unlockInput.text.toString().toIntOrNull()
                ?.coerceAtLeast(1) ?: longRestUnlockHours

            remainingTime = focusMinutes * 60_000L

            saveSettings()
            saveTimerState()
            showSettings()
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun getInstalledApps(): List<AppEntry> {
        val result = mutableListOf<AppEntry>()

        val packages = packageManager.getInstalledApplications(
            PackageManager.GET_META_DATA
        )

        for (app in packages) {
            val packageName = app.packageName

            if (packageName != applicationContext.packageName) {
                val launchIntent =
                    packageManager.getLaunchIntentForPackage(packageName)

                if (launchIntent != null) {
                    val name = packageManager
                        .getApplicationLabel(app)
                        .toString()

                    result.add(AppEntry(name, packageName))
                }
            }
        }

        return result.sortedBy { it.name.lowercase() }
    }

    private fun saveAppData() {
        prefs.edit()
            .putStringSet("selected_apps", selectedApps.toSet())
            .apply()

        val editor = prefs.edit()

        linkedApps.forEach { (source, targets) ->
            editor.putStringSet(
                "linked_$source",
                targets.toSet()
            )
        }

        editor.apply()
    }

    private fun showAppSettings() {
        resetScreen()
        addTitle("제한할 앱 선택")

        val apps = getInstalledApps()
        val sortedApps = apps.sortedByDescending {
            selectedApps.contains(it.packageName)
        }

        val searchInput = EditText(this).apply {
            hint = "앱 검색"
            styleInput(this)
        }

        rootLayout.addView(searchInput)

        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        rootLayout.addView(listLayout)

        fun refreshList(query: String = "") {
            listLayout.removeAllViews()

            val filtered = sortedApps.filter {
                it.name.contains(query, ignoreCase = true)
            }

            filtered.forEach { app ->
                val checkBox = CheckBox(this).apply {
                    text = app.name
                    setTextColor(lightText)
                    isChecked = selectedApps.contains(app.packageName)

                    setOnCheckedChangeListener { _, checked ->
                        if (checked) {
                            selectedApps.add(app.packageName)
                        } else {
                            selectedApps.remove(app.packageName)
                        }

                        saveAppData()
                    }
                }

                listLayout.addView(checkBox)
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int, count: Int, after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?, start: Int, before: Int, count: Int
            ) {
                refreshList(s.toString())
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        refreshList()

        addButton("저장하고 뒤로") {
            saveAppData()
            showSettings()
        }
    }

    private fun showLinkSettings() {
        resetScreen()
        addTitle("연결 앱 설정")

        val apps = getInstalledApps()

        val sources = apps.filter {
            selectedApps.contains(it.packageName)
        }

        if (sources.isEmpty()) {
            addText("먼저 제한할 앱을 선택해 줘.", 16f)
        } else {
            sources.forEach { source ->
                addButton("${source.name} 연결 설정") {
                    showTargetSelection(source, apps)
                }
            }
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun showTargetSelection(
        source: AppEntry,
        apps: List<AppEntry>
    ) {
        resetScreen()
        addTitle("${source.name} 연결 앱")

        val targets = apps.filter {
            it.packageName != source.packageName &&
                !selectedApps.contains(it.packageName)
        }.sortedByDescending {
            linkedApps[source.packageName]?.contains(it.packageName) == true
        }

        val searchInput = EditText(this).apply {
            hint = "앱 검색"
            styleInput(this)
        }

        rootLayout.addView(searchInput)

        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        rootLayout.addView(listLayout)

        val selected = linkedApps[source.packageName] ?: mutableSetOf()

        fun refresh(query: String = "") {
            listLayout.removeAllViews()

            targets.filter {
                it.name.contains(query, ignoreCase = true)
            }.forEach { app ->
                val checkBox = CheckBox(this).apply {
                    text = app.name
                    setTextColor(lightText)
                    isChecked = selected.contains(app.packageName)

                    setOnCheckedChangeListener { _, checked ->
                        if (checked) {
                            selected.add(app.packageName)
                        } else {
                            selected.remove(app.packageName)
                        }
                    }
                }

                listLayout.addView(checkBox)
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int, count: Int, after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?, start: Int, before: Int, count: Int
            ) {
                refresh(s.toString())
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        refresh()

        addButton("연결 저장") {
            linkedApps[source.packageName] = selected
            saveAppData()
            showLinkSettings()
        }

        addButton("뒤로") {
            showLinkSettings()
        }
    }

    private fun showSavedConnections() {
        resetScreen()
        addTitle("저장된 연결")

        val apps = getInstalledApps()
        val nameMap = apps.associate {
            it.packageName to it.name
        }

        if (linkedApps.isEmpty()) {
            addText("저장된 연결이 없어.", 16f)
        } else {
            linkedApps.forEach { (source, targets) ->
                val sourceName = nameMap[source] ?: source

                addText("$sourceName 연결 앱", 17f)

                if (targets.isEmpty()) {
                    addText("연결된 앱 없음", 14f)
                } else {
                    targets.forEach { target ->
                        addText(
                            "→ ${nameMap[target] ?: target}",
                            14f
                        )
                    }
                }
            }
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
            showModeSettings()
        }

        customModes.forEach { mode ->
            addButton(mode) {
                currentMode = mode
                saveSettings()
                showModeSettings()
            }
        }

        addButton("새 모드 추가") {
            val input = EditText(this).apply {
                hint = "모드 이름"
            }

            AlertDialog.Builder(this)
                .setTitle("새 모드 추가")
                .setView(input)
                .setPositiveButton("추가") { _, _ ->
                    val name = input.text.toString().trim()

                    if (name.isNotEmpty()) {
                        customModes.add(name)

                        prefs.edit()
                            .putStringSet(
                                "custom_modes",
                                customModes.toSet()
                            )
                            .apply()

                        currentMode = name
                        saveSettings()
                    }

                    showModeSettings()
                }
                .setNegativeButton("취소", null)
                .show()
        }

        addButton("현재 모드 삭제") {
            if (currentMode != "기본 모드") {
                customModes.remove(currentMode)
                currentMode = "기본 모드"

                prefs.edit()
                    .putStringSet(
                        "custom_modes",
                        customModes.toSet()
                    )
                    .apply()

                saveSettings()
                showModeSettings()
            }
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun showAutoLinkSettings() {
        resetScreen()
        addTitle("자동 연결 설정")

        addText(
            "현재 설정: ${
                when (autoLinkMode) {
                    "always" -> "항상 활성화"
                    "focus" -> "집중 시간에만"
                    else -> "사용 안 함"
                }
            }",
            17f
        )

        addButton(
            if (autoLinkMode == "always")
                "✓ 항상 활성화"
            else
                "항상 활성화"
        ) {
            autoLinkMode = "always"
            saveSettings()
            showAutoLinkSettings()
        }

        addButton(
            if (autoLinkMode == "focus")
                "✓ 집중 시간에만"
            else
                "집중 시간에만"
        ) {
            autoLinkMode = "focus"
            saveSettings()
            showAutoLinkSettings()
        }

        addButton(
            if (autoLinkMode == "off")
                "✓ 사용 안 함"
            else
                "사용 안 함"
        ) {
            autoLinkMode = "off"
            saveSettings()
            showAutoLinkSettings()
        }

        addButton("뒤로") {
            showSettings()
        }
    }

    private fun showSharedLinkSettings() {
        resetScreen()
        addTitle("외부 링크 설정")

        val checkBox = CheckBox(this).apply {
            text = "받은 링크만 허용"
            setTextColor(lightText)
            isChecked = sharedLinkOnlyEnabled

            setOnCheckedChangeListener { _, checked ->
                sharedLinkOnlyEnabled = checked
                saveSettings()
            }
        }

        rootLayout.addView(checkBox)

        addText(
            "이 기능을 켜면 다른 사람이 보낸 링크 또는 등록한 링크를 확인할 수 있어.",
            14f
        )

        addButton("뒤로") {
            showSettings()
        }
    }

    override fun onBackPressed() {
        if (linkWebView != null) {
            linkWebView = null
            showHome()
        } else {
            showHome()
        }
    }

    override fun onDestroy() {
        resetHandler.removeCallbacks(resetChecker)
        timer?.cancel()
        timer = null
        super.onDestroy()
    }
}
