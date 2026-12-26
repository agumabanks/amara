package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing

/** One fresh, read-only viewer. Do not mix a timestamp, caption and audience from different rows. */
internal object WhatsAppStatusProof {
    private const val P="com.whatsapp"
    /** Reopen just the read-only, exact group viewer if WhatsApp returned to
     * the chat or ignored the first tap. Never leave a viewer or touch Send. */
    fun canInspectAgain(taps:Int, sinceTap:Long, age:Long, stage:String, hasViewer:Boolean):Boolean =
        taps==1 && sinceTap>=3500L && age in 3500L..35000L && !hasViewer &&
            stage in setOf("no_viewer","editor")

    // A tablet can retain the scroll position of a previous group. Keep the
    // six-move budget and stay in the proven pane during its settling delay.
    class ChatScan {
        private var moves=0
        var backward=true
            private set
        val available get()=moves<6
        fun settled(sinceReturn:Long,sinceScroll:Long)=sinceReturn>=1800L && sinceScroll>=1500L
        fun moved(accepted:Boolean) {
            moves++
            if(backward && (!accepted || moves>=2)) backward=false
            else if(!backward && !accepted) moves=6
        }
    }

    // Only after proof() binds the owner, group, time, video and music. Reject a
    // recycled slide even if the new slide has the same verification stage.
    data class ArtworkScene(val area:TikTokSoundSelection.Bounds,val anchors:Map<String,TikTokSoundSelection.Node>)
    fun artworkScene(frame:TikTokSoundSelection.Frame):ArtworkScene? {
        val ids=listOf("status_container","status_playback_video","name","date","views_pill",
            "group_status_poster_bottom_bar","status_music_wave")
        val anchors=(if(frame.visible("$P:id/caption").isEmpty())ids else ids+"caption").associateWith { id ->
            frame.visible("$P:id/$id").singleOrNull()?.takeIf(frame::usable) ?: return null
        }
        fun bounds(id:String)=anchors.getValue(id).bounds
        val video=bounds("status_playback_video")
        val top=maxOf(video.top,bounds("name").bottom,bounds("date").bottom)
        val bottom=minOf(video.bottom,bounds("views_pill").top,bounds("group_status_poster_bottom_bar").top)
        return ArtworkScene(video.copy(top=top,bottom=bottom).takeIf { it.valid } ?: return null,anchors)
    }

