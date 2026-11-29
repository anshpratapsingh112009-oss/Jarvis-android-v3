with open("jarvis_brain.py", "r") as f:
    code = f.read()

old_block = '''    if '"tool"' in raw_reply:
        try:
            json_blocks = re.findall(r'\\[[\\s\\S]*\\]|\\{[\\s\\S]*\\}', raw_reply)
            if json_blocks:
                parsed = json.loads(json_blocks[0])
                cmds = parsed if isinstance(parsed, list) else [parsed]'''

new_block = '''    if '"tool"' in raw_reply:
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
            if cmds:'''

if old_block in code:
    code = code.replace(old_block, new_block)
    with open("jarvis_brain.py", "w") as f:
        f.write(code)
    print("✅ Multi-JSON Object Parser Upgraded!")
else:
    print("⚠️ Block not found, checking syntax...")
