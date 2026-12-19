package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.*
import co.sanaa.agent.core.work.WorkStatus
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GroupOutcomeObservationTest {
    private lateinit var settings: WhatsAppGroupSettings
    private lateinit var entry: DirectoryEntry
    private var now = 1_000_000L

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("whatsapp_group_settings", 0).edit().clear().commit()
        entry = DirectoryEntry("synthetic-group", "Synthetic group", null, emptySet(), true,
            EntrySource.WHATSAPP, 1L, Ambiguity.UNIQUE, Classification.UNKNOWN, CommercialConsent.UNKNOWN,
            mapOf(Operation.SEND to Permission.ALLOW), null, null)
        settings = WhatsAppGroupSettings(context) { now }
    }

    private fun result(flag: String? = null, status: WorkStatus = WorkStatus.FAILED): WorkResult {
        val payload = JSONObject().put("group_id", entry.id).put("group_target", entry.displayName)
        flag?.let { payload.put(it, true) }
        return WorkResult(WorkItem("synthetic-check", Domain.WHATSAPP, WorkKind.WA_BROADCAST,
            payload, 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30), status,
            failure = FailureInfo(FailureClass.TRANSIENT_NETWORK, "Synthetic observation failure"))
    }

    @Test fun unstartedPeriodAdvancesOnceWithoutInventingAnAttemptOrOverwritingAHold() {
        val skip = result(status = WorkStatus.SKIPPED)
        val suffix = ContentHashing.hash("${entry.id}:${entry.displayName}")
        fun period() = skip.copy(item = skip.item.copy(dedupeKey = "wa-group-period:${settings.due(entry)}:$suffix"),
            noExternalAction = true, unstartedGroupPeriod = true)
        val original = period()
        val before = settings.row(entry)
        assertFalse(settings.recordWorkOutcome(entry, original, "UNCERTAIN"))
        assertTrue(settings.recordWorkOutcome(entry, original, "NOT_STARTED"))
        assertEquals(now + settings.interval(entry) * 60_000L, settings.due(entry))
        assertEquals(before["lastWorkKey"], settings.row(entry)["lastWorkKey"])
        assertEquals(before["lastPromotionAt"], settings.row(entry)["lastPromotionAt"])
        now = settings.due(entry)
        assertFalse(settings.recordWorkOutcome(entry, original, "NOT_STARTED"))
        settings.retainUnresolvedHold(entry)
        val held = settings.row(entry)
        assertFalse(settings.recordWorkOutcome(entry, period(), "NOT_STARTED"))
        assertEquals(held, settings.row(entry))
    }

    @Test fun failedRecoveryChecksKeepTheOriginalUncertainDeliveryAndBackoffEvidence() {
        settings.outcome(entry, "FAILED", "Uncertain delivery", "original-uncertain", "UNCERTAIN")
        settings.recoveryChecked(entry)
        settings.recordCheck(entry, false, "Original receipt still needs verification")
        val before = settings.row(entry)
        val due = settings.due(entry)
        now += 60_000L
        for (flag in listOf("read_only", "recovery_check", "schedule_reassessment")) {
            assertFalse(settings.recordWorkOutcome(entry, result(flag), "NOT_STARTED"))
            assertEquals(before, settings.row(entry))
            assertEquals(due, settings.due(entry))
        }
        assertEquals("original-uncertain", settings.row(entry)["lastWorkKey"])
        assertEquals(true, settings.row(entry)["paused"])
    }

    @Test fun successfulObservationsCannotInventPublicationOrResetTheSavedInterval() {
        settings.outcome(entry, "DONE", "", "original-verified", "VERIFIED")
        val before = settings.row(entry)
        now += 60_000L
        assertFalse(settings.recordWorkOutcome(entry, result("read_only", WorkStatus.DONE), "NOT_STARTED"))
        assertFalse(settings.recordWorkOutcome(entry, result(status = WorkStatus.DONE).copy(noExternalAction = true), "NOT_STARTED"))
        assertEquals(before, settings.row(entry))
    }

    @Test fun yieldedSkippedAndMismatchedResultsCannotReplacePromotionEvidence() {
        val before = settings.row(entry)
        assertFalse(settings.recordWorkOutcome(entry, result().copy(yieldedBeforeDispatch = true), "NOT_STARTED"))
        assertFalse(settings.recordWorkOutcome(entry, result(status = WorkStatus.SKIPPED), "NOT_STARTED"))
        val other = result().let { it.copy(item = it.item.copy(payload = JSONObject(it.item.payload.toString()).put("group_id", "other-group"))) }
        assertFalse(settings.recordWorkOutcome(entry, other, "VERIFIED"))
        assertEquals(before, settings.row(entry))
    }

    @Test fun actualPromotionOutcomesStillRecordVerifiedAndUncertainReceipts() {
        assertTrue(settings.recordWorkOutcome(entry, result(status = WorkStatus.DONE), "VERIFIED"))
        assertEquals("VERIFIED", settings.row(entry)["lastDispatchState"])
        assertEquals(now, settings.row(entry)["lastPromotionAt"])
        now += 60_000L
        assertTrue(settings.recordWorkOutcome(entry, result().copy(failure = FailureInfo(FailureClass.UNKNOWN, "Uncertain delivery")), "UNCERTAIN"))
        assertEquals("UNCERTAIN", settings.row(entry)["lastDispatchState"])
        assertEquals(true, settings.row(entry)["paused"])
    }
}