    fun videoAge(label:String):Long? {
        val clean=label.replace(Regex("[\\u200e\\u200f]"),"").replace(Regex("[\\s\\p{Z}]+")," ")
            .trim().removeSuffix("•").trim()
        return Regex("([0-9]{1,2}) ?(?:s|secs?|seconds?)(?: ago)?").matchEntire(clean)
            ?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it<=59 }
    }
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
        val ownViews=one("views_pill")?.let { frame.inside(it,body) }==true
        val dual=nodes.filter { it.id=="$P:id/wds_dual_profile_photo" }
        val tablet=group!=null && group.isNotBlank() && !WhatsAppTargetMatching.isTruncated(group) &&
            fromGroupViewer && owner.text.trimEnd()==group.trimEnd() && viewer!=body &&
            dual.size==2 && dual.all { frame.inside(it,viewer) } &&
            dual.map { it.description.trimEnd() }.toSet()==setOf(group.trimEnd(),"You") &&
            group.trimEnd()!="You" && dual[0].parent!=null && dual[0].parent==dual[1].parent &&
            frame.parent(dual[0])?.id=="$P:id/wds_profile_picture" &&
            listOf("views_pill","status_playback_video","group_status_poster_bottom_bar").all { id ->
                one(id)?.let { frame.inside(it,body) }==true
            } && one("status_music_wave")?.let { frame.inside(it,viewer) }==true
        if(!frame.inside(owner,viewer) || !frame.inside(date,viewer) ||
            (!tablet && owner.text!="My status" && !(group!=null && owner.text=="You" && ownViews)))return "owner_missing"
        // Disabled and clipped controls can still report a failed upload or
        // a conflicting destination. Only usable controls may grant proof.
        val visible=frame.nodes.filter { it.visible && it.packageName==P && it.windowId==frame.windowId }
        if(visible.any { n -> listOf(n.text,n.description).any { it.trim().lowercase() in
                setOf("sending","sending…","sending...","uploading","uploading…","uploading...","retry","failed to send","couldn't send","tap to retry") } })
            return "upload_incomplete"
        val audience=visible.filter { it.id in setOf("$P:id/recipients_title","$P:id/group_title","$P:id/group_name","$P:id/status_group_name") }
        if(group==null) {
            if(audience.isNotEmpty())return "different_audience"
        } else {
            if(group.isBlank())return "different_audience"
            if(audience.isEmpty()) {
                // A prior group tap cannot identify a later personal slide.
                if(!fromGroupViewer || !ownViews || owner.text=="My status")return "audience_missing"
            } else {
                val label=audience.singleOrNull()?.takeIf(frame::usable) ?: return "different_audience"
                if(!frame.inside(label,viewer) || !(WhatsAppGroupInfoAwait.exactStatusAudience(group,listOf(label.text)) ||
                        label.id!="$P:id/recipients_title" && label.text.trimEnd()==group.trimEnd()))return "different_audience"
            }
        }
        // Group video headers sometimes expose the clock only through the date
        // node's accessibility label. Never borrow time from a different node.
        val label=if(tablet)date.text.ifBlank { date.description }.replace(Regex("[\u200e\u200f\u061c]"),"").trim()
            .removeSuffix("•").removeSuffix("·").trim()
            .replace(Regex("[\\s\\p{Z}]+")," ") else date.text
        val seconds=if(tablet && label.equals("Now",true))0L else videoAge(label)
        // The post can become visible after upload, and the viewer can retain
        // its opening age throughout OCR. A newer timestamp is admissible only
        // for the proven own group video, with content proof still required.
        val recent=tablet && attempt>0 && now-attempt in 0L..60000L && seconds!=null && seconds<=59 &&
            (now-attempt)/1000-seconds in -5L..25L
        if(!recent && !MediaStatusFreshness.matches(listOf(label),attempt,now))return "wrong_time"
        if(tablet && caption.isNotBlank()) {
            val captions=frame.visible("$P:id/caption")
            // An empty caption container conveys no text. Still require the
            // same paired artwork observations as a completely absent caption.
            if(captions.isEmpty() || captions.singleOrNull()?.let {
                    frame.usable(it) && frame.inside(it,viewer) && it.text.isBlank() && it.description.isBlank()
                }==true)return "needs_video_artwork"
        }
        val text=one("caption") ?: return "caption_missing"
        if(!frame.inside(text,viewer) || caption.isBlank() || ContentHashing.normalize(text.text)!=ContentHashing.normalize(caption))
            return "caption_mismatch"
        return "published"
    }

    /** Group Info may only offer Add. A read-only return to the same group
     * is permitted only from the known details screen with no draft or overlay. */
    fun info(frame:TikTokSoundSelection.Frame,group:String):Boolean {
        if(frame.packageName!=P || frame.windowId<0 || group.isBlank() ||
            WhatsAppTargetMatching.isTruncated(group) || frame.nodes.any { it.visible &&
                (it.editable || it.description in setOf("Send","Discard") || it.className.endsWith("Dialog") ||
                    it.id in setOf("$P:id/media_composer_layout","$P:id/send","$P:id/status_container",
                        "android:id/button1","android:id/button2")) })return false
        val nodes=frame.nodes.filter(frame::usable)
        val title=nodes.singleOrNull { it.id=="$P:id/group_title" } ?: return false
        return WhatsAppGroupInfoAwait.titleValue(title.text,title.description)==group &&
            nodes.singleOrNull { it.id=="$P:id/group_details_card_subtitle" }?.let {
                WhatsAppGroupInfoAwait.isGroupDetails(it.text.ifBlank { it.description })
            }==true
    }

    // The tablet exposes literal Message with isShowingHintText=false.
    // In that case the microphone must still be present instead of Send.
    fun emptyChat(text:String,hint:Boolean,microphones:Int,sendVisible:Boolean):Boolean =
        !sendVisible && WhatsAppComposerDraft.isEmpty(text,hint,"",microphones==1,false)

    private fun unsafeChat(frame:TikTokSoundSelection.Frame,group:String):Boolean =
        frame.packageName!=P || frame.windowId<0 || group.isBlank() ||
            WhatsAppTargetMatching.isTruncated(group) || frame.nodes.any { it.visible &&
                (it.id in setOf("$P:id/send","$P:id/media_composer_layout","$P:id/recipient_chips",
                    "$P:id/status_container","$P:id/group_title") || it.description=="Send" ||
                    it.className.endsWith("Dialog") || it.editable && (it.id!="$P:id/entry" ||
                    it.text !in setOf("", "Message"))) }

    fun canReturnToChats(frame:TikTokSoundSelection.Frame,group:String):Boolean {
        if(unsafeChat(frame,group) || frame.visible("$P:id/conversation_list_view_host").isNotEmpty() ||
            frame.visible("$P:id/entry").size!=1 || headerViewer(frame,group)!=null)return false
        val nodes=frame.nodes.filter(frame::usable)
        val header=nodes.singleOrNull { it.id=="$P:id/conversation_contact" } ?: return false
        val title=nodes.singleOrNull { it.id=="$P:id/conversation_contact_name" } ?: return false
        return frame.inside(title,header) && title.text.trimEnd()==group.trimEnd()
    }

    private fun headerViewer(frame:TikTokSoundSelection.Frame,group:String):TikTokSoundSelection.Node? {
        if(unsafeChat(frame,group))return null
        val nodes=frame.nodes.filter(frame::usable)
        fun one(id:String)=nodes.singleOrNull { it.id=="$P:id/$id" }
        chatViewer(frame,group)?.let { return it }
        val header=one("conversation_contact") ?: return null
        val name=one("conversation_contact_name") ?: return null
        if(!frame.inside(name,header) || name.text.trimEnd()!=group.trimEnd() ||
            !header.bounds.contains(name.bounds) || nodes.count { it.id=="$P:id/conversation_contact_status" ||
                it.id=="$P:id/conversation_contact_status_holder" }==0)return null
        return nodes.singleOrNull { it.clickable && it.id in setOf("$P:id/action_view_group_status",
            "$P:id/view_group_status","$P:id/conversation_contact_photo","$P:id/contact_photo") &&
            it.description in setOf("View group status","View group updates") &&
            frame.inside(it,header) && header.bounds.contains(it.bounds) }
    }

    private fun titleCandidate(text:String,group:String):Boolean {
        if(text.trimEnd()==group.trimEnd())return true
        val prefix=text.removeSuffix("…")
        return text.endsWith("…") && prefix.length>=4 && prefix.length<group.length && group.startsWith(prefix)
    }

    // After upload WhatsApp sometimes returns directly to the chat without
    // showing Group Info. Never infer that return from a generic editor.
    fun directChat(frame:TikTokSoundSelection.Frame,group:String):Boolean {
        if(unsafeChat(frame,group) || frame.nodes.any { it.visible &&
                (it.description=="Discard" || it.id in setOf("android:id/button1","android:id/button2",
                    "$P:id/contact_picker_layout","$P:id/result_list")) })return false
        val nodes=frame.nodes.filter(frame::usable)
        val header=nodes.singleOrNull { it.id=="$P:id/conversation_contact" } ?: return false
        val title=nodes.singleOrNull { it.id=="$P:id/conversation_contact_name" } ?: return false
        val entry=frame.nodes.singleOrNull { it.visible && it.editable } ?: return false
        return frame.usable(entry) && entry.id=="$P:id/entry" && entry.className=="android.widget.EditText" &&
            frame.inside(title,header) && header.bounds.contains(title.bounds) &&
            title.text.trimEnd()==group.trimEnd() && (canReturnToChats(frame,group) || chatsPane(frame,group)!=null ||
                WhatsAppStatusNavigation.idleUpdatesTab(frame)!=null)
    }

    /** The two lists have the same Android id. Only the left-hand Chats
     * list can scroll, and only after returning from the exact group info. */
    fun chatsPane(frame:TikTokSoundSelection.Frame,group:String):TikTokSoundSelection.Node? {
        if(unsafeChat(frame,group))return null
        val nodes=frame.nodes.filter(frame::usable)
        val host=nodes.singleOrNull { it.id=="$P:id/conversation_list_view_host" } ?: return null
        val list=nodes.singleOrNull { it.id=="android:id/list" && frame.inside(it,host) } ?: return null
        val title=nodes.singleOrNull { it.id=="$P:id/conversation_contact_name" } ?: return null
        val chat=nodes.singleOrNull { it.id=="$P:id/conversation_contact" } ?: return null
        if(!frame.inside(title,chat) || !titleCandidate(title.text,group) ||
            !host.bounds.contains(list.bounds) || host.bounds.right>chat.bounds.left ||
            nodes.none { it.id=="$P:id/contact_row_container" && it.parent==list.path } ||
            nodes.any { it.id=="$P:id/conversations_row_contact_name" && frame.inside(it,list) &&
                titleCandidate(it.text,group) })return null
        return list
    }

    /** The tablet exposes a status on the contact photo in the Chats pane.
     * Never choose a different row or a generic profile photo. */
    private fun chatViewer(frame:TikTokSoundSelection.Frame,group:String):TikTokSoundSelection.Node? {
        val nodes=frame.nodes.filter(frame::usable)
        val host=nodes.singleOrNull { it.id=="$P:id/conversation_list_view_host" } ?: return null
        val list=nodes.singleOrNull { it.id=="android:id/list" && frame.inside(it,host) } ?: return null
        val name=nodes.singleOrNull { it.id=="$P:id/conversations_row_contact_name" &&
            titleCandidate(it.text,group) && frame.inside(it,list) } ?: return null
        val row=nodes.singleOrNull { it.id=="$P:id/contact_row_container" && it.parent==list.path &&
            frame.inside(name,it) && it.bounds.contains(name.bounds) } ?: return null
        val photo=nodes.singleOrNull { it.id=="$P:id/contact_photo" && it.clickable &&
            WhatsAppTargetMatching.statusThumbnailMatches(it.description,group) &&
            it.description.substringBeforeLast("'s status. ").trimEnd(' ')==group.trimEnd(' ') } ?: return null
        return photo.takeIf { frame.inside(it,row) && row.bounds.contains(it.bounds) &&
            frame.parent(it)?.id=="$P:id/contact_selector" }
    }

    fun viewerAction(frame:TikTokSoundSelection.Frame,group:String):TikTokSoundSelection.Node? {
        if(!info(frame,group))return headerViewer(frame,group)
        val nodes=frame.nodes.filter(frame::usable)
        return nodes.singleOrNull { it.clickable && it.id in setOf("$P:id/action_view_group_status",
            "$P:id/wds_profile_picture","$P:id/profile_photo_container","$P:id/view_group_status") &&
            it.description in setOf("View group status","View group updates","View status") }
    }
}
