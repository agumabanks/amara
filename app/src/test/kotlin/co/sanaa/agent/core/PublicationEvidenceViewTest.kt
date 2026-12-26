package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@org.robolectric.annotation.Config(sdk=[34])
@RunWith(RobolectricTestRunner::class)
class PublicationEvidenceViewTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private fun tx(key:String="legacy",state:SideEffectState=SideEffectState.UNCERTAIN,created:Long=100)=SideEffectTransaction(key,CapabilityIds.POST_YOUTUBE_SHORT,"@fixture", "content-hash",null,state,created,created+1,"original evidence")
    private fun fresh():PublicationEvidenceView {context.deleteDatabase("publication_reporting.db");return PublicationEvidenceView(context)}
    @Test fun exactAcceptedProofIsReportingOnlyAndRepeatSafe() {
        val original=tx();val snapshot=original.copy();val tuple=PublicationEvidenceView.fingerprint(original);val proof="{\"method\":\"fixture-only\"}"
        fresh().use { v ->
            v.initialize(listOf(original),1000)
            repeat(2) { assertTrue(v.refresh(listOf(original),mapOf(tuple to proof),mapOf(tuple to PublicationEvidenceView.sha(proof)),2000+it.toLong()).isEmpty()) }
            val r=v.report(listOf(original));assertEquals(1,r["verifiedByReconciliation"]);assertEquals(0,r["unconfirmed"])
            assertEquals(original,snapshot);assertEquals(SideEffectState.UNCERTAIN,original.state);assertEquals(false,r["gateChanged"])
            assertEquals(2000L,v.readableDatabase.rawQuery("SELECT recorded_at FROM evidence",null).use {it.moveToFirst();it.getLong(0)})
        }
    }
    @Test fun wrongDigestOrChangedTupleCannotReconcile() {
        val original=tx();val tuple=PublicationEvidenceView.fingerprint(original)
        fresh().use {v ->v.initialize(listOf(original),1000);v.refresh(listOf(original),mapOf(tuple to "wrong"),mapOf(tuple to "expected"),2000)
            assertEquals(0,v.report(listOf(original))["verifiedByReconciliation"])
            assertEquals(1,v.report(listOf(original))["historicalUnconfirmed"])}
    }
    @Test fun historicalRowsCreateOnlyOneDigestAndNeverPerItemAlerts() {
        val rows=listOf(tx("a"),tx("b"))
        fresh().use {v ->v.initialize(rows,1000);val alerts=v.refresh(rows,emptyMap(),emptyMap(),10_000_000)
            assertEquals(1,alerts.size);assertTrue(alerts.single().historical);v.requestAccepted(alerts.single().key,10_000_001)
            assertTrue(v.refresh(rows,emptyMap(),emptyMap(),20_000_000).isEmpty())
            assertEquals(2,v.report(rows)["historicalUnconfirmed"])
            assertTrue(v.readableDatabase.rawQuery("SELECT evidence_method,reason FROM evidence",null).use {c ->c.moveToFirst() && c.isNull(0) && c.getString(1).isNotBlank()})}
    }
    @Test fun cutoverSurvivesRestartAndClockRollback() {
        fresh().use {it.initialize(listOf(tx()),1000)}
        PublicationEvidenceView(context).use {v ->v.initialize(listOf(tx(),tx("new")),0)
            v.refresh(listOf(tx(),tx("new")),emptyMap(),emptyMap(),10_000_000)
            val r=v.report(listOf(tx(),tx("new")));assertEquals(1000L,r["cutover"]);assertEquals(1,r["historicalUnconfirmed"]);assertEquals(1,r["newUnconfirmed"])}
    }
    @Test fun newItemsAgeAtExactly45MinutesWithNoNegativeAge() {
        val row=tx("new",created=1000)
        assertFalse(PublicationEvidenceView.aged(row,999));assertFalse(PublicationEvidenceView.aged(row,1001+PublicationEvidenceView.GRACE_MS-1))
        assertTrue(PublicationEvidenceView.aged(row,1001+PublicationEvidenceView.GRACE_MS))
        fresh().use {v ->v.initialize(emptyList(),1000);assertTrue(v.refresh(listOf(row),emptyMap(),emptyMap(),2000).isEmpty())
            val a=v.refresh(listOf(row),emptyMap(),emptyMap(),1001+PublicationEvidenceView.GRACE_MS);assertEquals(1,a.size);assertFalse(a.single().historical)
            v.requestAccepted(a.single().key,3_000_000);assertTrue(v.refresh(listOf(row),emptyMap(),emptyMap(),4_000_000).isEmpty())}
    }
    @Test fun originalVerifiedFailedCancelledAndUnknownStaySeparate() {
        val rows=listOf(tx("v",SideEffectState.VERIFIED),tx("f",SideEffectState.FAILED),tx("c",SideEffectState.CANCELLED),tx("u"))
        fresh().use {v ->v.initialize(rows,1000);v.refresh(rows,emptyMap(),emptyMap(),2000);val r=v.report(rows)
            assertEquals(1,r["verifiedAtSend"]);assertEquals(1,r["failedAsRecorded"]);assertEquals(1,r["cancelled"]);assertEquals(1,r["unconfirmed"])}
    }
    @Test fun reportingReadErrorsAreNotZeroSuccessReports() {
        fresh().use {v ->v.initialize(emptyList(),1000);v.writableDatabase.execSQL("DROP TABLE evidence")
            try {v.report(listOf(tx()));fail("Read must fail explicitly")}catch(_:android.database.sqlite.SQLiteException) {}}
    }
    @Test fun changedOriginalCannotUseAnEarlierAcceptedProof() {
        val row=tx();val key=PublicationEvidenceView.fingerprint(row);val proof="{\"method\":\"fixture-only\"}"
        fresh().use {v ->v.initialize(listOf(row),1000);v.refresh(listOf(row),mapOf(key to proof),mapOf(key to PublicationEvidenceView.sha(proof)),2000)
            assertEquals(0,v.report(listOf(row.copy(contentHash="changed")))["verifiedByReconciliation"])}
    }
    @Test fun privateMessagesAreOutsideTheView() {
        val row=tx().copy(capability=CapabilityIds.REPLY_WHATSAPP)
        fresh().use {v ->v.initialize(listOf(row),1000);assertTrue(v.refresh(listOf(row),emptyMap(),emptyMap(),10_000_000).isEmpty());assertEquals(0,v.report(listOf(row))["unconfirmed"])}
    }
    @Test fun acceptedManifestContainsExactlyThe199ApprovedIdentities() {
        fresh().use {v ->assertEquals(199,v.acceptedManifest().size);assertTrue(v.acceptedManifest().all {it.key.matches(Regex("[a-f0-9]{64}")) && it.value.matches(Regex("[a-f0-9]{64}"))})}
    }
    @Test fun interruptedCutoverRollsBackInsteadOfLosingLegacyKeys() {
        fresh().use {v ->
            v.writableDatabase.execSQL("CREATE TRIGGER reject_bad BEFORE INSERT ON legacy_keys WHEN NEW.effect_key='bad' BEGIN SELECT RAISE(ABORT,'fixture interrupted import'); END")
            try {v.initialize(listOf(tx("good"),tx("bad")),1000);fail()}catch(_:android.database.sqlite.SQLiteException){}
            assertEquals(0,v.readableDatabase.rawQuery("SELECT COUNT(*) FROM legacy_keys",null).use {it.moveToFirst();it.getInt(0)})
            v.writableDatabase.execSQL("DROP TRIGGER reject_bad");v.initialize(listOf(tx("good"),tx("bad")),2000)
            assertEquals(2,v.readableDatabase.rawQuery("SELECT COUNT(*) FROM legacy_keys",null).use {it.moveToFirst();it.getInt(0)})
        }
    }
    @Test fun resolvedNewItemDoesNotRequestAStaleAgingAlert() {
        val row=tx("new",created=1000)
        fresh().use {v ->v.initialize(emptyList(),1000);assertEquals(1,v.refresh(listOf(row),emptyMap(),emptyMap(),3_000_000).size)
            assertTrue(v.refresh(listOf(row.copy(state=SideEffectState.VERIFIED)),emptyMap(),emptyMap(),4_000_000).isEmpty())}
    }
    @Test fun reportingNeverReleasesTheOriginalUncertainGateOrChangesItsBytes() {
        context.deleteDatabase("amara_memory.db")
        AmaraMemory(context).use {memory ->
            val row=tx().copy(capability=CapabilityIds.POST_TIKTOK)
            assertTrue(memory.upsertSideEffectTransaction(row))
            val before=memory.findSideEffectTransaction(row.idempotencyKey)
            fresh().use {v ->v.initialize(listOf(row),1000);v.refresh(listOf(row),emptyMap(),emptyMap(),10_000_000)}
            assertEquals(before,memory.findSideEffectTransaction(row.idempotencyKey))
            assertTrue(memory.unresolvedSideEffectTransactions(CapabilityIds.POST_TIKTOK).any {it.idempotencyKey==row.idempotencyKey})
        }
    }

    @Test fun fingerprintMatchesTheOfflineCopiedDataAuditEncoding() {
        assertEquals("65d131ec46219932d5bf567edb1c52b460bc64b29be52adf306012294e6a77f1",PublicationEvidenceView.fingerprint(tx()))
    }

    @Test fun reportingProofWriteRacingOriginalGateNeverReleasesTheHold() {
        context.deleteDatabase("amara_memory.db");context.deleteDatabase("youtube_reconciliation.db")
        AmaraMemory(context).use { memory ->
            val row=tx();assertTrue(memory.upsertSideEffectTransaction(row))
            fresh().use { view ->
                view.initialize(listOf(row),1000)
                val written=java.util.concurrent.CountDownLatch(1);val release=java.util.concurrent.CountDownLatch(1)
                val failure=java.util.concurrent.atomic.AtomicReference<Throwable?>()
                val writer=Thread {
                    val db=view.writableDatabase;db.beginTransaction()
                    try {
                        val proof="{\"method\":\"fixture\"}";val tuple=PublicationEvidenceView.fingerprint(row)
                        view.refresh(listOf(row),mapOf(tuple to proof),mapOf(tuple to PublicationEvidenceView.sha(proof)),2000)
                        written.countDown();check(release.await(10,java.util.concurrent.TimeUnit.SECONDS));db.setTransactionSuccessful()
                    } catch(error:Throwable) { failure.set(error);written.countDown() } finally {db.endTransaction()}
                }
                writer.start()
                try {
                    assertTrue(written.await(10,java.util.concurrent.TimeUnit.SECONDS))
                    assertTrue(memory.unresolvedSideEffectTransactions(CapabilityIds.POST_YOUTUBE_SHORT).any {it.idempotencyKey==row.idempotencyKey})
                } finally {release.countDown();writer.join(10_000)}
                assertNull(failure.get());assertFalse(writer.isAlive)
                assertTrue(memory.unresolvedSideEffectTransactions(CapabilityIds.POST_YOUTUBE_SHORT).any {it.idempotencyKey==row.idempotencyKey})
                assertEquals(1,view.report(listOf(row))["verifiedByReconciliation"])
            }
        }
    }

    @Test fun oldPreparationThatDispatchesAfterCutoverIsNewAndGetsItsFullGrace() {
        val prepared=tx("prepared",SideEffectState.PROPOSED,1000)
        val uncertain=prepared.copy(state=SideEffectState.UNCERTAIN,updatedAt=10_000_000)
        fresh().use {v ->v.initialize(listOf(prepared),2000)
            assertTrue(v.refresh(listOf(uncertain),emptyMap(),emptyMap(),10_000_001).isEmpty())
            assertEquals(0,v.report(listOf(uncertain))["historicalUnconfirmed"])
            assertEquals(1,v.report(listOf(uncertain))["newUnconfirmed"])
            assertEquals(1,v.refresh(listOf(uncertain),emptyMap(),emptyMap(),10_000_000+PublicationEvidenceView.GRACE_MS).size)}
    }

}
