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
    @Test fun tabletPhotoFeedAllowsProfileReadOnlyWithAnEmptyUnfocusedOverlay() {
        val pkg=TikTokSoundSelection.PACKAGE
        fun node(id:String,desc:String,box:TikTokSoundSelection.Bounds,selected:Boolean=false)=
            TikTokSoundSelection.Node("0/$id","0",pkg,1,"$pkg:id/$id","android.widget.FrameLayout","",desc,
                box,clickable=true,selected=selected)
        val tabs=listOf("osc" to "Home","osb" to "Friends","os9" to "Create","osd" to "Inbox","ose" to "Profile")
            .mapIndexed { i,(id,name) -> node(id,name,TikTokSoundSelection.Bounds(i*160,1151,i*160+160,1216),i==0) }
        val edit=node("field","",TikTokSoundSelection.Bounds(364,456,436,522))
            .copy(id="",className="android.widget.EditText",editable=true)
        val header=node("feed","",TikTokSoundSelection.Bounds(449,32,551,109),true)
            .copy(id="android:id/text1",text="For You")
        val nodes=tabs+listOf(edit,header,header.copy(path="0/other",text="Following",selected=false),
            node("kfv","",TikTokSoundSelection.Bounds(725,33,800,108)).copy(className="android.widget.ImageView"),
            node("long_press_layout","Video",TikTokSoundSelection.Bounds(0,0,800,1216)),
            node("user_avatar","Example profile",TikTokSoundSelection.Bounds(730,631,789,690)),
            node("psc","Sound: test",TikTokSoundSelection.Bounds(716,1067,800,1132)),
            node("title","",TikTokSoundSelection.Bounds(20,904,218,933)).copy(text="Example"))
        val f=TikTokSoundSelection.Frame(pkg,1,TikTokSoundSelection.Bounds(0,0,800,1280),nodes)
        fun check(n:List<TikTokSoundSelection.Node>)=TikTokProfileFeedNavigation.canLeave(f.copy(nodes=n),fields(f))
        assertTrue(check(nodes))
        val bar=node("v2v","",TikTokSoundSelection.Bounds(0,32,800,109))
        val stale=nodes.map { n -> when(n.id) {
            "$pkg:id/osc" -> n.copy(selected=false)
            "$pkg:id/ose" -> n.copy(selected=true)
            "android:id/text1" -> n.copy(path=bar.path+"/"+n.path,parent=bar.path,
                bounds=if(n.selected)n.bounds else n.bounds.copy(left=331,right=449))
            "$pkg:id/kfv" -> n.copy(path=bar.path+"/icon",parent=bar.path)
            else -> n
        } }+bar
        val comments=node("exn","Read or add comments. 25 comments",TikTokSoundSelection.Bounds(720,796,800,882))
            .copy(className="android.widget.Button")
        val caption=node("desc","",TikTokSoundSelection.Bounds(20,1041,359,1118)).copy(text="Market tips")
        val publicFeed=stale+comments+caption
        assertTrue(check(publicFeed))
        assertFalse(check(stale))
        assertFalse(check(publicFeed-comments))
        assertFalse(check(publicFeed-edit+edit.copy(text="Owner draft")))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=publicFeed),fields(f).map { it.copy(focused=true) }))
        for(item in nodes)assertFalse(check(nodes-item))
        assertFalse(check(nodes-edit+edit.copy(text="draft")))
        assertFalse(check(nodes+edit.copy(path="0/another")))
        assertFalse(check(nodes+edit.copy(path="0/send",editable=false,text="Post")))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f,fields(f).map { it.copy(focused=true) }))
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
