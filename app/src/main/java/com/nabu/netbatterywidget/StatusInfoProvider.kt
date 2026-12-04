package com.nabu.netbatterywidget

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.telephony.CellSignalStrengthCdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthWcdma
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import android.content.ComponentName

data class WifiStatus(
    val title: String,
    val compactTitle: String,
    val subtitle: String,
    val isConnected: Boolean
)

data class SimStatus(
    val slotNumber: Int,
    val operatorName: String,
    val networkType: String,
    val signalPercent: Int,
    val signalDbm: Int?,
    val level: Int
)

data class BatteryStatus(
    val percentage: Int,
    val isCharging: Boolean,
    val forecastText: String,
    val compactText: String,
    val shortTargetClock: String
)

data class DeviceWidgetSnapshot(
    val wifi: WifiStatus,
    val sims: List<SimStatus>,
    val battery: BatteryStatus,
    val updatedAt: String
)

object StatusInfoProvider {

    private const val PREFS_NAME = "net_battery_widget_prefs"
    private const val KEY_EMA_CURRENT_MA = "ema_current_ma"
    private const val KEY_LAST_PCT = "last_pct"
    private const val KEY_LAST_PCT_TIME = "last_pct_time"
    private const val KEY_HIST_MA = "hist_drain_ma"
    private const val KEY_CACHED_WIFI_SSID = "cached_wifi_ssid"
    private const val KEY_BG_TRANSPARENCY = "bg_transparency_pct"

    fun cacheWifiSsid(context: Context, ssid: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CACHED_WIFI_SSID, ssid)
            .apply()
    }

    fun clearCachedWifiSsid(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_CACHED_WIFI_SSID)
            .apply()
    }

    private fun getCachedWifiSsid(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CACHED_WIFI_SSID, null)
            ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
    }

    fun getBackgroundTransparency(context: Context): Int {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_BG_TRANSPARENCY, 15)
            .coerceIn(0, 100)
    }

    fun isLauncherIconHidden(context: Context): Boolean {
        val component = ComponentName(context, "com.nabu.netbatterywidget.LauncherAlias")
        val state = context.packageManager.getComponentEnabledSetting(component)
        return state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }

    fun setLauncherIconHidden(context: Context, hide: Boolean) {
        val component = ComponentName(context, "com.nabu.netbatterywidget.LauncherAlias")
        val newState = if (hide) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        context.packageManager.setComponentEnabledSetting(
            component,
            newState,
            PackageManager.DONT_KILL_APP
        )
    }
    
    fun setBackgroundTransparency(context: Context, transparencyPercent: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_BG_TRANSPARENCY, transparencyPercent.coerceIn(0, 100))
            .apply()
    }
