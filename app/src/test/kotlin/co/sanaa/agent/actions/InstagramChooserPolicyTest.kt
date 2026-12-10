package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class InstagramChooserPolicyTest {
    @Test fun chooseExactDestinationInsteadOfMessagesOrStories() {
        assertTrue(InstagramChooserPolicy.destination(listOf("Instagram","Reels"),true))
        assertTrue(InstagramChooserPolicy.destination(listOf("Instagram","Feed"),false))
        for(name in listOf("Messages","Stories","Feed"))assertFalse(InstagramChooserPolicy.destination(listOf("Instagram",name),true))
        assertFalse(InstagramChooserPolicy.destination(listOf("Other app","Reels"),true))
    }
    @Test fun mixedResolverContainerIsNotAnExactRow() {
        assertFalse(InstagramChooserPolicy.destination(listOf("Instagram","Reels","Feed","Messages"),true))
        assertFalse(InstagramChooserPolicy.destination(listOf("Instagram","Reels","Feed"),false))
    }
    @Test fun resolverPackagesDoNotIncludePublicationOrForeignApps() {
        assertTrue(InstagramChooserPolicy.resolver("android"))
        assertTrue(InstagramChooserPolicy.resolver("com.android.intentresolver"))
        assertFalse(InstagramChooserPolicy.resolver("com.instagram.android"))
        assertFalse(InstagramChooserPolicy.resolver("com.whatsapp"))
    }
}
