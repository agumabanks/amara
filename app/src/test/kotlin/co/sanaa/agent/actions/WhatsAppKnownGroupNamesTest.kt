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
}
