package co.sanaa.agent.core

import android.content.Context
import java.time.*
import org.json.JSONObject

class ManagerDigest(private val context:Context) {
    private val prefs=context.getSharedPreferences("manager_digest",Context.MODE_PRIVATE)
    fun retain(source:String,scope:String,target:String,body:String,now:Long=System.currentTimeMillis()):Boolean = synchronized(lock) {
        if(scope.isBlank())return false
        if(PublicationReportingControl.source(source) && !PublicationReportingControl(context).enabled())return false
        val cleanup=prefs.edit()
        prefs.all.forEach { (oldKey,value) ->
            if((oldKey.startsWith("sent:") || oldKey.startsWith("decision:") || oldKey.startsWith("queued:")) &&
                value is Long && now-value>14*86_400_000L)cleanup.remove(oldKey)
            else if(value is String)runCatching { JSONObject(value) }.getOrNull()?.let { row ->
                if(row.optBoolean("included") && now-row.optLong("at")>14*86_400_000L)cleanup.remove(oldKey)
            }
        }
        cleanup.commit()
        val key=ContentHashing.hash("$scope:$source")
        if(!prefs.contains(key))check(prefs.edit().putString(key,JSONObject().put("source",source)
            .put("scope",scope).put("target",target).put("body",body.take(1600)).put("at",now).toString()).commit())
        return true
    }
    fun decisionAllowed(source:String,scope:String,target:String,now:Long=System.currentTimeMillis()):Boolean = synchronized(lock) {
        if(scope.isBlank() || target.isBlank())return false
        val prefix="decision:"+ContentHashing.hash("$scope:$target")+":"
        val key=prefix+ContentHashing.hash(source)
        if(prefs.contains(key))return true // retry admission keeps the same queued idempotency key
        val sent=prefs.all.filterKeys { it.startsWith(prefix) }.values.count { value ->
            (value as? Long)?.let { now-it in 0..6*3_600_000L } == true }
        if(sent>=3)return false
        check(prefs.edit().putLong(key,now).commit());return true
    }
    fun preview(scope:String,target:String):List<String> = prefs.all.filterKeys {
        !it.startsWith("sent:") && !it.startsWith("decision:") }.values.mapNotNull { value ->
        val row=runCatching { JSONObject(value.toString()) }.getOrNull()
        row?.takeIf { it.optString("scope")==scope }
    }.sortedBy { it.optLong("at") }.takeLast(20).map { it.optString("body") }
    fun due(scope:String,target:String,cadence:String,hour:Int,day:Int,zone:ZoneId,now:Long=System.currentTimeMillis()):Pair<String,List<String>>? {
        if(scope.isBlank() || target.isBlank() || cadence !in setOf("daily","weekly"))return null
        val time=Instant.ofEpochMilli(now).atZone(zone)
        if(time.hour<hour || (cadence=="weekly" && time.dayOfWeek.value!=day))return null
        val key="sent:"+ContentHashing.hash("$scope:$target:${time.toLocalDate()}:$cadence")
        if(prefs.contains(key) || prefs.contains("queued:$key"))return null
        val rows=prefs.all.filterKeys { !it.startsWith("sent:") && !it.startsWith("decision:") }.mapNotNull { (k,v) ->
            val r=runCatching { JSONObject(v.toString()) }.getOrNull() ?: return@mapNotNull null
            k.takeIf { (PublicationReportingControl(context).enabled() || !PublicationReportingControl.source(r.optString("source"))) && r.optString("scope")==scope && !r.optBoolean("included") &&
                now>=r.optLong("at") }
        }
        return key to rows
    }
    fun queued(key:String) = synchronized(lock) {
        check(prefs.edit().putLong("queued:$key",System.currentTimeMillis()).commit())
    }
    fun delivered(key:String,rows:List<String>) = accepted(key,rows)
    fun observeDelivery(payload:JSONObject,outcome:SideEffectOutcome) {
        if(!payload.optBoolean("manager_report"))return
        val verified=outcome is SideEffectOutcome.Verified ||
            (outcome is SideEffectOutcome.DuplicateBlocked && outcome.existingState==SideEffectState.VERIFIED)
        if(!verified)return
        val key=payload.optString("digest_key")
        val rows=payload.optJSONArray("digest_rows")
        if(key.isNotBlank())delivered(key,if(rows==null) emptyList() else (0 until rows.length()).map { rows.getString(it) })
    }
    fun pendingBodies(rows:List<String>):List<String> = rows.mapNotNull {
        prefs.getString(it,null)?.let { value -> runCatching { JSONObject(value).optString("body") }.getOrNull() }
    }
    fun accepted(key:String,rows:List<String>) = synchronized(lock) {
        check(prefs.edit().remove("queued:$key").putLong(key,System.currentTimeMillis()).apply { rows.forEach { rowKey ->
            prefs.getString(rowKey,null)?.let { putString(rowKey,JSONObject(it).put("included",true).toString()) }
        } }.commit())
    }
    fun body(counts:Map<String,Int>,issueCount:Int,waiting:List<String> = emptyList(),coverageStart:Long?=null,zone:ZoneId=ZoneId.systemDefault(),updates:List<String> = emptyList()):String = buildString {
        append("Your Amara update\n")
        if(coverageStart!=null)append("Recorded since ${Instant.ofEpochMilli(coverageStart).atZone(zone).toLocalDateTime().withSecond(0).withNano(0)}.\n")
        else append("No new pilot records are available for this period yet.\n")
        val posts=counts.filterKeys { it.startsWith("delivery:post_") && it.endsWith("_VERIFIED") }.values.sum()
        append("Verified social publications: $posts.\n")
        append("Customer replies delivered: ${counts["delivery:reply_whatsapp_VERIFIED"].orZero()}. ")
        append("Conversations needing review: ${counts["reply:escalated"].orZero()+counts["reply:failed"].orZero()}.\n")
        if(waiting.isNotEmpty()) {
            append("Decisions waiting:\n")
            waiting.take(3).forEach { append(it.take(260)).append('\n') }
            append("Reply with the matching ASK reference and the answer I should give.\n")
        }
        if(updates.isNotEmpty()) {
            append("Updates to review:\n")
            updates.take(2).forEach { append(it.take(140)).append('\n') }
        }
        if(issueCount>updates.size)append("${issueCount-updates.size} more saved updates are available in Amara.\n")
        append("Orders and payments need their own confirmed records. Open Amara for the details.")
    }
    private fun Int?.orZero()=this ?: 0
    companion object {
        private val lock=Any()
        fun isUrgentDecision(source:String,hasConsultationReference:Boolean):Boolean =
            !source.startsWith("digest:") && !source.startsWith("consultation-result:") &&
                !source.startsWith("consultation-clarify:") && (hasConsultationReference || source.startsWith("consultation") || source.startsWith("customer"))
    }
}
