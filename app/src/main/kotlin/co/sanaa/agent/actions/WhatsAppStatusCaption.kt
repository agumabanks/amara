package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing

/** Read-only expansion, restricted to the fresh owner viewer and matching caption prefix. */
internal object WhatsAppStatusCaption {
    fun candidate(frame: TikTokSoundSelection.Frame, expected: String, sentAt: Long, now: Long,
        group:String?=null,fromGroupViewer:Boolean=false): TikTokSoundSelection.Node? {
        if (frame.packageName != "com.whatsapp" || frame.nodes.any { it.visible && it.editable }) return null
        val nodes=frame.nodes.filter(frame::usable)
        val date=nodes.singleOrNull { it.id=="com.whatsapp:id/date" } ?: return null
        val body=nodes.singleOrNull { it.id=="com.whatsapp:id/status_container" } ?: return null
        val caption=nodes.singleOrNull { it.id=="com.whatsapp:id/caption" } ?: return null
        if(group!=null) {
            // Group viewers require all the same
            // audience, time, owner and upload proof as the final receipt.
            if(WhatsAppStatusProof.proof(frame,expected,sentAt,now,group,fromGroupViewer)!="caption_mismatch")
                return null
            val viewer=frame.parent(body)?.takeIf { it.id=="com.whatsapp:id/root_view" &&
                frame.parent(it)?.id=="com.whatsapp:id/playback_pager" } ?: body
            if(!frame.inside(caption,viewer))return null
        } else if(!MediaStatusFreshness.matches(listOf(date.text),sentAt,now) ||
            nodes.count { it.id=="com.whatsapp:id/name" && it.text=="My status" }!=1 ||
            nodes.any { it.clickable && it.description.equals("Send",true) }) return null
        val marker=Regex("(?:\\.\\.\\.|…)\\s*Read more\\s*$",RegexOption.IGNORE_CASE)
        if(!marker.containsMatchIn(caption.text)) return null
        val prefix=ContentHashing.normalize(caption.text.replace(marker,""))
        val wanted=ContentHashing.normalize(expected)
        return caption.takeIf { prefix.length>=16 && wanted.length>prefix.length && wanted.startsWith(prefix) }
    }
}
