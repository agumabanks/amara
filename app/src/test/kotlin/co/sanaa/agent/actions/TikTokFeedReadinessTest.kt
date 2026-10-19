package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class TikTokFeedReadinessTest {
    @Test fun tabletFeedWithStaleProfileHighlightAndNoLegacyAvatarIsReadable() {
        assertTrue(TikTokFeedReadiness.ready(true,false,false,false,true,true,true,true))
    }
    @Test fun ownerProfileSearchResultsAndAmbiguousPostAreNotAFeed() {
        assertFalse(TikTokFeedReadiness.ready(true,true,true,true,true,true,true,true))
        assertFalse(TikTokFeedReadiness.ready(false,false,false,false,true,true,true,true))
        assertFalse(TikTokFeedReadiness.ready(true,false,false,false,false,true,true,true))
        assertFalse(TikTokFeedReadiness.ready(true,false,false,false,true,false,true,true))
        assertFalse(TikTokFeedReadiness.ready(true,false,false,false,true,true,false,true))
        assertFalse(TikTokFeedReadiness.ready(true,false,false,false,true,true,true,false))
    }
    @Test fun selectedLegacyHomeStillRequiresAnActualFeedControl() {
        assertTrue(TikTokFeedReadiness.ready(true,true,false,true,false,false,false,false))
        assertFalse(TikTokFeedReadiness.ready(true,true,false,false,false,false,false,false))
    }
    @Test fun captionlessObservedFeedPermitsOnlyReadOnlySeek() {
        assertTrue(TikTokFeedReadiness.canSkipUnreadable(true,true,false,false,false))
    }
    @Test fun searchResultsProfilesAndMissingFeedControlCannotSeek() {
        assertFalse(TikTokFeedReadiness.canSkipUnreadable(false,true,false,false,false))
        assertFalse(TikTokFeedReadiness.canSkipUnreadable(true,false,false,false,false))
        assertFalse(TikTokFeedReadiness.canSkipUnreadable(true,true,true,false,false))
    }
    @Test fun accountWarningsStopUnreadableSeek() {
        assertFalse(TikTokFeedReadiness.canSkipUnreadable(true,true,false,false,true))
    }
    @Test fun readablePostsContinueToRequireIdentityBasedAdvancement() {
        assertFalse(TikTokFeedReadiness.canSkipUnreadable(true,true,false,true,false))
    }

    @Test fun capturedCaptionlessOppoFeedCanNavigateWithHeadingAvatarCreatorAndSearch() {
        assertTrue(TikTokFeedReadiness.ready(true,false,false,true,true,true,false,true))
        assertFalse(TikTokFeedReadiness.ready(true,false,false,true,true,false,false,true))
        assertFalse(TikTokFeedReadiness.ready(true,false,false,true,true,true,false,false))
    }

}
