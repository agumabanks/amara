package co.sanaa.agent.core.shorts

import org.json.JSONArray
import org.json.JSONObject

/** Last verified or possibly dispatched YouTube text, stored per channel. */
internal object YouTubeContentGate {
    private const val LIMIT = 20
    private fun words(value: String): Set<String> = value.lowercase().replace(Regex("https?://\\S+"), " ")
        .split(Regex("[^a-z0-9]+" )).filter { it.length > 2 }.toSet()
    fun similarity(a: String, b: String): Double {
        val x=words(a); val y=words(b)
        if(x.isEmpty() || y.isEmpty()) return 0.0
        return x.intersect(y).size.toDouble()/x.union(y).size
    }
    fun duplicate(title: String, description: String, history: JSONArray, threshold: Double = 0.78): Boolean {
        val text="$title\n$description"
        return (0 until history.length()).any { i ->
            val previous=history.optJSONObject(i) ?: return@any false
            similarity(text,"${previous.optString("title")}\n${previous.optString("description")}") >= threshold ||
                similarity(title,previous.optString("title")) >= 0.92
        }
    }
    fun append(history: JSONArray, title: String, description: String): JSONArray = JSONArray().also { result ->
        result.put(JSONObject().put("title",title).put("description",description))
        for(i in 0 until minOf(history.length(),LIMIT-1)) result.put(history.optJSONObject(i))
    }
}
