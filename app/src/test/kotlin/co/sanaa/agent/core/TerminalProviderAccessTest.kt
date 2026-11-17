package co.sanaa.agent.core

import android.os.DeadObjectException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TerminalProviderAccessTest {
    private class Lease : AutoCloseable {
        var closed = false
        override fun close() { closed = true }
    }

    @Test fun providerDeathClosesOldClientAndReadsThroughNewClientOnce() {
        val leases = mutableListOf<Lease>()
        val result = TerminalProviderAccess.withFreshClient({ Lease().also(leases::add) }) {
            if (leases.size == 1) throw DeadObjectException()
            "fresh signed assertion"
        }
        assertEquals("fresh signed assertion", result)
        assertEquals(2, leases.size)
        assertTrue(leases.all { it.closed })
    }

    @Test fun repeatedDeathIsBoundedAndLeavesNoOpenClients() {
        val leases = mutableListOf<Lease>()
        val error = runCatching {
            TerminalProviderAccess.withFreshClient({ Lease().also(leases::add) }) { throw DeadObjectException() }
        }.exceptionOrNull()
        assertTrue(error is DeadObjectException)
        assertEquals(2, leases.size)
        assertTrue(leases.all { it.closed })
    }

    @Test fun authenticationFailureDoesNotRetryOrSubstituteCachedIdentity() {
        val leases = mutableListOf<Lease>()
        val denied = SecurityException("permission revoked")
        val error = runCatching {
            TerminalProviderAccess.withFreshClient({ Lease().also(leases::add) }) { throw denied }
        }.exceptionOrNull()
        assertSame(denied, error)
        assertEquals(1, leases.size)
        assertTrue(leases.single().closed)
    }

    @Test fun missingProviderFailsWithoutRunningTheRead() {
        var reads = 0
        val error = runCatching {
            TerminalProviderAccess.withFreshClient<Lease, String>({ null }) { reads++; "stale" }
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(0, reads)
    }
}
