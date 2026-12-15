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
    @Test fun returningFromVideoRequiresAnUnvisitedResultOnTheSamePublicGrid() {
        val frame=captured()
        val query="printing Kampala"
        val first=TikTokSearchResultCard.select(frame,query)!!
        val seen=frame.nodes.filter { it.id.endsWith("/desc") }.map {
            co.sanaa.agent.core.ContentHashing.normalize(it.text)
        }.toSet()
        assertNull(TikTokSearchResultCard.select(frame,query,seen))
        assertNull(TikTokSearchResultCard.select(frame,"changed",emptySet()))
        assertNull(TikTokSearchResultCard.select(frame,query,emptySet()){false})
        assertNotEquals(first,TikTokSearchResultCard.select(frame,query,setOf(
            co.sanaa.agent.core.ContentHashing.normalize(first.caption))))
    }
    @Test fun tabletBindsCreatorAndCellToCurrentPublicGrid() {
        val original=captured()
        val f=original.copy(nodes=original.nodes.map { n -> n.copy(id=when(n.id.substringAfter(":id/")) {
            "hvg" -> "${original.packageName}:id/i3_"
            "bse" -> "${original.packageName}:id/c28"
            "vqi" -> "${original.packageName}:id/vtt"
            "bgj" -> "${original.packageName}:id/br7"
            else -> n.id
        },className=when(n.id.substringAfter(":id/")) {
            "desc" -> "android.widget.Button"
            "vqi" -> "android.widget.FrameLayout"
            else -> n.className
        }) })
        val cell=f.nodes.first { it.id.endsWith("/vtt") }
        val parent=f.parent(cell)!!
        val grid=parent.copy(id="${f.packageName}:id/njx",className="android.widget.GridView",
            bounds=TikTokSoundSelection.Bounds(0,cell.bounds.top,720,1600))
        val tablet=f.copy(nodes=f.nodes-parent+grid)
        val query="printing Kampala"
        val choice=TikTokSearchResultCard.select(tablet,query)!!
        assertEquals(cell,choice.control)
        assertSame(grid,TikTokSearchResultCard.scroll(tablet,query))
        val current=mapOf("i3_" to "jen","c28" to "dds","njx" to "ovp","vtt" to "x5g","br7" to "d41")
        val oppo=tablet.copy(nodes=tablet.nodes.map { n ->
            current[n.id.substringAfter(":id/")]?.let { n.copy(id="${tablet.packageName}:id/$it") } ?: n })
        val result=requireNotNull(TikTokSearchResultCard.select(oppo,query))
        assertTrue(result.control.id.endsWith("/x5g"))
        assertTrue(TikTokSearchResultCard.scroll(oppo,query)!!.id.endsWith("/ovp"))
        assertEquals(result.control,TikTokSearchResultCard.rebind(oppo,query,result))
        for (id in current.values) assertNull(TikTokSearchResultCard.select(
            oppo.copy(nodes=oppo.nodes.filterNot { it.id.endsWith("/$id") }),query))
        assertEquals(cell,TikTokSearchResultCard.rebind(tablet,query,choice))
        assertNull(TikTokSearchResultCard.rebind(tablet,"different",choice))
        assertNull(TikTokSearchResultCard.rebind(tablet,query,choice.copy(creator="changed creator")))
        assertNull(TikTokSearchResultCard.select(tablet,query){false})
        assertNull(TikTokSearchResultCard.select(tablet.copy(nodes=tablet.nodes-grid),query))
        assertNull(TikTokSearchResultCard.select(tablet.copy(nodes=tablet.nodes.filterNot{it.id.endsWith("/br7")}),query))
    }
    @Test fun anExpandedVideoCannotReopenItsShortenedGridCaption() {
        val frame=captured()
        val query="printing Kampala"
        val first=TikTokSearchResultCard.select(frame,query)!!
        val expanded=first.caption+" with additional information from the public video"
        val visits=TikTokDiscoveryTracker()
        assertTrue(visits.observe("first"))
        visits.rememberCaptions(expanded, first.caption)
        assertEquals(2,visits.visitedCaptions.size)
        assertEquals(1,visits.count)
        assertNotEquals(first,TikTokSearchResultCard.select(frame,query,visits.visitedCaptions))
        assertEquals(first,TikTokSearchResultCard.select(frame,query,TikTokDiscoveryTracker().visitedCaptions))
        assertFalse(visits.observe("first"))
    }
    private fun TikTokSoundSelection.Bounds.heightForTest()=bottom-top
}
