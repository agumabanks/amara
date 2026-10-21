package co.sanaa.agent.core.work

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Guard the automatic entry point as well as the persisted authorization semantics. */
class NightlyAuthorizationBoundaryTest {
    @Test fun nightlyCannotMintOwnerActionsOrHideUnansweredWork() {
        val source=sequenceOf(File("src/main/kotlin"),File("app/src/main/kotlin"))
            .map { File(it,"co/sanaa/agent/core/work/NightlyDoctorCleanup.kt") }.first { it.exists() }.readText()
        for(call in listOf("OwnerBacklogCleanup(context).run","OwnerGroupCampaignRestart(context).authorize",
            "groupSettings.update","resetPublishingBefore","closeReviews(","CustomerRecoveryCases("))
            assertFalse("Automatic maintenance must not call $call",source.contains(call))
        assertTrue(source.contains("holdStaleOrphanTransactions"))
        assertTrue(source.contains("reclaimOldVerified"))
        assertTrue(source.contains("compactPendingBacklog"))
    }
    @Test fun durableRetirementRequiresPersistedAcknowledgmentBeforeRuntimeStarts() {
        val root=sequenceOf(File("src/main/kotlin"),File("app/src/main/kotlin")).first { it.exists() }
        val source=File(root,"co/sanaa/agent/workers/AgentWorkers.kt").readText()
            .substringAfter("class OwnerBacklogCleanupWorker")
        val guard=source.indexOf("inputData.getBoolean(\"explicit_owner_retirement_v1\", false)")
        assertTrue(guard>=0)
        assertTrue(guard<source.indexOf("AgentRuntime.get"))
        val receiver=File(root,"co/sanaa/agent/receivers/ProofOfConceptReceiver.kt").readText()
            .substringAfter("co.sanaa.agent.action.TEST_RETIRE_OWNER_BACKLOG")
            .substringBefore("co.sanaa.agent.action.ENABLE_BUSINESS_ACTIVITY_CYCLE")
        assertTrue(receiver.indexOf("acknowledge_unknown")<receiver.indexOf("explicit_owner_retirement_v1"))
        assertTrue(receiver.contains("explicit_owner_retirement_v1"))
    }
}
