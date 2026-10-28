package co.sanaa.agent.core.knowledge

import android.content.Context
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.work.WorkKind
import org.json.JSONArray
import org.json.JSONObject

/** Recorded outcomes, not eligibility coverage, causes, correct answers or verified learning. */
internal class LearningOutcomeReview(private val context:Context) {
    fun read(scope:String,now:Long):JSONObject {
        require(scope.isNotBlank() && now>0)
        val consent=LearningObservationConsent(context)
        check(consent.snapshot(scope,now)!=null) { "LEARNING_CONSENT_REQUIRED" }
        return synchronized(LearningObservationConsent.lock) {
            check(consent.snapshot(scope,now)!=null)
            LearningDatabase(context).use { db ->
                val sql=db.readableDatabase
                val count=sql.rawQuery("SELECT COUNT(*) FROM scoped_learning_observations",null).use { it.moveToFirst();it.getInt(0) }
                check(count<=50000) { "LEARNING_REVIEW_CAPACITY" }
                val salt=context.getSharedPreferences("learning_observation_identity",0).getString("salt",null)
                check(!salt.isNullOrBlank() || count==0) { "LEARNING_IDENTITY_UNAVAILABLE" }
                val scopeHash=salt?.let { ContentHashing.hash("$it:$scope") }.orEmpty()
                check(!sql.rawQuery("SELECT 1 FROM scoped_learning_observations WHERE scope_id=? AND at>? LIMIT 1",arrayOf(scopeHash,now.toString())).use { it.moveToFirst() }) { "LEARNING_CLOCK_UNCERTAIN" }
                val since=(now-7*86_400_000L).coerceAtLeast(1)
                val latest=linkedMapOf<String,Pair<String,String>>()
                val sources=ScopedLearningIntake.V2_SOURCES.toList()
                val args=arrayOf(scopeHash,since.toString(),now.toString())+sources.toTypedArray()
                sql.rawQuery("SELECT work_id,kind,outcome FROM scoped_learning_observations WHERE scope_id=? AND at>=? AND at<=? AND source IN (${sources.joinToString(",") { "?" }}) ORDER BY at DESC,rowid DESC",args).use { rows ->
                    while(rows.moveToNext()) {
                        val work=rows.getString(0);val kind=rows.getString(1);val outcome=rows.getString(2)
                        check(work.matches(Regex("[a-f0-9]{64}")) && runCatching { WorkKind.valueOf(kind) }.isSuccess && outcome in OUTCOMES) { "LEARNING_ROW_UNAVAILABLE" }
                        latest.putIfAbsent(work,kind to outcome)
                    }
                }
                val perKind=JSONArray()
                latest.values.groupBy { it.first }.toSortedMap().forEach { (kind,values) ->
                    val row=JSONObject().put("kind",kind).put("recorded_work",values.size)
                    OUTCOMES.forEach { outcome -> row.put(outcome.lowercase(),values.count { it.second==outcome }) }
                    perKind.put(row)
                }
                JSONObject().put("mode","LOCAL_RECORDED_OUTCOMES_ONLY").put("since",since).put("until",now)
                    .put("recorded_work",latest.size).put("by_kind",perKind)
                    .put("coverage","UNKNOWN").put("production_score",JSONObject.NULL)
                    .put("independent_quality_reviews",JSONObject.NULL).put("quality_review_status","NOT_CONNECTED")
                    .put("causes_verified",false).put("automatic_changes",false)
            }
        }
    }
    companion object { private val OUTCOMES=listOf("VERIFIED","FAILED","UNCERTAIN","BLOCKED","UNKNOWN") }
}
