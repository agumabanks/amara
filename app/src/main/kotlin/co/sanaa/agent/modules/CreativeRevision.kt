package co.sanaa.agent.modules

import co.sanaa.agent.core.work.WorkItem
import co.sanaa.agent.core.work.WorkKind

/** Old immutable prepared files cannot be silently relabelled as newly reviewed artwork. */
object CreativeRevision {
    fun blocker(item:WorkItem):String? {
        val publication=item.kind in setOf(WorkKind.TIKTOK_POST_PUBLISH,WorkKind.TIKTOK_STORY_PUBLISH,
            WorkKind.YOUTUBE_SHORT_PUBLISH,WorkKind.WA_BROADCAST)
        if(!publication || item.payload.optBoolean("read_only") || item.payload.optBoolean("recovery_check")) return null
        val ad=item.payload.optJSONObject("ad")
        val freshCatalogue = item.kind==WorkKind.YOUTUBE_SHORT_PUBLISH && item.payload.optBoolean("catalogue_cycle") &&
            item.dedupeKey.startsWith("youtube-original:") && item.payload.optString("source_post_key")==item.dedupeKey &&
            ad==null && listOf("image_url","media_uri","prepared_media","bound_media_sha256","upload_media_sha256").all { item.payload.optString(it).isBlank() }
        if(freshCatalogue) return null
        val savedMedia=listOf("image_url","media_uri","prepared_media","source_post_key","studio_source").any { item.payload.optString(it).isNotBlank() }
        if(ad==null && !savedMedia) return null
        return if(ad?.optString("version")==AmaraAdSpec.VERSION) null else
            "Saved ad uses retired artwork. Review a new creative for a future scheduled post; the previous record is retained."
    }
}
