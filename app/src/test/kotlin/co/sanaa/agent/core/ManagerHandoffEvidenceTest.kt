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

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ManagerHandoffEvidenceTest {
    private val scope="synthetic:scope"
    private val target="synthetic-manager"
    private val key="synthetic-report"
    private val body="Synthetic customer summary"
    private val ref="ASK-AAAAAAAAAAAAAAAA"
    private fun binding()=ManagerHandoffEvidence.bind(null,scope,target,key,body,1000)
    private fun receipt()=SideEffectTransaction(key,CapabilityIds.NOTIFY_OWNER_WHATSAPP,target,ContentHashing.hash(body),null,
        SideEffectState.VERIFIED,1001,1100,"synthetic exact delivery evidence")
    private fun delivered()=ManagerHandoffEvidence.observe(binding(),receipt(),1200)
    private lateinit var context:Context
    @Before fun setup() { context=ApplicationProvider.getApplicationContext();context.getSharedPreferences("manager_consultations",0).edit().clear().commit() }
    private fun store()=ManagerConsultations(context,TestConsultationCodec)
    @Test fun preparationIsNotDeliveryAndExactReceiptIsRequired() {
        val value=binding()
        assertEquals("BOUND",value.getString("state"));assertTrue(value.isNull("receipt_verified_at"))
        assertEquals("DELIVERY_VERIFIED",delivered().getString("state"))
        assertEquals(ContentHashing.hash(receipt().evidence),delivered().getString("receipt_evidence_hash"))
        assertFalse(delivered().toString().contains("synthetic exact delivery evidence"))
    }
    @Test fun missingMismatchedUncertainOldFutureAndEmptyProofCannotVerify() {
        val valid=receipt()
        val invalid=listOf(null,valid.copy(idempotencyKey="other"),valid.copy(capability=CapabilityIds.REPLY_WHATSAPP),valid.copy(target="other"),
            valid.copy(contentHash="f".repeat(64)),valid.copy(state=SideEffectState.UNCERTAIN),valid.copy(state=SideEffectState.CLAIMED),
            valid.copy(evidence=""),valid.copy(createdAt=999),valid.copy(updatedAt=999),valid.copy(updatedAt=1300))
        for(tx in invalid) {
            assertFalse(ManagerHandoffEvidence.receiptMatches(binding(),tx,1200))
            assertEquals("DELIVERY_UNVERIFIED",ManagerHandoffEvidence.observe(binding(),tx,1200).getString("state"))
        }
    }
    @Test fun repeatBindingIsIdempotentButChangedDestinationScopeWorkAndContentReject() {
        val original=delivered()
        assertEquals(original.toString(),ManagerHandoffEvidence.bind(original,scope,target,key,body,1500).toString())
        for(args in listOf(listOf("other",target,key,body),listOf(scope,"other",key,body),listOf(scope,target,"other",body),listOf(scope,target,key,"other")))
            assertThrows(IllegalStateException::class.java) { ManagerHandoffEvidence.bind(original,args[0],args[1],args[2],args[3],1500) }
    }
    @Test fun onlyExactAckGrammarIsAcceptedAndAckCannotBecomeCustomerAnswer() {
        assertEquals(ref,ManagerHandoffEvidence.acknowledgementReference("ack $ref"))
        for(text in listOf("$ref ACK","ACK $ref answer","Please ACK $ref","ACK $ref\nOTHER","ACK ASK-1234"))
            assertNull(ManagerHandoffEvidence.acknowledgementReference(text))
        for(answer in listOf("ACK","ack thanks","ACKNOWLEDGED"))assertTrue(ManagerHandoffEvidence.isAcknowledgementAnswer(answer))
        assertFalse(ManagerHandoffEvidence.isAcknowledgementAnswer("Delivery is Monday"))
    }
    @Test fun acknowledgementRequiresVerifiedDeliveryCurrentScopeManagerAndFreshTime() {
        val value=delivered();val message="ACK $ref"
        val result=ManagerHandoffEvidence.acknowledge(value,scope,target,"ack-key",message,1150,1200,receipt())
        assertEquals("CONFIGURED_MANAGER_ACKNOWLEDGED",result.getString("state"));assertEquals("ack-key",result.getString("ack_work_key"))
        for(time in listOf(0L,1099,1201))assertThrows(IllegalStateException::class.java) {
            ManagerHandoffEvidence.acknowledge(value,scope,target,"ack-key",message,time,1200,receipt()) }
        assertThrows(IllegalStateException::class.java) { ManagerHandoffEvidence.acknowledge(value,scope,target,"ack-key",message,1150,100_000_000,receipt()) }
        assertThrows(IllegalStateException::class.java) { ManagerHandoffEvidence.acknowledge(value,"other",target,"ack-key",message,1150,1200,receipt()) }
        assertThrows(IllegalStateException::class.java) { ManagerHandoffEvidence.acknowledge(value,scope,"other","ack-key",message,1150,1200,receipt()) }
        assertThrows(IllegalStateException::class.java) { ManagerHandoffEvidence.acknowledge(binding(),scope,target,"ack-key",message,1150,1200,receipt()) }
        assertThrows(IllegalStateException::class.java) { ManagerHandoffEvidence.acknowledge(value,scope,target,"ack-key",message,1150,1200,null) }
    }
    @Test fun repeatedAckPreservesOriginalInboundEvidenceAndCannotOverwriteIt() {
        val value=ManagerHandoffEvidence.acknowledge(delivered(),scope,target,"ack-key","ACK $ref",1150,1200,receipt())
        assertEquals(value.toString(),ManagerHandoffEvidence.acknowledge(value,scope,target,"ack-key","ACK $ref",1150,1300,receipt()).toString())
        assertThrows(IllegalStateException::class.java) { ManagerHandoffEvidence.acknowledge(value,scope,target,"other-ack","ACK $ref",1150,1300,receipt()) }
        assertEquals(value.toString(),ManagerHandoffEvidence.observe(value,receipt(),1300).toString())
    }
    @Test fun changedOriginalProofCannotBeUsedToAcknowledgeOrEraseHistory() {
        val original=delivered();val changed=receipt().copy(evidence="other proof")
        assertFalse(ManagerHandoffEvidence.receiptMatches(original,changed,1200))
        assertEquals(original.toString(),ManagerHandoffEvidence.observe(original,changed,1200).toString())
        assertThrows(IllegalStateException::class.java) { ManagerHandoffEvidence.acknowledge(original,scope,target,"ack","ACK $ref",1150,1200,changed) }
    }
    @Test fun malformedMetadataIsNotAcceptedAsProof() {
        for(value in listOf(binding().put("state","CONFIGURED_MANAGER_ACKNOWLEDGED"),binding().put("bound_at","1000"),
            delivered().put("receipt_evidence_hash","raw proof"),delivered().put("receipt_verified_at",999),binding().put("extra","private instruction")))
            assertThrows(Exception::class.java) { ManagerHandoffEvidence.validate(value) }
    }
    @Test fun encryptedCaseReopensWithSeparateHandoffAndCustomerAnswerStates() {
        val s=store();val case=s.open("source",scope,"customer","customer-target","Synthetic question")
        assertTrue(s.bindHandoff(case,scope,target,key,body,1000))
        assertTrue(s.observeHandoff(case,scope,target,key,body,receipt(),1200))
        assertTrue(store().acknowledgeHandoff(case,scope,target,"ack-key","ACK $case",1150,1200,receipt()))
        val reopened=store().get(case)!!
        assertEquals("WAITING",reopened.getString("state"))
        assertEquals("CONFIGURED_MANAGER_ACKNOWLEDGED",reopened.getJSONObject("handoff").getString("state"))
        assertTrue(store().pending(scope).single().contains("Configured manager acknowledged"))
        assertFalse(context.getSharedPreferences("manager_consultations",0).getString(case,"")!!.contains(target))
    }
    @Test fun originalReceiptRecoversInterruptedObservationWithoutAnyResend() {
        val s=store();val case=s.open("source",scope,"customer","customer-target","Synthetic question")
        s.bindHandoff(case,scope,target,key,body,1000)
        assertEquals("BOUND",store().get(case)!!.getJSONObject("handoff").getString("state"))
        assertTrue(store().acknowledgeHandoff(case,scope,target,"ack-key","ACK $case",1150,1200,receipt()))
        assertEquals("CONFIGURED_MANAGER_ACKNOWLEDGED",store().get(case)!!.getJSONObject("handoff").getString("state"))
        assertEquals("WAITING",store().get(case)!!.getString("state"))
    }
    @Test fun missingReceiptOrChangedBindingAfterRestartCannotAuthorizeResend() {
        val s=store();val case=s.open("source",scope,"customer","customer-target","Synthetic question")
        s.bindHandoff(case,scope,target,key,body,1000);s.observeHandoff(case,scope,target,key,body,receipt(),1200)
        assertFalse(store().handoffCanUseOriginal(case,scope,target,key,body,null,1300))
        assertFalse(store().handoffCanUseOriginal(case,scope,"other",key,body,receipt(),1300))
        assertTrue(store().handoffCanUseOriginal(case,scope,target,key,body,receipt(),1300))
        assertEquals("DELIVERY_VERIFIED",store().get(case)!!.getJSONObject("handoff").getString("state"))
    }
    @Test fun repeatedInquiryKeepsOriginalCaseAndRegistersOnlyMatchingNativeSource() {
        val s=store();val case=s.open("first",scope,"customer","customer-target","Same question")
        assertEquals(case,s.open("second",scope,"customer","customer-target","Same question"))
        val reopened=store()
        assertEquals(case,reopened.boundHandoffReference("consultation:first",scope,case))
        assertEquals(case,reopened.boundHandoffReference("consultation:second",scope,case))
        assertNull(reopened.boundHandoffReference("consultation:unseen",scope,case))
        assertNull(reopened.boundHandoffReference("market:second",scope,case))
        assertNull(reopened.boundHandoffReference("consultation:second","other",case))
        assertEquals("WAITING",reopened.get(case)!!.getString("state"))
        assertEquals("Same question",reopened.get(case)!!.getString("question"))
        assertEquals(2,reopened.get(case)!!.getJSONArray("native_source_hashes").length())
        assertEquals(case,reopened.open("second",scope,"customer","customer-target","Same question"))
        assertEquals(2,reopened.get(case)!!.getJSONArray("native_source_hashes").length())
    }
    @Test fun nativeSourceCapacityNeverDropsOriginalCaseOrEvidence() {
        val s=store();val case=s.open("first",scope,"customer","customer-target","Same question")
        repeat(31) { s.open("source-$it",scope,"customer","customer-target","Same question") }
        assertThrows(IllegalStateException::class.java) { s.open("overflow",scope,"customer","customer-target","Same question") }
        assertEquals(32,store().get(case)!!.getJSONArray("native_source_hashes").length())
        assertEquals(case,store().boundHandoffReference("consultation:first",scope,case))
        assertNull(store().boundHandoffReference("consultation:overflow",scope,case))
    }
    @Test fun legacyAndUncertainCasesNeverAcquireAcknowledgementFromAnswerResolution() {
        val s=store();val case=s.open("source",scope,"customer","customer-target","Synthetic question")
        assertFalse(s.acknowledgeHandoff(case,scope,target,"ack-key","ACK $case",1150,1200,receipt()))
        assertTrue(s.pending(scope).single().contains("No verified summary delivery"))
        s.bindHandoff(case,scope,target,key,body,1000)
        assertFalse(s.observeHandoff(case,scope,target,key,body,receipt().copy(state=SideEffectState.UNCERTAIN),1200))
        s.claim(case,"answer-key","Synthetic answer")
        s.finish(case,"answer-key",SideEffectOutcome.Verified(VerificationEvidence(true,1.0,"synthetic.whatsapp","sent",1200)))
        val row=store().get(case)!!
        assertEquals("ANSWERED",row.getString("state"));assertEquals("DELIVERY_UNVERIFIED",row.getJSONObject("handoff").getString("state"))
    }
}
