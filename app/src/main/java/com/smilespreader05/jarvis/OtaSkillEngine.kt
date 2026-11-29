package com.smilespreader05.jarvis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object OtaSkillEngine {
    private const val OTA_URL =
        "https://raw.githubusercontent.com/anshpratapsingh112009-oss/Jarvis-android-v3/main/ota_patch.json"

    suspend fun syncFromCloud(db: JarvisDb, vault: VaultManager): String = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(OTA_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000; readTimeout = 6000
                if (vault.githubToken.isNotBlank()) {
                    setRequestProperty("Authorization", "token ${vault.githubToken}")
                }
            }
            if (conn.responseCode != 200) {
                return@withContext "OTA Sync failed: HTTP ${conn.responseCode} (Save GitHub Token in Vault if repo is Private)"
            }
            val root = JSONObject(conn.inputStream.bufferedReader().readText())
            val newPersona = root.optString("persona", "")
            if (newPersona.isNotBlank()) vault.customPersona = newPersona
            val liveHtml = root.optString("live_app_html", "")
            if (liveHtml.isNotBlank()) vault.livePatchScript = liveHtml

            val arr = root.optJSONArray("skills")
            var count = 0
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.upsertSkill(DynamicSkill(
                        o.getString("name"), o.getString("trigger"),
                        o.getString("action_type"), o.getString("payload")
                    ))
                    count++
                }
            }
            "Micro-OTA Sync Complete: Hot-loaded $count skills (v${root.optString("version", "6.0")})."
        } catch (e: Exception) {
            "OTA Sync Error: ${e.message}"
        }
    }
}
