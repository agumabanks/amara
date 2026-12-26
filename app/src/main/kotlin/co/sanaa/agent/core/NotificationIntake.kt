package co.sanaa.agent.core

import android.database.sqlite.SQLiteDatabaseLockedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Both Android notification callbacks share one off-main persistence lane.
 * Retry only lock contention; identities and original event times stay unchanged. */
internal object NotificationIntake {
    private val mutex = Mutex()
    suspend fun <T> persist(block: () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            var retry = 0
            while (true) {
                try { return@withContext block() }
                catch (locked: SQLiteDatabaseLockedException) {
                    if (retry == 3) throw locked
                    delay(listOf(100L, 300L, 900L)[retry++])
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("Unreachable")
        }
    }
}
