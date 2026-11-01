package co.sanaa.agent.core.work
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class PlatformFailureIsolationTest {
    private fun item(kind:WorkKind,payload:JSONObject=JSONObject())=WorkItem("test-$kind",Domain.INTERNAL,kind,payload,1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
    @Test fun tiktokFailureDoesNotBlockOtherPublishingChannels() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_safety.db")
        SafetyGovernor(c).use { g ->
            val t=item(WorkKind.TIKTOK_POST_PUBLISH)
            repeat(3) { g.recordExecution(WorkResult(t,WorkStatus.FAILED)) }
            assertFalse(g.isAllowed(t,0,0).allowed)
            for(other in listOf(item(WorkKind.YOUTUBE_SHORT_PUBLISH),item(WorkKind.WA_BROADCAST,JSONObject().put("status_media",true)),item(WorkKind.WA_BROADCAST,JSONObject().put("group_target","Allowed group"))))
                assertTrue(other.kind.toString(),g.isAllowed(other,0,0).allowed)
            assertEquals(SafetyGovernor.GovernorState.NORMAL,g.getState())
        }
    }
    @Test fun exhaustedSharedBudgetDoesNotConsumeAnotherChannelsBoundedAllowance() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_safety.db")
        SafetyGovernor(c,maxDailyScreenMinutes={10}).use { g ->
            g.recordExecution(WorkResult(item(WorkKind.TIKTOK_POST_PUBLISH),WorkStatus.FAILED,screenSecondsUsed=900))
            val other=item(WorkKind.YOUTUBE_SHORT_PUBLISH).copy(requires=setOf(Capability.SCREEN))
            assertTrue(g.isAllowed(other,0,0).allowed)
            val budget=PhoneTimeBudgeter(c,publishingRemainingSeconds={g.publishingSecondsRemaining(it)},config={10})
            val snapshot=WorldSnapshot(false,true,80,ThermalState.NORMAL,true,12,false,0,15,0)
            assertNotNull(budget.requestSession(snapshot,other))
            g.recordExecution(WorkResult(other,WorkStatus.DONE,screenSecondsUsed=600))
            assertFalse(g.isAllowed(other,0,0).allowed)
            assertNull(budget.requestSession(snapshot,other))
        }
    }
    @Test fun statusFailureDoesNotExcludeGroupsOrOtherStatusesFromQueue() {
        val kinds=mutableSetOf<WorkKind>();val keys=mutableSetOf<String>()
        val status=item(WorkKind.WA_BROADCAST,JSONObject().put("status_media",true))
        AmaraWorkLoop.isolateAfterOutcome(status,kinds,keys)
        assertTrue(kinds.isEmpty());assertEquals(setOf(status.dedupeKey),keys)
    }
    @Test fun verifiedRecoveryEndsHistoricalFailurePenalty() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_safety.db")
        SafetyGovernor(c).use { g ->
            val t=item(WorkKind.TIKTOK_POST_PUBLISH)
            repeat(30) { g.recordExecution(WorkResult(t,WorkStatus.FAILED)) }
            g.recordExecution(WorkResult(t,WorkStatus.DONE))
            assertTrue(g.isAllowed(t,0,0).allowed)
            repeat(2) { g.recordExecution(WorkResult(t,WorkStatus.FAILED));assertTrue(g.isAllowed(t,0,0).allowed) }
            g.recordExecution(WorkResult(t,WorkStatus.FAILED));assertFalse(g.isAllowed(t,0,0).allowed)
        }
    }
    @Test fun exhaustedMessageSlotsDoNotConsumeStatusPublishingAllowance() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_safety.db")
        SafetyGovernor(c,maxDailyScreenMinutes={10}).use { g ->
            repeat(40) { g.recordExecution(WorkResult(item(WorkKind.WA_REPLY_INBOUND),WorkStatus.DONE)) }
            val status=item(WorkKind.WA_BROADCAST,JSONObject().put("status_media",true))
                .copy(requires=setOf(Capability.SCREEN,Capability.CONSENT_TIER_2))
            assertTrue(g.isAllowed(status,0,0).allowed)
            assertEquals("Daily message limit reached (40)",g.isAllowed(item(WorkKind.WA_FOLLOWUP),0,0).reason)
            assertFalse(g.isAllowed(status,0,3).allowed)
            g.recordExecution(WorkResult(status,WorkStatus.DONE,screenSecondsUsed=600))
            assertEquals(0,g.publishingSecondsRemaining(status))
            assertFalse(g.isAllowed(status,0,0).allowed)
            g.transitionTo(SafetyGovernor.GovernorState.HALTED,"Owner pause")
            assertFalse(g.isAllowed(status,0,0).allowed)
        }
    }
    @Test fun statusSuccessDoesNotConsumeTheLastDirectMessageSlot() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_safety.db")
        SafetyGovernor(c).use { g ->
            repeat(39) { g.recordExecution(WorkResult(item(WorkKind.WA_REPLY_INBOUND),WorkStatus.DONE)) }
            val status=item(WorkKind.WA_BROADCAST,JSONObject().put("status_media",true))
            g.recordExecution(WorkResult(status,WorkStatus.DONE))
            val followup=item(WorkKind.WA_FOLLOWUP)
            assertTrue(g.isAllowed(followup,0,0).allowed)
            g.recordExecution(WorkResult(followup,WorkStatus.DONE))
            assertEquals("Daily message limit reached (40)",g.isAllowed(followup,0,0).reason)
        }
    }
}
