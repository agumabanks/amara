package co.sanaa.agent.actions

/** OPPO's ordinary comments panel, captured on 31 October; typed replies stay held. */
internal object TikTokCurrentCommentSheetReturn {
    private const val P=TikTokSoundSelection.PACKAGE
    fun close(frame:TikTokSoundSelection.Frame,placeholderShown:Boolean):TikTokSoundSelection.Node? {
        val nodes=frame.nodes.filter(frame::usable)
        val editor=frame.nodes.filter { it.visible && it.editable }.singleOrNull()?.takeIf {
            frame.usable(it) && it.id=="$P:id/ekm" && it.className=="android.widget.EditText" &&
                (it.text.isBlank() || it.text=="Add comment..." && placeholderShown)
        } ?: return null
        val header=nodes.singleOrNull { it.id=="$P:id/wla" &&
            Regex("[0-9,]+ comments",RegexOption.IGNORE_CASE).matches(it.text.replace(Regex("\\p{Cf}"),"").trim()) } ?: return null
        val close=nodes.singleOrNull { it.id=="$P:id/bs_" && it.clickable &&
            it.className=="android.widget.ImageView" && it.text.isBlank() && it.description=="Close" } ?: return null
        val controls=frame.parent(close)?.takeIf { frame.usable(it) && it.id=="$P:id/ejk" && it.bounds.contains(close.bounds) } ?: return null
        val panel=frame.parent(controls)?.takeIf { frame.usable(it) && it.id=="$P:id/ilv" &&
            frame.bounds.contains(it.bounds) && it.bounds.contains(controls.bounds) } ?: return null
        return close.takeIf { frame.inside(header,panel) && frame.inside(editor,panel) &&
            panel.bounds.contains(header.bounds) && panel.bounds.contains(editor.bounds) &&
            header.bounds.bottom<editor.bounds.top && close.bounds.left>header.bounds.right &&
            close.bounds.top>=header.bounds.top && close.bounds.bottom<=header.bounds.bottom &&
            close.bounds.left>=panel.bounds.left+(panel.bounds.right-panel.bounds.left)*3/4 }
    }
}
