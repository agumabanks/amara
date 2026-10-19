package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class ForegroundWindowPolicyTest {
    private fun window(id:Int,kind:ForegroundWindowPolicy.Kind,focused:Boolean=false,active:Boolean=false)=
        ForegroundWindowPolicy.Window(id,kind,focused,active)
    @Test fun inactiveOppoStatusBarAndBadgeCannotReplaceFocusedApp() {
        val app=window(11912,ForegroundWindowPolicy.Kind.APPLICATION,true,true)
        val bar=window(11409,ForegroundWindowPolicy.Kind.SYSTEM)
        val badge=window(11873,ForegroundWindowPolicy.Kind.SYSTEM)
        assertEquals(app.id,ForegroundWindowPolicy.select(bar.id,listOf(bar,badge,app)))
        assertEquals(app.id,ForegroundWindowPolicy.select(badge.id,listOf(bar,badge,app)))
    }
    @Test fun keyboardAndAccessibilityOverlayUseFocusedApplication() {
        val app=window(3,ForegroundWindowPolicy.Kind.APPLICATION,true,true)
        for(kind in listOf(ForegroundWindowPolicy.Kind.INPUT_METHOD,ForegroundWindowPolicy.Kind.OVERLAY)) {
            val overlay=window(4,kind,true,true)
            assertEquals(app.id,ForegroundWindowPolicy.select(4,listOf(overlay,app)))
        }
    }
    @Test fun realSystemDialogIsAuthoritativeEvenWithCachedAppRoot() {
        val app=window(3,ForegroundWindowPolicy.Kind.APPLICATION,true,false)
        val dialog=window(4,ForegroundWindowPolicy.Kind.SYSTEM,true,true)
        assertEquals(dialog.id,ForegroundWindowPolicy.select(app.id,listOf(app,dialog)))
        assertEquals(dialog.id,ForegroundWindowPolicy.select(dialog.id,listOf(app,dialog)))
    }
    @Test fun ambiguousFocusedApplicationsOrSystemDialogsAreNotGuessed() {
        assertNull(ForegroundWindowPolicy.select(9,listOf(window(1,ForegroundWindowPolicy.Kind.APPLICATION,true),window(2,ForegroundWindowPolicy.Kind.APPLICATION,true))))
        assertNull(ForegroundWindowPolicy.select(9,listOf(window(1,ForegroundWindowPolicy.Kind.SYSTEM,true),window(2,ForegroundWindowPolicy.Kind.SYSTEM,true))))
    }
    @Test fun absentCachedRootUsesObservedAppAndEmptyInventoryKeepsRawRoot() {
        assertEquals(3,ForegroundWindowPolicy.select(99,listOf(window(3,ForegroundWindowPolicy.Kind.APPLICATION,true,true))))
        assertEquals(99,ForegroundWindowPolicy.select(99,emptyList()))
        assertNull(ForegroundWindowPolicy.select(null,emptyList()))
    }
}
