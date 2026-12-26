package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory
class TikTokPublicVideoReturnTest {
    private val packageName = TikTokSoundSelection.PACKAGE
    private fun captured(resource: String = "tps-search-video.xml"): TikTokSoundSelection.Frame {
        val doc = javaClass.getResourceAsStream("/tiktok/$resource")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val nodes = mutableListOf<TikTokSoundSelection.Node>()
        fun visit(e: Element, path: String, parent: String?) {
            val b = Regex("-?\\d+").findAll(e.getAttribute("bounds")).map { it.value.toInt() }.toList()
            nodes += TikTokSoundSelection.Node(path, parent, e.getAttribute("package"), 1,
                e.getAttribute("resource-id"), e.getAttribute("class"), e.getAttribute("text"),
                e.getAttribute("content-desc"), TikTokSoundSelection.Bounds(b[0], b[1], b[2], b[3]),
                enabled = e.getAttribute("enabled") == "true", clickable = e.getAttribute("clickable") == "true",
                editable = e.getAttribute("class").endsWith("EditText"))
            val children = (0 until e.childNodes.length).map { e.childNodes.item(it) }.filterIsInstance<Element>()
            children.forEachIndexed { i, child -> visit(child, "$path/$i", path) }
        }
        visit(doc.getElementsByTagName("node").item(0) as Element, "0", null)
        return TikTokSoundSelection.Frame(packageName, 1, nodes.first().bounds, nodes)
    }


