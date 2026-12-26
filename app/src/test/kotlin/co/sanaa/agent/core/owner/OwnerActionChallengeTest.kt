package co.sanaa.agent.core.owner

import co.sanaa.agent.core.ContentHashing
import org.junit.Assert.*
import org.junit.Test

class OwnerActionChallengeTest {
    private fun request()=OwnerActionChallenge.Request(OwnerActionChallenge.Purpose.DELETE_BUSINESS_DRAFT,
        "business-a",7,ContentHashing.hash("DELETE:business-a:7"))
    @Test fun authorizationBindsExactRequestAndCannotReplay() {
        val request=request();val gate=OwnerActionChallenge({1000},OwnerActionChallenge.Presence())
        gate.begin(32000,request)
        assertEquals(request,(gate.finish(32000,true) as OwnerActionChallenge.Outcome.Authorized).request)
        assertTrue(gate.finish(32000,true) is OwnerActionChallenge.Outcome.Denied)
    }
    @Test fun wrongSystemResponseCannotConsumeOrApproveAnotherRequest() {
        val gate=OwnerActionChallenge({1000},OwnerActionChallenge.Presence())
        gate.begin(32001,request())
        assertTrue(gate.finish(32000,true) is OwnerActionChallenge.Outcome.Denied)
        assertTrue(gate.finish(32001,true) is OwnerActionChallenge.Outcome.Authorized)
    }
    @Test fun timeoutAndClockRollbackNeverAuthorize() {
        var now=1000L
        val gate=OwnerActionChallenge({now},OwnerActionChallenge.Presence())
        gate.begin(32000,request());now=121000
        assertTrue(gate.finish(32000,true) is OwnerActionChallenge.Outcome.Denied)
        now=1000;gate.begin(32001,request());now=999
        assertTrue(gate.finish(32001,true) is OwnerActionChallenge.Outcome.Denied)
    }
    @Test fun cancelledOrLostProcessRequestCannotExecute() {
        val gate=OwnerActionChallenge({1000},OwnerActionChallenge.Presence())
        gate.begin(32000,request())
        assertTrue(gate.finish(32000,false) is OwnerActionChallenge.Outcome.Denied)
        gate.begin(32001,request());gate.cancel()
        assertTrue(gate.finish(32001,true) is OwnerActionChallenge.Outcome.Denied)
        assertTrue(OwnerActionChallenge({1000},OwnerActionChallenge.Presence()).finish(32001,true) is OwnerActionChallenge.Outcome.Denied)
    }
    @Test fun pendingRequestCannotBeReplacedEvenAfterExpiryWithoutSystemResult() {
        var now=1000L;val presence=OwnerActionChallenge.Presence()
        val gate=OwnerActionChallenge({now},presence)
        gate.begin(32000,request());assertTrue(presence.active(now));now=121001
        assertFalse(presence.active(now))
        assertThrows(IllegalStateException::class.java) { gate.begin(32001,request()) }
        assertTrue(gate.finish(32000,true) is OwnerActionChallenge.Outcome.Denied)
    }
    @Test fun observationCrossingACompletedAuthenticationRemainsSensitive() {
        val presence=OwnerActionChallenge.Presence()
        val gate=OwnerActionChallenge({1000},presence)
        assertFalse(presence.startedAtOrAfter(900))
        gate.begin(32000,request());gate.finish(32000,true)
        assertFalse(presence.active(1000))
        assertTrue(presence.startedAtOrAfter(900))
        assertFalse(presence.startedAtOrAfter(1001))
    }
    @Test fun deviceCredentialLabelsStayProtectedWithoutPendingState() {
        assertTrue(OwnerActionChallenge.protectedLabels("com.android.settings",listOf("Amara owner authorization")))
        assertTrue(OwnerActionChallenge.protectedLabels("com.vendor.credential",listOf("Amara owner authorization")))
        assertTrue(OwnerActionChallenge.protectedLabels("com.android.settings",listOf("Choose a PIN")))
        assertTrue(OwnerActionChallenge.protectedLabels("com.android.systemui",listOf("Confirm your PIN")))
        assertFalse(OwnerActionChallenge.protectedLabels("com.whatsapp",listOf("Your PIN order arrived")))
    }
}
