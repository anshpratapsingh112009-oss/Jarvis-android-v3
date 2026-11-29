package com.smilespreader05.jarvis

import android.content.Context
import java.text.SimpleDateFormat
import java.util.*

object AegisScanner {
    private val badPatterns = listOf(
        ".apk", "kyc update", "lottery", "winner", "account blocked",
        "bit.ly", "tinyurl", "free-gift", "verify-pan", "upi-refund", "otp share"
    )
    fun isThreat(text: String): Boolean {
        val low = text.lowercase()
        return badPatterns.any { low.contains(it) } || (low.contains("http://") && !low.contains("localhost"))
    }
    fun scanText(text: String): String {
        val low = text.lowercase()
        val hits = badPatterns.filter { low.contains(it) }
        return if (hits.isNotEmpty() || low.contains("http://")) {
            HudBus.state.value = HudAlertState.AEGIS_RED
            "AEGIS ALERT [HIGH RISK]: Suspicious patterns (${hits.joinToString()}). Do NOT open!"
        } else "AEGIS SHIELD [SAFE]: No phishing or malicious APK signatures detected."
    }
}

class ReflexBrain(private val ctx: Context, private val hw: HardwareController, private val db: JarvisDb) {
    fun tryHandle(raw: String): String? {
        val q = raw.trim().lowercase()
        db.getSkills().firstOrNull { q.contains(it.trigger) }?.let { s ->
            return when (s.actionType) {
                "REPLY" -> s.payload
                "URL", "APP" -> hw.openAppOrUrl(s.payload)
                else -> "Skill [${s.name}]: ${s.payload}"
            }
        }
        return when {
            q in listOf("torch on", "flashlight on", "light on") -> hw.setTorch(true)
            q in listOf("torch off", "flashlight off", "light off") -> hw.setTorch(false)
            q.contains("battery") || q.contains("temperature") -> hw.getBatteryInfo()
            q.contains("wifi") || q.contains("network status") -> hw.getNetworkInfo()
            q.contains("my location") || q == "gps" -> hw.getLocation()
            q.contains("read sms") || q.contains("recent sms") -> hw.readRecentSms()
            q.contains("call log") || q.contains("missed call") -> hw.readCallLogs()
            q.contains("read clipboard") || q == "clipboard" -> hw.readClipboard()
            q.startsWith("scan ") -> AegisScanner.scanText(raw.substringAfter(" "))
            q == "time" || q == "what time is it" ->
                "Time: ${SimpleDateFormat("hh:mm a, dd MMM yyyy", Locale.getDefault()).format(Date())}"
            q == "hisab" || q == "ledger" || q == "balance" -> db.getLedgerSummary()
            q == "backup ledger" || q == "export backup" -> db.exportBackup(ctx)
            q.startsWith("open ") -> hw.openAppOrUrl(raw.substringAfter(" "))
            q == "scroll down" -> { JarvisAccessibilityService.instance?.scroll(true); "Scrolling down." }
            q == "scroll up" -> { JarvisAccessibilityService.instance?.scroll(false); "Scrolling up." }
            q == "go home" -> { JarvisAccessibilityService.instance?.globalNav(1); "Home screen." }
            q == "go back" -> { JarvisAccessibilityService.instance?.globalNav(2); "Back." }
            else -> null
        }
    }
}
