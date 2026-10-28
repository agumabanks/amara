package co.sanaa.agent.core.knowledge

import android.content.Context
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.work.WorkKind
import org.json.JSONArray
import org.json.JSONObject

/** Recorded outcomes, not eligibility coverage, causes, correct answers or verified learning. */
internal class LearningOutcomeReview(private val context:Context,
    private val elapsed:()->Long=android.os.SystemClock::elapsedRealtime) {
    private class Totals {
        var work=0;var diagnostics=0
        val outcomes=linkedMapOf<String,Int>();val codes=linkedMapOf<String,Int>()
    }
    fun read(scope:String,now:Long,includeEvidence:Boolean=false,evidenceLimit:Int=10,reviewCasesOnly:Boolean=false):JSONObject {
        require(scope.isNotBlank() && now>0 && evidenceLimit in 1..20)
        val started=elapsed();val consent=LearningObservationConsent(context)
        val accepted=consent.snapshot(scope,now) ?: error("LEARNING_CONSENT_REQUIRED")
        // No consent lock is held while scanning. Stop remains independent of a long read.
        val report=synchronized(ScopedLearningIntake.storageLock) {
            LearningDatabase(context).use { db ->
                val sql=db.readableDatabase
                val count=sql.rawQuery("SELECT COUNT(*) FROM scoped_learning_observations",null).use { it.moveToFirst();it.getInt(0) }
                check(count<=50000) { "LEARNING_REVIEW_CAPACITY" }
                val salt=context.getSharedPreferences("learning_observation_identity",0).getString("salt",null)
                check(!salt.isNullOrBlank() || count==0) { "LEARNING_IDENTITY_UNAVAILABLE" }
                val scopeHash=salt?.let { ContentHashing.hash("$it:$scope") }.orEmpty()
                check(!sql.rawQuery("SELECT 1 FROM scoped_learning_observations WHERE scope_id=? AND at>? LIMIT 1",arrayOf(scopeHash,now.toString())).use { it.moveToFirst() }) { "LEARNING_CLOCK_UNCERTAIN" }
                val since=(now-7*86_400_000L).coerceAtLeast(1)
                val seen=hashSetOf<String>();val totals=sortedMapOf<String,Totals>();val evidence=JSONArray()
                val sources=ScopedLearningIntake.V2_SOURCES.toList()
                val args=arrayOf(scopeHash,since.toString(),now.toString())+sources.toTypedArray()
                sql.rawQuery("SELECT work_id,kind,outcome,id,receipt_id,proof_hash,at,build,metadata_json,source FROM scoped_learning_observations WHERE scope_id=? AND at>=? AND at<=? AND source IN (${sources.joinToString(",") { "?" }}) ORDER BY at DESC,rowid DESC",args).use { rows ->
                    while(rows.moveToNext()) {
                        val work=rows.getString(0);val kind=rows.getString(1);val outcome=rows.getString(2)
                        check(work.matches(HASH) && runCatching { WorkKind.valueOf(kind) }.isSuccess && outcome in OUTCOMES) { "LEARNING_ROW_UNAVAILABLE" }
                        val id=rows.getString(3);val receipt=rows.getString(4);val proof=rows.getString(5)
                        check(id.matches(HASH) && (receipt.isEmpty() || receipt.matches(HASH)) &&
                            (proof.isEmpty() || proof.matches(HASH)) && rows.getInt(7)>0) { "LEARNING_EVIDENCE_UNAVAILABLE" }
                        val diagnostic=LearningDiagnosticMetadata.decode(rows.getString(8))
                        if(!seen.add(work))continue
                        val total=totals.getOrPut(kind) { Totals() };total.work++
                        total.outcomes[outcome]=(total.outcomes[outcome] ?: 0)+1
                        if(diagnostic.optBoolean("recorded")) {
                            total.diagnostics++
                            if(!diagnostic.isNull("reported_failure_class")) {
                                val code=diagnostic.getString("reported_failure_class");total.codes[code]=(total.codes[code] ?: 0)+1
                            }
                        }
                        // Allocate full evidence objects only for the explicitly requested bounded sample.
                        if(includeEvidence && evidence.length()<evidenceLimit && (!reviewCasesOnly || outcome!="VERIFIED" ||
                            (diagnostic.optBoolean("recorded") && !diagnostic.isNull("reported_failure_class"))))evidence.put(JSONObject()
                            .put("evidence_id",id).put("work_id",work).put("kind",kind).put("outcome",outcome)
                            .put("receipt_ref",if(receipt.isEmpty())JSONObject.NULL else receipt)
                            .put("proof_hash",if(proof.isEmpty())JSONObject.NULL else proof)
                            .put("observed_at",rows.getLong(6)).put("build",rows.getInt(7)).put("diagnostic",diagnostic)
                            .put("receipt_binding",rows.getString(9)))
                    }
                }
                val perKind=JSONArray()
                totals.forEach { (kind,total) ->
                    val row=JSONObject().put("kind",kind).put("recorded_work",total.work)
                    OUTCOMES.forEach { row.put(it.lowercase(),total.outcomes[it] ?: 0) }
                    row.put("reported_failure_codes",JSONObject(total.codes.toMap())).put("diagnostic_records",total.diagnostics)
                    perKind.put(row)
                }
                JSONObject().put("mode","LOCAL_RECORDED_OUTCOMES_ONLY").put("since",since).put("until",now)
                    .put("recorded_work",seen.size).put("by_kind",perKind).put("coverage","UNKNOWN")
                    .put("production_score",JSONObject.NULL).put("independent_quality_reviews",JSONObject.NULL)
                    .put("quality_review_status","NOT_CONNECTED").put("causes_verified",false).put("automatic_changes",false)
                    .also { if(includeEvidence)it.put("evidence",evidence).put("snapshot_hash",ContentHashing.hash(evidence.toString())).put("sample_limit",evidenceLimit).put("evidence_selection",if(reviewCasesOnly)"REVIEW_CASES_ONLY" else "LATEST_WORK") }
            }
        }
        val duration=elapsed()-started
        check(duration>=0 && consent.snapshot(scope,Math.addExact(now,duration))==accepted) { "LEARNING_CONSENT_CHANGED" }
        return report
    }
    companion object {
        private val HASH=Regex("[a-f0-9]{64}")
        private val OUTCOMES=listOf("VERIFIED","FAILED","UNCERTAIN","BLOCKED","UNKNOWN")
    }
}
