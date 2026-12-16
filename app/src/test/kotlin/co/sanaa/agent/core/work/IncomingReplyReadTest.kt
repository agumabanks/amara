package co.sanaa.agent.core.work

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class IncomingReplyReadTest {
    @Test fun aWaitingCustomerPreventsOptionalResearchFromStarting()=runBlocking {
        val result=IncomingReplyRead.await(1000,{true}) {error("Read must not start")}
        assertSame(IncomingReplyRead.Result.Yielded,result)
    }
    @Test fun aNewCustomerStopsAnAlreadyRunningReadAndWaitsForItsCleanup()=runBlocking {
        var pending=false;var cleaned=false;val started=CompletableDeferred<Unit>()
        val read=async {IncomingReplyRead.await(3000,{pending}) {
            try {started.complete(Unit);awaitCancellation()}finally {cleaned=true}
        }}
        started.await();pending=true
        assertSame(IncomingReplyRead.Result.Yielded,read.await());assertTrue(cleaned)
    }
    @Test fun anOrdinaryReadKeepsItsResultIncludingNull()=runBlocking {
        assertEquals(IncomingReplyRead.Result.Ready("verified profile"),IncomingReplyRead.await(1000,{false}) {"verified profile"})
        assertEquals(IncomingReplyRead.Result.Ready(null),IncomingReplyRead.await(1000,{false}) {null})
    }
    @Test fun aCompletedReadIsNotLostBetweenPollingIntervals()=runBlocking {
        val result=IncomingReplyRead.await(150,{false}) {yield(); "read"}
        assertEquals(IncomingReplyRead.Result.Ready("read"),result)
    }
    @Test fun aReadTimeoutCleansUpWithoutPretendingAnIncomingWasHandled()=runBlocking {
        var cleaned=false
        val result=IncomingReplyRead.await(30,{false}) {try {awaitCancellation()}finally {cleaned=true}}
        assertSame(IncomingReplyRead.Result.TimedOut,result);assertTrue(cleaned)
    }
    @Test fun stoppingTheParentCancelsTheReadInsteadOfReturningAYieldedSuccess()=runBlocking {
        val started=CompletableDeferred<Unit>();var cleaned=false
        val parent=async {IncomingReplyRead.await(3000,{false}) {
            try {started.complete(Unit);awaitCancellation()}finally {cleaned=true}
        }}
        started.await();parent.cancelAndJoin();assertTrue(parent.isCancelled);assertTrue(cleaned)
    }
}
