package co.sanaa.agent.actions

/** Fresh proof of one selected recipient in WhatsApp's external photo picker. */
internal object WhatsAppAttachmentPicker {
    enum class Surface { PICKER, EMPTY_ORIGINAL_CHAT, SETTLING, STOP }

    /** Called only between importing the file and starting the first recipient
     * lookup. There is deliberately no retry after a recipient or preview action. */
    suspend fun awaitImport(allowed: () -> Boolean, observe: () -> Surface,
                            reopen: () -> Boolean, settle: suspend () -> Unit): Boolean {
        var reopened = false
        var consecutiveChat = 0
        var consecutivePicker = 0
        var launchedAt = 0
        repeat(40) { tick ->
            if (!allowed()) return false
            val state = observe()
            if (state != Surface.PICKER) consecutivePicker = 0
            when (state) {
                Surface.PICKER -> {
                    consecutiveChat = 0
                    // The OPPO can finish the share activity two seconds after
                    // launch. Wait through import and confirm the picker twice.
                    if (++consecutivePicker >= 2 && tick - launchedAt >= 10) return true
                }
                Surface.STOP -> return false
                Surface.SETTLING -> consecutiveChat = 0
                Surface.EMPTY_ORIGINAL_CHAT -> {
                    consecutiveChat++
                    if (!reopened && tick >= 12 && consecutiveChat >= 3) {
                        if (!allowed() || observe() != Surface.EMPTY_ORIGINAL_CHAT || !reopen()) return false
                        reopened = true
                        launchedAt = tick
                        consecutiveChat = 0
                    }
                }
            }
            settle()
        }
        return false
    }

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
