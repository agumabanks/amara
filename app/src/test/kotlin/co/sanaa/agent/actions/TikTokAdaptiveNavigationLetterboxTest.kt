package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokAdaptiveNavigationLetterboxTest {
    private fun captured():TikTokSoundSelection.Frame {
        val j=JSONObject(javaClass.getResourceAsStream("/tiktok/47.0.3/tps-letterbox-navigation-native.json")!!.bufferedReader().use{it.readText()})
        val a=j.getJSONArray("nodes");val window=j.getInt("window_id")
        val nodes=(0 until a.length()).map { i -> val n=a.getJSONObject(i)
            TikTokSoundSelection.Node(n.getString("path"),n.optString("parent").takeIf{it.isNotBlank()},n.getString("package"),window,
                n.getString("id").let{if(it.startsWith("${TikTokSoundSelection.PACKAGE}:id/")) "${TikTokSoundSelection.PACKAGE}:id/changed_${i}" else it},
                n.getString("class"),n.getString("text"),n.getString("description"),TikTokSoundSelection.Bounds(
                    n.getInt("left"),n.getInt("top"),n.getInt("right"),n.getInt("bottom")),
                clickable=n.getBoolean("clickable"),selected=n.getBoolean("selected"),editable=n.getBoolean("editable")) }
        return TikTokSoundSelection.Frame(j.getString("package"),window,TikTokSoundSelection.Bounds(0,0,800,1280),nodes)
    }
    @Test fun ActualTpsCenteredPortraitNavbarRecoversHomeAndProfileAfterIdsChange() {
        val f=captured()
        assertEquals("Home",TikTokAdaptiveNavigation.target(f,TikTokAdaptiveNavigation.Role.HOME)?.description)
        assertEquals("Profile",TikTokAdaptiveNavigation.target(f,TikTokAdaptiveNavigation.Role.PROFILE)?.description)
        assertNull(TikTokAdaptiveNavigation.ownerHandle(f))
        // An unlabeled icon is insufficient to infer Search authority.
        assertNull(TikTokAdaptiveNavigation.target(f,TikTokAdaptiveNavigation.Role.SEARCH))
    }
    @Test fun ShiftedInsetOrDetachedFragmentCannotMasqueradeAsBottomNavigation() {
        val f=captured();val tab=requireNotNull(TikTokAdaptiveNavigation.target(f,TikTokAdaptiveNavigation.Role.HOME))
        val parent=f.nodes.single{it.path==tab.parent}
        for(delta in listOf(-60,60)) {
            val moved=f.copy(nodes=f.nodes.map { n ->
                if(f.inside(n,parent)) n.copy(bounds=n.bounds.copy(left=n.bounds.left+delta,right=n.bounds.right+delta)) else n })
            assertNull(TikTokAdaptiveNavigation.target(moved,TikTokAdaptiveNavigation.Role.HOME))
        }
        assertNull(TikTokAdaptiveNavigation.target(f.copy(nodes=f.nodes.map{if(it==parent)it.copy(bounds=it.bounds.copy(left=0,right=800)) else it}),TikTokAdaptiveNavigation.Role.PROFILE))
        assertNull(TikTokAdaptiveNavigation.target(f.copy(nodes=f.nodes+tab.copy(path="duplicate")),TikTokAdaptiveNavigation.Role.HOME))
    }
}
