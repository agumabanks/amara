package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class AdaptiveMediaStorageTest {
    @Test fun allowanceScalesWithDeviceAndHasOneSharedCeiling() {
        val gib = AdaptiveMediaStorage.GIB
        val small = AdaptiveMediaStorage.budget(16*gib, 8*gib, 0)
        val large = AdaptiveMediaStorage.budget(128*gib, 64*gib, 0)
        assertTrue(large.storeAllowance > small.storeAllowance)
        assertEquals(large.totalAllowance, large.storeAllowance)
        assertEquals(8*gib, AdaptiveMediaStorage.budget(1024*gib, 900*gib, 0).totalAllowance)
    }
    @Test fun androidReserveAndSharedUsageLimitNewWrites() {
        val gib = AdaptiveMediaStorage.GIB
        val reserve = AdaptiveMediaStorage.budget(128*gib, 64*gib, 0).reserve
        assertEquals(0L, AdaptiveMediaStorage.budget(128*gib, reserve-1, 0).availableForWrite)
        assertEquals(12L, AdaptiveMediaStorage.budget(128*gib, reserve+12, 0).availableForWrite)
        val allowance = AdaptiveMediaStorage.budget(128*gib, 64*gib, 0).totalAllowance
        assertEquals(0L, AdaptiveMediaStorage.budget(128*gib, 64*gib, allowance+1).availableForWrite)
        assertEquals(100L, AdaptiveMediaStorage.budget(128*gib, 64*gib, allowance-100).availableForWrite)
    }
    @Test fun unknownOrTinyFilesystemNeverUsesAndroidReserve() {
        assertEquals(0L, AdaptiveMediaStorage.budget(0,0,0).availableForWrite)
        assertEquals(0L, AdaptiveMediaStorage.budget(512*AdaptiveMediaStorage.MIB,256*AdaptiveMediaStorage.MIB,0).availableForWrite)
    }
}
