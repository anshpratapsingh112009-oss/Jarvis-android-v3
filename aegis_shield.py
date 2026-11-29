import re
import base64
import httpx
from vault_config import load_vault

SUSPICIOUS_TLDS = (".apk", ".exe", ".bat", ".scr", ".zip", ".xyz", ".top", ".click", ".tk")
PHISHING_KEYWORDS = ("kyc-update", "free-recharge", "bank-verify", "lottery", "apk-download", "login-secure")

async def scan_url(url: str) -> dict:
    url = url.strip()
    risk_score = 0
    reasons = []

    # Layer 1: Instant Heuristic Check
    if url.startswith("http://"):
        risk_score += 30
        reasons.append("Unencrypted HTTP connection")
    if any(url.lower().endswith(ext) or ext in url.lower() for ext in SUSPICIOUS_TLDS):
        risk_score += 40
        reasons.append("High-risk executable/APK or suspicious domain TLD")
    if any(kw in url.lower() for kw in PHISHING_KEYWORDS):
        risk_score += 50
        reasons.append("Phishing keyword pattern detected")
    if re.search(r"http[s]?://\d+\.\d+\.\d+\.\d+", url):
        risk_score += 45
        reasons.append("Raw IP address URL instead of verified domain")

    # Layer 2: VirusTotal v3 Deep Scan (70+ Antivirus Engines)
    vt_key = load_vault().get("VIRUSTOTAL_API_KEY", "")
    vt_summary = "VirusTotal API key not set (Heuristic scan active)"
    if vt_key:
        url_id = base64.urlsafe_b64encode(url.encode()).decode().strip("=")
        headers = {"x-apikey": vt_key}
        try:
            async with httpx.AsyncClient(timeout=10.0) as client:
                resp = await client.get(f"https://www.virustotal.com/api/v3/urls/{url_id}", headers=headers)
                if resp.status_code == 200:
                    stats = resp.json()["data"]["attributes"]["last_analysis_stats"]
                    malicious = stats.get("malicious", 0)
                    suspicious = stats.get("suspicious", 0)
                    vt_summary = f"Malicious: {malicious}, Suspicious: {suspicious}"
                    if malicious > 0 or suspicious > 1:
                        risk_score += 80
                        reasons.append(f"Flagged by {malicious} security engines on VirusTotal")
                else:
                    await client.post("https://www.virustotal.com/api/v3/urls", headers=headers, data={"url": url})
                    vt_summary = "Submitted to VirusTotal sandbox for fresh analysis"
        except Exception as e:
            vt_summary = f"VT lookup skipped: {str(e)}"

    status = "DANGER / BLOCK" if risk_score >= 50 else ("CAUTION" if risk_score >= 25 else "SAFE")
    return {
        "url": url,
        "status": status,
        "risk_score": min(risk_score, 100),
        "reasons": reasons or ["No immediate threat signatures found"],
        "virustotal": vt_summary
    }
