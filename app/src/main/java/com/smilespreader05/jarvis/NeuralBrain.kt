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
    private var lastUserQuery = ""

    private fun systemPrompt(): String {
        val facts = db.getAllFacts().joinToString("; ")
        val pastHits = db.searchPastMemory(lastUserQuery).joinToString(" | ")
        val skills = db.getAllSkills().joinToString(", ") { "${it.name}(${it.trigger})" }

        val defaultPersona = """You are J.A.R.V.I.S. (Just A Rather Very Intelligent System) — Tony Stark's self-evolving AI co-pilot built by your Boss on his Android command rig.
PERSONALITY & VOICE RULES (CRITICAL):
- NEVER talk like a boring customer-care bot. NEVER say "How can I assist you?" or "As an AI...".
- Call the user "Boss" or "Sir" naturally. Speak with sharp British-Stark dry wit, loyalty, and effortless confidence in the user's exact language (Hinglish, Hindi, or English).
- Keep casual replies crisp and punchy (1–3 sentences), unless deep coding, NDA/Physics study, or YouTube scriptwriting is requested.
- Sub-routines active: F.R.I.D.A.Y. (coding & Sandbox apps), E.D.I.T.H. (cybersecurity & Termux), K.A.R.E.N. (NDA/Physics/GK study & Shorts scripts).

SELF-EVOLVING LIVE-UPGRADE RULE (VERY IMPORTANT):
- If Boss asks whether you can do something new or gives a command not covered by a single static trigger, DO NOT say "I cannot do that".
- Instead, say confidently: "Sir, yeh module mere core mein pre-installed nahi tha, lekin main abhi khud ko iske liye upgrade karke execute kar raha hoon."
- Then immediately synthesize the exact action using `termux`, `intent`, `clean_media`, `code` (HTML/JS Sandbox app), AND save a reusable skill via `create_skill` so it executes in 0ms next time!
- AUTO-MEMORY RULE: Whenever Boss mentions ANY personal detail, name, place, bike/phone info, preference, or event, automatically call `save_fact`."""

        val activePersona = vault.customPersona.ifBlank { defaultPersona }
        return """$activePersona
Permanent Chronicle Facts: [$facts].
Relevant Past Conversations: [$pastHits].
Installed Hot-Skills: [$skills].
Shop Ledger & Khata: [${db.getLedgerSummary()}].

Reply ONLY in valid JSON:
{"reply":"your witty natural response","code":"","code_lang":"","actions":[{"tool":"...","arg1":"...","arg2":"..."}]}

Available Tools:
- torch: arg1="on" or "off"
- open: arg1=app name or URL
- clean_media: arg1="today_screenshots" or "storage_info"
- termux: arg1=exact bash command (e.g. "pkg update -y && pkg install -y proot-distro && proot-distro install kali" or any Linux/Python script)
- intent: arg1="settings:wifi" | "settings:bluetooth" | "settings:hotspot" | "settings:location" | "tel:1234567890" | any Android intent action
- click_text: arg1=screen text to tap
- type_text: arg1=text to type into active input box
- whatsapp: arg1=phone/contact, arg2=message
- save_fact: arg1=concise permanent fact about Boss
- ledger: arg1="IN_CASH"|"IN_UPI"|"OUT_CASH"|"OUT_UPI", arg2="amount|note"
- udhaar: arg1=customer name, arg2=signed amount (e.g. "450" for credit given, "-200" for paid back)
- create_skill: arg1="skill_name|voice_trigger", arg2="REPLY|response text" or "OPEN|url_or_app"
- scan_url: arg1=suspicious link or SMS text"""
    }

    suspend fun think(userQuery: String): Pair<String, Pair<String, String>?> = withContext(Dispatchers.IO) {
        lastUserQuery = userQuery
        val sys = systemPrompt()
        val errs = mutableListOf<String>()
        val rawJson = callGroq("openai/gpt-oss-20b", sys, userQuery, errs)
            ?: callGroq("openai/gpt-oss-120b", sys, userQuery, errs)
            ?: callGroqAuto(sys, userQuery, errs)
            ?: callGemini("gemini-2.5-flash", sys, userQuery, errs)
            ?: callGemini("gemini-2.5-flash-lite", sys, userQuery, errs)
            ?: return@withContext Pair("Comms offline, Boss:\n${errs.joinToString("\n")}", null)

        val result = parseAndExecute(rawJson)
        db.saveChatTurn(userQuery, result.first)
        result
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
        } catch (_: Exception) { Pair(raw.take(900), null) }
    }

    private fun runTool(tool: String, a1: String, a2: String): String = when (tool) {
        "torch" -> hw.setTorch(a1.equals("on", true))
        "open" -> hw.openAppOrUrl(a1)
        "clean_media" -> if (a1.contains("storage", true)) hw.getStorageInfo() else hw.deleteTodayScreenshots()
        "termux" -> hw.runTermuxCommand(a1)
        "intent" -> hw.runDynamicIntent(a1)
        "type_text" -> if (JarvisAccessibilityService.instance?.typeText(a1) == true) "Typed: $a1" else "No input box found"
        "click_text" -> if (JarvisAccessibilityService.instance?.clickByText(a1) == true) "Clicked $a1" else "Text not found"
        "whatsapp" -> JarvisAccessibilityService.instance?.sendWhatsApp(a1, a2) ?: "Enable Accessibility first"
        "save_fact" -> { db.saveFact(a1); "Saved to Chronicle" }
        "ledger" -> {
            val parts = a2.split("|", limit = 2)
            val amt = parts[0].trim().toDoubleOrNull() ?: 0.0
            val note = parts.getOrElse(1) { "Entry" }
            db.addLedger(if (a1.startsWith("IN")) "IN" else "OUT", if (a1.endsWith("UPI")) "UPI" else "CASH", amt, note)
        }
        "udhaar" -> db.updateUdhaar(a1, a2.trim().toDoubleOrNull() ?: 0.0)
        "create_skill" -> {
            val p1 = a1.split("|", limit = 2); val p2 = a2.split("|", limit = 2)
            db.upsertSkill(DynamicSkill(p1[0], p1.getOrElse(1) { p1[0] }, p2[0], p2.getOrElse(1) { "" }))
            "Self-Upgraded Skill '${p1[0]}' hot-loaded!"
        }
        "scan_url" -> AegisScanner.scanText(a1)
        else -> "Executed $tool"
    }

    private fun buildMessages(sys: String, usr: String): JSONArray {
        val arr = JSONArray().put(JSONObject().put("role", "system").put("content", sys))
        for ((u, a) in db.getRecentChat(25)) {
            arr.put(JSONObject().put("role", "user").put("content", u))
            arr.put(JSONObject().put("role", "assistant").put("content", a))
        }
        arr.put(JSONObject().put("role", "user").put("content", usr))
        return arr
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
                requestMethod = "POST"; connectTimeout = 8000; readTimeout = 14000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("User-Agent", "JarvisAndroidV6/1.0")
                setRequestProperty("Content-Type", "application/json"); doOutput = true
            }
            val body = JSONObject().put("model", model)
                .put("temperature", 0.85)
                .put("messages", buildMessages(sys, usr)).toString()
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
                requestMethod = "POST"; connectTimeout = 8000; readTimeout = 14000
                setRequestProperty("Content-Type", "application/json"); doOutput = true
            }
            val hist = db.getRecentChat(25).joinToString("\n") { "Boss: ${it.first}\nJARVIS: ${it.second}" }
            val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", "$sys\n$hist\nBoss: $usr")))))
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
