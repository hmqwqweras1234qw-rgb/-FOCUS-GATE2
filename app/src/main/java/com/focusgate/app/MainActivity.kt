package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import android.content.pm.PackageManager
import android.text.Editable
import android.text.TextWatcher

class MainActivity : Activity() {

    private lateinit var prefs: android.content.SharedPreferences

    private val selectedApps = mutableSetOf<String>()
    private val linkedApps = mutableMapOf<String, MutableSet<String>>()
    private val customModes = mutableSetOf<String>()

    private var timer: CountDownTimer? = null
    private var remainingTime = 25 * 60_000L
    private var isRunning = false
    private var isFocus = true

    private var focusMinutes = 25
    private var breakMinutes = 5
    private var currentMode = "기본 모드"
    private var autoLinkMode = "always"

    private lateinit var rootLayout: LinearLayout
    private lateinit var timerDisplay: TextView

    private val navy = Color.rgb(17, 25, 45)
    private val sky = Color.rgb(135, 206, 250)
    private val lightText = Color.rgb(240, 245, 255)
    private val mutedText = Color.rgb(170, 185, 205)

    data class AppEntry(
        val name: String,
        val packageName: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences("FOCUS_GATE", MODE_PRIVATE)

        loadSettings()
        loadLinkedApps()

        isFocus = prefs.getBoolean("is_focus", true)

val timerWasRunning = prefs.getBoolean("timer_running", false)

if (timerWasRunning) {
    val endTime = prefs.getLong("timer_end_time", 0L)
    remainingTime = (endTime - System.currentTimeMillis()).coerceAtLeast(0L)

    if (remainingTime > 0L) {
        isRunning = true
    } else {
        isFocus = !isFocus
        remainingTime = getDuration()
        isRunning = false
    }
} else {
    remainingTime = prefs.getLong("remaining_time", getDuration())

    if (remainingTime <= 0L) {
        remainingTime = getDuration()
    }

    isRunning = false
}

createRootLayout()
showHome()

if (isRunning) {
    startCountdown()
} else {
    saveTimerState()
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

    input.background = android.graphics.drawable.GradientDrawable().apply {
        setColor(Color.WHITE)
        setStroke(2, Color.rgb(170, 179, 194))
        cornerRadius = 14f
    }

    input.setPadding(24, 18, 24, 18)
}

    private fun loadSettings() {
        focusMinutes = prefs.getInt("focus_minutes", 25)
        breakMinutes = prefs.getInt("break_minutes", 5)

        autoLinkMode = prefs.getString(
            "auto_link_mode",
            "always"
        ) ?: "always"

        currentMode = prefs.getString(
            "current_mode",
            "기본 모드"
        ) ?: "기본 모드"

        selectedApps.clear()
        selectedApps.addAll(
            prefs.getStringSet("selected_apps", emptySet()) ?: emptySet()
        )

        customModes.clear()
        customModes.addAll(
            prefs.getStringSet("custom_modes", emptySet()) ?: emptySet()
        )
    }

    private fun saveSettings() {
        prefs.edit()
            .putInt("focus_minutes", focusMinutes)
            .putInt("break_minutes", breakMinutes)
            .putString("auto_link_mode", autoLinkMode)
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
                val apps = value.filterIsInstance<String>().toMutableSet()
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
            editor.putStringSet("linked_$source", apps.toSet())
        }

        editor.apply()
    }

    private fun showHome() {
        resetScreen()

        addTitle("FOCUS GATE")

        addText(
            if (isFocus) "집중 시간" else "휴식 시간",
            18f
        )

        addText(currentMode, 14f)

        timerDisplay = TextView(this).apply {
            textSize = 55f
            setTextColor(sky)
            gravity = Gravity.CENTER
            setPadding(0, 35, 0, 35)
        }

        updateTimerText(timerDisplay)
        rootLayout.addView(timerDisplay)

                addButton(
            if (isRunning) "일시정지" else "시작"
        ) {
            if (isRunning) {
                pauseCountdown()
            } else {
                startCountdown()
            }
            showHome()
                }

        addButton("설정") {
            showSettings()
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

        addButton("메인 화면으로") {
            showHome()
        }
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
                val source = apps[which]
                showLinkedAppPicker(source)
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

            linkedApps[source] = result

            if (result.isEmpty()) {
                linkedApps.remove(source)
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
                val packageName = info.packageName

                if (packageName == packageNameForSelf() ||
                    packageName == excludePackage
                ) {
                    return@mapNotNull null
                }

                val launchIntent =
                    packageManager.getLaunchIntentForPackage(packageName)

                if (launchIntent == null) {
                    return@mapNotNull null
                }

                AppEntry(
                    packageManager.getApplicationLabel(info).toString(),
                    packageName
                )
            }
            .distinctBy { it.packageName }

        val  searchInput = EditText(this).apply {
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
            filteredApps.map { it.name }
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
            val packageName = filteredApps[position].packageName

            if (selected.contains(packageName)) {
                selected.remove(packageName)
            } else {
                selected.add(packageName)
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

    private fun showTimeSettings() {
    val focusInput = EditText(this).apply {
        hint = "집중 시간(분)"
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
        setText(focusMinutes.toString())
    }
    styleInput(focusInput)

    val breakInput = EditText(this).apply {
        hint = "휴식 시간(분)"
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
        setText(breakMinutes.toString())
    }
    styleInput(breakInput)

    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(40, 20, 40, 0)
        addView(focusInput)
        addView(breakInput)
    }

    AlertDialog.Builder(this)
        .setTitle("시간 설정")
        .setView(container)
        .setPositiveButton("저장") { _, _ ->
            focusMinutes = focusInput.text.toString()
                .toIntOrNull()?.coerceAtLeast(1) ?: 25

            breakMinutes = breakInput.text.toString()
                .toIntOrNull()?.coerceAtLeast(1) ?: 5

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

    private fun getDuration(): Long {
        return (
            if (isFocus) focusMinutes else breakMinutes
        ) * 60_000L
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
                updateTimerText(timerDisplay)
                saveTimerState()
            }

            override fun onFinish() {
                remainingTime = 0L
                isRunning = false

                switchTimer()
                showHome()

                startCountdown()
            }
        }.start()
    }

    private fun pauseCountdown() {
        timer?.cancel()
        timer = null
        isRunning = false
        saveTimerState()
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
        timer = null
        isRunning = false
        saveTimerState()
        showHome()
    }

    override fun onDestroy() {
        timer?.cancel()
        super.onDestroy()
    }
}
