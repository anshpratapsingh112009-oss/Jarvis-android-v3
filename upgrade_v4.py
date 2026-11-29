import os

action_code = '''import subprocess
import os
import json
import sqlite3

def run_cmd(cmd: list) -> str:
    try:
        res = subprocess.run(cmd, capture_output=True, text=True, timeout=8)
        return res.stdout.strip() or res.stderr.strip() or "Done"
    except Exception as e:
        return f"Command error: {str(e)}"

def execute_device_action(action: str, param: str = "") -> str:
    act = action.lower().strip()
    if act == "torch_on":
        return run_cmd(["termux-torch", "on"]) or "Flashlight ON, Sir."
    elif act == "torch_off":
        return run_cmd(["termux-torch", "off"]) or "Flashlight OFF, Sir."
    elif act == "battery_status":
        raw = run_cmd(["termux-battery-status"])
        try:
            d = json.loads(raw)
            return f"Battery {d.get('percentage')}% ({d.get('status')}), Temp {d.get('temperature')}°C"
        except Exception:
            return raw
    elif act == "wifi_info":
        return run_cmd(["termux-wifi-connectioninfo"])
    elif act == "clipboard_get":
        return f"Clipboard: {run_cmd(['termux-clipboard-get'])}"
    elif act == "vibrate":
        run_cmd(["termux-vibrate", "-d", "300"])
        return "Haptic pulse sent."
    elif act == "gps_location":
        return run_cmd(["termux-location", "-p", "network"])
    elif act == "read_sms":
        return run_cmd(["termux-sms-list", "-l", "5"])
    elif act == "call_logs":
        return run_cmd(["termux-call-log", "-l", "5"])
    elif act == "open_url" and param:
        run_cmd(["termux-open-url", param])
        return f"Opened URL: {param}"
    elif act == "notify":
        run_cmd(["termux-notification", "--title", "J.A.R.V.I.S.", "--content", param or "Alert"])
        return "Notification sent."
    elif act == "export_data":
        db_path = os.path.expanduser("~/stark_omni_core/stark_vault.db")
        out_path = os.path.expanduser("~/stark_omni_core/stark_backup.json")
        if os.path.exists(db_path):
            conn = sqlite3.connect(db_path)
            cur = conn.cursor()
            tables = [r[0] for r in cur.execute("SELECT name FROM sqlite_master WHERE type='table'").fetchall()]
            dump = {t: cur.execute(f"SELECT * FROM {t}").fetchall() for t in tables}
            with open(out_path, "w") as f:
                json.dump(dump, f, indent=2)
            return f"Backup exported to {out_path}"
        return "No database records yet."
    return f"HUD_FORWARD:{action}:{param}"

def self_evolve_tool(tool_name: str, python_code: str) -> str:
    os.makedirs(os.path.expanduser("~/stark_omni_core/evolved_tools"), exist_ok=True)
    safe_name = "".join(c for c in tool_name if c.isalnum() or c == "_")
    file_path = os.path.expanduser(f"~/stark_omni_core/evolved_tools/{safe_name}.py")
    with open(file_path, "w") as f:
        f.write(python_code)
    return run_cmd(["python", file_path])
'''

with open(os.path.expanduser("~/stark_omni_core/action_executor.py"), "w") as f:
    f.write(action_code)

brain_path = os.path.expanduser("~/stark_omni_core/jarvis_brain.py")
if os.path.exists(brain_path):
    with open(brain_path, "r") as f:
        b = f.read()
    # Prioritize ultra-fast 8B model first for sub-second reply
    b = b.replace('"llama-3.3-70b-versatile"', '"llama-3.1-8b-instant"')
    b = b.replace('max_tokens=1024', 'max_tokens=320')
    with open(brain_path, "w") as f:
        f.write(b)

print("✅ Termux Omni-Core V4.0 Turbo Upgraded!")
