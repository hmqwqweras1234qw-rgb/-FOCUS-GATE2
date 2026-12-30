Skip to content
Install GitHub Mobile for Android
GitHub Mobile for Android
hmqwqweras1234qw-rgb
-FOCUS-GATE2
Repository navigation
Code
Issues
Pull requests
Actions
Projects
Wiki
Security and quality
Insights
Settings
Build FOCUS GATE APK
Update accessibility_service_config.xml #117
All jobs
Run details
Annotations
1 error and 2 warnings
build
failed 1 minute ago in 42s
Search logs
2s
1s
0s
12s
8s
12s
Run gradle --no-daemon assembleDebug
To honour the JVM settings for this build a single-use Daemon process will be forked. For more on this, please refer to https://docs.gradle.org/8.9/userguide/gradle_daemon.html#sec:disabling_the_daemon in the Gradle documentation.
Daemon will be stopped at the end of the build 
> Task :app:preBuild UP-TO-DATE
> Task :app:preDebugBuild UP-TO-DATE
> Task :app:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :app:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :app:generateDebugResValues
> Task :app:checkDebugAarMetadata
> Task :app:mapDebugSourceSetPaths
> Task :app:generateDebugResources
> Task :app:packageDebugResources
> Task :app:mergeDebugResources FAILED
[Fatal Error] accessibility_service_config.xml:2:6: The processing instruction target matching "[xX][mM][lL]" is not allowed.


> Task :app:parseDebugLocalResources FAILED
FAILURE: Build completed with 2 failures.
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run-1798604763805.json

1: Task failed with an exception.
-----------
* What went wrong:
Execution failed for task ':app:mergeDebugResources'.
> A failure occurred while executing com.android.build.gradle.internal.res.ResourceCompilerRunnable
   > Resource compilation failed (Failed to compile resource file: /home/runner/work/-FOCUS-GATE2/-FOCUS-GATE2/app/src/main/res/xml/accessibility_service_config.xml: . Cause: javax.xml.stream.XMLStreamException: ParseError at [row,col]:[2,6]
     Message: The processing instruction target matching "[xX][mM][lL]" is not allowed.). Check logs for more details.

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights.
> Get more help at https://help.gradle.org.
==============================================================================

2: Task failed with an exception.
-----------
* What went wrong:
Execution failed for task ':app:parseDebugLocalResources'.
> A failure occurred while executing com.android.build.gradle.internal.res.ParseLibraryResourcesTask$ParseResourcesRunnable
   > Failed to parse XML file '/home/runner/work/-FOCUS-GATE2/-FOCUS-GATE2/app/build/intermediates/packaged_res/debug/packageDebugResources/xml/accessibility_service_config.xml'

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights.
7 actionable tasks: 7 executed
> Get more help at https://help.gradle.org.
==============================================================================

BUILD FAILED in 12s
Error: Process completed with exit code 1.
0s
3s
0s
0s
0s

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
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class SpyOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var overlayView: LinearLayout? = null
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

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.rgb(25, 27, 35))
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

        // 연결 앱으로 이동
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

        layout.addView(title)
        layout.addView(description)

        if (linkedPackage.isNotBlank()) {
            // 연결 앱 버튼은 위쪽에 표시
        }

        layout.addView(allowButton)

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
            windowManager.addView(layout, params)
            overlayView = layout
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

        hideBlockScreen()

        try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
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
            System.currentTimeMillis() +
                minutes * 60_000L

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

    override fun onBind(intent: Intent?): IBinder? = null
}
