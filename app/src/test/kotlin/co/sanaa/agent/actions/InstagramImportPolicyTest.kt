package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class InstagramImportPolicyTest {
    @Test fun cachedOwnProfileCannotBeAcceptedAsShareEditor() {
        assertFalse(InstagramImportPolicy.ready("com.instagram.android",true,listOf("Edit profile","Share profile","Reel"),null,"public caption",true))
        assertFalse(InstagramImportPolicy.ready("com.instagram.android",true,listOf("soko24.co","160 posts"),null,"public caption",true))
    }
    @Test fun exactAppAndObservedEditorAreRequiredAcrossTransitions() {
        assertFalse(InstagramImportPolicy.ready("android",true,listOf("Next"),null,"public caption",true))
        assertFalse(InstagramImportPolicy.ready("com.instagram.android",false,listOf("Next"),null,"public caption",true))
        assertTrue(InstagramImportPolicy.ready("com.instagram.android",true,listOf("Next"),null,"public caption",true))
        assertTrue(InstagramImportPolicy.ready("com.instagram.android",true,listOf("Feed"),null,"public caption",false))
    }
    @Test fun prefilledMultilineCaptionQualifiesOnlyInActualPublicationEditor() {
        val caption="Product\nPrice\nShopping link"
        assertTrue(InstagramImportPolicy.ready("com.instagram.android",true,listOf("New reel","Share"),caption,caption,true))
        assertFalse(InstagramImportPolicy.ready("com.instagram.android",true,listOf("Search"),caption,caption,true))
    }
}
