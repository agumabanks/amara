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
    private fun tabletFeed(frame:TikTokSoundSelection.Frame,nodes:List<TikTokSoundSelection.Node>):Boolean {
        val p=frame.packageName+":id/"
        val edit=frame.nodes.singleOrNull { it.visible && it.editable } ?: return false
        if(!frame.usable(edit) || edit.id.isNotBlank() || edit.className!="android.widget.EditText" ||
            edit.text.isNotBlank() || edit.description.isNotBlank())return false
        val tabs=listOf("osc" to "Home","osb" to "Friends","os9" to "Create","osd" to "Inbox","ose" to "Profile")
            .map { (id,name) -> nodes.singleOrNull { it.id==p+id && it.description==name && it.clickable } ?: return false }
        val home=tabs.first()
        val selectedHome=home.selected && tabs.drop(1).none { it.selected }
        // Only this one blank, unfocused media overlay has already been
        // independently checked. No other editor may be ignored.
        val profileOverFeed=!home.selected && tabs.last().selected &&
            tabs.drop(1).dropLast(1).none { it.selected } && frame.nodes.none { it.visible &&
                it.id==p+"tgm" && it.text.startsWith("@") } &&
            TikTokAdaptiveNavigation.profileOverPublicVideo(frame.copy(nodes=frame.nodes-edit))
        if(home.parent==null || !(selectedHome || profileOverFeed) ||
            home.bounds.left!=frame.bounds.left || tabs.last().bounds.right!=frame.bounds.right ||
            home.bounds.top<frame.bounds.top+(frame.bounds.bottom-frame.bounds.top)*3/4 ||
            tabs.any { it.parent!=home.parent || it.bounds.top!=home.bounds.top || it.bounds.bottom!=home.bounds.bottom } ||
            tabs.zipWithNext().any { (a,b)->a.bounds.right!=b.bounds.left })return false
        val video=nodes.singleOrNull { it.id==p+"long_press_layout" && it.description=="Video" && it.clickable } ?: return false
        val icon=nodes.singleOrNull { it.id==p+"kfv" && it.clickable && it.className=="android.widget.ImageView" } ?: return false
        val view=frame.bounds
        val width=view.right-view.left
        return video.bounds.contains(edit.bounds) && edit.bounds.bottom<home.bounds.top &&
            edit.bounds.left>=view.left+width/3 && edit.bounds.right<=view.right-width/3 &&
            icon.bounds.left>=view.left+width*3/4 && icon.bounds.bottom<=view.top+(view.bottom-view.top)/6 &&
            nodes.count { it.id=="android:id/text1" && it.text=="For You" && it.selected }==1 &&
            nodes.count { it.id=="android:id/text1" && it.text=="Following" && !it.selected }==1 &&
            nodes.count { it.id==p+"user_avatar" && it.description.endsWith(" profile") }==1 &&
            nodes.count { it.id==p+"psc" && it.description.startsWith("Sound: ") }==1
    }
    // OPPO 48.2.4 exposes blank media overlays on the Home feed. Only permit
    // the public tab transition with the entire bottom bar and video present.
    private fun oppoFeed(frame:TikTokSoundSelection.Frame,nodes:List<TikTokSoundSelection.Node>,
                         fields:List<Field>):Boolean {
        val p=frame.packageName+":id/"
        if(fields.size !in 1..2 || fields.any { it.showingHint || it.text.isNotBlank() } ||
            frame.nodes.count { it.visible && it.editable }!=fields.size)return false
        val tabs=listOf("q3z" to "Home","q3y" to "Friends","q3v" to "Create","q40" to "Inbox","q41" to "Profile")
            .map { (id,name) -> nodes.singleOrNull { it.id==p+id && it.clickable &&
                it.text.ifBlank { it.description }==name } ?: return false }
        val home=tabs.first()
        if(!home.selected || tabs.drop(1).any { it.selected } || home.parent==null ||
            home.bounds.left!=frame.bounds.left || tabs.last().bounds.right!=frame.bounds.right ||
            home.bounds.top<frame.bounds.top+(frame.bounds.bottom-frame.bounds.top)*3/4 ||
            tabs.any { it.parent!=home.parent || it.bounds.top!=home.bounds.top || it.bounds.bottom!=home.bounds.bottom } ||
            tabs.zipWithNext().any { (a,b)->a.bounds.right!=b.bounds.left })return false
        val video=nodes.singleOrNull { it.id==p+"long_press_layout" && it.description=="Video" && it.clickable } ?: return false
        return nodes.filter { it.editable }.all { it.id.isEmpty() && it.text.isBlank() && it.description.isBlank() &&
            it.className=="android.widget.EditText" && video.bounds.contains(it.bounds) && it.bounds.bottom<=home.bounds.top } &&
            nodes.any { it.id==p+"gg9" && it.clickable && it.description.startsWith("Like video ") } &&
            nodes.any { it.id==p+"gg9" && it.clickable && it.description.startsWith("Share video ") } &&
            nodes.none { it.description=="Send" || it.text=="Send" || it.className.endsWith("Dialog") }
    }
    fun canLeave(frame:TikTokSoundSelection.Frame?, fields:List<Field>):Boolean {
        if(frame?.packageName!=TikTokSoundSelection.PACKAGE || frame.windowId<0 || fields.isEmpty()) return false
        val nodes=frame.nodes.filter(frame::usable)
        if(fields.any { it.id.isNotEmpty() || it.description.isNotEmpty() || it.focused ||
                (it.text.isNotEmpty() && (!it.showingHint || it.text !in setOf("Add comment","Add comment..."))) ||
                it.packageName!=frame.packageName || it.windowId!=frame.windowId || !frame.bounds.contains(it.bounds) }) return false
        // Fields and frame are read separately. A recycled editor at the same
        // coordinates may now contain a draft, or belong to a different window.
        val editable=frame.nodes.filter { it.visible && it.editable }
        if(editable.size!=fields.size || editable.map { it.bounds }.distinct().size!=editable.size)return false
        for(node in editable) {
            val field=fields.singleOrNull { it.bounds==node.bounds } ?: return false
            if(!frame.usable(node) || node.id!=field.id || node.text!=field.text ||
                node.description!=field.description)return false
        }
        val controls=setOf("Post","Next","Your Story","Save draft","Discard","Send")
        if(frame.nodes.any { it.visible && (it.text.trim() in controls || it.description.trim() in controls ||
                it.className.endsWith("Dialog")) })return false
        if(!nodes.any { it.id=="${frame.packageName}:id/long_press_layout" && it.description=="Video" } ||
            !nodes.any { it.id=="${frame.packageName}:id/title" && it.text.isNotBlank() }) return false
        if(oppoFeed(frame,nodes,fields))return true
        // TPS450M photo feed at 01:15 on 13 December. The empty overlay sits
        // inside the media, with the five public tabs in one row below it.
        if(fields.size==1 && !fields.single().showingHint && tabletFeed(frame,nodes))return true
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
