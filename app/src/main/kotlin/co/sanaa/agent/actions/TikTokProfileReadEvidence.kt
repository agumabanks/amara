package co.sanaa.agent.actions

import org.json.JSONArray
import org.json.JSONObject

/** Bounded read-only account-navigation evidence, including separate native pop-up windows. */
internal object TikTokProfileReadEvidence {
    fun capture(frame:TikTokSoundSelection.Frame):JSONObject {
        fun bounds(b:TikTokSoundSelection.Bounds)=JSONArray(listOf(b.left,b.top,b.right,b.bottom))
        return JSONObject().put("package",frame.packageName).put("window_id",frame.windowId)
            .put("bounds",bounds(frame.bounds)).put("truncated",frame.nodes.size>2000)
            .put("nodes",JSONArray(frame.nodes.take(2000).map { n ->
                JSONObject().put("path",n.path).put("parent",n.parent ?: JSONObject.NULL)
                    .put("package",n.packageName).put("window_id",n.windowId).put("id",n.id)
                    .put("class",n.className).put("text",n.text.take(500)).put("description",n.description.take(500))
                    .put("bounds",bounds(n.bounds)).put("visible",n.visible).put("enabled",n.enabled)
                    .put("clickable",n.clickable).put("selected",n.selected).put("editable",n.editable)
            })).put("external_dispatch_started",false)
    }
}
