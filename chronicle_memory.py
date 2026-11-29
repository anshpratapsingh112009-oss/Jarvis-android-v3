import aiosqlite
import os
from datetime import datetime

DB_PATH = os.path.expanduser("~/stark_omni_core/chronicle.db")

async def init_db():
    async with aiosqlite.connect(DB_PATH) as db:
        # 1. Episodic Conversation Log
        await db.execute("""
            CREATE TABLE IF NOT EXISTS conversations (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp TEXT,
                role TEXT,
                content TEXT,
                subroutine TEXT
            )
        """)
        # 2. Infinite Long-Term Facts (FTS5 Full-Text Search)
        await db.execute("""
            CREATE VIRTUAL TABLE IF NOT EXISTS memories_fts USING fts5(
                category, fact, timestamp
            )
        """)
        # 3. Business & Personal Ledger (Feature #25)
        await db.execute("""
            CREATE TABLE IF NOT EXISTS ledger (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp TEXT,
                entry_type TEXT,
                amount REAL,
                mode TEXT,
                note TEXT
            )
        """)
        await db.commit()

async def save_chat(role: str, content: str, subroutine: str = "JARVIS"):
    async with aiosqlite.connect(DB_PATH) as db:
        await db.execute(
            "INSERT INTO conversations (timestamp, role, content, subroutine) VALUES (?, ?, ?, ?)",
            (datetime.now().isoformat(), role, content, subroutine)
        )
        await db.commit()

async def save_memory(category: str, fact: str):
    async with aiosqlite.connect(DB_PATH) as db:
        await db.execute(
            "INSERT INTO memories_fts (category, fact, timestamp) VALUES (?, ?, ?)",
            (category, fact, datetime.now().strftime("%Y-%m-%d %H:%M"))
        )
        await db.commit()

async def recall_memories(query: str, limit: int = 5) -> str:
    clean_q = "".join(c if c.isalnum() or c.isspace() else " " for c in query).strip()
    if not clean_q:
        return ""
    tokens = " OR ".join(clean_q.split()[:6])
    async with aiosqlite.connect(DB_PATH) as db:
        try:
            cursor = await db.execute(
                "SELECT category, fact, timestamp FROM memories_fts WHERE memories_fts MATCH ? LIMIT ?",
                (tokens, limit)
            )
            rows = await cursor.fetchall()
            if not rows:
                return ""
            return "\n".join([f"[{r[2]}] ({r[0]}): {r[1]}" for r in rows])
        except Exception:
            return ""

async def add_ledger_entry(entry_type: str, amount: float, mode: str, note: str) -> str:
    async with aiosqlite.connect(DB_PATH) as db:
        await db.execute(
            "INSERT INTO ledger (timestamp, entry_type, amount, mode, note) VALUES (?, ?, ?, ?, ?)",
            (datetime.now().strftime("%Y-%m-%d %H:%M"), entry_type, amount, mode, note)
        )
        await db.commit()
    return f"Ledger updated: {entry_type.upper()} ₹{amount} ({mode}) - {note}"

async def get_ledger_summary() -> str:
    async with aiosqlite.connect(DB_PATH) as db:
        cursor = await db.execute("SELECT entry_type, SUM(amount) FROM ledger GROUP BY entry_type")
        rows = await cursor.fetchall()
        if not rows:
            return "Abhi ledger mein koi entry nahi hai."
        return " | ".join([f"{r[0].upper()}: ₹{r[1]}" for r in rows])
