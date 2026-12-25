package com.focusgate.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.graphics.Color
import android.widget.*

class MainActivity : Activity() {

    private lateinit var layout: LinearLayout
    private lateinit var mode: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showModeScreen()
    }

    private fun setupLayout() {
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 28, 28, 28)
            setBackgroundColor(Color.rgb(245, 247, 255))
        }
    }

    private fun addTitle(text: String) {
        layout.addView(TextView(this).apply {
            this.text = text
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(45, 55, 90))
            setPadding(0, 20, 0, 30)
        })
    }

    private fun addButton(text: String, action: () -> Unit) {
        layout.addView(Button(this).apply {
            this.text = text
            textSize = 16f
            setOnClickListener { action() }
        })
    }

    private fun showModeScreen() {
        setupLayout()
        addTitle("FOCUS GATE")

        layout.addView(TextView(this).apply {
            text = "집중 모드를 선택해 주세요."
            textSize = 17f
        })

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
            showSettingsScreen()
        }

        setContentView(layout)
    }

    private fun showSettingsScreen() {
        setupLayout()
        addTitle("$mode 설정")

        layout.addView(TextView(this).apply {
            text = "집중할 때 제한할 앱과 연결할 앱을 설정합니다."
            textSize = 16f
        })

        addButton("제한할 앱 선택") {
            Toast.makeText(
                this,
                "앱 선택 기능은 다음 단계에서 연결할게요.",
                Toast.LENGTH_LONG
            ).show()
        }

        addButton("집중 시간 설정") {
            Toast.makeText(
                this,
                "집중 시간 설정은 다음 단계에서 연결할게요.",
                Toast.LENGTH_LONG
            ).show()
        }

        addButton("저장") {
            Toast.makeText(this, "설정이 저장되었습니다.", Toast.LENGTH_SHORT).show()
        }

        addButton("이전 화면") {
            showModeScreen()
        }

        setContentView(layout)
    }
}
