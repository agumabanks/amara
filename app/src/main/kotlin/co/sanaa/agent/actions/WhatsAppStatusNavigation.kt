package co.sanaa.agent.actions

/** Navigation only. The published-status label is below the separate New status
 * control; a tile-centre gesture could hit that control and open the composer. */
internal object WhatsAppStatusNavigation {
    private fun app(frame: TikTokSoundSelection.Frame) = frame.packageName == "com.whatsapp" && frame.windowId >= 0
    fun updatesTabVisible(frame:TikTokSoundSelection.Frame):Boolean = app(frame) && frame.nodes.any {
        frame.usable(it) && it.text=="Updates" && it.id in setOf(
            "com.whatsapp:id/navigation_bar_item_large_label_view","com.whatsapp:id/navigation_bar_item_small_label_view")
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
        if (!app(frame) || frame.nodes.any { it.visible && it.editable }) return null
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
            MediaStatusFreshness.matches(listOf(it.text), attemptedAt, now, zone) }.mapNotNull { date ->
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
