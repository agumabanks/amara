package co.sanaa.agent.actions

/** The recipient picker's Send can open a preview. Only the bound preview's
 * final Send is a proven publication trigger; an unresolved picker transition
 * stays potentially dispatched so the transaction cannot automatically replay it. */
internal object WhatsAppMediaStatusFlow {
    enum class Preview { WAITING, SETTLING, READY, BLOCKED }

    /** Android may expose no root while the picker mounts its media preview.
     * Missing evidence permits waiting only; a readable foreign window stops. */
    fun preview(frame: TikTokSoundSelection.Frame?, ownerOn: Boolean): Preview = when {
        !ownerOn -> Preview.BLOCKED
        frame == null -> Preview.SETTLING
        frame.packageName != "com.whatsapp" -> Preview.BLOCKED
        composer(frame) != null -> Preview.READY
        mountingPreview(frame, null) -> Preview.SETTLING
        frame.nodes.any { it.visible && (it.id == "com.whatsapp:id/media_composer_layout" ||
            it.id == "com.whatsapp:id/caption") } -> Preview.BLOCKED
        WhatsAppStatusPicker.selected(frame) != null -> Preview.WAITING
        else -> Preview.SETTLING
    }

    // On OPPO the video preview exposes the caption and chip container before
    // laying out the recipient and final control. Observe only, within publish's
    // existing deadline. A different or additional audience still stops immediately.
    private fun mountingPreview(frame: TikTokSoundSelection.Frame, target: String?): Boolean {
        if (frame.windowId < 0) return false
        val nodes=frame.nodes.filter { it.visible }
        val layout=nodes.singleOrNull { it.id=="com.whatsapp:id/media_composer_layout" } ?: return false
        val chips=nodes.singleOrNull { it.id=="com.whatsapp:id/recipient_chips" } ?: return false
        val caption=nodes.singleOrNull { it.editable } ?: return false
        if (!frame.inside(chips,layout) || !frame.inside(caption,layout) ||
            caption.id!="com.whatsapp:id/caption" ||
            nodes.any { it.text.trim() in setOf("Facebook","Instagram","Discard video?","Discard photo?") }) return false
        val recipients=nodes.filter { it.parent==chips.path }
        return recipients.isEmpty() || recipients.singleOrNull()?.let {
            if (target != null) WhatsAppTargetMatching.matches(it.text.trim(),target)
            else Regex("Status(?: \\(\\d+ excluded\\))?").matches(it.text.trim())
        }==true
    }

    /** The group picker has the same temporary missing-root transition as Status. */
    fun recipientPreview(frame:TikTokSoundSelection.Frame?,target:String,permitted:Boolean):Preview = when {
        !permitted || target.isBlank() -> Preview.BLOCKED
        frame==null -> Preview.SETTLING
        frame.packageName!="com.whatsapp" -> Preview.BLOCKED
        recipientComposer(frame,target)!=null -> Preview.READY
        mountingPreview(frame,target) -> Preview.SETTLING
        frame.nodes.any {it.visible && (it.id=="com.whatsapp:id/media_composer_layout" || it.id=="com.whatsapp:id/caption")} -> Preview.BLOCKED
        WhatsAppAttachmentPicker.selected(frame,target)!=null -> Preview.WAITING
        else -> Preview.SETTLING
    }

    suspend fun publish(
        preview: () -> Preview,
        advance: () -> Boolean,
        sendFinal: suspend () -> Boolean,
        settle: suspend () -> Unit,
        previewProvesNoDispatch: Boolean = false,
    ): Boolean {
        var advanced = false
        repeat(40) {
            when (preview()) {
                Preview.READY -> return sendFinal() || (advanced && !previewProvesNoDispatch)
                Preview.BLOCKED -> return advanced
                // A transitioning frame is observation-only: never guess a Send control.
                Preview.SETTLING -> Unit
                Preview.WAITING -> if (!advanced) advanced = advance()
            }
            settle()
        }
        return advanced
    }

    data class Composer(val field: TikTokSoundSelection.Node, val send: TikTokSoundSelection.Node)

    data class ConversationInput(val text: String, val showingHint: Boolean)

    fun draftOrDiscardVisible(frame: TikTokSoundSelection.Frame,
        conversationInputs: List<ConversationInput> = emptyList()): Boolean = frame.nodes.any {
        it.visible && (it.id == "com.whatsapp:id/media_composer_layout" ||
            it.id == "com.whatsapp:id/caption" && it.editable || it.text in setOf("Discard photo?", "Discard video?"))
    } || conversationInputs.any { it.text.isNotBlank() && !it.showingHint }

    fun composer(frame: TikTokSoundSelection.Frame): Composer? = composerBound(frame, null)

    fun recipientComposer(frame: TikTokSoundSelection.Frame, target: String): Composer? =
        if (target.isBlank()) null else composerBound(frame, target)

    private fun composerBound(frame: TikTokSoundSelection.Frame, target: String?): Composer? {
        if (frame.packageName != "com.whatsapp" || frame.windowId < 0) return null
        val visible = frame.nodes.filter { it.visible }
        val field = visible.filter { it.editable }.singleOrNull() ?: return null
        if (!frame.usable(field) || field.id != "com.whatsapp:id/caption" ||
            !field.className.endsWith("EditText")) return null
        val layout = visible.singleOrNull { it.id == "com.whatsapp:id/media_composer_layout" && frame.usable(it) }
            ?: return null
        val chips = visible.singleOrNull { it.id == "com.whatsapp:id/recipient_chips" && frame.usable(it) }
            ?: return null
        val recipients = visible.filter { it.parent == chips.path }
        val status = recipients.singleOrNull() ?: return null
        if (!frame.usable(status)) return null
        if (target == null) {
            if (!Regex("Status(?: \\(\\d+ excluded\\))?").matches(status.text.trim())) return null
        } else if (!WhatsAppTargetMatching.matches(status.text.trim(), target)) return null
        val send = visible.singleOrNull { it.id == "com.whatsapp:id/send" && it.description == "Send" }
            ?: return null
        if (!frame.usable(send) || !send.clickable || !frame.inside(field, layout) ||
            !frame.inside(chips, layout) || !frame.inside(send, layout) ||
            send.bounds.top < field.bounds.bottom || send.bounds.left < frame.bounds.right / 2) return null
        return Composer(field, send)
    }
}
