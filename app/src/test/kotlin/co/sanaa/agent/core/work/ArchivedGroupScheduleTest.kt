package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ArchivedGroupScheduleTest {
    @Test fun onlyFreshMatchingScheduledWorkCanUseAnUnchangedArchive() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val old = SideEffectTransaction("legacy", CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            "Group", "old-content", null, SideEffectState.UNCERTAIN, 10, 20, "")
        val history = ArchivedGroupSchedule(context)
        val binding = ContentHashing.hash("g:Group")
        val key = "wa-group-period:50:$binding"
        fun historical(scope: String = "7:1", work: String = key, created: Long = 51,
            effects: List<SideEffectTransaction> = listOf(old)) =
            ArchivedGroupSchedule(context).historical("g", "Group", scope, effects, work, created)
        assertFalse(history.remember("g", "Group", "7:1", listOf(old), 50))
        OwnerBacklogArchive(context).retire(listOf(old), 40, 45)
        assertFalse(historical())
        assertTrue(history.remember("g", "Group", "7:1", listOf(old), 50))
        assertFalse(history.remember("g", "Group", "7:1", listOf(old), 60))
        assertTrue(historical())
        assertTrue(historical(work = "wa-group-recovery:50:$binding"))
        assertFalse(historical("7:2"))
        assertFalse(historical(""))
        assertFalse(historical(work = "owner-group-batch:50:$binding"))
        assertFalse(historical(work = "wa-group-period:50:other"))
        assertFalse(historical(created = 49))
        assertFalse(historical(effects = listOf(old.copy(evidence = "changed"))))
        assertFalse(historical(effects = listOf(old, old.copy(state = SideEffectState.ACTING))))
        val newer = old.copy(idempotencyKey = "another", createdAt = 52, updatedAt = 55)
        OwnerBacklogArchive(context).retire(listOf(newer), 60, 65)
        assertFalse(historical(effects = listOf(old, newer)))
        assertNull(OwnerGroupCampaignRestart(context).latest("g"))
    }
}
