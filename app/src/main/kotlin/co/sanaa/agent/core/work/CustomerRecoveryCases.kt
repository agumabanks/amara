package co.sanaa.agent.core.work

import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.SideEffectState
import org.json.JSONObject

/** A failed attempt is history; the unanswered customer request remains a case.
 * No sending, invented resolution, cross-shop merging or guessed identity. */
class CustomerRecoveryCases(private val queue: WorkQueue) {
    private fun database() = queue.writableDatabase.also { db ->
        db.execSQL("""CREATE TABLE IF NOT EXISTS customer_recovery_cases (
            case_key TEXT PRIMARY KEY, shop_scope TEXT NOT NULL, conversation_identity TEXT NOT NULL,
            latest_work_key TEXT NOT NULL, latest_payload TEXT NOT NULL, reason TEXT NOT NULL,
            first_at INTEGER NOT NULL, last_at INTEGER NOT NULL, attempt_count INTEGER NOT NULL,
            uncertain_count INTEGER NOT NULL, status TEXT NOT NULL DEFAULT 'CONTEXT_REQUIRED',
            resolved_at INTEGER NOT NULL DEFAULT 0)""")
    }

    fun archive(cutoff: Long, now: Long, effects: List<co.sanaa.agent.core.SideEffectTransaction>): Int = synchronized(queue) {
        val db=database()
        var archived=0
        db.beginTransaction()
        try {
            val rows=db.rawQuery("SELECT dedupe_key,payload,created_at FROM work_items WHERE kind='WA_REPLY_INBOUND' AND status='NEEDS_REVIEW' AND created_at<? ORDER BY created_at LIMIT 1000",arrayOf(cutoff.toString())).use { c -> buildList {
                while(c.moveToNext()) add(Triple(c.getString(0),JSONObject(c.getString(1)),c.getLong(2)))
            } }
            for((workKey,payload,createdAt) in rows) {
                if(!payload.optBoolean("inbound") || payload.optBoolean("manager_report") || payload.optBoolean("manager_command_candidate")) continue
                val scope=payload.optString("shop_scope")
                val identity=payload.optString("conversation_identity").ifBlank { payload.optString("contact_id") }
                val related=effects.filter { it.idempotencyKey==workKey || it.idempotencyKey=="$scope:$workKey" }
                if(related.any { it.state in setOf(SideEffectState.CLAIMED,SideEffectState.ACTING,SideEffectState.VERIFICATION_PENDING) }) continue
                val caseKey=ContentHashing.hash("$scope|${identity.takeIf { scope.isNotBlank() }?.ifBlank { workKey } ?: workKey}")
                val uncertain=related.any { it.state==SideEffectState.UNCERTAIN } ||
                    payload.optString("review_reason").contains("uncertain",true)
                val old=db.rawQuery("SELECT first_at,last_at,attempt_count,uncertain_count FROM customer_recovery_cases WHERE case_key=?",arrayOf(caseKey)).use {
                    if(it.moveToFirst()) longArrayOf(it.getLong(0),it.getLong(1),it.getLong(2),it.getLong(3)) else null
                }
                if(old==null) db.execSQL("INSERT INTO customer_recovery_cases(case_key,shop_scope,conversation_identity,latest_work_key,latest_payload,reason,first_at,last_at,attempt_count,uncertain_count) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    arrayOf(caseKey,scope,identity,workKey,payload.toString(),payload.optString("review_reason"),createdAt,createdAt,1,if(uncertain)1 else 0))
                else {
                    db.execSQL("UPDATE customer_recovery_cases SET first_at=?,attempt_count=attempt_count+1,uncertain_count=uncertain_count+?,status='CONTEXT_REQUIRED',resolved_at=0 WHERE case_key=?",
                        arrayOf(minOf(old[0],createdAt),if(uncertain)1 else 0,caseKey))
                    if(createdAt>=old[1]) db.execSQL("UPDATE customer_recovery_cases SET latest_work_key=?,latest_payload=?,reason=?,last_at=? WHERE case_key=?",
                        arrayOf(workKey,payload.toString(),payload.optString("review_reason"),createdAt,caseKey))
                }
                payload.put("maintenance_disposition","request_preserved_in_recovery_case").put("recovery_case",caseKey)
                    .put("maintenance_archived_at",now).put("delivery_verified_by_maintenance",false)
                db.execSQL("UPDATE work_items SET status='OWNER_CLOSED',payload=?,in_flight_until=NULL WHERE dedupe_key=? AND status='NEEDS_REVIEW'",arrayOf(payload.toString(),workKey))
                archived++
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return archived
    }

    /** Owner closes historical unresolved cases without claiming an answer or delivery. */
    fun retireOwnerBefore(cutoff: Long, now: Long): Int = synchronized(queue) {
        database().compileStatement("UPDATE customer_recovery_cases SET status='OWNER_ARCHIVED',resolved_at=? WHERE status='CONTEXT_REQUIRED' AND last_at<?").use {
            it.bindLong(1,now); it.bindLong(2,cutoff); it.executeUpdateDelete()
        }
    }

    /** Only a later successful read/reply in the same scoped conversation settles a case. */
    fun observedFreshContext(payload: JSONObject, now: Long, verifiedWorkKey: String = "") = synchronized(queue) {
        val scope=payload.optString("shop_scope");val identity=payload.optString("conversation_identity")
        if(scope.isBlank() || identity.isBlank()) return@synchronized
        database().execSQL("UPDATE customer_recovery_cases SET status='FRESH_CONTEXT_HANDLED',resolved_at=? WHERE shop_scope=? AND conversation_identity=? AND (last_at<? OR (latest_work_key=? AND ?!='')) AND uncertain_count=0",
            arrayOf(now,scope,identity,payload.optLong("inbound_message_at",0L),verifiedWorkKey,verifiedWorkKey))
    }

    fun unassignedCount(): Int = synchronized(queue) {
        database().rawQuery("SELECT COUNT(*) FROM customer_recovery_cases WHERE shop_scope='' AND status='CONTEXT_REQUIRED'",null)
            .use { it.moveToFirst();it.getInt(0) }
    }

    fun snapshot(scope: String? = null): List<Map<String,Any>> = synchronized(queue) {
        database().rawQuery("SELECT case_key,shop_scope,latest_payload,reason,first_at,last_at,attempt_count,uncertain_count,status FROM customer_recovery_cases WHERE status='CONTEXT_REQUIRED' ORDER BY last_at DESC LIMIT 1000",null).use { c -> buildList {
            while(c.moveToNext()) {
                if(scope!=null && c.getString(1)!=scope) continue
                val payload=JSONObject(c.getString(2))
                add(mapOf("id" to c.getString(0),"shopScope" to c.getString(1),"customer" to payload.optString("sender").take(100),
                    "request" to payload.optString("message").take(500),"reason" to c.getString(3),"firstAt" to c.getLong(4),
                    "lastAt" to c.getLong(5),"attempts" to c.getInt(6),"uncertain" to (c.getInt(7)>0),"status" to c.getString(8)))
            }
        } }
    }
}
