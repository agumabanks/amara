package co.sanaa.agent.actions

/** Navigation only. The published-status label is below the separate New status
 * control; a tile-centre gesture could hit that control and open the composer. */
internal object WhatsAppStatusNavigation {
    private fun app(frame: TikTokSoundSelection.Frame) = frame.packageName == "com.whatsapp" && frame.windowId >= 0
    fun updatesTabVisible(frame:TikTokSoundSelection.Frame):Boolean = app(frame) && frame.nodes.any {
        frame.usable(it) && it.text=="Updates" && it.id in setOf(
            "com.whatsapp:id/navigation_bar_item_large_label_view","com.whatsapp:id/navigation_bar_item_small_label_view")
    }

    /** After leaving a single-pane group chat there is no composer. Resolve only
     * the unselected Updates tab on a verified phone Chats screen, never a row. */
    fun phoneUpdatesTab(frame:TikTokSoundSelection.Frame):TikTokSoundSelection.Node? {
        if (!app(frame) || WhatsAppMediaStatusFlow.draftOrDiscardVisible(frame) ||
            frame.nodes.any { it.visible && (it.editable || it.description in setOf("Send","Discard") ||
                it.className.endsWith("Dialog") || it.id in setOf("com.whatsapp:id/status_container",
                    "com.whatsapp:id/entry","com.whatsapp:id/send","com.whatsapp:id/media_composer_layout",
                    "com.whatsapp:id/result_list","com.whatsapp:id/contact_picker_layout",
                    "com.whatsapp:id/recipient_chips","android:id/button1","android:id/button2")) }) return null
        val nodes=frame.nodes.filter(frame::usable)
        if(nodes.count { it.id=="com.whatsapp:id/fab" && it.description=="New chat" && it.clickable }!=1 ||
            nodes.count { it.id=="android:id/list" }!=1 || nodes.none { it.description=="WhatsApp" })return null
        val bar=nodes.singleOrNull { it.id=="com.whatsapp:id/bottom_nav" } ?: return null
        if(bar.bounds.top<frame.bounds.top+(frame.bounds.bottom-frame.bounds.top)*3/4)return null
        val label=nodes.singleOrNull {
            it.id=="com.whatsapp:id/navigation_bar_item_small_label_view" && it.text=="Updates"
        } ?: return null
        val tab=frame.action(label) ?: return null
        return tab.takeIf { it.className=="android.widget.FrameLayout" && !it.selected && !label.selected &&
            frame.inside(it,bar) && it.bounds!=bar.bounds && bar.bounds.contains(it.bounds) }
    }

    fun canReopenChats(frame: TikTokSoundSelection.Frame): Boolean {
        if (!app(frame) || frame.nodes.any { it.visible && it.editable }) return false
        val nodes = frame.nodes.filter(frame::usable)
        return nodes.count { it.id == "com.whatsapp:id/fab" && it.description == "New chat" && it.clickable } == 1 &&
            nodes.count { it.id == "android:id/list" } == 1 &&
            nodes.any { it.description == "WhatsApp" } &&
            !updatesTabVisible(frame)
    }

    fun publishedLabel(frame: TikTokSoundSelection.Frame): TikTokSoundSelection.Node? {
        if (!app(frame)) return null
        if (frame.nodes.any { it.visible && it.editable }) return splitPublishedLabel(frame)
        return ownerLabel(frame)
    }

    // TPS exposes a long-press microphone as a non-clickable ImageButton.
    // It is evidence of an idle footer only, never a navigation target.
    private fun idleVoice(frame:TikTokSoundSelection.Frame,mic:TikTokSoundSelection.Node):Boolean {
        if(mic.clickable)return true
        val container=frame.parent(mic) ?: return false
        val action=frame.parent(container) ?: return false
        return mic.className=="android.widget.ImageButton" && frame.usable(container) && frame.usable(action) &&
            container.id=="com.whatsapp:id/send_container" && container.bounds==mic.bounds &&
            action.id=="com.whatsapp:id/conversation_entry_action_button" && action.bounds==mic.bounds &&
            !container.clickable && !action.clickable && !mic.editable &&
            frame.nodes.none { it.visible && it.path!=mic.path && frame.inside(it,container) && it.path!=container.path }
    }

