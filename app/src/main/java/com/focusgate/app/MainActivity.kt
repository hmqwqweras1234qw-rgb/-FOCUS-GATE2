package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import android.text.Editable
import android.text.TextWatcher

class MainActivity : Activity() {

    private lateinit var layout: LinearLayout
    private lateinit var mode: String

    private val selectedApps = linkedSetOf<String>()
    private val linkedApps = linkedMapOf<String, MutableList<String>>()

    private var timer: CountDownTimer? = null
    private var timerType = "focus"
    private var remainingMs = 25 * 60 * 1000L
    private var isRunning = false

    private var timerText: TextView? = null

    private val prefs by lazy {
        getSharedPreferences("focus_gate", MODE_PRIVATE)
    }

    private val fixedModes = listOf(
        "공부 모드",
        "업무 모드",
        "자유 모드"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        mode = prefs.getString("mode", "공부 모드") ?: "공부 모드"

        loadSelectedApps()
        loadLinkedApps()

        timerType = prefs.getString("timer_type", "focus") ?: "focus"

        remainingMs = prefs.getLong(
            "timer_remaining",
            getDurationMs()
        )

        isRunning = prefs.getBoolean("timer_running", false)

        showSettings()

        if (isRunning) {
            startCountdown()
            showTimerScreen()
        }
    }

    private fun createLayout() {
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(30, 30, 30, 30)
            setBackgroundColor(Color.WHITE)
        }

