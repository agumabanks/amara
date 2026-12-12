package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppKnownGroupNamesTest {
    @Test fun selectedFilterAndMatchingRowAreRequiredForReviewOnlyHints() {
        assertTrue(WhatsAppKnownGroupNames.selected("Groups filter, 16, selected", false))
        assertFalse(WhatsAppKnownGroupNames.selected("Groups filter, 16, unselected", true))
        assertFalse(WhatsAppKnownGroupNames.selected("All filter, , selected", false))
        val rows = listOf("Market" to "Market picture", "Trade" to "Trade's status. 1 new update",
            "Sales" to "Sales 's status. 24 new updates", "Other" to "Different picture",
            "Short…" to "Short… picture")
        assertTrue(WhatsAppKnownGroupNames.reviewRows(false, rows).isEmpty())
        assertEquals(listOf("Market", "Trade", "Sales"), WhatsAppKnownGroupNames.reviewRows(true, rows))
    }
    @Test fun tabletPicturesLocateOnlyPreviouslySavedCompleteNames() {
        assertEquals(listOf("Saved trade group"),WhatsAppKnownGroupNames.visible(
            listOf("Saved trade group picture","Personal buyer picture","New group picture"),
            listOf("Saved trade group","Missing group","Saved…")))
        assertNull(WhatsAppTargetMatching.fullGroupName("Saved trade group picture"))
    }
    @Test fun repeatedOrTruncatedPicturesCannotChooseASavedGroup() {
        assertTrue(WhatsAppKnownGroupNames.visible(
            listOf("Saved trade group picture","Saved trade group picture","Another… picture"),
            listOf("Saved trade group","Another full group")).isEmpty())
    }
    @Test fun hiddenFilterPagesRequireProvenContinuityAndASelectedReturn() {
        val rows = listOf("Market" to "Market picture", "Short…" to "Short… picture", "Unmatched" to "Other picture")
        val scan = WhatsAppKnownGroupNames.FilteredPages(true)
        scan.page(true, true, rows)
        scan.page(true, null, rows)
        scan.page(true, null, rows + rows)
        assertNull(scan.confirmed(false, true))
        assertNull(scan.confirmed(true, false))
        assertEquals(listOf(listOf("Market"), listOf("Market", "Market")), scan.confirmed(true, true))
        for ((same, selected) in listOf(false to null, true to false)) {
            val changed = WhatsAppKnownGroupNames.FilteredPages(true)
            changed.page(true, null, rows)
            changed.page(same, selected, rows)
            changed.page(true, true, rows)
            assertNull(changed.confirmed(true, true))
        }
        assertNull(WhatsAppKnownGroupNames.FilteredPages(false).confirmed(true, true))
    }
    @Test fun managementCanContinuePastFifteenPagesAndStopsBeforeAnUnobservedScroll() {
        val limit = WhatsAppKnownGroupNames.MANAGEMENT_PAGES
        assertTrue(WhatsAppKnownGroupNames.canAdvance(15, limit, 12_000))
        assertFalse(WhatsAppKnownGroupNames.canAdvance(limit, limit, 20_000))
        assertFalse(WhatsAppKnownGroupNames.canAdvance(8, 8, 20_000))
        assertFalse(WhatsAppKnownGroupNames.canAdvance(32, limit, 45_001))
    }
}
