package co.sanaa.agent.actions

/** A search editor is bound by its role and window, not its animated rectangle. */
internal object WhatsAppSearchFieldBinding {
    private val ids = setOf("com.whatsapp:id/search_input", "com.whatsapp:id/search_view_edit_text",
        "com.whatsapp:id/search_bar_input", "com.whatsapp:id/search_src_text", "android:id/search_src_text")
    data class Field(val id: String, val packageName: String, val window: Int,
        val bounds: WhatsAppSearchControl.Bounds, val visible: Boolean, val enabled: Boolean, val editable: Boolean)

    fun target(packageName: String, window: Int, viewport: WhatsAppSearchControl.Bounds,
        composer: Boolean, send: Boolean, fields: List<Field>, boundId: String? = null): Field? {
        if (packageName != "com.whatsapp" || window < 0 || composer || send) return null
        val field = fields.filter { it.visible && it.enabled && it.editable }.singleOrNull() ?: return null
        return field.takeIf { it.packageName == packageName && it.window == window && it.id in ids &&
            (boundId == null || it.id == boundId) && viewport.contains(it.bounds) }
    }
}
