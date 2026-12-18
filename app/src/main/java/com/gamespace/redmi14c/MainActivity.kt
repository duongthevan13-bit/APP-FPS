package com.gamespace.redmi14c

import android.Manifest
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.gamespace.redmi14c.overlay.GameOverlayService
import java.util.Locale

private data class LaunchableApp(
    val packageName: String,
    val label: String,
    val icon: android.graphics.drawable.Drawable,
    val isGameCategory: Boolean
)

class MainActivity : Activity() {

    private val prefs by lazy { getSharedPreferences(PREFS_GAMES, MODE_PRIVATE) }
    private var selectedPackages: MutableSet<String> = mutableSetOf()
    private lateinit var rootContent: LinearLayout
    private lateinit var overlayStatus: TextView
    private var pendingOverlayStart = false
    private lateinit var performanceMonitor: PerformanceMonitor
    private lateinit var ramValue: TextView
    private lateinit var cpuValue: TextView
    private lateinit var temperatureValue: TextView
    private lateinit var thermalValue: TextView
    private lateinit var modeDescription: TextView
    private val performanceHandler = Handler(Looper.getMainLooper())
    private val performanceUpdate = object : Runnable {
        override fun run() {
            if (::performanceMonitor.isInitialized && ::ramValue.isInitialized) {
                updatePerformanceViews()
                performanceHandler.postDelayed(this, PERFORMANCE_REFRESH_MS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedPackages = loadSelectedPackages()
        performanceMonitor = PerformanceMonitor(this)
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        performanceHandler.removeCallbacks(performanceUpdate)
        performanceHandler.post(performanceUpdate)
        if (::overlayStatus.isInitialized) updateOverlayStatus()
        if (pendingOverlayStart && Settings.canDrawOverlays(this)) {
            pendingOverlayStart = false
            continueOverlayStart()
        }
    }

    override fun onPause() {
        performanceHandler.removeCallbacks(performanceUpdate)
        super.onPause()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_OVERLAY) {
            if (Settings.canDrawOverlays(this) && pendingOverlayStart) {
                pendingOverlayStart = false
                continueOverlayStart()
            } else {
                updateOverlayStatus()
            }
        }
    }

    @Deprecated("The platform callback is used to keep this app dependency-free.")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATIONS) {
            startOverlayService()
        }
    }

