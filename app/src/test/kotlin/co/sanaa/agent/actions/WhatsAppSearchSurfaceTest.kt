package co.sanaa.agent.actions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppSearchSurfaceTest {
    private fun editor(id: String = "com.whatsapp:id/search_input", window: Int = 7,
        visible: Boolean = true, enabled: Boolean = true, editable: Boolean = true) =
        WhatsAppSearchSurface.Editor(id, window, visible, enabled, editable)

    @Test fun oneVisibleEditableWhatsAppSearchFieldIsReadyOutsideTheComposer() {
        assertTrue(WhatsAppSearchSurface.ready("com.whatsapp", 7, false, listOf(editor())))
    }

    @Test fun visibleSendBlocksSearchUntilTheOldOverlayClears() {
        assertFalse(WhatsAppSearchSurface.ready("com.whatsapp", 7, false, listOf(editor()), sendVisible = true))
        assertTrue(WhatsAppSearchSurface.ready("com.whatsapp", 7, false, listOf(editor()), sendVisible = false))
    }

    @Test fun composerWrongWindowOrAmbiguousEditorsCannotBeMistakenForSearch() {
        assertFalse(WhatsAppSearchSurface.ready("com.whatsapp", 7, true, listOf(editor())))
        assertFalse(WhatsAppSearchSurface.ready("com.whatsapp", 7, false, listOf(editor(window = 8))))
        assertFalse(WhatsAppSearchSurface.ready("com.whatsapp", 7, false,
            listOf(editor(), editor("com.whatsapp:id/search_view_edit_text"))))
        assertFalse(WhatsAppSearchSurface.ready("com.whatsapp", 7, false,
            listOf(editor(visible = false))))
        assertFalse(WhatsAppSearchSurface.ready("com.whatsapp", 7, false,
            listOf(editor("com.whatsapp:id/entry"))))
        assertFalse(WhatsAppSearchSurface.ready("com.other", 7, false, listOf(editor())))
    }
}
