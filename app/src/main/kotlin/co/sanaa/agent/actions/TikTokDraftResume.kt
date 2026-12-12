package co.sanaa.agent.actions

/** Exact observed non-publication recovery; never selects Edit or a publishing control. */
internal object TikTokDraftResume {
    const val PROMPT = "Continue editing this post?"
    const val OWNER_MESSAGE = "A TikTok draft is open. Save it in TikTok to continue."

    // A single observation of this overlay is only enough to report it.
    // Preservation also needs two stable foreground observations.
    private val current = Triple("ur3", "vci", "uqz")
    private val established = listOf(
        Triple("umo", "v9g", "umk"),
        Triple("uk0", "v6l", "ujw"),
        Triple("uka", "v6p", "uk7"),
    )

    fun save(frame: TikTokSoundSelection.Frame?): TikTokSoundSelection.Node? = match(frame, established)

    fun preserveCandidate(frame: TikTokSoundSelection.Frame?): TikTokSoundSelection.Node? {
        if (frame == null || frame.windowId < 0) return null
        val candidate = match(frame, established + current) ?: return null
        if (candidate.id != "${frame.packageName}:id/${current.second}") return candidate
        val visible = frame.nodes.filter { it.visible }
        if (visible.any { it.editable || it.description.trim() in setOf("Post","Send","Discard","Your Story","Next") ||
                it.text.trim() in setOf("Post","Send","Discard","Your Story","Next") }) return null
        if (visible.count { it.text.trim() == "Save draft" } != 1 ||
            visible.count { it.text.trim() == PROMPT } != 1 || visible.count { it.text.trim() == "Edit" } != 1) return null
        val edit = visible.single { it.text.trim() == "Edit" }
        val title = visible.single { it.text.trim() == PROMPT }
        if (!edit.clickable || title.clickable || title.bounds.bottom > minOf(edit.bounds.top, candidate.bounds.top) ||
            candidate.bounds.left < edit.bounds.right && edit.bounds.left < candidate.bounds.right &&
            candidate.bounds.top < edit.bounds.bottom && edit.bounds.top < candidate.bounds.bottom) return null
        return candidate
    }

    /** OPPO puts the resume prompt in an attached, non-focused application
     * window. The owner app must still be active and directly own that window. */
    fun attached(app:Int, popup:Int, parent:Int?, active:Boolean, focused:Boolean,
                 above:Boolean, directChildren:List<Int>, upperWindows:List<Int>):Boolean =
        app>=0 && popup>=0 && app!=popup && parent==app && active && focused && above &&
            directChildren.singleOrNull()==popup && upperWindows.singleOrNull()==popup

    fun stableSave(before: TikTokSoundSelection.Frame, after: TikTokSoundSelection.Frame): TikTokSoundSelection.Node? {
        if (!before.sameWindow(after)) return null
        val original = preserveCandidate(before) ?: return null
        val controls = setOf(PROMPT, "Edit", "Save draft")
        fun roles(frame: TikTokSoundSelection.Frame) = frame.nodes.filter { frame.usable(it) && it.text in controls }
        if (roles(before) != roles(after)) return null
        return preserveCandidate(after)?.takeIf { it == original }
    }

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
