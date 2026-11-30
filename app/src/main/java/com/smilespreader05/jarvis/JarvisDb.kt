package com.smilespreader05.jarvis

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DynamicSkill(val name: String, val trigger: String, val actionType: String, val payload: String)

class JarvisDb(context: Context) : SQLiteOpenHelper(context, "jarvis_omni_v6.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE chronicle(id INTEGER PRIMARY KEY AUTOINCREMENT, fact TEXT UNIQUE, ts TEXT)")
        db.execSQL("CREATE TABLE ledger(id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT, mode TEXT, amount REAL, note TEXT, ts TEXT)")
        db.execSQL("CREATE TABLE udhaar(id INTEGER PRIMARY KEY AUTOINCREMENT, customer TEXT, amount REAL, note TEXT, ts TEXT)")
        db.execSQL("CREATE TABLE skills(name TEXT PRIMARY KEY, trigger TEXT, action_type TEXT, payload TEXT)")
        db.execSQL("CREATE TABLE chat_logs(id INTEGER PRIMARY KEY AUTOINCREMENT, user_msg TEXT, bot_msg TEXT, ts TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldV: Int, newV: Int) {}

    private fun now(): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())

    fun saveChatTurn(u: String, b: String) {
        writableDatabase.insert("chat_logs", null, ContentValues().apply {
            put("user_msg", u); put("bot_msg", b); put("ts", now())
        })
    }

    fun getRecentChat(limit: Int = 25): List<Pair<String, String>> {
        val list = mutableListOf<Pair<String, String>>()
        readableDatabase.rawQuery("SELECT user_msg, bot_msg FROM chat_logs ORDER BY id DESC LIMIT $limit", null).use { c ->
            while (c.moveToNext()) list.add(Pair(c.getString(0), c.getString(1)))
        }
        return list.reversed()
    }

    fun searchPastMemory(query: String): List<String> {
        val words = query.lowercase().split(Regex("\\W+")).filter { it.length > 3 }.take(4)
        if (words.isEmpty()) return emptyList()
        val hits = mutableListOf<String>()
        for (w in words) {
            readableDatabase.rawQuery(
                "SELECT user_msg, bot_msg, ts FROM chat_logs WHERE LOWER(user_msg) LIKE ? OR LOWER(bot_msg) LIKE ? ORDER BY id DESC LIMIT 3",
                arrayOf("%$w%", "%$w%")
            ).use { c ->
                while (c.moveToNext()) {
                    hits.add("[${c.getString(2)}] Boss: ${c.getString(0)} -> JARVIS: ${c.getString(1).take(120)}")
                }
            }
        }
        return hits.distinct().take(6)
    }

    fun saveFact(fact: String) {
        writableDatabase.insertWithOnConflict("chronicle", null, ContentValues().apply {
            put("fact", fact.trim()); put("ts", now())
        }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun getAllFacts(): List<String> {
        val out = mutableListOf<String>()
        readableDatabase.rawQuery("SELECT fact FROM chronicle ORDER BY id DESC LIMIT 100", null).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    fun addLedger(type: String, mode: String, amount: Double, note: String): String {
        writableDatabase.insert("ledger", null, ContentValues().apply {
            put("type", type.uppercase()); put("mode", mode.uppercase())
            put("amount", amount); put("note", note); put("ts", now())
        })
        return "Recorded: $type ₹$amount ($mode) - $note"
    }

    fun addUdhaar(customer: String, delta: Double, note: String): String {
        val cleanName = customer.trim()
        writableDatabase.insert("udhaar", null, ContentValues().apply {
            put("customer", cleanName); put("amount", delta); put("note", note); put("ts", now())
        })
        var bal = 0.0
        readableDatabase.rawQuery("SELECT SUM(amount) FROM udhaar WHERE LOWER(customer) = ?", arrayOf(cleanName.lowercase())).use { c ->
            if (c.moveToFirst()) bal = c.getDouble(0)
        }
        return "Khata updated for $cleanName: ${if (delta >= 0) "+₹$delta" else "-₹${-delta}"} ($note). Net Udhaar: ₹$bal"
    }

    fun getLedgerSummary(): String {
        var inCash = 0.0; var inUpi = 0.0; var outTotal = 0.0; var udhaarTotal = 0.0
        readableDatabase.rawQuery("SELECT type, mode, SUM(amount) FROM ledger GROUP BY type, mode", null).use { c ->
            while (c.moveToNext()) {
                val t = c.getString(0); val m = c.getString(1); val s = c.getDouble(2)
                if (t == "IN" && m == "CASH") inCash += s
                else if (t == "IN" && m == "UPI") inUpi += s
                else if (t == "OUT") outTotal += s
            }
        }
        readableDatabase.rawQuery("SELECT SUM(amount) FROM udhaar", null).use { c ->
            if (c.moveToFirst()) udhaarTotal = c.getDouble(0)
        }
        return "Cash In: ₹$inCash | UPI In: ₹$inUpi | Expense: ₹$outTotal | Net Balance: ₹${inCash + inUpi - outTotal} | Total Market Udhaar: ₹$udhaarTotal"
    }

    fun upsertSkill(skill: DynamicSkill) {
        writableDatabase.insertWithOnConflict("skills", null, ContentValues().apply {
            put("name", skill.name); put("trigger", skill.trigger.lowercase())
            put("action_type", skill.actionType); put("payload", skill.payload)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun matchSkill(input: String): DynamicSkill? {
        val q = input.lowercase()
        readableDatabase.rawQuery("SELECT name, trigger, action_type, payload FROM skills", null).use { c ->
            while (c.moveToNext()) {
                val trig = c.getString(1)
                if (trig.isNotBlank() && q.contains(trig)) {
                    return DynamicSkill(c.getString(0), trig, c.getString(2), c.getString(3))
                }
            }
        }
        return null
    }

    fun exportBackup(ctx: Context? = null): String {
        return try {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            val csv = File(dir, "JARVIS_Shop_Ledger.csv")
            val sb = StringBuilder("ID,Type,Mode,Amount,Note,Timestamp\n")
            readableDatabase.rawQuery("SELECT id, type, mode, amount, note, ts FROM ledger ORDER BY id DESC", null).use { c ->
                while (c.moveToNext()) {
                    sb.append("${c.getInt(0)},${c.getString(1)},${c.getString(2)},${c.getDouble(3)},\"${c.getString(4)}\",${c.getString(5)}\n")
                }
            }
            csv.writeText(sb.toString())
            val jsonFile = File(dir, "JARVIS_Full_Memory_Backup.json")
            val root = JSONObject().put("facts", JSONArray(getAllFacts())).put("summary", getLedgerSummary())
            jsonFile.writeText(root.toString(2))
            "Backup exported to Downloads/JARVIS_Shop_Ledger.csv & JARVIS_Full_Memory_Backup.json"
        } catch (e: Exception) {
            "Backup failed: ${e.message}"
        }
    }

    fun getAllSkills(): List<DynamicSkill> {
        val list = mutableListOf<DynamicSkill>()
        readableDatabase.rawQuery("SELECT name, trigger, action_type, payload FROM skills", null).use { c ->
            while (c.moveToNext()) {
                list.add(DynamicSkill(c.getString(0), c.getString(1), c.getString(2), c.getString(3)))
            }
        }
        return list
    }

    fun getSkills(): List<DynamicSkill> = getAllSkills()

    fun updateUdhaar(customer: String, delta: Double): String {
        writableDatabase.execSQL("CREATE TABLE IF NOT EXISTS udhaar_khata (customer TEXT PRIMARY KEY, balance REAL)")
        var cur = 0.0
        readableDatabase.rawQuery("SELECT balance FROM udhaar_khata WHERE customer=?", arrayOf(customer.trim())).use { c ->
            if (c.moveToFirst()) cur = c.getDouble(0)
        }
        val next = cur + delta
        writableDatabase.execSQL("INSERT OR REPLACE INTO udhaar_khata (customer, balance) VALUES (?, ?)", arrayOf(customer.trim(), next))
        return "Udhaar updated for ${customer.trim()}: ₹$next"
    }

}
