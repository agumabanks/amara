package co.sanaa.agent.actions

/** Specific observed comment controls take precedence over an inline prompt.
 * A generic touch area is only usable when its own text says Add comment. */
internal object TikTokCommentEntryChoice {
    val OBSERVED_BUTTON_IDS = setOf("eq2", "eqn", "ex0", "exn", "g_d")
    enum class Choice { SPECIFIC, INLINE, NONE }
    fun choose(specificCount: Int, inlineCommentCount: Int): Choice = when {
        specificCount == 1 -> Choice.SPECIFIC
        specificCount > 1 -> Choice.NONE
        inlineCommentCount == 1 -> Choice.INLINE
        else -> Choice.NONE
    }
    fun inlineCommentLabel(labels: List<String>): Boolean = labels.any {
        it.trim().trimEnd('.', '…').lowercase() in setOf("add comment", "add a comment")
    }
    private val commentButtonLabel = Regex(
        """Read or add comments(?:[.,:]\s*(?:no|Add 1st|[0-9]+(?:[.,\s][0-9]+)*[KMB]?)\s+comments?)?[.]?""",
        RegexOption.IGNORE_CASE,
    )
    private val sheetCountLabel = Regex("""(?:no|Add 1st|[0-9]+(?:[.,\s][0-9]+)*[KMB]?)\s+comments?""", RegexOption.IGNORE_CASE)

    fun visibleCommentCount(text: String): Boolean =
        sheetCountLabel.matches(text.replace(Regex("""\p{Cf}"""), "").replace(' ', ' ').replace(' ', ' ').trim())

    /** OPPO sometimes opens the comments list without its keyboard. Only the empty
     * reader, its count and its own Close control can authorize a single focus click.
     * The keyboard and Send control must still be bound independently afterward. */
    fun phoneSheet(frame: TikTokSoundSelection.Frame, hint: Boolean): TikTokSoundSelection.Node? {
        val p = TikTokSoundSelection.PACKAGE
        val close = TikTokCommentSheetReturn.close(frame, hint) ?: return null
        val editor = frame.nodes.singleOrNull { it.visible && it.editable } ?: return null
        if (!hint || editor.id != TikTokPhotoCommentComposer.PHONE_EDITOR || !editor.clickable ||
            close.id != "$p:id/ddr" || frame.nodes.any { it.visible &&
                (it.id == "$p:id/jjo" || it.id == "$p:id/elo" || it.className.endsWith("Dialog") ||
                    listOf(it.text, it.description, it.clickLabel).any { value ->
                        val label = value.trim().lowercase()
                        label.startsWith("reply to ") || label.startsWith("replying to ") ||
                            label in setOf("send", "send comment", "post comment", "post", "next", "discard", "save draft")
                    }) }) return null
        val sheet = frame.parent(close)?.let(frame::parent) ?: return null
        val count = frame.visible("$p:id/y4x").singleOrNull() ?: return null
        val title = frame.parent(count) ?: return null
        val footer = frame.parent(editor) ?: return null
        if (count.className != "android.widget.TextView" || !visibleCommentCount(count.text) ||
            title.id != "$p:id/y4y" || !title.bounds.contains(count.bounds) ||
            !footer.bounds.contains(editor.bounds) || count.bounds.bottom > footer.bounds.top ||
            listOf(count, title, footer).any { !frame.usable(it) || !frame.inside(it, sheet) ||
                !sheet.bounds.contains(it.bounds) }) return null
        return editor
    }

    /** This permits focus only. A passive footer in a video is not a sheet. */
    fun tabletSheet(frame:TikTokSoundSelection.Frame, hint:Boolean):TikTokSoundSelection.Node? {
        val pkg=TikTokSoundSelection.PACKAGE
        if(!hint || frame.packageName!=pkg || frame.windowId<0 || frame.nodes.any { it.visible &&
            (it.className.endsWith("Dialog") || it.description.startsWith("Reply to") ||
                it.text.trim() in setOf("Discard","Post","Next","Save draft")) })return null
        val editor=frame.nodes.singleOrNull { it.visible && it.editable } ?: return null
        if(!frame.usable(editor) || !editor.clickable || editor.id!="$pkg:id/es8" ||
            editor.className!="android.widget.EditText" || editor.text !in setOf("","Add comment...") ||
            frame.parent(editor)?.id!="$pkg:id/es6")return null
        // A bare title is insufficient on its own. Require the complete empty
        // reader proof, including the matching Close, before allowing focus.
        if (frame.nodes.any { it.visible && it.id=="$pkg:id/wtx" && it.text.trim()=="Comments" })
            return editor.takeIf { TikTokCommentSheetReturn.close(frame,hint)!=null }
        val header=frame.nodes.singleOrNull { frame.usable(it) && it.className=="android.widget.TextView" &&
            it.id.startsWith("$pkg:id/") && !it.clickable && visibleCommentCount(it.text) &&
            it.bounds.bottom<=editor.bounds.top } ?: return null
        val panel=frame.nodes.any { frame.usable(it) && it.parent!=null && it.id.startsWith("$pkg:id/") &&
            frame.inside(editor,it) && frame.inside(header,it) && it.bounds.contains(header.bounds) &&
            it.bounds.contains(editor.bounds) && it.bounds.top>frame.bounds.top }
        return editor.takeIf { panel }
    }

    fun observedCommentButton(id: String, className: String, description: String): Boolean =
        OBSERVED_BUTTON_IDS.any { id == "${TikTokSoundSelection.PACKAGE}:id/$it" } &&
            className == "android.widget.Button" &&
            commentButtonLabel.matches(description.trim().replace(' ', ' ').replace(' ', ' '))
}
