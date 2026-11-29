package com.smilespreader05.jarvis

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow

enum class HudAlertState { ONLINE_CYAN, THINKING_YELLOW, AEGIS_RED }

object HudBus {
    val state = MutableStateFlow(HudAlertState.ONLINE_CYAN)
    val lastResponse = MutableStateFlow("STARK OMNI-CORE V5.0 ONLINE.")
    val logs = MutableStateFlow(listOf("J.A.R.V.I.S. V5.0 initialized."))
    var onVoiceCommand: ((String) -> Unit)? = null
    var onShutdownAll: (() -> Unit)? = null

    fun log(msg: String) {
        lastResponse.value = msg
        logs.value = (logs.value + msg).takeLast(40)
    }
}

class VaultManager(context: Context) {
    private val prefs: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, "stark_vault_v5", masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        context.getSharedPreferences("stark_vault_fallback", Context.MODE_PRIVATE)
    }

    var groqKey: String
        get() = (prefs.getString("groq_key", "") ?: "").replace(Regex("\s+"), "")
        set(v) = prefs.edit().putString("groq_key", v.trim()).apply()

    var geminiKey: String
        get() = (prefs.getString("gemini_key", "") ?: "").replace(Regex("\s+"), "")
        set(v) = prefs.edit().putString("gemini_key", v.trim()).apply()

    var wakeWordEnabled: Boolean
        get() = prefs.getBoolean("wake_enabled", false)
        set(v) = prefs.edit().putBoolean("wake_enabled", v).apply()

    var cameraGestureEnabled: Boolean
        get() = prefs.getBoolean("cam_gesture", false)
        set(v) = prefs.edit().putBoolean("cam_gesture", v).apply()

    var liveDuplexEnabled: Boolean
        get() = prefs.getBoolean("live_duplex", false)
        set(v) = prefs.edit().putBoolean("live_duplex", v).apply()
}
