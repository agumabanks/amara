package co.sanaa.agent.actions

/** Open the captured result's video card, rather than its expandable caption. */
internal object TikTokSearchResultCard {
    fun control(frame: TikTokSoundSelection.Frame?, query: String, caption: String): TikTokSoundSelection.Node? {
        if(frame?.packageName!=TikTokSoundSelection.PACKAGE || query.isBlank() || caption.length<20) return null
        val nodes=frame.nodes.filter(frame::usable)
        val fields=nodes.filter{it.editable}.map{TikTokSearchNavigation.Field(it.id,it.text,it.description,false,it.packageName,it.windowId,it.bounds)}
        if(fields.singleOrNull()?.text!=query || !TikTokSearchNavigation.canLeave(frame,fields)) return null
        if(listOf("Top","Videos","Users").any{tab->nodes.count{it.text.trim()==tab}!=1}) return null
        val text=nodes.singleOrNull{it.id=="${frame.packageName}:id/desc" && it.text==caption} ?: return null
        var ancestor=frame.parent(text)
        repeat(12) {
            val row=ancestor ?: return null
            if(row.id=="${frame.packageName}:id/vqi") {
                if(!frame.usable(row) || !row.clickable || !row.bounds.contains(text.bounds) ||
                    nodes.count{it.id==row.id && it.bounds==row.bounds}!=1 ||
                    row.bounds.top<=fields.single().bounds.bottom ||
                    nodes.count{frame.inside(it,row) && it.id=="${frame.packageName}:id/desc"}!=1 ||
                    nodes.count{frame.inside(it,row) && it.id=="${frame.packageName}:id/bgj" && it.text.isNotBlank()}!=1)
                    return null
                return row
            }
            ancestor=frame.parent(row)
        }
        return null
    }
}
