import os
import json

VAULT_FILE = os.path.expanduser("~/stark_omni_core/.stark_vault.json")

DEFAULT_KEYS = {
    "GEMINI_API_KEY": "",
    "GROQ_API_KEY": "",
    "VIRUSTOTAL_API_KEY": "",
    "GITHUB_TOKEN": "",
    "GITHUB_REPO": "",  # e.g., "username/stark-legacy-vault"
    "LAPTOP_MESH_URL": ""  # Optional: e.g., "ws://192.168.1.5:8080/ws"
}

def load_vault() -> dict:
    if not os.path.exists(VAULT_FILE):
        with open(VAULT_FILE, "w") as f:
            json.dump(DEFAULT_KEYS, f, indent=2)
        os.chmod(VAULT_FILE, 0o600)
    with open(VAULT_FILE, "r") as f:
        return json.load(f)

def save_key(key_name: str, value: str):
    data = load_vault()
    data[key_name] = value.strip()
    with open(VAULT_FILE, "w") as f:
        json.dump(data, f, indent=2)
    os.chmod(VAULT_FILE, 0o600)
