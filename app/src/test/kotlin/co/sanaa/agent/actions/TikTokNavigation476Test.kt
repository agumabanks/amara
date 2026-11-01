package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokNavigation476Test {
    private fun frame(file:String):TikTokSoundSelection.Frame {
        val j=JSONObject(javaClass.getResourceAsStream("/tiktok/20261101/$file")!!.bufferedReader().use{it.readText()})
        val a=j.getJSONArray("nodes")
        val nodes=(0 until a.length()).map {i->val n=a.getJSONObject(i)
            TikTokSoundSelection.Node(n.getString("path"),n.optString("parent").takeIf{it.isNotBlank() && it!="null"},
                n.getString("package"),1,n.getString("id"),n.getString("class"),n.getString("text"),n.getString("description"),
                TikTokSoundSelection.Bounds(n.getInt("left"),n.getInt("top"),n.getInt("right"),n.getInt("bottom")),
                clickable=n.getBoolean("clickable"),editable=n.getBoolean("editable"),selected=n.getBoolean("selected"))}
        return TikTokSoundSelection.Frame(j.getString("package"),1,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    private fun fields(f:TikTokSoundSelection.Frame)=f.nodes.filter {it.editable}.map {
        TikTokProfileFeedNavigation.Field(it.id,it.text,it.description,false,it.packageName,it.windowId,it.bounds)}
    @Test fun captured476FeedCanLeaveItsUnfocusedAnonymousFieldThroughTheObservedProfileTab() {
        val f=frame("oppo-public-video-feed.json")
        assertTrue(TikTokProfileFeedNavigation.canLeave(f,fields(f)))
        val controls=f.nodes.map {n->TikTokProfileTab.Control(n.id,n.text.ifBlank{n.description},true,true,n.clickable,true)}
        assertEquals("com.zhiliaoapp.musically:id/onx",f.nodes[requireNotNull(TikTokProfileTab.index(controls))].id)
    }
    @Test fun focusedOrTypedInputMixedResourceBundlesAndMissingPublicActionsStayHeld() {
        val f=frame("oppo-public-video-feed.json");val field=fields(f).single()
        assertFalse(TikTokProfileFeedNavigation.canLeave(f,listOf(field.copy(focused=true))))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f,listOf(field.copy(text="Unsent draft"))))
        for(id in listOf("onx","onv","g9r","pog","long_press_layout","title"))
            assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.filterNot{it.id.endsWith("/$id")}),listOf(field)))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.map{
            if(it.id.endsWith("/g9r"))it.copy(id=it.id.replace("g9r","g8g")) else it}),listOf(field)))
    }
    @Test fun capturedOwnProfileStillRequiresTheSelectedTabOwnerControlsAndUniqueHandle() {
        val f=frame("oppo-owner-profile.json")
        assertEquals("@synthetic_business",TikTokAdaptiveNavigation.ownerHandle(f)?.text)
        assertTrue(co.sanaa.agent.core.social.TikTokProfileIdentity.hasOwnerControls(f.nodes.map{it.text.ifBlank{it.description}}))
        assertNull(TikTokAdaptiveNavigation.ownerHandle(f.copy(nodes=f.nodes.map{
            if(it.id.endsWith("/onx"))it.copy(selected=false) else it})))
        assertNull(TikTokAdaptiveNavigation.ownerHandle(f.copy(nodes=f.nodes.filterNot{it.text=="Business Suite"})))
    }
}
