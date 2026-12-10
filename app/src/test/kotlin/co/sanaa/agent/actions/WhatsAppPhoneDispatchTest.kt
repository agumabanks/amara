package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppPhoneDispatchTest {
    @Test fun invalidOrUnverifiedPhoneCannotReachTheSendControl() = runBlocking {
        assertFalse(WhatsAppPhoneDispatch.send("not a phone", { error("Invalid target opened") }, { error("Sent") }))
        assertFalse(WhatsAppPhoneDispatch.send("0700000000", { false }, { error("Unverified chat sent") }))
    }
    @Test fun verifiedNormalizedTargetIsBoundToDispatchAndFailuresPropagate() = runBlocking {
        var opened = ""
        assertTrue(WhatsAppPhoneDispatch.send("0700000000", { opened = it; true }, {
            assertEquals("256700000000", it); assertEquals(opened, it); true
        }))
        assertFalse(WhatsAppPhoneDispatch.send("0700000000", { true }, { false }))
        try {
            WhatsAppPhoneDispatch.send("0700000000", { true }, { throw IllegalStateException("uncertain dispatch") })
            fail("Dispatch exception was swallowed")
        } catch (expected: IllegalStateException) { assertEquals("uncertain dispatch", expected.message) }
    }
}
