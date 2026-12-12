package co.sanaa.agent.actions

/** Only message-body surfaces observed on the OPPO; never quoted text or controls. */
internal object WhatsAppOriginRows {
    val ids = listOf("com.whatsapp:id/message_text", "com.whatsapp:id/bottom_message", "com.whatsapp:id/media_container", "com.whatsapp:id/caption")
    val mediaRows = setOf("com.whatsapp:id/conversation_row_image", "com.whatsapp:id/conversation_row_album")
    /** Only the trailing expansion control is eligible. A link inside the message is never a substitute. */
    fun expansionRange(text:String,start:Int,end:Int):Boolean =
        start>=0 && end in (start+1)..text.length &&
            text.substring(start,end).trim().equals("Read more",true) && text.substring(end).isBlank() &&
            text.substring(0,start).trimEnd().let { it.endsWith("…") || it.endsWith("...") }

    /** Observed WhatsApp template body. Quoted and freestanding buttons
     * cannot stand in for the message row in a thread comparison. */
    fun templateBody(ancestors:List<String?>):Boolean =
        ancestors.take(3)==listOf("com.whatsapp:id/text_and_date","com.whatsapp:id/template_message_content",
            "com.whatsapp:id/template_message") && ancestors.none { it?.contains("quoted")==true }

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
