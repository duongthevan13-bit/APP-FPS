package com.gamespace.redmi14c.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Chronometer
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.gamespace.redmi14c.MainActivity
import com.gamespace.redmi14c.PerformanceMonitor
import com.gamespace.redmi14c.R
import kotlin.math.abs

class GameOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var handleView: TextView? = null
    private var panelView: LinearLayout? = null
    private var handleParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var performanceStatus: TextView? = null
    private var performanceMonitor: PerformanceMonitor? = null
    private var serviceStartedAt = 0L
    private val performanceHandler = Handler(Looper.getMainLooper())
    private val performanceUpdate = object : Runnable {
        override fun run() {
            val target = performanceStatus ?: return
            val snapshot = performanceMonitor?.readSnapshot() ?: return
            val cpu = snapshot.cpuPercent?.let { "$it%" } ?: "--"
            val battery = snapshot.batteryTemperatureC?.let { String.format(java.util.Locale.getDefault(), "%.1f°C", it) } ?: "--"
            target.text = "RAM ${snapshot.usedRamMb}/${snapshot.totalRamMb} MB   CPU $cpu   Pin $battery\nNhiệt: ${snapshot.thermalStatus}"
            performanceHandler.postDelayed(this, PERFORMANCE_REFRESH_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        serviceStartedAt = SystemClock.elapsedRealtime()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, false).apply()
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            startAsForegroundService()
            if (handleView == null && panelView == null) showHandle()
            getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, true).apply()
        } catch (exception: Exception) {
            Toast.makeText(this, "Gaming Space không thể tạo cửa sổ nổi: ${exception.localizedMessage ?: "lỗi hệ thống"}", Toast.LENGTH_LONG).show()
            getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, false).apply()
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun startAsForegroundService() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Gaming Space đang hoạt động")
                .setContentText("Chạm để mở bảng điều khiển")
                .setSmallIcon(R.drawable.ic_notification)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Gaming Space đang hoạt động")
                .setContentText("Chạm để mở bảng điều khiển")
                .setSmallIcon(R.drawable.ic_notification)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build()
        }

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun showHandle() {
        if (handleView != null) return
        val handle = TextView(this).apply {
            text = "G\n•"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            background = rounded(RED, RED, 20)
            elevation = dp(8).toFloat()
            contentDescription = "Mở Gaming Space"
        }
        val params = WindowManager.LayoutParams(
            dp(48),
            dp(112),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            val savedPosition = getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE)
            x = savedPosition.getInt(KEY_HANDLE_X, dp(5)).coerceAtLeast(0)
            y = savedPosition.getInt(KEY_HANDLE_Y, 0)
        }
        handle.setOnClickListener { showPanel() }
        handle.setOnTouchListener(createHandleTouchListener(params))
        windowManager.addView(handle, params)
        handleView = handle
        handleParams = params
    }

    private fun createHandleTouchListener(params: WindowManager.LayoutParams): View.OnTouchListener {
        var downX = 0f
        var downY = 0f
        var moved = false
        return View.OnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > dp(5) || abs(dy) > dp(5)) moved = true
                    if (moved) {
                        params.x = (params.x - dx).toInt().coerceAtLeast(0)
                        val maxY = (resources.displayMetrics.heightPixels - dp(112)).coerceAtLeast(0)
                        params.y = (params.y + dy).toInt().coerceIn(-maxY, maxY)
                        try {
                            windowManager.updateViewLayout(view, params)
                        } catch (_: Exception) {
                            return@OnTouchListener false
                        }
                        downX = event.rawX
                        downY = event.rawY
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE).edit()
                            .putInt(KEY_HANDLE_X, params.x)
                            .putInt(KEY_HANDLE_Y, params.y)
                            .apply()
                    } else {
                        view.performClick()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
    }

    private fun showPanel() {
        removeHandle()
        if (panelView != null) return

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(PANEL, STROKE, 22)
            elevation = dp(12).toFloat()
        }

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBlock.addView(label("GAMING SPACE", 10, RED, true))
        titleBlock.addView(label("GAME DOCK", 20, WHITE, true))
        heading.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(label("LIVE", 10, GREEN, true).apply {
            setPadding(dp(9), dp(6), dp(9), dp(6))
                        background = rounded(PANEL_ALT, GREEN, 14)
        })
        panel.addView(heading)

        panel.addView(label("Menu nổi đang hoạt động", 13, WHITE, true).apply {
            setPadding(0, dp(14), 0, dp(4))
        })
        panel.addView(label("Chạm tay nắm ở cạnh màn hình để mở lại bảng này.", 11, MUTED).apply {
            setPadding(0, 0, 0, dp(12))
        })
        val liveMetrics = label("Đang đọc hiệu năng...", 10, GREEN, true).apply {
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(PANEL_ALT, STROKE, 12)
        }
        panel.addView(liveMetrics, spacedParams(2))

        panel.addView(label("THỜI GIAN MENU HOẠT ĐỘNG", 9, RED, true).apply {
            setPadding(0, dp(12), 0, dp(5))
        })
        val sessionTimer = Chronometer(this).apply {
            base = if (serviceStartedAt > 0L) serviceStartedAt else SystemClock.elapsedRealtime()
            format = "Đã hoạt động: %s"
            setTextColor(WHITE)
            textSize = 13f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(PANEL_ALT, STROKE, 12)
            start()
        }
        panel.addView(sessionTimer, spacedParams(2))

        panel.addView(label("CÔNG CỤ NHANH", 9, RED, true).apply {
            setPadding(0, dp(12), 0, dp(5))
        })
        panel.addView(panelButton("CÀI ĐẶT ÂM THANH") {
            openSystemSettings(Settings.ACTION_SOUND_SETTINGS)
        }, spacedParams(2))
        panel.addView(panelButton("CÀI ĐẶT MÀN HÌNH") {
            openSystemSettings(Settings.ACTION_DISPLAY_SETTINGS)
        }, spacedParams(6))
        panel.addView(panelButton("CÀI ĐẶT HỆ THỐNG") {
            openSystemSettings(Settings.ACTION_SETTINGS)
        }, spacedParams(6))

        panel.addView(panelButton("MỞ GAMING SPACE") {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            try {
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "Không mở được Gaming Space", Toast.LENGTH_SHORT).show()
            }
        }, matchWidthParams())

        panel.addView(panelButton("THU GỌN VỀ CẠNH MÀN HÌNH") {
            collapsePanel()
        }, spacedParams(8))

        panel.addView(panelButton("TẮT MENU NỔI", danger = true) {
            stopSelf()
        }, spacedParams(8))

        panel.addView(label("Phần 1 • Menu & Game Dock", 9, MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        })

        val params = WindowManager.LayoutParams(
            dp(276),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dp(8)
            y = 0
        }

        try {
            windowManager.addView(panel, params)
            panelView = panel
            panelParams = params
            performanceStatus = liveMetrics
            performanceMonitor = PerformanceMonitor(this)
            performanceHandler.removeCallbacks(performanceUpdate)
            performanceHandler.post(performanceUpdate)
        } catch (exception: Exception) {
            Toast.makeText(this, "Không thể mở Game Dock: ${exception.localizedMessage ?: "lỗi cửa sổ nổi"}", Toast.LENGTH_LONG).show()
            showHandle()
        }
    }

    private fun openSystemSettings(action: String) {
        try {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(this, "Không mở được trang cài đặt này", Toast.LENGTH_SHORT).show()
        }
    }

    private fun collapsePanel() {
        removePanel()
        showHandle()
    }

    private fun removeHandle() {
        val view = handleView ?: return
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
            // The window may already have been removed by the system.
        }
        handleView = null
        handleParams = null
    }

    private fun removePanel() {
        performanceHandler.removeCallbacks(performanceUpdate)
        performanceStatus = null
        performanceMonitor = null
        val view = panelView ?: return
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
            // The window may already have been removed by the system.
        }
        panelView = null
        panelParams = null
    }

    private fun panelButton(
        title: String,
        danger: Boolean = false,
        onClick: () -> Unit
    ): TextView = label(title, 11, if (danger) RED else WHITE, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(13), dp(12), dp(13))
        background = rounded(PANEL_ALT, if (danger) RED else STROKE, 12)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun label(value: String, size: Int, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        }

    private fun matchWidthParams(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(-1, -2)

    private fun spacedParams(spaceDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(spaceDp) }

    private fun rounded(fill: Int, stroke: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), stroke)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Gaming Space overlay",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Thông báo cho menu nổi Gaming Space đang bật"
                setShowBadge(false)
            }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        removePanel()
        removeHandle()
        getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, false).apply()
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val PREFS_OVERLAY = "gaming_space_overlay"
        const val KEY_ENABLED = "overlay_enabled"
        private const val KEY_HANDLE_X = "handle_x"
        private const val KEY_HANDLE_Y = "handle_y"

        private const val CHANNEL_ID = "gaming_space_overlay_channel"
        private const val NOTIFICATION_ID = 4101
        private const val PERFORMANCE_REFRESH_MS = 1_000L

        private const val RED = 0xFFFF3048.toInt()
        private const val WHITE = 0xFFF5F6F8.toInt()
        private const val MUTED = 0xFF969BA7.toInt()
        private const val GREEN = 0xFF54D69A.toInt()
        private const val PANEL = 0xFF111319.toInt()
        private const val PANEL_ALT = 0xFF222630.toInt()
        private const val STROKE = 0xFF3B414D.toInt()
    }
}
