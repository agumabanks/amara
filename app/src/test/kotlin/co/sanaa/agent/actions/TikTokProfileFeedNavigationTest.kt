package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class TikTokProfileFeedNavigationTest {
    private fun captured():TikTokSoundSelection.Frame {
        val doc=javaClass.getResourceAsStream("/tiktok/46.9.3/anonymous-empty-feed-field.xml")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val rows=doc.getElementsByTagName("node")
        val nodes=(0 until rows.length).map { index ->
            val e=rows.item(index) as Element
            val b=Regex("-?\\d+").findAll(e.getAttribute("bounds")).map { it.value.toInt() }.toList()
            TikTokSoundSelection.Node("$index",null,e.getAttribute("package"),1,e.getAttribute("resource-id"),"",
                e.getAttribute("text"),e.getAttribute("content-desc"),TikTokSoundSelection.Bounds(b[0],b[1],b[2],b[3]),
                clickable=e.getAttribute("clickable")=="true",editable=e.getAttribute("editable")=="true")
        }
        return TikTokSoundSelection.Frame(TikTokSoundSelection.PACKAGE,1,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    private fun fields(frame:TikTokSoundSelection.Frame)=frame.nodes.filter { it.editable }.map {
        TikTokProfileFeedNavigation.Field(it.id,it.text,it.description,false,it.packageName,it.windowId,it.bounds)
    }
    @Test fun capturedOrdinaryFeedCanNavigateOnlyWithFreshUnfocusedEmptyField() {
        val f=captured();assertTrue(TikTokProfileFeedNavigation.canLeave(f,fields(f)))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f,fields(f).map { it.copy(focused=true) }))
    }
    @Test fun textDraftNamedInputAndForeignWindowStayHeld() {
        val f=captured();val field=fields(f).single()
        for(v in listOf(field.copy(text="unfinished"),field.copy(id="caption"),field.copy(description="Add comment"),
            field.copy(packageName="other.app"),field.copy(windowId=2),field.copy(bounds=TikTokSoundSelection.Bounds(0,-5,10,20))))
            assertFalse(TikTokProfileFeedNavigation.canLeave(f,listOf(v)))
    }
    @Test fun composerControlsAndAdditionalInputsCannotMasqueradeAsFeed() {
        val f=captured();val field=f.nodes.first { it.editable }
        for(label in listOf("Post","Next","Your Story","Save draft","Discard"))
            assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes+field.copy(path="new",editable=false,text=label)),fields(f)))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes+field.copy(path="second")),fields(f)))
    }
    @Test fun incompleteHiddenOrForeignFeedNeverPermitsNavigation() {
        val f=captured()
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(packageName="other.app"),fields(f)))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.filterNot { it.id.endsWith("/oms") }),fields(f)))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.map { if(it.description=="Profile") it.copy(visible=false) else it }),fields(f)))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.filterNot { it.description.startsWith("Sound: ") }),fields(f)))
    }
}
