package co.sanaa.agent.actions

/** Specific observed comment controls take precedence over an inline prompt.
 * A generic touch area is only usable when its own text says Add comment. */
internal object TikTokCommentEntryChoice {
    val OBSERVED_BUTTON_IDS = setOf("eq2", "eqn")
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
    fun observedCommentButton(id: String, className: String, description: String): Boolean =
        OBSERVED_BUTTON_IDS.any { id == "${TikTokSoundSelection.PACKAGE}:id/$it" } && className == "android.widget.Button" &&
            Regex("^Read or add comments\\. [0-9,]+ comments$", RegexOption.IGNORE_CASE).matches(description.trim())
}
