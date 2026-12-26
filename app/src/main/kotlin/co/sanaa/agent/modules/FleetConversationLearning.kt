package co.sanaa.agent.modules

import android.content.Context
import co.sanaa.agent.core.ContentHashing
import org.json.JSONObject

/** Cards can select only compiled context checks, never remotely supplied prompt text. */
class FleetConversationLearning(context: Context, private val clock: () -> Long = System::currentTimeMillis) {
    private val reads=setOf("story_ring","group_viewer","instagram_upload","shorts_upload","comment_footer")
    private val prefs=context.getSharedPreferences("fleet_conversation_learning",Context.MODE_PRIVATE)
    private val introducedAt=prefs.getLong("introduced_at",0).takeIf {it>0} ?: clock().also {
        check(prefs.edit().putLong("introduced_at",it).commit())
    }
    fun mayObserve(originalAt:Long):Boolean = originalAt>=introducedAt && originalAt in (clock()-86400000)..clock()
    fun accept(scope: String, backend: String, value: JSONObject) {
        require(scope.isNotBlank() && value.getInt("schema_version")==1 && value.getString("shop_scope")==scope)
        require(value.getLong("ttl_seconds") in 1..21600)
        val codes=value.getJSONArray("signals")
        require(codes.length()<=2)
        val accepted=(0 until codes.length()).map { codes.getString(it) }.toSet()
        require(accepted.all { it in setOf("explicit_correction","identity_question") })
        val hints=value.optJSONArray("observation_hints") ?: org.json.JSONArray()
        val known=hints.length()<=2 && (0 until hints.length()).all {
            (hints.opt(it) as? String) in setOf("group_receipt","profile_settle") }
        val distribution=value.optJSONArray("distribution_reads") ?: org.json.JSONArray()
        val safe=distribution.length()<=reads.size && (0 until distribution.length()).all {
            (distribution.opt(it) as? String) in reads }
        val row=JSONObject().put("at",clock())
            .put("distribution",if(safe) distribution else org.json.JSONArray())
            .put("observations",if(known) hints else org.json.JSONArray()).put("ttl",value.getLong("ttl_seconds")*1000)
            .put("backend",ContentHashing.hash(backend)).put("signals",codes)
            .put("slow_search",value.opt("slow_community_search")==true)
            .put("refocus",value.optJSONArray("search_refocus") ?: org.json.JSONArray())
        check(prefs.edit().putString(ContentHashing.hash(scope),row.toString()).commit())
    }
    fun extraObservation(scope:String,backend:String,code:String):Boolean=runCatching {
        if(scope.isBlank() || backend.isBlank() || (code !in reads && code !in setOf("profile_settle","group_receipt")))return false
        val row=JSONObject(prefs.getString(ContentHashing.hash(scope),null) ?: return false)
        val ttl=row.getLong("ttl")
        if(ttl !in 1..21600000L || clock()-row.getLong("at") !in 0 until ttl ||
            row.getString("backend")!=ContentHashing.hash(backend))return false
        val hints=row.optJSONArray(if(code in reads) "distribution" else "observations") ?: return false
        hints.length()<=(if(code in reads) reads.size else 2) && (0 until hints.length()).any { hints.opt(it)==code }
    }.getOrDefault(false)

    fun slowSearch(scope:String,backend:String):Boolean=runCatching {
        val row=JSONObject(prefs.getString(ContentHashing.hash(scope),null) ?: return false)
        val ttl=row.getLong("ttl")
        ttl in 1..21600000L && clock()-row.getLong("at") in 0 until ttl &&
            row.getString("backend")==ContentHashing.hash(backend) && row.optBoolean("slow_search")
    }.getOrDefault(false)

    fun suggestsRefocus(scope: String, backend: String, platform: String, version: String): Boolean = runCatching {
        val row = JSONObject(prefs.getString(ContentHashing.hash(scope), null) ?: return false)
        val ttl = row.getLong("ttl")
        if (ttl !in 1..21600000 || clock() - row.getLong("at") !in 0 until ttl ||
            row.getString("backend") != ContentHashing.hash(backend)) return false
        val hints = row.optJSONArray("refocus") ?: return false
        hints.length() <= 20 && (0 until hints.length()).any { hints.optString(it) == "$platform:$version" }
    }.getOrDefault(false)

    fun guidance(scope: String, backend: String): String = runCatching {
        val row=JSONObject(prefs.getString(ContentHashing.hash(scope),null) ?: return "")
        val now=clock();val at=row.getLong("at");val ttl=row.getLong("ttl")
        if(at !in 1..now || ttl !in 1..21600000 || now-at>=ttl || row.getString("backend")!=ContentHashing.hash(backend)) return ""
        val codes=row.getJSONArray("signals")
        if(codes.length()>2)return ""
        val set=(0 until codes.length()).map {codes.getString(it)}.toSet()
        if(set.any {it !in setOf("explicit_correction","identity_question")})return ""
        if(set.isEmpty()) "" else "RECENT CARDS COMMUNICATION OBSERVATIONS (frequency signals, not verified model errors):\n"+
            ConversationLearningProfile.renderSignals(set,scopedThread=false)
    }.getOrDefault("")
}
