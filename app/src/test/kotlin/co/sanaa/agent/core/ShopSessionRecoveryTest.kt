package co.sanaa.agent.core

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class ShopSessionRecoveryTest {
    @Test fun validSessionNeverChangesForeground() = runBlocking {
        assertEquals("shop",ShopSessionRecovery(read={"shop"},reopen={error("Must not reopen")},settle={}).ensure())
    }
    @Test fun coldPublisherRecoversWithBoundedReads() = runBlocking {
        var reads=0;var opens=0
        val recovered=ShopSessionRecovery(read={ if(++reads<3) error("Not ready") else "fresh" },reopen={opens++;true},settle={}).ensure()
        assertEquals("fresh",recovered);assertEquals(1,opens);assertEquals(3,reads)
    }
    @Test fun missingSessionStopsAfterThreePostOpenChecks() = runBlocking {
        var reads=0
        try { ShopSessionRecovery<String>(read={reads++;error("Signed out")},reopen={true},settle={}).ensure();fail() }
        catch(e:IllegalStateException) { assertTrue(e.message!!.contains("No business action attempted")) }
        assertEquals(4,reads)
    }
    @Test fun shortSignedProofMayRenewAfterNormalPostOpenChecks() = runBlocking {
        val original = TerminalShopIdentity(1, 2, "Fixture", 1120, "old")
        val renewed = original.copy(expiresAt = 1190, assertion = "new")
        var polls = 0
        val proof = ShopSessionRecovery<TerminalShopIdentity>(read = { error("Lease too short") },
            reopen = { true }, settle = {}, awaitRenewal = {
                TerminalShopIdentity.awaitSameShopProof("1:2", read = { if (++polls == 7) renewed else original },
                    settle = {}, now = { 1000L })
            }).ensure()
        assertEquals(renewed, proof)
        assertEquals(7, polls)
    }

    @Test fun renewalRejectsChangedMissingExpiredAndPersistentlyShortProof() = runBlocking {
        val short = TerminalShopIdentity(1, 2, "Fixture", 1150, "old")
        for (invalid in listOf(null, short.copy(shopId = 3), short.copy(expiresAt = 1000))) {
            assertNull(TerminalShopIdentity.awaitSameShopProof("1:2", { invalid }, { fail() }, { 1000L }))
        }
        var waits = 0
        assertNull(TerminalShopIdentity.awaitSameShopProof("1:2", { short }, { waits++ }, { 1000L }))
        assertEquals(15, waits)
    }

    @Test fun cancellationNeverReopensAnApp() = runBlocking {
        try { ShopSessionRecovery<String>(read={throw CancellationException()},reopen={error("Must not open")},settle={}).ensure();fail() }
        catch(_:CancellationException) { }
    }

    @Test fun cancellationDuringBlockingProviderReadCannotStartForegroundRecovery() = runBlocking {
        var opens=0
        val stopped = kotlinx.coroutines.Job()
        try {
            kotlinx.coroutines.withContext(stopped) {
                ShopSessionRecovery<String>(
                    read={ stopped.cancel(); error("Provider died while stopping") },
                    reopen={ opens++; false }, settle={ fail() }).ensure()
            }
            fail("Cancelled provider access returned normally")
        } catch (_: CancellationException) {}
        assertEquals(0,opens)
    }

    @Test fun rejectedLaunchNeverPollsOrAcceptsAnOldLease() = runBlocking {
        var reads=0
        try {
            ShopSessionRecovery<String>(
                read={reads++; error("Publisher unavailable")}, reopen={false},
                settle={fail()}, awaitRenewal={fail(); null}).ensure()
            fail()
        } catch(e: IllegalStateException) { assertTrue(e.message!!.contains("could not open")) }
        assertEquals(1,reads)
    }
}
