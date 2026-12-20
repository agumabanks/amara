package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppSearchControlTest {
    @Test fun tabletRequiresPrimaryNewChatAndBothChatsAnchors() {
        assertTrue(WhatsAppSearchControl.chatsHome(1,0,false,false))
        assertTrue(WhatsAppSearchControl.chatsHome(0,1,true,true))
        assertFalse(WhatsAppSearchControl.chatsHome(0,1,false,true))
        assertFalse(WhatsAppSearchControl.chatsHome(0,1,true,false))
        assertFalse(WhatsAppSearchControl.chatsHome(0,0,true,true))
        assertFalse(WhatsAppSearchControl.chatsHome(1,1,true,true))
        assertFalse(WhatsAppSearchControl.chatsHome(0,2,true,true))
    }

    private val viewport=WhatsAppSearchControl.Bounds(0,64,720,1544)
    private val search=WhatsAppSearchControl.Control("com.whatsapp:id/menuitem_search","Search","com.whatsapp",7,
        WhatsAppSearchControl.Bounds(521,73,629,181),true,true,true)
    @Test fun onlyTheExactToolbarSearchAndLowerRightNewChatCanRecover() {
        assertNotNull(WhatsAppSearchControl.target("com.whatsapp",7,viewport,false,WhatsAppSearchControl.Role.SEARCH,listOf(search)))
        val fab=search.copy(id="com.whatsapp:id/fab",label="New chat",bounds=WhatsAppSearchControl.Bounds(558,1257,684,1383))
        assertNotNull(WhatsAppSearchControl.target("com.whatsapp",7,viewport,false,WhatsAppSearchControl.Role.NEW_CHAT,listOf(fab)))
        for(bad in listOf(search.copy(label="Send"),search.copy(window=8),search.copy(visible=false),search.copy(enabled=false),
            search.copy(bounds=WhatsAppSearchControl.Bounds(521,900,629,1000))))
            assertNull(WhatsAppSearchControl.target("com.whatsapp",7,viewport,false,WhatsAppSearchControl.Role.SEARCH,listOf(bad)))
        assertNull(WhatsAppSearchControl.target("com.whatsapp",7,viewport,true,WhatsAppSearchControl.Role.SEARCH,listOf(search)))
        assertNull(WhatsAppSearchControl.target("com.whatsapp",7,viewport,false,WhatsAppSearchControl.Role.SEARCH,listOf(search,search)))
    }
    @Test fun acknowledgedClickWithoutTransitionUsesOneReadNavigationRecovery()=runBlocking {
        var ticks=0;var recovered=0;var ready=false
        assertTrue(WhatsAppSearchTransition.open({ready},{true},{true},{ticks++},recover={recovered++;ready=true;true}))
        assertEquals(1,recovered);assertTrue(ticks>=4)
    }
    @Test fun foreignForegroundNeverInvokesRecovery()=runBlocking {
        var ticks=0;var recovered=0
        assertFalse(WhatsAppSearchTransition.open({false},{ticks<3},{true},{ticks++},recover={recovered++;true}))
        assertEquals(0,recovered)
    }
}
