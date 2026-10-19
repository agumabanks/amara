package co.sanaa.agent.actions

/** Specific observed comment controls take precedence over an inline prompt.
 * A generic touch area is only usable when its own text says Add comment. */
internal object TikTokCommentEntryChoice {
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
}
