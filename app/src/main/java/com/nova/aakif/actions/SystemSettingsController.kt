package com.nova.aakif.actions

import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import com.nova.aakif.accessibility.NovaAccessibilityService
import kotlinx.coroutines.delay

enum class SettingToggleTarget(val displayName: String, val riskOfDisconnect: Boolean) {
    WIFI("Wi-Fi", true),
    BLUETOOTH("Bluetooth", true),
    MOBILE_DATA("Mobile Data", true),
    HOTSPOT("Hotspot", true),
    LOCATION("Location", true),
    AIRPLANE_MODE("Airplane Mode", true)
}

enum class RingerTarget { NORMAL, VIBRATE, SILENT, DND_ON, DND_OFF }

class SystemSettingsController(private val context: Context) {

    fun canWriteSystemSettings(): Boolean = Settings.System.canWrite(context)

    fun hasDndAccess(): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        return nm.isNotificationPolicyAccessGranted
    }

    fun setBrightnessPercent(percent: Int): Pair<Boolean, String> {
        if (!canWriteSystemSettings()) {
            openWriteSettingsPermission()
            return false to "Allow \"Modify system settings\" for Nova to change brightness."
        }
        val clamped = percent.coerceIn(5, 100)
        val value = (clamped * 255) / 100
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                value
            )
            true to "Brightness set to $clamped%"
        }.getOrElse {
            false to "Could not change brightness: ${it.message}"
        }
    }

    fun adjustBrightness(up: Boolean): Pair<Boolean, String> {
        if (!canWriteSystemSettings()) {
            openWriteSettingsPermission()
            return false to "Allow \"Modify system settings\" for Nova to adjust brightness."
        }
        return runCatching {
            val cur = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            val delta = if (up) 45 else -45
            val next = (cur + delta).coerceIn(12, 255)
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
            val pct = (next * 100) / 255
            true to "Brightness set to $pct%"
        }.getOrElse {
            false to "Could not adjust brightness."
        }
    }

    fun setAutoRotate(enabled: Boolean): Pair<Boolean, String> {
        if (!canWriteSystemSettings()) {
            openWriteSettingsPermission()
            return false to "Allow \"Modify system settings\" for Nova to change auto-rotate."
        }
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (enabled) 1 else 0
            )
            true to if (enabled) "Auto-rotate enabled" else "Auto-rotate turned off"
        }.getOrElse {
            false to "Could not change auto-rotate."
        }
    }

    fun setScreenTimeoutSeconds(seconds: Int): Pair<Boolean, String> {
        if (!canWriteSystemSettings()) {
            openWriteSettingsPermission()
            return false to "Allow \"Modify system settings\" for Nova to change screen timeout."
        }
        val clampedMs = (seconds.coerceIn(15, 1800) * 1000)
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_OFF_TIMEOUT,
                clampedMs
            )
            val label = if (seconds >= 60) "${seconds / 60} min" else "$seconds sec"
            true to "Screen timeout set to $label"
        }.getOrElse {
            false to "Could not set screen timeout."
        }
    }

    fun setVolumePercent(percent: Int): Pair<Boolean, String> {
        val am = context.getSystemService(AudioManager::class.java) ?: return false to "Audio service unavailable."
        val clamped = percent.coerceIn(0, 100)
        return runCatching {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = ((max * clamped) / 100).coerceIn(0, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            true to "Media volume set to $clamped%"
        }.getOrElse {
            false to "Could not set volume."
        }
    }

    fun setRingerOrDnd(target: RingerTarget): Pair<Boolean, String> {
        val am = context.getSystemService(AudioManager::class.java) ?: return false to "Audio service unavailable."
        val nm = context.getSystemService(NotificationManager::class.java)
        return when (target) {
            RingerTarget.NORMAL -> runCatching {
                am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                true to "Ringer set to normal"
            }.getOrElse {
                false to "Could not set ringer to normal."
            }

            RingerTarget.VIBRATE -> runCatching {
                am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                true to "Ringer set to vibrate"
            }.getOrElse {
                false to "Could not set vibrate mode."
            }

            RingerTarget.SILENT -> {
                if (!hasDndAccess()) {
                    openDndAccessSettings()
                    return false to "Grant \"Do Not Disturb access\" for Nova to enable silent mode."
                }
                runCatching {
                    am.ringerMode = AudioManager.RINGER_MODE_SILENT
                    true to "Phone set to silent"
                }.getOrElse {
                    false to "Could not enable silent mode."
                }
            }

            RingerTarget.DND_ON -> {
                if (!hasDndAccess()) {
                    openDndAccessSettings()
                    return false to "Grant \"Do Not Disturb access\" for Nova to turn on DND."
                }
                runCatching {
                    nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
                    true to "Do Not Disturb turned on"
                }.getOrElse {
                    false to "Could not enable Do Not Disturb."
                }
            }

            RingerTarget.DND_OFF -> {
                if (!hasDndAccess()) {
                    openDndAccessSettings()
                    return false to "Grant \"Do Not Disturb access\" for Nova to turn off DND."
                }
                runCatching {
                    nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                    true to "Do Not Disturb turned off"
                }.getOrElse {
                    false to "Could not disable Do Not Disturb."
                }
            }
        }
    }

    /**
     * Opens the official Android Settings Panel / page for connectivity toggles and uses
     * NovaAccessibilityService to flip the toggle, then verifies the actual system state!
     */
    suspend fun togglePanelSetting(target: SettingToggleTarget, enable: Boolean): Pair<Boolean, String> {
        val before = readSystemState(target)
        if (before != null && before == enable) {
            return true to "${target.displayName} is already ${if (enable) "ON" else "OFF"}"
        }

        val acc = NovaAccessibilityService.instance
        if (acc == null) {
            openSettingPage(target.displayName.lowercase())
            return false to "Opened ${target.displayName} settings. Enable Accessibility to toggle automatically."
        }

        val opened = openPanelForToggle(target)
        if (!opened) {
            return false to "Could not open ${target.displayName} settings panel."
        }

        delay(850L)

        val labelHints = when (target) {
            SettingToggleTarget.WIFI -> listOf("Wi-Fi", "Wi‑Fi", "Internet", "Use Wi-Fi")
            SettingToggleTarget.BLUETOOTH -> listOf("Use Bluetooth", "Bluetooth")
            SettingToggleTarget.MOBILE_DATA -> listOf("Mobile data", "Use mobile data", "SIM")
            SettingToggleTarget.HOTSPOT -> listOf("Use Wi-Fi hotspot", "Wi-Fi hotspot", "Hotspot", "Mobile Hotspot")
            SettingToggleTarget.LOCATION -> listOf("Use location", "Location")
            SettingToggleTarget.AIRPLANE_MODE -> listOf("Airplane mode", "Aeroplane mode")
        }

        val toggled = acc.toggleSwitchByHints(labelHints, desiredState = enable)
        delay(650L)

        val after = readSystemState(target)
        return when {
            after != null && after == enable -> {
                true to "${target.displayName} turned ${if (enable) "ON" else "OFF"} (verified)"
            }
            toggled.success && after == null -> {
                true to "${target.displayName} toggled ${if (enable) "ON" else "OFF"}"
            }
            else -> {
                val verb = if (enable) "enable" else "disable"
                false to "Opened ${target.displayName}, but could not verify toggle to $verb. Please tap the switch on screen."
            }
        }
    }

    fun readSystemState(target: SettingToggleTarget): Boolean? {
        return when (target) {
            SettingToggleTarget.WIFI -> runCatching {
                val wm = context.applicationContext.getSystemService(WifiManager::class.java)
                wm?.isWifiEnabled
            }.getOrNull()

            SettingToggleTarget.BLUETOOTH -> runCatching {
                val bm = context.getSystemService(BluetoothManager::class.java)
                bm?.adapter?.isEnabled
            }.getOrNull()

            SettingToggleTarget.LOCATION -> runCatching {
                val lm = context.getSystemService(LocationManager::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    lm?.isLocationEnabled
                } else {
                    @Suppress("DEPRECATION")
                    Settings.Secure.getInt(context.contentResolver, Settings.Secure.LOCATION_MODE, 0) != 0
                }
            }.getOrNull()

            SettingToggleTarget.AIRPLANE_MODE -> runCatching {
                Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
            }.getOrNull()

            SettingToggleTarget.MOBILE_DATA -> runCatching {
                Settings.Global.getInt(context.contentResolver, "mobile_data", -1).let {
                    if (it == -1) null else it == 1
                }
            }.getOrNull()

            SettingToggleTarget.HOTSPOT -> null // verified via Accessibility switch state
        }
    }

    fun openSettingPage(query: String): Pair<Boolean, String> {
        val q = query.lowercase().trim()
        val (action, label) = when {
            q.contains("wifi") || q.contains("wi-fi") || q.contains("वाई-फाई") || q.contains("वाईफाई") ->
                Settings.ACTION_WIFI_SETTINGS to "Wi-Fi"
            q.contains("bluetooth") || q.contains("ब्लूटूथ") ->
                Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth"
            q.contains("mobile data") || q.contains("data") || q.contains("sim") || q.contains("मोबाइल डेटा") ->
                Settings.ACTION_DATA_ROAMING_SETTINGS to "Mobile Data"
            q.contains("hotspot") || q.contains("tether") || q.contains("हॉटस्पॉट") ->
                Settings.ACTION_WIRELESS_SETTINGS to "Hotspot / Network"
            q.contains("location") || q.contains("gps") || q.contains("लोकेशन") ->
                Settings.ACTION_LOCATION_SOURCE_SETTINGS to "Location"
            q.contains("airplane") || q.contains("aeroplane") || q.contains("flight") || q.contains("एयरप्लेन") ->
                Settings.ACTION_AIRPLANE_MODE_SETTINGS to "Airplane Mode"
            q.contains("display") || q.contains("brightness") || q.contains("screen") ->
                Settings.ACTION_DISPLAY_SETTINGS to "Display"
            q.contains("sound") || q.contains("volume") || q.contains("ring") || q.contains("audio") ->
                Settings.ACTION_SOUND_SETTINGS to "Sound"
            q.contains("dnd") || q.contains("do not disturb") ->
                Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS to "Do Not Disturb"
            q.contains("battery") ->
                Settings.ACTION_BATTERY_SAVER_SETTINGS to "Battery"
            q.contains("storage") ->
                Settings.ACTION_INTERNAL_STORAGE_SETTINGS to "Storage"
            q.contains("accessibility") ->
                Settings.ACTION_ACCESSIBILITY_SETTINGS to "Accessibility"
            q.contains("security") || q.contains("lock") || q.contains("privacy") || q.contains("biometric") ->
                Settings.ACTION_SECURITY_SETTINGS to "Security"
            q.contains("nfc") ->
                Settings.ACTION_NFC_SETTINGS to "NFC"
            q.contains("notification") ->
                Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS to "Notifications"
            q.contains("date") || q.contains("time") ->
                Settings.ACTION_DATE_SETTINGS to "Date & Time"
            q.contains("language") ->
                Settings.ACTION_LOCALE_SETTINGS to "Languages"
            q.contains("keyboard") || q.contains("input") ->
                Settings.ACTION_INPUT_METHOD_SETTINGS to "Keyboard"
            q.contains("developer") ->
                Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS to "Developer Options"
            q.contains("about") || q.contains("device info") ->
                Settings.ACTION_DEVICE_INFO_SETTINGS to "About Phone"
            q.contains("dark") || q.contains("theme") ->
                Settings.ACTION_DISPLAY_SETTINGS to "Display / Dark Mode"
            q.contains("app") ->
                Settings.ACTION_APPLICATION_SETTINGS to "Apps"
            else -> Settings.ACTION_SETTINGS to "Settings"
        }
        return runCatching {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true to "Opened $label settings"
        }.getOrElse {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true to "Opened Settings"
            }.getOrElse {
                false to "Could not open Settings."
            }
        }
    }

    private fun openPanelForToggle(target: SettingToggleTarget): Boolean {
        val intent = when (target) {
            SettingToggleTarget.WIFI -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_WIFI)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }
            SettingToggleTarget.MOBILE_DATA -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
            }
            SettingToggleTarget.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            SettingToggleTarget.HOTSPOT -> Intent(Settings.ACTION_WIRELESS_SETTINGS)
            SettingToggleTarget.LOCATION -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            SettingToggleTarget.AIRPLANE_MODE -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            val fallbackAction = when (target) {
                SettingToggleTarget.WIFI -> Settings.ACTION_WIFI_SETTINGS
                SettingToggleTarget.MOBILE_DATA -> Settings.ACTION_NETWORK_OPERATOR_SETTINGS
                else -> Settings.ACTION_SETTINGS
            }
            runCatching {
                context.startActivity(Intent(fallbackAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
        }
    }

    private fun openWriteSettingsPermission() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                android.net.Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    private fun openDndAccessSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}
