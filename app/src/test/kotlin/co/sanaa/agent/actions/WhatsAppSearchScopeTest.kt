package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppSearchScopeTest {
    private val panel = WhatsAppSearchScope.Panel(23, true, true)
    private val target = "Synthetic Alumni Circle 1994-date👩🏼‍🎓"
    private val editor = WhatsAppSearchScope.Editor(23, true, true, true, true, "\u200b$target")
    private fun accepted(panels: List<WhatsAppSearchScope.Panel> = listOf(panel),
        editors: List<WhatsAppSearchScope.Editor> = listOf(editor), pkg: String = "com.whatsapp",
        window: Int = 23, composer: Boolean = false): Boolean =
        WhatsAppSearchScope.accepts(pkg, window, target, panels, editors, composer)

    @Test fun capturedOverlayAllowsScopingDespiteBackgroundHomeList() {
        // Oppo capture has one foreground result_list and a separate background
        // android:id/list, each exposing the exact group icon. Only the proved
        // result_list is a selection scope; final full conversation proof follows.
        assertTrue(accepted())
    }
    @Test fun staleQueryOrMissingEditorCannotSelectBackgroundResult() {
        assertFalse(accepted(editors = emptyList()))
        assertFalse(accepted(editors = listOf(editor.copy(text = "Other Group"))))
        assertFalse(accepted(editors = listOf(editor.copy(text = null))))
    }
    @Test fun ambiguousSearchOverlayOrEditorsFailClosed() {
        assertFalse(accepted(panels = listOf(panel, panel)))
        assertFalse(accepted(editors = listOf(editor, editor)))
    }
    @Test fun foreignWindowOrPackageCannotProveScope() {
        assertFalse(accepted(pkg = "co.sanaa.agent"))
        assertFalse(accepted(window = 24))
        assertFalse(accepted(editors = listOf(editor.copy(window = 24))))
    }
    @Test fun hiddenDisabledOrOutOfBoundsSearchCannotProveScope() {
        assertFalse(accepted(panels = listOf(panel.copy(visible = false))))
        assertFalse(accepted(panels = listOf(panel.copy(contained = false))))
        for (e in listOf(editor.copy(visible=false), editor.copy(enabled=false),
            editor.copy(editable=false), editor.copy(contained=false))) assertFalse(accepted(editors=listOf(e)))
    }
    @Test fun conversationAndRecipientPickerAreNotGlobalSearchOverlays() {
        assertFalse(accepted(composer = true))
        assertFalse(accepted(panels = emptyList()))
    }

    @Test fun selectionRetriesCannotTapAnOpenedComposerOrSendSurface() {
        assertTrue(WhatsAppSearchScope.selectionAllowed("com.whatsapp",false,false))
        assertFalse(WhatsAppSearchScope.selectionAllowed("com.whatsapp",true,false))
        assertFalse(WhatsAppSearchScope.selectionAllowed("com.whatsapp",false,true))
        assertFalse(WhatsAppSearchScope.selectionAllowed("co.sanaa.agent",false,false))
    }
}
