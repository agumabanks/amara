package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokRetainedHeaderRecoveryTest {
    private fun frame():TikTokSoundSelection.Frame {
        val j=JSONObject(javaClass.getResourceAsStream("/tiktok/47.0.3/tps-profile-recycled.json")!!.bufferedReader().readText())
        fun bounds(a:org.json.JSONArray)=TikTokSoundSelection.Bounds(a.getInt(0),a.getInt(1),a.getInt(2),a.getInt(3))
        val nodes=j.getJSONArray("nodes").let { a -> (0 until a.length()).map { i -> val n=a.getJSONObject(i)
            TikTokSoundSelection.Node(n.getString("path"),n.optString("parent").takeIf { it!="null" && it.isNotBlank() },n.getString("package"),n.getInt("window_id"),n.getString("id"),n.getString("class"),n.getString("text"),n.getString("description"),bounds(n.getJSONArray("bounds")),n.getBoolean("visible"),n.getBoolean("enabled"),n.getBoolean("clickable"),selected=n.optBoolean("selected"),editable=n.optBoolean("editable")) } }
        val f=TikTokSoundSelection.Frame(j.getString("package"),j.getInt("window_id"),bounds(j.getJSONArray("bounds")),nodes)
        // Synthetic retained node with OPPO's observed geometry, no account value.
        return f.copy(nodes=f.nodes+f.nodes.first().copy(path="retained-header",id="com.zhiliaoapp.musically:id/t4s",
            text="@synthetic_owner",description="",visible=false,editable=false,clickable=false,
            bounds=TikTokSoundSelection.Bounds(27,288,214,322)))
    }
    private fun recovery(f:TikTokSoundSelection.Frame?,selected:Boolean=true,unique:Boolean=true,
        visible:Boolean=false,unsafe:Boolean=false)=TikTokProfileHeaderScroll.recovery(selected,unique,visible,false,false,unsafe,f)
    @Test fun invisibleRetainedHeaderInsideViewportStillPermitsProvenPanelNavigation() {
        val f=frame()
        assertFalse(TikTokProfileHeaderScroll.permitted(true,true,false,false,false,false))
        assertEquals(TikTokProfileHeaderScroll.Recovery.PANEL,recovery(f))
        assertFalse(f.nodes.any { it.visible && it.text.startsWith("@") })
    }
    @Test fun missingPrivateControlsOrWrongTabKeepTheAccountHeld() {
        val f=frame()
        assertEquals(TikTokProfileHeaderScroll.Recovery.NONE,recovery(f.copy(nodes=f.nodes.filterNot { it.description=="Private videos" || it.text=="Private videos" })))
        assertEquals(TikTokProfileHeaderScroll.Recovery.NONE,recovery(f.copy(nodes=f.nodes.map { if(it.id in TikTokProfileTab.OBSERVED_IDS)it.copy(selected=false) else it })))
    }
    @Test fun editorWarningAmbiguityOrVisibleHeaderNeverUsesPanelFallback() {
        val f=frame()
        for (text in listOf("Post","Save draft","Discard")) {
            val blocked=f.copy(nodes=f.nodes+f.nodes.first { f.usable(it) }.copy(path="blocker",text=text,description="",editable=true))
            assertEquals(TikTokProfileHeaderScroll.Recovery.NONE,recovery(blocked))
        }
        assertEquals(TikTokProfileHeaderScroll.Recovery.NONE,recovery(f,unique=false))
        assertEquals(TikTokProfileHeaderScroll.Recovery.NONE,recovery(f,visible=true))
        assertEquals(TikTokProfileHeaderScroll.Recovery.NONE,recovery(f,unsafe=true))
        assertEquals(TikTokProfileHeaderScroll.Recovery.NONE,recovery(f,selected=false))
        assertEquals(TikTokProfileHeaderScroll.Recovery.NONE,recovery(null))
    }
}
