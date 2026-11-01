package co.sanaa.agent.actions

/** Fresh proof of one selected recipient in WhatsApp's external photo picker. */
internal object WhatsAppAttachmentPicker {
    fun selected(frame: TikTokSoundSelection.Frame, target: String): TikTokSoundSelection.Node? {
        if (frame.packageName != "com.whatsapp" || frame.windowId < 0 || target.isBlank()) return null
        val nodes = frame.nodes.filter { it.visible }
        val layout = nodes.singleOrNull { it.id == "com.whatsapp:id/contact_picker_layout" && frame.usable(it) }
            ?: return null
        val query = nodes.singleOrNull { it.id == "com.whatsapp:id/search_src_text" && it.editable && frame.usable(it) }
            ?: return null
        if (!frame.inside(query, layout) || WhatsAppTargetMatching.searchQueries(target)
                .none { WhatsAppTargetMatching.matches(query.text, it) }) return null
        // WhatsApp ellipsizes text but retains the COMPLETE name on this same
        // accessible label. A prefix, another row or a bare search query is not proof.
        val row = nodes.filter { it.id == "com.whatsapp:id/contactpicker_row_name" && frame.usable(it) &&
            frame.inside(it, layout) && (WhatsAppTargetMatching.matches(it.text, target) ||
                WhatsAppTargetMatching.matches(it.description, target)) }.singleOrNull() ?: return null
        val recipients = nodes.singleOrNull { it.id == "com.whatsapp:id/recipients" && frame.usable(it) &&
            frame.inside(it, layout) && !it.editable } ?: return null
        if (!WhatsAppTargetMatching.matches(recipients.text, target)) return null
        val send = nodes.singleOrNull { it.id == "com.whatsapp:id/send" && it.description == "Send" && frame.usable(it) }
            ?: return null
        if (!send.clickable || !frame.inside(send, layout) || send.bounds.left < frame.bounds.right / 2 ||
            recipients.bounds.right > send.bounds.left || recipients.bounds.top < row.bounds.bottom ||
            recipients.bounds.top >= send.bounds.bottom || recipients.bounds.bottom <= send.bounds.top) return null
        return send
    }
}
