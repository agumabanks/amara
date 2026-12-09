package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppContactPickerReadinessTest {
    private val loading=WhatsAppContactPickerReadiness.Surface("com.whatsapp",7,true,false,true,true)
    @Test fun searchIsUsableBeforeTheContactRowsArriveAndLegacySelectorsStillWork() {
        assertTrue(WhatsAppContactPickerReadiness.ready(loading))
        assertTrue(WhatsAppContactPickerReadiness.ready(loading.copy(newGroupRow=true,selectorLayout=false,selectorTitle=false)))
    }
    @Test fun conversationMediaAndUnboundHeadersCannotBecomeContactSelectors() {
        for(surface in listOf(loading.copy(composerVisible=true),loading.copy(sendVisible=true),
            loading.copy(selectorLayout=false),loading.copy(selectorTitle=false),loading.copy(searchReady=false),
            loading.copy(packageName="other.app"),loading.copy(window=-1)))
            assertFalse(surface.toString(),WhatsAppContactPickerReadiness.ready(surface))
    }
}
