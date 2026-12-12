package co.sanaa.agent.core.work

import co.sanaa.agent.core.*
import co.sanaa.agent.modules.WhatsAppGroupSettings

/** Per-shop, per-group rolling limit. A possibly dispatched publication consumes a slot. */
internal object GroupStatusSchedule {
    const val DAY = 86_400_000L
    const val LIMIT = 10
    data class Entry(val at:Long,val state:String,val hash:String)
    data class Window(val attempts:List<Entry>,val latest:Entry?) {
        fun next(minutes:Int):Long {
            if(minutes !in WhatsAppGroupSettings.STATUS_MINUTES || minutes==0)return Long.MAX_VALUE
            val last=attempts.firstOrNull()?.at ?: return 0L
            val limit=attempts.getOrNull(LIMIT-1)?.at?.plus(DAY) ?: 0L
            return maxOf(last+minutes*60_000L,limit)
        }
        fun display(minutes:Int,now:Long):Map<String,Any> = mapOf(
            "statusNextAt" to (next(minutes).takeUnless { it==Long.MAX_VALUE } ?: 0L),
            "statusLastAt" to (latest?.at ?: 0L),
            "statusReceipt" to (latest?.state ?: "NONE"),
            "statusConfirmed" to attempts.count { it.at > now-DAY && it.state=="VERIFIED" },
            "statusUnknown" to attempts.count { it.at > now-DAY && it.state=="UNCERTAIN" }
        )
    }

    fun read(memory:AmaraMemory,target:String):Window {
        val rows=memory.readableDatabase.rawQuery(
            "SELECT updated_at,state,content_hash FROM side_effect_transactions WHERE capability=? AND target=? ORDER BY updated_at DESC",
            arrayOf(CapabilityIds.POST_WHATSAPP_GROUP_STATUS,target)).use { c -> buildList {
                while(c.moveToNext()) add(Entry(c.getLong(0),c.getString(1),c.getString(2)))
            } }
        return Window(rows.filterNot { it.state in setOf("FAILED","CANCELLED","EXPIRED") },rows.firstOrNull())
    }
}
