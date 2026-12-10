package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class ShortsAudienceNavigationPolicyTest {
    @Test fun observedRadioPageSupportsEitherConfiguredAudience() {
        val page=listOf("Select audience","Yes, it's made for kids","No, it's not made for kids","Back")
        assertTrue(ShortsAudienceNavigationPolicy.choiceReady(page,false))
        assertTrue(ShortsAudienceNavigationPolicy.choiceReady(page,true))
        assertEquals("No, it's not made for kids",ShortsAudienceNavigationPolicy.choice(false))
    }
    @Test fun detailsOrAnUnscopedPhraseCannotMasqueradeAsTheRadioPage() {
        assertFalse(ShortsAudienceNavigationPolicy.choiceReady(listOf("Add details","Select audience","No, it's not made for kids"),false))
        assertFalse(ShortsAudienceNavigationPolicy.choiceReady(listOf("No, it's not made for kids"),false))
        assertFalse(ShortsAudienceNavigationPolicy.choiceReady(listOf("Select audience"),false))
    }
    @Test fun warningAndWrongChoiceKeepPreparationHeld() {
        assertFalse(ShortsAudienceNavigationPolicy.choiceReady(listOf("Select audience","Yes, it's made for kids"),false))
        assertFalse(ShortsAudienceNavigationPolicy.choiceReady(listOf("Select audience","No, it's not made for kids","Security verification"),false))
    }
}
