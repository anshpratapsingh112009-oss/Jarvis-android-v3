package com.smilespreader05.jarvis

import android.Manifest
import android.annotation.SuppressLint
import android.content.*
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.*
import android.provider.CallLog
import android.provider.Telephony
import androidx.core.content.ContextCompat

class HardwareController(private val ctx: Context) {
    fun setTorch(on: Boolean): String { return try {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull() ?: return "No flash found."
        cm.setTorchMode(id, on)
        vibrate(50)
        if (on) "Torch activated." else "Torch turned off."
    } catch (e: Exception) { "Torch error: ${e.message}" } }

    fun getBatteryInfo(): String {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val tmp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        return "Battery: $lvl% (${if (chg) "Charging" else "Discharging"}), Temp: ${tmp}C"
    }

    fun getNetworkInfo(): String {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Network: Offline"
        val type = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            else -> "Connected"
        }
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        return "Network: $type Online (RSSI: ${wm.connectionInfo?.rssi ?: 0} dBm)"
    }

    @SuppressLint("MissingPermission")
    fun getLocation(): String {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return "Location permission required."
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        return if (loc != null) "GPS: ${loc.latitude}, ${loc.longitude}" else "GPS fix unavailable."
    }

    fun readRecentSms(): String {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED)
            return "READ_SMS permission required."
        val sb = StringBuilder("Recent SMS:\n")
        ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf("address", "body"), null, null, "date DESC LIMIT 3")?.use { c ->
            while (c.moveToNext()) sb.append("- ${c.getString(0)}: ${c.getString(1).take(60)}\n")
        }
        return sb.toString().trim()
    }

    fun readCallLogs(): String {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED)
            return "READ_CALL_LOG permission required."
        val sb = StringBuilder("Recent Calls:\n")
        ctx.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.TYPE), null, null, "date DESC LIMIT 3")?.use { c ->
            while (c.moveToNext()) sb.append("- ${c.getString(0)} (Type ${c.getInt(1)})\n")
        }
        return sb.toString().trim()
    }

    fun readClipboard(): String {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: return "Clipboard empty."
        val scan = if (text.contains("http")) " | ${AegisScanner.scanText(text)}" else ""
        return "Clipboard: $text$scan"
    }

    fun vibrate(ms: Long = 80) {
        val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    fun openAppOrUrl(target: String): String {
        val clean = target.trim()
        if (clean.startsWith("http://") || clean.startsWith("https://")) {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clean)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Opening URL: $clean"
        }
        val pm = ctx.packageManager
        val match = pm.getInstalledApplications(0).firstOrNull {
            pm.getApplicationLabel(it).toString().contains(clean, true) || it.packageName.contains(clean, true)
        }
        return if (match != null) {
            pm.getLaunchIntentForPackage(match.packageName)?.let {
                ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Launching ${pm.getApplicationLabel(match)}."
            } ?: "Cannot launch ${match.packageName}."
        } else "App '$clean' not found."
    }
}
