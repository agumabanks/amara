package co.sanaa.agent.core.work

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DailyPostingIdentityTest {
    @Test fun transientEmptyProfileRecoversWithoutAssumingAccount()=runBlocking {
        var reads=0;var waits=0
        assertNull(DailyPostingIdentity.blocker("@soko24.co","319:37","319:37",
            { if(++reads==1)null else "@SOKO24.CO" },{ waits++ }))
        assertEquals(2,reads);assertEquals(1,waits)
    }
    @Test fun differentAccountNeverRetriedOrAccepted()=runBlocking {
        var reads=0
        assertNotNull(DailyPostingIdentity.blocker("@soko24.co","319:37","319:37",
            { reads++;"@another" },{ fail("Changed account must not be retried") }))
        assertEquals(1,reads)
    }
    @Test fun changedShopAndInvalidAccountNeverOpenTikTok()=runBlocking {
        assertNotNull(DailyPostingIdentity.blocker("@soko24.co","319:37","708:128",
            { fail("Wrong shop");null },{}))
        assertNotNull(DailyPostingIdentity.blocker("","319:37","319:37",
            { fail("Missing binding");null },{}))
    }
    @Test fun missingIdentityFailsClosedAfterTwoReads()=runBlocking {
        var reads=0
        assertTrue(DailyPostingIdentity.blocker("@soko24.co","319:37","319:37",
            { reads++;null },{})!!.contains("unreadable"))
        assertEquals(2,reads)
    }
    @Test fun cancellationIsNotAnIdentityMismatch()=runBlocking {
        try {
            DailyPostingIdentity.blocker("@soko24.co","319:37","319:37",
                { throw kotlinx.coroutines.CancellationException("owner stopped") },{})
            fail("Cancellation swallowed")
        } catch(_: kotlinx.coroutines.CancellationException) { }
    }
}
