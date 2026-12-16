package co.sanaa.agent.core.work

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WorkBlockersTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun item(kind: WorkKind = WorkKind.TIKTOK_POST_PUBLISH) = WorkItem("task", Domain.TIKTOK, kind,
        baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 1)
    @Test fun laterInstagramSuccessDoesNotResolveAnotherPostsUncertainReceipt() {
        val store=WorkBlockers(context)
        val first=item(WorkKind.INSTAGRAM_PUBLISH).copy(domain=Domain.INSTAGRAM)
        val other=first.copy(dedupeKey="other")
        store.outcome(WorkResult(first, WorkStatus.ESCALATED, failure=FailureInfo(
            FailureClass.UNKNOWN,"Instagram: Uncertain(reason=Missing receipt)",false)))
        store.outcome(WorkResult(other,WorkStatus.DONE))
        assertTrue(store.rows().single()["ownerAction"]==true)
        store.outcome(WorkResult(first,WorkStatus.DONE))
        assertTrue(store.rows().isEmpty())
    }

    @Before fun reset() {
        context.getSharedPreferences("work_blockers", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("resolved_work_blockers", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("battery_work_hold", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun unchangedUncertaintyAlertsAtMostEverySixHoursAndChangesAlertImmediately() {
        val store = WorkBlockers(context)
        val start = 100_000L
        val reason = "Prior group effect may have been dispatched"
        repeat(72) { index ->
            store.flag("group-a", "Group", reason, now = start + index * 5 * 60_000L)
        }
        assertEquals(1, store.rows().single()["alertCount"])
        WorkBlockers(context).flag("group-a", "Group", reason, now = start + 6 * 60 * 60_000L)
        assertEquals(2, store.rows().single()["alertCount"])
        store.flag("group-a", "Group", "Group send permission is unavailable", now = start + 6 * 60 * 60_000L + 1)
        assertEquals(3, store.rows().single()["alertCount"])
    }

    @Test fun youtubePolicyAlertsOnlyRepeatWhenTheRequiredActionChanges() {
        val store = WorkBlockers(context)
        val key = "youtube-policy"
        store.flag(key, "YouTube", "Review @shop", ownerAction = true, now = 1L, repeatAlert = false)
        store.flag(key, "YouTube", "Review @shop", ownerAction = true, now = 86_400_001L, repeatAlert = false)
        assertEquals(1, store.rows().single()["alertCount"])
        store.flag(key, "YouTube", "Review @other", ownerAction = true, now = 86_400_002L, repeatAlert = false)
        assertEquals(2, store.rows().single()["alertCount"])
        store.reconcileYouTubeAlerts(enabled = true, reviewed = true, priorUploadHeld = true)
        assertTrue(store.rows().isEmpty())
    }

    @Test fun reconciledYouTubeReceiptClearsOnlyTheWarningItProvesResolved() {
        val store = WorkBlockers(context)
        val short = item(WorkKind.YOUTUBE_SHORT_PUBLISH)
        val key = "failure:" + WorkBlockers.scope(short)
        store.flag(key, "YouTube", "A previous YouTube upload on this channel is unconfirmed.", ownerAction = true)
        store.flag("youtube-policy", "YouTube", "Upload eligibility needs a review.", ownerAction = true)
        store.reconcileYouTubeAlerts(enabled = true, reviewed = false, priorUploadHeld = true)
        assertEquals(2, store.rows().size)
        store.reconcileYouTubeAlerts(enabled = true, reviewed = false, priorUploadHeld = false)
        assertEquals("youtube-policy", store.rows().single()["id"])
        store.reconcileYouTubeAlerts(enabled = false, reviewed = false, priorUploadHeld = false)
        assertTrue(store.rows().isEmpty())
    }

    @Test fun failureSurvivesRestartAndUnrelatedSuccessUntilItsOwnSuccess() {
        val store = WorkBlockers(context)
        store.outcome(WorkResult(item(), WorkStatus.FAILED, failure = FailureInfo(FailureClass.UI_MISMATCH, "TikTok caption editor missing")))
        WorkBlockers(context).outcome(WorkResult(item(WorkKind.MARKET_ANALYSIS), WorkStatus.DONE))
        assertEquals("TikTok caption editor missing", WorkBlockers(context).rows().single()["reason"])
        assertEquals(false, WorkBlockers(context).rows().single()["global"])
        WorkBlockers(context).outcome(WorkResult(item(), WorkStatus.DONE))
        assertTrue(store.rows().isEmpty())
    }

    @Test fun ownerBlockerAlertsOnceAndDisappearsOnlyAboveChargeThreshold() {
        fun battery(level: Int) = context.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, level).putExtra(BatteryManager.EXTRA_SCALE, 100))
        val store = WorkBlockers(context)
        battery(7); store.refreshBattery()
        assertEquals(true, store.rows().single()["ownerAction"])
        assertTrue(store.rows().single()["reason"].toString().contains("7%"))
        val manager = shadowOf(context.getSystemService(android.app.NotificationManager::class.java))
        val count = manager.allNotifications.size
        store.refreshBattery(); assertEquals(count, manager.allNotifications.size)
        battery(15); store.refreshBattery(); assertEquals(1, store.rows().size)
        battery(16); store.refreshBattery(); assertTrue(store.rows().isEmpty())
        battery(20); store.refreshBattery(); assertTrue(store.rows().isEmpty())
        assertEquals(count - 1, manager.allNotifications.size)
    }

    @Test fun batteryPauseSurvivesRestartAndUnknownReadings() {
        val hold = BatteryWorkHold(context)
        assertFalse(hold.observe(-1))
        assertTrue(hold.observe(15))
        assertTrue(BatteryWorkHold(context).observe(-1))
        assertFalse(BatteryWorkHold(context).observe(16))
        assertFalse(BatteryWorkHold(context).observe(-1))
        assertFalse(BatteryWorkHold(context).observe(19))
        assertFalse(BatteryWorkHold(context).observe(20))
    }

    @Test fun admissionDoesNotEraseUnconfirmedFailureAndRedactsSecrets() {
        val store = WorkBlockers(context)
        store.outcome(WorkResult(item(), WorkStatus.ESCALATED, failure = FailureInfo(FailureClass.UNKNOWN, "Outcome unproven; terminal PIN 1234", false)))
        store.deferred(item(), "Daily screen budget exhausted")
        store.admitted(item())
        assertEquals(1, store.rows().size)
        assertEquals(true, store.rows().single()["ownerAction"])
        assertFalse(store.rows().single()["reason"].toString().contains("1234"))
    }

    @Test fun anotherDestinationCannotClearFailureAndMissingReasonsAreExplicit() {
        val store = WorkBlockers(context)
        val failed = item(WorkKind.WA_BROADCAST).copy(payload = org.json.JSONObject().put("group_target", "Group A"))
        store.outcome(WorkResult(failed, WorkStatus.FAILED))
        store.outcome(WorkResult(failed.copy(payload = org.json.JSONObject().put("group_target", "Group B")), WorkStatus.DONE))
        assertTrue(store.rows().single()["reason"].toString().contains("without a failure reason"))
        assertEquals(true, store.rows().single()["ownerAction"])
    }

    @Test fun managerSuccessDoesNotClearCustomerConversationBlocker() {
        val store = WorkBlockers(context)
        val customer = item(WorkKind.WA_REPLY_INBOUND).copy(payload=org.json.JSONObject().put("conversation_identity","wa-origin:customer"))
        store.outcome(WorkResult(customer,WorkStatus.FAILED,failure=FailureInfo(FailureClass.UI_MISMATCH,"Original message unavailable")))
        store.outcome(WorkResult(ManagerReportWork.from("+256700123456","status","Update")!!,WorkStatus.DONE))
        assertEquals("Original message unavailable",store.rows().single()["reason"])
    }

    @Test fun groupSuccessClearsOnlyTheSameBoundIdentity() {
        val store=WorkBlockers(context)
        val target="Exact group"
        val oldKey="failure:WA_BROADCAST:${co.sanaa.agent.core.ContentHashing.hash("$target::")}"
        store.flag(oldKey,"Group","Old rejection",now=1000)
        val groupA = WorkBlockers.GroupPromotionEvidence("group-a",target,2000L)
        store.reconcileGroups(listOf(groupA.copy(verifiedAt=500L)))
        assertTrue(store.rows().any { it["reason"]=="Old rejection" })
        val bound = item(WorkKind.WA_BROADCAST).copy(payload = org.json.JSONObject()
            .put("group_id",groupA.id).put("group_target",target))
        store.flag("failure:${WorkBlockers.scope(bound)}","Group","Bound group failure",now=1000)
        store.reconcileGroups(listOf(groupA.copy(id="group-b")))
        assertTrue(store.rows().any { it["reason"]=="Bound group failure" })
        store.reconcileGroups(listOf(groupA))
        assertFalse(store.rows().any { it["reason"]=="Bound group failure" })
        assertTrue(store.rows().any { it["reason"]=="Old rejection" })
        assertTrue(store.resolved().any { it["evidence"].toString().contains("later group promotion") })
    }

    @Test fun normalScheduleWaitDoesNotCreateDeliveryFailure() {
        val store=WorkBlockers(context)
        store.outcome(WorkResult(item(WorkKind.WA_BROADCAST),WorkStatus.SKIPPED,
            failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Group schedule is paused or not due",false)))
        assertTrue(store.rows().isEmpty())
    }

    @Test fun unresolvedGroupRecoveryKeepsOneVisibleBlockerWithoutFrequentAlerts() {
        val store = WorkBlockers(context)
        val key = "failure:WA_BROADCAST:bound-group"
        val reason = "Group recovery check unresolved; no send attempted; next check in 30 minutes"
        store.flag(key, "Group", reason, now = 1_000L)
        store.flag(key, "Group", reason, now = 1_000L + 30 * 60_000L)
        assertEquals(1, store.rows().size)
        val row = org.json.JSONObject(context.getSharedPreferences("work_blockers", Context.MODE_PRIVATE)
            .getString(key, "{}"))
        assertEquals(1_000L, row.getLong("lastAlert"))
        store.flag(key, "Group", reason, now = 1_000L + 6 * 60 * 60_000L)
        assertEquals(1_000L + 6 * 60 * 60_000L, org.json.JSONObject(context
            .getSharedPreferences("work_blockers", Context.MODE_PRIVATE).getString(key, "{}"))
            .getLong("lastAlert"))
    }

    @Test fun droppedTaskDoesNotPromiseAutomaticRetry() {
        val store = WorkBlockers(context)
        val result = WorkResult(item(), WorkStatus.FAILED, failure = FailureInfo(FailureClass.UI_MISMATCH, "Caption unavailable"))
        store.outcome(result, RecoveryDecision.Drop)
        assertEquals(true, store.rows().single()["ownerAction"])
        assertTrue(store.rows().single()["action"].toString().contains("Confirm the outcome"))
    }

    private fun communityEvidence(outcome:String="NO_RELEVANT_POST",model:Int=1,read:Int=1)=WorkResult(
        item(WorkKind.TIKTOK_COMMENT_REPLY),WorkStatus.SKIPPED,outcomeFacts=listOf(org.json.JSONObject()
            .put("interaction_outcome",outcome).put("observed_this_cycle",read)
            .put("model_decisions_this_cycle",model).put("model_failure_kind","").toString()))

    @Test fun qualifiedNoActionResolvesSameBrainFaultAndRetainsHonestHistory() {
        val store=WorkBlockers(context)
        store.outcome(WorkResult(item(WorkKind.TIKTOK_COMMENT_REPLY),WorkStatus.SKIPPED,
            failure=FailureInfo(FailureClass.TRANSIENT_NETWORK,"Community decision service unavailable; no comment dispatched")),RecoveryDecision.Requeue(300000))
        WorkBlockers(context).outcome(communityEvidence())
        assertTrue(store.rows().isEmpty())
        assertTrue(store.resolved().single()["evidence"].toString().contains("no comment delivery claimed"))
    }

    @Test fun legacyBrainFaultNeedsRealModelEvidenceNotFallbackOrPriorityYield() {
        val store=WorkBlockers(context)
        store.flag("failure:${WorkBlockers.scope(item(WorkKind.TIKTOK_COMMENT_REPLY))}","Community",
            "Community decision service unavailable; no comment dispatched")
        store.outcome(communityEvidence(model=0))
        store.outcome(communityEvidence(outcome="YIELDED_TO_PRIORITY_WORK"))
        assertEquals(1,store.rows().size)
        store.outcome(communityEvidence())
        assertTrue(store.rows().isEmpty())
    }

    @Test fun qualifiedReadDoesNotClearUnknownDeliveryWarningOrOwnerReview() {
        val store=WorkBlockers(context)
        val social=item(WorkKind.TIKTOK_COMMENT_REPLY)
        for(reason in listOf("Uncertain comment delivery","Platform warning",
            "Community decision service unavailable; no comment dispatched; warning")) {
            store.flag("failure:${WorkBlockers.scope(social)}","Community",reason)
            store.outcome(communityEvidence())
            assertEquals(reason,store.rows().single()["reason"])
        }
        store.flag("failure:${WorkBlockers.scope(social)}","Community",
            "Community decision service unavailable; no comment dispatched",ownerAction=true)
        store.outcome(communityEvidence())
        assertEquals(1,store.rows().size)
    }

    @Test fun freshReadResolvesOnlyPreDispatchReaderFaultAndNotOtherTasks() {
        val store=WorkBlockers(context)
        store.flag("failure:${WorkBlockers.scope(item(WorkKind.TIKTOK_COMMENT_REPLY))}","Community","TikTok feed unavailable")
        store.outcome(WorkResult(item(WorkKind.MARKET_ANALYSIS),WorkStatus.DONE))
        store.outcome(communityEvidence(model=0,read=0))
        assertEquals(1,store.rows().size)
        store.outcome(communityEvidence(model=0))
        assertTrue(store.rows().isEmpty())
    }
    @Test fun warmBatteryDoesNotRecreateAGlobalPublicationHold() {
        val store=WorkBlockers(context)
        store.flag("device:temperature","Device temperature","Old global temperature hold",global=true)
        val intent=Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL,46)
            .putExtra(BatteryManager.EXTRA_SCALE,100).putExtra(BatteryManager.EXTRA_TEMPERATURE,470)
        context.sendStickyBroadcast(intent)
        store.refreshBattery()
        assertFalse(store.rows().any { it["id"]=="device:temperature" || it["global"]==true })
    }
}
