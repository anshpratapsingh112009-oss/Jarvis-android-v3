import asyncio
import sys
from aiohttp import web
from vault_config import load_vault, save_key
from chronicle_memory import init_db
from jarvis_brain import process_user_input
from voice_engine import speak, stop_speaking

VOICE_ENABLED = True

async def handle_chat_api(request):
    data = await request.json()
    user_msg = data.get("message", "")
    reply = await process_user_input(user_msg)
    if VOICE_ENABLED:
        asyncio.create_task(speak(reply))
    return web.json_response({"reply": reply})

async def handle_ws(request):
    ws = web.WebSocketResponse()
    await ws.prepare(request)
    async for msg in ws:
        if msg.type == web.WSMsgType.TEXT:
            reply = await process_user_input(msg.data)
            if VOICE_ENABLED:
                asyncio.create_task(speak(reply))
            await ws.send_str(reply)
    return ws

async def terminal_console():
    global VOICE_ENABLED
    loop = asyncio.get_event_loop()
    print("\n" + "="*52)
    print("⚡ STARK OMNI-CORE (J.A.R.V.I.S.) ONLINE")
    print("• Commands: 'setkey GEMINI_API_KEY <your_key>'")
    print("• Voice Toggle: 'voice on' / 'voice off' / 'stop'")
    print("• Server Active: [http://127.0.0.1:8080](http://127.0.0.1:8080) (WS: /ws)")
    print("="*52 + "\n")

    while True:
        user_input = await loop.run_in_executor(None, lambda: input("Sir > "))
        text = user_input.strip()
        if not text:
            continue
        if text.lower() == "exit":
            print("Shutting down core...")
            sys.exit(0)
        elif text.lower() == "stop":
            stop_speaking()
            continue
        elif text.lower() == "voice on":
            VOICE_ENABLED = True
            print("🔊 Voice synthesis enabled.")
            continue
        elif text.lower() == "voice off":
            VOICE_ENABLED = False
            stop_speaking()
            print("🔇 Voice synthesis muted.")
            continue
        elif text.lower().startswith("setkey "):
            parts = text.split(" ", 2)
            if len(parts) == 3:
                save_key(parts[1].upper(), parts[2])
                print(f"🔐 {parts[1].upper()} saved securely in Stark Vault.")
            else:
                print("Usage: setkey GEMINI_API_KEY AIzaSy...")
            continue

        reply = await process_user_input(text)
        print(f"\nJ.A.R.V.I.S. > {reply}\n")
        if VOICE_ENABLED:
            asyncio.create_task(speak(reply))

async def main():
    await init_db()
    app = web.Application()
    app.router.add_post("/chat", handle_chat_api)
    app.router.add_get("/ws", handle_ws)

    runner = web.AppRunner(app)
    await runner.setup()
    site = web.TCPSite(runner, "127.0.0.1", 8080, reuse_address=True)
    await site.start()

    await terminal_console()

if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        print("\nCore standby.")
