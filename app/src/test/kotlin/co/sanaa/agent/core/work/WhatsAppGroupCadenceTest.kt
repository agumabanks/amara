package co.sanaa.agent.core.work

import co.sanaa.agent.core.work.sources.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppGroupCadenceTest {
    private fun snapshot(owner:Boolean=false,quiet:Boolean=false)=WorldSnapshot(
        owner,true,80,ThermalState.NORMAL,true,12,quiet,0,0,0)
    @Test fun legacySelfAndStatusEntriesNeverBecomeGroupPromotions()=runBlocking {
        val groups=listOf("You","You (You)","Message yourself","My status","My statuses","Sales group")
            .mapIndexed { n,name->GroupDestination("id"+n,name) }
        val source=WhatsAppGroupSource({true},{groups},nextDue={0},clock={1000})
        assertEquals(listOf("Sales group"),source.propose(snapshot()).map {it.payload.getString("group_target")})
    }
    @Test fun eachGroupUsesItsOwnDueTimeAndMissedDaysProposeOnlyOneOccurrence()=runBlocking {
        var now=1000L
        val a=GroupDestination("hourly","Hourly group")
        val b=GroupDestination("daily","Daily group")
        val source=WhatsAppGroupSource({true},{listOf(a,b)},nextDue={if(it.id=="hourly")1000 else 2000},clock={now})
        val first=source.propose(snapshot()).single()
        assertEquals("hourly",first.payload.getString("group_id"))
        assertEquals(first.dedupeKey,source.propose(snapshot()).single().dedupeKey)
        now=7*86_400_000L
        val late=source.propose(snapshot())
        assertEquals(2,late.size)
        assertEquals(first.dedupeKey,late.first().dedupeKey)
        assertEquals(late.map{it.dedupeKey},source.propose(snapshot()).map{it.dedupeKey})
    }
    @Test fun pausedGroupUsesRecoveryBackoffWithoutSuppressingIndependentDuePromotion()=runBlocking {
        var now=1000L
        val source=WhatsAppGroupSource({true},{listOf(GroupDestination("held","Held"),GroupDestination("ready","Ready"))},
            nextDue={0},recoveryDue={2000},isPaused={it.id=="held"},clock={now})
        assertEquals("ready",source.propose(snapshot()).single().payload.getString("group_id"))
        now=2000
        val rows=source.propose(snapshot())
        assertTrue(rows.single{it.payload.getString("group_id")=="held"}.payload.getBoolean("read_only"))
        assertFalse(rows.single{it.payload.getString("group_id")=="ready"}.payload.getBoolean("read_only"))
    }
    @Test fun alwaysOnGroupsRetainTheirOwnCadenceThroughQuietHoursButYieldToOwner()=runBlocking {
        val source=WhatsAppGroupSource({true},{listOf(GroupDestination("a","Sales"))},nextDue={0},clock={1000},alwaysOn={true})
        assertTrue(source.propose(snapshot(quiet=true)).single().payload.getBoolean("owner_always_on"))
        assertTrue(source.propose(snapshot(owner=true,quiet=true)).isEmpty())
    }
    @Test fun ownerActivityQuietHoursAndDisablePreventAllProposals()=runBlocking {
        var enabled=true
        val source=WhatsAppGroupSource({enabled},{listOf(GroupDestination("a","Sales"))},nextDue={0},clock={1000})
        assertTrue(source.propose(snapshot(owner=true)).isEmpty())
        assertTrue(source.propose(snapshot(quiet=true)).isEmpty())
        enabled=false
        assertTrue(source.propose(snapshot()).isEmpty())
    }
}
