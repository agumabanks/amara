package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokSearchDecemberTest {
    private fun frame(file:String):TikTokSoundSelection.Frame {
        val raw=JSONObject(javaClass.getResourceAsStream("/tiktok/oppo-20261207/$file.json")!!.bufferedReader().use {it.readText()})
        val a=raw.getJSONArray("nodes");val w=raw.getInt("window_id")
        val nodes=(0 until a.length()).map { i -> val x=a.getJSONObject(i)
            TikTokSoundSelection.Node(x.getString("path"),x.optString("parent").takeIf {it.isNotBlank() && it!="null"},x.getString("package"),w,
                x.getString("id"),x.getString("class"),x.getString("text"),x.getString("description"),
                TikTokSoundSelection.Bounds(x.getInt("left"),x.getInt("top"),x.getInt("right"),x.getInt("bottom")),
                enabled=x.getBoolean("enabled"),clickable=x.getBoolean("clickable"),selected=x.getBoolean("selected"),editable=x.getBoolean("editable")) }
        return TikTokSoundSelection.Frame(raw.getString("package"),w,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    @Test fun currentGlobalSearchIsRecognizedOnlyAsTheLabelledReadControl() {
        val f=frame("home-search");val control=f.nodes.single {it.id.endsWith("/kf7")}
        assertTrue(TikTokSocialControls.globalSearch(control.id,control.description))
        assertFalse(TikTokSocialControls.globalSearch(control.id,"Send"))
        assertFalse(TikTokSocialControls.globalSearch(control.id,""))
        assertTrue(TikTokSocialControls.ids("hu0").contains("i2t"))
    }
    @Test fun currentGridBindsTheVideoCellCreatorAndQueryBeforeOpening() {
        val f=frame("search-results");val candidate=TikTokSearchResultCard.select(f,"printing Uganda")!!
        assertTrue(candidate.control.id.endsWith("/vv9"));assertTrue(candidate.creator.startsWith("Example print shop"))
        assertNull(TikTokSearchResultCard.select(f,"unrelated query"))
        assertNull(TikTokSearchResultCard.select(f,"printing Uganda",acceptCreator={false}))
        assertNull(TikTokSearchResultCard.select(f.copy(nodes=f.nodes.filterNot {it.id.endsWith("/bo8")}),"printing Uganda"))
        assertTrue(TikTokSearchResultCard.scroll(f,"printing Uganda")!!.id.endsWith("/njm"))
    }
}
