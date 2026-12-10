package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TikTokCadenceTest {
    @Test fun activeHoursKeepAnAdmittedOpportunityAndUseSlowerSpacingAfterSettlement() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("tiktok_cadence",Context.MODE_PRIVATE).edit().clear().commit()
        val cadence=TikTokCadence(context)
        val at=java.time.ZonedDateTime.of(2026,10,9,19,50,0,0,java.time.ZoneId.of("Africa/Kampala")).toInstant().toEpochMilli()
        val due=cadence.dueAt(19,at)
        cadence.setActivityWindow(8,20,38,"Africa/Kampala")
        assertEquals(due,cadence.dueAt(19,at+60_000))
        val settled=at+20*60_000L
        cadence.finishOpportunity("tiktok-due-$due",19,settled)
        assertEquals(settled+38*60_000L,TikTokCadence(context).dueAt(19,settled))
        assertEquals(19*60_000L,TikTokCadence.activityDelayMillis(19,38,8,8,20))
        assertEquals(38*60_000L,TikTokCadence.activityDelayMillis(19,38,20,8,20))
        assertEquals(19*60_000L,TikTokCadence.activityDelayMillis(19,10,21,8,20))
    }
    @Test fun recoveryUsesFreshSlowerEveningOpportunitiesAndExpiresAtMidnight() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.getSharedPreferences("tiktok_cadence",Context.MODE_PRIVATE).edit().clear().commit()
        val cadence=TikTokCadence(c);cadence.setActivityWindow(8,20,38,"Africa/Kampala")
        val at=java.time.ZonedDateTime.of(2026,10,9,20,0,0,0,java.time.ZoneId.of("Africa/Kampala")).toInstant().toEpochMilli()
        val due=cadence.dueAt(19,at)
        cadence.finishOpportunity("tiktok-due-$due",19,due,verified=false,recoveryNeeded=true,remainingTarget=30)
        val ordinary=cadence.dueAt(19,due);assertEquals(due+38*60_000L,ordinary)
        cadence.finishOpportunity("tiktok-due-$ordinary",19,ordinary,verified=true,recoveryNeeded=true,remainingTarget=30)
        val recovered=cadence.dueAt(19,ordinary);assertEquals(ordinary+29*60_000L,recovered)
        val tomorrow=at+5*3_600_000L
        cadence.finishOpportunity("tiktok-due-$recovered",19,tomorrow,verified=false)
        assertEquals(tomorrow+38*60_000L,cadence.dueAt(19,tomorrow))
    }
    @Test fun randomizedBoundsAndDurableDueTime() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("tiktok_cadence", Context.MODE_PRIVATE).edit().clear().commit()
        assertEquals(30 * 60_000L, TikTokCadence.randomDelayMillis(30, 0.0))
        assertEquals(30 * 60_000L, TikTokCadence.randomDelayMillis(30, 1.0))
        val cadence = TikTokCadence(context)
        val due = cadence.dueAt(30, 1000)
        assertEquals(due, TikTokCadence(context).dueAt(30, 2000))
        cadence.finishOpportunity("wrong-key", 30, due)
        assertEquals(due, cadence.dueAt(30, due))
        cadence.finishOpportunity("tiktok-due-$due", 30, due)
        val next = cadence.dueAt(30, due)
        assertTrue(next - due in 30 * 60_000L..30 * 60_000L)
        cadence.finishOpportunity("tiktok-due-$due", 30, due)
        assertEquals(next, cadence.dueAt(30, due))
        cadence.finishOpportunity("tiktok-due-$next",30,next,verified=false)
        assertEquals(next+30*60_000L,cadence.dueAt(30,next))
    }

    @Test fun ownerClosedOpportunityAdvancesInsteadOfKeepingItsTombstoneDueForever() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("tiktok_cadence", Context.MODE_PRIVATE).edit().clear().commit()
        val cadence = TikTokCadence(context)
        val due = cadence.dueAt(30, 1_000)
        cadence.skipOwnerClosedOpportunity("wrong-key", 30, due)
        assertEquals(due, cadence.dueAt(30, due))

        cadence.skipOwnerClosedOpportunity("tiktok-due-$due", 30, due)
        assertEquals(due + 30 * 60_000L, cadence.dueAt(30, due))
    }
    @Test fun tenMinuteCadenceStartsAfterSettledAttemptAndDoesNotBurstAfterPause() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("tiktok_cadence", Context.MODE_PRIVATE).edit().clear().commit()
        val cadence = TikTokCadence(context)
        val due = cadence.dueAt(10, 1000)
        cadence.finishOpportunity("tiktok-due-$due", 10, due + 120_000)
        val next = cadence.dueAt(10, due + 120_000)
        assertEquals(due + 120_000 + 600_000, next)
        cadence.finishOpportunity("tiktok-due-$next", 10, next + 1_300_000)
        assertEquals(next + 1_300_000 + 600_000, cadence.dueAt(10, next + 1_300_000))
    }

    @Test fun explicitIntervalRestorationStartsOneFutureOpportunityAfterLongDowntime() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("tiktok_cadence",Context.MODE_PRIVATE).edit().clear().commit()
        val cadence=TikTokCadence(context);cadence.dueAt(10,1000)
        val restored=4L*86400000
        cadence.restartInterval(30,restored)
        assertEquals(restored+1800000,cadence.dueAt(30,restored+1000))
        assertEquals(restored+1800000,TikTokCadence(context).dueAt(30,restored+10000))
    }

    @Test fun recoveredTombstoneEndsEarlierAccelerationBeforeEveningScheduling() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.getSharedPreferences("tiktok_cadence",Context.MODE_PRIVATE).edit().clear().commit()
        val cadence=TikTokCadence(c);cadence.setActivityWindow(8,20,38,"Africa/Kampala")
        val now=java.time.ZonedDateTime.of(2026,10,11,21,0,0,0,java.time.ZoneId.of("Africa/Kampala")).toInstant().toEpochMilli()
        val due=cadence.dueAt(19,now)
        cadence.finishOpportunity("tiktok-due-$due",19,due,verified=true,recoveryNeeded=true,remainingTarget=30)
        val accelerated=cadence.dueAt(19,due)
        assertEquals(due+29*60_000L,accelerated)
        cadence.skipOwnerClosedOpportunity("tiktok-due-$accelerated",19,accelerated)
        assertEquals(accelerated+38*60_000L,TikTokCadence(c).dueAt(19,accelerated))
    }

}
