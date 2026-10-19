package co.sanaa.agent.modules

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** A durable shuffled rotation, selected once before a fresh WhatsApp draft is bound. */
class SquareAdRotation(context: Context, private val random: Random = Random.Default) {
    private val prefs=context.applicationContext.getSharedPreferences("square_ad_rotation",Context.MODE_PRIVATE)
    fun choose(ad:AmaraAdSpec,shopScope:String,workKey:String):AmaraAdSpec = synchronized(lock) {
        require(shopScope.isNotBlank() && workKey.isNotBlank())
        val key=co.sanaa.agent.core.ContentHashing.hash(shopScope)
        val state=JSONObject(prefs.getString(key,"{}")!!)
        val saved=state.optJSONObject("bindings") ?: JSONObject()
        val bound=saved.optJSONObject(workKey)
        if(bound!=null) return@synchronized ad.copy(template=bound.getString("design"),background=bound.getInt("theme"),format="photo",aspect="square",motion=null)
        val remaining=state.optJSONArray("remaining")?.let { a -> (0 until a.length()).map { a.getString(it) }.filter { it in DESIGNS }.toMutableList() } ?: mutableListOf()
        if(remaining.isEmpty()) remaining.addAll(DESIGNS.shuffled(random))
        val previous=state.optString("last_design")
        val index=remaining.indexOfFirst { it!=previous }.coerceAtLeast(0)
        val design=remaining.removeAt(index)
        val theme=if(state.has("last_theme")) 1-state.getInt("last_theme") else random.nextInt(2)
        saved.put(workKey,JSONObject().put("design",design).put("theme",theme))
        while(saved.length()>64) saved.remove(saved.keys().next())
        state.put("remaining",JSONArray(remaining)).put("last_design",design).put("last_theme",theme).put("bindings",saved)
        check(prefs.edit().putString(key,state.toString()).commit()) { "Square design selection could not be saved" }
        ad.copy(template=design,background=theme,format="photo",aspect="square",motion=null)
    }
    companion object {
        val DESIGNS=listOf("square-calm","square-framed","square-split","square-studio","square-editorial")
        private val lock=Any()
    }
}
