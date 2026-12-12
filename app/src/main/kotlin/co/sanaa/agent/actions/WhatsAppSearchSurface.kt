package co.sanaa.agent.actions

/** Recognize only one live, editable WhatsApp search field outside a conversation composer. */
internal object WhatsAppSearchSurface {
    private const val WHATSAPP = "com.whatsapp"
    private val SEARCH_IDS = setOf(
        "com.whatsapp:id/search_input",
        "com.whatsapp:id/search_view_edit_text",
        "com.whatsapp:id/search_bar_input",
        "com.whatsapp:id/search_src_text",
        "android:id/search_src_text",
    )

    data class Editor(
        val viewId: String,
        val windowId: Int,
        val visible: Boolean,
        val enabled: Boolean,
        val editable: Boolean,
    )

    fun ready(packageName: String, windowId: Int, composerVisible: Boolean, editors: List<Editor>,
              sendVisible: Boolean = false): Boolean {
        if (packageName != WHATSAPP || windowId < 0 || composerVisible || sendVisible) return false
        return editors.count { it.viewId in SEARCH_IDS && it.windowId == windowId &&
            it.visible && it.enabled && it.editable } == 1
    }
}
