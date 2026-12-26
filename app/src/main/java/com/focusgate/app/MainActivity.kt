package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {

    private lateinit var layout: LinearLayout
    private lateinit var mode: String
    private val selectedApps = linkedSetOf<String>()

    private var timer: CountDownTimer? = null
    private var timerText: TextView? = null
    private var timerType = "focus"
    private var remainingMs = 0L

    private val prefs by lazy {
        getSharedPreferences("focus_gate", MODE_PRIVATE)
    }

    data class AppInfo(
        val packageName: String,
        val name: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        mode = prefs.getString("mode", "공부 모드") ?: "공부 모드"
        loadSelectedApps()
        showSettings()

        if (prefs.getBoolean("timer_running", false)) {
            timerType = prefs.getString("timer_type", "focus") ?: "focus"
            val endAt = prefs.getLong("timer_end_at", 0L)
            remainingMs = (endAt - System.currentTimeMillis()).coerceAtLeast(0L)

            if (remainingMs > 0L) {
                startCountdown()
            } else {
                finishTimer()
            }
        } else {
            timerType = prefs.getString("timer_type", "focus") ?: "focus"
            remainingMs = prefs.getLong("timer_remaining", getDurationMs())
        }
    }

    private fun loadSelectedApps() {
        selectedApps.clear()
        selectedApps.addAll(
            prefs.getStringSet("blocked_$mode", emptySet()) ?: emptySet()
        )
    }

    private fun saveBlockedApps() {
        prefs.edit()
            .putStringSet("blocked_$mode", selectedApps.toSet())
            .apply()
    }

    private fun setupLayout() {
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(Color.rgb(245, 247, 255))
        }
    }

    private fun addTitle(text: String) {
        layout.addView(TextView(this).apply {
            this.text = text
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(45, 55, 90))
            setPadding(0, 20, 0, 25)
        })
    }

    private fun addButton(text: String, action: () -> Unit) {
        layout.addView(Button(this).apply {
            this.text = text
            setOnClickListener { action() }
        })
    }

    private fun getApps(): List<AppInfo> {
        return packageManager.getInstalledApplications(0)
            .filter {
                it.packageName != packageName &&
                packageManager.getLaunchIntentForPackage(it.packageName) != null
            }
            .map {
                AppInfo(
                    it.packageName,
                    packageManager.getApplicationLabel(it).toString()
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    private fun getAppName(pkg: String): String {
        return try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(pkg, 0)
            ).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    private fun showSettings() {
        setupLayout()
        addTitle("FOCUS GATE")

        layout.addView(TextView(this).apply {
            text = "$mode 설정"
            textSize = 18f
            gravity = Gravity.CENTER
        })

        addButton("제한할 앱 선택") { showBlockedAppList() }
        addButton("연결 앱 설정") { showConnectionSettings() }
        addButton("실행 순서 설정") { showConnectionSettings() }
        addButton("저장된 연결 확인") { showSavedConnections() }
        addButton("집중 시간 설정") { showTimeSettings() }
        addButton("휴식 전환 방식 설정") { showBreakModeSettings() }
        addButton("타이머 시작") { showTimerScreen() }
        addButton("모드 변경") { showModeScreen() }

        setContentView(layout)
    }

    private fun showAppPicker(
        title: String,
        apps: List<AppInfo>,
        initiallySelected: Set<String>,
        onDone: (List<String>) -> Unit
    ) {
        val selected = initiallySelected.toMutableSet()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 10, 20, 10)
        }

        val search = EditText(this).apply {
            hint = "앱 이름 검색"
            setSingleLine(true)
            textSize = 16f
        }

        val count = TextView(this).apply {
            textSize = 14f
            setPadding(0, 8, 0, 8)
        }

        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        scroll.addView(list)

        fun updateList(query: String) {
            list.removeAllViews()

            val filtered = apps.filter {
                it.name.contains(query, ignoreCase = true)
            }

            count.text = "선택한 앱: ${selected.size}개"

            if (filtered.isEmpty()) {
                list.addView(TextView(this).apply {
                    text = "검색 결과가 없습니다."
                    setPadding(8, 20, 8, 20)
                })
            }

            filtered.forEach { app ->
                val check = CheckBox(this).apply {
                    text = app.name
                    textSize = 16f
                    isChecked = selected.contains(app.packageName)

                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selected.add(app.packageName)
                        else selected.remove(app.packageName)
                        count.text = "선택한 앱: ${selected.size}개"
                    }
                }
                list.addView(check)
            }
        }

        search.addTextChangedListener(
            object : android.text.TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?, start: Int, count: Int, after: Int
                ) {}

                override fun onTextChanged(
                    s: CharSequence?, start: Int, before: Int, count: Int
                ) {
                    updateList(s?.toString() ?: "")
                }

                override fun afterTextChanged(s: android.text.Editable?) {}
            }
        )

        container.addView(search)
        container.addView(count)
        container.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        updateList("")

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("선택 완료") { _, _ ->
                onDone(selected.toList())
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showBlockedAppList() {
        showAppPicker(
            "제한할 앱 검색 및 선택",
            getApps(),
            selectedApps
        ) { result ->
            selectedApps.clear()
            selectedApps.addAll(result)
            saveBlockedApps()
            showSettings()
        }
    }

    private fun showConnectionSettings() {
        if (selectedApps.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("먼저 제한할 앱을 선택해 주세요.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val blockedList = selectedApps.toList()

        AlertDialog.Builder(this)
            .setTitle("연결할 제한 앱 선택")
            .setItems(
                blockedList.map { getAppName(it) }.toTypedArray()
            ) { _, which ->
                showLinkedAppList(blockedList[which])
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun linkKey(blocked: String) = "links_${mode}_$blocked"

    private fun getLinked(blocked: String): MutableList<String> {
        return (prefs.getString(linkKey(blocked), "") ?: "")
            .split("|")
            .filter { it.isNotBlank() }
            .toMutableList()
    }

    private fun saveLinked(blocked: String, linked: List<String>) {
        prefs.edit()
            .putString(linkKey(blocked), linked.joinToString("|"))
            .apply()
    }

    private fun showLinkedAppList(blocked: String) {
        val apps = getApps().filter {
            it.packageName != blocked &&
            !selectedApps.contains(it.packageName)
        }

        val linked = getLinked(blocked)

        showAppPicker(
            "${getAppName(blocked)} 연결 앱 검색",
            apps,
            linked.toSet()
        ) { result ->
            saveLinked(blocked, result)
            showOrderSettings(blocked)
        }
    }

    private fun showOrderSettings(blocked: String) {
        val linked = getLinked(blocked)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 10, 20, 10)
        }

        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        scroll.addView(list)

        fun refresh() {
            list.removeAllViews()

            if (linked.isEmpty()) {
                list.addView(TextView(this).apply {
                    text = "연결된 앱이 없습니다."
                    setPadding(8, 20, 8, 20)
                })
            }

            linked.forEachIndexed { index, pkg ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 6, 0, 6)
                }

                val name = TextView(this).apply {
                    text = "${index + 1}. ${getAppName(pkg)}"
                    textSize = 15f
                }

                row.addView(name, LinearLayout.LayoutParams(0, -2, 1f))

                val up = Button(this).apply {
                    text = "↑"
                    isEnabled = index > 0
                    setOnClickListener {
                        val item = linked.removeAt(index)
                        linked.add(index - 1, item)
                        saveLinked(blocked, linked)
                        refresh()
                    }
                }

                val down = Button(this).apply {
                    text = "↓"
                    isEnabled = index < linked.lastIndex
                    setOnClickListener {
                        val item = linked.removeAt(index)
                        linked.add(index + 1, item)
                        saveLinked(blocked, linked)
                        refresh()
                    }
                }

                row.addView(up)
                row.addView(down)
                list.addView(row)
            }
        }

        refresh()

        container.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        AlertDialog.Builder(this)
            .setTitle("${getAppName(blocked)} 실행 순서")
            .setView(container)
            .setPositiveButton("완료", null)
            .setNeutralButton("앱 추가 / 삭제") { _, _ ->
                showLinkedAppList(blocked)
            }
            .setNegativeButton("실행 방식") { _, _ ->
                showExecutionMode(blocked)
            }
            .show()
    }

    private fun showExecutionMode(blocked: String) {
        val key = "order_${mode}_$blocked"
        val current = prefs.getInt(key, 0)

        val options = arrayOf("등록한 순서대로", "랜덤하게")

        AlertDialog.Builder(this)
            .setTitle("앱 실행 방식")
            .setSingleChoiceItems(options, current) { dialog, which ->
                prefs.edit().putInt(key, which).apply()
                dialog.dismiss()
                showOrderSettings(blocked)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showSavedConnections() {
        val message = StringBuilder()

        for (blocked in selectedApps) {
            message.append(getAppName(blocked)).append("\n")
            val linked = getLinked(blocked)

            if (linked.isEmpty()) {
                message.append("  연결 앱 없음\n")
            } else {
                linked.forEachIndexed { index, pkg ->
                    message.append("${index + 1}. ")
                        .append(getAppName(pkg)).append("\n")
                }
            }

            val random = prefs.getInt("order_${mode}_$blocked", 0)
            message.append(
                if (random == 1) "실행 방식: 랜덤\n\n"
                else "실행 방식: 등록 순서\n\n"
            )
        }

        AlertDialog.Builder(this)
            .setTitle("저장된 연결")
            .setMessage(
                if (message.isEmpty()) "저장된 연결이 없습니다."
                else message.toString()
            )
            .setPositiveButton("확인", null)
            .show()
    }

    private fun focusKey() = "focus_minutes_$mode"
    private fun breakKey() = "break_minutes_$mode"

    private fun getFocusMinutes(): Int {
        val default = if (mode == "업무 모드") 90 else 50
        return prefs.getInt(focusKey(), default)
    }

    private fun getBreakMinutes(): Int {
        return prefs.getInt(breakKey(), 10)
    }

    private fun showTimeSettings() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 10, 24, 10)
        }

        val focusLabel = TextView(this).apply {
            text = "집중 시간 (분)"
            textSize = 16f
        }

        val focusPicker = NumberPicker(this).apply {
            minValue = 1
            maxValue = 240
            value = getFocusMinutes()
        }

        val breakLabel = TextView(this).apply {
            text = "휴식 시간 (분)"
            textSize = 16f
        }

        val breakPicker = NumberPicker(this).apply {
            minValue = 1
            maxValue = 60
            value = getBreakMinutes()
        }

        container.addView(focusLabel)
        container.addView(focusPicker)
        container.addView(breakLabel)
        container.addView(breakPicker)

        AlertDialog.Builder(this)
            .setTitle("$mode 시간 설정")
            .setView(container)
            .setPositiveButton("저장") { _, _ ->
                prefs.edit()
                    .putInt(focusKey(), focusPicker.value)
                    .putInt(breakKey(), breakPicker.value)
                    .apply()

                Toast.makeText(this, "시간 설정 저장 완료", Toast.LENGTH_SHORT).show()
                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // 자동 / 수동 휴식 전환
    private fun breakModeKey() = "break_auto_$mode"

    private fun isAutoBreak(): Boolean {
        return prefs.getBoolean(breakModeKey(), false)
    }

    private fun showBreakModeSettings() {
        val options = arrayOf(
            "수동 전환",
            "자동 전환"
        )

        val current = if (isAutoBreak()) 1 else 0

        AlertDialog.Builder(this)
            .setTitle("휴식 전환 방식")
            .setSingleChoiceItems(options, current) { dialog, which ->
                prefs.edit()
                    .putBoolean(breakModeKey(), which == 1)
                    .apply()

                dialog.dismiss()

                Toast.makeText(
                    this,
                    if (which == 1) "자동 전환으로 설정했어요."
                    else "수동 전환으로 설정했어요.",
                    Toast.LENGTH_SHORT
                ).show()

                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showTimerScreen() {
        setupLayout()
        addTitle("FOCUS TIMER")

        val typeName = if (timerType == "focus") "집중 시간" else "휴식 시간"

        layout.addView(TextView(this).apply {
            text = "$mode · $typeName"
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 20)
        })

        timerText = TextView(this).apply {
            textSize = 42f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(45, 55, 90))
            setPadding(0, 30, 0, 30)
        }

        layout.addView(timerText)
        updateTimerText()

        addButton("집중 타이머") {
            changeTimerType("focus")
        }

        addButton("휴식 타이머") {
            changeTimerType("break")
        }

        addButton(
            if (prefs.getBoolean("timer_running", false)) "일시정지"
            else "시작"
        ) {
            if (prefs.getBoolean("timer_running", false)) {
                pauseTimer()
            } else {
                startTimer()
            }
            showTimerScreen()
        }

        addButton("초기화") {
            resetTimer()
            showTimerScreen()
        }

        addButton("시간 설정") {
            showTimeSettings()
        }

        addButton("휴식 전환 방식 설정") {
            showBreakModeSettings()
        }

        addButton("메인 화면") {
            showSettings()
        }

        setContentView(layout)
    }

    private fun getDurationMs(): Long {
        val minutes = if (timerType == "focus") {
            getFocusMinutes()
        } else {
            getBreakMinutes()
        }

        return minutes * 60_000L
    }

    private fun changeTimerType(type: String) {
        timer?.cancel()
        timer = null

        timerType = type
        remainingMs = getDurationMs()

        prefs.edit()
            .putString("timer_type", timerType)
            .putLong("timer_remaining", remainingMs)
            .putBoolean("timer_running", false)
            .apply()

        showTimerScreen()
    }

    private fun startTimer() {
        if (remainingMs <= 0L) {
            remainingMs = getDurationMs()
        }

        if (remainingMs <= 0L) return

        startCountdown()
    }

    private fun startCountdown() {
        timer?.cancel()

        val endAt = System.currentTimeMillis() + remainingMs

        prefs.edit()
            .putString("timer_type", timerType)
            .putLong("timer_end_at", endAt)
            .putBoolean("timer_running", true)
            .apply()

        timer = object : CountDownTimer(remainingMs, 1000L) {

            override fun onTick(millisUntilFinished: Long) {
                remainingMs = millisUntilFinished

                prefs.edit()
                    .putLong("timer_remaining", remainingMs)
                    .apply()

                updateTimerText()
            }

            override fun onFinish() {
                finishTimer()
            }
        }.start()
    }

    private fun finishTimer() {
        timer?.cancel()
        timer = null
        remainingMs = 0L

        prefs.edit()
            .putLong("timer_remaining", 0L)
            .putBoolean("timer_running", false)
            .apply()

        updateTimerText()

        if (isAutoBreak()) {
            timerType = if (timerType == "focus") "break" else "focus"
            remainingMs = getDurationMs()

            prefs.edit()
                .putString("timer_type", timerType)
                .putLong("timer_remaining", remainingMs)
                .apply()

            Toast.makeText(
                this,
                if (timerType == "break") "집중 종료! 휴식을 시작합니다."
                else "휴식 종료! 집중을 시작합니다.",
                Toast.LENGTH_LONG
            ).show()

            startCountdown()
            showTimerScreen()
        } else {
            Toast.makeText(
                this,
                if (timerType == "focus") "집중 시간이 끝났어요! 휴식 타이머를 직접 시작해 주세요."
                else "휴식 시간이 끝났어요! 집중 타이머를 직접 시작해 주세요.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun pauseTimer() {
        val endAt = prefs.getLong("timer_end_at", 0L)
        remainingMs = (endAt - System.currentTimeMillis()).coerceAtLeast(0L)

        timer?.cancel()
        timer = null

        prefs.edit()
            .putLong("timer_remaining", remainingMs)
            .putBoolean("timer_running", false)
            .apply()
    }

    private fun resetTimer() {
        timer?.cancel()
        timer = null

        remainingMs = getDurationMs()

        prefs.edit()
            .putLong("timer_remaining", remainingMs)
            .putBoolean("timer_running", false)
            .apply()
    }

    private fun updateTimerText() {
        val totalSeconds = (remainingMs / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L

        timerText?.text = String.format("%02d:%02d", minutes, seconds)
    }

    private fun showModeScreen() {
        setupLayout()
        addTitle("모드 선택")

        val modes = arrayOf(
            "공부 모드",
            "업무 모드",
            "자유 모드",
            "사용자 지정"
        )

        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            modes
        )

        layout.addView(spinner)

        addButton("선택 완료") {
            mode = spinner.selectedItem.toString()
            prefs.edit().putString("mode", mode).apply()
            loadSelectedApps()
            showSettings()
        }

        setContentView(layout)
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        showSettings()
    }
}
