package co.sanaa.agent.actions

/** Only message-body surfaces observed on the OPPO; never quoted text or controls. */
internal object WhatsAppOriginRows {
    val ids = listOf("com.whatsapp:id/message_text", "com.whatsapp:id/bottom_message", "com.whatsapp:id/media_container", "com.whatsapp:id/caption")
    val mediaRows = setOf("com.whatsapp:id/conversation_row_image", "com.whatsapp:id/conversation_row_album")
    fun captionAllowed(ancestorIds: List<String?>): Boolean {
        for (id in ancestorIds.take(5)) {
            if (id == "android:id/list" || id?.contains("quoted") == true) return false
            if (id != null && id in mediaRows) return true
        }
        return false
    }
    fun body(id: String?, text: String?, description: String?, captionInMediaRow: Boolean = false): String = when (id) {
        ids[0], ids[1] -> text.orEmpty()
        ids[2] -> description.orEmpty().takeIf { value ->
            // Reactions are exposed as emoji descriptions. Reject prose such as
            // “Enlarge photo” and any alphanumeric accessibility control label.
            value.isNotBlank() && value.codePoints().anyMatch { it >= 0x2600 } &&
                value.codePoints().noneMatch { Character.isLetterOrDigit(it) }
        }.orEmpty()
        ids[3] -> text.orEmpty().takeIf { captionInMediaRow }.orEmpty()
        else -> ""
    }
}
