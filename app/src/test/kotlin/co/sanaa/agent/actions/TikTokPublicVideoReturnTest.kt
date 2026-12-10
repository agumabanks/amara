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
}
