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
    private val singleStatus = Regex("(?:My status|Status)(?: \\(\\d+ excluded\\))?")
    /** A label is insufficient: require the single selected Status summary. */
    fun selected(frame:TikTokSoundSelection.Frame):TikTokSoundSelection.Node? {
        if(!permitted(frame) || audienceConflict(frame) || filter(frame)?.text?.isNotEmpty()==true)return null
        val nodes=frame.nodes.filter(frame::usable)
        val layout=nodes.single {it.id=="com.whatsapp:id/contact_picker_layout"}
        val row=nodes.singleOrNull {it.id=="com.whatsapp:id/contactpicker_row_name" &&
            it.text.trim()=="My status" && frame.inside(it,layout)} ?: return null
        val recipients=nodes.singleOrNull {it.id=="com.whatsapp:id/recipients" &&
            singleStatus.matches(it.text.trim()) && frame.inside(it,layout)} ?: return null
        val send=nodes.singleOrNull {it.id=="com.whatsapp:id/send" && it.description=="Send" && it.clickable && frame.inside(it,layout)} ?: return null
        return send.takeIf {it.bounds.left>=frame.bounds.right/2 && recipients.bounds.right<=it.bounds.left &&
            recipients.bounds.top>=row.bounds.bottom && recipients.bounds.top<it.bounds.bottom && recipients.bounds.bottom>it.bounds.top}
    }
    // A trailing plus on the tablet may represent an additional sharing destination.
    // Preserve the selection and leave it for review without toggling or advancing.
    fun extraAudience(frame: TikTokSoundSelection.Frame?): Boolean =
        frame != null && permitted(frame) && frame.nodes.any {
            frame.usable(it) && it.id == "com.whatsapp:id/recipients" && it.text.contains('+')
        }

    // A disabled or clipped summary can still name another recipient.
    // Never toggle My status or clear a filter on an ambiguous selection.
    fun audienceConflict(frame: TikTokSoundSelection.Frame?): Boolean {
        if (frame == null || !permitted(frame)) return false
        val summaries = frame.nodes.filter { it.visible && it.id == "com.whatsapp:id/recipients" }
        if (summaries.size > 1) return true
        val summary = summaries.singleOrNull() ?: return false
        return summary.text.isNotBlank() && !singleStatus.matches(summary.text.trim())
    }

    /** The share target can be foreground before Android exposes its contact list.
     * Only observe until the picker is bound. Never relaunch the share intent. */
    suspend fun awaitPicker(read: () -> TikTokSoundSelection.Frame?, allowed: () -> Boolean,
        settle: suspend () -> Unit): TikTokSoundSelection.Frame? {
        repeat(16) {
            if (!allowed()) return null
            val frame = read()
            if (permitted(frame)) return frame.takeIf { allowed() }
            if (frame != null && (frame.packageName != "com.whatsapp" ||
                frame.nodes.any { it.visible && (it.editable || it.id.endsWith("/media_composer_layout") ||
                    it.text in setOf("Discard photo?", "Discard video?")) })) return null
            settle()
        }
        return null
    }

    suspend fun ensureSelected(read: () -> TikTokSoundSelection.Frame?, choose: () -> Boolean,
        settle: suspend () -> Unit, allowed: () -> Boolean = { true }, window: Int? = null): Boolean {
        var selectionTapped = false
        var boundWindow = window
        repeat(30) {
            if (!allowed()) return false
            val current = read()
            if (current == null) {
                settle()
                return@repeat
            }
            if (!permitted(current) || audienceConflict(current)) return false
            if (boundWindow == null) boundWindow = current.windowId
            if (current.windowId != boundWindow || filter(current)?.text?.isNotEmpty()==true) return false
            if (selected(current) != null) return allowed()
            // The recipient summary may appear before Send becomes enabled.
            // A second selection tap would deselect Status or mix two audiences.
            val summary=current.nodes.filter { it.visible && it.id=="com.whatsapp:id/recipients" && it.text.isNotBlank() }
            if (summary.isNotEmpty()) {
                if (summary.size!=1 || !singleStatus.matches(summary.single().text.trim())) return false
                selectionTapped=true
            }
            if (!selectionTapped) {
                val rows=current.nodes.count { current.usable(it) && it.id=="com.whatsapp:id/contactpicker_row_name" &&
                    it.text.trim()=="My status" }
                if (rows>1) return false
                if (rows==1 && allowed()) {
                    selectionTapped=true
                    choose()
                }
            }
            settle()
        }
        return false
    }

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
