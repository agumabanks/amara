package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokExpandedReaderEvidenceTest {
 private fun captured():TikTokSoundSelection.Frame {
  val raw=JSONObject(javaClass.getResourceAsStream("/tiktok/47.1.4/expanded-comments-native.json")!!.bufferedReader().use{it.readText()})
  val a=raw.getJSONArray("nodes")
  val n=(0 until a.length()).map { i -> val x=a.getJSONObject(i)
   TikTokSoundSelection.Node(x.getString("path"),x.optString("parent").takeIf{it.isNotBlank()},x.getString("package"),1,
    x.getString("id"),x.getString("class"),x.getString("text"),x.getString("description"),
    TikTokSoundSelection.Bounds(x.getInt("left"),x.getInt("top"),x.getInt("right"),x.getInt("bottom")),
    clickable=x.getBoolean("clickable"),editable=x.getBoolean("editable")) }
  return TikTokSoundSelection.Frame(TikTokSoundSelection.PACKAGE,1,TikTokSoundSelection.Bounds(0,0,720,1600),n)
 }
 @Test fun capturedOrdinaryTpsFeedNeverBuildsACommentsFrame() {
  val raw=JSONObject(javaClass.getResourceAsStream("/tiktok/47.0.3/tps-letterbox-navigation-native.json")!!.bufferedReader().use{it.readText()})
  val nodes=raw.getJSONArray("nodes")
  val present=(0 until nodes.length()).any { nodes.getJSONObject(it).getString("id") in TikTokCommentSheetReturn.EDITOR_IDS }
  assertFalse(present)
  repeat(20) {
   assertNull(TikTokExpandedReaderEvidence.readWhenPresent(present,
    frame={fail("Ordinary feed must not construct a full comments frame");null},
    placeholderShown={fail("Ordinary feed has no comments placeholder");false}))
  }
 }
 @Test fun presentEditorStillRequiresCompleteFreshReaderAndEmptyPlaceholder() {
  val f=captured();var reads=0
  assertNotNull(TikTokExpandedReaderEvidence.readWhenPresent(true,frame={reads++;f},placeholderShown={true}))
  assertEquals(1,reads)
  assertNull(TikTokExpandedReaderEvidence.readWhenPresent(true,frame={f},placeholderShown={false}))
  assertNull(TikTokExpandedReaderEvidence.readWhenPresent(true,
   frame={f.copy(nodes=f.nodes.map{if(it.editable)it.copy(text="Unsent comment") else it})},placeholderShown={true}))
  assertNull(TikTokExpandedReaderEvidence.readWhenPresent(true,frame={f.copy(packageName="other.app")},placeholderShown={true}))
 }
 @Test fun capturedCompleteHeaderSeparatesCreatorCaptionAndPublicComment() {
  val f=captured();val c=TikTokExpandedReaderEvidence.read(f,true)!!
  assertEquals("Newton Buteraba  answers",c.creator)
  assertTrue(c.caption.startsWith("STAGES OF WEALTH EXPLAINED."))
  assertFalse(c.caption.contains("financial crisis"))
  assertTrue(c.comments.any{it.contains("financial crisis")})
  assertNull(TikTokExpandedReaderEvidence.read(f,false))
 }
 @Test fun draftsTruncationDuplicateCaptionAndForeignHeaderStayUnreadable() {
  val f=captured()
  for(value in listOf("A preview…","A preview...","A preview...more","A preview…more","Short"))
   assertNull(TikTokExpandedReaderEvidence.read(f.copy(nodes=f.nodes.map{if(it.id.endsWith(":id/ekf"))it.copy(text=value) else it}),true))
  assertNull(TikTokExpandedReaderEvidence.read(f.copy(nodes=f.nodes.map{if(it.editable)it.copy(text="Unsent comment") else it}),true))
  val caption=f.nodes.single{it.id.endsWith(":id/ekf")}
  assertNull(TikTokExpandedReaderEvidence.read(f.copy(nodes=f.nodes+caption.copy(path=caption.path+"/duplicate")),true))
  assertNull(TikTokExpandedReaderEvidence.read(f.copy(nodes=f.nodes.map{if(it.id.endsWith(":id/user_name"))it.copy(windowId=2) else it}),true))
  assertNull(TikTokExpandedReaderEvidence.read(f.copy(packageName="other.app"),true))
 }
}
