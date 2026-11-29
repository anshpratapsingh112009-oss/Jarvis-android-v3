package com.smilespreader05.jarvis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object OtaSkillEngine {
    private const val OTA_URL =
        "https://raw.githubusercontent.com/anshpratapsingh112009-oss/Jarvis-android-v3/main/ota_patch.json"

    suspend fun syncFromCloud(db: JarvisDb): String = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(OTA_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000; readTimeout = 6000
            }
            if (conn.responseCode != 200) return@withContext "OTA Sync failed: HTTP ${conn.responseCode}"
            val raw = conn.inputStream.bufferedReader().readText()
            val root = JSONObject(raw)
            val arr = root.optJSONArray("skills") ?: return@withContext "OTA Patch: 0 skills found."
            var count = 0
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.upsertSkill(DynamicSkill(
                    o.getString("name"), o.getString("trigger"),
                    o.getString("action_type"), o.getString("payload")
                ))
                count++
            }
            "Micro-OTA Sync Complete: Hot-loaded $count skills (v${root.optString("version", "5.0")})."
        } catch (e: Exception) {
            "OTA Sync Error: ${e.message}"
        }
    }
}
