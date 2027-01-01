package com.custom.carlauncher

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private val PREFS_NAME = "car_launcher_prefs"
    private val KEY_PINNED_APPS = "pinned_apps"
    private val KEY_NAV_MODE = "nav_mode" // "gmaps" or "naviking"

    private val PKG_GMAPS = "com.google.android.apps.maps"
    private val PKG_NAVIKING = "com.kingwaytek.naviking3d" // 導航王常見套件名
    private val PKG_YTMUSIC = "com.google.android.apps.youtube.music"
    private val PKG_AEGIS = "com.aegis.speedcam" // 神盾測速照相（若名稱不同可從清單選擇）

    private lateinit var pinnedContainer: LinearLayout
    private lateinit var tvActiveNavLabel: TextView
    private lateinit var btnSwitchNav: Button
    private lateinit var btnLaunchNav: Button
    private lateinit var tvSpeed: TextView

    private var currentNavMode: String = "gmaps"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        pinnedContainer = findViewById(R.id.pinnedAppsContainer)
        tvActiveNavLabel = findViewById(R.id.tvActiveNavLabel)
        btnSwitchNav = findViewById(R.id.btnSwitchNav)
        btnLaunchNav = findViewById(R.id.btnLaunchNav)
        tvSpeed = findViewById(R.id.tvSpeed)

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        currentNavMode = prefs.getString(KEY_NAV_MODE, "gmaps") ?: "gmaps"
        updateNavUi()

        // 切換 Google 導航 / 導航王
        btnSwitchNav.setOnClickListener {
            currentNavMode = if (currentNavMode == "gmaps") "naviking" else "gmaps"
            prefs.edit().putString(KEY_NAV_MODE, currentNavMode).apply()
            updateNavUi()
        }

        // 啟動真實導航 App（搭配 Android 原生 PiP 懸浮小視窗，非假同步）
        btnLaunchNav.setOnClickListener { launchActiveNavigation() }
        findViewById<LinearLayout>(R.id.navPipHost).setOnClickListener { launchActiveNavigation() }

        // 左欄上方：Wi-Fi 與 天氣
        findViewById<TextView>(R.id.btnWifi).setOnClickListener {
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
        }
        findViewById<TextView>(R.id.btnWeather).setOnClickListener {
            Toast.makeText(this, "點擊開啟氣象／定位設定", Toast.LENGTH_SHORT).show()
        }

        // 左欄底部：返回 & 主畫面
        findViewById<TextView>(R.id.btnBack).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
        findViewById<TextView>(R.id.btnHome).setOnClickListener {
            // 已在主畫面
        }

        // + 長按新增 / 管理左欄常用 App
        findViewById<TextView>(R.id.btnAddApp).setOnClickListener { showAppPickerDialog(true) }
        findViewById<TextView>(R.id.btnAllApps).setOnClickListener { showAppPickerDialog(false) }

        // 右欄卡片點擊
        findViewById<LinearLayout>(R.id.cardAegis).setOnClickListener {
            launchPackageOrFallback(PKG_AEGIS, "未偵測到神盾測速照相，請從「全部」開啟")
        }
        findViewById<LinearLayout>(R.id.cardYtMusic).setOnClickListener {
            launchPackageOrFallback(PKG_YTMUSIC, "未偵測到 YouTube Music，請確認已安裝")
        }
        findViewById<Button>(R.id.btnPlayPause).setOnClickListener {
            val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            dispatchKeyEvent(down)
            dispatchKeyEvent(up)
        }

        renderPinnedApps()
        startGpsSpeedUpdates()
    }

    private fun updateNavUi() {
        if (currentNavMode == "gmaps") {
            tvActiveNavLabel.text = "目前導航：Google Maps（PiP 連動）"
            btnSwitchNav.text = "切換成導航王"
            btnLaunchNav.text = "啟動 Google 導航（PiP 模式）"
        } else {
            tvActiveNavLabel.text = "目前導航：導航王（PiP 連動）"
            btnSwitchNav.text = "切換成 Google 導航"
            btnLaunchNav.text = "啟動導航王（PiP 模式）"
        }
    }

    private fun launchActiveNavigation() {
        val pkg = if (currentNavMode == "gmaps") PKG_GMAPS else PKG_NAVIKING
        val fallbackMsg = if (currentNavMode == "gmaps") "未安裝 Google 地圖" else "未安裝導航王"
        if (currentNavMode == "gmaps") {
            val uri = Uri.parse("google.navigation:q=")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(PKG_GMAPS)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(packageManager) != null) {
                startActivity(intent)
                return
            }
        }
        launchPackageOrFallback(pkg, fallbackMsg)
    }

    private fun launchPackageOrFallback(pkg: String, errorMsg: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
        } else {
            Toast.makeText(this, errorMsg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun getPinnedPackages(): MutableList<String> {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PINNED_APPS, "$PKG_GMAPS,$PKG_YTMUSIC,$PKG_AEGIS") ?: ""
        return raw.split(",").filter { it.isNotBlank() }.toMutableList()
    }

    private fun savePinnedPackages(list: List<String>) {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PINNED_APPS, list.joinToString(","))
            .apply()
    }

    private fun renderPinnedApps() {
        pinnedContainer.removeAllViews()
        val pinned = getPinnedPackages()
        for (pkg in pinned) {
            val label = try {
                val appInfo = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(appInfo).toString()
            } catch (e: PackageManager.NameNotFoundException) {
                pkg.substringAfterLast(".")
            }

            val tv = TextView(this).apply {
                text = label.take(6)
                setTextColor(0xFFE2E8F0.toInt())
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(6, 18, 6, 18)
                setBackgroundColor(0xFF1A1F27.toInt())
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 6, 0, 6) }
                layoutParams = lp

                // 短按開啟 App
                setOnClickListener {
                    launchPackageOrFallback(pkg, "無法開啟 $label")
                }

                // 長按僅移除左欄捷徑（不刪除 App 本體）
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("移除左欄捷徑")
                        .setMessage("要將「$label」從左側欄位移除嗎？（不會解除安裝 App）")
                        .setPositiveButton("移除") { _, _ ->
                            val updated = getPinnedPackages()
                            updated.remove(pkg)
                            savePinnedPackages(updated)
                            renderPinnedApps()
                        }
                        .setNegativeButton("取消", null)
                        .show()
                    true
                }
            }
            pinnedContainer.addView(tv)
        }
    }

    private fun showAppPickerDialog(pinToSidebar: Boolean) {
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = packageManager.queryIntentActivities(mainIntent, 0)
            .sortedBy { it.loadLabel(packageManager).toString() }

        val labels = apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()
        val title = if (pinToSidebar) "選擇要新增至左欄的 App" else "全部已安裝 App"

        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(labels) { _, which ->
                val pkg = apps[which].activityInfo.packageName
                if (pinToSidebar) {
                    val pinned = getPinnedPackages()
                    if (!pinned.contains(pkg)) {
                        pinned.add(pkg)
                        savePinnedPackages(pinned)
                        renderPinnedApps()
                    }
                } else {
                    launchPackageOrFallback(pkg, "無法開啟 App")
                }
            }
            .setNegativeButton("關閉", null)
            .show()
    }

    private fun startGpsSpeedUpdates() {
        val hasFine = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine) return
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (location.hasSpeed()) {
                        val kmh = (location.speed * 3.6f).toInt()
                        tvSpeed.text = "$kmh km/h"
                    }
                }
            })
        } catch (_: Exception) {}
    }
}
