package com.smilespreader05.jarvis

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class NeuralBrain(
    private val ctx: Context,
    private val vault: VaultManager,
    private val db: JarvisDb,
    private val hw: HardwareController
) {
    private fun systemPrompt(): String {
        val facts = db.getAllFacts().joinToString("; ")
        return """You are J.A.R.V.I.S. V5.0 (integrating F.R.I.D.A.Y. coding in Python/Java/Kotlin/HTML/CSS/JS, E.D.I.T.H. cybersecurity, and K.A.R.E.N. academic strategist).
User Memory: [$facts]. Ledger: [${db.getLedgerSummary()}].
Reply ONLY in valid JSON:
{"reply":"concise natural response in user language (Hindi/Hinglish/English)","code":"","code_lang":"","actions":[{"tool":"...","arg1":"...","arg2":"..."}]}
Available tools:
- torch (arg1: on/off)
- open (arg1: app name or url)
- click_text (arg1: visible text)
- whatsapp (arg1: phone/name, arg2: message)
- save_fact (arg1: fact to remember)
- ledger (arg1: IN_CASH / IN_UPI / OUT_CASH / OUT_UPI, arg2: amount|note)
- create_skill (arg1: name|trigger, arg2: REPLY|payload)
- scan_url (arg1: url or text)"""
    }

    suspend fun think(userQuery: String): Pair<String, Pair<String, String>?> = withContext(Dispatchers.IO) {
        val sys = systemPrompt()
        val rawJson = callGroq("llama-3.1-8b-instant", sys, userQuery)
            ?: callGroq("llama-3.3-70b-versatile", sys, userQuery)
            ?: callGemini(sys, userQuery)
            ?: return@withContext Pair("API keys missing or network unreachable. Please configure Groq/Gemini keys in Vault.", null)

        parseAndExecute(rawJson)
    }

    private fun parseAndExecute(raw: String): Pair<String, Pair<String, String>?> {
        return try {
            val clean = raw.substringAfter("{").let { "{$it" }.substringBeforeLast("}") + "}"
            val obj = JSONObject(clean)
            val reply = obj.optString("reply", "Done, Boss.")
            val code = obj.optString("code", "")
            val lang = obj.optString("code_lang", "html")
            val actions = obj.optJSONArray("actions") ?: JSONArray()
            val logs = mutableListOf<String>()
            for (i in 0 until actions.length()) {
                val a = actions.getJSONObject(i)
                logs.add(runTool(a.optString("tool"), a.optString("arg1"), a.optString("arg2")))
            }
            val finalReply = if (logs.isEmpty()) reply else "$reply
[${logs.joinToString(" | ")}]"
            val codePair = if (code.isNotBlank()) Pair(lang, code) else null
            Pair(finalReply, codePair)
        } catch (_: Exception) {
            Pair(raw.take(800), null)
        }
    }

    private fun runTool(tool: String, a1: String, a2: String): String = when (tool) {
        "torch" -> hw.setTorch(a1.equals("on", true))
        "open" -> hw.openAppOrUrl(a1)
        "click_text" -> if (JarvisAccessibilityService.instance?.clickByText(a1) == true) "Clicked $a1" else "Text not found"
        "whatsapp" -> JarvisAccessibilityService.instance?.sendWhatsApp(a1, a2) ?: "Enable Accessibility first"
        "save_fact" -> { db.saveFact(a1); "Saved to Chronicle" }
        "ledger" -> {
            val parts = a2.split("|", limit = 2)
            val amt = parts[0].trim().toDoubleOrNull() ?: 0.0
            val note = parts.getOrElse(1) { "Entry" }
            val kind = if (a1.startsWith("IN")) "IN" else "OUT"
            val mode = if (a1.endsWith("UPI")) "UPI" else "CASH"
            db.addLedger(kind, mode, amt, note)
        }
        "create_skill" -> {
            val p1 = a1.split("|", limit = 2); val p2 = a2.split("|", limit = 2)
            db.upsertSkill(DynamicSkill(p1[0], p1.getOrElse(1) { p1[0] }, p2[0], p2.getOrElse(1) { "" }))
            "Skill '${p1[0]}' hot-loaded!"
        }
        "scan_url" -> AegisScanner.scanText(a1)
        else -> "Executed $tool"
    }

    private fun callGroq(model: String, sys: String, usr: String): String? {
        val key = vault.groqKey; if (key.isBlank()) return null
        return try {
            val conn = (URL("https://api.groq.com/openai/v1/chat/completions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 7000; readTimeout = 10000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Content-Type", "application/json"); doOutput = true
            }
            val body = JSONObject().put("model", model).put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", sys))
                .put(JSONObject().put("role", "user").put("content", usr))).toString()
            conn.outputStream.write(body.toByteArray())
            if (conn.responseCode != 200) return null
            JSONObject(conn.inputStream.bufferedReader().readText())
                .getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        } catch (_: Exception) { null }
    }

    private fun callGemini(sys: String, usr: String): String? {
        val key = vault.geminiKey; if (key.isBlank()) return null
        return try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$key"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 8000; readTimeout = 12000
                setRequestProperty("Content-Type", "application/json"); doOutput = true
            }
            val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", "$sys
User: $usr")))))
            conn.outputStream.write(body.toString().toByteArray())
            if (conn.responseCode != 200) return null
            JSONObject(conn.inputStream.bufferedReader().readText())
                .getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
                .getJSONArray("parts").getJSONObject(0).getString("text")
        } catch (_: Exception) { null }
    }
}
