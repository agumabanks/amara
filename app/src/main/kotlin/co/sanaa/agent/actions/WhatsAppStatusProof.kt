package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing

/** One fresh, read-only viewer. Do not mix a timestamp, caption and audience from different rows. */
internal object WhatsAppStatusProof {
    private const val P="com.whatsapp"
    fun proof(frame:TikTokSoundSelection.Frame,caption:String,attempt:Long,now:Long,
              group:String?=null,fromGroupViewer:Boolean=false):String {
        if(frame.packageName!=P || frame.windowId<0 || !frame.bounds.valid)return "foreign_window"
        val nodes=frame.nodes.filter(frame::usable)
        fun one(id:String)=nodes.singleOrNull { it.id=="$P:id/$id" }
        if(frame.nodes.any { it.visible && (it.editable || it.description=="Send" ||
                it.id in setOf("$P:id/media_composer_layout","$P:id/send","$P:id/entry","$P:id/recipient_chips")) })
            return "editor"
        val body=one("status_container") ?: return "no_viewer"
        // WhatsApp's header and playback body are siblings on the same viewer page.
        val viewer=frame.parent(body)?.takeIf { it.id=="$P:id/root_view" &&
            frame.parent(it)?.id=="$P:id/playback_pager" } ?: body
        val owner=one("name") ?: return "owner_missing"
        val date=one("date") ?: return "date_missing"
        if(!frame.inside(owner,viewer) || !frame.inside(date,viewer) ||
            (owner.text!="My status" && !(group!=null && owner.text=="You" && one("views_pill")!=null)))return "owner_missing"
        if(nodes.any { n -> listOf(n.text,n.description).any { it.trim().lowercase() in
                setOf("sending","sending…","sending...","uploading","uploading…","retry","failed to send","couldn't send","tap to retry") } })
            return "upload_incomplete"
        val audience=nodes.filter { it.id in setOf("$P:id/recipients_title","$P:id/group_title","$P:id/group_name","$P:id/status_group_name") }
        if(group==null) {
            if(audience.isNotEmpty())return "different_audience"
        } else {
            if(group.isBlank())return "different_audience"
            if(audience.isEmpty()) {
                if(!fromGroupViewer || one("views_pill")==null)return "audience_missing"
            } else {
                val label=audience.singleOrNull() ?: return "different_audience"
                if(!frame.inside(label,viewer) || !(WhatsAppGroupInfoAwait.exactStatusAudience(group,listOf(label.text)) ||
                        label.id!="$P:id/recipients_title" && label.text.trimEnd()==group.trimEnd()))return "different_audience"
            }
        }
        if(!MediaStatusFreshness.matches(listOf(date.text),attempt,now))return "wrong_time"
        val text=one("caption") ?: return "caption_missing"
        if(!frame.inside(text,viewer) || caption.isBlank() || ContentHashing.normalize(text.text)!=ContentHashing.normalize(caption))
            return "caption_mismatch"
        return "published"
    }

    /** Explicit group viewer only. The similarly named Add group status starts a new publication. */
    fun viewerAction(frame:TikTokSoundSelection.Frame,group:String):TikTokSoundSelection.Node? {
        if(frame.packageName!=P || frame.windowId<0 || group.isBlank() || frame.nodes.any { it.visible && it.editable })return null
        val nodes=frame.nodes.filter(frame::usable)
        val title=nodes.singleOrNull { it.id=="$P:id/group_title" } ?: return null
        if(WhatsAppGroupInfoAwait.titleValue(title.text,title.description)!=group ||
            nodes.none { it.id=="$P:id/group_details_card_subtitle" && WhatsAppGroupInfoAwait.isGroupDetails(it.text) })return null
        return nodes.singleOrNull { it.clickable && it.id in setOf("$P:id/action_view_group_status",
            "$P:id/wds_profile_picture","$P:id/profile_photo_container","$P:id/view_group_status") &&
            it.description in setOf("View group status","View group updates","View status") }
    }
}
