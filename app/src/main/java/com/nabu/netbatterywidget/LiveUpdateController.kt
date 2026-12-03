package com.nabu.netbatterywidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

object LiveUpdateController {

    private var initialized = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var debounceRunnable: Runnable? = null

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        val appContext = context.applicationContext

        // 1. Dynamic Screen ON / OFF receiver (stops 1-min timer immediately when screen turns off)
        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        appContext.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        cancelMinuteAlarm(ctx)
                    }
                    Intent.ACTION_SCREEN_ON,
                    Intent.ACTION_USER_PRESENT -> {
                        if (hasActiveWidgets(ctx)) {
                            StatusWidgetProvider.updateAllWidgets(ctx)
                            scheduleNextMinuteIfInteractive(ctx)
                        }
                    }
                }
            }
        }, screenFilter)

        // 2. Instant network change listener (Wi-Fi connect/disconnect/RSSI & Mobile Data handoff)
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    triggerDebouncedRefresh(appContext)
                }

                override fun onLost(network: Network) {
                    triggerDebouncedRefresh(appContext)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    triggerDebouncedRefresh(appContext)
                }
            })
        } catch (_: Exception) {
            // Fallback to periodic updates if network callback cannot be registered
        }

        // Start 1-minute cycle immediately if screen is currently interactive
        scheduleNextMinuteIfInteractive(appContext)
    }

    private fun triggerDebouncedRefresh(context: Context) {
        if (!hasActiveWidgets(context)) return
        debounceRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            StatusWidgetProvider.updateAllWidgets(context)
            scheduleNextMinuteIfInteractive(context)
        }
        debounceRunnable = runnable
        mainHandler.postDelayed(runnable, 1500L)
    }

    fun hasActiveWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(
            ComponentName(context, StatusWidgetProvider::class.java)
        )
        return ids.isNotEmpty()
    }

    fun isScreenInteractive(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isInteractive
    }

    fun scheduleNextMinuteIfInteractive(context: Context) {
        val appContext = context.applicationContext
        if (!hasActiveWidgets(appContext) || !isScreenInteractive(appContext)) {
            cancelMinuteAlarm(appContext)
            return
        }

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = getMinutePendingIntent(appContext)

        // ELAPSED_REALTIME (non-wakeup!) ensures the CPU is NEVER woken up during sleep
        val triggerAt = SystemClock.elapsedRealtime() + 55_000L
        alarmManager.setWindow(
            AlarmManager.ELAPSED_REALTIME,
            triggerAt,
            10_000L,
            pendingIntent
        )
    }

    fun cancelMinuteAlarm(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(getMinutePendingIntent(appContext))
    }

    private fun getMinutePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, StatusWidgetProvider::class.java).apply {
            action = StatusWidgetProvider.ACTION_MINUTE_TICK
        }
        return PendingIntent.getBroadcast(
            context,
            101,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
