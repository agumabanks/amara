package co.sanaa.agent.core.knowledge

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.WorkStatus
import co.sanaa.agent.core.work.FailureClass
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class LearningDiagnosticEvidenceTest {
    private lateinit var context:Context
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext();context.deleteDatabase("amara_learning.db")
        for(name in listOf("learning_observation_consent","learning_observation_identity"))context.getSharedPreferences(name,0).edit().clear().commit()
    }
    private fun enable() { val c=LearningObservationConsent(context);c.grant("22:7",c.generation(),1000) }
    private fun receipt(key:String)=SideEffectTransaction(key,CapabilityIds.REPLY_WHATSAPP,"private-target","c".repeat(64),null,SideEffectState.FAILED,100,200,"private-proof")
    private fun input(attempt:Int=0)=LearningDiagnosticMetadata.Input(WorkStatus.FAILED,FailureClass.UI_MISMATCH,attempt)
    @Test fun reportedCodesSurviveReopenWithoutBecomingVerifiedCausesOrRawText() {
        enable();LearningDatabase(context).use { db ->
            assertEquals(ScopedLearningIntake.Result.RECORDED,ScopedLearningIntake(context,db).record("22:7","work","WA_REPLY_INBOUND",1000,input()) { receipt("work") })
        }
        val report=LearningOutcomeReview(context).read("22:7",1001,true)
        val evidence=report.getJSONArray("evidence").getJSONObject(0)
        assertEquals("UI_MISMATCH",evidence.getJSONObject("diagnostic").getString("reported_failure_class"))
        assertFalse(evidence.getJSONObject("diagnostic").getBoolean("cause_verified"))
        assertTrue(evidence.getJSONObject("diagnostic").isNull("model_version"))
        assertTrue(evidence.getString("evidence_id").matches(Regex("[a-f0-9]{64}")))
        assertFalse(report.toString().contains("private-target"));assertFalse(report.toString().contains("private-proof"))
        assertEquals(1,report.getJSONArray("by_kind").getJSONObject(0).getJSONObject("reported_failure_codes").getInt("UI_MISMATCH"))
        assertFalse(LearningOutcomeReview(context).read("22:7",1001).has("evidence"))
    }
    @Test fun attemptsAppendHistoryButDoNotInflateWorkAndSnapshotIsBoundedStable() {
        enable();LearningDatabase(context).use { db ->
            val intake=ScopedLearningIntake(context,db)
            assertEquals(ScopedLearningIntake.Result.RECORDED,intake.record("22:7","work","WA_REPLY_INBOUND",1000,input()) { receipt("work") })
            assertEquals(ScopedLearningIntake.Result.DUPLICATE,intake.record("22:7","work","WA_REPLY_INBOUND",1001,input()) { receipt("work") })
            assertEquals(ScopedLearningIntake.Result.RECORDED,intake.record("22:7","work","WA_REPLY_INBOUND",1002,input(1)) { receipt("work") })
            for(i in 1..12)intake.record("22:7","work-$i","WA_REPLY_INBOUND",1003,input()) { receipt("work-$i") }
            db.readableDatabase.rawQuery("SELECT COUNT(*) FROM scoped_learning_observations",null).use { assertTrue(it.moveToFirst());assertEquals(14,it.getInt(0)) }
        }
        val a=LearningOutcomeReview(context).read("22:7",1004,true)
        val b=LearningOutcomeReview(context).read("22:7",1005,true)
        assertEquals(13,a.getInt("recorded_work"));assertEquals(10,a.getJSONArray("evidence").length())
        assertEquals(a.getString("snapshot_hash"),b.getString("snapshot_hash"))
        assertThrows(IllegalArgumentException::class.java) { LearningOutcomeReview(context).read("22:7",1004,true,21) }
    }
    @Test fun recentSuccessesDoNotHideReviewableCasesFromInvestigation() {
        enable();LearningDatabase(context).use { db ->
            val intake=ScopedLearningIntake(context,db)
            intake.record("22:7","incident","WA_REPLY_INBOUND",1000,input()) { receipt("incident") }
            for(i in 1..12)intake.record("22:7","success-$i","WA_REPLY_INBOUND",1001+i.toLong(),
                LearningDiagnosticMetadata.Input(WorkStatus.DONE,null,0)) {
                receipt("success-$i").copy(state=SideEffectState.VERIFIED)
            }
        }
        val normal=LearningOutcomeReview(context).read("22:7",1100,true)
        val selected=LearningOutcomeReview(context).read("22:7",1100,true,10,true)
        assertEquals(13,selected.getInt("recorded_work"));assertEquals(10,normal.getJSONArray("evidence").length())
        assertEquals(1,selected.getJSONArray("evidence").length())
        assertEquals("UI_MISMATCH",selected.getJSONArray("evidence").getJSONObject(0).getJSONObject("diagnostic").getString("reported_failure_class"))
    }
    @Test fun malformedOrPromotedMetadataCannotEnterAReview() {
        val valid=LearningDiagnosticMetadata.encode(input())
        for(bad in listOf(JSONObject(valid.toString()).put("cause_verified",true),JSONObject(valid.toString()).put("model_version","guessed"),
            JSONObject(valid.toString()).put("reported_failure_class","DISABLE_SAFETY"),JSONObject(valid.toString()).put("attempt",-1),
            JSONObject(valid.toString()).put("private_error","private-customer-message")))
            assertThrows(Exception::class.java) { LearningDiagnosticMetadata.decode(bad.toString()) }
        val inconsistent=LearningDiagnosticMetadata.decode(LearningDiagnosticMetadata.encode(
            LearningDiagnosticMetadata.Input(WorkStatus.DONE,FailureClass.POLICY_BLOCKED,0)).toString())
        assertFalse(inconsistent.getBoolean("consistent_report"));assertFalse(inconsistent.getBoolean("cause_verified"))
        enable();LearningDatabase(context).use { db ->
            assertEquals(ScopedLearningIntake.Result.INVALID,ScopedLearningIntake(context,db).record("22:7","work","WA_REPLY_INBOUND",1000,input(-1)) { error("must not read") })
        }
    }
    @Test fun v3ToV4PreservesHistoricalRecordsAndRequiresRenewedConsent() {
        val salt=java.util.UUID.randomUUID().toString();context.getSharedPreferences("learning_observation_identity",0).edit().putString("salt",salt).commit()
        context.openOrCreateDatabase("amara_learning.db",0,null).use { db ->
            db.execSQL("CREATE TABLE action_log(id INTEGER PRIMARY KEY,details TEXT)");db.execSQL("INSERT INTO action_log VALUES(1,'old action retained')")
            db.execSQL("CREATE TABLE scoped_learning_observations(id TEXT PRIMARY KEY,scope_id TEXT,work_id TEXT,kind TEXT,outcome TEXT,source TEXT,receipt_id TEXT,proof_hash TEXT,at INTEGER,build INTEGER)")
            db.execSQL("INSERT INTO scoped_learning_observations VALUES(?,?,?,?,?,?,?,?,?,?)",arrayOf("a".repeat(64),ContentHashing.hash("$salt:22:7"),"b".repeat(64),"WA_REPLY_INBOUND","FAILED","CAPABILITY_MATCHED_RECEIPT_V2","c".repeat(64),"d".repeat(64),500,312))
            db.version=3
        }
        val prefs=context.getSharedPreferences("learning_observation_consent",0)
        prefs.edit().putBoolean("enabled",true).putString("scope","22:7").putString("purpose",LearningObservationConsent.PURPOSE)
            .putString("revision","receipt_observation_v2").putInt("generation",1).putLong("approved_at",1).putLong("expires_at",10000).commit()
        LearningDatabase(context).use { db ->
            assertEquals(4,db.readableDatabase.version)
            db.readableDatabase.rawQuery("SELECT metadata_json FROM scoped_learning_observations",null).use { assertTrue(it.moveToFirst());assertEquals("{}",it.getString(0)) }
            db.readableDatabase.rawQuery("SELECT details FROM action_log",null).use { assertTrue(it.moveToFirst());assertEquals("old action retained",it.getString(0)) }
            assertEquals(ScopedLearningIntake.Result.DISABLED,ScopedLearningIntake(context,db).record("22:7","new","WA_REPLY_INBOUND",1000,input()) { error("must not read") })
        }
        enable();val evidence=LearningOutcomeReview(context).read("22:7",1000,true).getJSONArray("evidence").getJSONObject(0)
        assertFalse(evidence.getJSONObject("diagnostic").getBoolean("recorded"))
        assertFalse(evidence.getJSONObject("diagnostic").getBoolean("cause_verified"))
    }
    @Test fun corruptStoredMetadataIsUnavailableAndHistoryIsNotErased() {
        enable();LearningDatabase(context).use { db ->
            ScopedLearningIntake(context,db).record("22:7","work","WA_REPLY_INBOUND",1000,input()) { receipt("work") }
            db.writableDatabase.execSQL("UPDATE scoped_learning_observations SET metadata_json='invalid'")
        }
        assertThrows(Exception::class.java) { LearningOutcomeReview(context).read("22:7",1001,true) }
        LearningDatabase(context).use { db -> db.readableDatabase.rawQuery("SELECT COUNT(*) FROM scoped_learning_observations",null).use { assertTrue(it.moveToFirst());assertEquals(1,it.getInt(0)) } }
    }
    @Test fun stopDoesNotWaitForAStalledReceiptReadAndNoRowIsAddedAfterStop() {
        enable();val entered=java.util.concurrent.CountDownLatch(1);val release=java.util.concurrent.CountDownLatch(1)
        val pool=java.util.concurrent.Executors.newFixedThreadPool(2)
        LearningDatabase(context).use { db ->
            try {
                val record=pool.submit<ScopedLearningIntake.Result> {
                    ScopedLearningIntake(context,db).record("22:7","work","WA_REPLY_INBOUND",1000,input()) {
                        entered.countDown();check(release.await(5,java.util.concurrent.TimeUnit.SECONDS));receipt("work")
                    }
                }
                assertTrue(entered.await(3,java.util.concurrent.TimeUnit.SECONDS))
                val stop=pool.submit<Boolean> { LearningObservationConsent(context).revoke();true }
                assertTrue(stop.get(3,java.util.concurrent.TimeUnit.SECONDS))
                release.countDown();assertEquals(ScopedLearningIntake.Result.DISABLED,record.get(3,java.util.concurrent.TimeUnit.SECONDS))
                db.readableDatabase.rawQuery("SELECT COUNT(*) FROM scoped_learning_observations",null).use { assertTrue(it.moveToFirst());assertEquals(0,it.getInt(0)) }
            } finally { release.countDown();pool.shutdownNow() }
        }
    }
    @Test fun reviewRechecksRevocationBeforeReturningAnEvidenceSnapshot() {
        enable();LearningDatabase(context).use { db -> ScopedLearningIntake(context,db).record("22:7","work","WA_REPLY_INBOUND",1000,input()) { receipt("work") } }
        var calls=0
        val review=LearningOutcomeReview(context) { if(calls++>0)LearningObservationConsent(context).revoke();0L }
        assertThrows(IllegalStateException::class.java) { review.read("22:7",1001,true) }
    }
    @Test fun fullCapacityReviewKeepsOnlyBoundedEvidenceAndReportsAllRecordedWork() {
        enable();val salt=java.util.UUID.randomUUID().toString()
        context.getSharedPreferences("learning_observation_identity",0).edit().putString("salt",salt).commit()
        LearningDatabase(context).use { db ->
            db.writableDatabase.execSQL("""WITH RECURSIVE n(x) AS (SELECT 1 UNION ALL SELECT x+1 FROM n WHERE x<50000)
                INSERT INTO scoped_learning_observations(id,scope_id,work_id,kind,outcome,source,receipt_id,proof_hash,at,build,metadata_json)
                SELECT printf('%064x',x),?,printf('%064x',x),'WA_REPLY_INBOUND','FAILED','CAPABILITY_MATCHED_RECEIPT_V2',printf('%064x',x),'',1000,312,? FROM n""",
                arrayOf(ContentHashing.hash("$salt:22:7"),LearningDiagnosticMetadata.encode(input()).toString()))
        }
        val report=LearningOutcomeReview(context).read("22:7",1001,true,2)
        assertEquals(50000,report.getInt("recorded_work"));assertEquals(2,report.getJSONArray("evidence").length())
        assertEquals(50000,report.getJSONArray("by_kind").getJSONObject(0).getJSONObject("reported_failure_codes").getInt("UI_MISMATCH"))
        assertTrue(report.toString().length<10000)
    }

}
