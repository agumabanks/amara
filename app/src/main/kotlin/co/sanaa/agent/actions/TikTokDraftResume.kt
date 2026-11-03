package co.sanaa.agent.actions

/** Exact observed non-publication recovery; never selects Edit or a publishing control. */
internal object TikTokDraftResume {
    fun save(frame: TikTokSoundSelection.Frame?): TikTokSoundSelection.Node? {
        val pkg=TikTokSoundSelection.PACKAGE
        if(frame?.packageName!=pkg) return null
        val nodes=frame.nodes.filter(frame::usable)
        if(nodes.any { it.editable || it.text.trim() in setOf("Post","Send","Your Story","Discard") }) return null
        // Keep each captured version coherent; mixing controls from different
        // layouts could bind an unrelated editor or a recycled node.
        val layouts = listOf(
            Triple("umo", "v9g", "umk"),
            Triple("uk0", "v6l", "ujw"),
            Triple("uka", "v6p", "uk7"),
        )
        val matches = layouts.mapNotNull { (title, save, edit) ->
            if (nodes.count { it.id=="$pkg:id/$title" && it.text=="Continue editing this post?" }!=1 ||
                nodes.count { it.id=="$pkg:id/$edit" && it.text=="Edit" }!=1) return@mapNotNull null
            nodes.singleOrNull { it.id=="$pkg:id/$save" && it.text=="Save draft" && it.clickable }
        }
        return matches.singleOrNull()
    }
}
