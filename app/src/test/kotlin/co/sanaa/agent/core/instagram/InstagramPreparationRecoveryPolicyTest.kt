package co.sanaa.agent.core.instagram
import org.junit.Assert.*
import org.junit.Test
class InstagramPreparationRecoveryPolicyTest {
    private val base="instagram:shop:328:41:content"
    @Test fun untouchedContentUsesItsOriginalPublicationKey() {
        assertEquals(base,InstagramPreparationRecoveryPolicy.proposal(base,emptyMap(),false,234))
    }
    @Test fun completedPreparationWithoutReceiptGetsOneNewBuildEpisode() {
        val known=mapOf(base to "COMPLETED")
        val recovered=InstagramPreparationRecoveryPolicy.proposal(base,known,false,234)!!
        assertNotEquals(base,recovered)
        assertNull(InstagramPreparationRecoveryPolicy.proposal(base,known+(recovered to "COMPLETED"),false,234))
        assertNotNull(InstagramPreparationRecoveryPolicy.proposal(base,known+(recovered to "COMPLETED"),false,235))
    }
    @Test fun anyPublicationRecordBlocksRecoveryRegardlessOfDeliveryState() {
        assertNull(InstagramPreparationRecoveryPolicy.proposal(base,mapOf(base to "COMPLETED"),true,234))
        assertFalse(InstagramPreparationRecoveryPolicy.matches(InstagramPreparationRecoveryPolicy.recoveryKey(base,234),base,234,true))
        assertTrue(InstagramPreparationRecoveryPolicy.matches(base,base,234,true))
    }
    @Test fun runningPendingOrOwnerClosedJobsAreNeverReopened() {
        for(state in listOf("IN_FLIGHT","PENDING","OWNER_CLOSED"))
            assertNull(InstagramPreparationRecoveryPolicy.proposal(base,mapOf(base to state),false,234))
    }
    @Test fun recoveryEpisodeMustMatchExactContentAndCurrentBuild() {
        val key=InstagramPreparationRecoveryPolicy.recoveryKey(base,234)
        assertTrue(InstagramPreparationRecoveryPolicy.matches(key,base,234,false))
        assertFalse(InstagramPreparationRecoveryPolicy.matches(key,base,235,false))
        assertFalse(InstagramPreparationRecoveryPolicy.matches(key,base+"other",234,false))
    }
    @Test fun historicalRecoveryReceiptsPreventRepublicationAcrossBuilds() {
        assertTrue(InstagramPreparationRecoveryPolicy.hasPublicationHistory(base,listOf(base)))
        assertTrue(InstagramPreparationRecoveryPolicy.hasPublicationHistory(base,listOf(InstagramPreparationRecoveryPolicy.recoveryKey(base,236))))
        assertFalse(InstagramPreparationRecoveryPolicy.hasPublicationHistory(base,listOf(base+"different:preparation:236")))
        assertEquals(base,InstagramPreparationRecoveryPolicy.publicationKey(base))
        assertNull(InstagramPreparationRecoveryPolicy.proposal(base,mapOf(base to "COMPLETED"),
            InstagramPreparationRecoveryPolicy.hasPublicationHistory(base,listOf(InstagramPreparationRecoveryPolicy.recoveryKey(base,236))),238))
    }

    @Test fun sameBuildPreparationRenewsOnlyAfterCooldownAndOnlyOncePerFailure() {
        val first=InstagramPreparationRecoveryPolicy.recoveryKey(base,241)
        val known=mapOf(base to "COMPLETED",first to "COMPLETED")
        assertNull(InstagramPreparationRecoveryPolicy.renewableProposal(base,known,false,241,999,1000))
        val retry=InstagramPreparationRecoveryPolicy.renewableProposal(base,known,false,241,1000,1000)!!
        assertEquals("$first:retry:1000",retry)
        assertTrue(InstagramPreparationRecoveryPolicy.matches(retry,base,241,false))
        assertFalse(InstagramPreparationRecoveryPolicy.matches(retry,base,240,false))
        assertNull(InstagramPreparationRecoveryPolicy.renewableProposal(base,known+(retry to "COMPLETED"),false,241,5000,1000))
        assertNotNull(InstagramPreparationRecoveryPolicy.renewableProposal(base,known+(retry to "COMPLETED"),false,241,6000,6000))
    }
    @Test fun anyHistoricalOwnerOrActiveEpisodeStopsRenewal() {
        val first=InstagramPreparationRecoveryPolicy.recoveryKey(base,241)
        for(status in listOf("PENDING","IN_FLIGHT","OWNER_CLOSED","NEEDS_REVIEW")) {
            val known=mapOf(base to "COMPLETED",first to "COMPLETED","$first:retry:1000" to status)
            assertNull(InstagramPreparationRecoveryPolicy.renewableProposal(base,known,false,241,6000,1000))
        }
    }
    @Test fun renewedPreparationsNeverReplayExistingPublication() {
        val first=InstagramPreparationRecoveryPolicy.recoveryKey(base,241)
        assertNull(InstagramPreparationRecoveryPolicy.renewableProposal(base,mapOf(base to "COMPLETED",first to "COMPLETED"),true,241,6000,1000))
        assertFalse(InstagramPreparationRecoveryPolicy.matches("$first:retry:1000",base,241,true))
        assertEquals(base,InstagramPreparationRecoveryPolicy.publicationKey(base))
        assertTrue(InstagramPreparationRecoveryPolicy.hasPublicationHistory(base,listOf("$first:retry:1000")))
    }

    @Test fun fourPreparationEpisodesStopOnlyThisCreative() {
        val first=InstagramPreparationRecoveryPolicy.recoveryKey(base,520)
        val rows=listOf(base,first,"$first:retry:20","$first:retry:30").associateWith { "COMPLETED" }
        assertNull(InstagramPreparationRecoveryPolicy.renewableProposal(base,rows,false,520,50,40))
        assertEquals("fresh",InstagramPreparationRecoveryPolicy.renewableProposal("fresh",rows,false,520,50,0))
    }
}
