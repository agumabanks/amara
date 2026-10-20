package co.sanaa.agent.actions
import co.sanaa.agent.core.social.TikTokProfileIdentity
import org.junit.Assert.*
import org.junit.Test

class TikTokSwitchedProfileTest {
    @Test fun personalOwnerLayoutRequiresStudioMenuFollowersAndUniqueHeader() {
        val labels=listOf("TikTok Studio","Profile menu","Followers")
        assertEquals("@fixture",TikTokProfileIdentity.handle(labels,listOf("@fixture")))
        for(control in labels) assertNull(TikTokProfileIdentity.handle(labels-control,listOf("@fixture")))
        assertNull(TikTokProfileIdentity.handle(labels,listOf("@fixture","@other")))
        assertNull(TikTokProfileIdentity.handle(listOf("Follow","Followers","TikTok Studio"),listOf("@other")))
    }
    @Test fun recognizingAChangedOwnAccountNeverMakesItTheConfiguredPostingDestination() {
        val observed=TikTokProfileIdentity.handle(listOf("TikTok Studio","Profile menu","Followers"),listOf("@personal"))!!
        assertFalse(TikTokPublicationSearch.accountMatches(observed,"@shop"))
        assertTrue(TikTokPublicationSearch.accountMatches("@SHOP","@shop"))
    }
    @Test fun pinnedBadgesAreExcludedButCaptionMentionsDoNotHideOrdinaryTiles() {
        assertTrue(TikTokPublicationSearch.pinned(listOf("120","Pinned")))
        assertTrue(TikTokPublicationSearch.pinned(listOf(" pinned post ")))
        assertFalse(TikTokPublicationSearch.pinned(listOf("A pinned post in my catalogue")))
        assertFalse(TikTokPublicationSearch.pinned(listOf("Latest","120")))
    }
}
