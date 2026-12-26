package co.sanaa.agent.core.knowledge

import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.work.WorkStatus
import co.sanaa.agent.core.work.FailureClass
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class LearningInvestigationTest {
    private val id="a".repeat(64)
    private fun context(code:String="UI_MISMATCH"):LearningInvestigationContract.Context {
        val rows=JSONArray().put(JSONObject().put("evidence_id",id).put("outcome","FAILED")
            .put("work_id","c".repeat(64)).put("kind","WA_REPLY_INBOUND").put("receipt_ref",JSONObject.NULL).put("proof_hash",JSONObject.NULL)
            .put("observed_at",1000).put("build",312).put("receipt_binding",ScopedLearningIntake.V2_SOURCES.first())
            .put("diagnostic",LearningDiagnosticMetadata.decode(LearningDiagnosticMetadata.encode(LearningDiagnosticMetadata.Input(WorkStatus.FAILED,FailureClass.valueOf(code),0)).toString())))
        return LearningInvestigationContract.Context("synthetic:business",1,LearningInvestigationContract.ENDPOINT,"test-model",
            JSONObject().put("evidence_selection","REVIEW_CASES_ONLY").put("evidence",rows).put("snapshot_hash",ContentHashing.hash(rows.toString())).toString())
    }
    private fun result(category:String="UI_STATE_UNVERIFIED",check:String="REVIEW_UI_FIXTURE")=JSONObject()
        .put("hypotheses",JSONArray().put(JSONObject().put("category",category).put("proposed_check",check)
            .put("evidence_ids",JSONArray().put(id)).put("alternative_explanations",JSONArray().put("CLASSIFICATION_MAY_BE_WRONG"))))
        .put("evidence_gaps",JSONArray(listOf("CAUSE_NOT_VERIFIED","QUALITY_NOT_REVIEWED","SCOPE_BINDING_NOT_INDEPENDENTLY_REVIEWED","SOFTWARE_VERSIONS_UNKNOWN","SMALL_SAMPLE")))
    @Test fun acceptedProposalIsUnreviewedAndCannotAuthorizeChanges() {
        val proposal=LearningInvestigationContract.result(context(),result())
        assertEquals("UNREVIEWED_INVESTIGATION",proposal.getString("status"))
        assertFalse(proposal.getBoolean("automatic_changes"));assertFalse(proposal.getBoolean("external_actions_authorized"))
        assertFalse(proposal.getBoolean("cause_verified"));assertEquals("NOT_EVALUATED",proposal.getString("evaluation_status"))
        assertFalse(proposal.toString().contains("synthetic:business"))
    }
    @Test fun unknownReferencesUnsafeChecksAndInventedClaimsAreRejected() {
        val unknown=result().apply { getJSONArray("hypotheses").getJSONObject(0).put("evidence_ids",JSONArray().put("b".repeat(64))) }
        val claim=result().put("confidence",1)
        val unsafe=result(check="DISMISS_NOTICE")
        for(bad in listOf(unknown,claim,unsafe,result(category="APP_STATE_UNVERIFIED",check="REVIEW_APP_STATE")))
            assertThrows(Exception::class.java) { LearningInvestigationContract.result(context(),bad) }
    }
    @Test fun policyEvidenceOnlyAllowsOwnerReviewAndCannotBeOmitted() {
        val c=context("POLICY_BLOCKED")
        assertThrows(Exception::class.java) { LearningInvestigationContract.result(c,result("INSUFFICIENT_EVIDENCE","INDEPENDENT_REVIEW")) }
        assertEquals("UNREVIEWED_INVESTIGATION",LearningInvestigationContract.result(c,result("POLICY_HOLD","OWNER_POLICY_REVIEW")).getString("status"))
        val rows=c.snapshot().getJSONArray("evidence");rows.put(JSONObject(rows.getJSONObject(0).toString()).put("evidence_id","b".repeat(64)))
        val modified=c.copy(encodedSnapshot=c.snapshot().put("evidence",rows).put("snapshot_hash",ContentHashing.hash(rows.toString())).toString())
        assertThrows(Exception::class.java) { LearningInvestigationContract.result(modified,result("POLICY_HOLD","OWNER_POLICY_REVIEW")) }
    }
    @Test fun changedSnapshotEndpointAndDuplicateEvidenceAreRejected() {
        val c=context()
        for(bad in listOf(c.copy(endpoint="https://other.example"),c.copy(encodedSnapshot=c.snapshot().put("snapshot_hash","f".repeat(64)).toString())))
            assertThrows(Exception::class.java) { LearningInvestigationContract.validate(bad) }
        val duplicated=result().apply { getJSONArray("hypotheses").put(JSONObject(getJSONArray("hypotheses").getJSONObject(0).toString())) }
        assertThrows(Exception::class.java) { LearningInvestigationContract.result(c,duplicated) }
    }
    @Test fun privateOrInventedSnapshotFieldsCannotBeSent() {
        val c=context();val snapshot=c.snapshot();val rows=snapshot.getJSONArray("evidence")
        rows.getJSONObject(0).put("private_chat","never send")
        val bad=c.copy(encodedSnapshot=snapshot.put("snapshot_hash",ContentHashing.hash(rows.toString())).toString())
        assertThrows(Exception::class.java) { LearningInvestigationContract.prompt(bad) }
    }
    @Test fun deniedConsentDoesNotGenerateOrSave()=runBlocking {
        var calls=0;var saves=0
        try { LearningInvestigationWorkflow(context(),{_,_->false},{_,_,_->calls++;result()},{saves++;1}).generate();fail() }catch(_:IllegalStateException){}
        assertEquals(0,calls);assertEquals(0,saves)
    }
    @Test fun oneAttemptOnlyAndRevocationBeforeSaveRejects()=runBlocking {
        val c=context();var active=true;var saves=0
        try { LearningInvestigationWorkflow(c,{_,_->active},{_,_,permit->
            assertTrue(permit(c.endpoint,c.model));assertFalse(permit(c.endpoint,c.model));active=false;result()
        },{saves++;1}).generate();fail() }catch(_:IllegalStateException){}
        assertEquals(0,saves)
    }
    @Test fun outputWithoutAuthorizedWireAttemptCannotBeRetained()=runBlocking {
        var saves=0
        try { LearningInvestigationWorkflow(context(),{_,_->true},{_,_,_->result()},{saves++;1}).generate();fail() }catch(_:IllegalStateException){}
        assertEquals(0,saves)
    }
    @Test fun changedEndpointOrModelCannotConsumeTheApprovedAttempt()=runBlocking {
        val c=context()
        val result=LearningInvestigationWorkflow(c,{_,_->true},{_,_,permit->
            assertFalse(permit("https://other.example",c.model));assertFalse(permit(c.endpoint,"other-model"))
            assertTrue(permit(c.endpoint,c.model));result()
        },{1}).generate()
        assertEquals(1L,result.getLong("artifact_revision"))
    }
    @Test fun validOneAttemptRetainsOnceButLateRevocationNeverReportsSuccess()=runBlocking {
        val c=context();var saves=0;var active=true
        try { LearningInvestigationWorkflow(c,{_,_->active},{_,_,permit->assertTrue(permit(c.endpoint,c.model));result()},
            {saves++;active=false;1}).generate();fail() }catch(_:IllegalStateException){}
        assertEquals(1,saves) // preserved unreviewed evidence, never a success or automatic action
    }
}
