package co.sanaa.agent.actions

/** Only a proven foreground search overlay may hide the underlying chat list. */
internal object WhatsAppSearchScope {
    fun selectionAllowed(packageName:String,composerVisible:Boolean,sendVisible:Boolean):Boolean =
        packageName=="com.whatsapp" && !composerVisible && !sendVisible

    data class Panel(val window: Int, val visible: Boolean, val contained: Boolean)
    data class Editor(val window: Int, val visible: Boolean, val enabled: Boolean,
        val editable: Boolean, val contained: Boolean, val text: String?)

    fun accepts(packageName: String, window: Int, query: String,
        panels: List<Panel>, editors: List<Editor>, composerVisible: Boolean): Boolean {
        if (packageName != "com.whatsapp" || query.isBlank() || composerVisible) return false
        val panel = panels.singleOrNull() ?: return false
        val editor = editors.singleOrNull() ?: return false
        return panel.visible && panel.contained && panel.window == window &&
            editor.visible && editor.enabled && editor.editable && editor.contained &&
            editor.window == window && WhatsAppPickerSearch.matches(editor.text, query)
    }
}
