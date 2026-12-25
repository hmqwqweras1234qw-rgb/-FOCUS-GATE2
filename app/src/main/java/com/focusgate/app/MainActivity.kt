package com.focusgate.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import android.graphics.Color

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 28, 28, 28)
            setBackgroundColor(Color.rgb(245, 247, 255))
        }

        val title = TextView(this).apply {
            text = "FOCUS GATE"
            textSize = 30f
            setTextColor(Color.rgb(45, 55, 90))
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "집중을 시작할 준비가 되었나요?"
            textSize = 16f
            gravity = Gravity.CENTER
        }

        val modes = arrayOf("공부 모드", "업무 모드", "자유 모드", "사용자 지정")
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            modes
        )

        val status = TextView(this).apply {
            text = "모드를 선택해 주세요."
            textSize = 16f
            gravity = Gravity.CENTER
        }

        spinner.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>,
                    view: android.view.View?,
                    position: Int,
                    id: Long
                ) {
                    val selected = modes[position]
                    getSharedPreferences("focus_gate", MODE_PRIVATE)
                        .edit()
                        .putString("mode", selected)
                        .apply()
                    status.text = "$selected 선택됨"
                }

                override fun onNothingSelected(
                    parent: android.widget.AdapterView<*>
                ) {}
            }

        layout.addView(title)
        layout.addView(subtitle)
        layout.addView(spinner)
        layout.addView(status)

        setContentView(layout)
    }
}
