package co.sanaa.agent.actions

/** Open the captured result's video card, rather than its expandable caption. */
internal object TikTokSearchResultCard {
    data class Candidate(val control:TikTokSoundSelection.Node,val caption:String,val creator:String)

    private fun creatorId(row:TikTokSoundSelection.Node) = when(row.id.substringAfter(":id/")) {
        "vqi" -> "bgj"
        "vq3", "vss" -> "bir"
        "vv9" -> "bo8"
        "vtt" -> "br7"
        "x5g" -> "d41"
        else -> null
    }

    fun select(
        frame: TikTokSoundSelection.Frame?,
        query: String,
        visitedCaptions: Set<String> = emptySet(),
        acceptCreator: (String) -> Boolean = { true },
    ): Candidate? {
        if(frame==null)return null
        for(caption in frame.nodes.filter {frame.usable(it) && it.id=="${frame.packageName}:id/desc" && it.text.length>=20}) {
            if (co.sanaa.agent.core.ContentHashing.normalize(caption.text) in visitedCaptions) continue
            val row=control(frame,query,caption.text) ?: continue
            val creatorId=creatorId(row) ?: continue
            val creator=frame.nodes.singleOrNull {frame.usable(it) && frame.inside(it,row) &&
                it.id=="${frame.packageName}:id/$creatorId" && it.text.isNotBlank()}?.text ?: continue
            if(acceptCreator(creator))return Candidate(row,caption.text,creator)
        }
        return null
    }

    fun control(frame: TikTokSoundSelection.Frame?, query: String, caption: String): TikTokSoundSelection.Node? {
        if(frame?.packageName!=TikTokSoundSelection.PACKAGE || query.isBlank() || caption.length<20) return null
        val nodes=frame.nodes.filter(frame::usable)
        val fields=nodes.filter{it.editable}.map{TikTokSearchNavigation.Field(it.id,it.text,it.description,false,it.packageName,it.windowId,it.bounds)}
        if(fields.singleOrNull()?.text!=query || !TikTokSearchNavigation.canLeave(frame,fields)) return null
        // The results grid may contain a second Users section. Require all
        // three tabs exactly once in the header, never in the body or suggestions.
        val headerBottom = frame.bounds.top + (frame.bounds.bottom-frame.bounds.top)/4
        if (nodes.any { it.id == "${frame.packageName}:id/tv_search_textview" } ||
            listOf("Top","Videos","Users").any { tab -> nodes.count {
                it.text.trim() == tab && it.bounds.top >= fields.single().bounds.bottom && it.bounds.bottom <= headerBottom
            } != 1 }) return null
        val text=nodes.singleOrNull{it.id=="${frame.packageName}:id/desc" && it.text==caption} ?: return null
        var ancestor=frame.parent(text)
        repeat(12) {
            val row=ancestor ?: return null
            val creatorId=creatorId(row)
            if(creatorId!=null) {
                // TPS450M results have individual nested buttons. Only the
                // enclosing public video cell under the observed grid can open.
                if (creatorId=="br7" || creatorId=="d41") {
                    val (queryId,gridId)=if(creatorId=="d41") "jen" to "ovp" else "i3_" to "njx"
                    val grid=frame.parent(row) ?: return null
                    if (fields.single().id!="${frame.packageName}:id/$queryId" ||
                        grid.id!="${frame.packageName}:id/$gridId" || grid.className!="android.widget.GridView" ||
                        !frame.usable(grid) || !grid.bounds.contains(row.bounds) ||
                        row.className!="android.widget.FrameLayout" || text.className!="android.widget.Button")return null
                }
                if(!frame.usable(row) || !row.clickable || !row.bounds.contains(text.bounds) ||
                    nodes.count{it.id==row.id && it.bounds==row.bounds}!=1 ||
                    row.bounds.top<=fields.single().bounds.bottom ||
                    nodes.count{frame.inside(it,row) && it.id=="${frame.packageName}:id/desc"}!=1 ||
                    nodes.count{frame.inside(it,row) && it.id=="${frame.packageName}:id/$creatorId" && it.text.isNotBlank()}!=1)
                    return null
                return row
            }
            ancestor=frame.parent(row)
        }
        return null
    }

    fun rebind(frame:TikTokSoundSelection.Frame,query:String,selected:Candidate):TikTokSoundSelection.Node? {
        val row=control(frame,query,selected.caption) ?: return null
        if(row!=selected.control)return null
        val creator=creatorId(row) ?: return null
        return row.takeIf { frame.nodes.singleOrNull { node -> frame.usable(node) && frame.inside(node,row) &&
            node.id=="${frame.packageName}:id/$creator" && node.text.isNotBlank() }?.text==selected.creator }
    }

    /** Observed results lists; scrolling is reading, never result selection. */
    fun scroll(frame:TikTokSoundSelection.Frame?,query:String):TikTokSoundSelection.Node? {
        if(frame?.packageName!=TikTokSoundSelection.PACKAGE || query.isBlank())return null
        val nodes=frame.nodes.filter(frame::usable)
        val fields=nodes.filter {it.editable}.map {TikTokSearchNavigation.Field(it.id,it.text,it.description,false,it.packageName,it.windowId,it.bounds)}
        if(fields.singleOrNull()?.text!=query || !TikTokSearchNavigation.canLeave(frame,fields))return null
        return nodes.singleOrNull { it.id in setOf("${frame.packageName}:id/nji","${frame.packageName}:id/njm", "${frame.packageName}:id/njx", "${frame.packageName}:id/ovp") && it.className=="android.widget.GridView" &&
            (!it.id.endsWith("/ovp") || fields.single().id=="${frame.packageName}:id/jen") &&
            (!it.id.endsWith("/njx") || fields.single().id=="${frame.packageName}:id/i3_") &&
            it.bounds.top>fields.single().bounds.bottom && it.bounds.bottom-it.bounds.top>=400 }
    }
}
