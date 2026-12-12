package co.sanaa.agent.actions

import co.sanaa.agent.actions.TikTokSoundSelection.Bounds
import co.sanaa.agent.actions.TikTokSoundSelection.Frame
import co.sanaa.agent.actions.TikTokSoundSelection.Node
import org.junit.Assert.*
import org.junit.Test

class WhatsAppReceiptNavigationTest {
    private val box = Bounds(0,0,720,1544)
    private fun node(path:String,id:String,b:Bounds,t:String="",desc:String="") =
        Node(path,path.substringBeforeLast('/',""),"com.whatsapp",1,
            if(id=="list") "android:id/list" else "com.whatsapp:id/$id",
            if (id=="wds_toolbar_nav_button") "android.widget.ImageButton" else "android.view.View",
            t,desc,b,clickable=true,editable=id=="search_view_edit_text")
    private val query = "Three unique words"
    private val toolbar = listOf(
        node("t","search_view_toolbar",Bounds(36,64,684,172)),
        node("t/b","wds_toolbar_nav_button",Bounds(36,64,144,172),desc="Back"),
        node("t/e","search_view_edit_text",Bounds(144,93,468,142),query),
        node("t/u","action_search_up",Bounds(468,64,576,172),desc="Earlier"),
        node("t/d","action_search_down",Bounds(576,64,684,172),desc="Later"))
    private fun back(n:List<Node>)=WhatsAppReceiptNavigation.back(Frame("com.whatsapp",1,box,n),1,query)
    @Test fun onlyOurExactHistorySearchCanExit() {
        assertEquals(toolbar[1],back(toolbar))
        for (n in toolbar) {
            assertNull(back(toolbar-n))
            assertNull(back(toolbar-n+n.copy(windowId=2)))
            assertNull(back(toolbar+n))
        }
        assertNull(back(toolbar-toolbar[2]+toolbar[2].copy(text="another search")))
        assertNull(back(toolbar-toolbar[1]+toolbar[1].copy(description="Send")))
        assertNull(back(toolbar+node("s","entry",box)))
    }
    private val clipped = listOf(
        node("h","conversation_contact_name",Bounds(225,80,467,132),"Market"),
        node("l","list",Bounds(0,190,720,1475)),
        node("l/p","conversation_row_image",Bounds(0,255,720,1475)),
        node("l/p/r","main_layout",Bounds(159,266,709,1475)),
        node("l/p/r/i","image",Bounds(159,266,709,784)),
        node("l/p/r/c","caption",Bounds(186,802,675,1475),"Complete caption"))
    private fun reveal(n:List<Node>)=WhatsAppReceiptNavigation.clippedList(Frame("com.whatsapp",1,box,n),"Market","Complete caption")
    @Test fun onlyAnExactBottomClippedImageAndCaptionCanMove() {
        assertEquals(clipped[1],reveal(clipped))
        for(n in clipped) {
            assertNull(reveal(clipped-n))
            assertNull(reveal(clipped-n+n.copy(windowId=2)))
        }
        assertNull(reveal(clipped+clipped.last()))
        assertNull(reveal(clipped.dropLast(1)+clipped.last().copy(text="Complete…")))
        assertNull(reveal(clipped.drop(1)+clipped[0].copy(text="Market two")))
        assertNull(reveal(clipped.dropLast(1)+clipped.last().copy(bounds=Bounds(186,802,675,1300))))
        assertNull(reveal(clipped+node("l/p/r/s","status",Bounds(632,1416,675,1439),desc="Pending")))
        assertNull(reveal(clipped+toolbar))
    }
}
