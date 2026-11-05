package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.work.WorkExecutor
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class MaintenanceAuthorizationTest {
    private lateinit var context: Context
    private val old = SideEffectTransaction("old", CapabilityIds.BROADCAST_GROUP_WHATSAPP,
        "Synthetic group", ContentHashing.hash("Original content"), null,
        SideEffectState.UNCERTAIN, 100, 150, "Unknown native result")
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext()
        context.deleteDatabase(AmaraMemory.DATABASE_NAME)
        listOf("owner_backlog_archive","owner_group_campaign_restarts").forEach {
            context.getSharedPreferences(it,0).edit().clear().commit()
        }
    }
    @Test fun groupRecoveryReadsAllBlockingStatesAndCountsAliasesOnlyOnce() {
        AmaraMemory(context).use { memory ->
            listOf(SideEffectState.CLAIMED, SideEffectState.ACTING, SideEffectState.VERIFICATION_PENDING,
                SideEffectState.UNCERTAIN, SideEffectState.VERIFIED).forEach { state ->
                memory.upsertSideEffectTransaction(old.copy(idempotencyKey=state.name, state=state))
            }
            memory.upsertSideEffectTransaction(old.copy(idempotencyKey="other", target="Other group"))
            memory.upsertSideEffectTransaction(old.copy(idempotencyKey="renamed", target="Original name"))
            val found=memory.groupRecoveryCandidates(listOf(old.target, old.target, "Original name"))
            assertEquals(5,found.size)
            assertEquals(setOf("CLAIMED","ACTING","VERIFICATION_PENDING","UNCERTAIN","renamed"),
                found.map { it.idempotencyKey }.toSet())
        }
    }
    private fun legacyArchive() {
        context.getSharedPreferences("owner_backlog_archive",0).edit()
            .putString(OwnerBacklogArchive.fingerprint(old),
                JSONObject().put("at",200).put("delivery_verified",false).put("disposition","no_longer_needed").toString())
            .commit()
    }
    @Test fun legacyArchiveCannotReleaseEffectiveHoldAndSurvivesReopen() {
        legacyArchive()
        val prefs=context.getSharedPreferences("owner_backlog_archive",0)
        val before=prefs.all.toMap()
        AmaraMemory(context).use { memory ->
            memory.upsertSideEffectTransaction(old)
            assertEquals(listOf(old),memory.activeSideEffectTransactions())
            assertEquals(listOf(old),memory.unresolvedSideEffectTransactions(old.capability))
            assertEquals(1,memory.unresolvedGroupEffectCount(old.target))
            assertTrue(memory.archivedContentBlocks(old.capability,old.target,old.contentHash))
        }
        AmaraMemory(context).use {
            assertEquals(listOf(old),it.activeSideEffectTransactions())
            assertEquals(old,it.findSideEffectTransaction(old.idempotencyKey))
        }
        assertEquals(before,prefs.all)
    }
    @Test fun legacyArchiveStillRejectsSameContentUnderNewKey() = runBlocking {
        legacyArchive()
        AmaraMemory(context).use { memory ->
            memory.upsertSideEffectTransaction(old)
            var sends=0
            val result=SideEffectRunner(SideEffectLedger.from(memory)).execute(
                old.capability,"new-key",old.target,"Original content",
                inputs=mapOf("target" to old.target,"content" to "Original content"),
                act={sends++;true},verify={VerificationEvidence(true,1.0,"com.whatsapp","sent",300)})
            assertTrue(result is SideEffectOutcome.Rejected)
            assertEquals(0,sends)
            assertEquals(old,memory.findSideEffectTransaction("old"))
        }
    }
    @Test fun explicitRetirementRetainsExistingDuplicateProtection() {
        legacyArchive()
        val archive=OwnerBacklogArchive(context)
        assertFalse(archive.contains(old))
        assertEquals(1,archive.retire(listOf(old),200,250))
        assertTrue(archive.contains(old))
        assertTrue(archive.recorded(old))
        assertFalse(archive.contains(old.copy(target="Other group")))
    }
    @Test fun legacyCampaignCannotGrantPermissionButItsEvidenceRemains() {
        val restarts=OwnerGroupCampaignRestart(context)
        restarts.authorize("group","shop",listOf(old),setOf("listing"),setOf("caption"),200)
        val prefs=context.getSharedPreferences("owner_group_campaign_restarts",0)
        val id=prefs.getString("latest:group",null)!!
        val legacy=JSONObject(prefs.getString(id,null)!!).apply {remove("authorization")}.toString()
        prefs.edit().putString(id,legacy).commit()
        assertNull(restarts.latest("group"))
        assertFalse(OwnerGroupCampaignRestart.permits(restarts.latest("group"),"group","shop",201,old))
        assertEquals(legacy,prefs.getString(id,null))
        restarts.authorize("group","shop",listOf(old),setOf("listing"),setOf("caption"),300)
        assertTrue(OwnerGroupCampaignRestart.permits(restarts.latest("group"),"group","shop",301,old))
        assertFalse(OwnerGroupCampaignRestart.permits(restarts.latest("group"),"other","shop",301,old))
    }
    @Test fun malformedAuthorizationFailsClosed() {
        context.getSharedPreferences("owner_backlog_archive",0).edit()
            .putString(OwnerBacklogArchive.fingerprint(old),"{broken").commit()
        assertFalse(OwnerBacklogArchive(context).contains(old))
        assertTrue(OwnerBacklogArchive(context).recorded(old))
    }
    @Test fun reviewRetainsSpecificTimeoutAndHandoffFailuresWithoutRetryAuthority() {
        val timeout="Reply model preparation failed: TIMEOUT; no send attempted"
        val handoff="Customer acknowledgement verified, but manager handoff is unavailable; owner action required"
        assertEquals(timeout,WorkExecutor.inboundReviewReason(timeout))
        assertEquals(handoff,WorkExecutor.inboundReviewReason(handoff))
        assertEquals("reply_context_or_delivery_unresolved",WorkExecutor.inboundReviewReason(null))
        assertEquals("reply_context_or_delivery_unresolved",WorkExecutor.inboundReviewReason(" "))
        assertEquals(500,WorkExecutor.inboundReviewReason("x".repeat(700)).length)
    }
    @Test fun freshOwnerRestartRetainsLegacyExclusionsWhenOldQueuePayloadIsGone() {
        val prefs=context.getSharedPreferences("owner_group_campaign_restarts",0)
        val legacy=JSONObject().put("group_id","group").put("scope","shop").put("at",200)
            .put("effects",org.json.JSONArray().put("untrusted-old-effect"))
            .put("listings",org.json.JSONArray().put("legacy-listing"))
            .put("captions",org.json.JSONArray().put("legacy-caption"))
        prefs.edit().putString("restart:legacy",legacy.toString()).putString("latest:group","restart:legacy").commit()
        val restarts=OwnerGroupCampaignRestart(context)
        assertNull(restarts.latest("group"))
        val fresh=restarts.authorize("group","shop",listOf(old),setOf("new-listing"),setOf("new-caption"),300)
        assertEquals(setOf("legacy-listing","new-listing"),fresh.excludedListings)
        assertEquals(setOf("legacy-caption","new-caption"),fresh.excludedCaptions)
        assertEquals(setOf(OwnerGroupCampaignRestart.fingerprint(old)),fresh.retiredEffects)
        assertEquals(fresh,restarts.latest("group"))
        assertFalse(OwnerGroupCampaignRestart.permits(fresh,"group","shop",301,old.copy(idempotencyKey="untrusted-old-effect")))
    }
    @Test fun legacyConstraintsNeverCrossGroupOrShopAndSurviveLaterRestarts() {
        val restarts=OwnerGroupCampaignRestart(context)
        restarts.authorize("group","shop",listOf(old),setOf("keep"),setOf("keep-caption"),200)
        val next=restarts.authorize("group","shop",listOf(old),emptySet(),emptySet(),300)
        assertEquals(setOf("keep"),next.excludedListings)
        assertEquals(setOf("keep-caption"),next.excludedCaptions)
        assertTrue(restarts.authorize("other","shop",listOf(old),emptySet(),emptySet(),400).excludedListings.isEmpty())
        assertTrue(restarts.authorize("group","other-shop",listOf(old),emptySet(),emptySet(),500).excludedCaptions.isEmpty())
    }
}
