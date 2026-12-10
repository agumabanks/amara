package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class TikTokStoryPublicationRuleTest {
    private val pkg="com.zhiliaoapp.musically"
    @Test fun toastAndComposerCannotProvePublication() {
        assertFalse(TikTokStoryPublicationRule.matches(pkg,listOf("Story posted"),"Rubber Stamp","@shop",false,1000,1500))
        assertFalse(TikTokStoryPublicationRule.matches(pkg,listOf("Your Story","@shop","Rubber Stamp","Next"),"Rubber Stamp","@shop",false,1000,1500))
        assertFalse(TikTokStoryPublicationRule.matches(pkg,listOf("Your Story","@shop","Rubber Stamp"),"Rubber Stamp","@shop",true,1000,1500))
    }
    @Test fun accountContentAndFreshReadOnlyStoryMustAllMatch() {
        val labels=listOf("Your Story","@shop","Rubber Stamp")
        assertTrue(TikTokStoryPublicationRule.matches(pkg,labels,"Rubber Stamp","@shop",false,1000,1500))
        assertFalse(TikTokStoryPublicationRule.matches(pkg,labels,"Business Cards","@shop",false,1000,1500))
        assertFalse(TikTokStoryPublicationRule.matches(pkg,labels,"Rubber Stamp","@other",false,1000,1500))
        assertFalse(TikTokStoryPublicationRule.matches(pkg,labels,"Rubber Stamp","@shop",false,1000,122000))
    }
}
