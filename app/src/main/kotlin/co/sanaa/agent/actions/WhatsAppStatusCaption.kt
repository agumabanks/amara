package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing

/** Read-only expansion, restricted to the fresh owner viewer and matching caption prefix. */
internal object WhatsAppStatusCaption {
    fun candidate(frame: TikTokSoundSelection.Frame, expected: String, sentAt: Long, now: Long): TikTokSoundSelection.Node? {
        if (frame.packageName != "com.whatsapp" || frame.nodes.any { it.visible && it.editable }) return null
        val nodes=frame.nodes.filter(frame::usable)
        if (nodes.count { it.id=="com.whatsapp:id/name" && it.text=="My status" }!=1 ||
            nodes.none { it.id=="com.whatsapp:id/status_container" } ||
            nodes.any { it.clickable && it.description.equals("Send",true) }) return null
        val date=nodes.singleOrNull { it.id=="com.whatsapp:id/date" } ?: return null
        if(!MediaStatusFreshness.matches(listOf(date.text),sentAt,now)) return null
        val caption=nodes.singleOrNull { it.id=="com.whatsapp:id/caption" } ?: return null
        val marker=Regex("(?:\\.\\.\\.|…)\\s*Read more\\s*$",RegexOption.IGNORE_CASE)
        if(!marker.containsMatchIn(caption.text)) return null
        val prefix=ContentHashing.normalize(caption.text.replace(marker,""))
        val wanted=ContentHashing.normalize(expected)
        return caption.takeIf { prefix.length>=16 && wanted.length>prefix.length && wanted.startsWith(prefix) }
    }
}
