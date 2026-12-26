package co.sanaa.agent.core.social

import org.junit.Assert.*
import org.junit.Test

class TikTokProfileIdentityTest {
    @Test fun conflictingExplicitHandleCannotBorrowTheShopDisplayNameForOwnAdReplies() {
        for (display in listOf("Different.Shop", "@different.shop")) {
            assertFalse(TikTokProfileIdentity.matchesOwnPost(" @different.shop ", display, "@current_shop"))
            assertTrue(TikTokProfileIdentity.isOwnCreator("@different.shop", display, "@current_shop"))
        }
        assertFalse(TikTokProfileIdentity.matchesOwnPost("@ current_shop", "Current Shop", "@current_shop"))
        assertFalse(TikTokProfileIdentity.matchesOwnPost("Current Shop", "Current Shop", ""))
    }

    @Test fun ownAdCreatorStillMatchesTheExactHandleOrObservedPlainDisplayName() {
        for (author in listOf(" @Current_Shop ", "current_shop", "Current Shop")) {
            assertTrue(TikTokProfileIdentity.matchesOwnPost(author, "Current Shop", "@current_shop"))
        }
        assertFalse(TikTokProfileIdentity.matchesOwnPost("Another Shop", "Current Shop", "@current_shop"))
    }

    @Test fun ownerControlsAreCaseInsensitive() {
        assertTrue(TikTokProfileIdentity.hasOwnerControls(listOf("Edit profile", "followers")))
        assertTrue(TikTokProfileIdentity.hasOwnerControls(listOf("Business Suite", "Followers")))
        assertFalse(TikTokProfileIdentity.hasOwnerControls(listOf("@mention", "Followers")))
    }

    @Test fun genericParserRejectsAmbiguousCaptionMentions() {
        assertNull(TikTokProfileIdentity.handle(listOf("Edit", "Followers", "@owner", "@captionMention")))
        assertEquals("@owner", TikTokProfileIdentity.handle(listOf("Edit", "Followers", "@owner")))
    }

    @org.junit.Test fun observedOwnerHeaderIsNotConfusedWithHandlesInOwnPostTiles() {
        assertEquals("@owner", TikTokProfileIdentity.handle(
            listOf("Business Suite", "Followers", "@owner", "@captionMention"), listOf("@owner", "@owner")))
    }
    @org.junit.Test fun conflictingHeaderHandlesAndMissingOwnerControlsStayBlocked() {
        assertNull(TikTokProfileIdentity.handle(listOf("Business Suite", "Followers", "@owner"), listOf("@owner", "@other")))
        assertNull(TikTokProfileIdentity.handle(listOf("Followers", "@owner"), listOf("@owner")))
    }
}
