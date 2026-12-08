package com.example.automation

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.example.data.DeviceTelemetry
import com.example.data.PermissionStatusSnapshot
import com.example.service.JarvisAccessibilityService
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val TAG = "DeviceController"

data class ActionResult(
    val success: Boolean,
    val message: String,
    val badge: String? = null
)

class DeviceController(private val context: Context) {

    @Volatile
    private var torchEnabled: Boolean = false

    @Volatile
    private var cachedWindowBrightnessPercent: Int = -1

    private val appAliases: Map<String, List<String>> = mapOf(
        "youtube" to listOf("youtube", "yt", "यूट्यूब"),
        "whatsapp" to listOf("whatsapp", "whats app", "wapp", "व्हाट्सएप", "वाट्सएप"),
        "chrome" to listOf("chrome", "browser", "google chrome", "क्रोम"),
        "camera" to listOf("camera", "cam", "कैमरा"),
        "settings" to listOf("settings", "setting", "सेटिंग्स", "सेटिंग"),
        "instagram" to listOf("instagram", "insta", "इंस्टाग्राम"),
        "maps" to listOf("maps", "google maps", "मैप्स"),
        "gmail" to listOf("gmail", "mail", "email", "जीमेल"),
        "calculator" to listOf("calculator", "calc", "कैलकुलेटर"),
        "calendar" to listOf("calendar", "कैलेंडर"),
        "clock" to listOf("clock", "alarm", "घड़ी"),
        "spotify" to listOf("spotify", "music", "स्पॉटिफाई"),
        "phone" to listOf("phone", "dialer", "call", "फ़ोन", "फोन"),
        "messages" to listOf("messages", "sms", "messaging", "मैसेज"),
        "play store" to listOf("play store", "playstore", "google play", "प्ले स्टोर"),
        "photos" to listOf("photos", "gallery", "गैलरी", "फोटो"),
        "files" to listOf("files", "file manager", "फाइल्स"),
        "telegram" to listOf("telegram", "टेलीग्राम"),
        "x" to listOf("twitter", "x")
    )

    fun readPermissionSnapshot(): PermissionStatusSnapshot {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val hasCamera = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        val hasCallPhone = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        val hasBluetooth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val hasOverlay = Settings.canDrawOverlays(context)
        val hasWriteSettings = Settings.System.canWrite(context)
        val hasAccessibility = isAccessibilityServiceEnabled()
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        val ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false

        return PermissionStatusSnapshot(
            hasMicrophone = hasMic,
            hasNotifications = hasNotif,
            hasCamera = hasCamera,
            hasCallPhone = hasCallPhone,
            hasContacts = hasContacts,
            hasBluetooth = hasBluetooth,
            hasAccessibility = hasAccessibility,
            hasOverlay = hasOverlay,
            hasWriteSettings = hasWriteSettings,
            isIgnoringBatteryOptimizations = ignoringBattery
        )
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        if (JarvisAccessibilityService.isConnected.value) return true
        return try {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return false
            val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            enabledServices.any {
                it.resolveInfo?.serviceInfo?.packageName == context.packageName
            }
        } catch (e: Exception) {
            Log.w(TAG, "Accessibility check failed", e)
            false
        }
    }

    fun readTelemetry(): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f

        val statFs = StatFs(Environment.getDataDirectory().path)
        val totalBytes = statFs.totalBytes
        val availBytes = statFs.availableBytes
        val gbDivisor = 1024f * 1024f * 1024f
        val totalGb = totalBytes / gbDivisor
        val freeGb = availBytes / gbDivisor

        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(0L)

        val (netType, netDetail) = readNetworkInfo()

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
        val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7
        val volPct = ((curVol.toFloat() / maxVol) * 100f).roundToInt().coerceIn(0, 100)

        val sysBrightness = runCatching {
            val raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            ((raw / 255f) * 100f).roundToInt().coerceIn(0, 100)
        }.getOrDefault(60)

        val brightnessPct = if (cachedWindowBrightnessPercent >= 0) {
            cachedWindowBrightnessPercent
        } else {
            sysBrightness
        }

