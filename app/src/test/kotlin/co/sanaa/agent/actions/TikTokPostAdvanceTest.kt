package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class TikTokPostAdvanceTest {
    private fun post(caption:String,creator:String="creator")=TikTokPostAdvance.Identity(creator,caption)
    @Test fun changedUiIsNotANewPostWhenIdentityIsUnchanged() {
        assertFalse(TikTokPostAdvance.changed(post("same-post"),post("same-post")))
        assertTrue(TikTokPostAdvance.changed(post("before"),post("after")))
    }
    @Test fun unreadableOrBlankPostCannotProveNavigation() {
        for(value in listOf(null,post(""),post(" "),post("caption",creator=""))) {
            assertFalse(TikTokPostAdvance.changed(post("before"),value))
            assertFalse(TikTokPostAdvance.changed(value,post("after")))
        }
    }
    @Test fun collapsedAndExpandedCaptionCannotBecomeFakeNavigation() {
        val full=post("Room decorations for your home and office today")
        val preview=post("Room decorations for your... more")
        assertFalse(TikTokPostAdvance.changed(full,preview))
        assertFalse(TikTokPostAdvance.changed(preview,full))
        assertFalse(TikTokPostAdvance.changed(full,post(full.caption+" less")))
    }
    @Test fun genuineCreatorOrDistinctCaptionChangesProveAnotherReadablePost() {
        assertTrue(TikTokPostAdvance.changed(post("Room decorations",creator="a"),post("Room decorations",creator="b")))
        assertTrue(TikTokPostAdvance.changed(post("Room decorations for your home"),post("Wireless headphones in stock")))
    }
    @Test fun attachedMoreAffordanceIsNotADifferentPost() {
        val full=post("Room decorations for your home and office today")
        for(ending in listOf("...more","…more","… more")) {
            val preview=post("Room decorations for your"+ending)
            assertFalse(TikTokPostAdvance.changed(full,preview))
            assertFalse(TikTokPostAdvance.changed(preview,full))
        }
    }
    @Test fun attachedLessAffordanceCannotInventAdvancement() {
        val full=post("Room decorations for your home and office today")
        assertFalse(TikTokPostAdvance.changed(full,post(full.caption+"…less")))
    }
    @Test fun repeatedReadsAreCountedOnceAndDetectedAcrossNonAdjacentPosts() {
        val tracker=TikTokDiscoveryTracker()
        assertTrue(tracker.observe("a"));assertFalse(tracker.observe("a"))
        assertTrue(tracker.observe("b"));assertFalse(tracker.observe("a"))
        assertFalse(tracker.observe(""));assertEquals(2,tracker.count)
    }
}
