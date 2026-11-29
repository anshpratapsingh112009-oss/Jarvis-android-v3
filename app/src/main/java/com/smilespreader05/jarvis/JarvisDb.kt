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
import java.util.*

data class DynamicSkill(val name: String, val trigger: String, val actionType: String, val payload: String)

class JarvisDb(context: Context) : SQLiteOpenHelper(context, "jarvis_omni_v5.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE chronicle(id INTEGER PRIMARY KEY AUTOINCREMENT, fact TEXT, ts TEXT)")
        db.execSQL("CREATE TABLE ledger(id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT, mode TEXT, amount REAL, note TEXT, ts TEXT)")
        db.execSQL("CREATE TABLE skills(name TEXT PRIMARY KEY, trigger TEXT, action_type TEXT, payload TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}

    private fun now(): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())

    fun saveFact(fact: String) {
        writableDatabase.insert("chronicle", null, ContentValues().apply {
            put("fact", fact); put("ts", now())
        })
    }

    fun getAllFacts(): List<String> {
        val list = mutableListOf<String>()
        readableDatabase.rawQuery("SELECT fact FROM chronicle ORDER BY id DESC LIMIT 30", null).use { c ->
            while (c.moveToNext()) list.add(c.getString(0))
        }
        return list
    }

    fun addLedger(kind: String, mode: String, amount: Double, note: String): String {
        writableDatabase.insert("ledger", null, ContentValues().apply {
            put("kind", kind); put("mode", mode); put("amount", amount); put("note", note); put("ts", now())
        })
        return getLedgerSummary()
    }

    fun getLedgerSummary(): String {
        var inc = 0.0; var exp = 0.0; var upi = 0.0; var cash = 0.0
        readableDatabase.rawQuery("SELECT kind, mode, amount FROM ledger", null).use { c ->
            while (c.moveToNext()) {
                val k = c.getString(0); val m = c.getString(1); val a = c.getDouble(2)
                if (k == "IN") { inc += a; if (m == "UPI") upi += a else cash += a }
                else { exp += a; if (m == "UPI") upi -= a else cash -= a }
            }
        }
        return "Balance: Rs.${"%.2f".format(inc - exp)} (Cash: Rs.${"%.2f".format(cash)}, UPI: Rs.${"%.2f".format(upi)})"
    }

    fun upsertSkill(s: DynamicSkill) {
        writableDatabase.insertWithOnConflict("skills", null, ContentValues().apply {
            put("name", s.name); put("trigger", s.trigger.lowercase())
            put("action_type", s.actionType); put("payload", s.payload)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getSkills(): List<DynamicSkill> {
        val list = mutableListOf<DynamicSkill>()
        readableDatabase.rawQuery("SELECT name, trigger, action_type, payload FROM skills", null).use { c ->
            while (c.moveToNext()) list.add(DynamicSkill(c.getString(0), c.getString(1), c.getString(2), c.getString(3)))
        }
        return list
    }

    fun exportBackup(context: Context): String {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val csvFile = File(dir, "jarvis_ledger_backup.csv")
        val sb = StringBuilder("ID,Kind,Mode,Amount,Note,Timestamp
")
        val jArr = JSONArray()
        readableDatabase.rawQuery("SELECT id, kind, mode, amount, note, ts FROM ledger", null).use { c ->
            while (c.moveToNext()) {
                sb.append("${c.getInt(0)},${c.getString(1)},${c.getString(2)},${c.getDouble(3)},"${c.getString(4)}",${c.getString(5)}
")
                jArr.put(JSONObject().apply {
                    put("kind", c.getString(1)); put("mode", c.getString(2))
                    put("amount", c.getDouble(3)); put("note", c.getString(4)); put("ts", c.getString(5))
                })
            }
        }
        csvFile.writeText(sb.toString())
        val jsonFile = File(dir, "jarvis_full_backup.json")
        jsonFile.writeText(JSONObject().apply {
            put("facts", JSONArray(getAllFacts()))
            put("ledger", jArr)
        }.toString(2))
        return "Exported CSV & JSON to: ${dir.absolutePath}"
    }
}
