package co.sanaa.agent.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class BackgroundSyncRunnerTest {
    @Test fun blockedUploadDoesNotBlockCallerOrStartDuplicateAndCanRunAgain() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val runner = BackgroundSyncRunner(scope)
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            assertTrue(runner.request { entered.complete(Unit); release.await() })
            withTimeout(2000) { entered.await() }
            assertFalse(runner.request { error("Duplicate upload") })
            // The caller can do useful work while the upload remains suspended.
            assertFalse(release.isCompleted)
            release.complete(Unit)
            val next = CompletableDeferred<Unit>()
            withTimeout(2000) {
                while (!runner.request { next.complete(Unit) }) yield()
                next.await()
            }
        } finally { scope.cancel() }
    }

    @Test fun failedUploadDoesNotCancelLocalScopeAndAllowsRetry() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val runner = BackgroundSyncRunner(scope)
            val failure = CompletableDeferred<Throwable>()
            assertTrue(runner.request(onFailure = { failure.complete(it) }) { throw java.io.IOException("offline") })
            assertTrue(withTimeout(2000) { failure.await() } is java.io.IOException)
            val retry = CompletableDeferred<Unit>()
            withTimeout(2000) {
                while (!runner.request { retry.complete(Unit) }) yield()
                retry.await()
            }
        } finally { scope.cancel() }
    }
}
