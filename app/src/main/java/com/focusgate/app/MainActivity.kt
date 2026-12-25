package com.focusgate.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.graphics.Color
import android.widget.*
import android.content.pm.PackageManager

class MainActivity : Activity() {

    private lateinit var layout: LinearLayout
    private lateinit var mode: String
    private val selectedApps = mutableSetOf<String>()
    private var onAppList = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("focus_gate", MODE_PRIVATE)
        mode = prefs.getString("mode", "공부 모드") ?: "공부 모드"

        selectedApps.addAll(
            prefs.getStringSet("blocked_$mode", emptySet()) ?: emptySet()
        )

        showSettings()
    }

    private fun setupLayout() {
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(Color.rgb(245, 247, 255))
        }
    }

    private fun showSettings() {
        onAppList = false
        setupLayout()

        addTitle("$mode 설정")

        addButton("제한할 앱 선택") {
            showAppList()
        }

        addButton("선택한 앱 확인") {
            val names = selectedApps.mapNotNull {
                try {
                    packageManager.getApplicationLabel(
                        packageManager.getApplicationInfo(it, 0)
                    ).toString()
                } catch (e: Exception) {
                    null
                }
            }

            AlertDialogBuilder(names)
        }

        addButton("저장") {
            saveApps()
            Toast.makeText(this, "저장 완료!", Toast.LENGTH_SHORT).show()
        }

        addButton("모드 다시 선택") {
            showModeScreen()
        }

        setContentView(layout)
    }

    private fun showAppList() {
        onAppList = true
        setupLayout()

        addTitle("제한할 앱 선택")

        val countText = TextView(this).apply {
            text = "선택한 앱: ${selectedApps.size}개"
            textSize = 16f
        }
        layout.addView(countText)

        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val apps = packageManager.getInstalledApplications(
            PackageManager.GET_META_DATA
        ).filter {
            it.packageName != packageName &&
            packageManager.getLaunchIntentForPackage(it.packageName) != null
        }.sortedBy {
            packageManager.getApplicationLabel(it).toString()
        }

        for (app in apps) {
            val check = CheckBox(this).apply {
                text = packageManager.getApplicationLabel(app).toString()
                textSize = 16f
                isChecked = selectedApps.contains(app.packageName)

                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedApps.add(app.packageName)
                    else selectedApps.remove(app.packageName)

                    countText.text = "선택한 앱: ${selectedApps.size}개"
                    saveApps()
                }
            }

            list.addView(check)
        }

        scroll.addView(list)

        layout.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        addButton("선택 완료") {
            saveApps()
            showSettings()
        }

        addButton("취소하고 돌아가기") {
            showSettings()
        }

        setContentView(layout)
    }

    private fun saveApps() {
        getSharedPreferences("focus_gate", MODE_PRIVATE)
            .edit()
            .putStringSet("blocked_$mode", selectedApps.toSet())
            .apply()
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

    private fun showModeScreen() {
        setupLayout()
        addTitle("FOCUS GATE")

        val modes = arrayOf("공부 모드", "업무 모드", "자유 모드", "사용자 지정")
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            modes
        )

        layout.addView(spinner)

        addButton("다음으로") {
            mode = spinner.selectedItem.toString()
            getSharedPreferences("focus_gate", MODE_PRIVATE)
                .edit().putString("mode", mode).apply()

            selectedApps.clear()
            selectedApps.addAll(
                getSharedPreferences("focus_gate", MODE_PRIVATE)
                    .getStringSet("blocked_$mode", emptySet()) ?: emptySet()
            )

            showSettings()
        }

        setContentView(layout)
    }

    override fun onBackPressed() {
        if (onAppList) {
            saveApps()
            showSettings()
        } else {
            super.onBackPressed()
        }
    }

    private fun AlertDialogBuilder(names: List<String>) {
        android.app.AlertDialog.Builder(this)
            .setTitle("선택한 앱")
            .setItems(names.toTypedArray(), null)
            .setPositiveButton("확인", null)
            .show()
    }
}
