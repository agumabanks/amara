package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppHomeSearchRestorationTest {
    @Test fun explicitOwnerReadAllowsItsOwnClickButNeverOverridesOwnerPower() {
        assertTrue(WhatsAppHomeSearchRestoration.ownerMayRestore(true,true,true))
        assertTrue(WhatsAppHomeSearchRestoration.ownerMayRestore(true,false,false))
        assertFalse(WhatsAppHomeSearchRestoration.ownerMayRestore(true,true,false))
        assertFalse(WhatsAppHomeSearchRestoration.ownerMayRestore(false,false,true))
        assertFalse(WhatsAppHomeSearchRestoration.ownerMayRestore(false,true,true))
    }

    private val bounds=WhatsAppSearchControl.Bounds(0,64,720,1600)
    private fun surface()=WhatsAppHomeSearchRestoration.Surface("com.whatsapp",7,bounds,true,false,false,false)
    private fun list()=WhatsAppHomeSearchRestoration.ChatList("android:id/list","androidx.recyclerview.widget.RecyclerView",7,
        WhatsAppSearchControl.Bounds(0,190,720,1419),true,true,true,true)

    @Test fun onlyTheObservedChatsListCanRestoreSearch() {
        val chat=list()
        assertEquals(chat,WhatsAppHomeSearchRestoration.target(surface(),listOf(chat,
            chat.copy(id="com.whatsapp:id/status_list"),chat.copy(className="androidx.viewpager.widget.ViewPager"))))
        assertNull(WhatsAppHomeSearchRestoration.target(surface(),listOf(chat,chat)))
        assertNull(WhatsAppHomeSearchRestoration.target(surface(),listOf(chat.copy(chatPhoto=false))))
    }
    @Test fun conversationSelectorForeignWindowAndOwnerSurfacesAreExcluded() {
        for(s in listOf(surface().copy(packageName="other.app"),surface().copy(window=-1),
            surface().copy(newChatButton=false),surface().copy(composerVisible=true),
            surface().copy(sendVisible=true),surface().copy(selectorVisible=true)))
            assertNull(WhatsAppHomeSearchRestoration.target(s,listOf(list())))
        assertNull(WhatsAppHomeSearchRestoration.target(surface(),listOf(list().copy(window=8))))
    }
    @Test fun hiddenDisabledClippedAndTabletConversationListsAreNotScrolled() {
        for(chat in listOf(list().copy(visible=false),list().copy(enabled=false),list().copy(scrollable=false),
            list().copy(bounds=WhatsAppSearchControl.Bounds(0,190,720,1700)),
            list().copy(bounds=WhatsAppSearchControl.Bounds(0,190,300,1419)),
            list().copy(bounds=WhatsAppSearchControl.Bounds(0,190,720,250))))
            assertNull(WhatsAppHomeSearchRestoration.target(surface(),listOf(chat)))
    }
}
