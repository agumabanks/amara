package co.sanaa.agent.core.work

import android.content.Context
import co.sanaa.agent.core.EvaluationJournal
import org.json.JSONObject
import org.json.JSONArray

/** Fair, durable turns. A failed turn consumes its lane, never the other lanes. */
class BusinessActivityCycle(context:Context,private val intervalMinutes:()->Long) {
    private val prefs=context.getSharedPreferences("business_activity_cycle",Context.MODE_PRIVATE)
    private val journal=EvaluationJournal(context)
    val enabled get()=prefs.getBoolean("enabled",false)
    fun enable() { check(prefs.edit().putBoolean("enabled",true).commit()) }
    private fun bucket(now:Long)=now/(intervalMinutes().coerceIn(10,480)*60_000L)
    fun completedTurn(item:WorkItem,now:Long=System.currentTimeMillis()):Boolean {
        val lane=lane(item) ?: return false
        return enabled && prefs.getLong("turn:$lane",-1)==bucket(now)
    }
    @Synchronized fun observePlan(expected:Set<String>,now:Long=System.currentTimeMillis()) {
        if(!enabled) return
        val current=bucket(now)
        val previous=prefs.getLong("plan_cycle",-1)
        if(previous==current) return
        if(previous>=0) {
            val prior=JSONArray(prefs.getString("plan_lanes","[]"))
            val missing=JSONArray()
            for(i in 0 until prior.length()) {
                val lane=prior.getString(i)
                if(prefs.getLong("turn:$lane",-1)!=previous) missing.put(lane)
            }
            journal.record("business_cycle_summary",fields=JSONObject().put("cycle",previous)
                .put("missing_turns",missing).put("all_turns_attempted",missing.length()==0)
                .put("delivery_claimed",false).put("next_cycle_continues",true))
        }
        val planned=JSONArray(expected.sorted())
        check(prefs.edit().putLong("plan_cycle",current).putString("plan_lanes",planned.toString()).commit())
        journal.record("business_cycle_plan",fields=JSONObject().put("cycle",current)
            .put("interval_minutes",intervalMinutes()).put("lanes",planned)
            .put("group_strategy","rotate_due_groups"))
    }
    fun retireFailedOccurrence(result:WorkResult)=enabled && lane(result.item)!=null &&
        !result.isPromotePreparationWait &&
        !TikTokPreparationRecovery.retryable(result) && result.status in setOf(WorkStatus.FAILED,WorkStatus.SKIPPED,WorkStatus.PARTIAL)
    @Synchronized fun outcome(result:WorkResult,now:Long=System.currentTimeMillis()) {
        if(!enabled) return
        if(TikTokPreparationRecovery.retryable(result) || result.isPromotePreparationWait)return
        val lane=lane(result.item) ?: return
        check(prefs.edit().putLong("turn:$lane",bucket(now)).commit())
        journal.record("business_cycle_turn",result.item.dedupeKey,JSONObject()
            .put("cycle",bucket(now)).put("interval_minutes",intervalMinutes()).put("lane",lane)
            .put("outcome",result.status.name).put("other_lanes_continue",true)
            .put("turn_succeeded",result.status==WorkStatus.DONE).put("delivery_claimed",false))
    }
    companion object {
        fun lane(item:WorkItem):String? = when(item.kind) {
            // Owner boosts keep their own durable slots and account limits.
            WorkKind.TIKTOK_POST_PUBLISH -> "tiktok".takeIf { item.payload.optString("promote_campaign_id").isBlank() }
            WorkKind.YOUTUBE_SHORT_PUBLISH -> "youtube".takeUnless { item.payload.optBoolean("prepare_only") || item.payload.optString("promote_campaign_id").isNotBlank() }
            WorkKind.TIKTOK_STORY_PUBLISH -> "tiktok_story"
            WorkKind.TIKTOK_COMMENT_REPLY -> if(item.dedupeKey.startsWith("owner-community-proof:") && item.payload.optBoolean("manual_social_check")) null else "community"
            WorkKind.WA_BROADCAST -> when {
                // Each group has its own durable interval. A shared business turn
                // must not suppress every other group after the first attempt.
                item.payload.optString("group_target").isNotBlank() -> null
                // Status also owns its saved cadence, independently of TikTok.
                item.payload.optBoolean("status_media") -> null
                else -> null
            }
            WorkKind.MARKET_ANALYSIS -> if(!item.payload.optBoolean("manager_orders")) "market" else null
            else -> null
        }
    }
}