    /** The split Chats pane can retain a literal Message hint with its hint flag
     * cleared. Require an independent navigation tab and the idle voice footer. */
    fun idleUpdatesTab(frame:TikTokSoundSelection.Frame):TikTokSoundSelection.Node? {
        if(!updatesTabVisible(frame) || WhatsAppMediaStatusFlow.draftOrDiscardVisible(frame) ||
            frame.nodes.any { it.visible && (it.className.endsWith("Dialog") || it.description=="Send" ||
                it.id in setOf("com.whatsapp:id/send","com.whatsapp:id/recipient_chips","com.whatsapp:id/status_container")) })return null
        val nodes=frame.nodes.filter(frame::usable)
        fun one(id:String)=nodes.singleOrNull { it.id=="com.whatsapp:id/$id" }
        val host=one("conversation_list_view_host") ?: return null
        val chat=one("conversation_layout") ?: return null
        val footer=one("footer") ?: return null
        val mic=one("voice_note_btn") ?: return null
        val entry=frame.nodes.singleOrNull { it.visible && it.editable } ?: return null
        if(!frame.usable(entry) || entry.id!="com.whatsapp:id/entry" || entry.className!="android.widget.EditText" ||
            host.bounds.right>chat.bounds.left || !frame.inside(footer,chat) || !chat.bounds.contains(footer.bounds) ||
            !frame.inside(entry,footer) || !footer.bounds.contains(entry.bounds) || !frame.inside(mic,footer) ||
            !footer.bounds.contains(mic.bounds) || !idleVoice(frame,mic) || !WhatsAppStatusProof.emptyChat(entry.text,false,1,false))return null
        val label=nodes.singleOrNull { it.text=="Updates" && it.id=="com.whatsapp:id/navigation_bar_item_small_label_view" } ?: return null
        val tab=frame.action(label) ?: return null
        if(tab.id.isEmpty()) {
            val bar=one("bottom_nav") ?: return null
            if(!frame.inside(tab,bar) || !bar.bounds.contains(tab.bounds) ||
                tab.className!="android.widget.FrameLayout" || tab.bounds==bar.bounds)return null
        }
        return tab.takeIf { frame.usable(it) && it.clickable && !it.selected && it.bounds.contains(label.bounds) &&
            it.bounds.right<=chat.bounds.left && !frame.inside(it,chat) }
    }

    /** Updates can share the window with an idle chat. Only the owner's label in the
     * independent Updates pane is actionable, never a control in the conversation. */
    fun splitPublishedLabel(frame: TikTokSoundSelection.Frame): TikTokSoundSelection.Node? {
        if (!app(frame) || WhatsAppMediaStatusFlow.draftOrDiscardVisible(frame)) return null
        val nodes = frame.nodes.filter(frame::usable)
        fun unique(id: String) = nodes.singleOrNull { it.id == "com.whatsapp:id/$id" }
        val pane = unique("conversation_list_view_host") ?: return null
        val updates = unique("updates_list") ?: return null
        val chat = unique("conversation_layout") ?: return null
        val footer = unique("footer") ?: return null
        val entry = frame.nodes.singleOrNull { it.visible && it.editable } ?: return null
        val mic = unique("voice_note_btn") ?: return null
        if (!frame.usable(entry) || entry.id != "com.whatsapp:id/entry" || entry.className != "android.widget.EditText" ||
            pane.bounds.right > chat.bounds.left || !frame.inside(updates, pane) || !pane.bounds.contains(updates.bounds) ||
            !frame.inside(footer, chat) || !chat.bounds.contains(footer.bounds) ||
            !frame.inside(entry, footer) || !footer.bounds.contains(entry.bounds) ||
            !frame.inside(mic, footer) || !footer.bounds.contains(mic.bounds) || !idleVoice(frame,mic) ||
            nodes.any { it.id == "com.whatsapp:id/send" || it.clickable && it.description.equals("Send", true) } ||
            !WhatsAppComposerDraft.isEmpty(entry.text, false, "", voiceVisible = true, sendVisible = false)) return null
        return ownerLabel(frame)?.takeIf { frame.inside(it, updates) && updates.bounds.contains(it.bounds) }
    }

