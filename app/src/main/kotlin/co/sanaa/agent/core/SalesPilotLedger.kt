package co.sanaa.agent.core

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import co.sanaa.agent.core.work.WorkItem
import org.json.JSONObject
import java.time.*
import java.io.File

/** Local-only event ledger: no names, messages, phone numbers, prompts or raw errors. */
class SalesPilotLedger(private val context: Context) : SQLiteOpenHelper(context,"amara_sales_pilot.db",null,1), java.io.Closeable {
    override fun onCreate(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE events (id TEXT PRIMARY KEY, at INTEGER NOT NULL, scope TEXT NOT NULL, work TEXT NOT NULL, event TEXT NOT NULL, outcome TEXT NOT NULL, fields TEXT NOT NULL)")
        db.execSQL("CREATE INDEX scope_work_events ON events(scope,event,work,at)")
        db.execSQL("CREATE INDEX event_time ON events(at)")
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int)=Unit
    private fun id(value:String):String {
        val prefs=context.getSharedPreferences("sales_pilot_identity",Context.MODE_PRIVATE)
        val salt=synchronized(lock) { prefs.getString("salt",null) ?: java.util.UUID.randomUUID().toString().also {
            check(prefs.edit().putString("salt",it).commit()) } }
        return ContentHashing.hash("$salt:$value")
    }
    fun record(key:String,scope:String,event:String,outcome:String,durationMs:Long=0,ageMs:Long=0,attempt:Int=0,now:Long=System.currentTimeMillis(),kind:String="",reasonCode:String="") {
        require(event in setOf("work","reply","engagement","context","manager","delivery","inbound","admission"))
        require(Regex("[A-Za-z0-9_]{1,80}").matches(outcome))
        require(kind.isEmpty() || Regex("[A-Z_]{1,80}").matches(kind))
        require(reasonCode.isEmpty() || Regex("[A-Z_]{1,80}").matches(reasonCode))
        val row=JSONObject().put("schema_version",2).put("build",co.sanaa.agent.BuildConfig.VERSION_CODE)
            .put("at",now).put("event",event).put("outcome",outcome).put("work_id",id("$scope:$key"))
            .put("scope_id",id(scope)).put("kind",kind).put("reason_code",reasonCode).put("attempt",attempt.coerceIn(0,10000))
            .put("duration_ms",durationMs.coerceAtLeast(0)).put("inbound_age_ms",ageMs.coerceAtLeast(0))
        val identity=java.util.UUID.randomUUID().toString()
        row.put("event_id",identity)
        synchronized(lock) {
            // Suppress a repeated observation, not a return to an earlier state.
            val previous=readableDatabase.rawQuery(
                "SELECT outcome,fields FROM events WHERE scope=? AND work=? AND event=? ORDER BY rowid DESC LIMIT 1",
                arrayOf(id(scope),id("$scope:$key"),event)).use { c ->
                if(c.moveToFirst()) JSONObject(c.getString(1)) else null }
            if(previous?.optString("outcome")==outcome && previous.optInt("attempt")==attempt.coerceIn(0,10000) &&
                previous.optString("kind")==kind && previous.optString("reason_code")==reasonCode)return
            val values=android.content.ContentValues().apply { put("id",identity);put("at",now);put("scope",id(scope));put("work",id("$scope:$key"));put("event",event);put("outcome",outcome);put("fields",row.toString()) }
            if(writableDatabase.insertWithOnConflict("events",null,values,SQLiteDatabase.CONFLICT_IGNORE)==-1L)return
            writableDatabase.delete("events","at < ?",arrayOf((now-14*86_400_000L).toString()))
            writableDatabase.execSQL("DELETE FROM events WHERE id IN (SELECT id FROM events ORDER BY at DESC LIMIT -1 OFFSET 100000)")
            val file=File(context.filesDir,"sales-pilot-${Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()}.jsonl")
            // Explicit cap prevents a busy pilot filling the phone. DB remains the report source.
            if(file.length()<4*1024*1024)file.appendText(row.toString()+"\n")
            context.filesDir.listFiles().orEmpty().filter { it.name.matches(Regex("sales-pilot-\\d{4}-\\d{2}-\\d{2}\\.jsonl")) && it.lastModified()<now-14*86_400_000L }.forEach { it.delete() }
        }
    }
    fun firstObservedAt(scope:String):Long? = readableDatabase.rawQuery("SELECT MIN(at) FROM events WHERE scope=?",arrayOf(id(scope))).use {
        if(it.moveToFirst() && !it.isNull(0))it.getLong(0) else null }
    fun counts(scope:String,since:Long,until:Long):Map<String,Int> = readableDatabase.rawQuery(
        """SELECT e.event || ':' || e.outcome,COUNT(*) FROM events e WHERE e.scope=? AND e.at>=? AND e.at<?
          AND (e.event NOT IN ('reply','delivery') OR NOT EXISTS (
            SELECT 1 FROM events newer WHERE newer.scope=e.scope AND newer.event=e.event AND newer.work=e.work
              AND (newer.at>e.at OR (newer.at=e.at AND newer.rowid>e.rowid))
              AND newer.at<?)) GROUP BY e.event,e.outcome""",
        arrayOf(id(scope),since.toString(),until.toString(),until.toString())).use { c -> buildMap { while(c.moveToNext())put(c.getString(0),c.getInt(1)) } }
    companion object { private val lock=Any() }
}
