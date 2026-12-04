package com.nabu.netbatterywidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class StatusWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        LiveUpdateController.initialize(context)
        schedulePeriodicWork(context)
        LiveUpdateController.scheduleNextMinuteIfInteractive(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        LiveUpdateController.cancelMinuteAlarm(context)
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        LiveUpdateController.initialize(context)
        schedulePeriodicWork(context)
        updateAllWidgets(context, appWidgetManager, appWidgetIds)
        LiveUpdateController.scheduleNextMinuteIfInteractive(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val snapshot = StatusInfoProvider.collect(context)
        updateSingleWidget(context, appWidgetManager, appWidgetId, snapshot, newOptions)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        LiveUpdateController.initialize(context)

        when (intent.action) {
            ACTION_MINUTE_TICK -> {
                if (!LiveUpdateController.isScreenInteractive(context)) {
                    LiveUpdateController.cancelMinuteAlarm(context)
                    return
                }
                updateAllWidgets(context)
                LiveUpdateController.scheduleNextMinuteIfInteractive(context)
            }
            ACTION_REFRESH,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_POWER_CONNECTED,
            Intent.ACTION_POWER_DISCONNECTED,
            Intent.ACTION_BOOT_COMPLETED -> {
                updateAllWidgets(context)
                LiveUpdateController.scheduleNextMinuteIfInteractive(context)
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.nabu.netbatterywidget.ACTION_REFRESH"
        const val ACTION_MINUTE_TICK = "com.nabu.netbatterywidget.ACTION_MINUTE_TICK"
        private const val WORK_NAME = "net_battery_widget_periodic_refresh"

        fun schedulePeriodicWork(context: Context) {
            val request = PeriodicWorkRequestBuilder<WidgetUpdateWorker>(
                15, TimeUnit.MINUTES
            ).build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun updateAllWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(context),
            appWidgetIds: IntArray = appWidgetManager.getAppWidgetIds(
                ComponentName(context, StatusWidgetProvider::class.java)
            )
        ) {
            if (appWidgetIds.isEmpty()) return
            val snapshot = StatusInfoProvider.collect(context)
            for (appWidgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
                updateSingleWidget(context, appWidgetManager, appWidgetId, snapshot, options)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            snapshot: DeviceWidgetSnapshot,
            options: Bundle
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val compact1Row = buildRemoteViews(context, R.layout.widget_status_compact, snapshot)
                val narrow2Col = buildRemoteViews(context, R.layout.widget_status_narrow, snapshot)
                val standard4x2 = buildRemoteViews(context, R.layout.widget_status, snapshot)
                val expandedLarge = buildRemoteViews(context, R.layout.widget_status_expanded, snapshot)

                val sizeMap = mapOf(
                    SizeF(110f, 50f) to compact1Row,
                    SizeF(260f, 50f) to compact1Row,
                    SizeF(110f, 145f) to narrow2Col,
                    SizeF(205f, 145f) to narrow2Col,
                    SizeF(275f, 145f) to standard4x2,
                    SizeF(275f, 230f) to expandedLarge
                )
                appWidgetManager.updateAppWidget(appWidgetId, RemoteViews(sizeMap))
            } else {
                val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280)
                val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130)
                val layoutRes = when {
                    minH < 95 -> R.layout.widget_status_compact
                    minW < 250 -> R.layout.widget_status_narrow
                    minH >= 215 -> R.layout.widget_status_expanded
                    else -> R.layout.widget_status
                }
                val views = buildRemoteViews(context, layoutRes, snapshot)
                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }

        private fun buildRemoteViews(
            context: Context,
            layoutRes: Int,
            snapshot: DeviceWidgetSnapshot
        ): RemoteViews {
            val views = RemoteViews(context.packageName, layoutRes)

            val primaryTint = ContextCompat.getColor(context, R.color.pixel_on_surface)
            val secondaryTint = ContextCompat.getColor(context, R.color.pixel_on_surface_variant)
            val accentTint = ContextCompat.getColor(context, R.color.pixel_accent_fg)

            val transparencyPct = StatusInfoProvider.getBackgroundTransparency(context)
            val showWifi = StatusInfoProvider.isWifiBarVisible(context)
            val showSims = StatusInfoProvider.isSimsBarVisible(context)
            val showBattery = StatusInfoProvider.isBatteryBarVisible(context)

            views.setViewVisibility(R.id.layout_wifi, if (showWifi) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.layout_battery, if (showBattery) View.VISIBLE else View.GONE)
            if (layoutRes == R.layout.widget_status_compact) {
                views.setViewVisibility(R.id.pb_battery, if (showBattery) View.VISIBLE else View.GONE)
            }
            
            val bgAlpha = (((100 - transparencyPct) * 255f) / 100f).toInt().coerceIn(0, 255)
            views.setInt(R.id.iv_widget_bg, "setImageAlpha", bgAlpha)

            if (layoutRes != R.layout.widget_status_compact) {
                val pillAlpha = (((100 - transparencyPct * 0.65f) * 255f) / 100f).toInt().coerceIn(45, 255)
                views.setInt(R.id.iv_sim1_bg, "setImageAlpha", pillAlpha)
                views.setInt(R.id.iv_sim2_bg, "setImageAlpha", pillAlpha)
            }

            when (layoutRes) {
                R.layout.widget_status_compact -> {
                    views.setTextViewText(R.id.tv_wifi_ssid, snapshot.wifi.compactTitle)
                }
                else -> {
                    views.setTextViewText(R.id.tv_wifi_ssid, snapshot.wifi.title)
                }
            }

            if (layoutRes == R.layout.widget_status ||
                layoutRes == R.layout.widget_status_expanded ||
                layoutRes == R.layout.widget_status_narrow
            ) {
                views.setTextViewText(R.id.tv_wifi_details, snapshot.wifi.subtitle)
            }

            if (layoutRes == R.layout.widget_status_expanded) {
                views.setTextViewText(R.id.tv_updated_time, "Оновлено ${snapshot.updatedAt}")
            }

            val wifiIconColor = if (snapshot.wifi.isConnected) accentTint else secondaryTint
            views.setInt(R.id.iv_wifi_icon, "setColorFilter", wifiIconColor)

            val showDbmInSignal = layoutRes == R.layout.widget_status ||
                layoutRes == R.layout.widget_status_expanded

            val sim1 = snapshot.sims.getOrNull(0)
            val sim2 = snapshot.sims.getOrNull(1)

            if (showSims && sim1 != null) {
                views.setViewVisibility(R.id.layout_sim1, View.VISIBLE)
                val sim1Label = when (layoutRes) {
                    R.layout.widget_status_compact,
                    R.layout.widget_status_narrow -> sim1.operatorName
                    else -> if (sim1.networkType.isNotEmpty()) {
                        "${sim1.operatorName} • ${sim1.networkType}"
                    } else {
                        sim1.operatorName
                    }
                }
                val sim1SignalText = if (showDbmInSignal && sim1.signalDbm != null) {
                    "${sim1.signalPercent}% (${sim1.signalDbm} дБм)"
                } else {
                    "${sim1.signalPercent}%"
                }
                views.setTextViewText(R.id.tv_sim1_name, sim1Label)
                views.setTextViewText(R.id.tv_sim1_percent, sim1SignalText)
                views.setImageViewResource(R.id.iv_sim1_signal, getSignalDrawable(sim1.level))
                views.setInt(R.id.iv_sim1_signal, "setColorFilter", primaryTint)
            } else {
                views.setViewVisibility(R.id.layout_sim1, View.GONE)
            }

            if (showSims && sim2 != null) {
                views.setViewVisibility(R.id.layout_sim2, View.VISIBLE)
                val sim2Label = when (layoutRes) {
                    R.layout.widget_status_compact,
                    R.layout.widget_status_narrow -> sim2.operatorName
                    else -> if (sim2.networkType.isNotEmpty()) {
                        "${sim2.operatorName} • ${sim2.networkType}"
                    } else {
                        sim2.operatorName
                    }
                }
                val sim2SignalText = if (showDbmInSignal && sim2.signalDbm != null) {
                    "${sim2.signalPercent}% (${sim2.signalDbm} дБм)"
                } else {
                    "${sim2.signalPercent}%"
                }
                views.setTextViewText(R.id.tv_sim2_name, sim2Label)
                views.setTextViewText(R.id.tv_sim2_percent, sim2SignalText)
                views.setImageViewResource(R.id.iv_sim2_signal, getSignalDrawable(sim2.level))
                views.setInt(R.id.iv_sim2_signal, "setColorFilter", primaryTint)
            } else {
                views.setViewVisibility(R.id.layout_sim2, View.GONE)
            }
            
            views.setProgressBar(R.id.pb_battery, 100, snapshot.battery.percentage, false)
            val batteryIconRes = if (snapshot.battery.isCharging) {
                R.drawable.ic_battery_charging
            } else {
                R.drawable.ic_battery
            }
            views.setImageViewResource(R.id.iv_battery_icon, batteryIconRes)
            views.setInt(R.id.iv_battery_icon, "setColorFilter", accentTint)

            val batteryLabel = when (layoutRes) {
                R.layout.widget_status_compact -> snapshot.battery.compactText
                R.layout.widget_status_narrow -> "${snapshot.battery.percentage}% • ${snapshot.battery.shortTargetClock}"
                else -> snapshot.battery.forecastText
            }
            views.setTextViewText(R.id.tv_battery_forecast, batteryLabel)

            val refreshIntent = Intent(context, StatusWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                0,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.btn_refresh, refreshPending)
            views.setInt(R.id.btn_refresh, "setColorFilter", secondaryTint)

            val configIntent = Intent(context, WidgetConfigureActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val configPending = PendingIntent.getActivity(
                context,
                1,
                configIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, configPending)

            return views
        }

        private fun getSignalDrawable(level: Int): Int {
            return when (level) {
                4 -> R.drawable.ic_signal_4
                3 -> R.drawable.ic_signal_3
                2 -> R.drawable.ic_signal_2
                1 -> R.drawable.ic_signal_1
                else -> R.drawable.ic_signal_0
            }
        }
    }
}
