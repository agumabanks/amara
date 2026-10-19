package co.sanaa.agent.actions

internal object WhatsAppComposerDraft {
    fun isEmpty(text: String, showingHint: Boolean, hint: String, voiceVisible: Boolean, sendVisible: Boolean): Boolean =
        text.isBlank() || showingHint || (!sendVisible && voiceVisible &&
            (text == hint && hint.isNotBlank() || text == "Message"))
}
