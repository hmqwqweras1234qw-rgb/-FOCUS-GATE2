package com.focusgate.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import android.graphics.Color
import android.content.pm.PackageManager

class MainActivity : Activity() {

    private lateinit var layout: LinearLayout
    private lateinit var mode: String
    private val selectedApps = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        mode = getSharedPreferences("focus_gate", MODE_PRIVATE)
            .getString("mode", "공부 모드") ?: "공부 모드"

        selectedApps.addAll(
            getSharedPreferences("focus_gate", MODE_PRIVATE)
                .getStringSet("blocked_$mode", emptySet()) ?: emptySet()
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
        setupLayout()

        layout.addView(TextView(this).apply {
            text = "$mode 설정"
            textSize = 26f
            setTextColor(Color.rgb(45, 55, 90))
            gravity = Gravity.CENTER
        })

        addButton("제한할 앱 선택") {
            showAppList()
        }

        addButton("저장된 앱 확인") {
            Toast.makeText(
                this,
                "선택한 앱: ${selectedApps.size}개",
                Toast.LENGTH_SHORT
            ).show()
        }

        addButton("저장") {
            saveApps()
        }

        setContentView(layout)
    }

    private fun showAppList() {
        setupLayout()

        layout.addView(TextView(this).apply {
            text = "제한할 앱을 선택해 주세요."
            textSize = 21f
            setTextColor(Color.BLACK)
        })

        val scrollView = ScrollView(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        try {
            val apps = packageManager
                .getInstalledApplications(PackageManager.GET_META_DATA)
                .filter {
                    it.packageName != packageName &&
                    packageManager.getLaunchIntentForPackage(it.packageName) != null
                }
                .sortedBy {
                    packageManager.getApplicationLabel(it).toString()
                }

            for (app in apps) {
                val name = packageManager.getApplicationLabel(app).toString()

                val checkBox = CheckBox(this).apply {
                    text = name
                    textSize = 16f
                    isChecked = selectedApps.contains(app.packageName)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) {
                            selectedApps.add(app.packageName)
                        } else {
                            selectedApps.remove(app.packageName)
                        }
                    }
                }

                list.addView(checkBox)
            }

            if (apps.isEmpty()) {
                list.addView(TextView(this).apply {
                    text = "표시할 앱이 없습니다."
                })
            }

        } catch (e: Exception) {
            list.addView(TextView(this).apply {
                text = "앱 목록을 불러오지 못했습니다."
            })
        }

        scrollView.addView(list)
        layout.addView(
            scrollView,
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

        setContentView(layout)
    }

    private fun saveApps() {
        getSharedPreferences("focus_gate", MODE_PRIVATE)
            .edit()
            .putStringSet("blocked_$mode", selectedApps.toSet())
            .apply()

        Toast.makeText(
            this,
            "${selectedApps.size}개 앱 저장 완료!",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun addButton(text: String, action: () -> Unit) {
        layout.addView(Button(this).apply {
            this.text = text
            setOnClickListener { action() }
        })
    }
}
