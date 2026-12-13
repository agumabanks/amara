package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class InstagramReceiptPolicyTest {
    @Test fun unrelatedFailedRowDoesNotProveOrDisproveThisPublication() {
        assertFalse(InstagramReceiptPolicy.verified(false,false,false,false,true))
        assertTrue(InstagramReceiptPolicy.verified(true,true,true,false,true))
    }
    @Test fun completionWithoutTheExactCaptionAndAccountCannotVerify() {
        assertFalse(InstagramReceiptPolicy.verified(true,false,true,false,true))
        assertFalse(InstagramReceiptPolicy.verified(true,true,false,false,true))
    }
    @Test fun draftOrUnattemptedContentNeverBecomesPublished() {
        assertFalse(InstagramReceiptPolicy.verified(true,true,true,true,true))
        assertFalse(InstagramReceiptPolicy.verified(true,true,true,false,false))
    }
    @Test fun ownPublishedReelAfterThisUploadsProgressCanVerifyWithoutToast() {
        assertTrue(InstagramReceiptPolicy.uploading(listOf("Sharing to Reels… • 44.1%")))
        assertFalse(InstagramReceiptPolicy.uploading(listOf("44 likes","Old upload failed","Sharing… 101%")))
        assertTrue(InstagramReceiptPolicy.uploading(listOf("Sharing… 14,5\u202f%")))
        assertTrue(InstagramReceiptPolicy.verified(false,true,true,false,true,true,true))
        assertFalse(InstagramReceiptPolicy.verified(false,true,true,false,true,false,true))
        assertFalse(InstagramReceiptPolicy.verified(false,true,true,false,true,true,false))
        assertFalse(InstagramReceiptPolicy.verified(false,false,true,false,true,true,true))
        assertFalse(InstagramReceiptPolicy.verified(false,true,false,false,true,true,true))
    }


    @Test fun matchingOlderPostWhileUploadIsActiveNeverCounts() {
        assertFalse(InstagramReceiptPolicy.verified(true,true,true,false,true,true,true,true))
        assertFalse(InstagramReceiptPolicy.verified(false,true,true,false,true,true,true,true))
    }
}
