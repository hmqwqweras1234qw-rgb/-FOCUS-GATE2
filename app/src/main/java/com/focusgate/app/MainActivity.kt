package com.focusgate.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.graphics.Color
import android.widget.*
import android.content.pm.ApplicationInfo

class MainActivity : Activity() {

    private lateinit var layout: LinearLayout
    private lateinit var mode: String
    private val selectedApps = linkedSetOf<String>()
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
    }

    private fun loadSelectedApps() {
        selectedApps.clear()
        selectedApps.addAll(
            prefs.getStringSet("blocked_$mode", emptySet()) ?: emptySet()
        )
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

    private fun showSettings() {
        setupLayout()
        addTitle("FOCUS GATE")

        layout.addView(TextView(this).apply {
            text = "$mode 설정"
            textSize = 18f
            gravity = Gravity.CENTER
        })

        addButton("제한할 앱 선택") {
            showBlockedAppList()
        }

        addButton("연결 앱 설정") {
            showConnectionSettings()
        }

        addButton("저장된 연결 확인") {
            showSavedConnections()
        }

        addButton("모드 변경") {
            showModeScreen()
        }

        setContentView(layout)
    }

    private fun showBlockedAppList() {
        val apps = getApps()
        val labels = apps.map { it.name }.toTypedArray()
        val checked = BooleanArray(apps.size) {
            selectedApps.contains(apps[it].packageName)
        }

        android.app.AlertDialog.Builder(this)
            .setTitle("제한할 앱 선택")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val pkg = apps[which].packageName
                if (isChecked) selectedApps.add(pkg)
                else selectedApps.remove(pkg)
            }
            .setPositiveButton("선택 완료") { _, _ ->
                saveBlockedApps()
                showSettings()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun saveBlockedApps() {
        prefs.edit()
            .putStringSet("blocked_$mode", selectedApps.toSet())
            .apply()
    }

    private fun showConnectionSettings() {
        if (selectedApps.isEmpty()) {
            android.app.AlertDialog.Builder(this)
                .setMessage("먼저 제한할 앱을 선택해 주세요.")
                .setPositiveButton("확인", null)
                .show()
            return
        }

        val blockedList = selectedApps.toList()
        val blockedNames = blockedList.map { getAppName(it) }.toTypedArray()

        android.app.AlertDialog.Builder(this)
            .setTitle("연결할 제한 앱 선택")
            .setItems(blockedNames) { _, which ->
                showLinkedAppList(blockedList[which])
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showLinkedAppList(blockedPackage: String) {
        val apps = getApps().filter {
            it.packageName != blockedPackage &&
            !selectedApps.contains(it.packageName)
        }

        val labels = apps.map { it.name }.toTypedArray()
        val key = "links_${mode}_$blockedPackage"

        val saved = prefs.getString(key, "") ?: ""
        val linked = saved.split("|")
            .filter { it.isNotBlank() }
            .toMutableList()

        val checked = BooleanArray(apps.size) {
            linked.contains(apps[it].packageName)
        }

        android.app.AlertDialog.Builder(this)
            .setTitle("${getAppName(blockedPackage)} 연결 앱")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val pkg = apps[which].packageName

                if (isChecked && !linked.contains(pkg)) {
                    linked.add(pkg)
                } else if (!isChecked) {
                    linked.remove(pkg)
                }
            }
            .setPositiveButton("저장") { _, _ ->
                prefs.edit()
                    .putString(key, linked.joinToString("|"))
                    .apply()

                showOrderSettings(blockedPackage)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showOrderSettings(blockedPackage: String) {
        val key = "order_${mode}_$blockedPackage"
        val options = arrayOf("등록한 순서대로", "랜덤하게")
        val current = prefs.getInt(key, 0)

        android.app.AlertDialog.Builder(this)
            .setTitle("연결 앱 실행 순서")
            .setSingleChoiceItems(options, current) { dialog, which ->
                prefs.edit().putInt(key, which).apply()
                dialog.dismiss()
                showSettings()
            }
            .setNegativeButton("나중에 설정") { _, _ ->
                showSettings()
            }
            .show()
    }

    private fun showSavedConnections() {
        val message = StringBuilder()

        for (blocked in selectedApps) {
            val key = "links_${mode}_$blocked"
            val linked = (prefs.getString(key, "") ?: "")
                .split("|")
                .filter { it.isNotBlank() }

            message.append(getAppName(blocked))
                .append("\n")

            if (linked.isEmpty()) {
                message.append("  연결 앱 없음\n")
            } else {
                linked.forEachIndexed { index, pkg ->
                    message.append("  ${index + 1}. ")
                        .append(getAppName(pkg))
                        .append("\n")
                }
            }

            message.append("\n")
        }

        android.app.AlertDialog.Builder(this)
            .setTitle("저장된 연결")
            .setMessage(
                if (message.isEmpty()) "저장된 연결이 없습니다."
                else message.toString()
            )
            .setPositiveButton("확인", null)
            .show()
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

    override fun onBackPressed() {
        showSettings()
    }
}
