package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class ShortsUploadRowProofTest {
    private val screen=listOf("Your videos")
    private val row=listOf("Office Chair","Public")
    private fun proof()=ShortsUploadRowProof("Office Chair","@shop","Public")
    @Test fun freshMatchingRowCompletesWithoutBorrowingAnotherVideosStatus() {
        val p=proof();p.anchorOwnChannel("@shop")
        assertFalse(p.observe(screen,row+"Published"))
        assertFalse(p.observe(screen,row+"Uploading 30%"))
        assertFalse(p.observe(screen+"Upload complete",row))
        assertTrue(p.observe(screen,row+"Published"))
    }
    @Test fun channelAndRowVisibilityRemainRequired() {
        val p=proof();assertFalse(p.observe(screen,row+"Uploading"))
        p.anchorOwnChannel("@other");assertFalse(p.observe(screen,row+"Uploading"))
        p.anchorOwnChannel("@shop");assertFalse(p.observe(screen,listOf("Office Chair","Private","Uploading")))
        assertFalse(p.observe(screen,row+"Upload complete"))
    }
    @Test fun wrongTitleOrMissingRowCannotCompleteAnOlderProgressTransition() {
        val p=proof();p.anchorOwnChannel("@shop");p.observe(screen,row+"Uploading")
        assertFalse(p.observe(screen,listOf("Other video","Public","Uploaded")))
        assertFalse(p.observe(screen,row+"Uploaded"))
        assertFalse(p.observe(screen,null))
    }
    @Test fun accountDriftWarningAndLeavingOwnVideosInvalidateAnchor() {
        for(changed in listOf(listOf("Your videos","@other"),listOf("Your videos","Captcha"),listOf("Home"))) {
            val p=proof();p.anchorOwnChannel("@shop");p.observe(screen,row+"Uploading")
            assertFalse(p.observe(changed,row+"Uploaded"));assertFalse(p.observe(screen,row+"Uploaded"))
        }
    }
}
