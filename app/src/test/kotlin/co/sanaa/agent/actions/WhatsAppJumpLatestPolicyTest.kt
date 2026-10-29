package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppJumpLatestPolicyTest {
    private val observed=WhatsAppJumpLatestPolicy.Control("com.whatsapp:id/scroll_bottom", "com.whatsapp",
        "Go to most recent message",true,true,true)
    private fun allowed(c:List<WhatsAppJumpLatestPolicy.Control> = listOf(observed), thread:Boolean=true,
        on:Boolean=true, active:Boolean=false)=WhatsAppJumpLatestPolicy.allowed(thread,on,active,c)
    @Test fun exactObservedControlOnly() {
        assertTrue(allowed())
        assertFalse(allowed(emptyList()));assertFalse(allowed(listOf(observed,observed)))
        assertFalse(allowed(listOf(observed.copy(id="other"))))
        assertFalse(allowed(listOf(observed.copy(packageName="other"))))
        assertFalse(allowed(listOf(observed.copy(description="Go to oldest message"))))
        assertFalse(allowed(listOf(observed.copy(visible=false))))
        assertFalse(allowed(listOf(observed.copy(enabled=false))))
        assertFalse(allowed(listOf(observed.copy(clickable=false))))
    }
    @Test fun ownerOrThreadChangeHoldsNavigation() {
        assertFalse(allowed(thread=false));assertFalse(allowed(on=false));assertFalse(allowed(active=true))
    }
}
