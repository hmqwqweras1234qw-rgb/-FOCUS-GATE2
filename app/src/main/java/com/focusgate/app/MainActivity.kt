package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.SharedPreferences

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences("focus_gate", MODE_PRIVATE)

        loadSettings()

        layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(32, 32, 32, 32)
        layout.setBackgroundColor(Color.WHITE)

        setContentView(layout)

        showHome()
    }

    private fun loadSettings() {
        focusMinutes = prefs.getInt("focus_minutes", 25)
        breakMinutes = prefs.getInt("break_minutes", 5)
        currentMode = prefs.getString("current_mode", "기본 모드") ?: "기본 모드"
        autoLinkMode = prefs.getString("auto_link_mode", "always") ?: "always"

        selectedApps.clear()
        selectedApps.addAll(
            prefs.getStringSet("selected_apps", emptySet()) ?: emptySet()
        )

        loadLinkedApps()
    }

    private fun saveSettings() {
        prefs.edit()
            .putInt("focus_minutes", focusMinutes)
            .putInt("break_minutes", breakMinutes)
            .putString("current_mode", currentMode)
            .putString("auto_link_mode", autoLinkMode)
            .putStringSet("selected_apps", selectedApps)
            .apply()
    }

    private fun loadLinkedApps() {
        linkedApps.clear()

        val keys = prefs.getStringSet("linked_keys", emptySet()) ?: emptySet()

        for (key in keys) {
            val apps = prefs.getStringSet("linked_$key", emptySet()) ?: emptySet()
            linkedApps[key] = apps.toMutableList()
        }
    }

    private fun saveLinkedApps() {
        val editor = prefs.edit()

        val oldKeys = prefs.getStringSet("linked_keys", emptySet()) ?: emptySet()

        for (key in oldKeys) {
            editor.remove("linked_$key")
        }

        editor.putStringSet("linked_keys", linkedApps.keys.toSet())

        for ((key, apps) in linkedApps) {
            editor.putStringSet("linked_$key", apps.toSet())
        }

        editor.apply()
    }    private fun showHome() {
        layout.removeAllViews()

        addTitle("FOCUS GATE")

        addButton("집중 시작") {
            if (remainingTime <= 0L) {
                isFocus = true
                remainingTime = focusMinutes * 60_000L
            }
            showTimerScreen()
            startCountdown()
        }

        addButton("앱 선택") {
            showAppSettings()
        }

        addButton("연결 앱 설정") {
            showLinkSettings()
        }

        addButton("모드 설정") {
            showModeSettings()
        }

        addButton("시간 설정") {
            showTimeSettings()
        }

        addButton("자동 연결 설정") {
            showAutoLinkModeSettings()
        }

        addButton("설정") {
            showSettings()
        }
    }

    private fun addTitle(value: String) {
        val title = TextView(this)
        title.text = value
        title.textSize = 26f
        title.setTextColor(Color.BLACK)
        title.gravity = Gravity.CENTER
        title.setPadding(0, 20, 0, 30)
        layout.addView(title)
    }

    private fun addButton(value: String, action: () -> Unit) {
        val button = Button(this)
        button.text = value
        button.textSize = 16f

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.setMargins(0, 8, 0, 8)

        layout.addView(button, params)
        button.setOnClickListener { action() }
    }

    private fun addText(value: String, size: Float = 16f) {
        val text = TextView(this)
        text.text = value
        text.textSize = size
        text.setTextColor(Color.BLACK)
        text.setPadding(4, 12, 4, 12)
        layout.addView(text)
    }

    private fun showAppSettings() {
        showSearchableAppPicker(
            "제한할 앱 선택",
            selectedApps.toMutableSet()
        ) { result ->
            selectedApps.clear()
            selectedApps.addAll(result)
            saveSettings()
            showHome()
        }
    }

    private fun showLinkSettings() {
        val apps = selectedApps.toList()

        if (apps.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("먼저 제한할 앱을 선택해 줘.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val labels = apps.map { getAppName(it) }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("연결할 제한 앱 선택")
            .setItems(labels) { _, which ->
                showLinkedAppPicker(apps[which])
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showLinkedAppPicker(sourceApp: String) {
        val current = linkedApps[sourceApp]?.toMutableSet() ?: mutableSetOf()

        showSearchableAppPicker(
            "연결 앱 선택",
            current,
            excluded = setOf(sourceApp)
        ) { result ->
            linkedApps[sourceApp] = result.toMutableList()
            saveLinkedApps()
            showHome()
        }
    }    private fun showSearchableAppPicker(
        title: String,
        initialSelection: MutableSet<String>,
        excluded: Set<String> = emptySet(),
        onDone: (Set<String>) -> Unit
    ) {
        val pm = packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter {
                it.packageName != packageName &&
                it.packageName !in excluded &&
                pm.getLaunchIntentForPackage(it.packageName) != null
            }
            .sortedBy { getAppName(it.packageName).lowercase() }

        val selected = initialSelection.toMutableSet()

        val search = EditText(this)
        search.hint = "앱 이름 검색"
        search.setSingleLine(true)

        val list = ListView(this)
        val adapter = ArrayAdapter<String>(
            this,
            android.R.layout.simple_list_item_multiple_choice,
            mutableListOf()
        )

        list.choiceMode = ListView.CHOICE_MODE_MULTIPLE
        list.adapter = adapter

        fun updateList(query: String) {
            adapter.clear()

            val filtered = apps.filter {
                getAppName(it.packageName).contains(query, ignoreCase = true)
            }

            filtered.forEach {
                adapter.add(getAppName(it.packageName))
            }

            list.clearChoices()

            filtered.forEachIndexed { index, app ->
                list.setItemChecked(index, app.packageName in selected)
            }
        }

        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int, count: Int, after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?, start: Int, before: Int, count: Int
            ) {
                updateList(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        list.setOnItemClickListener { _, _, position, _ ->
            val filtered = apps.filter {
                getAppName(it.packageName).contains(
                    search.text.toString(),
                    ignoreCase = true
                )
            }

            if (position < filtered.size) {
                val packageName = filtered[position].packageName

                if (packageName in selected) {
                    selected.remove(packageName)
                } else {
                    selected.add(packageName)
                }
            }
        }

        updateList("")

        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.addView(search)
        container.addView(
            list,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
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

    private fun getAppName(packageName: String): String {
        return try {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (e: Exception) {
            packageName
        }
    }

    private fun showTimeSettings() {
        val focusInput = EditText(this)
        focusInput.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        focusInput.setText(focusMinutes.toString())

        val breakInput = EditText(this)
        breakInput.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        breakInput.setText(breakMinutes.toString())

        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(40, 20, 40, 10)

        container.addView(TextView(this).apply {
            text = "집중 시간 (분)"
            textSize = 16f
        })
        container.addView(focusInput)

        container.addView(TextView(this).apply {
            text = "휴식 시간 (분)"
            textSize = 16f
        })
        container.addView(breakInput)

        AlertDialog.Builder(this)
            .setTitle("시간 설정")
            .setView(container)
            .setPositiveButton("저장") { _, _ ->
                focusMinutes = focusInput.text.toString().toIntOrNull()
                    ?.coerceAtLeast(1) ?: 25
                breakMinutes = breakInput.text.toString().toIntOrNull()
                    ?.coerceAtLeast(1) ?: 5
                saveSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }    private fun showAutoLinkModeSettings() {
        val options = arrayOf(
            "항상 활성화",
            "집중 모드에서만",
            "사용 안 함"
        )

        val values = arrayOf("always", "focus", "off")
        val checked = values.indexOf(autoLinkMode).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("자동 연결 작동 방식")
            .setSingleChoiceItems(options, checked) { dialog, which ->
                autoLinkMode = values[which]
                saveSettings()
                dialog.dismiss()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showSettings() {
        layout.removeAllViews()
        addTitle("설정")

        addText("현재 모드: $currentMode")
        addText("집중 시간: ${focusMinutes}분")
        addText("휴식 시간: ${breakMinutes}분")

        addButton("자동 연결 방식 변경") {
            showAutoLinkModeSettings()
        }

        addButton("메인 화면으로") {
            showHome()
        }
    }

    private fun showModeSettings() {
        val options = arrayOf("기본 모드", "새 사용자 모드 만들기")

        AlertDialog.Builder(this)
            .setTitle("모드 설정")
            .setItems(options) { _, which ->
                if (which == 0) {
                    currentMode = "기본 모드"
                    saveSettings()
                    showHome()
                } else {
                    createCustomMode()
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun createCustomMode() {
        val input = EditText(this)
        input.hint = "새 모드 이름"

        AlertDialog.Builder(this)
            .setTitle("사용자 모드 만들기")
            .setView(input)
            .setPositiveButton("만들기") { _, _ ->
                val name = input.text.toString().trim()

                if (name.isNotEmpty()) {
                    currentMode = name
                    customModes.add(name)
                    saveSettings()
                    showHome()
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }    private fun showTimerScreen() {
        layout.removeAllViews()

        addTitle(if (isFocus) "집중 시간" else "휴식 시간")

        val timerText = TextView(this)
        timerText.textSize = 42f
        timerText.gravity = Gravity.CENTER
        timerText.setTextColor(Color.BLACK)
        layout.addView(timerText)

        updateTimerText(timerText)

        addButton("일시정지 / 다시 시작") {
            if (isRunning) {
                timer?.cancel()
                isRunning = false
            } else {
                startCountdown(timerText)
            }
        }

        addButton("다음 단계로") {
            timer?.cancel()
            isRunning = false
            switchTimer()
            showTimerScreen()
            startCountdown()
        }

        addButton("종료") {
            timer?.cancel()
            isRunning = false
            remainingTime = 0L
            saveTimerState()
            showHome()
        }
    }

    private fun updateTimerText(view: TextView) {
        val minutes = remainingTime / 60_000L
        val seconds = (remainingTime % 60_000L) / 1_000L

        view.text = String.format(
            "%02d:%02d",
            minutes,
            seconds
        )
    }

    private fun startCountdown(view: TextView? = null) {
        if (remainingTime <= 0L) {
            remainingTime = if (isFocus) {
                focusMinutes * 60_000L
            } else {
                breakMinutes * 60_000L
            }
        }

        timer?.cancel()
        isRunning = true

        timer = object : CountDownTimer(remainingTime, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                remainingTime = millisUntilFinished
                view?.let { updateTimerText(it) }
                saveTimerState()
            }

            override fun onFinish() {
                remainingTime = 0L
                isRunning = false
                switchTimer()
                showTimerScreen()
                startCountdown()
            }
        }.start()
    }

    private fun switchTimer() {
        isFocus = !isFocus

        remainingTime = if (isFocus) {
            focusMinutes * 60_000L
        } else {
            breakMinutes * 60_000L
        }

        saveTimerState()
    }

    private fun saveTimerState() {
        prefs.edit()
            .putLong("remaining_time", remainingTime)
            .putBoolean("timer_running", isRunning)
            .putBoolean("is_focus", isFocus)
            .apply()
    }    override fun onBackPressed() {
        timer?.cancel()
        isRunning = false
        saveTimerState()
        showHome()
    }
}
