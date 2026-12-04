package com.nabu.netbatterywidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.slider.Slider

class WidgetConfigureActivity : AppCompatActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        setContentView(R.layout.activity_widget_configure)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        val tvValue = findViewById<TextView>(R.id.tv_transparency_value)
        val slider = findViewById<Slider>(R.id.slider_transparency)
        val cbShowWifi = findViewById<MaterialCheckBox>(R.id.cb_show_wifi)
        val cbShowSims = findViewById<MaterialCheckBox>(R.id.cb_show_sims)
        val cbShowBattery = findViewById<MaterialCheckBox>(R.id.cb_show_battery)
        val cbHideIcon = findViewById<MaterialCheckBox>(R.id.cb_hide_app_icon)

        val currentPct = StatusInfoProvider.getBackgroundTransparency(this)
        slider.value = currentPct.toFloat()
        tvValue.text = formatTransparencyLabel(currentPct)

        slider.addOnChangeListener { _, value, _ ->
            val pct = value.toInt()
            tvValue.text = formatTransparencyLabel(pct)
            StatusInfoProvider.setBackgroundTransparency(this, pct)
            StatusWidgetProvider.updateAllWidgets(this)
        }

        cbShowWifi.isChecked = StatusInfoProvider.isWifiBarVisible(this)
        cbShowSims.isChecked = StatusInfoProvider.isSimsBarVisible(this)
        cbShowBattery.isChecked = StatusInfoProvider.isBatteryBarVisible(this)

        val onBarToggle: (MaterialCheckBox, (Boolean) -> Unit) -> Unit = { box, saver ->
            box.setOnCheckedChangeListener { _, isChecked ->
                if (!isChecked && !cbShowWifi.isChecked && !cbShowSims.isChecked && !cbShowBattery.isChecked) {
                    box.isChecked = true
                    Toast.makeText(this, "Залиште увімкненим хоча б один блок", Toast.LENGTH_SHORT).show()
                    return@setOnCheckedChangeListener
                }
                saver(isChecked)
                StatusWidgetProvider.updateAllWidgets(this)
            }
        }

        onBarToggle(cbShowWifi) { StatusInfoProvider.setWifiBarVisible(this, it) }
        onBarToggle(cbShowSims) { StatusInfoProvider.setSimsBarVisible(this, it) }
        onBarToggle(cbShowBattery) { StatusInfoProvider.setBatteryBarVisible(this, it) }

        cbHideIcon.isChecked = StatusInfoProvider.isLauncherIconHidden(this)
        cbHideIcon.setOnCheckedChangeListener { _, isChecked ->
            StatusInfoProvider.setLauncherIconHidden(this, isChecked)
        }

        findViewById<Button>(R.id.btn_preset_0).setOnClickListener {
            slider.value = 0f
        }
        findViewById<Button>(R.id.btn_preset_25).setOnClickListener {
            slider.value = 25f
        }
        findViewById<Button>(R.id.btn_preset_50).setOnClickListener {
            slider.value = 50f
        }
        findViewById<Button>(R.id.btn_preset_100).setOnClickListener {
            slider.value = 100f
        }

        findViewById<Button>(R.id.btn_open_permissions).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }

        findViewById<Button>(R.id.btn_done).setOnClickListener {
            StatusWidgetProvider.updateAllWidgets(this)
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                setResult(Activity.RESULT_OK, resultValue)
            } else {
                setResult(Activity.RESULT_OK)
            }
            finish()
        }
    }

    private fun formatTransparencyLabel(pct: Int): String {
        return when (pct) {
            0 -> "0% (повністю непрозорий фон)"
            100 -> "100% (повністю прозорий фон)"
            else -> "$pct% прозорості"
        }
    }
}