private const val KEY_SHOW_WIFI = "show_bar_wifi"
    private const val KEY_SHOW_SIMS = "show_bar_sims"
    private const val KEY_SHOW_BATTERY = "show_bar_battery"

    fun isWifiBarVisible(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHOW_WIFI, true)
    }

    fun setWifiBarVisible(context: Context, visible: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_WIFI, visible)
            .apply()
    }

    fun isSimsBarVisible(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHOW_SIMS, true)
    }

    fun setSimsBarVisible(context: Context, visible: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_SIMS, visible)
            .apply()
    }

    fun isBatteryBarVisible(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHOW_BATTERY, true)
    }

    fun setBatteryBarVisible(context: Context, visible: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_BATTERY, visible)
            .apply()
    }
    
    
    fun collect(context: Context): DeviceWidgetSnapshot {
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return DeviceWidgetSnapshot(
            wifi = getWifiStatus(context),
            sims = getMobileSimsStatus(context),
            battery = getBatteryStatus(context),
            updatedAt = timeFmt.format(Date())
        )
    }

    private fun getWifiStatus(context: Context): WifiStatus {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifiManager.isWifiEnabled) {
            clearCachedWifiSsid(context)
            return WifiStatus(
                title = "Wi-Fi вимкнено",
                compactTitle = "Вимкнено",
                subtitle = "Мобільні дані або офлайн",
                isConnected = false
            )
        }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val isWifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        if (!isWifiConnected) {
            clearCachedWifiSsid(context)
            return WifiStatus(
                title = "Wi-Fi не підключено",
                compactTitle = "Немає Wi-Fi",
                subtitle = "Пошук доступних мереж...",
                isConnected = false
            )
        }

        val transportWifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            caps?.transportInfo as? WifiInfo
        } else {
            null
        }

        @Suppress("DEPRECATION")
        val legacyWifiInfo: WifiInfo? = wifiManager.connectionInfo

        val wifiInfo = transportWifiInfo ?: legacyWifiInfo

        val transportSsid = transportWifiInfo?.ssid?.removeSurrounding("\"") ?: ""
        val legacySsid = legacyWifiInfo?.ssid?.removeSurrounding("\"") ?: ""
        val cachedSsid = getCachedWifiSsid(context) ?: ""

        val resolvedSsid = when {
            transportSsid.isNotBlank() && transportSsid != "<unknown ssid>" -> {
                cacheWifiSsid(context, transportSsid)
                transportSsid
            }
            legacySsid.isNotBlank() && legacySsid != "<unknown ssid>" -> {
                cacheWifiSsid(context, legacySsid)
                legacySsid
            }
            cachedSsid.isNotBlank() -> cachedSsid
            else -> ""
        }

        val hasFinePerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val hasBgPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val isLocationEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            true
        }

        val ssid = when {
            resolvedSsid.isNotBlank() -> resolvedSsid
            !hasFinePerm -> "Wi-Fi (дайте дозвіл Гео)"
            !hasBgPerm -> "Wi-Fi (дайте Гео «Завжди»)"
            !isLocationEnabled -> "Wi-Fi (увімкніть GPS)"
            else -> "Wi-Fi підключено"
        }

        val compactSsid = if (resolvedSsid.isNotBlank()) resolvedSsid else "Wi-Fi"

        val freq = (legacyWifiInfo?.frequency ?: 0).takeIf { it > 0 } ?: (wifiInfo?.frequency ?: 0)
        val band = when {
            freq in 2400..2500 -> "2.4 ГГц"
            freq in 4900..5900 -> "5 ГГц"
            freq in 5925..7125 -> "6 ГГц"
            else -> ""
        }

        val linkSpeed = (legacyWifiInfo?.linkSpeed ?: -1).takeIf { it > 0 } ?: (wifiInfo?.linkSpeed ?: -1)
        val rssi = (legacyWifiInfo?.rssi ?: -127).takeIf { it > -127 } ?: (wifiInfo?.rssi ?: -127)
        val signalPct = if (rssi > -127) {
            @Suppress("DEPRECATION")
            WifiManager.calculateSignalLevel(rssi, 101).coerceIn(0, 100)
        } else {
            -1
        }

        val parts = mutableListOf<String>()
        if (band.isNotEmpty()) parts.add(band)
        if (signalPct >= 0) parts.add("$signalPct%")
        if (linkSpeed > 0) parts.add("$linkSpeed Мбіт/с")

        val subtitle = if (parts.isNotEmpty()) parts.joinToString(" • ") else "Активне з'єднання"

        return WifiStatus(
            title = ssid,
            compactTitle = compactSsid,
            subtitle = subtitle,
            isConnected = true
        )
    }

    @SuppressLint("MissingPermission")
    private fun getMobileSimsStatus(context: Context): List<SimStatus> {
        val hasPhonePerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPhonePerm) {
            return listOf(
                SimStatus(
                    slotNumber = 1,
                    operatorName = "Надайте дозвіл «Телефон»",
                    networkType = "",
                    signalPercent = 0,
                    signalDbm = null,
                    level = 0
                )
            )
        }

        val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
        val baseTm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager

        val activeSubs = try {
            subManager.activeSubscriptionInfoList?.sortedBy { it.simSlotIndex } ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }

        if (activeSubs.isEmpty()) {
            return listOf(
                SimStatus(
                    slotNumber = 1,
                    operatorName = "SIM-карти не знайдено",
                    networkType = "",
                    signalPercent = 0,
                    signalDbm = null,
                    level = 0
                )
            )
        }

        return activeSubs.map { sub ->
            val subTm = baseTm.createForSubscriptionId(sub.subscriptionId)
            val carrier = sub.carrierName?.toString()?.takeIf { it.isNotBlank() }
                ?: subTm.networkOperatorName?.takeIf { it.isNotBlank() }
                ?: "SIM ${sub.simSlotIndex + 1}"

            val signalStrength = subTm.signalStrength
            val level = (signalStrength?.level ?: 0).coerceIn(0, 4)

            val netType = try {
                when (subTm.dataNetworkType) {
                    TelephonyManager.NETWORK_TYPE_NR -> "5G"
                    TelephonyManager.NETWORK_TYPE_LTE -> "4G"
                    TelephonyManager.NETWORK_TYPE_HSPAP,
                    TelephonyManager.NETWORK_TYPE_HSPA,
                    TelephonyManager.NETWORK_TYPE_HSDPA,
                    TelephonyManager.NETWORK_TYPE_HSUPA,
                    TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
                    TelephonyManager.NETWORK_TYPE_EDGE,
                    TelephonyManager.NETWORK_TYPE_GPRS,
                    TelephonyManager.NETWORK_TYPE_GSM -> "2G"
                    else -> ""
                }
            } catch (_: SecurityException) {
                ""
            }

            val cells = signalStrength?.cellSignalStrengths.orEmpty()
            val primaryCell = when (netType) {
                "5G" -> cells.filterIsInstance<CellSignalStrengthNr>().maxByOrNull { it.ssRsrp }
                    ?: cells.filterIsInstance<CellSignalStrengthLte>().maxByOrNull { it.rsrp }
                "4G" -> cells.filterIsInstance<CellSignalStrengthLte>().maxByOrNull { it.rsrp }
                "3G" -> cells.filterIsInstance<CellSignalStrengthWcdma>().maxByOrNull { it.dbm }
                "2G" -> cells.filterIsInstance<CellSignalStrengthGsm>().maxByOrNull { it.dbm }
                else -> null
            } ?: cells.firstOrNull()

            val (rawPercent, signalDbm) = when (primaryCell) {
                is CellSignalStrengthNr -> {
                    val rsrp = primaryCell.ssRsrp
                    if (rsrp in -140..-44) {
                        mapAndroidSignalPercent(rsrp, -125, -100, -85) to rsrp
                    } else {
                        (level * 25) to null
                    }
                }
                is CellSignalStrengthLte -> {
                    val rsrp = primaryCell.rsrp
                    if (rsrp in -140..-44) {
                        mapAndroidSignalPercent(rsrp, -122, -98, -85) to rsrp
                    } else {
                        (level * 25) to null
                    }
                }
                is CellSignalStrengthWcdma -> {
                    val dbm = primaryCell.dbm
                    if (dbm in -120..-24) {
                        mapAndroidSignalPercent(dbm, -113, -89, -70) to dbm
                    } else {
                        (level * 25) to null
                    }
                }
                is CellSignalStrengthGsm -> {
                    val dbm = primaryCell.dbm
                    if (dbm in -120..-24) {
                        mapAndroidSignalPercent(dbm, -113, -89, -70) to dbm
                    } else {
                        (level * 25) to null
                    }
                }
                is CellSignalStrengthCdma -> {
                    val dbm = primaryCell.dbm
                    if (dbm in -120..-24) {
                        mapAndroidSignalPercent(dbm, -110, -88, -72) to dbm
                    } else {
                        (level * 25) to null
                    }
                }
                else -> {
                    val dbm = primaryCell?.dbm ?: Int.MAX_VALUE
                    if (dbm in -135..-45) {
                        mapAndroidSignalPercent(dbm, -120, -96, -78) to dbm
                    } else {
                        (level * 25) to null
                    }
                }
            }

            SimStatus(
                slotNumber = sub.simSlotIndex + 1,
                operatorName = carrier,
                networkType = netType,
                signalPercent = rawPercent.coerceIn(0, 100),
                signalDbm = signalDbm,
                level = level
            )
        }
    }

    private fun mapAndroidSignalPercent(
        value: Int,
        minVal: Int,
        fullBarsThreshold: Int,
        maxVal: Int
    ): Int {
        if (value <= minVal) return 0
        if (value >= maxVal) return 100
        return if (value <= fullBarsThreshold) {
            (((value - minVal).toFloat() / (fullBarsThreshold - minVal).toFloat()) * 78f).roundToInt()
        } else {
            78 + (((value - fullBarsThreshold).toFloat() / (maxVal - fullBarsThreshold).toFloat()) * 22f).roundToInt()
        }
    }

    private fun getBatteryStatus(context: Context): BatteryStatus {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else 0

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()

        if (isCharging) {
            prefs.edit()
                .putInt(KEY_LAST_PCT, pct)
                .putLong(KEY_LAST_PCT_TIME, now)
                .apply()

            if (status == BatteryManager.BATTERY_STATUS_FULL || pct >= 100) {
                return BatteryStatus(
                    percentage = pct,
                    isCharging = true,
                    forecastText = "100% • Повністю заряджено",
                    compactText = "100%",
                    shortTargetClock = "100%"
                )
            }

            val chargeRemainingMs = bm.computeChargeTimeRemaining()
            return if (chargeRemainingMs > 0) {
                val targetMs = now + chargeRemainingMs
                val clockStr = formatTargetClock(now, targetMs)
                val shortTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(targetMs))
                BatteryStatus(
                    percentage = pct,
                    isCharging = true,
                    forecastText = "$pct% • Зарядка (100% $clockStr)",
                    compactText = "$pct% ⚡ $shortTime",
                    shortTargetClock = "⚡ $shortTime"
                )
            } else {
                BatteryStatus(
                    percentage = pct,
                    isCharging = true,
                    forecastText = "$pct% • Заряджається...",
                    compactText = "$pct% ⚡",
                    shortTargetClock = "⚡"
                )
            }
        }

        val rawChargeCounter = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val remainingMah = when {
            rawChargeCounter > 20_000L -> rawChargeCounter / 1000.0
            rawChargeCounter in 100L..20_000L -> rawChargeCounter.toDouble()
            else -> -1.0
        }

        val fullCapacityMah = if (remainingMah > 0 && pct > 5) {
            (remainingMah / (pct / 100.0)).coerceIn(2500.0, 10000.0)
        } else {
            4800.0
        }

        val prevPct = prefs.getInt(KEY_LAST_PCT, -1)
        val prevTime = prefs.getLong(KEY_LAST_PCT_TIME, 0L)
        var histDrainMa = prefs.getFloat(KEY_HIST_MA, -1f).toDouble()

        if (prevPct == -1 || pct > prevPct) {
            prefs.edit()
                .putInt(KEY_LAST_PCT, pct)
                .putLong(KEY_LAST_PCT_TIME, now)
                .apply()
        } else if (prevPct - pct >= 2 && now - prevTime >= 15 * 60_000L) {
            val deltaHours = (now - prevTime) / 3_600_000.0
            val drainedMah = ((prevPct - pct) / 100.0) * fullCapacityMah
            val measuredHistMa = (drainedMah / deltaHours).coerceIn(70.0, 1200.0)
            histDrainMa = if (histDrainMa > 0) {
                0.65 * histDrainMa + 0.35 * measuredHistMa
            } else {
                measuredHistMa
            }
            prefs.edit()
                .putInt(KEY_LAST_PCT, pct)
                .putLong(KEY_LAST_PCT_TIME, now)
                .putFloat(KEY_HIST_MA, histDrainMa.toFloat())
                .apply()
        }

        val rawAvg = abs(bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE))
        val rawNow = abs(bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
        val rawCurrent = if (rawAvg > 0L) rawAvg else rawNow

        val sensorMa = when {
            rawCurrent > 10_000L -> rawCurrent / 1000.0
            rawCurrent in 1L..10_000L -> rawCurrent.toDouble()
            else -> -1.0
        }

        var emaMa = prefs.getFloat(KEY_EMA_CURRENT_MA, -1f).toDouble()
        if (sensorMa > 20.0) {
            val clampedSensor = sensorMa.coerceIn(90.0, 1100.0)
            emaMa = if (emaMa > 0) {
                0.80 * emaMa + 0.20 * clampedSensor
            } else {
                clampedSensor
            }
            prefs.edit().putFloat(KEY_EMA_CURRENT_MA, emaMa.toFloat()).apply()
        }

        val effectiveCurrentMa = when {
            histDrainMa > 0 && emaMa > 0 -> 0.60 * histDrainMa + 0.40 * emaMa
            histDrainMa > 0 -> histDrainMa
            emaMa > 0 -> emaMa
            else -> fullCapacityMah * 0.065
        }

        val currentRemainingMah = if (remainingMah > 0) {
            remainingMah
        } else {
            (pct / 100.0) * fullCapacityMah
        }

        val remainingHours = (currentRemainingMah / effectiveCurrentMa).coerceIn(0.1, 96.0)
        val targetMs = now + (remainingHours * 3_600_000.0).toLong()

        val clockStr = formatTargetClock(now, targetMs)
        val durationStr = formatDuration(remainingHours)
        val shortClock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(targetMs))

        return BatteryStatus(
            percentage = pct,
            isCharging = false,
            forecastText = "$pct% • $clockStr (~$durationStr)",
            compactText = "$pct% • до $shortClock",
            shortTargetClock = "до $shortClock"
        )
    }

    private fun formatTargetClock(nowMs: Long, targetMs: Long): String {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val targetCal = Calendar.getInstance().apply { timeInMillis = targetMs }
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val timeText = timeFmt.format(Date(targetMs))

        val dayDiff = (targetCal.get(Calendar.YEAR) - nowCal.get(Calendar.YEAR)) * 365 +
            (targetCal.get(Calendar.DAY_OF_YEAR) - nowCal.get(Calendar.DAY_OF_YEAR))

        return when {
            dayDiff <= 0 -> "до $timeText"
            dayDiff == 1 -> "до завтра $timeText"
            else -> {
                val dateFmt = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
                "до ${dateFmt.format(Date(targetMs))}"
            }
        }
    }

    private fun formatDuration(hours: Double): String {
        val totalMinutes = (hours * 60).roundToInt().coerceAtLeast(1)
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return when {
            h > 0 && m > 0 -> "$h год $m хв"
            h > 0 -> "$h год"
            else -> "$m хв"
        }
    }
}
