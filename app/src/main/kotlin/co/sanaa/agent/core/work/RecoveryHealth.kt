package co.sanaa.agent.core.work

import android.content.Context
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID

/** Persist recurrence across restarts; alert once per six hours, never claim an attempted fix worked. */
class RecoveryHealth(context: Context) {
    private val prefs=context.getSharedPreferences("recovery_health",Context.MODE_PRIVATE)
    @Synchronized fun observe(result: WorkResult, now: Long = System.currentTimeMillis()): String? {
        val scope=result.item.kind.name+":"+result.item.payload.optString("group_target")+":"+
            result.item.payload.optString("posting_account")+":"+result.item.payload.optString("posting_shop")
        // Owner notifications use the same legacy WorkKind as customer replies.
        // Their success must not resolve a different chat's failed reply route.
        val replyScope=if(result.item.kind==WorkKind.WA_REPLY_INBOUND) {
            val inbound=result.item.payload.optBoolean("inbound",false)
            val identity=if(inbound) result.item.payload.optString("conversation_identity")
                else result.item.payload.optString("target")
            ":reply-v2:$inbound:$identity"
        } else ""
        val key=co.sanaa.agent.core.ContentHashing.hash(scope+replyScope)
        val row=JSONObject(prefs.getString(key,"{}")!!)
        val reason=result.failure?.summary?.take(350)
        if(reason==null) {
            if(result.status==WorkStatus.DONE || CommunityRecoveryEvidence.qualifies(result,row.optString("reason_code"))) {
                row.put("consecutive",0).put("last_success",now)
                if(row.has("issue_id")) row.put("status","resolved").put("last_seen",now)
                prefs.edit().putString(key,row.toString()).commit()
            }
            return null
        }
        val count=row.optInt("consecutive")+1
        if(!row.has("issue_id") || row.optString("status")=="resolved") row.put("issue_id",UUID.randomUUID().toString())
        row.put("kind",result.item.kind.name).put("status","open").put("last_seen",now)
            .put("reason_code", when {
                reason.contains("captcha",true) || reason.contains("warning",true) -> "PLATFORM_RESTRICTION"
                reason.contains("uncertain",true) -> "UNCERTAIN_DELIVERY"
                else -> result.failure!!.klass.name
            })
        row.put("consecutive",count).put("last_reason",reason).put("last_failure",now)
        val alert=count>=3 && (row.optLong("last_alert")==0L || now-row.optLong("last_alert")>=6*3_600_000L)
        if(alert) row.put("last_alert",now)
        prefs.edit().putString(key,row.toString()).commit()
        return if(alert) "${result.item.kind}: $count consecutive unsuccessful work results. $reason. Recovery has not yet been verified; review the affected module." else null
    }
    /** Only typed health facts cross the device boundary; no chat, handle, caption or raw error. */
    @Synchronized fun observeHealth(snapshot: Map<String,Any>, now: Long=System.currentTimeMillis()) {
        val blockers=(snapshot["blockers"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        val codes=buildSet {
            if(snapshot["accessibilityBound"]==false) add("CONTROL_UNAVAILABLE")
            if(snapshot["serviceRunning"]==false) add("SERVICE_UNAVAILABLE")
            if(snapshot["network"] in setOf("OFFLINE","LIMITED")) add("TRANSIENT_NETWORK")
            if(blockers.any { it.contains("paused",true) && it.contains("failures",true) }) add("POSTING_PAUSED")
            if(blockers.any { it.contains("loop has not",true) }) add("LOOP_STALLED")
            if(blockers.any { it.contains("screen budget",true) }) add("DAILY_BUDGET_EXHAUSTED")
        }
        for(code in setOf("CONTROL_UNAVAILABLE","SERVICE_UNAVAILABLE","TRANSIENT_NETWORK","POSTING_PAUSED","LOOP_STALLED","DAILY_BUDGET_EXHAUSTED")) {
            val key="health:$code";val row=JSONObject(prefs.getString(key,"{}")!!)
            if(code in codes) {
                if(!row.has("issue_id") || row.optString("status")=="resolved") row.put("issue_id",UUID.randomUUID().toString()).put("consecutive",0)
                row.put("kind","DEVICE_HEALTH").put("reason_code",code).put("status","open")
                    .put("consecutive",row.optInt("consecutive")+1).put("last_seen",now)
            } else if(row.has("issue_id") && row.optString("status")!="resolved") row.put("status","resolved").put("last_seen",now).put("consecutive",0)
            if(row.has("issue_id")) check(prefs.edit().putString(key,row.toString()).commit())
        }
    }
    @Synchronized fun operationalAlerts(now: Long=System.currentTimeMillis()): JSONArray {
        val rows=prefs.all.values.filterIsInstance<String>().mapNotNull { runCatching { JSONObject(it) }.getOrNull() }
            .filter { it.has("issue_id") && (it.optInt("consecutive")>=3 || it.optString("status")=="resolved") && now-it.optLong("last_seen")<=24*3_600_000L }
            .sortedWith(compareBy<JSONObject> { if(it.optString("status")=="open")0 else 1 }.thenByDescending { it.optLong("last_seen") }).take(12)
        return JSONArray(rows.map { JSONObject().put("issue_id",it.getString("issue_id")).put("kind",it.getString("kind"))
            .put("reason_code",it.getString("reason_code")).put("status",it.getString("status"))
            .put("count",it.optInt("consecutive").coerceIn(0,1000000)).put("last_seen",java.time.Instant.ofEpochMilli(it.getLong("last_seen")).toString()) })
    }
}

/** Shared by health reporting and Doctor; a no-action decision is not delivery. */
internal object CommunityRecoveryEvidence {
    fun qualifies(result: WorkResult, previousReason: String): Boolean {
        if(result.item.kind!=WorkKind.TIKTOK_COMMENT_REPLY || result.status!=WorkStatus.SKIPPED || result.failure!=null) return false
        val evidence=result.outcomeFacts.asSequence().mapNotNull { runCatching { JSONObject(it) }.getOrNull() }
            .firstOrNull { it.has("interaction_outcome") } ?: return false
        if(evidence.optString("interaction_outcome")!="NO_RELEVANT_POST" || evidence.optInt("observed_this_cycle")<1) return false
        return when(previousReason) {
            "UI_MISMATCH" -> true
            "TRANSIENT_NETWORK","APP_STATE" -> evidence.optInt("model_decisions_this_cycle")>0 && evidence.optString("model_failure_kind").isBlank()
            else -> false
        }
    }
}