        return DeviceTelemetry(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            batteryTempC = tempC,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            ramUsedMb = usedRamMb,
            ramTotalMb = totalRamMb,
            networkType = netType,
            networkDetail = netDetail,
            isTorchOn = torchEnabled,
            mediaVolumePercent = volPct,
            brightnessPercent = brightnessPct
        )
    }

    private fun readNetworkInfo(): Pair<String, String> {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "Offline" to "No connectivity service"
            val network = cm.activeNetwork ?: return "Offline" to "No active network"
            val caps = cm.getNetworkCapabilities(network) ?: return "Offline" to "No capabilities"
            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                    "Wi-Fi" to if (hasInternet) "Connected · Internet Ready" else "Connected · Limited"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                    "Mobile Data" to if (hasInternet) "Cellular Active" else "Limited"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ->
                    "Ethernet" to "Wired Link Active"
                else -> "Connected" to "Network Online"
            }
        } catch (e: Exception) {
            Log.w(TAG, "Network read failed", e)
            "Unknown" to "Unavailable"
        }
    }

    fun toggleFlashlight(targetState: Boolean? = null): ActionResult {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return ActionResult(false, "Camera service unavailable on this device.", "TORCH ERR")
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId == null) {
                return ActionResult(
                    false,
                    "No hardware flash unit detected on this device/emulator.",
                    "NO FLASH"
                )
            }
            val nextState = targetState ?: !torchEnabled
            cameraManager.setTorchMode(cameraId, nextState)
            torchEnabled = nextState
            val label = if (nextState) "Flashlight turned ON." else "Flashlight turned OFF."
            ActionResult(true, label, if (nextState) "TORCH ON" else "TORCH OFF")
        } catch (e: Exception) {
            Log.e(TAG, "Flashlight toggle error", e)
            ActionResult(false, "Could not toggle flashlight: ${e.localizedMessage}", "TORCH ERR")
        }
    }

    fun setMediaVolumePercent(percent: Int): ActionResult {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return ActionResult(false, "Audio service unavailable.", "AUDIO ERR")
            val clamped = percent.coerceIn(0, 100)
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val targetVol = ((clamped / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, AudioManager.FLAG_SHOW_UI)
            ActionResult(true, "Media volume set to $clamped%.", "VOL $clamped%")
        } catch (e: Exception) {
            ActionResult(false, "Could not adjust volume: ${e.localizedMessage}", "AUDIO ERR")
        }
    }

    fun adjustMediaVolume(deltaPercent: Int): ActionResult {
        val current = readTelemetry().mediaVolumePercent
        return setMediaVolumePercent(current + deltaPercent)
    }

    fun setBrightnessPercent(percent: Int, onWindowBrightnessChange: (Float) -> Unit): ActionResult {
        val clamped = percent.coerceIn(5, 100)
        cachedWindowBrightnessPercent = clamped
        val normalized = (clamped / 100f).coerceIn(0.05f, 1.0f)
        onWindowBrightnessChange(normalized)

        return if (Settings.System.canWrite(context)) {
            runCatching {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    (normalized * 255f).roundToInt().coerceIn(10, 255)
                )
            }
            ActionResult(true, "System & screen brightness set to $clamped%.", "BRIGHT $clamped%")
        } else {
            ActionResult(
                true,
                "App brightness set to $clamped%. Grant 'Modify System Settings' in Settings for system-wide brightness.",
                "BRIGHT $clamped%"
            )
        }
    }

    fun openApp(rawQuery: String): ActionResult {
        val cleaned = rawQuery.trim().lowercase()
            .replace("app", "")
            .replace("application", "")
            .trim()
        if (cleaned.isBlank()) {
            return ActionResult(false, "Please specify which app to open.", "OPEN APP")
        }

        // Resolve canonical alias if known
        val targetKeywords = mutableListOf(cleaned)
        for ((canonical, aliases) in appAliases) {
            if (aliases.any { cleaned.contains(it) || it.contains(cleaned) }) {
                targetKeywords.add(0, canonical)
                targetKeywords.addAll(aliases)
                break
            }
        }

        // Direct special system shortcuts
        if (targetKeywords.any { it == "settings" || it == "setting" }) {
            return openSystemSettings("main")
        }
        if (targetKeywords.any { it == "phone" || it == "dialer" }) {
            return launchSafeIntent(Intent(Intent.ACTION_DIAL), "Opening Phone dialer.", "OPEN PHONE")
        }

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val installedApps = pm.queryIntentActivities(mainIntent, 0)

        var bestMatch = installedApps.firstOrNull { resolveInfo ->
            val label = resolveInfo.loadLabel(pm).toString().lowercase()
            val pkg = resolveInfo.activityInfo.packageName.lowercase()
            targetKeywords.any { key -> label == key || pkg.endsWith(".$key") }
        }
        if (bestMatch == null) {
            bestMatch = installedApps.firstOrNull { resolveInfo ->
                val label = resolveInfo.loadLabel(pm).toString().lowercase()
                val pkg = resolveInfo.activityInfo.packageName.lowercase()
                targetKeywords.any { key -> label.contains(key) || pkg.contains(key) }
            }
        }

        return if (bestMatch != null) {
            val pkg = bestMatch.activityInfo.packageName
            val appName = bestMatch.loadLabel(pm).toString()
            val launchIntent = pm.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launchIntent != null) {
                context.startActivity(launchIntent)
                ActionResult(true, "Opening $appName.", "APP: $appName")
            } else {
                ActionResult(false, "Unable to launch $appName.", "LAUNCH ERR")
            }
        } else {
            // Friendly web fallback for popular services if not installed on emulator
            when {
                targetKeywords.contains("youtube") -> {
                    openUrl("https://m.youtube.com", "YouTube app not installed; opening YouTube in browser.")
                }
                else -> ActionResult(
                    false,
                    "App \"$rawQuery\" was not found installed on this device.",
                    "NOT FOUND"
                )
            }
        }
    }

    fun searchWeb(query: String): ActionResult {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return openUrl(
            "https://www.google.com/search?q=$encoded",
            "Searching Google for \"$query\"."
        )
    }

    fun searchYouTube(query: String): ActionResult {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return openUrl(
            "https://www.youtube.com/results?search_query=$encoded",
            "Searching YouTube for \"$query\"."
        )
    }

    fun openUrl(url: String, successMsg: String): ActionResult {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchSafeIntent(intent, successMsg, "WEB")
    }

    fun dialNumber(number: String): ActionResult {
        val digits = number.filter { it.isDigit() || it == '+' }
        val uri = Uri.parse("tel:$digits")
        val intent = Intent(Intent.ACTION_DIAL, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchSafeIntent(intent, "Opening dialer for $digits.", "DIAL")
    }

    fun draftSms(phoneNumber: String, message: String): ActionResult {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phoneNumber")).apply {
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchSafeIntent(intent, "Drafted SMS message for your review.", "DRAFT SMS")
    }

    fun draftWhatsApp(message: String): ActionResult {
        val encoded = URLEncoder.encode(message, "UTF-8")
        return openUrl(
            "https://api.whatsapp.com/send?text=$encoded",
            "Prepared WhatsApp draft. Select recipient to send."
        )
    }

    fun setTimer(seconds: Int, label: String): ActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceAtLeast(1))
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Jarvis Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchSafeIntent(intent, "Setting timer for ${seconds}s.", "TIMER")
    }

    fun setAlarm(hour: Int, minute: Int, label: String): ActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Jarvis Alarm" })
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchSafeIntent(
            intent,
            "Setting alarm for %02d:%02d.".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59)),
            "ALARM"
        )
    }

    fun openSystemSettings(section: String): ActionResult {
        val action = when (section.lowercase()) {
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth", "bt" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "overlay" -> Settings.ACTION_MANAGE_OVERLAY_PERMISSION
            "write_settings" -> Settings.ACTION_MANAGE_WRITE_SETTINGS
            "battery_optimization" -> Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
            "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).apply {
            if (action == Settings.ACTION_MANAGE_OVERLAY_PERMISSION ||
                action == Settings.ACTION_MANAGE_WRITE_SETTINGS ||
                action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
            ) {
                data = Uri.parse("package:${context.packageName}")
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchSafeIntent(intent, "Opening $section settings.", "SETTINGS")
    }

    fun currentTimeAndDateSummary(hindi: Boolean): String {
        val now = Date()
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault())
        return if (hindi) {
            "Abhi samay ${timeFmt.format(now)} hai, aur aaj ${dateFmt.format(now)} hai."
        } else {
            "It is currently ${timeFmt.format(now)} on ${dateFmt.format(now)}."
        }
    }

    fun formatTelemetrySummary(hindi: Boolean): String {
        val t = readTelemetry()
        val chargingLabel = if (t.isCharging) "charging" else "on battery"
        return if (hindi) {
            "Battery ${t.batteryPercent}% ($chargingLabel, ${"%.1f".format(t.batteryTempC)}°C). " +
                "Storage ${"%.1f".format(t.storageFreeGb)} GB free / ${"%.1f".format(t.storageTotalGb)} GB total. " +
                "RAM ${t.ramUsedMb} MB used / ${t.ramTotalMb} MB. Network: ${t.networkType}."
        } else {
            "Battery is at ${t.batteryPercent}% ($chargingLabel, ${"%.1f".format(t.batteryTempC)}°C). " +
                "Storage has ${"%.1f".format(t.storageFreeGb)} GB free out of ${"%.1f".format(t.storageTotalGb)} GB. " +
                "Memory usage is ${t.ramUsedMb} MB of ${t.ramTotalMb} MB. Network: ${t.networkType} (${t.networkDetail})."
        }
    }

    private fun launchSafeIntent(intent: Intent, successMsg: String, badge: String): ActionResult {
        return try {
            context.startActivity(intent)
            ActionResult(true, successMsg, badge)
        } catch (e: Exception) {
            Log.e(TAG, "Intent launch failed: $badge", e)
            ActionResult(false, "No compatible app available on this device for this action.", "UNAVAILABLE")
        }
    }
}
