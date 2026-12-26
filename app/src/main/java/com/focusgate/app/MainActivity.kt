
package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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

        mode = prefs.getString("mode", "공부 모드")
            ?: "공부 모드"

        loadSelectedApps()
        loadLinkedApps()

        timerType = prefs.getString("timer_type", "focus")
            ?: "focus"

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
    }

    private fun getAppName(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    private fun showAppPicker() {
        val checked = selectedApps.toMutableSet()

        showSearchableAppPicker("제한할 앱 선택", checked) {
            selectedApps.clear()
            selectedApps.addAll(checked)
            saveSelectedApps()
            loadLinkedApps()
            showSettings()
        }
    }

    private fun showSearchableAppPicker(
        title: String,
        checked: MutableSet<String>,
        onSave: () -> Unit
    ) {
        val apps = packageManager.getInstalledApplications(0)
            .filter { it.packageName != packageName }
            .map {
                Pair(
                    it.packageName,
                    packageManager.getApplicationLabel(it).toString()
                )
            }
            .sortedBy { it.second.lowercase() }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(25, 15, 25, 10)
        }

        val search = EditText(this).apply {
            hint = "앱 검색"
            setSingleLine(true)
        }

        val listView = ListView(this)

        container.addView(search)
        container.addView(
            listView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                500
            )
        )

        var filtered = apps

        val adapter = object : android.widget.BaseAdapter() {
            override fun getCount() = filtered.size
            override fun getItem(position: Int) = filtered[position]
            override fun getItemId(position: Int) = position.toLong()

            override fun getView(
                position: Int,
                convertView: View?,
                parent: ViewGroup?
            ): View {
                val item = filtered[position]

                val row = (convertView as? CheckedTextView)
                    ?: layoutInflater.inflate(
                        android.R.layout.simple_list_item_multiple_choice,
                        parent,
                        false
                    ) as CheckedTextView

                row.text = item.second
                row.isChecked = checked.contains(item.first)

                return row
            }
        }

        listView.adapter = adapter

        listView.setOnItemClickListener { _, _, position, _ ->
            val pkg = filtered[position].first

            if (checked.contains(pkg)) {
                checked.remove(pkg)
            } else {
                checked.add(pkg)
            }

            adapter.notifyDataSetChanged()
        }

        search.addTextChangedListener(object : TextWatcher {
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
                val query = s.toString().lowercase()

                filtered = apps.filter {
                    it.second.lowercase().contains(query) ||
                    it.first.lowercase().contains(query)
                }

                adapter.notifyDataSetChanged()
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("확인") { _, _ ->
                onSave()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showLinkedAppSettings() {
        if (selectedApps.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("먼저 제한할 앱을 선택해 주세요.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val targets = selectedApps.toList()
        val names = targets.map { getAppName(it) }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("연결할 제한 앱 선택")
            .setItems(names) { _, which ->
                showLinkedAppPicker(targets[which])
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showLinkedAppPicker(target: String) {
        val checked = linkedApps[target]?.toMutableSet()
            ?: mutableSetOf()

        showSearchableAppPicker(
            "${getAppName(target)}의 연결 앱 선택",
            checked
        ) {
            linkedApps[target] = checked.toMutableList()
            saveLinkedApps()
            showSettings()
        }
    }

    private fun loadLinkedApps() {
        linkedApps.clear()

        val targets = prefs.getStringSet(
            "linked_targets_$mode",
            emptySet()
        ) ?: emptySet()

        for (target in targets) {
            val apps = prefs.getStringSet(
                "linked_$mode$target",
                emptySet()
            ) ?: emptySet()

            linkedApps[target] = apps.toMutableList()
        }
    }

    private fun saveLinkedApps() {
        val editor = prefs.edit()

        editor.putStringSet(
            "linked_targets_$mode",
            linkedApps.keys.toSet()
        )

        linkedApps.forEach { (target, apps) ->
            editor.putStringSet(
                "linked_$mode$target",
                apps.toSet()
            )
        }

        editor.apply()
    }

    private fun showLinkedOrderSettings() {
        if (linkedApps.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("먼저 연결 앱을 설정해 주세요.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val targets = linkedApps.keys.toList()
        val names = targets.map { getAppName(it) }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("순서를 설정할 앱")
            .setItems(names) { _, which ->
                showLinkedOrderList(targets[which])
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showLinkedOrderList(target: String) {
        val apps = linkedApps[target] ?: mutableListOf()

        if (apps.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("연결된 앱이 없습니다.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val names = apps.map { getAppName(it) }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("${getAppName(target)} 실행 순서")
            .setItems(names) { _, which ->
                showOrderActions(target, which)
            }
            .setPositiveButton("완료") { _, _ ->
                saveLinkedApps()
                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showOrderActions(target: String, index: Int) {
        val apps = linkedApps[target] ?: return

        val options = arrayOf(
            "위로 이동",
            "아래로 이동",
            "삭제"
        )

        AlertDialog.Builder(this)
            .setTitle(getAppName(apps[index]))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        if (index > 0) {
                            val item = apps.removeAt(index)
                            apps.add(index - 1, item)
                        }
                    }

                    1 -> {
                        if (index < apps.lastIndex) {
                            val item = apps.removeAt(index)
                            apps.add(index + 1, item)
                        }
                    }

                    2 -> {
                        apps.removeAt(index)
                    }
                }

                saveLinkedApps()
                showLinkedOrderList(target)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showSavedConnections() {
        val message = StringBuilder()

        if (linkedApps.isEmpty()) {
            message.append("저장된 연결이 없습니다.")
        } else {
            linkedApps.forEach { (target, apps) ->
                message.append(getAppName(target))
                message.append("\n")

                if (apps.isEmpty()) {
                    message.append("  연결 앱 없음\n")
                } else {
                    apps.forEachIndexed { index, pkg ->
                        message.append(
                            "  ${index + 1}. ${getAppName(pkg)}\n"
                        )
                    }
                }

                message.append("\n")
            }
        }

        AlertDialog.Builder(this)
            .setTitle("저장된 연결")
            .setMessage(message.toString())
            .setPositiveButton("확인", null)
            .show()
    }

    private fun showDurationSettings(type: String) {
        val key = if (type == "focus") {
            "focus_duration_$mode"
        } else {
            "break_duration_$mode"
        }

        val defaultValue = if (type == "focus") 25L else 5L
        val current = prefs.getLong(key, defaultValue)

        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(current.toString())
            hint = "분"
        }

        AlertDialog.Builder(this)
            .setTitle(
                if (type == "focus") "집중 시간 설정"
                else "휴식 시간 설정"
            )
            .setView(input)
            .setPositiveButton("저장") { _, _ ->
                val minutes = input.text.toString()
                    .toLongOrNull()
                    ?.coerceIn(1L, 180L)
                    ?: defaultValue

                prefs.edit().putLong(key, minutes).apply()
                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showBreakModeSettings() {
        val options = arrayOf(
            "자동 전환",
            "수동 전환"
        )

        val current = prefs.getString(
            "break_mode_$mode",
            "auto"
        )

        val selected = if (current == "manual") 1 else 0

        AlertDialog.Builder(this)
            .setTitle("휴식 전환 방식")
            .setSingleChoiceItems(options, selected) { dialog, which ->
                val value = if (which == 0) "auto" else "manual"

                prefs.edit()
                    .putString("break_mode_$mode", value)
                    .apply()

                dialog.dismiss()
                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showTimerScreen() {
        createLayout()

        addTitle(
            if (timerType == "focus") "집중 시간"
            else "휴식 시간"
        )

        timerText = TextView(this).apply {
            textSize = 48f
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            setPadding(0, 30, 0, 30)
        }

        layout.addView(timerText)
        updateTimerText()

        addButton(if (isRunning) "일시정지" else "시작") {
            if (isRunning) {
                pauseTimer()
            } else {
                startCountdown()
            }
            showTimerScreen()
        }

        addButton("시간 다시 시작") {
            timer?.cancel()
            isRunning = false
            remainingMs = getDurationMs()
            saveTimerState()
            showTimerScreen()
        }

        addButton("설정으로 돌아가기") {
            pauseTimer()
            showSettings()
        }
    }

    private fun updateTimerText() {
        val minutes = remainingMs / 60000
        val seconds = (remainingMs % 60000) / 1000

        timerText?.text = String.format(
            "%02d:%02d",
            minutes,
            seconds
        )
    }

    private fun startCountdown() {
        if (remainingMs <= 0L) {
            remainingMs = getDurationMs()
        }

        timer?.cancel()
        isRunning = true
        saveTimerState()

        timer = object : CountDownTimer(remainingMs, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                remainingMs = millisUntilFinished
                saveTimerState()
                updateTimerText()
            }

            override fun onFinish() {
                remainingMs = 0L
                isRunning = false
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

    private fun saveTimerState() {
        prefs.edit()
            .putBoolean("timer_running", isRunning)
            .putLong("timer_remaining", remainingMs)
            .putString("timer_type", timerType)
            .putString("mode", mode)
            .apply()
    }

    private fun finishTimer() {
        timer?.cancel()
        timer = null
        isRunning = false

        val auto = prefs.getString(
            "break_mode_$mode",
            "auto"
        ) == "auto"

        if (auto) {
            timerType = if (timerType == "focus") {
                "break"
            } else {
                "focus"
            }

            remainingMs = getDurationMs()
            saveTimerState()
            showTimerScreen()
            startCountdown()
        } else {
            saveTimerState()

            val nextType = if (timerType == "focus") {
                "break"
            } else {
                "focus"
            }

            AlertDialog.Builder(this)
                .setTitle("시간 종료")
                .setMessage(
                    if (nextType == "break") {
                        "집중 시간이 끝났어. 휴식을 시작할까?"
                    } else {
                        "휴식 시간이 끝났어. 집중을 시작할까?"
                    }
                )
                .setPositiveButton("시작") { _, _ ->
                    timerType = nextType
                    remainingMs = getDurationMs()
                    showTimerScreen()
                }
                .setNegativeButton("설정으로") { _, _ ->
                    showSettings()
                }
                .show()
        }
    }

    private fun getCustomModes(): MutableSet<String> {
        return prefs.getStringSet(
            "custom_modes",
            emptySet()
        )?.toMutableSet() ?: mutableSetOf()
    }

    private fun showModeScreen() {
        val modes = (fixedModes + getCustomModes()).toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("모드 변경")
            .setItems(modes) { _, which ->
                mode = modes[which]

                prefs.edit()
                    .putString("mode", mode)
                    .apply()

                loadSelectedApps()
                loadLinkedApps()

                timerType = "focus"
                remainingMs = getDurationMs()

                showSettings()
            }
            .setPositiveButton("사용자 모드 만들기") { _, _ ->
                showCreateCustomMode()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showCreateCustomMode() {
        val input = EditText(this).apply {
            hint = "새 모드 이름"
            setSingleLine(true)
        }

        AlertDialog.Builder(this)
            .setTitle("사용자 모드 만들기")
            .setView(input)
            .setPositiveButton("만들기") { _, _ ->
                val name = input.text.toString().trim()

                if (name.isNotEmpty() &&
                    !fixedModes.contains(name) &&
                    !getCustomModes().contains(name)
                ) {
                    val modes = getCustomModes()
                    modes.add(name)

                    prefs.edit()
                        .putStringSet("custom_modes", modes)
                        .apply()

                    mode = name

                    prefs.edit()
                        .putString("mode", mode)
                        .apply()

                    selectedApps.clear()
                    linkedApps.clear()
                    timerType = "focus"
                    remainingMs = getDurationMs()

                    showSettings()
                } else {
                    Toast.makeText(
                        this,
                        "사용할 수 없는 이름이야.",
                        Toast.LENGTH_SHORT
                    ).show()

                    showCreateCustomMode()
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showAutoLinkModeSettings() {
        val options = arrayOf(
            "항상 작동",
            "집중 모드에서만 작동",
            "사용 안 함"
        )

        val values = arrayOf(
            "always",
            "focus",
            "off"
        )

        val current = prefs.getString(
            "auto_link_mode",
            "always"
        )

        val selected = values.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("자동 연결 작동 방식")
            .setSingleChoiceItems(options, selected) { dialog, which ->
                prefs.edit()
                    .putString("auto_link_mode", values[which])
                    .apply()

                dialog.dismiss()

                Toast.makeText(
                    this,
                    "${options[which]}으로 설정했어.",
                    Toast.LENGTH_SHORT
                ).show()

                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showSettings() {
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

        addButton("자동 연결 작동 방식") {
            showAutoLinkModeSettings()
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
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (isRunning) {
            pauseTimer()
        }

        showSettings()
    }
}
package com.focusgate.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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

        mode = prefs.getString("mode", "공부 모드")
            ?: "공부 모드"

        loadSelectedApps()
        loadLinkedApps()

        timerType = prefs.getString("timer_type", "focus")
            ?: "focus"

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
    }

    private fun getAppName(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    private fun showAppPicker() {
        val checked = selectedApps.toMutableSet()

        showSearchableAppPicker("제한할 앱 선택", checked) {
            selectedApps.clear()
            selectedApps.addAll(checked)
            saveSelectedApps()
            loadLinkedApps()
            showSettings()
        }
    }

    private fun showSearchableAppPicker(
        title: String,
        checked: MutableSet<String>,
        onSave: () -> Unit
    ) {
        val apps = packageManager.getInstalledApplications(0)
            .filter { it.packageName != packageName }
            .map {
                Pair(
                    it.packageName,
                    packageManager.getApplicationLabel(it).toString()
                )
            }
            .sortedBy { it.second.lowercase() }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(25, 15, 25, 10)
        }

        val search = EditText(this).apply {
            hint = "앱 검색"
            setSingleLine(true)
        }

        val listView = ListView(this)

        container.addView(search)
        container.addView(
            listView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                500
            )
        )

        var filtered = apps

        val adapter = object : android.widget.BaseAdapter() {
            override fun getCount() = filtered.size
            override fun getItem(position: Int) = filtered[position]
            override fun getItemId(position: Int) = position.toLong()

            override fun getView(
                position: Int,
                convertView: View?,
                parent: ViewGroup?
            ): View {
                val item = filtered[position]

                val row = (convertView as? CheckedTextView)
                    ?: layoutInflater.inflate(
                        android.R.layout.simple_list_item_multiple_choice,
                        parent,
                        false
                    ) as CheckedTextView

                row.text = item.second
                row.isChecked = checked.contains(item.first)

                return row
            }
        }

        listView.adapter = adapter

        listView.setOnItemClickListener { _, _, position, _ ->
            val pkg = filtered[position].first

            if (checked.contains(pkg)) {
                checked.remove(pkg)
            } else {
                checked.add(pkg)
            }

            adapter.notifyDataSetChanged()
        }

        search.addTextChangedListener(object : TextWatcher {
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
                val query = s.toString().lowercase()

                filtered = apps.filter {
                    it.second.lowercase().contains(query) ||
                    it.first.lowercase().contains(query)
                }

                adapter.notifyDataSetChanged()
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("확인") { _, _ ->
                onSave()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showLinkedAppSettings() {
        if (selectedApps.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("먼저 제한할 앱을 선택해 주세요.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val targets = selectedApps.toList()
        val names = targets.map { getAppName(it) }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("연결할 제한 앱 선택")
            .setItems(names) { _, which ->
                showLinkedAppPicker(targets[which])
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showLinkedAppPicker(target: String) {
        val checked = linkedApps[target]?.toMutableSet()
            ?: mutableSetOf()

        showSearchableAppPicker(
            "${getAppName(target)}의 연결 앱 선택",
            checked
        ) {
            linkedApps[target] = checked.toMutableList()
            saveLinkedApps()
            showSettings()
        }
    }

    private fun loadLinkedApps() {
        linkedApps.clear()

        val targets = prefs.getStringSet(
            "linked_targets_$mode",
            emptySet()
        ) ?: emptySet()

        for (target in targets) {
            val apps = prefs.getStringSet(
                "linked_$mode$target",
                emptySet()
            ) ?: emptySet()

            linkedApps[target] = apps.toMutableList()
        }
    }

    private fun saveLinkedApps() {
        val editor = prefs.edit()

        editor.putStringSet(
            "linked_targets_$mode",
            linkedApps.keys.toSet()
        )

        linkedApps.forEach { (target, apps) ->
            editor.putStringSet(
                "linked_$mode$target",
                apps.toSet()
            )
        }

        editor.apply()
    }

    private fun showLinkedOrderSettings() {
        if (linkedApps.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("먼저 연결 앱을 설정해 주세요.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val targets = linkedApps.keys.toList()
        val names = targets.map { getAppName(it) }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("순서를 설정할 앱")
            .setItems(names) { _, which ->
                showLinkedOrderList(targets[which])
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showLinkedOrderList(target: String) {
        val apps = linkedApps[target] ?: mutableListOf()

        if (apps.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("연결된 앱이 없습니다.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val names = apps.map { getAppName(it) }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("${getAppName(target)} 실행 순서")
            .setItems(names) { _, which ->
                showOrderActions(target, which)
            }
            .setPositiveButton("완료") { _, _ ->
                saveLinkedApps()
                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showOrderActions(target: String, index: Int) {
        val apps = linkedApps[target] ?: return

        val options = arrayOf(
            "위로 이동",
            "아래로 이동",
            "삭제"
        )

        AlertDialog.Builder(this)
            .setTitle(getAppName(apps[index]))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        if (index > 0) {
                            val item = apps.removeAt(index)
                            apps.add(index - 1, item)
                        }
                    }

                    1 -> {
                        if (index < apps.lastIndex) {
                            val item = apps.removeAt(index)
                            apps.add(index + 1, item)
                        }
                    }

                    2 -> {
                        apps.removeAt(index)
                    }
                }

                saveLinkedApps()
                showLinkedOrderList(target)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showSavedConnections() {
        val message = StringBuilder()

        if (linkedApps.isEmpty()) {
            message.append("저장된 연결이 없습니다.")
        } else {
            linkedApps.forEach { (target, apps) ->
                message.append(getAppName(target))
                message.append("\n")

                if (apps.isEmpty()) {
                    message.append("  연결 앱 없음\n")
                } else {
                    apps.forEachIndexed { index, pkg ->
                        message.append(
                            "  ${index + 1}. ${getAppName(pkg)}\n"
                        )
                    }
                }

                message.append("\n")
            }
        }

        AlertDialog.Builder(this)
            .setTitle("저장된 연결")
            .setMessage(message.toString())
            .setPositiveButton("확인", null)
            .show()
    }

    private fun showDurationSettings(type: String) {
        val key = if (type == "focus") {
            "focus_duration_$mode"
        } else {
            "break_duration_$mode"
        }

        val defaultValue = if (type == "focus") 25L else 5L
        val current = prefs.getLong(key, defaultValue)

        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(current.toString())
            hint = "분"
        }

        AlertDialog.Builder(this)
            .setTitle(
                if (type == "focus") "집중 시간 설정"
                else "휴식 시간 설정"
            )
            .setView(input)
            .setPositiveButton("저장") { _, _ ->
                val minutes = input.text.toString()
                    .toLongOrNull()
                    ?.coerceIn(1L, 180L)
                    ?: defaultValue

                prefs.edit().putLong(key, minutes).apply()
                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showBreakModeSettings() {
        val options = arrayOf(
            "자동 전환",
            "수동 전환"
        )

        val current = prefs.getString(
            "break_mode_$mode",
            "auto"
        )

        val selected = if (current == "manual") 1 else 0

        AlertDialog.Builder(this)
            .setTitle("휴식 전환 방식")
            .setSingleChoiceItems(options, selected) { dialog, which ->
                val value = if (which == 0) "auto" else "manual"

                prefs.edit()
                    .putString("break_mode_$mode", value)
                    .apply()

                dialog.dismiss()
                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showTimerScreen() {
        createLayout()

        addTitle(
            if (timerType == "focus") "집중 시간"
            else "휴식 시간"
        )

        timerText = TextView(this).apply {
            textSize = 48f
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            setPadding(0, 30, 0, 30)
        }

        layout.addView(timerText)
        updateTimerText()

        addButton(if (isRunning) "일시정지" else "시작") {
            if (isRunning) {
                pauseTimer()
            } else {
                startCountdown()
            }
            showTimerScreen()
        }

        addButton("시간 다시 시작") {
            timer?.cancel()
            isRunning = false
            remainingMs = getDurationMs()
            saveTimerState()
            showTimerScreen()
        }

        addButton("설정으로 돌아가기") {
            pauseTimer()
            showSettings()
        }
    }

    private fun updateTimerText() {
        val minutes = remainingMs / 60000
        val seconds = (remainingMs % 60000) / 1000

        timerText?.text = String.format(
            "%02d:%02d",
            minutes,
            seconds
        )
    }

    private fun startCountdown() {
        if (remainingMs <= 0L) {
            remainingMs = getDurationMs()
        }

        timer?.cancel()
        isRunning = true
        saveTimerState()

        timer = object : CountDownTimer(remainingMs, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                remainingMs = millisUntilFinished
                saveTimerState()
                updateTimerText()
            }

            override fun onFinish() {
                remainingMs = 0L
                isRunning = false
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

    private fun saveTimerState() {
        prefs.edit()
            .putBoolean("timer_running", isRunning)
            .putLong("timer_remaining", remainingMs)
            .putString("timer_type", timerType)
            .putString("mode", mode)
            .apply()
    }

    private fun finishTimer() {
        timer?.cancel()
        timer = null
        isRunning = false

        val auto = prefs.getString(
            "break_mode_$mode",
            "auto"
        ) == "auto"

        if (auto) {
            timerType = if (timerType == "focus") {
                "break"
            } else {
                "focus"
            }

            remainingMs = getDurationMs()
            saveTimerState()
            showTimerScreen()
            startCountdown()
        } else {
            saveTimerState()

            val nextType = if (timerType == "focus") {
                "break"
            } else {
                "focus"
            }

            AlertDialog.Builder(this)
                .setTitle("시간 종료")
                .setMessage(
                    if (nextType == "break") {
                        "집중 시간이 끝났어. 휴식을 시작할까?"
                    } else {
                        "휴식 시간이 끝났어. 집중을 시작할까?"
                    }
                )
                .setPositiveButton("시작") { _, _ ->
                    timerType = nextType
                    remainingMs = getDurationMs()
                    showTimerScreen()
                }
                .setNegativeButton("설정으로") { _, _ ->
                    showSettings()
                }
                .show()
        }
    }

    private fun getCustomModes(): MutableSet<String> {
        return prefs.getStringSet(
            "custom_modes",
            emptySet()
        )?.toMutableSet() ?: mutableSetOf()
    }

    private fun showModeScreen() {
        val modes = (fixedModes + getCustomModes()).toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("모드 변경")
            .setItems(modes) { _, which ->
                mode = modes[which]

                prefs.edit()
                    .putString("mode", mode)
                    .apply()

                loadSelectedApps()
                loadLinkedApps()

                timerType = "focus"
                remainingMs = getDurationMs()

                showSettings()
            }
            .setPositiveButton("사용자 모드 만들기") { _, _ ->
                showCreateCustomMode()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showCreateCustomMode() {
        val input = EditText(this).apply {
            hint = "새 모드 이름"
            setSingleLine(true)
        }

        AlertDialog.Builder(this)
            .setTitle("사용자 모드 만들기")
            .setView(input)
            .setPositiveButton("만들기") { _, _ ->
                val name = input.text.toString().trim()

                if (name.isNotEmpty() &&
                    !fixedModes.contains(name) &&
                    !getCustomModes().contains(name)
                ) {
                    val modes = getCustomModes()
                    modes.add(name)

                    prefs.edit()
                        .putStringSet("custom_modes", modes)
                        .apply()

                    mode = name

                    prefs.edit()
                        .putString("mode", mode)
                        .apply()

                    selectedApps.clear()
                    linkedApps.clear()
                    timerType = "focus"
                    remainingMs = getDurationMs()

                    showSettings()
                } else {
                    Toast.makeText(
                        this,
                        "사용할 수 없는 이름이야.",
                        Toast.LENGTH_SHORT
                    ).show()

                    showCreateCustomMode()
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showAutoLinkModeSettings() {
        val options = arrayOf(
            "항상 작동",
            "집중 모드에서만 작동",
            "사용 안 함"
        )

        val values = arrayOf(
            "always",
            "focus",
            "off"
        )

        val current = prefs.getString(
            "auto_link_mode",
            "always"
        )

        val selected = values.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("자동 연결 작동 방식")
            .setSingleChoiceItems(options, selected) { dialog, which ->
                prefs.edit()
                    .putString("auto_link_mode", values[which])
                    .apply()

                dialog.dismiss()

                Toast.makeText(
                    this,
                    "${options[which]}으로 설정했어.",
                    Toast.LENGTH_SHORT
                ).show()

                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showSettings() {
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

        addButton("자동 연결 작동 방식") {
            showAutoLinkModeSettings()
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
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (isRunning) {
            pauseTimer()
        }

        showSettings()
    }
}
