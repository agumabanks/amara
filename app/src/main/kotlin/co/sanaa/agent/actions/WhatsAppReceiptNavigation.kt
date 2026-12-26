package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing

/** Navigation only. A result in search never proves a delivery. */
internal object WhatsAppReceiptNavigation {
    private const val WA = "com.whatsapp"
    private const val ID = "$WA:id/"

    fun back(frame: TikTokSoundSelection.Frame, window: Int, query: String): TikTokSoundSelection.Node? {
        if (frame.packageName != WA || window < 0 || frame.windowId != window || query.length < 12) return null
        val visible = frame.nodes.filter { it.visible }
        fun one(id:String) = visible.singleOrNull { it.id == ID + id }?.takeIf(frame::usable)
        if (visible.any { it.id in setOf(ID+"entry", ID+"send", ID+"conversation_contact_name") }) return null
        val bar = one("search_view_toolbar") ?: return null
        val field = one("search_view_edit_text") ?: return null
        val back = one("wds_toolbar_nav_button") ?: return null
        val earlier = one("action_search_up") ?: return null
        val later = one("action_search_down") ?: return null
        if (visible.singleOrNull { it.editable } != field || !WhatsAppPickerSearch.matches(field.text, query) ||
            earlier.description != "Earlier" || later.description != "Later" ||
            listOf(field, back, earlier, later).any { !frame.inside(it,bar) || !bar.bounds.contains(it.bounds) }) return null
        return back.takeIf { it.clickable && it.parent == bar.path && it.description == "Back" &&
            it.className == "android.widget.ImageButton" && it.bounds.right <= field.bounds.left &&
            field.bounds.right <= earlier.bounds.left && earlier.bounds.right <= later.bounds.left }
    }

    /** OPPO sometimes omits the date and marker altogether below the clip line.
     * Move one short distance on the list, then require a fresh, complete proof. */
    fun clippedList(frame: TikTokSoundSelection.Frame, target: String, caption: String,
                    proof:WhatsAppGroupHeaderProof?=null,elapsed:Long=-1L): TikTokSoundSelection.Node? {
        if (frame.packageName != WA || frame.windowId < 0 || caption.isBlank()) return null
        val nodes = frame.nodes.filter { it.visible }
        val header = nodes.singleOrNull { it.id == ID+"conversation_contact_name" } ?: return null
        if (!frame.usable(header) || !WhatsAppGroupReceipt.headerMatches(frame,target,proof,elapsed) ||
            nodes.any { it.id in setOf(ID+"send",ID+"search_view_edit_text",ID+"recipients_scroller") }) return null
        val lists=nodes.filter { it.id=="android:id/list" }
        val hosts=nodes.filter { it.id==WhatsAppConversationPane.HOST }
        if((lists+hosts).any { !frame.usable(it) })return null
        val selected=WhatsAppConversationPane.select(lists.map { it.bounds },hosts.map { it.bounds },
            listOf(header.bounds),lists.filter { list -> hosts.any { frame.inside(list,it) } }.map { it.bounds })
        val list=lists.singleOrNull { it.bounds==selected } ?: return null
        val label = nodes.singleOrNull { it.id == ID+"caption" && !it.editable &&
            ContentHashing.normalize(it.text) == ContentHashing.normalize(caption) } ?: return null
        val row = nodes.singleOrNull { it.id == ID+"main_layout" && frame.inside(label,it) } ?: return null
        val photo = frame.parent(row) ?: return null
        if (photo.id != ID+"conversation_row_image" || photo.parent != list.path || !frame.inside(row, list) ||
            list.bounds.bottom-list.bounds.top < 500 || list.bounds.right-list.bounds.left < 300 ||
            list.bounds.top < header.bounds.bottom || row.bounds.bottom != list.bounds.bottom ||
            label.bounds.bottom != list.bounds.bottom || !row.bounds.contains(label.bounds) ||
            nodes.any { it.id == ID+"status" && frame.inside(it,row) && it.bounds.valid }) return null
        val image = nodes.singleOrNull { it.id == ID+"image" && frame.inside(it,row) } ?: return null
        return list.takeIf { listOf(photo,row,image,label).all(frame::usable) &&
            row.bounds.contains(image.bounds) && image.bounds.bottom <= label.bounds.top }
    }
}
