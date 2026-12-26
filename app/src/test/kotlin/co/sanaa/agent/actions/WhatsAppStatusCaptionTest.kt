package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppStatusCaptionTest {
    private val sent=1000L
    private val expected="Synthetic printing offer — from UGX 60,000. Ask for details."
    private fun frame(): TikTokSoundSelection.Frame {
        fun node(id:String,text:String="")=TikTokSoundSelection.Node(id,null,"com.whatsapp",1,
            "com.whatsapp:id/$id","android.widget.TextView",text,"",TikTokSoundSelection.Bounds(10,10,600,100))
        return TikTokSoundSelection.Frame("com.whatsapp",1,TikTokSoundSelection.Bounds(0,0,720,1600),listOf(
            node("name","My status"),node("date","Just now"),node("status_container"),
            node("caption","Synthetic printing offer — from UGX 60,000... Read more")))
    }
    @Test fun collapsedMatchingFreshOwnerCaptionCanExpand() {
        assertNotNull(WhatsAppStatusCaption.candidate(frame(),expected,sent,2000))
    }
    @Test fun oldForeignPreviewOrOtherPersonsStatusNeverExpands() {
        val f=frame()
        assertNull(WhatsAppStatusCaption.candidate(f.copy(packageName="other.app"),expected,sent,2000))
        assertNull(WhatsAppStatusCaption.candidate(f,expected,sent,130000))
        assertNull(WhatsAppStatusCaption.candidate(f.copy(nodes=f.nodes.map {if(it.id.endsWith("/name")) it.copy(text="Someone else") else it}),expected,sent,2000))
        assertNull(WhatsAppStatusCaption.candidate(f.copy(nodes=f.nodes.map {if(it.id.endsWith("/caption")) it.copy(editable=true) else it}),expected,sent,2000))
        assertNull(WhatsAppStatusCaption.candidate(f.copy(nodes=f.nodes.filterNot {it.id.endsWith("/status_container")}),expected,sent,2000))
    }
    @Test fun unrelatedCompleteAmbiguousAndWrongWindowCaptionsStayUntouched() {
        val f=frame();val c=f.nodes.last()
        assertNull(WhatsAppStatusCaption.candidate(f,"A totally different publication",sent,2000))
        assertNull(WhatsAppStatusCaption.candidate(f.copy(nodes=f.nodes.dropLast(1)+c.copy(text=expected)),expected,sent,2000))
        assertNull(WhatsAppStatusCaption.candidate(f.copy(nodes=f.nodes+c.copy(path="duplicate")),expected,sent,2000))
        assertNull(WhatsAppStatusCaption.candidate(f.copy(nodes=f.nodes.dropLast(1)+c.copy(windowId=2)),expected,sent,2000))
        assertNull(WhatsAppStatusCaption.candidate(f.copy(nodes=f.nodes.dropLast(1)+c.copy(text="Short... Read more")),"Short content",sent,2000))
    }
}