        setContentView(layout)
    }

    private fun addTitle(text: String) {
        layout.addView(TextView(this).apply {
            this.text = text
            textSize = 24f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            setPadding(0, 15, 0, 25)
        })
    }

    private fun addButton(text: String, action: () -> Unit) {
        layout.addView(Button(this).apply {
            this.text = text
            textSize = 16f
            setOnClickListener { action() }

            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )

            params.setMargins(0, 6, 0, 6)
            layoutParams = params
        })
    }

    private fun loadSelectedApps() {
        selectedApps.clear()

        val saved = prefs.getStringSet(
            "selected_$mode",
            emptySet()
        ) ?: emptySet()

        selectedApps.addAll(saved)
    }

    private fun saveSelectedApps() {
        prefs.edit()
            .putStringSet("selected_$mode", selectedApps.toSet())
            .apply()
    }

    private fun getDurationMs(): Long {
        return if (timerType == "focus") {
            prefs.getLong("focus_duration_$mode", 25L) * 60 * 1000
        } else {
            prefs.getLong("break_duration_$mode", 5L) * 60 * 1000
        }
    }    private fun showSettings() {
        createLayout()
        addTitle("FOCUS GATE")

        layout.addView(TextView(this).apply {
            text = "현재 모드: $mode"
            textSize = 18f
            setTextColor(Color.DKGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 15)
        })

        addButton("제한할 앱 선택") {
            showAppPicker()
        }

        addButton("연결 앱 설정") {
            showLinkedAppSettings()
        }

        addButton("실행 순서 설정") {
            showLinkedOrderSettings()
        }

        addButton("저장된 연결 확인") {
            showSavedConnections()
        }

        addButton("집중 시간 설정") {
            showDurationSettings("focus")
        }

        addButton("휴식 시간 설정") {
            showDurationSettings("break")
        }

        addButton("휴식 전환 방식 설정") {
            showBreakModeSettings()
        }

        addButton("타이머 시작") {
            if (remainingMs <= 0L) {
                remainingMs = getDurationMs()
            }
            showTimerScreen()
        }

        addButton("모드 변경") {
            showModeScreen()
        }
private fun showAutoLinkModeSettings() {
    val options = arrayOf(
        "항상 작동",
        "집중 모드에서만 작동",
        "사용 안 함"
    )

    val values = arrayOf("always", "focus", "off")
    val current = prefs.getString("auto_link_mode", "always")
    val selected = values.indexOf(current).coerceAtLeast(0)

    AlertDialog.Builder(this)
        .setTitle("자동 연결 작동 방식")
        .setSingleChoiceItems(options, selected) { dialog, which ->
            prefs.edit()
                .putString("auto_link_mode", values[which])
                .apply()

            dialog.dismiss()
        }
        .setNegativeButton("취소", null)
        .show()
}

    }m
    private fun showAppPicker() {
        val apps = packageManager.getInstalledApplications(0)
            .filter {
                packageManager.getLaunchIntentForPackage(it.packageName) != null
            }
            .sortedBy {
                packageManager.getApplicationLabel(it).toString()
            }

        val appNames = apps.map {
            packageManager.getApplicationLabel(it).toString()
        }

        val packageNames = apps.map {
            it.packageName
        }

        val checked = BooleanArray(apps.size) { index ->
            selectedApps.contains(packageNames[index])
        }

        val searchBox = EditText(this).apply {
            hint = "앱 검색"
            setPadding(25, 20, 25, 20)
        }

        val listView = ListView(this)
        val visibleIndices = mutableListOf<Int>()

        fun refreshList(query: String) {
            visibleIndices.clear()

            apps.indices.forEach { index ->
                if (appNames[index].contains(query, ignoreCase = true)) {
                    visibleIndices.add(index)
                }
            }

            listView.adapter = object : ArrayAdapter<Int>(
                this,
                android.R.layout.simple_list_item_multiple_choice,
                visibleIndices
            ) {
                override fun getView(
                    position: Int,
                    convertView: View?,
                    parent: android.view.ViewGroup
                ): View {
                    val index = getItem(position)!!
                    val view = super.getView(
                        position,
                        convertView,
                        parent
                    ) as CheckedTextView

                    view.text = appNames[index]
                    view.isChecked = checked[index]
                    return view
                }
            }

            visibleIndices.forEachIndexed { position, index ->
                listView.setItemChecked(position, checked[index])
            }
        }

        listView.choiceMode = ListView.CHOICE_MODE_MULTIPLE
        refreshList("")

        searchBox.addTextChangedListener(object : TextWatcher {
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

        listView.setOnItemClickListener { _, _, position, _ ->
            val index = visibleIndices[position]
            checked[index] = listView.isItemChecked(position)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(searchBox)
            addView(
                listView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    650
                )
            )
        }

        AlertDialog.Builder(this)
            .setTitle("제한할 앱 선택")
            .setView(container)
            .setPositiveButton("확인") { _, _ ->
                selectedApps.clear()

                apps.indices.forEach { index ->
                    if (checked[index]) {
                        selectedApps.add(packageNames[index])
                    }
                }

                saveSelectedApps()
                loadLinkedApps()
                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }    private fun showLinkedAppSettings() {
        if (selectedApps.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("먼저 제한할 앱을 선택해 줘.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val selectedList = selectedApps.toList()

        val names = selectedList.map { packageName ->
            try {
                val info = packageManager.getApplicationInfo(packageName, 0)
                packageManager.getApplicationLabel(info).toString()
            } catch (e: Exception) {
                packageName
            }
        }

        AlertDialog.Builder(this)
            .setTitle("연결할 앱을 설정할 앱 선택")
            .setItems(names.toTypedArray()) { _, which ->
                showLinkedAppPicker(selectedList[which])
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showLinkedAppPicker(targetPackage: String) {
        val apps = packageManager.getInstalledApplications(0)
            .filter {
                packageManager.getLaunchIntentForPackage(it.packageName) != null &&
                    it.packageName != targetPackage
            }
            .sortedBy {
                packageManager.getApplicationLabel(it).toString()
            }

        val names = apps.map {
            packageManager.getApplicationLabel(it).toString()
        }

        val packages = apps.map {
            it.packageName
        }

        val current = linkedApps[targetPackage] ?: mutableListOf()

        val checked = BooleanArray(apps.size) { index ->
            current.contains(packages[index])
        }

        val searchBox = EditText(this).apply {
            hint = "연결할 앱 검색"
            setPadding(25, 20, 25, 20)
        }

        val listView = ListView(this)
        val visibleIndices = mutableListOf<Int>()

        fun refreshList(query: String) {
            visibleIndices.clear()

            apps.indices.forEach { index ->
                if (names[index].contains(query, ignoreCase = true)) {
                    visibleIndices.add(index)
                }
            }

            listView.adapter = object : ArrayAdapter<Int>(
                this,
                android.R.layout.simple_list_item_multiple_choice,
                visibleIndices
            ) {
                override fun getView(
                    position: Int,
                    convertView: View?,
                    parent: android.view.ViewGroup
                ): View {
                    val index = getItem(position)!!
                    val view = super.getView(
                        position,
                        convertView,
                        parent
                    ) as CheckedTextView

                    view.text = names[index]
                    view.isChecked = checked[index]
                    return view
                }
            }

            visibleIndices.forEachIndexed { position, index ->
                listView.setItemChecked(position, checked[index])
            }
        }

        listView.choiceMode = ListView.CHOICE_MODE_MULTIPLE
        refreshList("")

        searchBox.addTextChangedListener(object : TextWatcher {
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

        listView.setOnItemClickListener { _, _, position, _ ->
            val index = visibleIndices[position]
            checked[index] = listView.isItemChecked(position)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(searchBox)
            addView(
                listView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    650
                )
            )
        }

        AlertDialog.Builder(this)
            .setTitle("연결 앱 선택")
            .setView(container)
            .setPositiveButton("저장") { _, _ ->
                val result = mutableListOf<String>()

                apps.indices.forEach { index ->
                    if (checked[index]) {
                        result.add(packages[index])
                    }
                }

                linkedApps[targetPackage] = result
                saveLinkedApps()
                showLinkedAppSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun saveLinkedApps() {
        val editor = prefs.edit()

        linkedApps.forEach { (target, linked) ->
            editor.putString(
                "linked_${mode}_$target",
                linked.joinToString("|")
            )
        }

        editor.apply()
    }

    private fun loadLinkedApps() {
        linkedApps.clear()

        selectedApps.forEach { target ->
            val saved = prefs.getString(
                "linked_${mode}_$target",
                ""
            ) ?: ""

            if (saved.isNotBlank()) {
                linkedApps[target] = saved
                    .split("|")
                    .filter { it.isNotBlank() }
                    .toMutableList()
            }
        }
    }

    private fun showLinkedOrderSettings() {
        if (selectedApps.isEmpty()) {
            Toast.makeText(
                this,
                "먼저 제한할 앱을 선택해 줘.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val selectedList = selectedApps.toList()

        val names = selectedList.map { packageName ->
            try {
                val info = packageManager.getApplicationInfo(packageName, 0)
                packageManager.getApplicationLabel(info).toString()
            } catch (e: Exception) {
                packageName
            }
        }

        AlertDialog.Builder(this)
            .setTitle("실행 순서를 설정할 앱 선택")
            .setItems(names.toTypedArray()) { _, which ->
                showOrderForApp(selectedList[which])
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showOrderForApp(targetPackage: String) {
        val order = (linkedApps[targetPackage] ?: mutableListOf()).toMutableList()

        if (order.isEmpty()) {
            Toast.makeText(
                this,
                "먼저 연결 앱을 설정해 줘.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        fun appName(packageName: String): String {
            return try {
                val info = packageManager.getApplicationInfo(packageName, 0)
                packageManager.getApplicationLabel(info).toString()
            } catch (e: Exception) {
                packageName
            }
        }

        val names = order.map { appName(it) }

        AlertDialog.Builder(this)
            .setTitle("실행 순서")
            .setItems(names.toTypedArray()) { _, which ->
                val options = arrayOf("위로 이동", "아래로 이동")

                AlertDialog.Builder(this)
                    .setTitle(names[which])
                    .setItems(options) { _, action ->
                        when (action) {
                            0 -> if (which > 0) {
                                val item = order.removeAt(which)
                                order.add(which - 1, item)
                            }
                            1 -> if (which < order.lastIndex) {
                                val item = order.removeAt(which)
                                order.add(which + 1, item)
                            }
                        }

                        linkedApps[targetPackage] = order
                        saveLinkedApps()
                        showOrderForApp(targetPackage)
                    }
                    .show()
            }
            .setPositiveButton("완료") { _, _ ->
                linkedApps[targetPackage] = order
                saveLinkedApps()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showSavedConnections() {
        val message = StringBuilder()

        selectedApps.forEach { target ->
            val targetName = try {
                val info = packageManager.getApplicationInfo(target, 0)
                packageManager.getApplicationLabel(info).toString()
            } catch (e: Exception) {
                target
            }

            message.append("■ $targetName\n")

            val linked = linkedApps[target] ?: emptyList<String>()

            if (linked.isEmpty()) {
                message.append("  연결된 앱 없음\n\n")
            } else {
                linked.forEachIndexed { index, packageName ->
                    val appName = try {
                        val info = packageManager.getApplicationInfo(packageName, 0)
                        packageManager.getApplicationLabel(info).toString()
                    } catch (e: Exception) {
                        packageName
                    }

                    message.append("  ${index + 1}. $appName\n")
                }

                message.append("\n")
            }
        }

        AlertDialog.Builder(this)
            .setTitle("저장된 연결")
            .setMessage(
                if (message.isEmpty()) "저장된 연결이 없어."
                else message.toString()
            )
            .setPositiveButton("확인", null)
            .show()
    }    private fun showDurationSettings(type: String) {
        val key = if (type == "focus") {
            "focus_duration_$mode"
        } else {
            "break_duration_$mode"
        }

        val defaultValue = if (type == "focus") 25L else 5L
        val currentValue = prefs.getLong(key, defaultValue)

        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(currentValue.toString())
            hint = "분 단위로 입력"
        }

        AlertDialog.Builder(this)
            .setTitle(
                if (type == "focus") "집중 시간 설정" else "휴식 시간 설정"
            )
            .setMessage("시간을 분 단위로 입력해 줘.")
            .setView(input)
            .setPositiveButton("저장") { _, _ ->
                val value = input.text.toString().toLongOrNull()

                if (value != null && value > 0) {
                    prefs.edit().putLong(key, value).apply()

                    if (timerType == type && !isRunning) {
                        remainingMs = getDurationMs()
                    }

                    Toast.makeText(
                        this,
                        "저장했어.",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        this,
                        "1분 이상 입력해 줘.",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                showSettings()
            }
            .setNegativeButton("취소") { _, _ ->
                showSettings()
            }
            .show()
    }

    private fun showBreakModeSettings() {
        val current = prefs.getBoolean("auto_break_$mode", true)

        val choices = arrayOf(
            "자동 전환",
            "수동 전환"
        )

        AlertDialog.Builder(this)
            .setTitle("집중과 휴식 전환 방식")
            .setSingleChoiceItems(
                choices,
                if (current) 0 else 1
            ) { dialog, which ->
                prefs.edit()
                    .putBoolean("auto_break_$mode", which == 0)
                    .apply()

                dialog.dismiss()
                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showTimerScreen() {
        createLayout()
        addTitle(if (timerType == "focus") "집중 시간" else "휴식 시간")

        timerText = TextView(this).apply {
            textSize = 42f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 30)
        }

        layout.addView(timerText)
        updateTimerText()

        addButton(if (isRunning) "일시 정지" else "시작") {
            if (isRunning) {
                pauseTimer()
            } else {
                startTimer()
            }
            showTimerScreen()
        }

        addButton("시간 초기화") {
            resetTimer()
            showTimerScreen()
        }

        addButton("집중 / 휴식 전환") {
            timer?.cancel()
            timer = null
            isRunning = false

            timerType = if (timerType == "focus") "break" else "focus"
            remainingMs = getDurationMs()

            saveTimerState()
            showTimerScreen()
        }

        addButton("메인 화면") {
            showSettings()
        }
    }

    private fun updateTimerText() {
        val minutes = remainingMs / 1000 / 60
        val seconds = (remainingMs / 1000) % 60

        timerText?.text = String.format(
            "%02d:%02d",
            minutes,
            seconds
        )
    }

    private fun startTimer() {
        if (remainingMs <= 0L) {
            remainingMs = getDurationMs()
        }

        startCountdown()
    }

    private fun startCountdown() {
        timer?.cancel()

        isRunning = true
        saveTimerState()

        timer = object : CountDownTimer(remainingMs, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                remainingMs = millisUntilFinished
                updateTimerText()
                saveTimerState()
            }

            override fun onFinish() {
                remainingMs = 0L
                isRunning = false
                timer = null
                saveTimerState()
                finishTimer()
            }
        }.start()
    }

    private fun pauseTimer() {
        timer?.cancel()
        timer = null
        isRunning = false
        saveTimerState()
    }

    private fun resetTimer() {
        timer?.cancel()
        timer = null

        isRunning = false
        remainingMs = getDurationMs()

        saveTimerState()
    }

    private fun finishTimer() {
        val autoBreak = prefs.getBoolean("auto_break_$mode", true)

        if (autoBreak) {
            timerType = if (timerType == "focus") "break" else "focus"
            remainingMs = getDurationMs()

            saveTimerState()
            showTimerScreen()
            startCountdown()
        } else {
            remainingMs = 0L
            saveTimerState()

            AlertDialog.Builder(this)
                .setTitle("시간 종료")
                .setMessage(
                    if (timerType == "focus") {
                        "집중 시간이 끝났어!"
                    } else {
                        "휴식 시간이 끝났어!"
                    }
                )
                .setPositiveButton("확인") { _, _ ->
                    showTimerScreen()
                }
                .show()
        }
    }

    private fun saveTimerState() {
        prefs.edit()
            .putString("timer_type", timerType)
            .putLong("timer_remaining", remainingMs)
            .putBoolean("timer_running", isRunning)
            .apply()
    }    private fun getCustomModes(): MutableSet<String> {
        return prefs.getStringSet(
            "custom_modes",
            emptySet()
        )?.toMutableSet() ?: mutableSetOf()
    }

    private fun showModeScreen() {
        val customModes = getCustomModes().sorted()

        val choices = fixedModes +
            customModes +
            listOf("+ 사용자 지정 모드 만들기")

        AlertDialog.Builder(this)
            .setTitle("모드 선택")
            .setItems(choices.toTypedArray()) { _, which ->
                if (which < fixedModes.size) {
                    changeMode(fixedModes[which])
                } else if (which < fixedModes.size + customModes.size) {
                    changeMode(customModes[which - fixedModes.size])
                } else {
                    showCreateCustomMode()
                }
            }
            .setNegativeButton("취소") { _, _ ->
                showSettings()
            }
            .show()
    }

    private fun showCreateCustomMode() {
        val input = EditText(this).apply {
            hint = "예: 영어 공부, 독서, 자격증"
            setSingleLine(true)
        }

        AlertDialog.Builder(this)
            .setTitle("새 사용자 지정 모드")
            .setMessage("원하는 모드 이름을 입력해 줘.")
            .setView(input)
            .setPositiveButton("만들기") { _, _ ->
                val name = input.text.toString().trim()

                if (name.isBlank()) {
                    Toast.makeText(
                        this,
                        "모드 이름을 입력해 줘.",
                        Toast.LENGTH_SHORT
                    ).show()
                    showCreateCustomMode()
                } else {
                    val customModes = getCustomModes()
                    customModes.add(name)

                    prefs.edit()
                        .putStringSet("custom_modes", customModes)
                        .apply()

                    changeMode(name)
                }
            }
            .setNegativeButton("취소") { _, _ ->
                showModeScreen()
            }
            .show()
    }

    private fun changeMode(newMode: String) {
        timer?.cancel()
        timer = null
        isRunning = false

        mode = newMode

        prefs.edit()
            .putString("mode", mode)
            .putBoolean("timer_running", false)
            .apply()

        timerType = "focus"
        remainingMs = getDurationMs()

        saveTimerState()
        loadSelectedApps()
        loadLinkedApps()

        showSettings()
    }

    override fun onBackPressed() {
        if (isRunning) {
            pauseTimer()
        }

        showSettings()
    }
}
