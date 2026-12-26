package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing

/** Read-only author locator on the observed phone and tablet comment sheets. */
internal object TikTokRecentComment {
    private const val P = TikTokSoundSelection.PACKAGE
    private val age = Regex("just now|(?:[0-9]|[1-5][0-9])s(?: ago)?|1m(?: ago)?|1 min ago", RegexOption.IGNORE_CASE)
    private val unsettled = Regex("""\b(?:sending|failed|retry|pending|couldn't send|not posted|not sent)\b""", RegexOption.IGNORE_CASE)
    internal fun pending(labels: List<String>) = labels.any(unsettled::containsMatchIn)
    private data class Layout(val body: String, val row: String, val header: String, val panel: String, val time: String)
    private val phone = Layout("go7", "glc", "y4x", "k5d", "g9j")
    private val tablet = Layout("fcn", "f_p", "eut", "ofq", "ewt")
    private val earlier = Layout("fbx", "f9z", "eu5", "ofm", "ew6")
    val bodyIds = listOf(phone, tablet, earlier).map { it.body }
    private val allBodies = (bodyIds + TikTokSocialControls.ids("f15")).map { "$P:id/$it" }.toSet()

    /** A modal sheet hides post metadata on both phones. Any exposed post
     * must still agree. Missing fields are never positive evidence for verification. */
    fun conflicts(frame: TikTokSoundSelection.Frame, creator: String, caption: String): Boolean {
        val panels = frame.nodes.filter { it.visible && it.id in setOf("$P:id/k5d", "$P:id/ofq", "$P:id/ofm") }
        val outside = frame.nodes.filter { node -> node.visible && node.text.isNotBlank() &&
            panels.none { frame.inside(node, it) } }
        fun values(id: String): List<String> {
            val ids = TikTokSocialControls.ids(id)
            return outside.filter { it.id.startsWith("$P:id/") && it.id.substringAfter(":id/") in ids }
                .map { it.text.trim() }.distinct()
        }
        val creators = values("user_name") + values("k2w") + values("title")
        if (creators.any { it != creator }) return true
        if (listOf("efv", "desc", "skr").all { values(it).isEmpty() }) return false
        return TikTokSocialText.caption(::values) != caption
    }

    fun author(frame: TikTokSoundSelection.Frame, window: Int, response: String,
               placeholder: Boolean): TikTokSoundSelection.Node? {
        if (window < 0 || frame.windowId != window || response.isBlank() || !placeholder ||
            TikTokCommentSheetReturn.close(frame, placeholder) == null) return null
        val visible = frame.nodes.filter { it.visible }
        val editor = visible.singleOrNull { it.editable } ?: return null
        val layout = when (editor.id) {
            TikTokCommentSheetReturn.TABLET_EDITOR -> tablet
            TikTokPhotoCommentComposer.PHONE_EDITOR -> phone
            "$P:id/erj" -> earlier
            else -> return null
        }
        val wanted = ContentHashing.normalize(response)
        val text = visible.singleOrNull { it.id in allBodies && ContentHashing.normalize(it.text) == wanted }
            ?.takeIf { it.id == "$P:id/${layout.body}" && it.text == response && frame.usable(it) && !it.editable } ?: return null
        val row = frame.parent(text)?.takeIf { it.id == "$P:id/${layout.row}" && frame.usable(it) &&
            it.bounds.contains(text.bounds) && frame.inside(text,it) } ?: return null
        val header = visible.singleOrNull { it.id == "$P:id/${layout.header}" } ?: return null
        if (!frame.usable(header) || row.bounds.top < header.bounds.bottom || row.bounds.bottom > editor.bounds.top ||
            visible.none { it.id == "$P:id/${layout.panel}" && frame.usable(it) && frame.inside(row,it) &&
                frame.inside(editor,it) && it.bounds.contains(row.bounds) && (layout == earlier || frame.inside(header,it)) }) return null
        val fields = visible.filter { frame.inside(it,row) }
        if (fields.count { it.id in allBodies } != 1 || fields.any { pending(listOf(it.text, it.description)) }) return null
        val time = fields.singleOrNull { it.id == "$P:id/${layout.time}" } ?: return null
        if (!frame.usable(time) || !age.matches(time.text.trim()) || !row.bounds.contains(time.bounds) ||
            time.bounds.top < text.bounds.bottom) return null
        if (layout == phone) {
            // g3s overlaps the top of the first row. The count inside y4y marks
            // the actual start of the list. Only a top-level row can be ours.
            val metadata = frame.parent(time) ?: return null
            val item = frame.parent(row) ?: return null
            val list = frame.parent(item) ?: return null
            if (metadata.id != "$P:id/g9m" || metadata.parent != row.path ||
                !metadata.bounds.contains(time.bounds) || item.id != "$P:id/ogh" ||
                list.id != "$P:id/vnu" || !list.bounds.contains(item.bounds) || !item.bounds.contains(row.bounds) ||
                listOf(metadata,item,list).any { !frame.usable(it) } ||
                frame.parent(header)?.id != "$P:id/y4y" || !TikTokCommentEntryChoice.visibleCommentCount(header.text)) return null
        }
        return fields.singleOrNull { it.id == "$P:id/title" }?.takeIf {
            it.parent == row.path && frame.usable(it) && it.clickable && it.text.isNotBlank() &&
                row.bounds.contains(it.bounds) && it.bounds.bottom <= text.bounds.top
        }
    }
}
