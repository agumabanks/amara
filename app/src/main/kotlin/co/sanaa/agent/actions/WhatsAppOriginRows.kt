package co.sanaa.agent.actions

/** Only message-body surfaces observed on the OPPO; never quoted text or controls. */
internal object WhatsAppOriginRows {
    val ids = listOf("com.whatsapp:id/message_text", "com.whatsapp:id/bottom_message", "com.whatsapp:id/media_container")
    fun body(id: String?, text: String?, description: String?): String = when (id) {
        ids[0], ids[1] -> text.orEmpty()
        ids[2] -> description.orEmpty().takeIf { value ->
            // Reactions are exposed as emoji descriptions. Reject prose such as
            // “Enlarge photo” and any alphanumeric accessibility control label.
            value.isNotBlank() && value.codePoints().anyMatch { it >= 0x2600 } &&
                value.codePoints().noneMatch { Character.isLetterOrDigit(it) }
        }.orEmpty()
        else -> ""
    }
}
