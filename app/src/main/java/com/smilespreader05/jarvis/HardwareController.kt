package com.smilespreader05.jarvis

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import java.util.Calendar

class HardwareController(private val ctx: Context) {
    private var torchOn = false

    fun setTorch(enable: Boolean): String {
        return try {
            val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull() ?: return "No camera flash found."
            cm.setTorchMode(id, enable)
            torchOn = enable
            if (enable) "Flashlight ON, Boss." else "Flashlight OFF, Boss."
        } catch (e: Exception) {
            "Torch error: ${e.message}"
        }
    }

    
    fun getBatteryInfo(): String = getBatteryStatus()
    fun getNetworkInfo(): String = getNetworkStatus()

    fun getLocation(): String {
        return try {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
            val loc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER)
                ?: lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
            if (loc != null) "GPS: ${loc.latitude}, ${loc.longitude}" else "GPS: Location unavailable (enable GPS)."
        } catch (_: Exception) { "GPS: Permission required." }
    }

    fun readRecentSms(): String {
        return try {
            val sb = StringBuilder()
            ctx.contentResolver.query(Uri.parse("content://sms/inbox"), arrayOf("address", "body"), null, null, "date DESC LIMIT 3")?.use { c ->
                while (c.moveToNext()) sb.append("${c.getString(0)}: ${c.getString(1).take(50)} | ")
            }
            if (sb.isEmpty()) "No recent SMS." else sb.toString()
        } catch (_: Exception) { "SMS permission required." }
    }

    fun readCallLogs(): String {
        return try {
            val sb = StringBuilder()
            ctx.contentResolver.query(android.provider.CallLog.Calls.CONTENT_URI, arrayOf("number", "type"), null, null, "date DESC LIMIT 5")?.use { c ->
                while (c.moveToNext()) sb.append("${c.getString(0)} | ")
            }
            if (sb.isEmpty()) "No recent calls." else "Recent calls: $sb"
        } catch (_: Exception) { "Call log permission required." }
    }

    fun readClipboard(): String {
        return try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.primaryClip?.getItemAt(0)?.text?.toString() ?: "Clipboard empty."
        } catch (_: Exception) { "Clipboard unavailable." }
    }

    fun getBatteryStatus(): String {
        val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return "Battery: $level% (${if (charging) "Charging" else "Discharging"})."
    }

    fun getNetworkStatus(): String {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return "Network: Offline."
        val caps = cm.getNetworkCapabilities(net) ?: return "Network: No capabilities."
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Network: Connected via Wi-Fi."
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Network: Connected via Mobile Data."
            else -> "Network: Online."
        }
    }

    fun getStorageInfo(): String {
        val stat = StatFs(Environment.getDataDirectory().path)
        val availGb = (stat.availableBytes / (1024.0 * 1024.0 * 1024.0))
        val totalGb = (stat.totalBytes / (1024.0 * 1024.0 * 1024.0))
        return String.format("Internal Storage: %.2f GB free out of %.2f GB.", availGb, totalGb)
    }

    fun deleteTodayScreenshots(): String {
        return try {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val startOfDaySec = cal.timeInMillis / 1000L
            val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val proj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATA)
            var count = 0
            ctx.contentResolver.query(
                uri, proj,
                "${MediaStore.Images.Media.DATE_ADDED} >= ?",
                arrayOf(startOfDaySec.toString()), null
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val name = c.getString(1) ?: ""
                    val path = c.getString(2) ?: ""
                    if (name.contains("screenshot", true) || path.contains("screenshot", true)) {
                        val delUri = ContentUris.withAppendedId(uri, id)
                        if (ctx.contentResolver.delete(delUri, null, null) > 0) count++
                    }
                }
            }
            if (count > 0) "Cleaned $count screenshots taken today, Boss."
            else "No screenshots from today found (or grant Storage permission in App Settings)."
        } catch (e: Exception) {
            "Media cleanup error: ${e.message}"
        }
    }

    fun runTermuxCommand(bashCmd: String): String {
        return try {
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", bashCmd))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
            }
            ctx.startService(intent)
            "Dispatched to Termux: `$bashCmd`"
        } catch (e: Exception) {
            "Termux Bridge Error: ${e.message} (Ensure Termux external-apps=true & permission granted)"
        }
    }

    fun runDynamicIntent(actionOrUrl: String): String {
        return try {
            val intent = when {
                actionOrUrl.startsWith("settings:", true) -> {
                    val sub = actionOrUrl.substringAfter(":").lowercase()
                    val act = when (sub) {
                        "wifi" -> Settings.ACTION_WIFI_SETTINGS
                        "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                        "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
                        "hotspot", "tether" -> Settings.ACTION_WIRELESS_SETTINGS
                        "apps" -> Settings.ACTION_APPLICATION_SETTINGS
                        else -> Settings.ACTION_SETTINGS
                    }
                    Intent(act)
                }
                actionOrUrl.startsWith("tel:", true) -> Intent(Intent.ACTION_DIAL, Uri.parse(actionOrUrl))
                else -> Intent(actionOrUrl)
            }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            ctx.startActivity(intent)
            "Executed system intent: $actionOrUrl"
        } catch (e: Exception) {
            "Intent Error: ${e.message}"
        }
    }

    fun openAppOrUrl(target: String): String {
        val clean = target.trim()
        return try {
            if (clean.startsWith("http://") || clean.startsWith("https://") || clean.contains(".com") || clean.contains(".in") || clean.contains(".org")) {
                val url = if (clean.startsWith("http")) clean else "https://$clean"
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                "Opening $url"
            } else {
                val pm = ctx.packageManager
                val known = when (clean.lowercase()) {
                    "youtube" -> "com.google.android.youtube"
                    "whatsapp" -> "com.whatsapp"
                    "chrome" -> "com.android.chrome"
                    "termux" -> "com.termux"
                    "settings" -> "com.android.settings"
                    "camera" -> "com.android.camera"
                    else -> null
                }
                val launch = known?.let { pm.getLaunchIntentForPackage(it) } ?: run {
                    val apps = pm.getInstalledApplications(0)
                    val match = apps.firstOrNull { pm.getApplicationLabel(it).toString().contains(clean, true) }
                    match?.let { pm.getLaunchIntentForPackage(it.packageName) }
                }
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(launch)
                    "Launched $clean, Boss."
                } else {
                    "App '$clean' not found on device."
                }
            }
        } catch (e: Exception) {
            "Launch error: ${e.message}"
        }
    }
}
