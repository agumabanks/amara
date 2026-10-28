package co.sanaa.agent.core.knowledge

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ScopedLearningIntakeTest {
    private lateinit var context: Context
    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("amara_learning.db")
        context.getSharedPreferences("learning_observation_consent", 0).edit().clear().commit()
    }
    private fun consent(scope: String = "shop1", expires: Long = 10000) {
        context.getSharedPreferences("learning_observation_consent",0).edit().putBoolean("enabled",true)
            .putString("scope",scope).putString("revision",LearningObservationConsent.REVISION)
            .putString("purpose",LearningObservationConsent.PURPOSE).putInt("generation",1).putLong("approved_at",1)
            .putLong("expires_at",expires).commit()
    }
    private fun receipt(state: SideEffectState = SideEffectState.VERIFIED, key: String = "work1", proof: String = "private proof") =
        SideEffectTransaction(key,co.sanaa.agent.core.CapabilityIds.REPLY_WHATSAPP,"private recipient","c".repeat(64),null,state,100,200,proof)
    private fun outcomes(db: LearningDatabase): List<String> = db.readableDatabase.rawQuery(
        "SELECT outcome FROM scoped_learning_observations ORDER BY rowid",null).use { c -> buildList { while(c.moveToNext())add(c.getString(0)) } }

    @Test fun disabledAndExpiredConsentNeverReadAReceipt() {
        LearningDatabase(context).use { db ->
            val intake = ScopedLearningIntake(context,db)
            assertEquals(ScopedLearningIntake.Result.DISABLED,intake.record("shop1","work1","WA_REPLY_INBOUND",1000) { error("must not read") })
            consent(expires=1000)
            assertEquals(ScopedLearningIntake.Result.DISABLED,intake.record("shop1","work1","WA_REPLY_INBOUND",1000) { error("must not read") })
            consent()
            assertEquals(ScopedLearningIntake.Result.DISABLED,intake.record("other","work1","WA_REPLY_INBOUND",1000) { error("must not read") })
            assertTrue(outcomes(db).isEmpty())
        }
    }
    @Test fun missingOrMismatchedReceiptCannotVerifyReportedDone() {
        consent()
        LearningDatabase(context).use { db ->
            val intake = ScopedLearningIntake(context,db)
            intake.record("shop1","done-work","WA_REPLY_INBOUND",1000) { null }
            intake.record("shop1","work1","WA_REPLY_INBOUND",1000) { receipt(key="another-work") }
            assertEquals(listOf("UNKNOWN","UNKNOWN"),outcomes(db))
        }
    }
    @Test fun onlyExactVerifiedReceiptWithProofIsVerified() {
        consent()
        LearningDatabase(context).use { db ->
            val intake = ScopedLearningIntake(context,db)
            intake.record("shop1","work1","WA_REPLY_INBOUND",1000) { receipt() }
            intake.record("shop1","work2","WA_REPLY_INBOUND",1000) { receipt(key="work2",proof="") }
            intake.record("shop1","work3","WA_REPLY_INBOUND",1000) { receipt(SideEffectState.UNCERTAIN,"work3") }
            assertEquals(listOf("VERIFIED","UNCERTAIN","UNCERTAIN"),outcomes(db))
        }
    }
    @Test fun retriesAndReopenDoNotAmplifyAnObservation() {
        consent()
        LearningDatabase(context).use { db ->
            assertEquals(ScopedLearningIntake.Result.RECORDED,ScopedLearningIntake(context,db).record("shop1","work1","WA_REPLY_INBOUND",1000) { receipt() })
        }
        LearningDatabase(context).use { db ->
            assertEquals(ScopedLearningIntake.Result.DUPLICATE,ScopedLearningIntake(context,db).record("shop1","work1","WA_REPLY_INBOUND",2000) { receipt() })
            assertEquals(1,outcomes(db).size)
        }
    }
    @Test fun scopesStaySeparateAndRawIdentityAndProofAreNotStored() {
        consent()
        LearningDatabase(context).use { db ->
            val intake=ScopedLearningIntake(context,db)
            intake.record("shop1","work1","WA_REPLY_INBOUND",1000) { receipt() }
            consent("shop2")
            intake.record("shop2","work1","WA_REPLY_INBOUND",1000) { receipt() }
            db.readableDatabase.rawQuery("SELECT DISTINCT scope_id FROM scoped_learning_observations",null).use { assertEquals(2,it.count) }
            db.readableDatabase.rawQuery("SELECT * FROM scoped_learning_observations",null).use { c ->
                while(c.moveToNext()) for(i in 0 until c.columnCount) {
                    val value=c.getString(i)
                    assertFalse(value.contains("private"));assertFalse(value.contains("shop1"));assertFalse(value.contains("work1"))
                }
            }
        }
    }
    @Test fun fullStorageRefusesNewObservationWithoutDeletingHistory() {
        consent()
        context.getSharedPreferences("learning_observation_identity",0).edit().putString("salt",java.util.UUID.randomUUID().toString()).commit()
        LearningDatabase(context).use { db ->
            db.writableDatabase.execSQL("""WITH RECURSIVE n(x) AS (SELECT 1 UNION ALL SELECT x+1 FROM n WHERE x<50000)
                INSERT INTO scoped_learning_observations(id,scope_id,work_id,kind,outcome,source,receipt_id,proof_hash,at,build)
                SELECT 'fixture'||x,'scope','work','WA_REPLY','UNKNOWN','FIXTURE','','',1000,0 FROM n""")
            assertEquals(ScopedLearningIntake.Result.CAPACITY_BLOCKED,ScopedLearningIntake(context,db).record("shop1","work1","WA_REPLY_INBOUND",1000) { receipt() })
            assertEquals(50000,outcomes(db).size)
        }
    }
    @Test fun unknownKindsCannotCreateLearningEvidence() {
        consent()
        LearningDatabase(context).use { db ->
            assertEquals(ScopedLearningIntake.Result.INVALID,
                ScopedLearningIntake(context,db).record("shop1","work1","DELETE_DATABASE",1000) { error("must not read") })
            assertTrue(outcomes(db).isEmpty())
        }
    }
    @Test fun failedAndUnexecutedReceiptsDoNotBecomeSuccess() {
        consent()
        LearningDatabase(context).use { db ->
            val intake = ScopedLearningIntake(context,db)
            intake.record("shop1","work1","WA_REPLY_INBOUND",1000) { receipt(SideEffectState.FAILED) }
            intake.record("shop1","work2","WA_REPLY_INBOUND",1000) { receipt(SideEffectState.APPROVED,"work2") }
            assertEquals(listOf("FAILED","BLOCKED"),outcomes(db))
        }
    }
    @Test fun v2UpgradePreservesUnscopedHistoryWithoutPromotingIt() {
        context.openOrCreateDatabase("amara_learning.db",0,null).use { db ->
            db.execSQL("CREATE TABLE action_log(id INTEGER PRIMARY KEY,details TEXT)")
            db.execSQL("INSERT INTO action_log VALUES(1,'old retained observation')")
            db.version=2
        }
        LearningDatabase(context).use { db ->
            assertEquals(3,db.readableDatabase.version)
            db.readableDatabase.rawQuery("SELECT details FROM action_log",null).use { c ->
                assertTrue(c.moveToFirst());assertEquals("old retained observation",c.getString(0))
            }
            assertTrue(outcomes(db).isEmpty())
        }
    }
    @Test fun sameKeyWrongCapabilityOrOwnerNotificationCannotVerifyAReply() {
        consent()
        LearningDatabase(context).use { db ->
            val intake=ScopedLearningIntake(context,db)
            intake.record("shop1","work1","WA_REPLY_INBOUND",1000) { receipt().copy(capability=co.sanaa.agent.core.CapabilityIds.POST_YOUTUBE_SHORT) }
            intake.record("shop1","work2","WA_REPLY_INBOUND",1000) { receipt(key="work2").copy(capability=co.sanaa.agent.core.CapabilityIds.NOTIFY_OWNER_WHATSAPP) }
            assertEquals(listOf("UNKNOWN","UNKNOWN"),outcomes(db))
            db.readableDatabase.rawQuery("SELECT source,receipt_id,proof_hash FROM scoped_learning_observations",null).use { c ->
                while(c.moveToNext()) { assertEquals("RECEIPT_CAPABILITY_MISMATCH_V2",c.getString(0));assertEquals("",c.getString(1));assertEquals("",c.getString(2)) }
            }
        }
    }
    @Test fun malformedOrFutureReceiptBindingsRemainUnknownAndProofIsNotRetained() {
        consent()
        LearningDatabase(context).use { db ->
            val invalid=listOf(receipt().copy(target=""),receipt().copy(contentHash="hash"),receipt().copy(createdAt=0),
                receipt().copy(updatedAt=99),receipt().copy(updatedAt=1001))
            invalid.forEachIndexed { i,r -> ScopedLearningIntake(context,db).record("shop1","bad-$i","WA_REPLY_INBOUND",1000) { r.copy(idempotencyKey="bad-$i") } }
            assertTrue(outcomes(db).all { it=="UNKNOWN" })
            db.readableDatabase.rawQuery("SELECT source,proof_hash FROM scoped_learning_observations",null).use { c ->
                while(c.moveToNext()) { assertEquals("INVALID_RECEIPT_BINDING_V2",c.getString(0));assertEquals("",c.getString(1)) }
            }
        }
    }
    @Test fun supportedPublicationIsCapabilityMatchedAndUnsupportedKindsCannotBorrowSuccess() {
        consent()
        LearningDatabase(context).use { db ->
            val intake=ScopedLearningIntake(context,db)
            intake.record("shop1","work1","YOUTUBE_SHORT_PUBLISH",1000) { receipt().copy(capability=co.sanaa.agent.core.CapabilityIds.POST_YOUTUBE_SHORT) }
            intake.record("shop1","work2","INTERNAL_HEALTH_CHECK",1000) { receipt(key="work2") }
            assertEquals(listOf("VERIFIED","UNKNOWN"),outcomes(db))
            db.readableDatabase.rawQuery("SELECT source FROM scoped_learning_observations ORDER BY rowid",null).use { c ->
                assertTrue(c.moveToFirst());assertEquals("CAPABILITY_MATCHED_RECEIPT_V2",c.getString(0))
                assertTrue(c.moveToNext());assertEquals("UNSUPPORTED_RECEIPT_KIND_V2",c.getString(0))
            }
        }
    }
    @Test fun oldLabelsStayUnchangedAndNewLabelVersionDedupesAcrossReopen() {
        consent()
        LearningDatabase(context).use { db ->
            val intake=ScopedLearningIntake(context,db)
            intake.record("shop1","work1","WA_REPLY_INBOUND",1000) { receipt() }
            db.writableDatabase.execSQL("UPDATE scoped_learning_observations SET id='legacy-fixture',source='CANONICAL_RECEIPT'")
        }
        LearningDatabase(context).use { db ->
            val intake=ScopedLearningIntake(context,db)
            assertEquals(ScopedLearningIntake.Result.RECORDED,intake.record("shop1","work1","WA_REPLY_INBOUND",1000) { receipt() })
            assertEquals(ScopedLearningIntake.Result.DUPLICATE,intake.record("shop1","work1","WA_REPLY_INBOUND",2000) { receipt() })
            db.readableDatabase.rawQuery("SELECT source FROM scoped_learning_observations ORDER BY rowid",null).use { c ->
                assertEquals(2,c.count);assertTrue(c.moveToFirst());assertEquals("CANONICAL_RECEIPT",c.getString(0))
                assertTrue(c.moveToNext());assertEquals("CAPABILITY_MATCHED_RECEIPT_V2",c.getString(0))
            }
            db.readableDatabase.rawQuery("SELECT COUNT(DISTINCT work_id) FROM scoped_learning_observations",null).use { c -> assertTrue(c.moveToFirst());assertEquals(1,c.getInt(0)) }
        }
    }

}
