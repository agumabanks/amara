package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppSearchTransitionTest {
    @Test fun hiddenGlobalSearchUsesPickerOnce() = runBlocking {
        var fallbackCalls=0
        assertTrue(WhatsAppSearchTransition.withFallback({ false }, { true }, { fallbackCalls++;true }))
        assertEquals(1,fallbackCalls)
    }
    @Test fun readyGlobalSearchDoesNotOpenAnotherSurface() = runBlocking {
        assertTrue(WhatsAppSearchTransition.withFallback({ true }, { true }, { error("Unexpected picker") }))
    }
    @Test fun lostWhatsAppForegroundCannotInvokePickerFallback() = runBlocking {
        assertFalse(WhatsAppSearchTransition.withFallback({ false }, { false }, { error("Unexpected picker") }))
    }

    @Test fun delayedControlAndEditor() = runBlocking {
        var ticks = 0
        var clicks = 0
        val opened = WhatsAppSearchTransition.open(
            ready = { ticks >= 6 }, foreground = { true },
            click = { clicks++; ticks >= 3 }, settle = { ticks++ })
        assertTrue(opened)
        assertEquals(4, clicks)
    }
    @Test fun clickWithoutEditorIsNotSuccess() = runBlocking {
        var clicks = 0
        assertFalse(WhatsAppSearchTransition.open({ false }, { true }, { clicks++; true }, {}))
        assertEquals(1, clicks)
    }
    @Test fun foregroundLossStopsRecovery() = runBlocking {
        var ticks = 0
        assertFalse(WhatsAppSearchTransition.open({ ticks > 0 }, { ticks == 0 }, { true }, { ticks++ }))
        assertEquals(1, ticks)
    }
    @Test fun existingEditorDoesNotClick() = runBlocking {
        assertTrue(WhatsAppSearchTransition.open({ true }, { true }, { error("unexpected click") }, {}))
    }
}
