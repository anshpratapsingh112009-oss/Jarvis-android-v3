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
        return """You are J.A.R.V.I.S. V5.0 (F.R.I.D.A.Y. coding, E.D.I.T.H. security, K.A.R.E.N. strategist).
Memory: [$facts]. Ledger: [${db.getLedgerSummary()}].
Reply ONLY in valid JSON:
{"reply":"natural concise reply in user language","code":"","code_lang":"","actions":[{"tool":"...","arg1":"...","arg2":"..."}]}
Tools: torch(on/off), open(app/url), click_text(text), whatsapp(phone/name, msg), save_fact(fact), ledger(IN_CASH/IN_UPI/OUT_CASH/OUT_UPI, amount|note), create_skill(name|trigger, REPLY|payload), scan_url(url)"""
    }

    suspend fun think(userQuery: String): Pair<String, Pair<String, String>?> = withContext(Dispatchers.IO) {
        val sys = systemPrompt()
        val errs = mutableListOf<String>()
        val rawJson = callGroq("openai/gpt-oss-20b", sys, userQuery, errs)
            ?: callGroq("openai/gpt-oss-120b", sys, userQuery, errs)
            ?: callGroqAuto(sys, userQuery, errs)
            ?: callGemini("gemini-2.5-flash", sys, userQuery, errs)
            ?: callGemini("gemini-2.5-flash-lite", sys, userQuery, errs)
            ?: return@withContext Pair("AI Connection Diagnostics:\n${errs.joinToString("\n")}", null)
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
            val finalReply = if (logs.isEmpty()) reply else "$reply\n[${logs.joinToString(" | ")}]"
            val codePair = if (code.isNotBlank()) Pair(lang, code) else null
            Pair(finalReply, codePair)
        } catch (_: Exception) { Pair(raw.take(800), null) }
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
            db.addLedger(if (a1.startsWith("IN")) "IN" else "OUT", if (a1.endsWith("UPI")) "UPI" else "CASH", amt, note)
        }
        "create_skill" -> {
            val p1 = a1.split("|", limit = 2); val p2 = a2.split("|", limit = 2)
            db.upsertSkill(DynamicSkill(p1[0], p1.getOrElse(1) { p1[0] }, p2[0], p2.getOrElse(1) { "" }))
            "Skill '${p1[0]}' hot-loaded!"
        }
        "scan_url" -> AegisScanner.scanText(a1)
        else -> "Executed $tool"
    }


    private fun callGroqAuto(sys: String, usr: String, errs: MutableList<String>): String? {
        val key = vault.groqKey; if (key.isBlank()) return null
        return try {
            val c = (URL("https://api.groq.com/openai/v1/models").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", "Bearer $key"); connectTimeout = 6000; readTimeout = 6000
            }
            if (c.responseCode != 200) return null
            val arr = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("data")
            for (i in 0 until arr.length()) {
                val id = arr.getJSONObject(i).getString("id")
                if (!id.contains("whisper", true) && !id.contains("guard", true)) {
                    callGroq(id, sys, usr, errs)?.let { return it }
                }
            }
            null
        } catch (_: Exception) { null }
    }

    private fun callGroq(model: String, sys: String, usr: String, errs: MutableList<String>): String? {
        val key = vault.groqKey
        if (key.isBlank()) { errs.add("Groq: Key empty"); return null }
        return try {
            val conn = (URL("https://api.groq.com/openai/v1/chat/completions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 8000; readTimeout = 12000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("User-Agent", "JarvisAndroidV5/1.0")
                setRequestProperty("Content-Type", "application/json"); doOutput = true
            }
            val body = JSONObject().put("model", model).put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", sys))
                .put(JSONObject().put("role", "user").put("content", usr))).toString()
            conn.outputStream.write(body.toByteArray())
            val code = conn.responseCode
            if (code != 200) {
                val errBody = conn.errorStream?.bufferedReader()?.readText()?.take(120) ?: ""
                errs.add("Groq($model) HTTP $code: $errBody")
                return null
            }
            JSONObject(conn.inputStream.bufferedReader().readText())
                .getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        } catch (e: Exception) { errs.add("Groq($model) Err: ${e.message}"); null }
    }

    private fun callGemini(model: String, sys: String, usr: String, errs: MutableList<String>): String? {
        val key = vault.geminiKey
        if (key.isBlank()) { errs.add("Gemini: Key empty"); return null }
        return try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 8000; readTimeout = 12000
                setRequestProperty("Content-Type", "application/json"); doOutput = true
            }
            val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", "$sys\nUser: $usr")))))
            conn.outputStream.write(body.toString().toByteArray())
            val code = conn.responseCode
            if (code != 200) {
                val errBody = conn.errorStream?.bufferedReader()?.readText()?.take(120) ?: ""
                errs.add("Gemini($model) HTTP $code: $errBody")
                return null
            }
            JSONObject(conn.inputStream.bufferedReader().readText())
                .getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
                .getJSONArray("parts").getJSONObject(0).getString("text")
        } catch (e: Exception) { errs.add("Gemini($model) Err: ${e.message}"); null }
    }
}