    private fun buildScreen() {
        window.statusBarColor = Color.rgb(9, 10, 13)
        window.navigationBarColor = Color.rgb(9, 10, 13)
        window.decorView.systemUiVisibility = 0

        val scroll = ScrollView(this).apply {
            setBackgroundColor(BG)
            clipToPadding = false
            isFillViewport = true
        }
        rootContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(28))
        }
        scroll.addView(rootContent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            scroll.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(0, bars.top, 0, bars.bottom)
                insets
            }
        }

        setContentView(scroll)
        renderContent()
    }

    private fun renderContent() {
        rootContent.removeAllViews()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(text("GAMING SPACE", 13, RED, true, letterSpacing = 0.12f))
        brand.addView(text("Control your game", 23, WHITE, true))
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(text("BETA 01", 11, MUTED, true).apply {
            setPadding(dp(11), dp(7), dp(11), dp(7))
            background = rounded(CARD_ALT, RED, 18f, 1)
        })
        rootContent.addView(header)

        val hero = card().apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        hero.addView(text("REDMI 14C READY", 11, RED, true, letterSpacing = 0.1f))
        hero.addView(text("Your game.\nYour space.", 29, WHITE, true).apply {
            setPadding(0, dp(8), 0, dp(8))
        })
        hero.addView(text("Bảng điều khiển chơi game độc lập cho HyperOS. Không cần root; Shizuku không bắt buộc.", 13, MUTED))
        val heroParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) }
        rootContent.addView(hero, heroParams)

        addSectionTitle("GAME DOCK", "Danh sách trò chơi")
        val gameHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        gameHeader.addView(text("${selectedPackages.size} trò chơi đã thêm", 12, MUTED), LinearLayout.LayoutParams(0, -2, 1f))
        val addButton = actionButton("+ THÊM GAME", filled = false).apply {
            setOnClickListener { showAddGamesDialog() }
        }
        gameHeader.addView(addButton)
        rootContent.addView(gameHeader)

        val selectedApps = loadLaunchableApps().filter { it.packageName in selectedPackages }
        if (selectedApps.isEmpty()) {
            val empty = card().apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(15), dp(16), dp(15), dp(16))
            }
            empty.addView(text("Chưa có trò chơi nào", 15, WHITE, true))
            empty.addView(text("Thêm game từ danh sách ứng dụng trên máy để tạo Game Dock riêng.", 12, MUTED).apply {
                setPadding(0, dp(5), 0, 0)
            })
            rootContent.addView(empty, topMargin(10))
        } else {
            selectedApps.forEach { app ->
                rootContent.addView(gameRow(app), topMargin(8))
            }
        }

        addSectionTitle("IN-GAME PANEL", "Menu nổi trong game")
        val overlayCard = card().apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusRow.addView(text("EDGE PANEL", 14, WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        overlayStatus = text("ĐANG TẮT", 10, MUTED, true).apply {
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = rounded(CARD_ALT, STROKE, 16f, 1)
        }
        statusRow.addView(overlayStatus)
        overlayCard.addView(statusRow)
        overlayCard.addView(text("Hiện tay nắm đỏ ở cạnh màn hình. Chạm vào để mở Game Dock bất cứ lúc nào.", 12, MUTED).apply {
            setPadding(0, dp(8), 0, dp(14))
        })
        val overlayButton = actionButton("BẬT MENU NỔI", filled = true).apply {
            setOnClickListener { toggleOverlay() }
        }
        overlayCard.addView(overlayButton, LinearLayout.LayoutParams(-1, dp(48)))
        val permissionButton = actionButton("CẤP QUYỀN HIỂN THỊ TRÊN ỨNG DỤNG KHÁC", filled = false).apply {
            setOnClickListener { requestOverlayPermission() }
        }
        overlayCard.addView(permissionButton, topMargin(9))
        rootContent.addView(overlayCard, topMargin(8))

        addSectionTitle("LIVE MONITOR", "Theo dõi hiệu năng")
        val monitorCard = card().apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(15), dp(15), dp(15))
        }
        val metricRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val ramColumn = metricColumn("RAM", "Đang đọc...")
        ramValue = ramColumn.second
        metricRow.addView(ramColumn.first, LinearLayout.LayoutParams(0, -2, 1f))
        val cpuColumn = metricColumn("CPU", "Đang đọc...")
        cpuValue = cpuColumn.second
        metricRow.addView(cpuColumn.first, LinearLayout.LayoutParams(0, -2, 1f))
        val tempColumn = metricColumn("PIN", "Đang đọc...")
        temperatureValue = tempColumn.second
        metricRow.addView(tempColumn.first, LinearLayout.LayoutParams(0, -2, 1f))
        monitorCard.addView(metricRow)
        thermalValue = text("Trạng thái nhiệt: đang đọc...", 11, MUTED).apply {
            setPadding(0, dp(12), 0, dp(12))
        }
        monitorCard.addView(thermalValue)
        monitorCard.addView(text("CHẾ ĐỘ SỬ DỤNG", 10, RED, true).apply {
            setPadding(0, dp(4), 0, dp(8))
        })
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        listOf("Tiết kiệm", "Cân bằng", "Hiệu năng").forEach { mode ->
            val modeButton = actionButton(mode, filled = false).apply {
                setOnClickListener {
                    getSharedPreferences(PERFORMANCE_PREFS, MODE_PRIVATE).edit()
                        .putString(KEY_PERFORMANCE_MODE, mode).apply()
                    updatePerformanceMode()
                }
            }
            modeRow.addView(modeButton, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                if (mode != "Tiết kiệm") marginStart = dp(5)
            })
        }
        monitorCard.addView(modeRow)
        modeDescription = text("", 11, MUTED).apply { setPadding(0, dp(9), 0, 0) }
        monitorCard.addView(modeDescription)
        rootContent.addView(monitorCard, topMargin(8))
        updatePerformanceMode()

        addSectionTitle("SAFE BY DESIGN", "Giới hạn giám sát")
        val safety = card().apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(15), dp(15), dp(15))
        }
        safety.addView(text("Chỉ đọc chỉ số hệ thống", 14, WHITE, true))
        safety.addView(text("CPU là mức sử dụng toàn hệ thống; nhiệt độ là nhiệt độ pin nếu Android cung cấp. FPS chính xác không khả dụng qua API công khai thông thường. Các chế độ chỉ lưu lựa chọn hồ sơ, không tự ép xung CPU/GPU hay thay đổi governor.", 12, MUTED).apply {
            setPadding(0, dp(5), 0, 0)
        })
        rootContent.addView(safety)

        rootContent.addView(text("GAMING SPACE  •  PART 2  •  v0.2.0", 10, MUTED, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, 0)
        })
        updateOverlayStatus()
    }
    private fun metricColumn(title: String, initialValue: String): Pair<LinearLayout, TextView> {
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(text(title, 9, MUTED, true))
        val value = text(initialValue, 15, WHITE, true).apply { setPadding(0, dp(4), 0, 0) }
        column.addView(value)
        return column to value
    }

    private fun updatePerformanceViews() {
        val snapshot = performanceMonitor.readSnapshot()
        ramValue.text = if (snapshot.totalRamMb > 0) {
            "${snapshot.usedRamMb}/${snapshot.totalRamMb} MB"
        } else "N/A"
        cpuValue.text = snapshot.cpuPercent?.let { "$it%" } ?: "Đang lấy mẫu"
        temperatureValue.text = snapshot.batteryTemperatureC?.let { String.format(Locale.getDefault(), "%.1f°C", it) } ?: "N/A"
        thermalValue.text = "Trạng thái nhiệt: ${snapshot.thermalStatus}"
    }

    private fun updatePerformanceMode() {
        if (!::modeDescription.isInitialized) return
        val mode = getSharedPreferences(PERFORMANCE_PREFS, MODE_PRIVATE)
            .getString(KEY_PERFORMANCE_MODE, "Cân bằng") ?: "Cân bằng"
        modeDescription.text = when (mode) {
            "Tiết kiệm" -> "Ưu tiên giảm tiêu thụ điện. Đây là hồ sơ lựa chọn trong ứng dụng, không tự thay đổi giới hạn hệ thống."
            "Hiệu năng" -> "Ưu tiên theo dõi khi chơi game. Không ép xung hoặc vô hiệu hóa cơ chế bảo vệ nhiệt."
            else -> "Cân bằng giữa theo dõi và mức tiêu thụ tài nguyên của Gaming Space."
        }
    }

    private fun addSectionTitle(kicker: String, title: String) {
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(23), 0, dp(9))
        }
        section.addView(text(kicker, 10, RED, true, letterSpacing = 0.12f))
        section.addView(text(title, 19, WHITE, true).apply { setPadding(0, dp(3), 0, 0) })
        rootContent.addView(section)
    }

    private fun gameRow(app: LaunchableApp): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(10), dp(10))
            background = rounded(CARD, STROKE, 16f, 1)
        }
        val icon = ImageView(this).apply {
            setImageDrawable(app.icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(42), dp(42)))
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(8), 0)
        }
        info.addView(text(app.label, 14, WHITE, true, maxLines = 1))
        info.addView(text(if (app.isGameCategory) "ỨNG DỤNG TRÒ CHƠI" else app.packageName, 9, MUTED, maxLines = 1))
        row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(actionButton("MỞ", filled = false).apply {
            setOnClickListener { launchPackage(app.packageName) }
        })
        row.setOnLongClickListener {
            AlertDialog.Builder(this)
                .setTitle("Xóa ${app.label}?")
                .setMessage("Ứng dụng sẽ bị xóa khỏi Game Dock, không bị gỡ khỏi điện thoại.")
                .setNegativeButton("HỦY", null)
                .setPositiveButton("XÓA") { _, _ ->
                    selectedPackages.remove(app.packageName)
                    saveSelectedPackages()
                    renderContent()
                }
                .show()
            true
        }
        return row
    }

    private fun showAddGamesDialog() {
        val apps = loadLaunchableApps()
        if (apps.isEmpty()) {
            Toast.makeText(this, "Không tìm thấy ứng dụng có thể mở", Toast.LENGTH_SHORT).show()
            return
        }
        val labels: Array<CharSequence> = apps.map { if (it.isGameCategory) "🎮  ${it.label}" else it.label }.toTypedArray()
        val checked = BooleanArray(apps.size) { apps[it].packageName in selectedPackages }
        AlertDialog.Builder(this)
            .setTitle("Thêm ứng dụng vào Game Dock")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val packageName = apps[which].packageName
                if (isChecked) selectedPackages.add(packageName) else selectedPackages.remove(packageName)
            }
            .setNegativeButton("HỦY") { _, _ -> selectedPackages = loadSelectedPackages() }
            .setPositiveButton("LƯU") { _, _ ->
                saveSelectedPackages()
                renderContent()
            }
            .setOnCancelListener { selectedPackages = loadSelectedPackages() }
            .show()
    }

    private fun loadLaunchableApps(): List<LaunchableApp> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val results: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= 33) {
            packageManager.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, 0)
        }

        return results.mapNotNull { resolveInfo ->
            val activityInfo = resolveInfo.activityInfo ?: return@mapNotNull null
            val packageName = activityInfo.packageName ?: return@mapNotNull null
            if (packageName == packageNameOfThisApp()) return@mapNotNull null
            val appInfo = activityInfo.applicationInfo ?: return@mapNotNull null
            LaunchableApp(
                packageName = packageName,
                label = resolveInfo.loadLabel(packageManager)?.toString()?.takeIf { it.isNotBlank() } ?: packageName,
                icon = resolveInfo.loadIcon(packageManager),
                isGameCategory = appInfo.category == ApplicationInfo.CATEGORY_GAME
            )
        }.distinctBy { it.packageName }
            .sortedWith(compareByDescending<LaunchableApp> { it.isGameCategory }.thenBy { it.label.lowercase(Locale.getDefault()) })
    }

    private fun packageNameOfThisApp(): String = packageName

    private fun launchPackage(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            Toast.makeText(this, "Không thể mở ứng dụng này", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(launchIntent)
        } catch (_: Exception) {
            Toast.makeText(this, "Không thể mở ứng dụng này", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleOverlay() {
        val overlayPrefs = getSharedPreferences(GameOverlayService.PREFS_OVERLAY, MODE_PRIVATE)
        if (overlayPrefs.getBoolean(GameOverlayService.KEY_ENABLED, false)) {
            overlayPrefs.edit().putBoolean(GameOverlayService.KEY_ENABLED, false).apply()
            stopService(Intent(this, GameOverlayService::class.java))
            updateOverlayStatus()
            return
        }
        requestOverlayPermission()
    }

    private fun requestOverlayPermission() {
        if (!Settings.canDrawOverlays(this)) {
            pendingOverlayStart = true
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            try {
                startActivityForResult(intent, REQUEST_OVERLAY)
            } catch (_: Exception) {
                pendingOverlayStart = false
                Toast.makeText(this, "Không mở được trang cấp quyền cửa sổ nổi", Toast.LENGTH_LONG).show()
            }
            return
        }
        continueOverlayStart()
    }

    private fun continueOverlayStart() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            return
        }
        startOverlayService()
    }

    private fun startOverlayService() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Bạn chưa cấp quyền hiển thị trên ứng dụng khác", Toast.LENGTH_LONG).show()
            updateOverlayStatus()
            return
        }
        try {
            val intent = Intent(this, GameOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            getSharedPreferences(GameOverlayService.PREFS_OVERLAY, MODE_PRIVATE)
                .edit().putBoolean(GameOverlayService.KEY_ENABLED, true).apply()
            Toast.makeText(this, "Đã gửi yêu cầu bật Game Dock", Toast.LENGTH_SHORT).show()
        } catch (exception: Exception) {
            getSharedPreferences(GameOverlayService.PREFS_OVERLAY, MODE_PRIVATE)
                .edit().putBoolean(GameOverlayService.KEY_ENABLED, false).apply()
            Toast.makeText(this, "Không thể bật menu nổi: ${exception.localizedMessage ?: "lỗi hệ thống"}", Toast.LENGTH_LONG).show()
        }
        updateOverlayStatus()
    }

    private fun updateOverlayStatus() {
        if (!::overlayStatus.isInitialized) return
        val overlayEnabled = getSharedPreferences(GameOverlayService.PREFS_OVERLAY, MODE_PRIVATE)
            .getBoolean(GameOverlayService.KEY_ENABLED, false)
        val hasPermission = Settings.canDrawOverlays(this)
        val enabled = overlayEnabled && hasPermission
        overlayStatus.text = if (enabled) "ĐANG BẬT" else if (hasPermission) "SẴN SÀNG" else "CHƯA CẤP QUYỀN"
        overlayStatus.setTextColor(if (enabled) GREEN else if (hasPermission) AMBER else MUTED)
        overlayStatus.background = rounded(CARD_ALT, if (enabled) GREEN else STROKE, 16f, 1)
    }

    private fun loadSelectedPackages(): MutableSet<String> =
        prefs.getStringSet(KEY_SELECTED_PACKAGES, emptySet())?.toMutableSet() ?: mutableSetOf()

    private fun saveSelectedPackages() {
        prefs.edit().putStringSet(KEY_SELECTED_PACKAGES, selectedPackages.toSet()).apply()
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        background = rounded(CARD, STROKE, 18f, 1)
    }

    private fun text(
        value: String,
        sizeSp: Int,
        color: Int,
        bold: Boolean = false,
        letterSpacing: Float = 0f,
        maxLines: Int = Int.MAX_VALUE
    ): TextView = TextView(this).apply {
        text = value
        setTextColor(color)
        textSize = sizeSp.toFloat()
        typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        this.letterSpacing = letterSpacing
        this.maxLines = maxLines
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private fun actionButton(label: String, filled: Boolean): Button = Button(this).apply {
        text = label
        textSize = 10f
        setAllCaps(false)
        minHeight = dp(40)
        minimumHeight = dp(40)
        minWidth = dp(0)
        minimumWidth = dp(0)
        setPadding(dp(12), 0, dp(12), 0)
        setTextColor(if (filled) WHITE else RED)
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        background = rounded(if (filled) RED else CARD_ALT, if (filled) RED else STROKE, 12f, 1)
        stateListAnimator = null
    }

    private fun rounded(fill: Int, stroke: Int, radiusDp: Float, strokeDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            if (strokeDp > 0) setStroke(dp(strokeDp), stroke)
        }

    private fun topMargin(marginDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(marginDp) }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREFS_GAMES = "gaming_space_games"
        private const val PERFORMANCE_PREFS = "gaming_space_performance"
        private const val KEY_PERFORMANCE_MODE = "performance_mode"
        private const val PERFORMANCE_REFRESH_MS = 1_000L
        private const val KEY_SELECTED_PACKAGES = "selected_packages"
        private const val REQUEST_OVERLAY = 201
        private const val REQUEST_NOTIFICATIONS = 202

        private const val BG = 0xFF090A0D.toInt()
        private const val CARD = 0xFF15171D.toInt()
        private const val CARD_ALT = 0xFF20232B.toInt()
        private const val STROKE = 0xFF30343D.toInt()
        private const val WHITE = 0xFFF5F6F8.toInt()
        private const val MUTED = 0xFF969BA7.toInt()
        private const val RED = 0xFFFF3048.toInt()
        private const val GREEN = 0xFF54D69A.toInt()
        private const val AMBER = 0xFFFFC15C.toInt()
    }
}
