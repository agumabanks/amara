package co.sanaa.agent.actions

import co.sanaa.agent.core.VerificationEvidence
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TikTokPinnedPublicationTest {
    @Test fun threePinnedPostsDoNotHideTheNewExactCaption() = runBlocking {
        val visited=mutableListOf<Int>();var current=-1
        val found=findTikTokPublishedPost({ current=it;visited.add(it);true },{current==3},{true})
        assertTrue(found);assertEquals(listOf(0,1,2,3),visited)
    }
    @Test fun noPinsStillStopsAtFirstExactPublishedPost() = runBlocking {
        val visited=mutableListOf<Int>()
        assertTrue(findTikTokPublishedPost({visited.add(it);true},{true},{true}))
        assertEquals(listOf(0),visited)
    }
    @Test fun unrelatedPinnedCaptionsNeverBecomePublicationProof() = runBlocking {
        val visited=mutableListOf<Int>()
        assertFalse(findTikTokPublishedPost({visited.add(it);true},{false},{true}))
        assertEquals((0 until 6).toList(),visited)
    }
    @Test fun unavailableTileNeverReusesThePreviousPostObservation() = runBlocking {
        var opens=0;var observations=0
        assertFalse(findTikTokPublishedPost({opens++;false},{observations++;true},{true}))
        assertEquals(1,opens);assertEquals(0,observations)
    }
    @Test fun ownerOrForegroundChangeAfterNavigationStopsBeforeReading() = runBlocking {
        var allowed=true
        assertFalse(findTikTokPublishedPost({allowed=false;true},{error("Must not accept a stale screen")},{allowed}))
    }
    @Test fun cancelledScanPropagatesRatherThanClaimingSuccess() = runBlocking {
        try {findTikTokPublishedPost({throw kotlinx.coroutines.CancellationException("owner stopped")},{true},{true});fail()}
        catch(_:kotlinx.coroutines.CancellationException) { }
    }
    @Test fun signedInAccountMustMatchTheConfiguredPostingAccount() {
        assertTrue(TikTokPublicationSearch.accountMatches("@shop_one","SHOP_ONE"))
        assertFalse(TikTokPublicationSearch.accountMatches("@shop_two","@shop_one"))
        assertFalse(TikTokPublicationSearch.accountMatches("",""))
        assertFalse(TikTokPublicationSearch.accountMatches("not a handle",""))
    }
    @Test fun delayedPublicationBehindPinsUsesTheActualAwaitLoop() = runBlocking {
        var round=0;var current=-1
        val result=awaitTikTokPublication(
            observe={VerificationEvidence(true,0.95,PublicationSurfaces.TIKTOK_PACKAGE,"published",1)},
            openLatest={ round++;findTikTokPublishedPost({current=it;true},{round>=2 && current==3},{true}) },
            foregroundAllowed={true},timeoutMs=2000,pollMs=1)
        assertTrue(result.verified);assertEquals(2,round);assertEquals(3,current)
    }
}
