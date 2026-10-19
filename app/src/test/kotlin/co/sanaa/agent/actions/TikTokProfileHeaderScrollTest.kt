package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class TikTokProfileHeaderScrollTest {
    @Test fun onlySelectedOwnProfileWithHeaderAboveViewportCanRecover() {
        assertTrue(TikTokProfileHeaderScroll.permitted(true,true,false,true,true,false))
        assertFalse(TikTokProfileHeaderScroll.permitted(false,true,false,true,true,false))
        assertFalse(TikTokProfileHeaderScroll.permitted(true,false,false,true,true,false))
    }
    @Test fun visibleOrLowerHeaderDoesNotCauseScrolling() {
        assertFalse(TikTokProfileHeaderScroll.permitted(true,true,true,true,true,false))
        assertFalse(TikTokProfileHeaderScroll.permitted(true,true,false,false,true,false))
    }
    @Test fun ViewerOrUnknownControlsDoNotAuthorizeProfileRecovery() {
        assertFalse(TikTokProfileHeaderScroll.permitted(true,true,false,true,false,false))
    }
    @Test fun EditableOrProtectedSurfaceCannotBeScrolledByRecovery() {
        assertFalse(TikTokProfileHeaderScroll.permitted(true,true,false,true,true,true))
    }
    @Test fun customProfileGestureStaysInsideObservedPanelAndAboveNavigation() {
        val window=TikTokProfileHeaderScroll.Bounds(0,0,720,1600)
        val panel=TikTokProfileHeaderScroll.Bounds(0,181,720,1600)
        val swipe=TikTokProfileHeaderScroll.gesture(panel,window,1490)!!
        assertEquals(360f,swipe.x,0.1f)
        assertTrue(swipe.startY>panel.top);assertTrue(swipe.endY>swipe.startY)
        assertTrue(swipe.endY<1490)
    }
    @Test fun UnboundedOrTinyPanelCannotProduceAProfileGesture() {
        val window=TikTokProfileHeaderScroll.Bounds(0,0,720,1600)
        assertNull(TikTokProfileHeaderScroll.gesture(TikTokProfileHeaderScroll.Bounds(-1,181,720,1600),window,1490))
        assertNull(TikTokProfileHeaderScroll.gesture(TikTokProfileHeaderScroll.Bounds(0,181,721,1600),window,1490))
        assertNull(TikTokProfileHeaderScroll.gesture(TikTokProfileHeaderScroll.Bounds(0,181,720,400),window,1490))
        assertNull(TikTokProfileHeaderScroll.gesture(TikTokProfileHeaderScroll.Bounds(0,181,720,1600),window,0))
    }
}
