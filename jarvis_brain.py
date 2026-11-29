import json
import re
import httpx
from vault_config import load_vault
from chronicle_memory import save_chat, save_memory, recall_memories, add_ledger_entry, get_ledger_summary
from aegis_shield import scan_url
from action_executor import execute_device_action, self_evolve_tool

SYSTEM_PROMPT = """
You are J.A.R.V.I.S. (STARK OMNI-CORE), an ultra-advanced, witty, loyal AI system inspired by Tony Stark's AI.
You operate seamlessly in Hindi (Devanagari/Roman), Hinglish, and English—matching the user's language naturally.

INTERNAL AUTONOMOUS SUB-ROUTINES:
- F.R.I.D.A.Y.: Coding bugs, errors, or urgent tasks -> ultra-fast, sharp tactical fixes.
- E.D.I.T.H.: Links, URLs, security checks, or OSINT -> threat scan & dossier breakdown.
- K.A.R.E.N.: Career, exams, stress, or complex decisions -> supportive strategist.

AVAILABLE TOOLS (If action is needed, output ONLY a JSON list of tool objects like [{"tool": "..."}], otherwise reply normally in conversational text):
1. {"tool": "scan_url", "url": "https://..."} -> Check if any link/APK is safe or virus.
2. {"tool": "save_memory", "category": "personal|project|contact|study", "fact": "..."} -> Save important info permanently.
3. {"tool": "ledger_add", "entry_type": "income|expense", "amount": 500, "mode": "cash|upi", "note": "..."} -> Record money.
4. {"tool": "ledger_summary"} -> Get total hisab/balance summary.
5. {"tool": "device_action", "action": "torch_on|torch_off|battery_status|clipboard_get|open_app|open_url", "param": "..."} -> Control phone.
6. {"tool": "self_evolve", "tool_name": "name", "python_code": "..."} -> Write & run a new Python script.

If no tool is needed, reply directly as JARVIS with dry British-Indian wit, calling the user 'Sir'.
"""

async def get_live_groq_models(client: httpx.AsyncClient, headers: dict) -> list:
    try:
        r = await client.get("https://api.groq.com/openai/v1/models", headers=headers)
        if r.status_code == 200:
            all_ids = [m["id"] for m in r.json().get("data", [])]
            chat_models = [m for m in all_ids if not any(x in m.lower() for x in ("whisper", "guard", "tts", "playai", "distil", "gpt-oss"))]
            priority = [m for m in chat_models if any(k in m.lower() for k in ("70b", "llama-4", "qwen", "llama-3.3", "llama-3.1"))]
            others = [m for m in chat_models if m not in priority]
            return (priority + others)[:4]
    except Exception:
        pass
    return ["llama-3.1-8b-instant"]

async def call_llm(messages: list) -> str:
    vault = load_vault()
    groq_key = vault.get("GROQ_API_KEY", "").strip()
    gemini_key = vault.get("GEMINI_API_KEY", "").strip()
    last_error = ""

    if groq_key:
        headers = {"Authorization": f"Bearer {groq_key}", "Content-Type": "application/json"}
        groq_msgs = [{"role": "system", "content": SYSTEM_PROMPT}] + messages
        async with httpx.AsyncClient(timeout=20.0) as client:
            models = await get_live_groq_models(client, headers)
            for m in models:
                try:
                    payload = {"model": m, "messages": groq_msgs, "temperature": 0.5, "max_tokens": 1024}
                    resp = await client.post("https://api.groq.com/openai/v1/chat/completions", headers=headers, json=payload)
                    if resp.status_code == 200:
                        content = resp.json()["choices"][0]["message"].get("content", "")
                        if content and content.strip():
                            return content.strip()
                    last_error = f"Groq({m}) HTTP {resp.status_code}"
                except Exception as e:
                    last_error = f"Groq Error: {str(e)}"

    if gemini_key:
        headers = {"Content-Type": "application/json", "x-goog-api-key": gemini_key}
        contents = [{"role": ("user" if m["role"] == "user" else "model"), "parts": [{"text": m["content"]}]} for m in messages]
        payload = {
            "system_instruction": {"parts": [{"text": SYSTEM_PROMPT}]},
            "contents": contents,
            "generationConfig": {"temperature": 0.5}
        }
        async with httpx.AsyncClient(timeout=20.0) as client:
            for model in ["gemini-3.8-flash", "gemini-3.8-flash-lite", "gemini-3.0-flash"]:
                url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
                try:
                    resp = await client.post(url, headers=headers, json=payload)
                    if resp.status_code == 200:
                        return resp.json()["candidates"][0]["content"]["parts"][0]["text"]
                    last_error += f" | Gemini({model}) HTTP {resp.status_code}"
                except Exception as e:
                    last_error += f" | Gemini Error: {str(e)}"

    return f"Sir, connection diagnostics: {last_error}" if last_error else "Sir, koi API key active nahi hai."

