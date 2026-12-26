package co.sanaa.agent.core.work

import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.Redactor
import org.json.JSONObject

/** Durable reassessment, not a replay queue. Stored history never establishes
 * identity, delivery, completion or permission: read the exact live thread first. */
class UnfinishedWhatsAppRecovery(private val queue: WorkQueue) {
    data class Candidate(val key: String, val payload: JSONObject, val archived: Boolean, val uncertain: Boolean=false)
    init {
        CustomerRecoveryCases(queue).unassignedCount()
        queue.writableDatabase.execSQL("""CREATE TABLE IF NOT EXISTS whatsapp_unfinished_checks (
            work_key TEXT PRIMARY KEY, checked_at INTEGER NOT NULL, next_at INTEGER NOT NULL,
            responsibility TEXT NOT NULL, reason TEXT NOT NULL)""")
    }
    private fun candidate(key: String): Candidate? = queue.readableDatabase.rawQuery(
        "SELECT w.payload,w.status,r.status,r.uncertain_count FROM work_items w LEFT JOIN customer_recovery_cases r ON r.latest_work_key=w.dedupe_key WHERE w.dedupe_key=? AND w.kind='WA_REPLY_INBOUND'",
        arrayOf(key)).use { c ->
        if(!c.moveToFirst()) return@use null
        val p=JSONObject(c.getString(0)); val status=c.getString(1)
        if(!p.optBoolean("inbound") || p.optBoolean("is_group") || p.optBoolean("manager_report") ||
            p.optBoolean("manager_command_candidate") || p.optString("owner_disposition").isNotBlank()) return@use null
        val archived=status=="OWNER_CLOSED" && p.optString("maintenance_disposition")=="request_preserved_in_recovery_case" &&
            !c.isNull(2) && c.getString(2)=="CONTEXT_REQUIRED"
        if(status!="NEEDS_REVIEW" && !archived) null else Candidate(key,p,archived,!c.isNull(3) && c.getInt(3)>0)
    }
    /** Oldest unchecked first. Missing shop bindings only produce a handoff. */
    fun next(scope: String, now: Long=System.currentTimeMillis()): Candidate? = synchronized(queue) {
        if(scope.isBlank()) return@synchronized null
        queue.readableDatabase.rawQuery(
            "SELECT w.dedupe_key FROM work_items w LEFT JOIN whatsapp_unfinished_checks c ON c.work_key=w.dedupe_key " +
                "WHERE w.kind='WA_REPLY_INBOUND' AND w.status IN ('NEEDS_REVIEW','OWNER_CLOSED') AND (c.next_at IS NULL OR c.next_at<=?) " +
                "ORDER BY COALESCE(c.checked_at,0),w.created_at,w.dedupe_key",arrayOf(now.toString())).use { c ->
            var unassigned:Candidate?=null
            while(c.moveToNext()) {
                val row=candidate(c.getString(0)) ?: continue
                if(row.payload.optLong("provider_retry_not_before") > now || queue.historyOnly(row.payload,now)) continue
                if(row.payload.optString("shop_scope")==scope) return@use row
                if(row.payload.optString("shop_scope").isBlank() && unassigned==null) unassigned=row
            }
            unassigned
        }
    }
    fun needsShopBinding(key:String):Boolean = synchronized(queue) {
        candidate(key)?.payload?.optString("shop_scope")==""
    }
    fun current(key: String, scope: String): Candidate? = synchronized(queue) {
        candidate(key)?.takeIf { it.payload.optString("shop_scope")==scope && scope.isNotBlank() }
    }
    fun checked(key: String, responsibility: String, reason: String, now: Long=System.currentTimeMillis(),
        delay: Long=6*3_600_000L) = synchronized(queue) {
        val source=candidate(key)?.payload
        if(source!=null) {
            val attempts=queue.readableDatabase.rawQuery("SELECT attempt FROM work_items WHERE dedupe_key=?",arrayOf(key))
                .use { if(it.moveToFirst())it.getInt(0) else 0 }
            val updated=JSONObject(source.toString()).put("review_rounds",(queue.reviewRounds(source,attempts)+1).coerceAtMost(4))
            queue.writableDatabase.execSQL("UPDATE work_items SET payload=? WHERE dedupe_key=? AND payload=? AND status IN ('NEEDS_REVIEW','OWNER_CLOSED')",
                arrayOf(updated.toString(),key,source.toString()))
        }
        val scope=source?.optString("shop_scope").orEmpty()
        val identity=source?.optString("conversation_identity").orEmpty()
        // One native conversation read covers inspection scheduling for its
        // preserved enquiries. None is answered, resumed, or deleted by this.
        val siblings=if(scope.isBlank() || identity.isBlank()) emptyList() else
            queue.readableDatabase.rawQuery("SELECT dedupe_key,payload FROM work_items WHERE kind='WA_REPLY_INBOUND' AND status IN ('NEEDS_REVIEW','OWNER_CLOSED')",null).use {c ->buildList {
                while(c.moveToNext()) {
                    val p=runCatching {JSONObject(c.getString(1))}.getOrNull() ?: continue
                    if(p.optString("shop_scope")==scope && p.optString("conversation_identity")==identity &&
                        p.optBoolean("inbound") && !p.optBoolean("is_group") && !p.optBoolean("manager_report") &&
                        !p.optBoolean("manager_command_candidate") && p.optString("owner_disposition").isBlank()) add(c.getString(0))
                }
            }}
        for(sibling in siblings.filter {it!=key}) {
            val sharedReason="Inspection scheduled with another enquiry in the same conversation; original request remains unresolved"
            queue.writableDatabase.execSQL(
                "INSERT OR IGNORE INTO whatsapp_unfinished_checks(work_key,checked_at,next_at,responsibility,reason) VALUES(?,?,?,?,?)",
                arrayOf<Any>(sibling,now,now+delay,"CONVERSATION_CHECK_SHARED",sharedReason))
            queue.writableDatabase.execSQL(
                "UPDATE whatsapp_unfinished_checks SET checked_at=?,next_at=?,responsibility='CONVERSATION_CHECK_SHARED',reason=? WHERE work_key=? AND next_at<?",
                arrayOf<Any>(now,now+delay,sharedReason,sibling,now+delay))
        }
        queue.writableDatabase.execSQL("INSERT OR REPLACE INTO whatsapp_unfinished_checks(work_key,checked_at,next_at,responsibility,reason) VALUES(?,?,?,?,?)",
            arrayOf<Any>(key,now,now+delay,responsibility,Redactor.redact(reason).take(600)))
    }
    /** Same immutable work key; only allowlisted pre-dispatch failures with no effect.
     * Normal preparation still rechecks scope, consent, context and owner takeover. */
    fun resume(key: String, scope: String, eligibleAt: Long, hasEffect: (Candidate)->Boolean,
        now: Long=System.currentTimeMillis()): Boolean = synchronized(queue) {
        val c=current(key,scope) ?: return@synchronized false
        if (c.payload.optLong("provider_retry_not_before") > now || queue.historyOnly(c.payload,now)) return@synchronized false
        val attempt=queue.readableDatabase.rawQuery("SELECT attempt FROM work_items WHERE dedupe_key=?",arrayOf(key))
            .use { if(it.moveToFirst())it.getInt(0) else 0 }
        val spent=queue.reviewRounds(c.payload,attempt)
        if(spent>=4)return@synchronized false
        if(c.uncertain || !preparationFailure(c.payload.optString("review_reason")) ||
            c.payload.optInt("unfinished_recovery_count")>=2 || hasEffect(c)) return@synchronized false
        val pending=queue.readableDatabase.rawQuery("SELECT COUNT(*) FROM work_items WHERE domain='WHATSAPP' AND status IN ('PENDING','IN_FLIGHT')",null)
            .use { it.moveToFirst();it.getInt(0) }
        if(pending>=20) return@synchronized false
        val raw=c.payload.toString()
        val p=JSONObject(raw).put("rounds_before_resume",spent).put("unfinished_recovery_count",c.payload.optInt("unfinished_recovery_count")+1)
            .put("unfinished_recovery_at",now).put("previous_review_reason",c.payload.optString("review_reason"))
            .put("owner_takeover_at",eligibleAt)
        p.remove("review_reason")
        val changed=queue.writableDatabase.compileStatement("UPDATE work_items SET status='PENDING',payload=?,attempt=0,not_before=?,deadline=?,in_flight_until=NULL WHERE dedupe_key=? AND payload=? AND status=?").use {
            it.bindString(1,p.toString());it.bindLong(2,eligibleAt);it.bindLong(3,eligibleAt+600_000L)
            it.bindString(4,key);it.bindString(5,raw);it.bindString(6,if(c.archived) "OWNER_CLOSED" else "NEEDS_REVIEW")
            it.executeUpdateDelete()==1
        }
        if(changed) checked(key,"AMARA_PREPARATION","Exact live inquiry still pending; original work resumed without a new dispatch identity",now,15*60_000L)
        changed
    }
    companion object {
        /** Scheduling freshness is not a new incoming message or a changed history. */
        fun activePreparationWindow(payload:JSONObject,deadline:Long?,now:Long):Boolean {
            val at=payload.optLong("unfinished_recovery_at")
            return payload.optBoolean("inbound") && !payload.optBoolean("is_group") &&
                payload.optString("shop_scope").isNotBlank() && payload.optString("conversation_identity").isNotBlank() &&
                payload.optInt("unfinished_recovery_count") in 1..2 && at>0 && at<=now &&
                deadline!=null && deadline>=now && deadline-at in 1..3_600_000L &&
                preparationFailure(payload.optString("previous_review_reason"))
        }
        /** Sales stages such as CONFIRMED or DORMANT do not prove that a
         * receipt/support inquiry is answered. Explicit stops still win. */
        fun reopeningStopped(stage:String,recentIncoming:List<String>):Boolean =
            stage.uppercase() in setOf("DECLINED","OPTED_OUT","CLOSED") ||
                co.sanaa.agent.modules.LeadFollowUpPolicy.stopped("",recentIncoming)
        fun preparationFailure(reason: String): Boolean = WorkQueue.isDefinitelyPreDispatchWhatsAppReview(reason) ||
            reason in setOf(
                "WhatsApp conversation changed before send; reply held",
                "WhatsApp thread changed during reply preparation; stale draft held without sending",
                "Originating conversation changed during reply preparation") ||
            reason.matches(Regex("Reply model preparation failed: (RATE_LIMITED|TIMEOUT|TRANSPORT|CIRCUIT_OPEN|SERVER_RETRYABLE); no send attempted"))
        /** All original transaction states block preparation recovery, including verified.
         * Reporting proofs and elapsed time cannot release this guard. */
        fun hasOriginalEffect(memory: AmaraMemory, c: Candidate): Boolean {
            val scope=c.payload.optString("shop_scope")
            val target=co.sanaa.agent.modules.WhatsAppNotificationParser.cleanConversationTitle(c.payload.optString("sender"))
            if(c.uncertain || scope.isBlank() || target.isBlank()) return true
            val exact=listOf(c.key,scope+":"+c.key).flatMap { listOf(it,Redactor.redact(it)) }.distinct()
            val prefixes=listOf("human-reply:$target:$scope:"+c.key+":","human-reply:$target:"+c.key+":")
                .flatMap { listOf(it,Redactor.redact(it)) }.distinct()
            val conversationPrefixes=listOf("human-reply:$target:$scope:").flatMap { listOf(it,Redactor.redact(it)) }
            // Display names can change after an attempt. The original scoped
            // inquiry still owns that effect regardless of the current label.
            val scopedInquiryMarkers=listOf(":$scope:"+c.key+":")
                .flatMap { listOf(it,Redactor.redact(it)) }.distinct()
            return memory.readableDatabase.rawQuery("SELECT idempotency_key,state FROM side_effect_transactions WHERE capability=?",arrayOf(CapabilityIds.REPLY_WHATSAPP)).use { rows ->
                while(rows.moveToNext()) {
                    val k=rows.getString(0)
                    if(k in exact || prefixes.any(k::startsWith) ||
                        (k.startsWith("human-reply:") && scopedInquiryMarkers.any(k::contains)) ||
                        (rows.getString(1) in setOf("CLAIMED","ACTING","VERIFICATION_PENDING","UNCERTAIN") &&
                            conversationPrefixes.any(k::startsWith))) return@use true
                }
                false
            }
        }
    }
}
