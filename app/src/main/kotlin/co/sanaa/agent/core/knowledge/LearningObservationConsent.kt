package co.sanaa.agent.core.knowledge

import android.content.Context

/** Receipt observations only. This grants no model processing, quality label or action authority. */
internal class LearningObservationConsent(context:Context) {
    private val prefs=context.getSharedPreferences("learning_observation_consent",Context.MODE_PRIVATE)
    data class Snapshot(val scope:String,val generation:Int,val approvedAt:Long,val until:Long)
    fun generation():Int=prefs.getInt("generation",0).also { check(it in 0 until Int.MAX_VALUE) }
    fun grant(scope:String,expectedGeneration:Int,now:Long,days:Int=7)=synchronized(lock) {
        require(scope.isNotBlank() && scope.length<=160 && now>0 && days in 1..7)
        check(generation()==expectedGeneration) { "LEARNING_CONSENT_CHANGED" }
        check(prefs.edit().putInt("generation",expectedGeneration+1).putString("scope",scope)
            .putString("revision",REVISION).putString("purpose",PURPOSE).putLong("approved_at",now)
            .putLong("expires_at",Math.addExact(now,days*86_400_000L)).putBoolean("enabled",true).commit()) { "LEARNING_CONSENT_SAVE_FAILED" }
    }
    fun revoke()=synchronized(lock) {
        check(prefs.edit().putInt("generation",generation()+1).putBoolean("enabled",false).putLong("expires_at",0).commit()) { "LEARNING_REVOKE_FAILED" }
    }
    fun snapshot(scope:String,now:Long):Snapshot?=synchronized(lock) {
        if(scope.isBlank())return@synchronized null
        runCatching {
            val gen=generation();val start=prefs.getLong("approved_at",0);val until=prefs.getLong("expires_at",0)
            if(!prefs.getBoolean("enabled",false) || gen<=0 || prefs.getString("scope",null)!=scope ||
                prefs.getString("purpose",null)!=PURPOSE || prefs.getString("revision",null)!=REVISION ||
                start !in 1..now || until<=now || until-start !in 1..7*86_400_000L)null
            else Snapshot(scope,gen,start,until)
        }.getOrNull()
    }
    fun globallyEnabled():Boolean=prefs.getBoolean("enabled",false)
    companion object {
        internal val lock=Any()
        const val REVISION="receipt_observation_v2"
        const val PURPOSE="LOCAL_CANONICAL_RECEIPT_OBSERVATIONS"
    }
}
