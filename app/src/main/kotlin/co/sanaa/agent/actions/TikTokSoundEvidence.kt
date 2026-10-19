package co.sanaa.agent.actions

import org.json.JSONArray
import org.json.JSONObject

/** One bounded read-only composer capture per failed track, to diagnose native layout changes. */
internal object TikTokSoundEvidence {
    fun capture(frame:TikTokSoundSelection.Frame,expected:String):JSONObject {
        require(TikTokSoundSelection.composerSound(frame)!=null)
        fun bounds(b:TikTokSoundSelection.Bounds)=JSONArray(listOf(b.left,b.top,b.right,b.bottom))
        return JSONObject().put("package",frame.packageName).put("window_id",frame.windowId)
            .put("bounds",bounds(frame.bounds)).put("expected",expected.take(180))
            .put("confirmed",TikTokSoundSelection.composerConfirmed(frame,expected))
            .put("truncated",frame.nodes.size>2000).put("nodes",JSONArray(frame.nodes.take(2000).map { n ->
                JSONObject().put("path",n.path).put("parent",n.parent ?: JSONObject.NULL)
                    .put("package",n.packageName).put("window_id",n.windowId).put("id",n.id)
                    .put("class",n.className).put("text",n.text.take(500)).put("description",n.description.take(500))
                    .put("bounds",bounds(n.bounds)).put("visible",n.visible).put("enabled",n.enabled)
                    .put("clickable",n.clickable).put("checkable",n.checkable).put("checked",n.checked)
                    .put("selected",n.selected).put("editable",n.editable)
            })).put("external_dispatch_started",false)
    }
}