 @Test fun capturedViewerUsesOnlyItsExactHeaderBack() {
  assertEquals("$packageName:id/bs4",TikTokPublicVideoReturn.back(captured(),true)!!.id)
  assertNull(TikTokPublicVideoReturn.back(captured(),false))
 }
 @Test fun typedCommentExtraEditorAndPublicationWarningAreProtected() {
  val frame=captured()
  assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes.map { if(it.editable) it.copy(text="Unsent reply") else it }),true))
  val editor=frame.nodes.single { it.editable }
  assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes+editor.copy(path="extra",id="caption",text="")),true))
  assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes.map { if(it.id.endsWith("tv_search_sug_word")) it.copy(text="Your account has been suspended") else it }),true))
 }
 @Test fun wrongBackOrMissingVideoCannotAuthorizeLeavingAnEditor() {
  val frame=captured()
  assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes.filterNot { it.id.endsWith("long_press_layout") }),true))
  assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes.map { if(it.id.endsWith("bs4")) it.copy(description="Discard") else it }),true))
 }
 @Test fun currentTpsViewerRequiresItsMatchingEditorAndBackVariant() {
  val old=captured()
  val current=old.copy(nodes=old.nodes.map { when {
   it.id.endsWith("/ejs")->it.copy(id="$packageName:id/eko")
   it.id.endsWith("/bs4")->it.copy(id="$packageName:id/bsd")
   else->it } })
  assertEquals("$packageName:id/bsd",TikTokPublicVideoReturn.back(current,true)!!.id)
  assertNull(TikTokPublicVideoReturn.back(current,false))
  assertNull(TikTokPublicVideoReturn.back(current.copy(nodes=current.nodes.map {
   if(it.id.endsWith("/bsd"))it.copy(id="$packageName:id/bs4") else it }),true))
  assertNull(TikTokPublicVideoReturn.back(current.copy(nodes=current.nodes.map {
   if(it.editable)it.copy(text="Unsent owner comment") else it }),true))
 }

 @Test fun currentOppoTextViewerCanLeaveOnlyItsEmptyObservedFooter() {
  val doc=javaClass.getResourceAsStream("/tiktok/20261019/oppo-text-viewer.flat.xml")!!.use {
   DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
  val rows=doc.getElementsByTagName("node")
  val nodes=(0 until rows.length).map { i ->
   val e=rows.item(i) as Element;val b=e.getAttribute("bounds").split(',').map(String::toInt)
   TikTokSoundSelection.Node(e.getAttribute("path"),e.getAttribute("parent"),packageName,1,
    e.getAttribute("id"),e.getAttribute("class"),e.getAttribute("text"),e.getAttribute("description"),
    TikTokSoundSelection.Bounds(b[0],b[1],b[2],b[3]),clickable=e.getAttribute("clickable")=="true",
    editable=e.getAttribute("editable")=="true") }
  val frame=TikTokSoundSelection.Frame(packageName,1,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
  assertEquals("$packageName:id/bsj",TikTokPublicVideoReturn.back(frame,true)!!.id)
  assertNull(TikTokPublicVideoReturn.back(frame,false))
  assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=nodes.map {
   if(it.editable)it.copy(text="An unsent reply") else it }),true))
  assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=nodes.filterNot { it.id.endsWith("/k3j") }),true))
 }


    @Test fun oppo4804VideoFooterIsDistinctFromACommentSheetOrDraft() {
        val screen = TikTokSoundSelection.Bounds(0,0,720,1544)
        fun node(path:String,id:String,bounds:TikTokSoundSelection.Bounds = screen, label:String = "",
            description:String = "", type:String = "android.view.ViewGroup", click:Boolean = false) =
            TikTokSoundSelection.Node(path, path.substringBeforeLast('/', "").ifEmpty { null },
                packageName, 1, "$packageName:id/$id", type, label, description, bounds,
                clickable = click, editable = type == "android.widget.EditText")
        val nodes = listOf(
            node("0","v5x"),
            node("0/0","long_press_layout",TikTokSoundSelection.Bounds(0,0,720,1490),description="Video"),
            node("0/1","j87",TikTokSoundSelection.Bounds(0,64,720,181)),
            node("0/1/0","c09",TikTokSoundSelection.Bounds(13,64,130,181),description="Back",type="android.widget.ImageView",click=true),
            node("0/1/1","ocp",TikTokSoundSelection.Bounds(130,82,684,163)),
            node("0/1/1/0","ocr",TikTokSoundSelection.Bounds(130,82,519,163)),
            node("0/1/1/0/0","tv_search_sug_word",TikTokSoundSelection.Bounds(207,101,492,144),"Example"),
            node("0/1/1/1","tv_bar_search",TikTokSoundSelection.Bounds(520,82,684,163),"Search",click=true),
            node("0/2","erh",TikTokSoundSelection.Bounds(0,1490,720,1544)),
            node("0/2/0","erj",TikTokSoundSelection.Bounds(54,1501,412,1544),"Add comment...",type="android.widget.EditText",click=true)
        )
        val frame = TikTokSoundSelection.Frame(packageName,1,screen,nodes)
        assertEquals(nodes[3],TikTokPublicVideoReturn.back(frame,true))
        assertNull(TikTokPublicVideoReturn.back(frame,false))
        assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=nodes+node("0/3","eu5")),true))
        assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=nodes.map { if(it.editable) it.copy(text="Draft") else it }),true))
        assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=nodes.map { if(it==nodes[3]) it.copy(description="Close") else it }),true))
        assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=nodes.drop(1)),true))
    }

    private fun tabletSearchViewer():TikTokSoundSelection.Frame {
        fun node(path:String,id:String,l:Int,t:Int,r:Int,b:Int,text:String="",description:String="",
                 type:String="android.view.ViewGroup",click:Boolean=false)=
            TikTokSoundSelection.Node(path,path.substringBeforeLast('/',"").ifEmpty { null },
                packageName,1,"$packageName:id/$id",type,text,description,TikTokSoundSelection.Bounds(l,t,r,b),
                clickable=click,editable=type=="android.widget.EditText")
        return TikTokSoundSelection.Frame(packageName,1,TikTokSoundSelection.Bounds(0,0,800,1280),listOf(
            node("0","long_press_layout",0,0,800,1216,description="Video",click=true),
            node("1","j8x",0,32,800,101),
            node("1/0","c27",5,32,74,101,description="",type="android.widget.ImageView",click=true),
            node("1/1","ocz",74,43,779,91),
            node("1/1/0","od1",74,43,684,91,click=true),
            node("1/1/0/1","tv_search_sug_word",119,54,299,79,"Example"),
            node("1/1/2","tv_bar_search",685,43,779,91,"Search",click=true),
            node("2","es6",0,1151,800,1216),
            node("2/2","es8",32,1157,618,1198,"Add comment...",type="android.widget.EditText"),
            node("3","exn",720,774,800,860,description="Read or add comments. Add 1st comments",type="android.widget.Button",click=true)
        ))
    }

    @Test fun tabletSearchVideoRequiresEmptyUnfocusedHintAndMatchingBack() {
        val frame=tabletSearchViewer()
        assertEquals("$packageName:id/c27",TikTokPublicVideoReturn.back(frame,true)!!.id)
        assertNull(TikTokPublicVideoReturn.back(frame,false))
        val editor=frame.nodes.single { it.editable }
        for(changed in listOf(editor.copy(text="My unsent reply"),editor.copy(clickable=true),editor.copy(text=""))) {
            assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes-editor+changed),true))
        }
        assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes+editor.copy(path="4",enabled=false)),true))
    }

    @Test fun tabletFooterDoesNotAuthorizeLeavingAnotherScreen() {
        val frame=tabletSearchViewer()
        for(n in frame.nodes)assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes-n),true))
        for(label in listOf("Close","Discard","Back"))assertNull(TikTokPublicVideoReturn.back(
            frame.copy(nodes=frame.nodes.map { if(it.id.endsWith("/c27"))it.copy(description=label) else it }),true))
        assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes+
            frame.nodes.first().copy(path="extra",id="",text="Save draft")),true))
        assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes.map {
            if(it.id.endsWith("/exn"))it.copy(description="Share video") else it }),true))
    }

    @Test fun unlabeledTabletBackCannotMoveOrBorrowAnotherHeader() {
        val frame=tabletSearchViewer()
        val icon=frame.nodes.single { it.id.endsWith("/c27") }
        val altered=listOf(icon.copy(parent="2"),icon.copy(text="Send"),icon.copy(clickable=false),
            icon.copy(bounds=icon.bounds.copy(right=73)),icon.copy(bounds=icon.bounds.copy(top=33)),
            icon.copy(className="android.widget.Button"))
        for(bad in altered)assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes-icon+bad),true))
        assertNull(TikTokPublicVideoReturn.back(frame.copy(nodes=frame.nodes+icon.copy(path="other")),true))
    }
}
