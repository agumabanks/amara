package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppStatusProofTest {
    private val bounds=TikTokSoundSelection.Bounds(0,0,720,1544)
    private fun node(id:String,path:String,text:String="",description:String="",click:Boolean=false)=
        TikTokSoundSelection.Node(path,path.substringBeforeLast('/',"").ifEmpty { null },"com.whatsapp",1,
            "com.whatsapp:id/$id",if(click)"android.widget.Button" else "android.widget.TextView",text,description,bounds,clickable=click)
    private fun frame(vararg nodes:TikTokSoundSelection.Node)=TikTokSoundSelection.Frame("com.whatsapp",1,bounds,nodes.toList())

    @Test fun observedTabletDateOrderBindsOnlyExactClip() {
        val expected="Video, 0:15, date 12 December 2026 23:07"
        assertTrue(GroupStatusGallery.labelMatches(expected,expected))
        assertTrue(GroupStatusGallery.labelMatches(expected,"Video, 0:15, date December 12, 2026 23:07"))
        assertFalse(GroupStatusGallery.labelMatches(expected,"Video, 0:15, date December 12, 2026 23:08"))
        assertFalse(GroupStatusGallery.labelMatches(expected,"Video, 0:16, date December 12, 2026 23:07"))
        assertFalse(GroupStatusGallery.labelMatches(expected,"Video, date 12 December 2026 23:07"))
    }

    @Test fun onlyMatchingFreshViewerHasProof() {
        val f=frame(node("playback_pager","0"),node("root_view","0/1"),node("status_container","0/1/1"),
            node("name","0/1/2","My status"),node("date","0/1/3","Just now"),
            node("caption","0/1/1/1","Fresh offer"),node("views_pill","0/1/1/2"))
        fun result(a:TikTokSoundSelection.Frame,group:String?=null)=WhatsAppStatusProof.proof(a,"Fresh offer",1000,1500,group)
        assertEquals("published",result(f))
        assertEquals("audience_missing",result(f,"Market"))
        val g=f.copy(nodes=f.nodes+node("recipients_title","0/1/4","Group status (Market )"))
        assertEquals("published",result(g,"Market"))
        assertEquals("different_audience",result(g,"Other"))
        assertEquals("different_audience",result(g))
        assertEquals("wrong_time",WhatsAppStatusProof.proof(g,"Fresh offer",1000,200000,"Market"))
        assertEquals("caption_mismatch",WhatsAppStatusProof.proof(g,"Fresh",1000,1500,"Market"))
        assertEquals("editor",result(g.copy(nodes=g.nodes+node("send","0/1/5")),"Market"))
        assertEquals("upload_incomplete",result(g.copy(nodes=g.nodes+node("pending","0/1/5","Sending…")),"Market"))
        assertEquals("caption_mismatch",result(g.copy(nodes=g.nodes.map { if(it.id.endsWith("caption"))it.copy(path="0/5/1") else it }),"Market"))
    }

    @Test fun onlyViewerCanBeOpenedFromExactGroupInfo() {
        val a=node("action_view_group_status","0/3","","View group status",true)
        val f=frame(node("group_title","0/1","Market"),node("group_details_card_subtitle","0/2","Group · 9 members"),a)
        assertEquals(a,WhatsAppStatusProof.viewerAction(f,"Market"))
        assertNull(WhatsAppStatusProof.viewerAction(f,"Market 2"))
        assertNull(WhatsAppStatusProof.viewerAction(f.copy(nodes=f.nodes-a+a.copy(id="com.whatsapp:id/action_add_group_status")),"Market"))
    }

    @Test fun musicBindsDirectTrackAndEditorWithoutUsingBannerOrStar() {
        val button=node("music_item_select","0/2/1/4","","Choose",true)
        val f=frame(node("music_search_view","0/1"),node("music_browse_recycler","0/2"),
            node("music_browse_track_parent","0/2/1","","Lake by Band",true),
            node("music_title","0/2/1/1","Lake"),node("music_subtitle","0/2/1/2","Band"),
            node("music_duration","0/2/1/3","2:33"),button,node("music_star_button","0/2/1/5","","Save",true))
        val picked=WhatsAppStatusMusic.pick(f,1)!!
        assertEquals(button,picked.button)
        assertNull(WhatsAppStatusMusic.pick(f.copy(nodes=f.nodes-button),1))
        val done=node("music_editor_dialog_done","0/2","Done","",true)
        val editor=frame(node("music_editor_dialog_container","0"),node("music_artwork","0/1","","Lake by Band"),done)
        assertEquals(done,WhatsAppStatusMusic.done(editor,picked))
        assertNull(WhatsAppStatusMusic.done(editor,picked.copy(title="Other")))
        assertNull(WhatsAppStatusMusic.done(editor.copy(nodes=editor.nodes+node("send","0/3")),picked))
    }
}
