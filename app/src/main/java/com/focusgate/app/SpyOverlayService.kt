
package com.focusgate.app

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class SpyOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var overlayView: FrameLayout? = null
    private var blockedPackage = ""

    private val handler = Handler(Looper.getMainLooper())

    private val reblockRunnable = Runnable {
        showBlockScreen()
    }

    companion object {
        const val ACTION_SHOW = "com.focusgate.app.SHOW_BLOCK"
        const val ACTION_HIDE = "com.focusgate.app.HIDE_BLOCK"
        const val EXTRA_PACKAGE = "blocked_package"
    }

    override fun onCreate() {
        super.onCreate()
        windowManager =
            getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        when (intent?.action) {
            ACTION_HIDE -> hideBlockScreen()

            ACTION_SHOW -> {
                blockedPackage =
                    intent.getStringExtra(EXTRA_PACKAGE) ?: ""

                if (blockedPackage.isNotBlank()) {
                    showBlockScreen()
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun overlayType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun showBlockScreen() {
        if (overlayView != null) return

        val prefs = getSharedPreferences(
            "FOCUS_GATE",
            MODE_PRIVATE
        )

        val allowedUntil = prefs.getLong(
            "link_allowed_until_$blockedPackage",
            0L
        )

        if (System.currentTimeMillis() < allowedUntil) {
            return
        }

        val linkedPackage = prefs.getString(
            "linked_$blockedPackage",
            ""
        ) ?: ""

        // 화면 전체 배경
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(25, 27, 35))
        }

        // 화면 중앙에 배치할 내용
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "지금은 사용할 수 없어요"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val description = TextView(this).apply {
            text = "집중 시간을 지켜보세요."
            textSize = 16f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 35)
        }

        layout.addView(
            title,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        layout.addView(
            description,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        if (linkedPackage.isNotBlank()) {
            val linkedButton = Button(this).apply {
                text = "연결 앱으로 이동"
                textSize = 17f

                setOnClickListener {
                    openLinkedApp(linkedPackage)
                }
            }

            layout.addView(linkedButton)
        }

        val allowButton = Button(this).apply {
            text = "잠시 허용"
            textSize = 17f

            setOnClickListener {
                allowTemporarily()
            }
        }

        layout.addView(allowButton)

        // 내용 전체를 화면 정중앙에 배치
        val centeredParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )

        root.addView(layout, centeredParams)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        try {
            windowManager.addView(root, params)
            overlayView = root
        } catch (e: Exception) {
            overlayView = null
            e.printStackTrace()
        }
    }

    private fun openLinkedApp(targetPackage: String) {
        if (targetPackage == blockedPackage) {
            Toast.makeText(
                this,
                "제한 앱과 연결 앱이 같아요.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val launchIntent =
            packageManager.getLaunchIntentForPackage(targetPackage)

        if (launchIntent == null) {
            Toast.makeText(
                this,
                "연결 앱을 실행할 수 없어요.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        try {
            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )

            startActivity(launchIntent)
            hideBlockScreen()
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "연결 앱을 열지 못했어요.",
                Toast.LENGTH_SHORT
            ).show()
            e.printStackTrace()
        }
    }

    private fun allowTemporarily() {
        val prefs = getSharedPreferences(
            "FOCUS_GATE",
            MODE_PRIVATE
        )

        val minutes = prefs.getInt(
            "link_allowed_minutes",
            5
        ).coerceAtLeast(1)

        val allowedUntil =
            System.currentTimeMillis() + minutes * 60_000L

        prefs.edit()
            .putLong(
                "link_allowed_until_$blockedPackage",
                allowedUntil
            )
            .putString(
                "link_allowed_package",
                blockedPackage
            )
            .putLong(
                "link_allowed_until",
                allowedUntil
            )
            .apply()

        hideBlockScreen()

        handler.removeCallbacks(reblockRunnable)
        handler.postDelayed(
            reblockRunnable,
            minutes * 60_000L
        )
    }

    private fun hideBlockScreen() {
        handler.removeCallbacks(reblockRunnable)

        overlayView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        overlayView = null
    }

    override fun onDestroy() {
        hideBlockScreen()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}
