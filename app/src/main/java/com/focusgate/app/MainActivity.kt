package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ApplicationInfo
import android.text.TextWatcher
import android.text.Editable

class MainActivity : Activity() {

    private lateinit var layout: LinearLayout
    private lateinit var prefs: SharedPreferences

    private val selectedApps = linkedSetOf<String>()
    private val linkedApps = linkedMapOf<String, MutableList<String>>()
    private val customModes = linkedSetOf<String>()

    private var timer: CountDownTimer? = null
    private var remainingTime = 0L
    private var isRunning = false
    private var isFocus = true

    private var focusMinutes = 25
    private var breakMinutes = 5
    private var currentMode = "기본 모드"
    private var autoLinkMode = "always"

    private var timerDisplay: TextView? = null

    private val navy = Color.rgb(23, 36, 49)
    private val sky = Color.rgb(131, 213, 242)
    private val lightText = Color.rgb(234, 248, 255)
    private val mutedText = Color.rgb(169, 200, 216)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences("focus_gate", MODE_PRIVATE)

        loadSettings()

        remainingTime = prefs.getLong("remaining_time", 0L)
        isFocus = prefs.getBoolean("is_focus", true)

        layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(32, 32, 32, 32)
        layout.setBackgroundColor(navy)

        setContentView(layout)
        showHome()

