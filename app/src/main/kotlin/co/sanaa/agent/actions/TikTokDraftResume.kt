package co.sanaa.agent.actions

/** Exact observed non-publication recovery; never selects Edit or a publishing control. */
internal object TikTokDraftResume {
    fun save(frame: TikTokSoundSelection.Frame?): TikTokSoundSelection.Node? {
        val pkg=TikTokSoundSelection.PACKAGE
        if(frame?.packageName!=pkg) return null
        val nodes=frame.nodes.filter(frame::usable)
        if(nodes.any { it.editable || it.text.trim() in setOf("Post","Send","Your Story","Discard") }) return null
        if(nodes.count { it.id=="$pkg:id/umo" && it.text=="Continue editing this post?" }!=1 ||
            nodes.count { it.id=="$pkg:id/umk" && it.text=="Edit" }!=1) return null
        return nodes.singleOrNull { it.id=="$pkg:id/v9g" && it.text=="Save draft" && it.clickable }
    }
}
