package co.sanaa.agent.actions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsReceiptNavigationPolicyTest {
    private val ownGallery = listOf("@soko24-co", "Analytics", "Edit channel", "Home", "Shorts", "Navigate up", "Latest", "Leather Shoes, No views, Notice - play Short")
    @Test fun capturedOwnGalleryHasOneSafeExplicitLibraryReturn() {
        assertTrue(ShortsReceiptNavigationPolicy.canLeaveOwnGallery(ownGallery, "@soko24-co"))
    }
    @Test fun otherOrAmbiguousAccountCannotAuthorizeNavigation() {
        assertFalse(ShortsReceiptNavigationPolicy.canLeaveOwnGallery(ownGallery, "@other"))
        assertFalse(ShortsReceiptNavigationPolicy.canLeaveOwnGallery(ownGallery + "@other", "@soko24-co"))
        assertFalse(ShortsReceiptNavigationPolicy.canLeaveOwnGallery(ownGallery, ""))
    }
    @Test fun uploadEditorAndAlreadyReachedLibraryRemainUntouched() {
        for (control in listOf("Add details", "Upload", "Upload Short", "Uploading", "Retry", "Save draft", "Discard", "Description", "Your videos"))
            assertFalse(control, ShortsReceiptNavigationPolicy.canLeaveOwnGallery(ownGallery + control, "@soko24-co"))
    }
    @Test fun arbitraryScreenOrPublicChannelIsInsufficient() {
        for (required in listOf("Analytics", "Edit channel", "Home", "Shorts", "Navigate up"))
            assertFalse(required, ShortsReceiptNavigationPolicy.canLeaveOwnGallery(ownGallery - required, "@soko24-co"))
    }
}