        // 앱을 다시 열었을 때 실행 중이던 타이머는
        // 일시정지 상태로 복원
        isRunning = false
        saveTimerState()
    }

    // 설정 불러오기

    private fun loadSettings() {
        focusMinutes = prefs.getInt("focus_minutes", 25)
        breakMinutes = prefs.getInt("break_minutes", 5)

        currentMode = prefs.getString(
            "current_mode", "기본 모드"
        ) ?: "기본 모드"

        autoLinkMode = prefs.getString(
            "auto_link_mode", "always"
        ) ?: "always"

        selectedApps.clear()
        selectedApps.addAll(
            prefs.getStringSet("selected_apps", emptySet()) ?: emptySet()
        )

        loadLinkedApps()
    }

    // 설정 저장하기

    private fun saveSettings() {
        prefs.edit()
            .putInt("focus_minutes", focusMinutes)
            .putInt("break_minutes", breakMinutes)
            .putString("current_mode", currentMode)
            .putString("auto_link_mode", autoLinkMode)
            .putStringSet("selected_apps", selectedApps.toSet())
            .apply()
    }

    // 연결 앱 불러오기

    private fun loadLinkedApps() {
        linkedApps.clear()

        val keys = prefs.getStringSet(
            "linked_keys", emptySet()
        ) ?: emptySet()

        for (key in keys) {
            val apps = prefs.getStringSet(
                "linked_$key", emptySet()
            ) ?: emptySet()

            linkedApps[key] = apps.toMutableList()
        }
    }

    // 연결 앱 저장하기

    private fun saveLinkedApps() {
        val editor = prefs.edit()

        val oldKeys = prefs.getStringSet(
            "linked_keys", emptySet()
        ) ?: emptySet()

        for (key in oldKeys) {
            editor.remove("linked_$key")
        }

        editor.putStringSet(
            "linked_keys", linkedApps.keys.toSet()
        )

        for ((key, apps) in linkedApps) {
            editor.putStringSet(
                "linked_$key", apps.toSet()
            )
        }

        editor.apply()
    }

    // 공통 화면 초기화

    private fun resetScreen() {
        layout.removeAllViews()
        layout.setBackgroundColor(navy)
        timerDisplay = null
    }

    // 제목

    private fun addTitle(value: String) {
        val title = TextView(this)
        title.text = value
        title.textSize = 26f
        title.setTextColor(lightText)
        title.gravity = Gravity.CENTER
        title.setTypeface(
            null,
            android.graphics.Typeface.BOLD
        )
        title.setPadding(0, 20, 0, 30)

        layout.addView(title)
    }

    // 일반 글자

    private fun addText(
        value: String,
        size: Float = 16f
    ) {
        val text = TextView(this)
        text.text = value
        text.textSize = size
        text.setTextColor(mutedText)
        text.setPadding(4, 12, 4, 12)

        layout.addView(text)
    }

    // 하늘색 버튼

    private fun addButton(
        value: String,
        action: () -> Unit
    ): Button {
        val button = Button(this)

        button.text = value
        button.textSize = 16f
        button.setTextColor(navy)

        button.setBackgroundTintList(
            android.content.res.ColorStateList.valueOf(sky)
        )

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 8, 0, 8)

        layout.addView(button, params)

        button.setOnClickListener {
            action()
        }

        return button
    }

    // 메인 화면

    private fun showHome() {
        resetScreen()

        addTitle("FOCUS GATE")

        addText(
            if (isFocus) "FOCUS TIME" else "BREAK TIME",
            15f
        )

        val timerText = TextView(this)

        timerText.textSize = 54f
        timerText.gravity = Gravity.CENTER
        timerText.setTextColor(lightText)
        timerText.setPadding(0, 35, 0, 35)

        layout.addView(
            timerText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                180
            )
        )

        timerDisplay = timerText
        updateTimerText(timerText)

        addButton(
            if (isRunning) "일시정지" else "시작"
        ) {
            if (isRunning) {
                timer?.cancel()
                isRunning = false
                saveTimerState()
                showHome()
            } else {
                if (remainingTime <= 0L) {
                    remainingTime = getDuration()
                }

                isRunning = true
                showHome()
                startCountdown()
            }
        }

        addButton("⚙ 설정") {
            showSettings()
        }
    }

    // 설정 화면

    private fun showSettings() {
        resetScreen()

        addTitle("설정")

        addText("현재 모드: $currentMode")
        addText("집중 시간: ${focusMinutes}분")
        addText("휴식 시간: ${breakMinutes}분")

        addButton("제한할 앱 선택") {
            showAppSettings()
        }

        addButton("연결 앱 설정") {
            showLinkSettings()
        }

        addButton("저장된 연결 확인") {
            showSavedConnections()
        }

        addButton("시간 설정") {
            showTimeSettings()
        }

        addButton("모드 설정") {
            showModeSettings()
        }

        addButton("자동 연결 방식") {
            showAutoLinkModeSettings()
        }

        addButton("메인 화면으로") {
            showHome()
        }
    }
    // 제한 앱 선택

    private fun showAppSettings() {
        showSearchableAppPicker(
            "제한할 앱 선택",
            selectedApps.toMutableSet()
        ) { result ->

            selectedApps.clear()
            selectedApps.addAll(result)

            linkedApps.keys.retainAll(selectedApps)

            saveSettings()
            saveLinkedApps()
            showSettings()
        }
    }

    // 연결 앱 설정

    private fun showLinkSettings() {
        val apps = selectedApps.toList()

        if (apps.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("먼저 제한할 앱을 선택해 줘.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val labels = apps.map {
            getAppName(it)
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("연결할 제한 앱 선택")
            .setItems(labels) { _, which ->
                showLinkedAppPicker(apps[which])
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showLinkedAppPicker(sourceApp: String) {
        val current = linkedApps[sourceApp]?.toMutableSet()
            ?: mutableSetOf()

        showSearchableAppPicker(
            "연결 앱 선택",
            current,
            excluded = setOf(sourceApp)
        ) { result ->

            linkedApps[sourceApp] = result.toMutableList()

            saveLinkedApps()
            showSettings()
        }
    }

    // 앱 검색 및 선택
    // 선택된 앱은 맨 위에 표시

    private fun showSearchableAppPicker(
        title: String,
        initialSelection: MutableSet<String>,
        excluded: Set<String> = emptySet(),
        onDone: (Set<String>) -> Unit
    ) {
        val pm = packageManager

        val apps = pm.getInstalledApplications(
            PackageManager.GET_META_DATA
        ).filter {
            it.packageName != packageName &&
            it.packageName !in excluded &&
            pm.getLaunchIntentForPackage(it.packageName) != null
        }.sortedBy {
            getAppName(it.packageName).lowercase()
        }

        val selected = initialSelection.toMutableSet()

        val search = EditText(this)
        search.hint = "앱 이름 검색"
        search.setSingleLine(true)
        search.setTextColor(navy)
        search.setHintTextColor(Color.GRAY)

        val list = ListView(this)
        list.choiceMode = ListView.CHOICE_MODE_MULTIPLE
        list.setBackgroundColor(Color.WHITE)

        val adapter = ArrayAdapter<String>(
            this,
            android.R.layout.simple_list_item_multiple_choice,
            mutableListOf()
        )

        list.adapter = adapter

        var filteredApps = apps

        fun updateList(query: String) {
            filteredApps = apps.filter {
                getAppName(it.packageName).contains(
                    query,
                    ignoreCase = true
                )
            }.sortedWith(
                compareByDescending<ApplicationInfo> {
                    it.packageName in selected
                }.thenBy {
                    getAppName(it.packageName).lowercase()
                }
            )

            adapter.clear()

            filteredApps.forEach {
                adapter.add(getAppName(it.packageName))
            }

            adapter.notifyDataSetChanged()
            list.clearChoices()

            filteredApps.forEachIndexed { index, app ->
                list.setItemChecked(
                    index,
                    app.packageName in selected
                )
            }
        }

        search.addTextChangedListener(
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
                    updateList(s?.toString() ?: "")
                }

                override fun afterTextChanged(
                    s: Editable?
                ) {}
            }
        )

        list.setOnItemClickListener { _, _, position, _ ->

            if (position < filteredApps.size) {
                val packageName =
                    filteredApps[position].packageName

                if (packageName in selected) {
                    selected.remove(packageName)
                } else {
                    selected.add(packageName)
                }

                updateList(search.text.toString())
            }
        }

        updateList("")

        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(16, 8, 16, 8)

        container.addView(search)

        container.addView(
            list,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                520
            )
        )

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("확인") { _, _ ->
                onDone(selected)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // 앱 이름 가져오기

    private fun getAppName(packageName: String): String {
        return try {
            val info = packageManager.getApplicationInfo(
                packageName, 0
            )

            packageManager.getApplicationLabel(info).toString()

        } catch (e: Exception) {
            packageName
        }
    }

    // 저장된 연결 확인

    private fun showSavedConnections() {
        resetScreen()
        addTitle("저장된 연결")

        if (linkedApps.isEmpty()) {
            addText("아직 연결된 앱이 없어.")
        } else {
            for ((source, targets) in linkedApps) {

                addText("제한 앱: ${getAppName(source)}")

                if (targets.isEmpty()) {
                    addText("연결된 앱 없음")
                } else {
                    targets.forEach {
                        addText("  ↳ ${getAppName(it)}")
                    }
                }
            }
        }

        addButton("설정으로") {
            showSettings()
        }
    }    private fun showTimeSettings() {
        val focusInput = EditText(this).apply {
            hint = "집중 시간(분)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(focusMinutes.toString())
        }

        val breakInput = EditText(this).apply {
            hint = "휴식 시간(분)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(breakMinutes.toString())
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 10, 40, 10)
            addView(focusInput)
            addView(breakInput)
        }

        AlertDialog.Builder(this)
            .setTitle("시간 설정")
            .setView(container)
            .setPositiveButton("저장") { _, _ ->
                focusMinutes = focusInput.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 25
                breakMinutes = breakInput.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 5

                if (!isRunning) {
                    remainingTime = getDuration()
                }

                saveSettings()
                saveTimerState()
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
        val options = arrayOf(
            "기본 모드",
            "사용자 모드 만들기"
        )

        AlertDialog.Builder(this)
            .setTitle("모드 설정")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        currentMode = "기본 모드"
                        showSettings()
                    }
                    1 -> createCustomMode()
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun createCustomMode() {
        val input = EditText(this).apply {
            hint = "새 모드 이름"
        }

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

    private fun getDuration(): Long {
        return (if (isFocus) focusMinutes else breakMinutes) * 60_000L
    }

    private fun updateTimerText(view: TextView) {
        val minutes = remainingTime / 60_000L
        val seconds = (remainingTime % 60_000L) / 1_000L

        view.text = String.format("%02d:%02d", minutes, seconds)
    }

    private fun startCountdown() {
        if (remainingTime <= 0L) {
            remainingTime = getDuration()
        }

        timer?.cancel()
        isRunning = true
        saveTimerState()

        timer = object : CountDownTimer(remainingTime, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                remainingTime = millisUntilFinished

                if (::timerDisplay.isInitialized) {
                    updateTimerText(timerDisplay)
                }

                saveTimerState()
            }

            override fun onFinish() {
                remainingTime = 0L
                isRunning = false

                switchTimer()
                showHome()

                // 집중 시간과 휴식 시간을 자동으로 전환
                startCountdown()
            }
        }.start()
    }

    private fun switchTimer() {
        isFocus = !isFocus
        remainingTime = getDuration()
        saveTimerState()
    }

    private fun saveTimerState() {
        prefs.edit()
            .putLong("remaining_time", remainingTime)
            .putBoolean("timer_running", isRunning)
            .putBoolean("is_focus", isFocus)
            .apply()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        timer?.cancel()
        isRunning = false
        saveTimerState()
        showHome()
    }
}

