package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

/**
 * Focused unit tests for G3 Automatic Channel Selection.
 * 
 * Each test validates a deterministic rule that can be verified locally
 * without an Android device. These cover the exact-channel dispatch blocking
 * logic and ensure the saved destination is never overwritten on zero/multiple/
 * invalid handles or stale-editor ambiguity.
 * 
 * Contract notes (do not weaken):
 * - fromOwnerSurface preserves the original handle case; dispatch comparison
 *   is case-insensitive (ShortsMediaPolicy.equals(..., true)).
 * - Legacy owner detection intentionally accepts Switch account + Your videos
 *   without requiring Google Account.
 * - Never accepts recommendation/video/channel content surfaces.
 * - Zero/multiple/invalid handles leave the prior destination unchanged.
 */
class YouTubeChannelIdentityTest {
    @Test fun managedOwnerChannelRequiresBothControlsAndOneHandle() {
        assertEquals("@soko24-co", YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Analytics", "Edit channel", "@soko24-co")))
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(listOf("Edit channel", "@soko24-co")))
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(listOf("Analytics", "@soko24-co")))
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Analytics", "Edit channel", "@soko24-co", "@another-channel")))
    }

    /** Zero handles on an owner-account surface → null, destination unchanged. */
    @Test fun zeroHandlesOnOwnerSurface_returnsNull() {
        // Legacy pattern with no handles (Switch account + Google Account + Your videos, no handles)
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Switch account", "Google Account", "Your videos")))
        // Current pattern with no handles (Accounts + View channel + Your videos, no handles)
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos")))
        // Legacy pattern with non-handle labels only
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Switch account", "Google Account", "Your videos", "Subscribe", "Shorts")))
    }

    /** Multiple handles on an owner-account surface → null, destination unchanged. */
    @Test fun multipleHandlesOnOwnerSurface_returnsNull() {
        // Two valid handles with legacy pattern
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Switch account", "Google Account", "Your videos", "@soko24-co", "@another-channel")))
        // Two valid handles with current pattern + extra text
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "@soko24-co", "@another-channel", "History")))
    }

    /** Invalid handle (no @ prefix) on owner surface → null, destination unchanged. */
    @Test fun invalidHandleNoAt_returnsNull() {
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "soko24-co")))
        // Capitalized without @ prefix
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "Soko24-Co")))
    }

    /** Invalid handle (too short, @ + 2 chars = 3 total) → null. */
    @Test fun invalidHandleTooShort_returnsNull() {
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "@so")))
    }

    /** Invalid handle (too long, >101 chars including @) → null. */
    @Test fun invalidHandleTooLong_returnsNull() {
        val longHandle = "@" + "a".repeat(102)
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", longHandle)))
    }

    /** Invalid handle (contains whitespace) → null. */
    @Test fun invalidHandleWhitespace_returnsNull() {
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "@soko 24-co")))
    }

    /** Invalid handle (contains /\\?#) → null. */
    @Test fun invalidHandleSpecialChars_returnsNull() {
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "@soko/24-co")))
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "@soko\\24-co")))
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "@soko?24-co")))
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "@soko#24-co")))
    }

    /** Non-owner surface (current pattern without required elements) → null. */
    @Test fun nonOwnerSurface_returnsNull() {
        // Current pattern missing "Accounts"
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("View channel", "Your videos", "@soko24-co")))
        // Current pattern missing "Your videos"
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel")))
        // Random labels with a handle but no owner surface pattern (recommendations)
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Recommendations", "@soko24-co", "Up next")))
        // Video author surface (not owner)
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Subscribed", "Uploads", "@creator-name")))
    }

    /** Valid single handle from legacy pattern → returns the handle. */
    @Test fun validSingleHandleLegacyPattern_returnsHandle() {
        val controls = listOf("Switch account", "Google Account", "Your videos")
        assertEquals("@soko24-co", YouTubeChannelIdentity.fromOwnerSurface(controls + "@soko24-co"))
    }

    /** Valid single handle from current pattern → returns the handle. */
    @Test fun validSingleHandleCurrentPattern_returnsHandle() {
        assertEquals("@soko24-co", YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "@soko24-co", "History")))
    }

    /** Current pattern with @another-channel alongside @soko24-co → null (multiple). */
    @Test fun multipleHandlesCurrentPattern_returnsNull() {
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Accounts", "View channel", "Your videos", "@soko24-co", "@another-channel")))
    }

    /** Current pattern with only "Accounts" and "View channel" (no "Your videos") → null. */
    @Test fun incompleteCurrentPattern_returnsNull() {
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(listOf("Accounts", "View channel")))
    }

    /** Legacy owner detection intentionally accepts Switch account + Your videos
     *  without requiring Google Account. */
    @Test fun legacyOwnerAcceptsSwitchAccountPlusYourVideos() {
        // Switch account + Your videos (no Google Account) → valid legacy pattern
        val result = YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Switch account", "Other text", "Your videos", "@soko24-co"))
        assertNotNull(result)
        assertEquals("@soko24-co", result)
    }

    /** Legacy owner detection returns null when Switch account is present
     *  but neither Google Account nor Your videos is present. */
    @Test fun legacyOwnerNoGoogleAccountNoYourVideos_returnsNull() {
        // Switch account + random text only, no Google Account, no Your videos
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(
            listOf("Switch account", "Some other text", "@soko24-co")))
    }

    /** Single handle from legacy pattern with extra trailing text → null (not distinct). */
    @Test fun singleHandleWithExtraText_returnsNull() {
        val controls = listOf("Switch account", "Google Account", "Your videos")
        // " @soko24-co more text" has extra text after the handle, making it non-distinct
        assertNull(YouTubeChannelIdentity.fromOwnerSurface(controls + "@soko24-co more text"))
    }
}
