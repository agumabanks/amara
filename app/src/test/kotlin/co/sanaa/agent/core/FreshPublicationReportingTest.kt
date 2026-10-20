package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class FreshPublicationReportingTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val tx=SideEffectTransaction("fresh-fixture",CapabilityIds.POST_YOUTUBE_SHORT,"@fixture","hash",null,SideEffectState.UNCERTAIN,100,200,"original unknown")
    @Before fun reset() {PublicationEvidenceView.resetSharedForTests();context.deleteDatabase("publication_reporting.db");context.deleteDatabase("amara_memory.db")}
    private fun proof(t:SideEffectTransaction=tx)=JSONObject().put("method","new_public_id_after_retained_pre_dispatch_inventory")
        .put("source_key",t.idempotencyKey).put("original_evidence",t.evidence).put("video_id","abcdefghijk")
        .put("channel_id","UC"+"a".repeat(22)).put("published_at",300L).put("shop_scope","fixture-scope")
        .put("caption_hash","0".repeat(64))
    @Test fun newExactRecoveredUploadIsReportedVerifiedWithoutChangingOriginalOrRecutting() {
        AmaraMemory(context).use {it.upsertSideEffectTransaction(tx)}
        PublicationEvidenceView(context).use {
            it.initialize(emptyList(),50)
            assertTrue(it.refresh(listOf(tx),mapOf(PublicationEvidenceView.fingerprint(tx) to proof().toString()),emptyMap(),1000).isEmpty())
            val report=it.report(listOf(tx))
            assertEquals(1,report["verifiedByReconciliation"]);assertEquals(0,report["unconfirmed"])
            assertEquals(mapOf("public-metadata" to 0,"fresh-public-transition" to 1),report["reconciliationMethods"])
            assertEquals(50L,report["cutover"])
        }
        AmaraMemory(context).use {assertEquals(tx,it.findSideEffectTransaction(tx.idempotencyKey))}
    }
    @Test fun freshMethodCannotReclassifyAnyHistoricalCohortItem() {
        PublicationEvidenceView(context).use {
            it.initialize(listOf(tx),500)
            it.refresh(listOf(tx),mapOf(PublicationEvidenceView.fingerprint(tx) to proof().toString()),emptyMap(),1000)
            assertEquals(0,it.report(listOf(tx))["verifiedByReconciliation"])
            assertEquals(1,it.report(listOf(tx))["historicalUnconfirmed"])
        }
    }
    @Test fun oldCreationCannotBeMadeNewByOmittingItFromTheCohort() {
        assertFalse(PublicationEvidenceView.freshRecoveryProof(tx,proof().toString(),emptySet(),500))
    }
    @Test fun malformedWrongSourceWrongEvidenceAndUnknownMethodsCannotBecomeFreshProof() {
        for((field,value) in listOf("source_key" to "different","original_evidence" to "changed","method" to "public-metadata",
            "video_id" to "bad","channel_id" to "bad","caption_hash" to "bad","shop_scope" to ""))
            assertFalse(field,PublicationEvidenceView.freshRecoveryProof(tx,proof().put(field,value).toString(),emptySet(),50))
        assertFalse(PublicationEvidenceView.freshRecoveryProof(tx,"not json",emptySet(),50))
        assertFalse(PublicationEvidenceView.freshRecoveryProof(tx.copy(capability=CapabilityIds.POST_TIKTOK),proof().toString(),emptySet(),50))
    }
    @Test fun proofForDifferentOriginalTupleDoesNotVerifyTheCurrentTransaction() {
        PublicationEvidenceView(context).use {
            it.initialize(emptyList(),50)
            val changed=tx.copy(updatedAt=201)
            it.refresh(listOf(changed),mapOf(PublicationEvidenceView.fingerprint(tx) to proof().toString()),emptyMap(),1000)
            assertEquals(0,it.report(listOf(changed))["verifiedByReconciliation"])
            assertEquals(1,it.report(listOf(changed))["unconfirmed"])
        }
    }
    @Test fun freshProofIsRecheckedOnReadAndDoesNotCreateAFalseAgedAlert() {
        PublicationEvidenceView(context).use {
            it.initialize(emptyList(),50)
            val rows=mapOf(PublicationEvidenceView.fingerprint(tx) to proof().toString())
            assertTrue(it.refresh(listOf(tx),rows,emptyMap(),4_000_000).isEmpty())
            assertEquals(0,it.report(listOf(tx))["newAgedUnconfirmed"])
            val altered=tx.copy(evidence="different original evidence")
            assertEquals(1,it.report(listOf(altered))["unconfirmed"])
            assertEquals(0,it.report(listOf(altered))["verifiedByReconciliation"])
        }
    }
}
