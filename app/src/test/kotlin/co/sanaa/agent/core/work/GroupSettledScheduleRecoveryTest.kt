package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.sources.*
import co.sanaa.agent.modules.WhatsAppGroupSettings
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class GroupSettledScheduleRecoveryTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private fun snapshot()=WorldSnapshot(false,true,80,ThermalState.NORMAL,true,12,false,0,0,0)
    @Before fun reset() {
        context.deleteDatabase("amara_work_queue.db")
        context.getSharedPreferences("whatsapp_group_settings",Context.MODE_PRIVATE).edit().clear().commit()
    }
    @Test fun accountReviewRenewsOnlyReadOnlyInspectionKeys() = runBlocking {
        var reviewed = 0L
        var settled = false
        val source = WhatsAppGroupSource({true}, {listOf(GroupDestination("id", "Sales group"))},
            nextDue = {1000L}, clock = {5000L}, lastAccountReview = {reviewed}, settledSchedule = {_,_-> settled})
        val send = source.propose(snapshot()).single()
        settled = true
        val prior = source.propose(snapshot()).single()
        reviewed = 4000L
        val current = source.propose(snapshot()).single()
        assertNotEquals(prior.dedupeKey, current.dedupeKey)
        assertTrue(current.payload.getBoolean("read_only"))
        assertTrue(current.payload.getBoolean("recovery_check"))
        assertFalse(Capability.CONSENT_TIER_2 in current.requires)
        assertEquals(send.dedupeKey, current.payload.getString("schedule_original_key"))
        settled = false
        assertEquals(send.dedupeKey, source.propose(snapshot()).single().dedupeKey)
    }

    @Test fun settledCancelledSlotBecomesOnlyReadOnlyReassessmentAndOriginalSurvivesRestart()=runBlocking {
        val group=GroupDestination("synthetic","Sales group")
        var reviewDue=0L
        var now=1000L
        WorkQueue(context).use { q ->
            val source=WhatsAppGroupSource({true},{listOf(group)},nextDue={1000},clock={now},
                settledSchedule={k,g->q.settledGroupSchedule(k,g.id,g.name)},scheduleReviewAt={reviewDue})
            val original=source.propose(snapshot()).single();q.offer(original)
            assertFalse(source.propose(snapshot()).single().payload.optBoolean("schedule_reassessment"))
            val payload=JSONObject(original.payload.toString()).put("owner_disposition","cancelled_before_claim")
            q.writableDatabase.execSQL("UPDATE work_items SET status='OWNER_CLOSED',payload=? WHERE dedupe_key=?",
                arrayOf(payload.toString(),original.dedupeKey))
            val review=source.propose(snapshot()).single()
            assertTrue(review.payload.getBoolean("read_only"))
            assertTrue(review.payload.getBoolean("recovery_check"))
            assertTrue(review.payload.getBoolean("schedule_reassessment"))
            assertEquals(original.dedupeKey,review.payload.getString("schedule_original_key"))
            assertEquals(1000L,review.payload.getLong("schedule_original_due"))
            assertNotEquals(original.dedupeKey,review.dedupeKey)
            assertEquals(review.dedupeKey,source.propose(snapshot()).single().dedupeKey)
            reviewDue=2000
            assertTrue(source.propose(snapshot()).isEmpty())
            now=2000
            assertTrue(source.propose(snapshot()).single().payload.getBoolean("read_only"))
            WorkQueue(context).use { reopened ->
                assertTrue(reopened.settledGroupSchedule(original.dedupeKey,group.id,group.name))
                assertEquals(WorkQueue.SettledGroupSchedule.UNCLAIMED_CANCELLATION,
                    reopened.groupScheduleDisposition(original.dedupeKey, group.id, group.name))
                assertFalse(reopened.settledGroupSchedule(original.dedupeKey,"other",group.name))
                assertFalse(reopened.settledGroupSchedule(original.dedupeKey,group.id,"Renamed"))
                assertEquals(payload.toString(),reopened.boundPayload(original.dedupeKey).toString())
                reopened.writableDatabase.execSQL("UPDATE work_items SET attempt=1 WHERE dedupe_key=?",
                    arrayOf(original.dedupeKey))
                assertEquals(WorkQueue.SettledGroupSchedule.OWNER_CLOSED,
                    reopened.groupScheduleDisposition(original.dedupeKey, group.id, group.name))
            }
        }
    }
    @Test fun unknownOwnerDispositionAndActiveWorkCannotBecomeScheduleRecovery() {
        WorkQueue(context).use { q ->
            val p=JSONObject().put("group_id","a").put("group_target","Sales")
            val item=WorkItem("period",Domain.WHATSAPP,WorkKind.WA_BROADCAST,p,baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=10)
            q.offer(item)
            assertFalse(q.settledGroupSchedule("period","a","Sales"))
            q.writableDatabase.execSQL("UPDATE work_items SET status='OWNER_CLOSED' WHERE dedupe_key='period'")
            assertFalse(q.settledGroupSchedule("period","a","Sales"))
            q.writableDatabase.execSQL("UPDATE work_items SET status='NEEDS_REVIEW' WHERE dedupe_key='period'")
            assertFalse(q.settledGroupSchedule("period","a","Sales"))
        }
    }
    @Test fun ownerPauseAndChangedDueWinAgainstFutureCadenceResume() {
        val entry=DirectoryEntry("a","Sales",null,emptySet(),true,EntrySource.OWNER_CREATED,1L,
            Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,
            ContactDirectoryStore.operationsForLevel(ContactPermission.SEND),null,null)
        var now=1000L
        val settings=WhatsAppGroupSettings(context){now}
        settings.outcome(entry,"VERIFIED","","successful","VERIFIED")
        val due=settings.due(entry)
        now=due+1000
        settings.retainUnresolvedHold(entry)
        assertFalse(settings.resumeVerifiedSchedule(entry,"successful",expectedUnpausedDue=due))
        assertTrue(settings.row(entry)["paused"]==true)
        // Independent fresh settings demonstrate compare-and-set on a changed interval/due.
        context.getSharedPreferences("whatsapp_group_settings",Context.MODE_PRIVATE).edit().clear().commit()
        settings.outcome(entry,"VERIFIED","","successful","VERIFIED")
        assertFalse(settings.resumeVerifiedSchedule(entry,"successful",expectedUnpausedDue=due))
        val current=settings.due(entry)
        assertTrue(settings.resumeVerifiedSchedule(entry,"successful",expectedUnpausedDue=current))
        assertEquals("successful",settings.row(entry)["lastWorkKey"])
        assertEquals("VERIFIED",settings.row(entry)["lastDispatchState"])
    }

    @Test fun cancelledFirstSlotAdvancesOnlyToTheNextRegularSlot() = runBlocking {
        val group = GroupDestination("first-slot", "Sales group")
        val directory = ContactDirectory(ContactDirectoryStore(context))
        val entry = directory.upsert(DirectoryEntry(group.id, group.name, null, emptySet(), true,
            EntrySource.OWNER_CREATED, null, Ambiguity.UNIQUE, Classification.UNKNOWN, CommercialConsent.UNKNOWN,
            ContactDirectoryStore.operationsForLevel(ContactPermission.SEND), null, null))
        var now = 1000L
        val settings = WhatsAppGroupSettings(context) { now }
        settings.update(directory, entry.id, "resume", true)
        settings.update(directory, entry.id, "intervalMinutes", 30)
        val source = WhatsAppGroupSource({ true }, { listOf(group) }, nextDue = { settings.due(entry) }, clock = { now })
        val cancelled = source.propose(snapshot()).single()

        assertTrue(settings.advancePastCancelledSchedule(entry, now))
        assertFalse(settings.advancePastCancelledSchedule(entry, now))
        assertTrue(source.propose(snapshot()).isEmpty())
        now += 30 * 60_000L
        val next = source.propose(snapshot()).single()
        assertNotEquals(cancelled.dedupeKey, next.dedupeKey)
        assertEquals("", settings.row(entry)["lastWorkKey"])
        assertEquals(0L, settings.row(entry)["lastPromotionAt"])
    }
}
