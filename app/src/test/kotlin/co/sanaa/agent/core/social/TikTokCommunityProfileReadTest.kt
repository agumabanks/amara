package co.sanaa.agent.core.social

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TikTokCommunityProfileReadTest {
    @Test fun coldLaunchStillNeedsAnObservedAccount() = runBlocking {
        assertEquals(60_000L,TikTokCommunityProfileRead.MAX_READ_MS)
        assertSame(TikTokCommunityProfileRead.Result.Unreadable,
            TikTokCommunityProfileRead.read<String>(priorityReady={false},observe={null},budgetMs=45_001L))
    }
    @Test fun delayedNativeProfileCanFinishAndStillPreservesItsObservedValue() = runBlocking {
        val value=Any()
        val result=TikTokCommunityProfileRead.read(priorityReady={false},observe={delay(60);value},budgetMs=500)
        assertTrue(result is TikTokCommunityProfileRead.Result.Ready)
        assertSame(value,(result as TikTokCommunityProfileRead.Result.Ready).value)
    }
    @Test fun timeoutAndUnreadableAreDifferentAndNeitherCreatesIdentityProof() = runBlocking {
        assertSame(TikTokCommunityProfileRead.Result.TimedOut,
            TikTokCommunityProfileRead.read(priorityReady={false},observe={delay(500);"account"},budgetMs=30))
        assertSame(TikTokCommunityProfileRead.Result.Unreadable,
            TikTokCommunityProfileRead.read<String>(priorityReady={false},observe={null},budgetMs=100))
    }
    @Test fun newlyReadyCustomerOrPostWorkWinsBeforeReturnedProfileIsUsed() = runBlocking {
        var ready=false
        val result=TikTokCommunityProfileRead.read(priorityReady={ready},observe={delay(10);ready=true;"account"},budgetMs=100)
        assertSame(TikTokCommunityProfileRead.Result.Yielded,result)
        var invoked=false
        assertSame(TikTokCommunityProfileRead.Result.Yielded,
            TikTokCommunityProfileRead.read(priorityReady={true},observe={invoked=true;"account"}))
        assertFalse(invoked)
    }
    @Test fun queuedWorkInterruptsColdLaunchAndWaitsForCleanup() = runBlocking {
        var queued = false
        var cleaned = false
        val started = CompletableDeferred<Unit>()
        val pending = async {
            TikTokCommunityProfileRead.read<String>(
                priorityReady = { false },
                queuedPriority = { queued },
                observe = {
                    try {
                        started.complete(Unit)
                        awaitCancellation()
                    } finally {
                        cleaned = true
                    }
                },
                budgetMs = 3_000L,
            )
        }
        started.await()
        queued = true
        assertSame(TikTokCommunityProfileRead.Result.Yielded, pending.await())
        assertTrue(cleaned)
    }

    @Test fun scheduleBecomingImminentStillDiscardsReturnedAccountEvenWithAnEmptyQueue() = runBlocking {
        var imminent = false
        val result = TikTokCommunityProfileRead.read(
            priorityReady = { imminent },
            queuedPriority = { false },
            observe = { imminent = true; "@fixture" },
        )
        assertSame(TikTokCommunityProfileRead.Result.Yielded, result)
    }

    @Test fun cancellingTheParentStopsTheProfileReadWithoutTurningItIntoAYield() = runBlocking {
        val started = CompletableDeferred<Unit>()
        var cleaned = false
        val pending = async {
            TikTokCommunityProfileRead.read<String>(
                priorityReady = { false },
                observe = {
                    try {
                        started.complete(Unit)
                        awaitCancellation()
                    } finally {
                        cleaned = true
                    }
                },
            )
        }
        started.await()
        pending.cancelAndJoin()
        assertTrue(pending.isCancelled)
        assertTrue(cleaned)
    }

    @Test fun cancellationPropagatesAndAnInvalidBudgetCannotBecomeAnUnboundedRead() = runBlocking {
        val cancelled=kotlinx.coroutines.CancellationException("owner stopped")
        try { TikTokCommunityProfileRead.read<String>(priorityReady={false},observe={throw cancelled});fail() }
        catch(error:kotlinx.coroutines.CancellationException) { assertEquals(cancelled.message,error.message) }
        for(limit in listOf(0L,60_001L)) {
            try { TikTokCommunityProfileRead.read(priorityReady={false},observe={"account"},budgetMs=limit);fail() }
            catch(expected:IllegalArgumentException) { }
        }
    }
}
