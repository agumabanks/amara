package co.sanaa.agent.core.work

import co.sanaa.agent.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Local metadata only. Reading this report cannot navigate, send, or change work. */
object WhatsAppReplyCaseAudit {
    fun contactHash(label:String):String = ContentHashing.hash(label.trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," "))
    fun reasonCode(reason:String):String = when {
        reason.contains("RATE_LIMITED") || reason.contains("cooling down",true) -> "PROVIDER_COOLDOWN"
        reason.contains("credential",true) -> "REPLY_CREDENTIAL_UNAVAILABLE"
        reason.contains("route is unavailable",true) || reason.contains("route is unavailable or expired",true) -> "ORIGIN_ROUTE_UNAVAILABLE"
        reason.contains("exact conversation and incoming",true) -> "ORIGINAL_MESSAGE_NOT_VISIBLE"
        reason.contains("thread changed",true) || reason.contains("conversation changed",true) || reason.contains("stale draft",true) -> "CONTEXT_CHANGED"
        reason.contains("permission",true) || reason.contains("revoked",true) -> "CONTACT_PERMISSION"
        reason.contains("TIMEOUT") || reason.contains("time budget",true) -> "PREPARATION_TIMEOUT"
        reason.contains("protected",true) || reason.contains("INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW") -> "OWNER_CONTEXT_REVIEW"
        reason.isBlank() -> "NO_FAILURE_RECORDED"
        else -> "OTHER_REVIEW_REQUIRED"
    }
    fun read(queue:WorkQueue,intake:WhatsAppIntakeStore,findEffect:(String)->SideEffectTransaction?,
        now:Long=System.currentTimeMillis(),contactHashFilter:String?=null):JSONObject {
        require(contactHashFilter==null || contactHashFilter.matches(Regex("[a-f0-9]{64}")))
        fun matches(name:String,conversation:String)=contactHashFilter==null ||
            contactHash(name)==contactHashFilter || contactHash(conversation.ifBlank {name})==contactHashFilter
        val rows=JSONArray();val seen=mutableSetOf<String>()
        queue.readableDatabase.rawQuery("""SELECT dedupe_key,payload,status,created_at,not_before,attempt
            FROM work_items WHERE kind='WA_REPLY_INBOUND' AND created_at>=? ORDER BY created_at DESC LIMIT 1000""",
            arrayOf((now-7*86_400_000L).coerceAtLeast(0).toString())).use {c ->
            while(c.moveToNext() && rows.length()<200) {
                val p=runCatching {JSONObject(c.getString(1))}.getOrNull() ?: continue
                if(!p.optBoolean("inbound") || p.optBoolean("is_group") || p.optBoolean("manager_report") || p.optBoolean("manager_command_candidate"))continue
                val name=p.optString("sender").ifBlank {p.optString("conversation")};if(name.isBlank())continue
                if(!matches(name,p.optString("conversation")))continue
                val key=c.getString(0);seen.add(key);val scope=p.optString("shop_scope")
                val effect=scope.takeIf(String::isNotBlank)?.let {findEffect("$it:$key")}
                    ?.takeIf {it.capability==CapabilityIds.REPLY_WHATSAPP}
                val state=intake.state(key).orEmpty()
                val outcome=when {
                    effect?.state==SideEffectState.VERIFIED || state=="DELIVERY_VERIFIED" -> "REPLY_VERIFIED"
                    state=="ANSWERED" -> "OWNER_OR_EXISTING_REPLY"
                    state=="NO_REPLY_NEEDED" -> "NO_REPLY_NEEDED"
                    effect?.state in setOf(SideEffectState.CLAIMED,SideEffectState.ACTING,SideEffectState.VERIFICATION_PENDING,SideEffectState.UNCERTAIN) -> "DELIVERY_UNRESOLVED"
                    c.getString(2)=="NEEDS_REVIEW" -> "NEEDS_REVIEW"
                    c.getString(2)=="COMPLETED" -> "COMPLETED_WITHOUT_REPLY_PROOF"
                    else -> "WAITING"
                }
                rows.put(JSONObject().put("key_hash",ContentHashing.hash(key)).put("contact_hash",contactHash(name))
                    .put("incoming_hash",p.optString("message").takeIf {contactHashFilter!=null && it.isNotBlank()}?.let(ContentHashing::hash))
                    .put("incoming_chars",p.optString("message").length.takeIf {contactHashFilter!=null})
                    .put("conversation_hash",contactHash(p.optString("conversation").ifBlank {name}))
                    .put("scope_hash",scope.takeIf(String::isNotBlank)?.let(ContentHashing::hash) ?: "")
                    .put("queue_state",c.getString(2)).put("intake_state",state).put("outcome",outcome)
                    .put("observed_at",p.optLong("inbound_observed_at")).put("message_at",p.optLong("inbound_message_at"))
                    .put("owner_eligible_at",p.optLong("owner_takeover_at")).put("not_before",c.getLong(4))
                    .put("provider_retry_not_before",p.optLong("provider_retry_not_before")).put("attempt",c.getInt(5))
                    .put("reason_code",reasonCode(p.optString("review_reason")))
                    .put("effect_state",effect?.state?.name ?: "NO_SCOPED_EFFECT"))
            }
        }
        // Policy/admission failures may never have reached the work queue.
        intake.readableDatabase.rawQuery("SELECT id,payload,state,first_seen,message_at,reason FROM intake WHERE first_seen>=? ORDER BY first_seen DESC LIMIT 1000",
            arrayOf((now-7*86_400_000L).coerceAtLeast(0).toString())).use {c ->
            var added=0
            while(c.moveToNext() && added<200) {
                if(c.getString(0) in seen)continue
                val p=runCatching {JSONObject(c.getString(1))}.getOrNull() ?: continue
                if(p.optBoolean("is_group") || p.optBoolean("is_missed_call") || p.optBoolean("manager_command_candidate"))continue
                val name=p.optString("sender").ifBlank {p.optString("conversation")};if(name.isBlank())continue
                if(!matches(name,p.optString("conversation")))continue
                rows.put(JSONObject().put("key_hash",ContentHashing.hash(c.getString(0))).put("contact_hash",contactHash(name))
                    .put("incoming_hash",p.optString("message").takeIf {contactHashFilter!=null && it.isNotBlank()}?.let(ContentHashing::hash))
                    .put("incoming_chars",p.optString("message").length.takeIf {contactHashFilter!=null})
                    .put("conversation_hash",contactHash(p.optString("conversation").ifBlank {name})).put("scope_hash","")
                    .put("queue_state","NOT_ADMITTED").put("intake_state",c.getString(2)).put("outcome",when(c.getString(2)) {
                        "DELIVERY_VERIFIED"->"REPLY_VERIFIED";"ANSWERED"->"OWNER_OR_EXISTING_REPLY";"NO_REPLY_NEEDED"->"NO_REPLY_NEEDED";else->"INTAKE_REVIEW"})
                    .put("observed_at",c.getLong(3)).put("message_at",c.getLong(4)).put("reason_code",reasonCode(c.getString(5)))
                    .put("effect_state","NOT_LOOKED_UP"))
                added++
            }
        }
        // Queue admission time and first notification time are different clocks.
        // Merge before bounding output so recent intake-only enquiries cannot be
        // hidden by the queue sample. This report never changes either store.
        val recent=(0 until rows.length()).map(rows::getJSONObject)
            .sortedByDescending {it.optLong("observed_at")}.take(200)
        return JSONObject().put("sampled_at",now).put("cases",JSONArray(recent)).put("window_days",7)
            .put("contact_filtered",contactHashFilter!=null).put("sample_limited",rows.length()>200)
            .put("limit",200).put("send_attempted",false).put("receipts_changed",false)
    }
}
