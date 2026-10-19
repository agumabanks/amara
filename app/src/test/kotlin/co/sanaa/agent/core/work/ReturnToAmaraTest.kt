package co.sanaa.agent.core.work
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
class ReturnToAmaraTest {
    @Test fun staleObservationCanRecoverOnSecondLaunchWithoutRepeatingABusinessAction()=runBlocking {
        var app="com.google.android.youtube";var launches=0
        val result=ReturnToAmara.recover({false},{app},"co.sanaa.agent",{launches++;true},{},{if(launches>=2)app="co.sanaa.agent"})
        assertEquals(ReturnToAmara.Outcome.RETURNED,result);assertEquals(2,launches)
    }
    @Test fun ownerActivityPreventsRecoveryAndBoundedFailureDoesNotLoopForever()=runBlocking {
        var launches=0
        assertEquals(ReturnToAmara.Outcome.OWNER_ACTIVE,ReturnToAmara.recover({true},{"other"},"agent",{launches++;true},{},{}))
        assertEquals(0,launches)
        assertEquals(ReturnToAmara.Outcome.UNAVAILABLE,ReturnToAmara.recover({false},{"other"},"agent",{launches++;true},{},{}))
        assertEquals(3,launches)
    }
    @Test fun oneFailedReplyIsExcludedWithoutExcludingOtherCustomers() {
        val kinds=mutableSetOf<WorkKind>();val keys=mutableSetOf<String>()
        val item=WorkItem("failed-customer",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
        AmaraWorkLoop.isolateAfterOutcome(item,kinds,keys)
        assertTrue(kinds.isEmpty());assertEquals(setOf("failed-customer"),keys)
    }
}