    private fun ownerLabel(frame: TikTokSoundSelection.Frame): TikTokSoundSelection.Node? {
        val nodes = frame.nodes.filter(frame::usable)
        val row = nodes.singleOrNull { it.id in setOf("com.whatsapp:id/status_tile_layout", "com.whatsapp:id/my_status_row_container") &&
            it.description == "My statuses" && it.clickable } ?: return null
        val label = nodes.singleOrNull { it.id == "com.whatsapp:id/contact_name" &&
            it.text == "My status" && !it.editable } ?: return null
        if(!frame.inside(label,row))return null
        val listRow = row.id == "com.whatsapp:id/my_status_row_container"
        if (listRow) {
            val date = nodes.singleOrNull { frame.inside(it, row) && it.id == "com.whatsapp:id/date_time" } ?: return null
            if (date.text.isBlank() || date.bounds.top < label.bounds.bottom ||
                nodes.count { frame.inside(it, row) && it.id == "com.whatsapp:id/contact_photo" } != 1) return null
        } else if (nodes.count { frame.inside(it, row) && it.id == "com.whatsapp:id/status_preview" } != 1) return null
        val x = label.bounds.left + (label.bounds.right - label.bounds.left) / 2
        val y = label.bounds.top + (label.bounds.bottom - label.bounds.top) / 2
        if (!row.bounds.contains(label.bounds) || (!listRow && label.bounds.top < row.bounds.top + (row.bounds.bottom - row.bounds.top) / 2) ||
            nodes.any { it.clickable && it.description == "New status" && it.bounds.contains(x, y) }) return null
        return label
    }

    /** Some WhatsApp versions open the owner's viewer directly from the tile. */
    fun ownViewer(frame:TikTokSoundSelection.Frame?):Boolean {
        if(frame==null || !app(frame) || frame.nodes.any {it.visible && it.editable})return false
        val nodes=frame.nodes.filter(frame::usable)
        return nodes.count {it.id=="com.whatsapp:id/status_container"}==1 &&
            nodes.count {it.id=="com.whatsapp:id/name" && it.text=="My status"}==1 &&
            nodes.count {it.id=="com.whatsapp:id/date"}==1 &&
            nodes.none {it.clickable && (it.description=="Send" || it.description=="New status")}
    }

    fun recentEntry(frame: TikTokSoundSelection.Frame, attemptedAt: Long, now: Long,
        zone: java.util.TimeZone = java.util.TimeZone.getDefault()): TikTokSoundSelection.Node? {
        if (!app(frame) || frame.nodes.any { it.visible && it.editable }) return null
        val nodes = frame.nodes.filter(frame::usable)
        val toolbar = nodes.singleOrNull { it.id == "com.whatsapp:id/toolbar" } ?: return null
        if (nodes.count { frame.inside(it, toolbar) && it.text == "My status" } != 1) return null
        val list = nodes.singleOrNull { it.id == "android:id/list" } ?: return null
        val entries = nodes.filter { it.id == "com.whatsapp:id/date_time" &&
            MediaStatusFreshness.matches(listOf(it.text.substringBefore(" • ")), attemptedAt, now, zone) }.mapNotNull { date ->
            var row = frame.parent(date)
            while (row != null && frame.usable(row) && !row.clickable) row = frame.parent(row)
            val item = row ?: return@mapNotNull null
            if (!frame.usable(item) || item.parent != list.path || !item.bounds.contains(date.bounds) ||
                nodes.count { frame.inside(it, item) && it.id == "com.whatsapp:id/date_time" } != 1 ||
                nodes.count { frame.inside(it, item) && it.id == "com.whatsapp:id/contact_photo" } != 1 ||
                nodes.count { frame.inside(it, item) && it.id == "com.whatsapp:id/views_count" } != 1) return@mapNotNull null
            val x = date.bounds.left + (date.bounds.right - date.bounds.left) / 2
            val y = date.bounds.top + (date.bounds.bottom - date.bounds.top) / 2
            date.takeUnless { nodes.any { it.clickable && it.description in setOf("More options", "New status", "New text status") &&
                it.bounds.contains(x, y) } }
        }
        return entries.singleOrNull()
    }
}
