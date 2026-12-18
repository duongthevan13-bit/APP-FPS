package com.gamespace.redmi14c

import android.Manifest
import android.app.Activity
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedPackages = loadSelectedPackages()
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        if (::overlayStatus.isInitialized) updateOverlayStatus()
        if (pendingOverlayStart && Settings.canDrawOverlays(this)) {
            pendingOverlayStart = false
            continueOverlayStart()
        }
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

        addSectionTitle("SAFE BY DESIGN", "Giới hạn của Phần 1")
        val safety = card().apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(15), dp(15), dp(15))
        }
        safety.addView(text("Không sửa dữ liệu game", 14, WHITE, true))
        safety.addView(text("Không macro, không tự động chạm, không can thiệp bộ nhớ hoặc anti-cheat. Phần 1 chỉ cung cấp danh sách game và menu nổi.", 12, MUTED).apply {
            setPadding(0, dp(5), 0, 0)
        })
        rootContent.addView(safety)

        rootContent.addView(text("GAMING SPACE  •  PART 1  •  v0.1.0", 10, MUTED, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, 0)
        })
        updateOverlayStatus()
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
