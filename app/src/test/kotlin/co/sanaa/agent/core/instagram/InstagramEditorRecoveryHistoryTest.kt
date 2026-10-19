package co.sanaa.agent.core.instagram
import co.sanaa.agent.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk=[28])
class InstagramEditorRecoveryHistoryTest {
    private val now=1_000_000L
    private val payload=JSONObject().put("instagram_account","soko24.co").put("shop_scope","328:41")
        .put("caption","Exact generated caption\n#soko24").put("image_url","https://example.test/photo.jpg").put("ad",JSONObject().put("format","video"))
    private val base=InstagramCrossPostPolicy.key("soko24.co","328:41",InstagramCrossPostPolicy.contentIdentity(payload))
    private val record=SideEffectTransaction(base,CapabilityIds.POST_INSTAGRAM,"soko24.co","hash",null,
        SideEffectState.UNCERTAIN,now-1000,now-500,"unconfirmed")
    private fun matches(p:JSONObject=payload,key:String=base,status:String="COMPLETED",r:SideEffectTransaction?=record,
        caption:String=payload.getString("caption"),scope:String="328:41",sourceVerified:Boolean=true,createdAt:Long=now-1500)=
        InstagramEditorRecoveryHistory.matches("soko24.co",scope,caption,key,status,p,r,now,sourceVerified,createdAt)
    @Test fun canonicalAndHistoricalPreparationPreserveWithoutChangingRecord() {
        assertTrue(matches());assertTrue(matches(key=base+":preparation:238",r=record.copy(idempotencyKey=base+":preparation:236")))
        assertEquals(SideEffectState.UNCERTAIN,record.state)
        assertTrue(matches(r=record.copy(state=SideEffectState.VERIFIED)))
    }
    @Test fun unrelatedAndOwnerClosedEditorsNeverQualify() {
        assertFalse(matches(caption=payload.getString("caption")+" owner edit"));assertFalse(matches(scope="708:128"))
        assertFalse(matches(p=JSONObject(payload.toString()).put("instagram_account","other")))
        assertFalse(matches(key=base+":preparation:bad"));assertFalse(matches(status="OWNER_CLOSED"))
        assertFalse(matches(status="PENDING"));assertFalse(matches(status="IN_FLIGHT"))
    }
    @Test fun activeOrMissingOrUnrelatedReceiptsCannotBeUsed() {
        assertFalse(matches(r=record.copy(state=SideEffectState.ACTING)))
        assertFalse(matches(r=record.copy(state=SideEffectState.VERIFICATION_PENDING)))
        assertFalse(matches(r=record.copy(state=SideEffectState.FAILED)))
        assertFalse(matches(r=record.copy(capability=CapabilityIds.POST_TIKTOK)))
        assertFalse(matches(r=record.copy(target="other")));assertFalse(matches(r=record.copy(idempotencyKey="other")))
    }
    @Test fun oldAndFutureHistoryIsHeldForOwnerReview() {
        assertFalse(matches(r=record.copy(createdAt=now-86_400_001L)))
        assertFalse(matches(r=record.copy(createdAt=now+1)))
        assertFalse(matches(caption=""))
    }
    @Test fun timedPreparationHistoryKeepsTheSamePublicationBinding() {
        assertTrue(matches(key=base+":preparation:241:retry:1000",r=record.copy(idempotencyKey=base+":preparation:241:retry:500")))
        assertFalse(matches(key=base+":preparation:241:retry:owner"))
    }
    @Test fun localPreservationMayUsePreparationWithoutAnUploadButRequiresVerifiedSource() {
        assertTrue(matches(r=null))
        assertFalse(matches(r=null,sourceVerified=false))
        assertFalse(matches(r=null,createdAt=now-86_400_001L))
        assertFalse(matches(r=null,p=JSONObject(payload.toString()).apply { remove("ad") }))
    }
}
