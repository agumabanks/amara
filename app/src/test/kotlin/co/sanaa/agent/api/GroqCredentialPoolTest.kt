package co.sanaa.agent.api

import org.junit.Assert.*
import org.junit.Test

class GroqCredentialPoolTest {
    @Test fun exhaustionRequiresEveryDistinctKeyToHaveAnObservedRateLimit() {
        var now = 1_000L
        val pool = GroqCredentialPool { now }
        val keys = listOf("one", "two", "two")
        assertFalse(pool.rateLimitStatus(emptyList()).allRateLimited)
        pool.rateLimited("one", 120_000L)
        assertEquals(2, pool.rateLimitStatus(keys).configuredKeyCount)
        assertEquals(1, pool.rateLimitStatus(keys).rateLimitedKeyCount)
        assertFalse(pool.rateLimitStatus(keys).allRateLimited)
        pool.rateLimited("two", 300_000L)
        assertTrue(pool.rateLimitStatus(keys).allRateLimited)
        assertEquals(120_000L, pool.rateLimitStatus(keys).retryAfterMs)
        now += 120_000L
        assertFalse(pool.rateLimitStatus(keys).allRateLimited)
        assertEquals(listOf("one"), pool.ordered(keys))
    }

    @Test fun rejectedAndRemovedKeysAreNotReportedAsAllRateLimitedAndObservationDoesNotPruneWaits() {
        val pool = GroqCredentialPool { 1_000L }
        pool.rateLimited("one", 120_000L)
        pool.rateLimited("two", 300_000L)
        assertTrue(pool.rateLimitStatus(listOf("one")).allRateLimited)
        assertEquals(300_000L, pool.rateLimitStatus(listOf("two")).retryAfterMs)
        pool.unauthorized("two")
        assertFalse(pool.rateLimitStatus(listOf("one", "two")).allRateLimited)
        assertTrue(pool.rateLimitStatus(listOf("one")).allRateLimited)
        pool.succeeded("two")
        assertFalse(pool.rateLimitStatus(listOf("one", "two")).allRateLimited)
        assertFalse(pool.rateLimitStatus(listOf("new-key")).allRateLimited)
        assertTrue(pool.rateLimitStatus(listOf("one")).allRateLimited)
    }

    @Test fun shortExplicitProviderWaitIsPreservedAndUnknownWaitUsesTheConservativeDefault() {
        var now=1000L
        val pool=GroqCredentialPool {now}
        pool.rateLimited("short",8_000L)
        assertEquals(8_000L,pool.waitMillis(listOf("short")))
        now+=8_000L
        assertNull(pool.waitMillis(listOf("short")))
        pool.rateLimited("unknown",null)
        assertEquals(60_000L,pool.waitMillis(listOf("unknown")))
        pool.rateLimited("minimum",1L)
        assertEquals(1_000L,pool.waitMillis(listOf("minimum")))
    }
    @Test fun knownCooldownSurvivesRecreationWithoutPersistingCredentialMaterial() {
        var now = 1000L
        var saved = emptyMap<String, Long>()
        GroqCredentialPool(save = { saved = it }, clock = { now }).rateLimited("synthetic-credential", 120_000)
        assertEquals(1, saved.size)
        assertTrue(saved.keys.single().matches(Regex("[a-f0-9]{64}")))
        assertFalse(saved.toString().contains("synthetic-credential"))
        val restored = GroqCredentialPool(restored = saved, clock = { now })
        assertEquals(120_000L, restored.waitMillis(listOf("synthetic-credential")))
        now += 120_000
        assertNull(restored.waitMillis(listOf("synthetic-credential")))
    }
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
