package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokSearchNavigation47Test {
    private fun captured(name:String="public-search-landing-native.json"):TikTokSoundSelection.Frame {
        val raw=JSONObject(javaClass.getResourceAsStream("/tiktok/47.1.4/$name")!!.bufferedReader().use{it.readText()})
        val a=raw.getJSONArray("nodes");val window=raw.getInt("window_id")
        val nodes=(0 until a.length()).map { i -> val x=a.getJSONObject(i)
            TikTokSoundSelection.Node(x.getString("path"),x.optString("parent").takeIf{it.isNotBlank()},x.getString("package"),window,
                x.getString("id"),x.getString("class"),x.getString("text"),x.getString("description"),
                TikTokSoundSelection.Bounds(x.getInt("left"),x.getInt("top"),x.getInt("right"),x.getInt("bottom")),
                clickable=x.getBoolean("clickable"),selected=x.getBoolean("selected"),editable=x.getBoolean("editable")) }
        return TikTokSoundSelection.Frame(raw.getString("package"),window,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    private fun field(f:TikTokSoundSelection.Frame)=f.nodes.single{it.editable}.let {
        TikTokSearchNavigation.Field(it.id,it.text,it.description,false,it.packageName,it.windowId,it.bounds) }
    @Test fun CapturedResultsReturnThroughTheSameHeaderWithAllThreePublicTabs() {
        val f=captured("public-search-results-native.json");val fields=listOf(field(f))
        assertTrue(TikTokSearchNavigation.canLeave(f,fields))
        assertNull(TikTokSearchNavigation.queryInput(f,fields))
        for(tab in listOf("Top","Users","Videos")) {
            assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.filterNot{it.text==tab}),fields))
            assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.map{
                if(it.text==tab)it.copy(bounds=it.bounds.copy(top=900,bottom=990)) else it }),fields))
        }
        assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.map{
            if(it.id.endsWith(":id/bse"))it.copy(parent="unrelated") else it }),fields))
    }
    @Test fun CapturedLandingPreservesExactQueryAndReturnsOnlyObservedBack() {
        val f=captured();val v=field(f)
        assertEquals("Ink Pad - Red business",v.text)
        assertEquals(v.id,TikTokSearchNavigation.queryInput(f,listOf(v))!!.id)
        assertTrue(TikTokSearchNavigation.canLeave(f,listOf(v)))
        assertTrue(TikTokSearchNavigation.canLeave(f,listOf(v.copy(focused=true))))
        assertEquals("${TikTokSoundSelection.PACKAGE}:id/bse",TikTokSearchNavigation.back(f,listOf(v))!!.id)
        assertTrue(TikTokSocialControls.ids("hu0").contains("hvg"))
        assertTrue(TikTokSocialControls.ids("bs5").contains("bse"))
    }
    @Test fun MixedBackMissingUnboundAndForeignControlsStayHeld() {
        val f=captured();val v=listOf(field(f))
        for(id in listOf("hvg","bse","tv_search_textview")) {
            assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.filterNot{it.id.endsWith(":id/$id")}),v))
            for(edit in listOf<(TikTokSoundSelection.Node)->TikTokSoundSelection.Node>(
                {it.copy(visible=false)},{it.copy(enabled=false)},{it.copy(windowId=f.windowId+1)},{it.copy(packageName="other.app")}))
                assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.map{if(it.id.endsWith(":id/$id"))edit(it) else it}),v))
        }
        assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.map{if(it.id.endsWith(":id/bse"))it.copy(id="${TikTokSoundSelection.PACKAGE}:id/bs5") else it}),v))
        assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.map{if(it.id.endsWith(":id/bse"))it.copy(parent="0") else it}),v))
    }
    @Test fun TypedDraftChangedQueryExtraInputsAndDuplicateHeaderCannotReturn() {
        val f=captured();val q=field(f);val editor=f.nodes.single{it.editable}
        for(v in listOf(q.copy(text=""),q.copy(text="Changed"),q.copy(description="Caption"),q.copy(windowId=q.windowId+1)))
            assertFalse(TikTokSearchNavigation.canLeave(f,listOf(v)))
        assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes+editor.copy(path="second",id="caption")),listOf(q)))
        for(label in listOf("Post","Next","Your Story","Save draft","Discard","Send"))
            assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes+editor.copy(path="draft",id="",editable=false,text=label)),listOf(q)))
        val back=f.nodes.single{it.id.endsWith(":id/bse")}
        assertNull(TikTokSearchNavigation.back(f.copy(nodes=f.nodes+back.copy(path="duplicate")),listOf(q)))
    }
}
