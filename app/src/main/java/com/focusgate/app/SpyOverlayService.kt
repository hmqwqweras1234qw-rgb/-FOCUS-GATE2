
package com.focusgate.app

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView

class SpyOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var eyeView: TextView? = null
    private var deleteView: TextView? = null

    private var startX = 0
    private var startY = 0
    private var touchX = 0f
    private var touchY = 0f
    private var dragging = false

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        // 삭제 상태가 아니면 눈 표시
        val hidden = getSharedPreferences(
            "FOCUS_GATE",
            MODE_PRIVATE
        ).getBoolean("overlay_eye_hidden", false)

        if (!hidden) {
            showEye()
        }
    }

    private fun overlayType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun showEye() {
        if (eyeView != null) return

        val eye = TextView(this).apply {
            text = "👁"
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(45, 48, 58))
            setPadding(18, 12, 18, 12)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 30
            y = 300
        }

        eyeView = eye

        eye.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()

                    if (kotlin.math.abs(dx) > 5 ||
                        kotlin.math.abs(dy) > 5
                    ) {
                        dragging = true
                        showDeleteArea()
                    }

                    params.x = startX + dx
                    params.y = startY + dy

                    try {
                        windowManager.updateViewLayout(eye, params)
                    } catch (_: Exception) {
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (dragging &&
                        isOverDeleteArea(event.rawX, event.rawY)
                    ) {
                        removeEye()
                    }

                    hideDeleteArea()
                    true
                }

                else -> false
            }
        }

        try {
            windowManager.addView(eye, params)
        } catch (_: Exception) {
            eyeView = null
            stopSelf()
        }
    }

    private fun showDeleteArea() {
        if (deleteView != null) return

        val view = TextView(this).apply {
            text = "🗑  눈 표시 제거"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(160, 45, 45))
            setPadding(30, 20, 30, 20)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 100
        }

        try {
            windowManager.addView(view, params)
            deleteView = view
        } catch (_: Exception) {
        }
    }

    private fun isOverDeleteArea(x: Float, y: Float): Boolean {
        val view = deleteView ?: return false
        val location = IntArray(2)
        view.getLocationOnScreen(location)

        return x >= location[0] &&
            x <= location[0] + view.width &&
            y >= location[1] &&
            y <= location[1] + view.height
    }

    private fun hideDeleteArea() {
        deleteView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        deleteView = null
    }

    private fun removeEye() {
        eyeView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }

        eyeView = null

        // 눈 표시만 숨기고 감시 서비스는 유지
        getSharedPreferences("FOCUS_GATE", MODE_PRIVATE)
            .edit()
            .putBoolean("overlay_eye_hidden", true)
            .apply()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        // 삭제 상태를 해제하지 않음
        val hidden = getSharedPreferences(
            "FOCUS_GATE",
            MODE_PRIVATE
        ).getBoolean("overlay_eye_hidden", false)

        if (!hidden) {
            showEye()
        }

        return START_STICKY
    }

    override fun onDestroy() {
        hideDeleteArea()

        eyeView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }

        eyeView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
