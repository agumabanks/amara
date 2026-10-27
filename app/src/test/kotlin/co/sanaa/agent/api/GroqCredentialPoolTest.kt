package co.sanaa.agent.api

import org.junit.Assert.*
import org.junit.Test

class GroqCredentialPoolTest {
    @Test fun rotatesReadyKeysAndSkipsOnlyTheLimitedCredential() {
        var now = 1_000L
        val pool = GroqCredentialPool { now }
        val keys = listOf("one", "two", "three")
        assertEquals(keys, pool.ordered(keys))
        pool.rateLimited("one", 120_000L)
        assertEquals(listOf("two", "three"), pool.ordered(keys))
        assertNull(pool.waitMillis(keys))
        now += 120_000L
        assertTrue("one" in pool.ordered(keys))
    }

    @Test fun allCoolingReturnsEarliestWaitAndDoesNotLoseLongerHold() {
        var now = 1_000L
        val pool = GroqCredentialPool { now }
        val keys = listOf("one", "two")
        pool.rateLimited("one", 120_000L)
        pool.rateLimited("two", 300_000L)
        assertTrue(pool.ordered(keys).isEmpty())
        assertEquals(120_000L, pool.waitMillis(keys))
        now += 120_000L
        assertEquals(listOf("one"), pool.ordered(keys))
        assertNull(pool.waitMillis(keys))
    }

    @Test fun rejectedKeyStaysExcludedUntilItIsRemovedFromConfiguration() {
        val pool = GroqCredentialPool { 1_000L }
        pool.unauthorized("bad")
        assertEquals(listOf("good"), pool.ordered(listOf("bad", "good")))
        assertTrue(pool.ordered(listOf("bad")).isEmpty())
        assertNull(pool.waitMillis(listOf("bad")))
        pool.ordered(listOf("good"))
        assertEquals(listOf("bad"), pool.ordered(listOf("bad")))
    }
}
