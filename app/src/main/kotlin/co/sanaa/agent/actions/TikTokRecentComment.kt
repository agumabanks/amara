package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing

/** Read-only author locator on the observed phone and tablet comment sheets. */
internal object TikTokRecentComment {
    private const val P = TikTokSoundSelection.PACKAGE
    private val age = Regex("just now|(?:[0-9]|[1-5][0-9])s(?: ago)?|1m(?: ago)?|1 min ago", RegexOption.IGNORE_CASE)

    fun author(frame: TikTokSoundSelection.Frame, window: Int, response: String,
               placeholder: Boolean): TikTokSoundSelection.Node? {
        if (window < 0 || frame.windowId != window || response.isBlank() || !placeholder ||
            TikTokCommentSheetReturn.close(frame, placeholder) == null) return null
        val visible = frame.nodes.filter { it.visible }
        val tablet=visible.any { it.editable && it.id==TikTokCommentSheetReturn.TABLET_EDITOR }
        fun id(oppo:String,tps:String)="$P:id/"+if(tablet)tps else oppo
        val text = visible.singleOrNull { it.id == id("fbx","fcn") &&
            ContentHashing.normalize(it.text) == ContentHashing.normalize(response) }
            ?.takeIf { frame.usable(it) && !it.editable } ?: return null
        val row = frame.parent(text)?.takeIf { it.id == id("f9z","f_p") && frame.usable(it) &&
            it.bounds.contains(text.bounds) && frame.inside(text,it) } ?: return null
        val editor = visible.singleOrNull { it.editable } ?: return null
        val header = visible.singleOrNull { it.id == id("eu5","eut") } ?: return null
        if (row.bounds.top < header.bounds.bottom || row.bounds.bottom > editor.bounds.top ||
            visible.none { it.id == id("ofm","ofq") && frame.usable(it) && frame.inside(row,it) &&
                frame.inside(editor,it) && it.bounds.contains(row.bounds) }) return null
        val fields = visible.filter { frame.inside(it,row) }
        if (fields.count { it.id == id("fbx","fcn") } != 1 ||
            fields.any { it.text.trim().lowercase() in setOf("sending", "failed", "retry", "pending", "send failed") }) return null
        val time = fields.singleOrNull { it.id == id("ew6","ewt") } ?: return null
        if (!frame.usable(time) || !age.matches(time.text.trim()) || !row.bounds.contains(time.bounds) ||
            time.bounds.top < text.bounds.bottom) return null
        return fields.singleOrNull { it.id == "$P:id/title" }?.takeIf {
            it.parent == row.path && frame.usable(it) && it.clickable && it.text.isNotBlank() &&
                row.bounds.contains(it.bounds) && it.bounds.bottom <= text.bounds.top
        }
    }
}
