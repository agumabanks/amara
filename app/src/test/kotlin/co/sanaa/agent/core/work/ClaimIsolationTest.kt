package co.sanaa.agent.core.work

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ClaimIsolationTest {
    private val item = WorkItem("post",Domain.INSTAGRAM,WorkKind.INSTAGRAM_PUBLISH,
        baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)

    @Test fun brokenBoundaryEndsOnlyThisOccurrenceAndDoesNotLeakDetails() = runBlocking {
        val result=AmaraWorkLoop.isolateClaim(item) { error("private text") }
        assertEquals(WorkStatus.ESCALATED,result.status)
        assertFalse(result.failure!!.recoverable)
        assertFalse(result.failure!!.summary.contains("private text"))
        val kinds=mutableSetOf<WorkKind>()
        AmaraWorkLoop.isolateAfterOutcome(item,kinds,mutableSetOf())
        assertEquals(setOf(WorkKind.INSTAGRAM_PUBLISH),kinds)
        val next=item.copy(domain=Domain.WHATSAPP,kind=WorkKind.WA_BROADCAST,dedupeKey="group")
        assertEquals(WorkStatus.DONE,AmaraWorkLoop.isolateClaim(next) { WorkResult(next,WorkStatus.DONE) }.status)
    }

    @Test(expected=CancellationException::class)
    fun ownerCancellationStillStopsWork() {
        runBlocking { AmaraWorkLoop.isolateClaim(item) { throw CancellationException() } }
    }
}
