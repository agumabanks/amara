package co.sanaa.agent.core

import android.content.Context
import co.sanaa.agent.core.work.WorkItem
import co.sanaa.agent.core.work.WorkKind

/** An owner-requested creative review hold. Scheduling and delivery history stay intact. */
class CreativeQualityHold(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("creative_quality_hold", Context.MODE_PRIVATE)
    val active: Boolean get() = prefs.getBoolean("active", false)
    fun holdForReview() = setPaused(true)
    /** Called by the visible owner setting. Changes no permission, receipt or saved timetable. */
    fun setPaused(paused:Boolean) {
        check(prefs.edit().putBoolean("active",paused).putString("reason",if(paused) REASON else "").commit())
    }
    fun blocker(capability: String): String? = if (active && capability in publications) REASON else null
    fun allowsPriority(kind:WorkKind):Boolean = !active || kind !in setOf(WorkKind.TIKTOK_POST_PUBLISH,
        WorkKind.TIKTOK_STORY_PUBLISH,WorkKind.YOUTUBE_SHORT_PUBLISH, WorkKind.INSTAGRAM_PUBLISH,WorkKind.WA_BROADCAST)
    fun blocker(item: WorkItem): String? = if (active && isAd(item)) REASON else null
    companion object {
        const val REASON = "Ad publishing paused for artwork review. Review the improved images before resuming. Customer replies remain available."
        private val publications = setOf(CapabilityIds.POST_TIKTOK, CapabilityIds.POST_TIKTOK_STORY,
            CapabilityIds.POST_YOUTUBE_SHORT, CapabilityIds.POST_INSTAGRAM, CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            CapabilityIds.POST_WHATSAPP_GROUP_STATUS, CapabilityIds.POST_WHATSAPP_MEDIA_STATUS, CapabilityIds.POST_WHATSAPP_STATUS,
            CapabilityIds.SHARE_SOKO_STUDIO_AD)
        /** Only the existing bound group recovery route can be read-only; other flags cannot bypass publication admission. */
        fun isReadOnlyGroupRecovery(item:WorkItem):Boolean = item.kind==WorkKind.WA_BROADCAST &&
            item.payload.optString("group_id").isNotBlank() && item.payload.optString("group_target").isNotBlank() &&
            (item.payload.optBoolean("read_only") || item.payload.optBoolean("recovery_check"))
        fun isAd(item: WorkItem): Boolean = !isReadOnlyGroupRecovery(item) && (item.kind in setOf(WorkKind.TIKTOK_POST_PUBLISH,
            WorkKind.TIKTOK_STORY_PUBLISH, WorkKind.YOUTUBE_SHORT_PUBLISH, WorkKind.INSTAGRAM_PUBLISH) ||
            item.kind == WorkKind.WA_BROADCAST)
    }
}
