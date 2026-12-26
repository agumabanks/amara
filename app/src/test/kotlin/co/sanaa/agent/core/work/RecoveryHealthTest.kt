package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class RecoveryHealthTest {
    @Test fun verifiedNoActionDecisionResolvesBrainFailureWithoutClaimingAComment() {
        val health=communityFailure(FailureClass.TRANSIENT_NETWORK,"Model unavailable")
        health.observe(communityResult("NO_RELEVANT_POST",1,1),4000)
        assertEquals("resolved",health.operationalAlerts(4000).getJSONObject(0).getString("status"))
    }
    @Test fun fallbackOrPriorityYieldDoesNotResolveProviderFailure() {
        val health=communityFailure(FailureClass.TRANSIENT_NETWORK,"Model unavailable")
        health.observe(communityResult("NO_RELEVANT_POST",1,0),4000)
        health.observe(communityResult("YIELDED_TO_PRIORITY_WORK",1,1),5000)
        assertEquals("open",health.operationalAlerts(5000).getJSONObject(0).getString("status"))
    }
    @Test fun freshReadCanResolveReaderFailureButEmptyReadCannot() {
        val health=communityFailure(FailureClass.UI_MISMATCH,"Feed unavailable")
        health.observe(communityResult("NO_RELEVANT_POST",0,0),4000)
        assertEquals("open",health.operationalAlerts(4000).getJSONObject(0).getString("status"))
        health.observe(communityResult("NO_RELEVANT_POST",1,0),5000)
        assertEquals("resolved",health.operationalAlerts(5000).getJSONObject(0).getString("status"))
    }
    @Test fun readingAndModelSuccessCannotClearAPlatformWarningOrUnknownDelivery() {
        for(reason in listOf("Platform warning","Uncertain delivery")) {
            val health=communityFailure(FailureClass.UNKNOWN,reason)
            health.observe(communityResult("NO_RELEVANT_POST",1,1),4000)
            assertEquals("open",health.operationalAlerts(4000).getJSONObject(0).getString("status"))
        }
    }
    private fun communityItem()=WorkItem("social",Domain.TIKTOK,WorkKind.TIKTOK_COMMENT_REPLY,
        baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
    private fun communityFailure(klass:FailureClass,reason:String):RecoveryHealth {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("recovery_health",Context.MODE_PRIVATE).edit().clear().commit()
        return RecoveryHealth(context).also { health -> repeat(3) {
            health.observe(WorkResult(communityItem(),WorkStatus.FAILED,failure=FailureInfo(klass,reason)),1000L+it)
        } }
    }
    private fun communityResult(outcome:String,read:Int,model:Int)=WorkResult(communityItem(),WorkStatus.SKIPPED,
        outcomeFacts=listOf(JSONObject().put("interaction_outcome",outcome).put("observed_this_cycle",read)
            .put("model_decisions_this_cycle",model).put("model_failure_kind","").toString()))
    @Test fun ownerNotificationAndAnotherChatCannotResolveFailedInboundRoute() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.getSharedPreferences("recovery_health",Context.MODE_PRIVATE).edit().clear().commit()
        fun item(key:String,identity:String,inbound:Boolean=true)=WorkItem(key,Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
            payload=JSONObject().put("inbound",inbound).put("conversation_identity",identity).put("target",identity),
            baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
        val affected=item("failed","chat-a")
        val health=RecoveryHealth(c)
        repeat(3) { health.observe(WorkResult(affected,WorkStatus.FAILED,
            failure=FailureInfo(FailureClass.UI_MISMATCH,"Original route expired")),1000L+it) }
        health.observe(WorkResult(item("owner","manager",false),WorkStatus.DONE),2000)
        health.observe(WorkResult(item("other","chat-b"),WorkStatus.DONE),3000)
        assertEquals("open",health.operationalAlerts(3000).getJSONObject(0).getString("status"))
        assertEquals(3,health.operationalAlerts(3000).getJSONObject(0).getInt("count"))
        assertFalse(health.operationalAlerts(3000).toString().contains("chat-a"))
        health.observe(WorkResult(affected,WorkStatus.DONE),4000)
        assertEquals("resolved",health.operationalAlerts(4000).getJSONObject(0).getString("status"))
    }

    @Test fun heldWorkAlertDoesNotClaimExternalDispatch() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.getSharedPreferences("recovery_health",Context.MODE_PRIVATE).edit().clear().commit()
        val item=WorkItem("held",Domain.WHATSAPP,WorkKind.WA_BROADCAST,baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
        val result=WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Prior effect uncertain; no send attempted"))
        val health=RecoveryHealth(c)
        assertNull(health.observe(result,1000));assertNull(health.observe(result,2000))
        val alert=health.observe(result,3000)!!
        assertTrue(alert.contains("3 consecutive unsuccessful work results"))
        assertTrue(alert.contains("no send attempted"))
        assertFalse(alert.contains("unsuccessful attempts"))
        assertEquals(3,health.operationalAlerts(3000).getJSONObject(0).getInt("count"))
        health.observe(WorkResult(item,WorkStatus.DONE),4000)
        assertEquals("resolved",health.operationalAlerts(4000).getJSONObject(0).getString("status"))
    }
    @Test fun failuresSurviveRestartAlertsAreBoundedAndSuccessResets() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.getSharedPreferences("recovery_health",Context.MODE_PRIVATE).edit().clear().commit()
        val item=WorkItem("one",Domain.TIKTOK,WorkKind.TIKTOK_COMMENT_REPLY,baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
        val failure=WorkResult(item,WorkStatus.FAILED,failure=FailureInfo(FailureClass.UI_MISMATCH,"Profile unavailable"))
        assertNull(RecoveryHealth(c).observe(failure,1000))
        assertNull(RecoveryHealth(c).observe(failure,2000))
        assertNotNull(RecoveryHealth(c).observe(failure,3000))
        val alert=RecoveryHealth(c).operationalAlerts(3000).getJSONObject(0)
        assertEquals("UI_MISMATCH",alert.getString("reason_code"))
        assertFalse(alert.toString().contains("Profile unavailable"))
        assertNull(RecoveryHealth(c).observe(failure,4000))
        RecoveryHealth(c).observe(WorkResult(item,WorkStatus.DONE),5000)
        assertEquals("resolved",RecoveryHealth(c).operationalAlerts(5000).getJSONObject(0).getString("status"))
        assertNull(RecoveryHealth(c).observe(failure,6*3_600_000L+6000))
    }
}
