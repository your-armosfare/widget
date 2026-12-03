package com.nabu.netbatterywidget

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.slider.Slider

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatusSummary: TextView
    private lateinit var tvPreview: TextView
    private lateinit var tvMainTransparency: TextView
    private lateinit var sliderMainTransparency: Slider

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshUiAndWidget()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatusSummary = findViewById(R.id.tv_permissions_status)
        tvPreview = findViewById(R.id.tv_live_preview)
        tvMainTransparency = findViewById(R.id.tv_main_transparency)
        sliderMainTransparency = findViewById(R.id.slider_main_transparency)

        sliderMainTransparency.addOnChangeListener { _, value, _ ->
            val pct = value.toInt()
            tvMainTransparency.text = "Прозорість фону: $pct%"
            StatusInfoProvider.setBackgroundTransparency(this, pct)
            StatusWidgetProvider.updateAllWidgets(this)
        }

        findViewById<Button>(R.id.btn_grant_basic).setOnClickListener {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_PHONE_STATE,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }

        findViewById<Button>(R.id.btn_grant_bg_location).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val fineGranted = ContextCompat.checkSelfPermission(
                    this, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                if (!fineGranted) {
                    Toast.makeText(
                        this,
                        "Спочатку натисніть крок 1 (Точна геолокація)",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    permissionLauncher.launch(
                        arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    )
                }
            }
        }

        findViewById<Button>(R.id.btn_battery_unrestricted).setOnClickListener {
            requestIgnoreBatteryOptimizations()
        }

        findViewById<Button>(R.id.btn_refresh_now).setOnClickListener {
            refreshUiAndWidget()
            Toast.makeText(this, "Віджет оновлено", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        val currentPct = StatusInfoProvider.getBackgroundTransparency(this)
        sliderMainTransparency.value = currentPct.toFloat()
        tvMainTransparency.text = "Прозорість фону: $currentPct%"
        refreshUiAndWidget()
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } else {
            Toast.makeText(this, "Обмеження батареї вже вимкнено", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshUiAndWidget() {
        LiveUpdateController.initialize(this)
        StatusWidgetProvider.schedulePeriodicWork(this)
        StatusWidgetProvider.updateAllWidgets(this)
        LiveUpdateController.scheduleNextMinuteIfInteractive(this)

        val phoneOk = ContextCompat.checkSelfPermission(
            this, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val fineOk = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val bgOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val batOk = pm.isIgnoringBatteryOptimizations(packageName)

        tvStatusSummary.text = buildString {
            appendLine("• Телефон (SIM / сигнал): ${if (phoneOk) "✅ Надано" else "❌ Не надано"}")
            appendLine("• Геолокація (назва Wi-Fi): ${if (fineOk) "✅ Надано" else "❌ Не надано"}")
            appendLine("• Фонова геолокація (Wi-Fi у фоні): ${if (bgOk) "✅ Надано" else "❌ Потрібно «Завжди»"}")
            append("• Робота без обмежень АКБ: ${if (batOk) "✅ Увімкнено" else "⚠️ Рекомендовано"}")
        }

        val snap = StatusInfoProvider.collect(this)
        tvPreview.text = buildString {
            appendLine("📶 Wi-Fi: ${snap.wifi.title}")
            appendLine("    ${snap.wifi.subtitle}")
            appendLine()
            snap.sims.forEach { sim ->
                val net = if (sim.networkType.isNotEmpty()) " • ${sim.networkType}" else ""
                appendLine("📡 SIM ${sim.slotNumber}: ${sim.operatorName}$net — ${sim.signalPercent}%")
            }
            appendLine()
            appendLine("🔋 АКБ: ${snap.battery.forecastText}")
            append("🕒 Оновлено о ${snap.updatedAt}")
        }
    }
}
