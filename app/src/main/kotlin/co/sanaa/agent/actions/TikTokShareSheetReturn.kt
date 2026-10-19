package co.sanaa.agent.actions

import co.sanaa.agent.core.ProtectedScreenClassifier

/** Captured read-only share sheet. No share recipient or publishing control is eligible. */
internal object TikTokShareSheetReturn {
    private const val PACKAGE = TikTokSoundSelection.PACKAGE

    fun close(frame: TikTokSoundSelection.Frame?): TikTokSoundSelection.Node? {
        if (frame?.packageName != PACKAGE || frame.windowId < 0) return null
        val visible = frame.nodes.filter { it.visible }
        val labels = visible.flatMap { listOf(it.text, it.description) }
        if (PostingAccountWarning.reason(labels) != null ||
            ProtectedScreenClassifier.classify(labels) != null || visible.any { it.editable }) return null
        val sheet = visible.singleOrNull { it.id == "$PACKAGE:id/g1z" &&
            it.description == "Bottom sheet" }?.takeIf(frame::usable) ?: return null
        val header = visible.singleOrNull { it.id == "$PACKAGE:id/uv5" && frame.inside(it, sheet) }
            ?.takeIf { frame.usable(it) && sheet.bounds.contains(it.bounds) } ?: return null
        val title = visible.singleOrNull { it.id == "$PACKAGE:id/tv_title" &&
            it.text == "Send to" && frame.inside(it, header) }
            ?.takeIf { frame.usable(it) && header.bounds.contains(it.bounds) } ?: return null
        if (listOf("Repost", "Copy link").any { wanted -> visible.none {
                frame.usable(it) && frame.inside(it, sheet) && it.text == wanted
            } }) return null
        return visible.singleOrNull { it.id == "$PACKAGE:id/m0k" && it.parent == header.path }
            ?.takeIf {
                frame.usable(it) && it.clickable && it.className == "android.widget.ImageView" &&
                    it.text.isBlank() && it.description.isBlank() && header.bounds.contains(it.bounds) &&
                    it.bounds.top >= title.bounds.top - (it.bounds.bottom - it.bounds.top) &&
                    it.bounds.left >= header.bounds.left + (header.bounds.right - header.bounds.left) * 3 / 4
            }
    }
}
