import asyncio
import os
import subprocess
import edge_tts

AUDIO_OUT = os.path.expanduser("~/stark_omni_core/reply.mp3")

async def speak(text: str, lang_mode: str = "hinglish"):
    # Clean markdown symbols for natural speech
    clean_text = text.replace("*", "").replace("#", "").replace("`", "").strip()
    if not clean_text:
        return

    # Select neural voice (hi-IN-MadhurNeural sounds sharp & natural for Hindi/Hinglish)
    voice = "hi-IN-MadhurNeural" if lang_mode in ("hindi", "hinglish") else "en-GB-RyanNeural"
    try:
        communicate = edge_tts.Communicate(clean_text, voice, rate="+8%")
        await communicate.save(AUDIO_OUT)
        subprocess.Popen(["termux-media-player", "play", AUDIO_OUT], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    except Exception:
        # Offline fallback via Termux native TTS
        subprocess.Popen(["termux-tts-speak", clean_text], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

def stop_speaking():
    subprocess.Popen(["termux-media-player", "stop"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
