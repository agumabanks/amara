package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TikTokSearchReturnRecoveryTest {
    @Test fun stuckPublicSearchCanDismissKeyboardThenObservePublicNavigation() = runBlocking {
        var backs=0; var clicks=0; var gestures=0
        assertTrue(TikTokSearchReturnRecovery.await({true},{backs==2},
            {clicks++;true},{gestures++;true},{backs++;true},{}))
        assertEquals(1,clicks);assertEquals(1,gestures);assertEquals(2,backs)
    }
    @Test fun semanticNavigationNeedsNoGestureOrSystemBack() = runBlocking {
        var ready=false; var retries=0
        assertTrue(TikTokSearchReturnRecovery.await({true},{ready},{ready=true;true},
            {retries++;true},{retries++;true},{}))
        assertEquals(0,retries)
    }
    @Test fun oneObservedBackTransitionStopsBeforeTheSecond() = runBlocking {
        var backs=0
        assertTrue(TikTokSearchReturnRecovery.await({true},{backs==1},{true},{true},{backs++;true},{}))
        assertEquals(1,backs)
    }
    @Test fun lostOwnerChangedQueryOrWindowCannotAuthorizeSystemBack() = runBlocking {
        var owned=true;var backs=0
        assertFalse(TikTokSearchReturnRecovery.await({owned},{false},{true},
            {owned=false;true},{backs++;true},{}))
        assertEquals(0,backs)
    }
    @Test fun ownerTakeoverAfterKeyboardDismissalPreventsSecondBack() = runBlocking {
        var owned=true;var backs=0
        assertFalse(TikTokSearchReturnRecovery.await({owned},{false},{true},{true},
            {backs++;owned=false;true},{}))
        assertEquals(1,backs)
    }
    @Test fun unchangedSearchStaysHeldAfterTwoAcknowledgedBacks() = runBlocking {
        var backs=0
        assertFalse(TikTokSearchReturnRecovery.await({true},{false},{true},{true},{backs++;true},{}))
        assertEquals(2,backs)
    }
    @Test fun unboundEditorOrProtectedSurfaceCannotPerformAnyAction() = runBlocking {
        var actions=0
        assertFalse(TikTokSearchReturnRecovery.await({false},{false},{actions++;true},
            {actions++;true},{actions++;true},{}))
        assertEquals(0,actions)
    }
    @Test fun rejectedSystemBackIsNotRetried() = runBlocking {
        var backs=0
        assertFalse(TikTokSearchReturnRecovery.await({true},{false},{true},{true},{backs++;false},{}))
        assertEquals(1,backs)
    }
}
