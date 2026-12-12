package co.sanaa.agent.actions

/** Specific observed comment controls take precedence over an inline prompt.
 * A generic touch area is only usable when its own text says Add comment. */
internal object TikTokCommentEntryChoice {
    val OBSERVED_BUTTON_IDS = setOf("eq2", "eqn", "ex0", "exn")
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

    fun observedCommentButton(id: String, className: String, description: String): Boolean =
        OBSERVED_BUTTON_IDS.any { id == "${TikTokSoundSelection.PACKAGE}:id/$it" } &&
            className == "android.widget.Button" &&
            commentButtonLabel.matches(description.trim().replace(' ', ' ').replace(' ', ' '))
}
