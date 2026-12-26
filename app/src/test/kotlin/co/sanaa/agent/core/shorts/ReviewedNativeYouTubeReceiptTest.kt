package co.sanaa.agent.core.shorts

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class ReviewedNativeYouTubeReceiptTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private fun source()=JSONObject().put("claim_id","synthetic-claim").put("work_key","synthetic-original")
        .put("work_hash",ContentHashing.hash("synthetic-original")).put("channel","@fixture")
        .put("shop_scope","synthetic-shop").put("media_sha256","a".repeat(64)).put("title","Fixture title")
        .put("caption","Fixture caption").put("isolation_version",1).put("state","UNCERTAIN")
    private fun tx(row:JSONObject)=SideEffectTransaction(row.getString("work_key"),CapabilityIds.POST_YOUTUBE_SHORT,
        row.getString("channel"),ContentHashing.hash("${row.getString("title")}\n${row.getString("caption")}\n${row.getString("media_sha256")}"),
        null,SideEffectState.UNCERTAIN,1000,1100,"synthetic original uncertainty")
    private fun proof(row:JSONObject,tx:SideEffectTransaction)=JSONObject()
        .put("method",ReviewedNativeYouTubeReceipts.METHOD).put("video_id","abcdefghijk")
        .put("original_transaction_fingerprint",PublicationEvidenceView.fingerprint(tx))
        .put("original_work_hash",ContentHashing.hash(tx.idempotencyKey))
        .put("original_claim_hash",PublicationEvidenceView.sha(row.getString("claim_id")))
        .put("source_binding_sha256",NativeReceiptReviewPolicy.sourceBinding(row))
        .put("caption_hash",ContentHashing.hash(row.getString("caption"))).put("native_public_seen",true)
        .put("native_configured_channel_seen",true).put("native_full_caption_matched",true)
        .put("exact_published_time_asserted",false).put("native_relative_age_observed","31m")
        .put("native_evidence_set_sha256","b".repeat(64)).put("native_age_observed_at",1200)
    private fun review(row:JSONObject,tx:SideEffectTransaction,p:JSONObject=proof(row,tx)):NativeReceiptReview {
        val text=p.toString()
        return NativeReceiptReview("fixture",PublicationEvidenceView.fingerprint(tx),NativeReceiptReviewPolicy.sourceBinding(row),text,PublicationEvidenceView.sha(text))
    }
    @Test fun exactNativeReviewAcceptsRelativeObservationWithoutInventingPublicationTime() {
        val row=source();val tx=tx(row);val review=review(row,tx)
        assertTrue(NativeReceiptReviewPolicy.matches(tx,row,review,1300))
        assertFalse(JSONObject(review.proof).has("published_at"))
        assertEquals(SideEffectState.UNCERTAIN,tx.state)
        row.put("state","VERIFIED")
        assertTrue(NativeReceiptReviewPolicy.matches(tx,row,review,1300))
    }
    @Test fun anyChangedOriginalTupleOrStateRejectsTheReview() {
        val row=source();val tx=tx(row);val review=review(row,tx)
        val changes=listOf(tx.copy(idempotencyKey="other"),tx.copy(capability=CapabilityIds.POST_TIKTOK),
            tx.copy(target="@other"),tx.copy(contentHash="other"),tx.copy(createdAt=999),tx.copy(updatedAt=1101),
            tx.copy(evidence="changed"),tx.copy(state=SideEffectState.VERIFIED),tx.copy(state=SideEffectState.ACTING))
        changes.forEach { assertFalse(it.toString(),NativeReceiptReviewPolicy.matches(it,row,review,1300)) }
    }
    @Test fun journalBindingIsExactAcrossClaimWorkAccountScopeMediaAndContent() {
        val row=source();val tx=tx(row);val review=review(row,tx)
        listOf("claim_id","work_key","work_hash","channel","shop_scope","media_sha256","title","caption").forEach { field ->
            val altered=JSONObject(row.toString()).put(field,"changed")
            assertFalse(field,NativeReceiptReviewPolicy.matches(tx,altered,review,1300))
        }
        listOf("ACTING","PREPARING","DENIED","").forEach { state ->
            assertFalse(state,NativeReceiptReviewPolicy.matches(tx,JSONObject(row.toString()).put("state",state),review,1300))
        }
        assertFalse(NativeReceiptReviewPolicy.matches(tx,JSONObject(row.toString()).put("isolation_version",2),review,1300))
    }
    @Test fun aReboundSyntheticReviewStillRequiresConsistentSourceAndTransaction() {
        for(field in listOf("work_hash","media_sha256","title","caption","channel")) {
            val row=source();val tx=tx(row);row.put(field,"changed")
            assertFalse(field,NativeReceiptReviewPolicy.matches(tx,row,review(row,tx),1300))
        }
    }
    @Test fun incompleteNativeEvidenceCannotResolveAnUncertaintyEvenWithAValidDigest() {
        val row=source();val tx=tx(row)
        val invalid=listOf("method" to "other","video_id" to "invalid/url", "native_public_seen" to false,
            "native_configured_channel_seen" to false,"native_full_caption_matched" to false,
            "exact_published_time_asserted" to true,"native_relative_age_observed" to "unknown",
            "native_evidence_set_sha256" to "missing","native_age_observed_at" to 1099,
            "native_age_observed_at" to 1301,"caption_hash" to "other","original_work_hash" to "other",
            "original_claim_hash" to "other","original_transaction_fingerprint" to "other","source_binding_sha256" to "other")
        invalid.forEach { (field,value) ->
            assertFalse(field,NativeReceiptReviewPolicy.matches(tx,row,review(row,tx,proof(row,tx).put(field,value)),1300))
        }
        val precise=proof(row,tx).put("published_at",1150)
        assertFalse(NativeReceiptReviewPolicy.matches(tx,row,review(row,tx,precise),1300))
    }
    @Test fun modifiedProofBytesAndMissingFieldsFailClosed() {
        val row=source();val tx=tx(row);val review=review(row,tx)
        assertFalse(NativeReceiptReviewPolicy.matches(tx,row,review.copy(proof=review.proof+" "),1300))
        assertFalse(NativeReceiptReviewPolicy.matches(tx,row,review.copy(proof="not-json"),1300))
        assertFalse(NativeReceiptReviewPolicy.matches(tx,JSONObject(),review,1300))
    }
    @Test fun approvalRequiresTheKnownReviewAndExplicitWrittenReference() {
        val id=ReviewedNativeYouTubeReceipts.REVIEW_ID
        assertTrue(ReviewedNativeYouTubeReceipts.explicitlyApproved(id,true,"synthetic written approval"))
        assertFalse(ReviewedNativeYouTubeReceipts.explicitlyApproved(id,false,"synthetic written approval"))
        assertFalse(ReviewedNativeYouTubeReceipts.explicitlyApproved("other",true,"synthetic written approval"))
        assertFalse(ReviewedNativeYouTubeReceipts.explicitlyApproved(id,true," "))
        assertFalse(ReviewedNativeYouTubeReceipts.explicitlyApproved(id,true,"x".repeat(201)))
    }
    @Test fun shippedIndexContainsOnlyTheOneReviewedProofAndHasNoAutomaticApplication() {
        val index=ReviewedNativeYouTubeReceipts.index(context,ReviewedNativeYouTubeReceipts.REVIEW_ID)
        assertNotNull(index)
        assertEquals(ReviewedNativeYouTubeReceipts.PROOF_SHA,index!!.proofSha)
        assertEquals(ReviewedNativeYouTubeReceipts.ORIGINAL_FINGERPRINT,index.fingerprint)
        val file=java.io.File(context.filesDir,"reviewed-native-youtube-approved-proof.txt")
        file.delete()
        assertNull(ReviewedNativeYouTubeReceipts.load(context,ReviewedNativeYouTubeReceipts.REVIEW_ID))
        file.writeText("unapproved or altered evidence")
        assertNull(ReviewedNativeYouTubeReceipts.load(context,ReviewedNativeYouTubeReceipts.REVIEW_ID))
        file.delete()
        assertNull(ReviewedNativeYouTubeReceipts.load(context,"other"))
        context.deleteDatabase("youtube_reconciliation.db")
        YouTubeReceiptReconciliation(context).use { db ->
            assertEquals(0,db.readableDatabase.rawQuery("SELECT COUNT(*) FROM proofs",null).use {it.moveToFirst();it.getInt(0)})
        }
    }
    @Test fun unrelatedTransactionsCannotUseTheIndexedNativeProofOrChangeTheHistorical199() {
        val row=source();val tx=tx(row)
        val proof=proof(row,tx).toString()
        assertFalse(ReviewedNativeYouTubeReceipts.indexedProof(tx,proof))
        assertFalse(PublicationEvidenceView.reviewedNativeProof(tx,proof,emptySet(),0))
        context.deleteDatabase("publication_reporting.db")
        PublicationEvidenceView(context).use { view ->
            assertEquals(199,view.acceptedManifest().size)
            view.initialize(emptyList(),0)
            view.refresh(listOf(tx),mapOf(PublicationEvidenceView.fingerprint(tx) to proof),emptyMap(),1300)
            assertEquals(0,view.report(listOf(tx))["verifiedByReconciliation"])
        }
    }
    @Test fun explicitRecordRefusesAnUnrelatedOriginalWithoutMutatingItsLedger() {
        val row=source();val tx=tx(row)
        context.deleteDatabase("amara_memory.db");context.deleteDatabase("youtube_reconciliation.db")
        AmaraMemory(context).use { memory ->
            assertTrue(memory.upsertSideEffectTransaction(tx))
            YouTubeReceiptReconciliation(context).use { db ->
                assertFalse(db.recordReviewedNative(tx,row,ReviewedNativeYouTubeReceipts.REVIEW_ID,"c".repeat(64)))
                assertEquals(0,db.readableDatabase.rawQuery("SELECT COUNT(*) FROM proofs",null).use {it.moveToFirst();it.getInt(0)})
            }
            assertEquals(tx,memory.findSideEffectTransaction(tx.idempotencyKey))
        }
    }
    @Test fun cancelledReceiptWaiterCannotWriteAndTheNextRecoveryStillRuns()=runBlocking {
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();var writes=0
        val holder=launch {YouTubeReceiptRecoveryLock.serialized {entered.complete(Unit);release.await()}}
        entered.await()
        val cancelled=launch(start=CoroutineStart.UNDISPATCHED) {YouTubeReceiptRecoveryLock.serialized {writes++}}
        cancelled.cancelAndJoin();release.complete(Unit);holder.join()
        YouTubeReceiptRecoveryLock.serialized {writes++}
        assertEquals(1,writes)
    }
}
