package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class ShortsCurrentLibraryTest {
    private val library=listOf("Accounts","Soko 24","@soko24-co","View channel","Get Premium","History","Your videos","You","Settings")
    @Test fun capturedNativeHandleAllowsDirectOwnUploadsWithoutGalleryDetour() {
        assertTrue(ShortsReceiptNavigationPolicy.currentOwnLibrary(library,"@soko24-co"))
    }
    @Test fun displayNameOrPublicChannelAloneCannotAuthorizeOwnUploads() {
        assertFalse(ShortsReceiptNavigationPolicy.currentOwnLibrary(library-"@soko24-co","@soko24-co"))
        assertFalse(ShortsReceiptNavigationPolicy.currentOwnLibrary(listOf("@soko24-co","Your videos"),"@soko24-co"))
    }
    @Test fun differentOrConflictingHandlesAndAccountWarningsRemainHeld() {
        assertFalse(ShortsReceiptNavigationPolicy.currentOwnLibrary(library,"@other"))
        assertFalse(ShortsReceiptNavigationPolicy.currentOwnLibrary(library+"@other","@soko24-co"))
        for(control in listOf("Choose account","Switch account","Add account","Upload Short","Discard","Save draft","Add details"))
            assertFalse(control,ShortsReceiptNavigationPolicy.currentOwnLibrary(library+control,"@soko24-co"))
    }
    @Test fun directNavigationStillCannotProveHistoricalPublishedRow() {
        val proof=ShortsUploadRowProof("Exact title","@soko24-co","Public")
        assertTrue(ShortsReceiptNavigationPolicy.currentOwnLibrary(library,"@soko24-co"))
        proof.anchorOwnChannel("@soko24-co")
        assertFalse(proof.observe(listOf("Your videos"),listOf("Exact title","Public","Published")))
        assertFalse(proof.progressObserved)
    }
}
