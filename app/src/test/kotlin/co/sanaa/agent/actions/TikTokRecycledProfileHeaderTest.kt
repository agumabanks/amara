package co.sanaa.agent.actions
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class TikTokRecycledProfileHeaderTest {
 private fun fixture():TikTokSoundSelection.Frame {
  val json=JSONObject(javaClass.getResourceAsStream("/tiktok/47.0.3/tps-profile-recycled.json")!!.bufferedReader().readText())
  fun bounds(a:org.json.JSONArray)=TikTokSoundSelection.Bounds(a.getInt(0),a.getInt(1),a.getInt(2),a.getInt(3))
  val a=json.getJSONArray("nodes")
  val nodes=(0 until a.length()).map { i -> val n=a.getJSONObject(i)
   TikTokSoundSelection.Node(n.getString("path"),n.optString("parent").takeIf { it!="null" && it.isNotBlank() },n.getString("package"),n.getInt("window_id"),n.getString("id"),n.getString("class"),n.getString("text"),n.getString("description"),bounds(n.getJSONArray("bounds")),n.getBoolean("visible"),n.getBoolean("enabled"),n.getBoolean("clickable"),selected=n.optBoolean("selected"),editable=n.optBoolean("editable")) }
  return TikTokSoundSelection.Frame(json.getString("package"),json.getInt("window_id"),bounds(json.getJSONArray("bounds")),nodes)
 }
 @Test fun actualTsProfileWithRecycledHeaderCanReadBackToTopWithoutInferringAccount() {
  val frame=fixture();assertFalse(frame.nodes.any { it.text.startsWith("@") && it.visible })
  val swipe=TikTokProfileHeaderScroll.recycledGesture(frame)!!
  assertEquals(400f,swipe.x,0.1f);assertTrue(swipe.startY>=154);assertTrue(swipe.endY<1151)
 }
 @Test fun anotherProfileEditorOrMissingOwnerNavigationCannotAuthorizeScrolling() {
  val f=fixture()
  assertNull(TikTokProfileHeaderScroll.recycledGesture(f.copy(nodes=f.nodes.map { if(it.id in TikTokProfileTab.OBSERVED_IDS)it.copy(selected=false) else it })))
  assertNull(TikTokProfileHeaderScroll.recycledGesture(f.copy(nodes=f.nodes.filterNot { it.description=="Profile menu" })))
  assertNull(TikTokProfileHeaderScroll.recycledGesture(f.copy(nodes=f.nodes.filterNot { it.description=="Private videos" || it.text=="Private videos" })))
  val editable=f.nodes.first { f.usable(it) }.copy(editable=true)
  assertNull(TikTokProfileHeaderScroll.recycledGesture(f.copy(nodes=f.nodes+editable)))
  assertNull(TikTokProfileHeaderScroll.recycledGesture(f.copy(packageName="com.whatsapp")))
 }
}
