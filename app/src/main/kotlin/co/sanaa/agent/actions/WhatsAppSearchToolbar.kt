package co.sanaa.agent.actions

/** WhatsApp reuses id/send for the Meta AI Ask button beside global search.
 * This only permits reading results and filling search. Never click Ask. */
internal object WhatsAppSearchToolbar {
    private const val PKG = "com.whatsapp"
    fun isSearchAsk(frame: TikTokSoundSelection.Frame?): Boolean {
        if (frame == null || frame.packageName != PKG || frame.windowId < 0) return false
        val visible = frame.nodes.filter { it.visible }
        fun one(id: String) = visible.singleOrNull { it.id == "$PKG:id/$id" }?.takeIf(frame::usable)
        if (visible.any { it.id in setOf("$PKG:id/entry", "$PKG:id/recipients_scroller",
                "$PKG:id/media_recipients", "$PKG:id/status_composer_layout") }) return false
        val button = one("send") ?: return false
        val holder = one("search_meta_ai_input_send_button") ?: return false
        val input = one("search_input") ?: return false
        val layout = one("search_input_layout") ?: return false
        val header = one("toolbar") ?: return false
        val fragment = one("search_fragment") ?: return false
        val results = one("result_list") ?: return false
        return visible.singleOrNull { it.editable } == input && input.className == "android.widget.EditText" &&
            button.className == "android.widget.Button" && button.clickable && button.text in setOf("Ask", "ASK") &&
            button.description.isBlank() && button.parent == holder.path && button.bounds == holder.bounds &&
            holder.className == "android.widget.FrameLayout" && holder.parent == layout.path &&
            frame.inside(input,layout) && layout.bounds.contains(input.bounds) && layout.bounds.contains(holder.bounds) &&
            input.bounds.right <= holder.bounds.left && input.bounds.top < holder.bounds.bottom &&
            input.bounds.bottom > holder.bounds.top && frame.inside(layout,header) && header.bounds.contains(layout.bounds) &&
            header.parent == fragment.path && results.parent == fragment.path &&
            fragment.bounds.contains(header.bounds) && fragment.bounds.contains(results.bounds) &&
            header.bounds.bottom <= results.bounds.top && results.className == "androidx.recyclerview.widget.RecyclerView"
    }
}
