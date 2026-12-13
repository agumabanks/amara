package co.sanaa.agent.core.work

import co.sanaa.agent.core.*
import co.sanaa.agent.modules.WhatsAppGroupSettings

/** Per-shop, per-group rolling limit. A possibly dispatched publication consumes a slot. */
internal object GroupStatusSchedule {
    const val DAY = 86_400_000L
    const val LIMIT = 10
    data class Entry(val at:Long,val state:String,val hash:String,val key:String="",val reason:String="")
    // Only fixed codes leave the ledger. Never expose raw diagnostics, captions or keys.
    fun reason(state:String,evidence:String):String {
        if(state!="UNCERTAIN")return ""
        val code=Regex("Group Status receipt missing [(]([a-z_]+)[)]").find(evidence)?.groupValues?.get(1)
        return when(code) {
            "no_viewer","owner_missing","editor","viewer_unavailable" -> "viewer"
            "needs_video_artwork","artwork_unconfirmed" -> "artwork"
            "draft_not_excluded" -> "draft"
            "audience_missing","different_audience" -> "audience"
            "caption_missing","caption_mismatch" -> "caption"
            "date_missing","wrong_time" -> "time"
            "upload_incomplete" -> "upload"
            else -> ""
        }
    }
    fun reportCode(value:String?):String? = value?.takeIf {
        it in setOf("group_status_missing_viewer","group_status_missing_artwork","group_status_missing_draft",
            "group_status_missing_audience","group_status_missing_caption","group_status_missing_time","group_status_missing_upload")
    }

    /** Bound failures per destination even when the clock crosses a slot
     * boundary. Failed preparations are not counted as dispatched ads. */
    fun window(rows:List<Entry>):Window {
        val attempts=rows.filterNot { it.state in setOf("FAILED","CANCELLED","EXPIRED") }
        val failed=rows.takeWhile { it.state in setOf("FAILED","CANCELLED","EXPIRED") }
            .filter { it.state=="FAILED" }.take(4)
        return Window(attempts,rows.firstOrNull(),failed)
    }

    data class Window(val attempts:List<Entry>,val latest:Entry?,val failed:List<Entry> = emptyList()) {
        fun retryAfter(minutes:Int):Long {
            val newest=failed.firstOrNull()?.at ?: return 0L
            val oldest=failed.getOrNull(3)?.at ?: return 0L
            val interval=minutes*60_000L
            return if(newest-oldest in 0L until interval) newest+interval else 0L
        }
        fun next(minutes:Int):Long {
            if(minutes !in WhatsAppGroupSettings.STATUS_MINUTES || minutes==0)return Long.MAX_VALUE
            val last=attempts.firstOrNull()?.at ?: return retryAfter(minutes)
            val limit=attempts.getOrNull(LIMIT-1)?.at?.plus(DAY) ?: 0L
            return maxOf(last+minutes*60_000L,limit,retryAfter(minutes))
        }
        fun display(minutes:Int,now:Long):Map<String,Any> = mapOf(
            "statusNextAt" to (next(minutes).takeUnless { it==Long.MAX_VALUE } ?: 0L),
            "statusLastAt" to (latest?.at ?: 0L),
            "statusReceipt" to (latest?.state ?: "NONE"),
            "statusMissing" to (latest?.reason ?: ""),
            "statusConfirmed" to attempts.count { it.at > now-DAY && it.state=="VERIFIED" },
            "statusUnknown" to attempts.count { it.at > now-DAY && it.state=="UNCERTAIN" }
        )
    }

    fun read(memory:AmaraMemory,target:String):Window {
        val rows=memory.readableDatabase.rawQuery(
            "SELECT updated_at,state,content_hash,idempotency_key,evidence FROM side_effect_transactions WHERE capability=? AND target=? ORDER BY updated_at DESC",
            arrayOf(CapabilityIds.POST_WHATSAPP_GROUP_STATUS,target)).use { c -> buildList {
                while(c.moveToNext()) add(Entry(c.getLong(0),c.getString(1),c.getString(2),
                    c.getString(3),reason(c.getString(1),c.getString(4).orEmpty())))
            } }
        return window(rows)
    }
}
