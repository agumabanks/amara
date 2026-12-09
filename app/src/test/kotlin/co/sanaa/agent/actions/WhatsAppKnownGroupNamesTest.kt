package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppKnownGroupNamesTest {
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
