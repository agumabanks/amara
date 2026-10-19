package co.sanaa.agent.actions

/** Only a filter in the observed recipient picker. Conversation and media text
 * are never candidates; calling code must have launched its own media share. */
internal object WhatsAppStatusPicker {
    fun permitted(frame: TikTokSoundSelection.Frame?): Boolean {
        if (frame?.packageName != "com.whatsapp" || frame.windowId < 0) return false
        val nodes=frame.nodes.filter { it.visible }
        if (nodes.any { it.id in setOf("com.whatsapp:id/caption", "com.whatsapp:id/entry",
            "com.whatsapp:id/media_composer_layout") || it.text in setOf("Discard photo?", "Discard video?") }) return false
        val picker=nodes.singleOrNull { it.id == "com.whatsapp:id/contact_picker_layout" && frame.usable(it) } ?: return false
        val list=nodes.singleOrNull { it.id == "com.whatsapp:id/contact_list" && frame.usable(it) } ?: return false
        if (!frame.inside(list,picker) || !picker.bounds.contains(list.bounds)) return false
        val fields=nodes.filter { it.editable }
        if (fields.isEmpty()) return true
        val field=fields.singleOrNull() ?: return false
        val bar=nodes.singleOrNull { it.id == "com.whatsapp:id/wds_search_bar" && frame.usable(it) } ?: return false
        return field.id == "com.whatsapp:id/search_src_text" && field.className.endsWith("EditText") &&
            frame.usable(field) && frame.inside(field,bar) && frame.inside(bar,picker) && bar.bounds.contains(field.bounds) &&
            bar.bounds.bottom <= list.bounds.top && field.description == "Name, number, @username"
    }
    fun filter(frame: TikTokSoundSelection.Frame?): TikTokSoundSelection.Node? =
        frame?.takeIf(::permitted)?.nodes?.singleOrNull { it.visible && it.editable }
    fun sameFilter(before: TikTokSoundSelection.Frame, after: TikTokSoundSelection.Frame): Boolean {
        val a=filter(before) ?: return false
        val b=filter(after) ?: return false
        return before.packageName == after.packageName && before.windowId == after.windowId &&
            before.bounds == after.bounds && a.id == b.id && a.path == b.path && a.bounds == b.bounds
    }
    suspend fun clear(read: () -> String?, write: () -> Boolean, settle: suspend () -> Unit): Boolean {
        val current=read() ?: return false
        if (current.isEmpty()) return true
        if (!write()) return false
        repeat(12) {
            settle()
            if (read()?.isEmpty() == true) return true
        }
        return false
    }
}
