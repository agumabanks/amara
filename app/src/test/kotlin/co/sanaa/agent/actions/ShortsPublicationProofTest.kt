package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class ShortsPublicationProofTest {
    private val metadata = listOf("Go to channel @soko24-co", "Self-Inking Stamp", "Public")
    private fun proof() = ShortsPublicationProof("Self-Inking Stamp", "@soko24-co", "Public")

    @Test fun historicalSameHeadlineMetadataNeverProvesFreshUpload() {
        assertFalse(proof().observe(metadata))
        assertFalse(proof().observe(metadata + "Published"))
    }
    @Test fun completionWithoutObservedMatchingProgressRemainsUnknown() {
        assertFalse(proof().observe(metadata + "Upload complete"))
    }
    @Test fun matchingProgressThenExplicitCompletionQualifies() {
        val proof = proof()
        assertFalse(proof.observe(metadata + "Uploading 40%"))
        assertTrue(proof.observe(metadata + "Upload complete"))
    }
    @Test fun unassociatedPercentAndOtherTitleProgressDoNotQualify() {
        val proof = proof()
        assertFalse(proof.observe(metadata + "40%"))
        assertFalse(proof.observe(listOf("@soko24-co", "Different Short", "Public", "Uploading")))
        assertFalse(proof.observe(metadata + "Upload complete"))
    }
    @Test fun channelOrVisibilityDriftInvalidatesEarlierProgress() {
        for (changed in listOf(listOf("@other", "Self-Inking Stamp", "Public"),
            listOf("@soko24-co", "Self-Inking Stamp", "Private"))) {
            val proof = proof()
            proof.observe(metadata + "Uploading")
            assertFalse(proof.observe(changed + "Upload complete"))
            assertFalse(proof.observe(metadata + "Upload complete"))
        }
    }
    @Test fun staleEditorOrPlatformWarningCannotCertifyCompletion() {
        for (blocker in listOf("Add details", "Captcha")) {
            val proof = proof()
            proof.observe(metadata + "Uploading…")
            assertFalse(proof.observe(metadata + listOf("Upload complete", blocker)))
            assertFalse(proof.observe(metadata + "Upload complete"))
        }
    }
    @Test fun ongoingUploadAndGenericPublishedLabelRemainUnknown() {
        val proof = proof()
        assertFalse(proof.observe(metadata + listOf("Uploading", "Upload complete")))
        assertFalse(proof.observe(metadata + "Published"))
    }
    @Test fun leavingTheMatchingSurfaceRequiresNewProgressEvidence() {
        val proof = proof()
        proof.observe(metadata + "Uploading...")
        assertFalse(proof.observe(listOf("Home", "Subscriptions")))
        assertFalse(proof.observe(metadata + "Upload complete"))
    }

    @Test fun localizedProgressIsBoundToOneUploadAndValidPercent() {
        for(label in listOf("Uploading… 52.3%","Uploading\u00a025,1\u202f%","Uploading 100%")) {
            val p=proof()
            assertFalse(p.observe(metadata+label))
            assertTrue(p.observe(metadata+"Upload complete"))
        }
        for(label in listOf("Uploading 101%","Uploading 100.1%","22%","Uploading 22% failed","Uploading another")) {
            assertFalse(ShortsUploadRowProof.uploading(label))
        }
    }
}
