package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokSearchNavigation477Test {
    private fun captured(name:String, version:String = "47.7.3"):TikTokSoundSelection.Frame {
        val raw=JSONObject(javaClass.getResourceAsStream("/tiktok/$version/$name.json")!!.bufferedReader().use {it.readText()})
        val window=raw.getInt("window_id")
        val a=raw.getJSONArray("nodes")
        val nodes=(0 until a.length()).map { i -> val n=a.getJSONObject(i)
            TikTokSoundSelection.Node(n.getString("path"),n.optString("parent").takeIf {it.isNotBlank()},
                raw.getString("package"),window,n.getString("id"),n.getString("class"),n.getString("text"),n.getString("description"),
                TikTokSoundSelection.Bounds(n.getInt("left"),n.getInt("top"),n.getInt("right"),n.getInt("bottom")),
                clickable=n.getBoolean("clickable"),editable=n.getBoolean("editable"))
        }
        return TikTokSoundSelection.Frame(raw.getString("package"),window,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    private fun fields(frame:TikTokSoundSelection.Frame)=frame.nodes.filter {it.editable}.map {
        TikTokSearchNavigation.Field(it.id,it.text,it.description,true,it.packageName,it.windowId,it.bounds)
    }

    @Test fun observedLandingAndResultsPermitOnlyTheBoundBackDespiteNinePixelHitRectOverlap() {
        for(name in listOf("search-landing-overlap","search-results-overlap")) {
            val frame=captured(name)
            assertEquals("${frame.packageName}:id/btn",TikTokSearchNavigation.back(frame,fields(frame))?.id)
            assertNull(TikTokSearchNavigation.holdReason(frame,fields(frame)))
        }
    }

    @Test fun currentOppoSearchCanReturnThroughItsOwnHeader() {
        val frame = captured("search-landing", "48.0.4")
        assertEquals("${frame.packageName}:id/c0_", TikTokSearchNavigation.back(frame, fields(frame))?.id)
        val editor = frame.nodes.single { it.editable }
        val back = frame.nodes.single { it.id.endsWith("/c0_") }
        val wrongHeader = frame.copy(nodes = frame.nodes.map {
            if (it == back) it.copy(parent = "unrelated") else it
        })
        assertNull(TikTokSearchNavigation.back(wrongHeader, fields(wrongHeader)))
        val draft = frame.copy(nodes = frame.nodes + editor.copy(path = "draft", id = "caption"))
        assertNull(TikTokSearchNavigation.back(draft, fields(draft)))
        assertNull(TikTokSearchNavigation.back(frame, fields(frame).map { it.copy(text = "Changed") }))
    }

    @Test fun labelledSearchHeaderWorksAcrossIdsResolutionsAndWindowOffsets() {
        for (scale in listOf(1, 2, 3)) {
            val original = captured("search-landing", "48.0.4")
            fun bounds(b: TikTokSoundSelection.Bounds) = TikTokSoundSelection.Bounds(
                b.left * scale + 20, b.top * scale + 40, b.right * scale + 20, b.bottom * scale + 40)
            val frame = original.copy(bounds = bounds(original.bounds), nodes = original.nodes.map { node ->
                val back = node.id.endsWith("/c0_")
                node.copy(bounds = bounds(node.bounds),
                    id = when {
                        back -> "${original.packageName}:id/new_back"
                        node.editable -> "${original.packageName}:id/new_query"
                        else -> node.id
                    }, description = if (back) "Back" else node.description)
            })
            assertEquals("${frame.packageName}:id/new_back", TikTokSearchNavigation.back(frame, fields(frame))?.id)
            val unlabelled = frame.copy(nodes = frame.nodes.map {
                if (it.id.endsWith("/new_back")) it.copy(description = "") else it
            })
            assertNull(TikTokSearchNavigation.back(unlabelled, fields(unlabelled)))
        }
    }

    @Test fun wideOverlapWrongPairForeignWindowAndUnboundHeaderStayHeld() {
        val frame=captured("search-landing-overlap")
        val back=frame.nodes.single {it.id.endsWith("/btn")}
        for(change in listOf<(TikTokSoundSelection.Node)->TikTokSoundSelection.Node>(
            {it.copy(bounds=it.bounds.copy(right=150))}, {it.copy(parent="other-header")},
            {it.copy(windowId=it.windowId+1)}, {it.copy(packageName="other.app")},
            {it.copy(id="${frame.packageName}:id/bs5")}, {it.copy(enabled=false)})) {
            val changed=frame.copy(nodes=frame.nodes.map {if(it.path==back.path)change(it) else it})
            assertNull(TikTokSearchNavigation.back(changed,fields(changed)))
        }
    }

    @Test fun resultTabsAndExactQueryRemainRequiredAndDraftControlsNeverPermitBack() {
        val frame=captured("search-results-overlap")
        for(tab in listOf("Top","Videos","Users")) {
            val missing=frame.copy(nodes=frame.nodes.filterNot {it.text==tab})
            assertNull(TikTokSearchNavigation.back(missing,fields(missing)))
        }
        assertNull(TikTokSearchNavigation.back(frame,fields(frame).map {it.copy(text="changed query")}))
        val editor=frame.nodes.single {it.editable}
        for(label in listOf("Send","Post","Next","Your Story","Save draft","Discard")) {
            val draft=frame.copy(nodes=frame.nodes+editor.copy(path="extra",id="draft",text=label))
            assertNull(TikTokSearchNavigation.back(draft,fields(draft)))
        }
    }
}
