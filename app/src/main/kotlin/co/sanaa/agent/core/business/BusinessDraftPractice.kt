package co.sanaa.agent.core.business

import android.content.Context
import co.sanaa.agent.core.SalesPilotLedger
import org.json.JSONObject
import java.util.UUID

/** Separate opt-in local practice data; never a real pilot certificate or model-processing grant. */
internal class BusinessDraftPractice(private val context:Context,
    private val revision:(String)->Int?={ BusinessProfileStore(context).read(it)?.getInt("revision") },
    private val clock:()->Long=System::currentTimeMillis) {
    private val prefs=context.getSharedPreferences("pilot_measurement_consent",Context.MODE_PRIVATE)
    private fun checkId(id:String) { require(UUID.fromString(id).toString()==id) }
    fun generation(id:String):Int { checkId(id);return prefs.getInt("draft_generation:$id",0).also { check(it in 0 until Int.MAX_VALUE) } }
    fun grant(id:String,profile:Int,expectedGeneration:Int,days:Int)=synchronized(lock) {
        require(days in 1..7 && profile>0)
        check(revision(id)==profile && generation(id)==expectedGeneration) { "PRACTICE_SCOPE_CHANGED" }
        val now=clock();require(now>0)
        check(prefs.edit().putInt("draft_generation:$id",expectedGeneration+1).putInt("draft_profile:$id",profile)
            .putLong("draft_start:$id",now).putLong("draft_until:$id",Math.addExact(now,days*86_400_000L))
            .putBoolean("draft_enabled:$id",true).commit()) { "PRACTICE_CONSENT_SAVE_FAILED" }
    }
    fun revoke(id:String)=synchronized(lock) {
        val next=generation(id)+1
        check(prefs.edit().putInt("draft_generation:$id",next).putBoolean("draft_enabled:$id",false)
            .putLong("draft_until:$id",0).commit()) { "PRACTICE_REVOKE_FAILED" }
    }
    fun enabled(id:String,profile:Int):Boolean=runCatching {
        checkId(id);val now=clock()
        prefs.getBoolean("draft_enabled:$id",false) && prefs.getInt("draft_profile:$id",0)==profile &&
            revision(id)==profile && prefs.getLong("draft_start:$id",0) in 1..now && prefs.getLong("draft_until:$id",0)>now
    }.getOrDefault(false)
    class Opened(val opportunity:String,val businessId:String,val profile:Int,val consentGeneration:Int,val requestKey:String)
    fun begin(id:String,profile:Int,requestKey:String):Opened?=synchronized(lock) {
        require(UUID.fromString(requestKey).toString()==requestKey)
        if(!enabled(id,profile))return@synchronized null
        runCatching {
            val gen=generation(id)
            SalesPilotLedger(context).use { ledger ->
                val opportunity=ledger.draftPracticeOpportunity(scope(id,profile),requestKey,clock())
                ledger.event(opportunity,"ELIGIBLE","OWNER_REQUEST",clock(),certainty="NOT_APPLICABLE")
                Opened(opportunity,id,profile,gen,requestKey)
            }
        }.getOrElse { unavailable(id);null }
    }
    fun event(opened:Opened?,kind:String,outcome:String,reason:String="",artifact:Long?=null)=synchronized(lock) {
        require(kind in setOf("ATTEMPTED","ADMITTED","BLOCKED","FAILED","UNCERTAIN"))
        require(artifact==null || artifact>0)
        if(opened==null)return@synchronized
        runCatching {
            if(!enabled(opened.businessId,opened.profile) || generation(opened.businessId)!=opened.consentGeneration)return@runCatching
            SalesPilotLedger(context).use { ledger -> ledger.event(opened.opportunity,kind,outcome,clock(),
                attemptId=opened.requestKey,certainty="UNKNOWN",reasonCode=reason,
                evidenceRef=artifact?.let { "artifact:$it" }.orEmpty()) }
        }.onFailure { unavailable(opened.businessId) }
    }
    fun status(id:String,profile:Int):JSONObject {
        checkId(id)
        val matches=runCatching { revision(id)==profile }.getOrDefault(false)
        val active=enabled(id,profile)
        val state=JSONObject().put("mode","PRACTICE_ONLY").put("enabled",active)
            .put("recording_status",if(active && prefs.getBoolean("draft_unavailable:$id",false))"UNAVAILABLE" else if(active)"ACTIVE" else "NOT_ENABLED")
            .put("generation",generation(id)).put("production_score",JSONObject.NULL)
        if(!matches)return state.put("recording_status","UNAVAILABLE").put("reason","PROFILE_CHANGED_RELOAD")
        return runCatching {
            val now=clock()
            val report=SalesPilotLedger(context).use { it.draftPracticeSummary(scope(id,profile),(now-7*86_400_000L).coerceAtLeast(1),now+1) }
            state.put("report",report)
        }.getOrElse { state.put("recording_status","UNAVAILABLE") }
    }
    fun recordingState(id:String,profile:Int)=runCatching {
        if(!enabled(id,profile))"NOT_ENABLED" else if(prefs.getBoolean("draft_unavailable:$id",false))"UNAVAILABLE" else "ACTIVE"
    }.getOrDefault("UNAVAILABLE")
    private fun unavailable(id:String) { runCatching { prefs.edit().putBoolean("draft_unavailable:$id",true).commit() } }
    companion object {
        private val lock=Any()
        internal fun scope(id:String,profile:Int)="draft-practice:$id:profile:$profile"
        fun reason(error:Exception):String=when(error.message) {
            "REVIEWED_FACTS_REQUIRED","BUSINESS_FACTS_MISSING","BUSINESS_FACT_EXPIRED","PROFILE_MISSING","PROFILE_CHANGED_RELOAD" -> "REVIEWED_FACTS_REQUIRED"
            "MODEL_CONSENT_REQUIRED","CONSENT_SCOPE_MISMATCH","MODEL_CONSENT_REVOKED" -> "PROCESSING_NOT_PERMITTED"
            "STALE_OR_REVOKED_MODEL_RESULT" -> "CONTEXT_OR_CONSENT_CHANGED"
            "DRAFT_URL_NOT_ALLOWED","DRAFT_SECRET_SHAPE","DRAFT_UNKNOWN_SOURCE","DRAFT_COPY_INVALID","DRAFT_SCHEMA_INVALID" -> "MODEL_OUTPUT_REJECTED"
            "DRAFT_SAVE_UNCONFIRMED" -> "DRAFT_SAVE_UNCONFIRMED"
            else -> "DRAFT_UNAVAILABLE"
        }
    }
}
