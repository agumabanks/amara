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

}
