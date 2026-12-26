package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppGroupNavigationTest {
    @Test fun failedControlLookupCanUseOneFreshSearch() = runBlocking {
        var calls = 0
        assertTrue(WhatsAppGroupNavigation.recoverSearchSurface({ ++calls == 2 },
            { "search_surface: unavailable" }, { true }, {}, { false }))
        assertEquals(2, calls)
        calls = 0
        assertFalse(WhatsAppGroupNavigation.recoverSearchSurface({ calls++; false },
            { "search_surface: unavailable" }, { true }, {}, { false }))
        assertEquals(2, calls)
    }

    @Test fun unavailableInputCanChangeRoutesOnceButCannotRepeatAnOldPeriod() = runBlocking {
        var calls = 0
        assertTrue(WhatsAppGroupNavigation.recoverSearchSurface({ ++calls == 2 },
            { "search_input: editable search field unavailable" }, { true }, {}, { false }))
        assertEquals(2, calls)
        val binding = co.sanaa.agent.core.work.sources.GroupDestinationBinding
        val key = "wa-group-period:123:" + co.sanaa.agent.core.ContentHashing.hash("g:Group")
        assertTrue(binding.currentPeriod(key,"g","Group",123L))
        assertFalse(binding.currentPeriod(key,"g","Group",124L))
        assertFalse(binding.currentPeriod(key,"g","Other",123L))
    }

    @Test fun noRepeatAfterTakeoverAmbiguityOrLateExactHeader() = runBlocking {
        var calls = 0
        var allowed = true
        assertFalse(WhatsAppGroupNavigation.recoverSearchSurface({ calls++; false },
            { "search_surface: unavailable" }, { allowed }, { allowed = false }, { false }))
        assertFalse(WhatsAppGroupNavigation.recoverSearchSurface({ calls++; false },
            { "search_result: no single exact contact result" }, { true }, {}, { false }))
        assertTrue(WhatsAppGroupNavigation.recoverSearchSurface({ calls++; false },
            { "search_surface: unavailable" }, { true }, {}, { true }))
        assertEquals(3, calls)
    }

    @Test fun exactRouteAvoidsUnnecessaryNameSearch() = runBlocking {
        var matched=false
        var searches=0
        assertTrue(WhatsAppGroupNavigation.open({matched},{true},{matched=true},{searches++;false}))
        assertEquals(0,searches)
    }
    @Test fun wrongConversationFromRouteNeverCountsAsVerified() = runBlocking {
        var searches=0
        assertFalse(WhatsAppGroupNavigation.open({false},{true},{},{searches++;true}))
        assertEquals(1,searches)
    }
    @Test fun ExpiredRouteUsesExactSearch() = runBlocking {
        var matched=false
        assertTrue(WhatsAppGroupNavigation.open({matched},{false},{},{matched=true;true}))
    }
}
