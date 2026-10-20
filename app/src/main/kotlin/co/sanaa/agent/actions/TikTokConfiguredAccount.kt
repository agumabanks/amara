package co.sanaa.agent.actions

/** Restores only the existing shop-bound destination. Never adopts the active account,
 * signs in, adds an account, edits settings, or runs during receipt verification. */
internal object TikTokConfiguredAccount {
    private fun label(n:TikTokSoundSelection.Node)=n.text.ifBlank {n.description}.trim()
    fun valid(handle:String)=handle.matches(Regex("@[A-Za-z0-9._]{2,40}"))
    fun safe(frame:TikTokSoundSelection.Frame?):Boolean=frame!=null &&
        frame.packageName==TikTokSoundSelection.PACKAGE && frame.windowId>=0 && frame.bounds.valid &&
        frame.nodes.filter(frame::usable).none { it.editable ||
            label(it).lowercase() in setOf("post","next","send","save draft","discard","log in","sign in","password") ||
            PostingAccountWarning.reason(listOf(label(it)))!=null ||
            co.sanaa.agent.core.ProtectedScreenClassifier.classify(listOf(label(it)))!=null }
    fun menu(frame:TikTokSoundSelection.Frame?):TikTokSoundSelection.Node? {
        if(!safe(frame))return null
        val f=frame!!;val nodes=f.nodes.filter(f::usable)
        if(nodes.count {it.id in TikTokProfileTab.OBSERVED_IDS && it.selected && it.clickable && label(it)=="Profile"}!=1 ||
            !co.sanaa.agent.core.social.TikTokProfileIdentity.hasOwnerControls(nodes.map(::label)))return null
        val followers=nodes.singleOrNull {label(it)=="Followers"} ?: return null
        if(nodes.count {label(it).matches(Regex("@[A-Za-z0-9._]{2,40}")) &&
                it.bounds.bottom<=followers.bounds.top && it.bounds.bottom<=f.bounds.top+(f.bounds.bottom-f.bounds.top)/3}!=1)return null
        return exactControl(frame,setOf("Profile menu"))?.takeIf {
            it.bounds.bottom<=frame.bounds.top+(frame.bounds.bottom-frame.bounds.top)/5 }
    }
    fun exactControl(frame:TikTokSoundSelection.Frame,labels:Set<String>):TikTokSoundSelection.Node? {
        if(!safe(frame))return null
        val candidates=frame.nodes.filter(frame::usable).filter { label(it) in labels }
        val actions=candidates.mapNotNull(frame::action).distinctBy {it.path}
        return actions.singleOrNull()?.takeIf { node ->
            node.bounds.bottom-node.bounds.top<=(frame.bounds.bottom-frame.bounds.top)/5 &&
                frame.nodes.filter {frame.usable(it) && frame.inside(it,node)}.none {
                    label(it) in setOf("Add account","Log out","Manage account","Delete account") } }
    }
    fun picker(frame:TikTokSoundSelection.Frame?,expected:String):TikTokSoundSelection.Node? {
        if(!safe(frame) || !valid(expected))return null
        val f=frame!!;val nodes=f.nodes.filter(f::usable);val labels=nodes.map(::label)
        if(labels.none {it in setOf("Switch account","Switch accounts")} || "Add account" !in labels)return null
        val wanted=expected.removePrefix("@")
        val targets=nodes.filter {label(it).removePrefix("@").equals(wanted,true)}
        val actions=targets.mapNotNull(f::action).distinctBy {it.path}
        val row=actions.singleOrNull() ?: return null
        val rowLabels=nodes.filter {f.inside(it,row)}.map(::label).filter(String::isNotBlank)
        if(row.bounds.bottom-row.bounds.top>(f.bounds.bottom-f.bounds.top)/5 ||
            rowLabels.any {it in setOf("Add account","Switch account","Switch accounts","Log out","Manage account","Delete account")} ||
            rowLabels.any {it.startsWith("@") && !it.removePrefix("@").equals(wanted,true)})return null
        return row
    }
}

/** Bounded native account restoration; the observation after the click is authority. */
internal suspend fun restoreConfiguredTikTokAccount(expected:String,permitted:()->Boolean,
    observe:suspend ()->String?,switchOnce:suspend ()->Boolean):String? {
    if(!TikTokConfiguredAccount.valid(expected) || !permitted())return null
    val original=observe() ?: return null
    if(!permitted())return null
    if(original.equals(expected,true))return original
    if(!permitted() || !switchOnce() || !permitted())return null
    return observe()?.takeIf {it.equals(expected,true) && permitted()}
}
