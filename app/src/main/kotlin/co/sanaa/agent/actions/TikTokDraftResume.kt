package co.sanaa.agent.actions

/** Exact observed non-publication recovery; never selects Edit or a publishing control. */
internal object TikTokDraftResume {
    const val PROMPT = "Continue editing this post?"
    const val OWNER_MESSAGE = "A TikTok draft is open. Save it in TikTok to continue."

    // The current overlay has different controls. Recognize it for owner
    // review while keeping automatic recovery limited to its existing layouts.
    private val current = Triple("ur3", "vci", "uqz")
    private val established = listOf(
        Triple("umo", "v9g", "umk"),
        Triple("uk0", "v6l", "ujw"),
        Triple("uka", "v6p", "uk7"),
    )

    fun save(frame: TikTokSoundSelection.Frame?): TikTokSoundSelection.Node? = match(frame, established)

    fun needsOwner(frame: TikTokSoundSelection.Frame?): Boolean = match(frame, established + current) != null

    private fun match(frame: TikTokSoundSelection.Frame?, layouts: List<Triple<String, String, String>>): TikTokSoundSelection.Node? {
        val pkg = TikTokSoundSelection.PACKAGE
        if (frame?.packageName != pkg) return null
        val nodes = frame.nodes.filter(frame::usable)
        if (nodes.any { it.editable || it.text.trim() in setOf("Post", "Send", "Your Story", "Discard") }) return null
        val matches = layouts.mapNotNull { (title, save, edit) ->
            if (nodes.count { it.id=="$pkg:id/$title" && it.text==PROMPT }!=1 ||
                nodes.count { it.id=="$pkg:id/$edit" && it.text=="Edit" }!=1) return@mapNotNull null
            nodes.singleOrNull { it.id=="$pkg:id/$save" && it.text=="Save draft" && it.clickable }
        }
        return matches.singleOrNull()
    }
}
