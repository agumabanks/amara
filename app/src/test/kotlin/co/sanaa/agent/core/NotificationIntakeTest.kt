package co.sanaa.agent.core

import android.database.sqlite.SQLiteDatabaseLockedException
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class NotificationIntakeTest {
    @Test fun persistenceRunsOffCallerThreadAndRetriesOnlyLockContention() = runBlocking {
        val caller = Thread.currentThread()
        var calls = 0
        val result = NotificationIntake.persist {
            assertNotSame(caller, Thread.currentThread())
            if (++calls < 3) throw SQLiteDatabaseLockedException("busy")
            "original-id"
        }
        assertEquals("original-id", result)
        assertEquals(3, calls)
        var invalidCalls = 0
        try {
            NotificationIntake.persist { invalidCalls++; throw IllegalArgumentException("invalid") }
            fail("Invalid intake must surface")
        } catch (_: IllegalArgumentException) { assertEquals(1, invalidCalls) }
    }

    @Test fun bothNotificationPathsSerializeAndCancellationDoesNotLoseTheLane() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        val first = async { NotificationIntake.persist { entered.complete(Unit); release.await(); 1 } }
        entered.await()
        var secondRan = false
        val waiting = launch { NotificationIntake.persist { secondRan = true } }
        yield()
        waiting.cancelAndJoin()
        assertFalse(secondRan)
        release.countDown()
        assertEquals(1, first.await())
        assertEquals(2, NotificationIntake.persist { 2 })
    }
}
