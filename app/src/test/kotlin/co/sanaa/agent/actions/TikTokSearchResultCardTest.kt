package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokSearchResultCardTest {
    private fun captured():TikTokSoundSelection.Frame {
        val raw=JSONObject(javaClass.getResourceAsStream("/tiktok/47.1.4/search-result-cards-20261009.json")!!.bufferedReader().use{it.readText()})
        val a=raw.getJSONArray("nodes");val w=raw.getInt("window_id")
        val nodes=(0 until a.length()).map{i->val x=a.getJSONObject(i)
            TikTokSoundSelection.Node(x.getString("path"),x.optString("parent").takeIf{it.isNotBlank()},x.getString("package"),w,
                x.getString("id"),x.getString("class"),x.getString("text"),x.getString("description"),
                TikTokSoundSelection.Bounds(x.getInt("left"),x.getInt("top"),x.getInt("right"),x.getInt("bottom")),
                clickable=x.getBoolean("clickable"),selected=x.getBoolean("selected"),editable=x.getBoolean("editable"))}
        return TikTokSoundSelection.Frame(raw.getString("package"),w,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    @Test fun capturedGridOpensTheBoundVideoCellRatherThanItsCaption() {
        val f=captured();val caption=f.nodes.first{it.id.endsWith("/desc")}.text
        val c=TikTokSearchResultCard.control(f,"printing Kampala",caption)!!
        assertTrue(c.id.endsWith("/vqi"));assertTrue(c.bounds.heightForTest()>500)
        assertNull(TikTokSearchResultCard.control(f,"another query",caption))
        assertNull(TikTokSearchResultCard.control(f,"printing Kampala","unrelated caption that was not observed"))
    }
    @Test fun bodySectionDoesNotShadowSearchTabsButDuplicateHeaderStillBlocks() {
        val f = captured()
        val caption = f.nodes.first { it.id.endsWith("/desc") }.text
        val tab = f.nodes.single { it.text == "Users" }
        val copy = tab.copy(path="copy")
        assertNull(TikTokSearchResultCard.control(f.copy(nodes=f.nodes+copy),"printing Kampala",caption))
        val section = copy.copy(bounds=TikTokSoundSelection.Bounds(10,900,140,960))
        assertNotNull(TikTokSearchResultCard.control(f.copy(nodes=f.nodes+section),"printing Kampala",caption))
        assertNull(TikTokSearchResultCard.control(f.copy(nodes=f.nodes-tab+section),"printing Kampala",caption))
    }
    @Test fun incompleteAmbiguousForeignAndComposerSurfacesRemainHeld() {
        val f=captured();val caption=f.nodes.first{it.id.endsWith("/desc")}.text
        val c=TikTokSearchResultCard.control(f,"printing Kampala",caption)!!
        for(id in listOf("/bse","/bgj","/vqi")) assertNull(TikTokSearchResultCard.control(
            f.copy(nodes=f.nodes.filterNot{it.id.endsWith(id)}),"printing Kampala",caption))
        for(tab in listOf("Top","Videos","Users")) assertNull(TikTokSearchResultCard.control(
            f.copy(nodes=f.nodes.filterNot{it.text==tab}),"printing Kampala",caption))
        assertNull(TikTokSearchResultCard.control(f.copy(packageName="other.app"),"printing Kampala",caption))
        val q=f.nodes.single{it.editable}
        for(label in listOf("Send","Post","Your Story","Discard")) assertNull(TikTokSearchResultCard.control(
            f.copy(nodes=f.nodes+q.copy(path="draft",editable=false,text=label)),"printing Kampala",caption))
        assertNull(TikTokSearchResultCard.control(f.copy(nodes=f.nodes+c.copy(path="duplicate",parent=null)),"printing Kampala",caption))
    }
    private fun TikTokSoundSelection.Bounds.heightForTest()=bottom-top
}
