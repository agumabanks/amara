package co.sanaa.agent.core

import android.content.Context
import co.sanaa.agent.modules.AdStudioPolicy
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.api.SokoListing
import org.json.JSONArray
import org.json.JSONObject

/** Each business has its own atomic, versioned studio preferences. */
class AdStudioSettings(context:Context) {
    private val prefs=context.applicationContext.getSharedPreferences("ad_studio",Context.MODE_PRIVATE)
    fun read(scope:String):JSONObject=synchronized(lock) {
        require(scope.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")))
        prefs.getString("settings:$scope",null)?.let(::JSONObject) ?: JSONObject().put("revision",0)
            .put("channels",JSONObject().also {row -> AdStudioPolicy.channels.keys.forEach {row.put(it,AdStudioPolicy.defaults(it))}})
    }
    fun save(scope:String,expectedRevision:Long,channels:JSONObject):JSONObject=synchronized(lock) {
        val old=read(scope);check(old.getLong("revision")==expectedRevision) {"Settings changed elsewhere; reload before saving"}
        require(channels.keys().asSequence().toSet()==AdStudioPolicy.channels.keys) {"Every channel must be included"}
        val validated=JSONObject().also {row -> AdStudioPolicy.channels.keys.forEach {row.put(it,AdStudioPolicy.validate(it,channels.getJSONObject(it)))}}
        val value=JSONObject().put("revision",expectedRevision+1).put("channels",validated)
        check(prefs.edit().putString("settings:$scope",value.toString()).commit()) {"Studio settings could not be saved"}
        value
    }
    data class Prepared(val ad:AmaraAdSpec,val caption:String)
    fun prepare(scope:String,channel:String,key:String,listing:SokoListing,ad:AmaraAdSpec,caption:String):Prepared=synchronized(lock) {
        val settings=read(scope)
        if(settings.getLong("revision")==0L)return@synchronized Prepared(ad,caption)
        val options=settings.getJSONObject("channels").getJSONObject(channel)
        if(!options.getBoolean("enabled"))throw Paused("Ad Studio has paused ${AdStudioPolicy.channels[channel]}")
        val a=options.getJSONArray("templates");val eligible=(0 until a.length()).map {a.getString(it)}
        val rotationKey="rotation:"+ContentHashing.hash("$scope:$channel:${settings.getLong("revision")}")
        val rotation=JSONObject(prefs.getString(rotationKey,"{}")!!)
        val bindings=rotation.optJSONObject("bindings") ?: JSONObject()
        val binding=ContentHashing.hash(key)
        val previous=rotation.optString("last")
        val choices=eligible.filter {it!=previous}.ifEmpty {eligible}
        val template=bindings.optString(binding).takeIf {it in eligible} ?: choices[Math.floorMod(key.hashCode(),choices.size)].also {
            bindings.put(binding,it)
            while(bindings.length()>64)bindings.remove(bindings.keys().next())
            rotation.put("last",it).put("bindings",bindings)
            check(prefs.edit().putString(rotationKey,rotation.toString()).commit())
        }
        val result=AdStudioPolicy.apply(ad,listing,channel,scope,settings.getLong("revision"),options,template)
        Prepared(result,AdStudioPolicy.caption(result,listing,channel))
    }
    fun staleReason(payload:JSONObject):String? {
        val ad=payload.optJSONObject("ad") ?: return null
        val scope=payload.optString("shop_scope").ifBlank {payload.optString("posting_shop")}
        if(!scope.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")))return null
        val revision=read(scope).getLong("revision")
        return if(revision>0 && ad.optJSONObject("studio")?.optLong("revision",-1)!=revision)
            "Ad Studio settings changed; this saved ad needs fresh preparation before publication" else null
    }
    class Paused(message:String):IllegalStateException(message)
    companion object {private val lock=Any()}
}
