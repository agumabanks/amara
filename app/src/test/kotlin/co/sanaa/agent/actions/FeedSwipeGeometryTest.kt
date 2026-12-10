package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class FeedSwipeGeometryTest {
    @Test fun swipeRemainsInsideThePhysicalScreenForOversizedContentRoot() {
        val p=FeedSwipeGeometry.plan(-100,-200,1600,12000,800,1280)!!
        assertEquals(400f,p.x,0f);assertEquals(896f,p.startY,0f);assertEquals(320f,p.endY,0f)
    }
    @Test fun insetWindowKeepsBothEndpointsInsideItsOwnBounds() {
        val p=FeedSwipeGeometry.plan(40,36,760,1140,800,1280)!!
        assertTrue(p.x in 40f..760f);assertTrue(p.startY in 36f..1140f)
        assertTrue(p.endY in 36f..1140f);assertTrue(p.startY>p.endY)
    }
    @Test fun InvalidOrTinyWindowCannotGenerateAFullScreenGesture() {
        assertNull(FeedSwipeGeometry.plan(0,0,800,1280,0,1280))
        assertNull(FeedSwipeGeometry.plan(0,0,10,1280,800,1280))
        assertNull(FeedSwipeGeometry.plan(0,0,800,100,800,1280))
        assertNull(FeedSwipeGeometry.plan(900,0,1000,1280,800,1280))
    }
}
