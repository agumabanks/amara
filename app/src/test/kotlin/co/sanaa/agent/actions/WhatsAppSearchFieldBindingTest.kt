package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppSearchFieldBindingTest {
    private val viewport = WhatsAppSearchControl.Bounds(0, 0, 720, 1600)
    private val initial = WhatsAppSearchFieldBinding.Field("com.whatsapp:id/search_input", "com.whatsapp", 7,
        WhatsAppSearchControl.Bounds(135, 82, 650, 154), true, true, true)
    private fun selected(fields: List<WhatsAppSearchFieldBinding.Field>, composer: Boolean = false,
        send: Boolean = false, packageName: String = "com.whatsapp") =
        WhatsAppSearchFieldBinding.target(packageName, 7, viewport, composer, send, fields, initial.id)

    @Test fun textEntrySurvivesSearchLayoutMovingAfterAcknowledgedWrite() = runBlocking {
        var field = initial
        var value = ""
        var writes = 0
        val outcome = VerifiedTextEntry.enter("Exact group", { selected(listOf(field)) != null },
            { selected(listOf(field))?.let { value } }, {
                writes++; value = "Exact group"
                field = field.copy(bounds = WhatsAppSearchControl.Bounds(135, 82, 483, 154))
                true
            }, { fail("No second write is needed after a verified edit"); false }, {})
        assertEquals(VerifiedTextEntry.Outcome.VERIFIED, outcome)
        assertEquals(1, writes)
    }

    @Test fun changingWindowRoleOrPackageCannotRebindSearch() {
        assertNull(selected(listOf(initial.copy(window = 8))))
        assertNull(selected(listOf(initial.copy(id = "com.whatsapp:id/entry"))))
        assertNull(selected(listOf(initial.copy(packageName = "other.app"))))
        assertNull(selected(listOf(initial), packageName = "other.app"))
        assertNull(selected(listOf(initial), composer = true))
        assertNull(selected(listOf(initial), send = true))
    }

    @Test fun ambiguousDisabledOrOutOfWindowEditorsCannotBeEdited() {
        assertNull(selected(listOf(initial, initial.copy(id = "com.whatsapp:id/search_bar_input"))))
        assertNull(selected(listOf(initial.copy(visible = false))))
        assertNull(selected(listOf(initial.copy(enabled = false))))
        assertNull(selected(listOf(initial.copy(editable = false))))
        assertNull(selected(listOf(initial.copy(bounds = WhatsAppSearchControl.Bounds(0, 0, 0, 0)))))
        assertNull(selected(listOf(initial.copy(bounds = WhatsAppSearchControl.Bounds(135, 82, 800, 154)))))
    }

    @Test fun ownerTakingOverTheQueryStopsEntryWithoutOverwritingIt() = runBlocking {
        var value = ""
        val outcome = VerifiedTextEntry.enter("Exact group", { selected(listOf(initial)) != null }, { value },
            { value = "Owner's new search"; true }, { fail("Preserve the changed query"); false }, {})
        assertEquals(VerifiedTextEntry.Outcome.FIELD_CHANGED, outcome)
        assertEquals("Owner's new search", value)
    }
}
