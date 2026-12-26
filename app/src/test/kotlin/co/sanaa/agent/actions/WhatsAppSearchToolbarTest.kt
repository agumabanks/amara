package co.sanaa.agent.actions

import co.sanaa.agent.actions.TikTokSoundSelection.Bounds
import co.sanaa.agent.actions.TikTokSoundSelection.Frame
import co.sanaa.agent.actions.TikTokSoundSelection.Node
import org.junit.Assert.*
import org.junit.Test

class WhatsAppSearchToolbarTest {
    private val pkg = "com.whatsapp"
    private fun node(path:String,id:String,b:Bounds,type:String="android.view.ViewGroup") =
        Node(path,path.substringBeforeLast('/',""),pkg,5,"$pkg:id/$id",type,"","",b)
    private val ask = node("0/0/1/1/0","send",Bounds(483,73,684,163),"android.widget.Button")
        .copy(clickable=true,text="Ask")
    private val frame = Frame(pkg,5,Bounds(0,0,720,1028),listOf(
        node("0","search_fragment",Bounds(0,64,720,1028)),
        node("0/0","toolbar",Bounds(27,64,693,172)),
        node("0/0/1","search_input_layout",Bounds(135,64,693,172)),
        node("0/0/1/0/0","search_input",Bounds(135,82,483,154),"android.widget.EditText").copy(editable=true),
        node("0/0/1/1","search_meta_ai_input_send_button",ask.bounds,"android.widget.FrameLayout"),
        ask,node("0/1","result_list",Bounds(0,191,720,1028),"androidx.recyclerview.widget.RecyclerView")))
    @Test fun onlyTheDedicatedAskButtonOutsideTheResultsIsSearchChrome() {
        assertTrue(WhatsAppSearchToolbar.isSearchAsk(frame))
        for (missing in frame.nodes) assertFalse(WhatsAppSearchToolbar.isSearchAsk(frame.copy(nodes=frame.nodes-missing)))
        for (bad in listOf(ask.copy(text="Send"),ask.copy(description="Send"),ask.copy(windowId=8),
            ask.copy(parent="0/1"),ask.copy(packageName="other"),ask.copy(enabled=false))) {
            assertFalse(WhatsAppSearchToolbar.isSearchAsk(frame.copy(nodes=frame.nodes-ask+bad)))
        }
    }
    @Test fun composerOrAdditionalSendNeverQualifies() {
        for (extra in listOf(ask.copy(text="Send"),ask.copy(editable=true,id="other"),
            node("0/2","entry",ask.bounds),node("0/3","recipients_scroller",ask.bounds))) {
            assertFalse(WhatsAppSearchToolbar.isSearchAsk(frame.copy(nodes=frame.nodes+extra)))
        }
    }
}
