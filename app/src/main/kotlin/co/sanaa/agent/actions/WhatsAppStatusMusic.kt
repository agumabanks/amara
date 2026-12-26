package co.sanaa.agent.actions

/** Native music controls only. Never select a banner, bookmark, playback button or Send. */
internal object WhatsAppStatusMusic {
    private const val P="com.whatsapp"
    data class Pick(val title:String,val artist:String,val button:TikTokSoundSelection.Node)

    fun open(frame:TikTokSoundSelection.Frame):TikTokSoundSelection.Node? {
        if(frame.packageName!=P || frame.windowId<0)return null
        return frame.nodes.singleOrNull { frame.usable(it) && it.id=="$P:id/media_music_button_container" &&
            it.clickable && it.className=="android.widget.Button" && it.description=="Add music" }
    }
    fun browser(frame:TikTokSoundSelection.Frame):Boolean {
        if(frame.packageName!=P || frame.windowId<0)return false
        val nodes=frame.nodes.filter(frame::usable)
        return nodes.count { it.id=="$P:id/music_search_view" }==1 &&
            nodes.count { it.id=="$P:id/music_browse_recycler" }==1 &&
            nodes.none { it.id=="$P:id/send" || it.id=="$P:id/caption" }
    }
    fun pick(frame:TikTokSoundSelection.Frame,seed:Int):Pick? {
        if(!browser(frame))return null
        val nodes=frame.nodes.filter(frame::usable)
        val list=nodes.single { it.id=="$P:id/music_browse_recycler" }
        val picks=nodes.filter { it.id=="$P:id/music_browse_track_parent" && it.parent==list.path &&
            it.clickable && list.bounds.contains(it.bounds) }.mapNotNull { row ->
            fun part(id:String)=nodes.singleOrNull { it.id=="$P:id/$id" && frame.inside(it,row) && row.bounds.contains(it.bounds) }
            val title=part("music_title")?.text?.trim() ?: return@mapNotNull null
            val artist=part("music_subtitle")?.text?.trim() ?: return@mapNotNull null
            if(listOf(title,artist).any { it.isBlank() || it.endsWith("…") || it.endsWith("...") } ||
                row.description.contains("explicit",true) || part("music_duration")==null)return@mapNotNull null
            val button=part("music_item_select") ?: return@mapNotNull null
            if(!button.clickable || button.className!="android.widget.Button")return@mapNotNull null
            Pick(title,artist,button)
        }
        if(picks.isEmpty())return null
        return picks[Math.floorMod(seed,picks.size)]
    }
    fun stableDone(previous:TikTokSoundSelection.Node?,current:TikTokSoundSelection.Node?) =
        current?.takeIf { it==previous }

    fun done(frame:TikTokSoundSelection.Frame,pick:Pick):TikTokSoundSelection.Node? {
        if(frame.packageName!=P || frame.windowId<0)return null
        val nodes=frame.nodes.filter(frame::usable)
        val sheet=nodes.singleOrNull { it.id=="$P:id/music_editor_dialog_container" } ?: return null
        if(nodes.any { it.id=="$P:id/send" || it.editable })return null
        val artwork=nodes.singleOrNull { it.id=="$P:id/music_artwork" && frame.inside(it,sheet) } ?: return null
        if(!artwork.description.contains(pick.title,true) || !artwork.description.contains(pick.artist,true))return null
        return nodes.singleOrNull { it.id=="$P:id/music_editor_dialog_done" && it.text=="Done" &&
            it.className=="android.widget.Button" && it.clickable && frame.inside(it,sheet) }
    }
}
