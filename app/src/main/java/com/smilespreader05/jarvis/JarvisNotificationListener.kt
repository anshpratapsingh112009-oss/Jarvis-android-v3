package com.smilespreader05.jarvis

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class JarvisNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val extras = sbn?.notification?.extras ?: return
        val title = extras.getString("android.title") ?: ""
        val text = extras.getCharSequence("android.text")?.toString() ?: ""
        val combined = "$title: $text"
        if (combined.length < 5) return
        if (AegisScanner.isThreat(combined)) {
            HudBus.state.value = HudAlertState.AEGIS_RED
            val alert = "AEGIS GUARDIAN ALERT from ${sbn.packageName}: Suspicious message blocked/flagged -> ${combined.take(90)}"
            HudBus.log(alert)
            HudBus.onVoiceCommand?.invoke("__SPEAK__$alert")
        }
    }
}
