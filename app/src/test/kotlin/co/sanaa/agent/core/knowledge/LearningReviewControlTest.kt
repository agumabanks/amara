package co.sanaa.agent.core.knowledge

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class LearningReviewControlTest {
    private lateinit var context:Context
    private var now=1000L
    private var shop=TerminalShopIdentity(22,7,"Business A",10000,"synthetic-not-a-signature")
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext();context.deleteDatabase("amara_learning.db")
        for(name in listOf("learning_observation_consent","learning_observation_identity"))context.getSharedPreferences(name,0).edit().clear().commit()
    }
    private fun service()=LearningReviewService(context,{ shop },{ now })
    private fun receipt(key:String="work",state:SideEffectState=SideEffectState.VERIFIED)=SideEffectTransaction(key,CapabilityIds.REPLY_WHATSAPP,"private-target","c".repeat(64),null,state,100,200,"private-proof")
    private fun enable(scope:String="22:7") { val consent=LearningObservationConsent(context);consent.grant(scope,consent.generation(),now) }
    @Test fun openingCannotEnableAndOldUnreviewedPreferencesDoNotGrantCollection() {
        assertFalse(service().status().getBoolean("enabled"))
        context.getSharedPreferences("learning_observation_consent",0).edit().putBoolean("enabled",true).putString("scope","22:7").putString("revision","old").putLong("expires_at",10000).commit()
        LearningDatabase(context).use { db ->
            assertEquals(ScopedLearningIntake.Result.DISABLED,ScopedLearningIntake(context,db).record("22:7","work","WA_REPLY_INBOUND",now) { error("must not read") })
        }
    }
    @Test fun exactSignedAdapterContextAndGenerationAreRecheckedAfterApproval() {
        val s=service();val p=s.prepare();s.stop()
        assertThrows(IllegalStateException::class.java) { s.allow(p) }
        val fresh=s.prepare();shop=shop.copy(shopId=8)
        assertThrows(IllegalStateException::class.java) { s.allow(fresh) }
        assertFalse(s.status().getBoolean("enabled"))
    }
    @Test fun revocationWorksWithoutIdentityProviderOrNetworkAndKeepsHistory() {
        enable();LearningDatabase(context).use { db -> ScopedLearningIntake(context,db).record("22:7","work","WA_REPLY_INBOUND",now) { receipt() } }
        val unavailable=LearningReviewService(context,{ error("provider unavailable") },{ now })
        assertFalse(unavailable.status().getBoolean("businessVerified"));assertTrue(unavailable.stop().getBoolean("stopped"))
        LearningDatabase(context).use { db ->
            db.readableDatabase.rawQuery("SELECT COUNT(*) FROM scoped_learning_observations",null).use { assertTrue(it.moveToFirst());assertEquals(1,it.getInt(0)) }
            assertEquals(ScopedLearningIntake.Result.DISABLED,ScopedLearningIntake(context,db).record("22:7","another","WA_REPLY_INBOUND",now) { error("must not read") })
        }
    }
    @Test fun consentExpiryClockRollbackAndDurationAreBounded() {
        val consent=LearningObservationConsent(context);enable()
        assertNotNull(consent.snapshot("22:7",now));assertNull(consent.snapshot("other",now));assertNull(consent.snapshot("22:7",now-1))
        assertNull(consent.snapshot("22:7",now+7*86_400_000L))
        assertThrows(IllegalArgumentException::class.java) { consent.grant("22:7",consent.generation(),now,8) }
    }
    @Test fun reentrantStopAndDeadlineExpiryDuringReceiptReadPreventInsertion() {
        val consent=LearningObservationConsent(context);enable()
        LearningDatabase(context).use { db ->
            assertEquals(ScopedLearningIntake.Result.DISABLED,ScopedLearningIntake(context,db).record("22:7","work","WA_REPLY_INBOUND",now) { consent.revoke();receipt() })
            enable();context.getSharedPreferences("learning_observation_consent",0).edit().putLong("expires_at",now+1).commit()
            var tick=0L
            assertEquals(ScopedLearningIntake.Result.DISABLED,ScopedLearningIntake(context,db) { (tick++ * 2) }.record("22:7","work","WA_REPLY_INBOUND",now) { receipt() })
            db.readableDatabase.rawQuery("SELECT COUNT(*) FROM scoped_learning_observations",null).use { assertTrue(it.moveToFirst());assertEquals(0,it.getInt(0)) }
        }
    }
    @Test fun reviewUsesLatestV2PerWorkAndNeverClaimsQualityOrCoverage() {
        enable()
        LearningDatabase(context).use { db ->
            val intake=ScopedLearningIntake(context,db)
            intake.record("22:7","work","WA_REPLY_INBOUND",now) { receipt(state=SideEffectState.UNCERTAIN) }
            now++;intake.record("22:7","work","WA_REPLY_INBOUND",now) { receipt().copy(updatedAt=201) }
            db.writableDatabase.execSQL("INSERT INTO scoped_learning_observations(id,scope_id,work_id,kind,outcome,source,receipt_id,proof_hash,at,build) SELECT 'legacy-fixture',scope_id,work_id,kind,'UNKNOWN','CANONICAL_RECEIPT',receipt_id,proof_hash,at,build FROM scoped_learning_observations LIMIT 1")
        }
        val report=LearningOutcomeReview(context).read("22:7",now)
        assertEquals(1,report.getInt("recorded_work"));assertEquals(1,report.getJSONArray("by_kind").getJSONObject(0).getInt("verified"))
        assertEquals("UNKNOWN",report.getString("coverage"));assertTrue(report.isNull("production_score"))
        assertTrue(report.isNull("independent_quality_reviews"));assertEquals("NOT_CONNECTED",report.getString("quality_review_status"));assertFalse(report.getBoolean("automatic_changes"));assertFalse(report.getBoolean("causes_verified"))
    }
    @Test fun reviewSeparatesBusinessesWithTheSameWorkKey() {
        enable();LearningDatabase(context).use { db -> ScopedLearningIntake(context,db).record("22:7","work","WA_REPLY_INBOUND",now) { receipt() } }
        LearningObservationConsent(context).revoke();enable("22:8")
        LearningDatabase(context).use { db -> ScopedLearningIntake(context,db).record("22:8","work","WA_REPLY_INBOUND",now) { receipt(state=SideEffectState.FAILED) } }
        val report=LearningOutcomeReview(context).read("22:8",now)
        assertEquals(1,report.getInt("recorded_work"));assertEquals(1,report.getJSONArray("by_kind").getJSONObject(0).getInt("failed"))
        assertEquals(0,report.getJSONArray("by_kind").getJSONObject(0).getInt("verified"))
        assertThrows(IllegalStateException::class.java) { LearningOutcomeReview(context).read("22:7",now) }
    }
    @Test fun missingSaltAndFutureRowsProduceUnavailableNotZero() {
        enable();LearningDatabase(context).use { db -> ScopedLearningIntake(context,db).record("22:7","work","WA_REPLY_INBOUND",now) { receipt() } }
        LearningDatabase(context).use { it.writableDatabase.execSQL("UPDATE scoped_learning_observations SET at=?",arrayOf(now+1)) }
        assertTrue(service().status().getBoolean("reviewUnavailable"));assertFalse(service().status().has("report"))
        LearningDatabase(context).use { it.writableDatabase.execSQL("UPDATE scoped_learning_observations SET at=?",arrayOf(now)) }
        context.getSharedPreferences("learning_observation_identity",0).edit().clear().commit()
        assertTrue(service().status().getBoolean("reviewUnavailable"))
        LearningDatabase(context).use { db ->
            assertThrows(IllegalStateException::class.java) { ScopedLearningIntake(context,db).record("22:7","new-work","WA_REPLY_INBOUND",now) { receipt(key="new-work") } }
            assertFalse(context.getSharedPreferences("learning_observation_identity",0).contains("salt"))
            db.readableDatabase.rawQuery("SELECT COUNT(*) FROM scoped_learning_observations",null).use { assertTrue(it.moveToFirst());assertEquals(1,it.getInt(0)) }
        }
    }
    @Test fun successfullyEmptyReviewIsStillNotAProductionScore() {
        val s=service();val status=s.allow(s.prepare());assertTrue(status.getBoolean("enabled"))
        assertEquals(0,status.getJSONObject("report").getInt("recorded_work"));assertTrue(status.isNull("production_score"))
    }
}
