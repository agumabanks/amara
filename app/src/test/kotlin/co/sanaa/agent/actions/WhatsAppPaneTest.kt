package co.sanaa.agent.actions

import co.sanaa.agent.actions.TikTokSoundSelection.Bounds
import co.sanaa.agent.actions.TikTokSoundSelection.Frame
import co.sanaa.agent.actions.TikTokSoundSelection.Node
import org.junit.Assert.*
import org.junit.Test

class WhatsAppPaneTest {
    private val left=Bounds(0,187,320,1108)
    private val chat=Bounds(320,107,800,1127)
    private val host=Bounds(0,32,320,1216)
    private val title=Bounds(400,41,683,73)
    private fun pane(lists:List<Bounds>,directory:List<Bounds> = listOf(left),headers:List<Bounds> = listOf(title))=
        WhatsAppConversationPane.select(lists,listOf(host),headers,directory)
    @Test fun tabletSelectsOnlyTheMessageListInEitherOrder() {
        assertEquals(chat,pane(listOf(chat,left)))
        assertEquals(chat,pane(listOf(left,chat)))
        assertEquals(chat,WhatsAppConversationPane.select(listOf(chat),emptyList(),emptyList(),emptyList()))
    }
    @Test fun partialDirectoryAndAmbiguousOrOverlappingPanesCannotSupplyThreadEvidence() {
        for(lists in listOf(listOf(left),listOf(chat),listOf(left,chat,chat),listOf(left,chat.copy(left=300))))
            assertNull(pane(lists))
        assertNull(pane(listOf(left,chat),listOf(chat)))
        assertNull(pane(listOf(left,chat),headers=listOf(title,title)))
        assertNull(pane(listOf(left,chat),headers=listOf(title.copy(left=120))))
    }
    private val box=Bounds(0,0,800,1280)
    private fun n(path:String,id:String,cls:String,text:String="",description:String="")=
        Node(path,path.substringBeforeLast('/',""),"com.whatsapp",1,"com.whatsapp:id/$id",cls,text,description,box,clickable=true)
    private fun frame(nodes:List<Node>)=Frame("com.whatsapp",1,box,nodes)
    @Test fun onlyTheExactGroupPickerMayChangeAlbumOrScroll() {
        val wanted="Video, 0:15, date 12 December 2026 23:21"
        val grid=n("g","grid","androidx.recyclerview.widget.RecyclerView")
        val spinner=n("g/s","gallery_spinner","android.widget.Spinner")
        val tile=n("g/t","media_item_view","android.widget.ImageView")
        val nodes=listOf(grid,spinner,n("g/s/t","title","","Recents"),n("a","","","Add group status"),tile,tile.copy(path="g/u"))
        fun find(rows:List<Node>,album:Boolean)=GroupStatusPicker.navigation(frame(rows),wanted,album)
        assertEquals(grid,find(nodes,false))
        assertEquals(spinner,find(nodes,true))
        assertNull(find(nodes+tile.copy(description=wanted),false))
        assertNull(find(nodes+tile.copy(editable=true),true))
        assertNull(find(nodes-grid,false))
        assertNull(find(nodes+grid,false))
    }
    @Test fun albumPopupMustContainBothRowsInOneWindow() {
        fun row(path:String,text:String,top:Int)=listOf(n(path,"","android.widget.Button"),
            n("$path/c","content","android.widget.LinearLayout"),n("$path/c/t","title","android.widget.TextView",text)
                .copy(bounds=Bounds(189,top,400,top+49)))
        val nodes=listOf(n("l","","android.widget.ListView"))+row("l/r","Recents",596)+row("l/v","Videos",848)
        assertEquals(nodes.last(),GroupStatusPicker.videos(frame(nodes)))
        assertNull(GroupStatusPicker.videos(frame(nodes+nodes.last())))
        assertNull(GroupStatusPicker.videos(frame(nodes.dropLast(1))))
        assertNull(GroupStatusPicker.videos(frame(nodes).copy(packageName="other")))
    }
}
