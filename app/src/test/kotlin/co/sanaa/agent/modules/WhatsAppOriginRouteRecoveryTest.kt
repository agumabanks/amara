package co.sanaa.agent.modules

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppOriginRouteRecoveryTest {
    @Test fun workingRouteDoesNotRebindOrWait()=runBlocking {
        assertTrue(WhatsAppOriginRouteRecovery.open("wa-origin:one",{ true },{ true },{ fail("rebind") },{ fail("wait") }))
    }
    @Test fun disconnectedListenerRebindsOnceAndUsesOnlyOriginalIdentity()=runBlocking {
        var bound=false;var rebinds=0;var waits=0;val identities=mutableListOf<String>()
        assertTrue(WhatsAppOriginRouteRecovery.open("wa-origin:one",{ identities+=it;bound },{ bound },
            { rebinds++ },{ waits++;if(waits==3)bound=true }))
        assertEquals(1,rebinds);assertEquals(3,waits);assertEquals(listOf("wa-origin:one","wa-origin:one"),identities)
    }
    @Test fun canceledTokenRefreshesWithoutRebindingHealthyListener()=runBlocking {
        var attempts=0
        assertTrue(WhatsAppOriginRouteRecovery.open("wa-origin:one",{ ++attempts==2 },{ true },{ fail("rebind") },{}))
        assertEquals(2,attempts)
    }
    @Test fun missingRouteIsBoundedNeverGuessesAndDoesNotRetryForever()=runBlocking {
        var attempts=0;var waits=0
        assertFalse(WhatsAppOriginRouteRecovery.open("wa-origin:one",{ assertEquals("wa-origin:one",it);attempts++;false },{ true },{ fail("rebind") },{ waits++ }))
        assertEquals(21,attempts);assertEquals(20,waits)
        assertFalse(WhatsAppOriginRouteRecovery.recoverableFailure(WhatsAppOriginRouteRecovery.UNAVAILABLE))
        assertTrue(WhatsAppOriginRouteRecovery.recoverableFailure("WhatsApp screen is still loading"))
    }
    @Test fun fallbackCannotEraseExpiredOriginReason() {
        val reason=WhatsAppOriginRouteRecovery.failureReason(WhatsAppOriginRouteRecovery.UNAVAILABLE, "")
        assertEquals(WhatsAppOriginRouteRecovery.UNAVAILABLE,reason)
        assertFalse(WhatsAppOriginRouteRecovery.recoverableFailure(reason))
        assertEquals("Exact phone not verified",WhatsAppOriginRouteRecovery.failureReason("route failed","Exact phone not verified"))
        assertEquals("Exact origin evidence unavailable",WhatsAppOriginRouteRecovery.failureReason("", " "))
    }
    @Test fun cancellationIsNeverSwallowed()=runBlocking {
        try {
            WhatsAppOriginRouteRecovery.open("wa-origin:one",{ false },{ false },{}, { throw kotlinx.coroutines.CancellationException("owner takeover") })
            fail("cancel swallowed")
        } catch(_: kotlinx.coroutines.CancellationException) { }
    }
}
