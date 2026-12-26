package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TikTokReadOnlyTransitionTest {
    @Test fun delayedProfileRequiresReadableResultAndContinuousOwnership() = runBlocking {
        var calls=0
        suspend fun read()=TikTokReadOnlyTransition.refreshed({true},{calls++},{if(calls==2)"ready" else null})
        assertEquals("ready",read())
        assertEquals(2,calls)
        var owned=true
        assertNull(TikTokReadOnlyTransition.refreshed({owned},{},{owned=false;"late"}))
        calls=0
        assertNull(TikTokReadOnlyTransition.refreshed<String>({true},{calls++},{null}))
        assertEquals(3,calls)
    }

    @Test fun acknowledgedNoOpUsesOneBoundGestureAndRequiresTheNewScreen() = runBlocking {
        var ready=false;var clicks=0;var gestures=0
        val result=TikTokReadOnlyTransition.await({true},{ready},{clicks++;true},{gestures++;ready=true;true},{})
        assertTrue(result);assertEquals(1,clicks);assertEquals(1,gestures)
    }
    @Test fun observedSemanticTransitionDoesNotRepeatTheAction() = runBlocking {
        var ready=false;var gestures=0
        assertTrue(TikTokReadOnlyTransition.await({true},{ready},{ready=true;true},{gestures++;true},{}))
        assertEquals(0,gestures)
    }
    @Test fun changedQueryOrWindowStopsBeforeAnyGesture() = runBlocking {
        var owned=true;var gestures=0
        assertFalse(TikTokReadOnlyTransition.await({owned},{false},{owned=false;true},{gestures++;true},{}))
        assertEquals(0,gestures)
    }
    @Test fun ambiguousOrUnboundControlCannotAct() = runBlocking {
        var actions=0
        assertFalse(TikTokReadOnlyTransition.await({false},{false},{actions++;true},{actions++;true},{}))
        assertEquals(0,actions)
    }
    @Test fun fragmentHandoffCanLoseItsOldControlBeforeTheDestinationArrives() = runBlocking {
        var owned=true;var polls=0;var gestures=0
        assertTrue(TikTokReadOnlyTransition.await({owned},{polls>=3},{owned=false;true},
            {gestures++;true},{polls++}))
        assertEquals(3,polls);assertEquals(0,gestures)
    }
    @Test fun lostBindingOnlyWaitsAndNeverRetriesOnAnotherScreen() = runBlocking {
        var owned=true;var polls=0;var gestures=0
        assertFalse(TikTokReadOnlyTransition.await({owned},{false},{owned=false;true},
            {gestures++;true},{polls++}))
        assertEquals(6,polls);assertEquals(0,gestures)
    }
    @Test fun neitherAcknowledgementsNorRepeatedWaitingCountAsTransition() = runBlocking {
        var clicks=0;var gestures=0;var polls=0
        assertFalse(TikTokReadOnlyTransition.await({true},{false},{clicks++;true},{gestures++;true},{polls++}))
        assertEquals(1,clicks);assertEquals(1,gestures);assertEquals(18,polls)
    }
}
