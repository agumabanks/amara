package co.sanaa.agent.actions

/** Read-only navigation from captured ordinary photo feeds. */
internal object TikTokProfileFeedNavigation {
    data class Field(val id:String, val text:String, val description:String, val focused:Boolean,
                     val packageName:String, val windowId:Int, val bounds:TikTokSoundSelection.Bounds,
                     val showingHint:Boolean=false)
    private data class Layout(val tabs:List<Pair<String,String>>, val action:String, val sound:String,
                              val coherentSelectedHome:Boolean=false,val avatarRequired:Boolean=true)
    private val layouts=listOf(
        Layout(listOf("omq" to "Home","omp" to "Friends","omm" to "Create","omr" to "Inbox","oms" to "Profile"),"g75","png"),
        // 47.1.4 OPPO capture: one anonymous empty field and a shared bottom tab bar.
        Layout(listOf("oph" to "Home","opg" to "Friends","opd" to "Create","opi" to "Inbox","opj" to "Profile"),"g8g","pq8",true),
        // 47.6.3 OPPO: complete public video controls but no accessible avatar.
        Layout(listOf("onv" to "Home","onu" to "Friends","onr" to "Create","onw" to "Inbox","onx" to "Profile"),"g9r","pog",true,false),
        // 47.7.3 OPPO, 13 November: retain the complete observed feed bundle.
        Layout(listOf("opf" to "Home","ope" to "Friends","opb" to "Create","opg" to "Inbox","oph" to "Profile"),"g_d","pq1",true),
        // OPPO 48.0.4 retains the selected Home bar and changes the action IDs.
        Layout(listOf("ose" to "Home","osd" to "Friends","osa" to "Create","osf" to "Inbox","osg" to "Profile"),"gfl","psj",true)
    )
    fun canLeave(frame:TikTokSoundSelection.Frame?, fields:List<Field>):Boolean {
        if(frame?.packageName!=TikTokSoundSelection.PACKAGE || frame.windowId<0 || fields.isEmpty()) return false
        val nodes=frame.nodes.filter(frame::usable)
        if(fields.any { it.id.isNotBlank() || (it.text.isNotBlank() && !it.showingHint) || it.description.isNotBlank() || it.focused ||
                it.packageName!=frame.packageName || it.windowId!=frame.windowId || !frame.bounds.contains(it.bounds) }) return false
        val editable=nodes.filter { it.editable }
        if(editable.size!=fields.size || editable.any { node -> fields.count { it.bounds==node.bounds }!=1 }) return false
        if(nodes.any { it.text.trim() in setOf("Post","Next","Your Story","Save draft","Discard") ||
                it.description.trim() in setOf("Post","Next","Your Story") }) return false
        if(!nodes.any { it.id=="${frame.packageName}:id/long_press_layout" && it.description=="Video" } ||
            !nodes.any { it.id=="${frame.packageName}:id/title" && it.text.isNotBlank() }) return false
        // Match a complete captured resource bundle; do not combine unrelated variants.
        return layouts.count { layout ->
            if (fields.any { it.showingHint } && !layout.coherentSelectedHome) return@count false
            val tabs=layout.tabs.map { (id,label) -> nodes.singleOrNull {
                it.id=="${frame.packageName}:id/$id" && it.description==label && it.clickable } }
            tabs.all { it!=null } && (!layout.avatarRequired || nodes.any {
                it.id=="${frame.packageName}:id/user_avatar" && it.description.endsWith(" profile") }) && (!layout.coherentSelectedHome ||
                (fields.size==1 && tabs.first()!!.selected && tabs.drop(1).none { it!!.selected } &&
                    tabs.first()!!.parent!=null && tabs.map { it!!.parent }.distinct().size==1)) &&
                nodes.any { it.id=="${frame.packageName}:id/${layout.action}" && it.clickable && it.description.startsWith("Like video ") } &&
                nodes.any { it.id=="${frame.packageName}:id/${layout.action}" && it.clickable && it.description.startsWith("Share video ") } &&
                nodes.any { it.id=="${frame.packageName}:id/${layout.sound}" && it.description.startsWith("Sound: ") }
        }==1
    }
}