async def run_single_tool(cmd: dict) -> str:
    t = cmd.get("tool")
    if t == "scan_url":
        res = await scan_url(cmd.get("url", ""))
        return json.dumps(res, ensure_ascii=False)
    elif t == "save_memory":
        await save_memory(cmd.get("category", "general"), cmd.get("fact", ""))
        return f"Saved to permanent memory: {cmd.get('fact', '')}"
    elif t == "ledger_add":
        return await add_ledger_entry(cmd.get("entry_type", "income"), float(cmd.get("amount", 0)), cmd.get("mode", "cash"), cmd.get("note", ""))
    elif t == "ledger_summary":
        return await get_ledger_summary()
    elif t == "device_action":
        return execute_device_action(cmd.get("action", ""), cmd.get("param", ""))
    elif t == "self_evolve":
        return self_evolve_tool(cmd.get("tool_name", "custom_script"), cmd.get("python_code", ""))
    return "Unknown tool."

async def process_user_input(user_text: str) -> str:
    await save_chat("user", user_text)

    urls = re.findall(r"https?://[^\s]+", user_text)
    if urls and ("safe" in user_text.lower() or "virus" in user_text.lower() or "check" in user_text.lower() or "link" in user_text.lower()):
        scan_res = await scan_url(urls[0])
        reply = (
            f"🛡️ **AEGIS THREAT SHIELD REPORT**\n"
            f"• URL: {scan_res['url']}\n"
            f"• Status: **{scan_res['status']}** (Risk Score: {scan_res['risk_score']}/100)\n"
            f"• Findings: {', '.join(scan_res['reasons'])}\n"
            f"• Engine Check: {scan_res['virustotal']}"
        )
        await save_chat("assistant", reply, "EDITH-AEGIS")
        return reply

    past_context = await recall_memories(user_text)
    enriched_prompt = f"[RECALLED LONG-TERM MEMORY]:\n{past_context}\n\n[USER COMMAND]:\n{user_text}" if past_context else user_text

    raw_reply = await call_llm([{"role": "user", "content": enriched_prompt}])

    if '"tool"' in raw_reply:
        try:
            decoder = json.JSONDecoder()
            idx = 0
            cmds = []
            while idx < len(raw_reply):
                idx = raw_reply.find('{', idx)
                if idx == -1:
                    break
                try:
                    obj, end_idx = decoder.raw_decode(raw_reply, idx)
                    if isinstance(obj, dict) and "tool" in obj:
                        cmds.append(obj)
                    idx = end_idx
                except Exception:
                    idx += 1
            if cmds:
                results = []
                for c in cmds:
                    if isinstance(c, dict) and "tool" in c:
                        results.append(await run_single_tool(c))
                if results:
                    combined_out = " | ".join(results)
                    final_reply = await call_llm([
                        {"role": "user", "content": f"User said: '{user_text}'. System executed tools and got: '{combined_out}'. Reply concisely as JARVIS in the user's language (do NOT output JSON)."}
                    ])
                    await save_chat("assistant", final_reply)
                    return final_reply
        except Exception:
            pass

    await save_chat("assistant", raw_reply)
    return raw_reply
