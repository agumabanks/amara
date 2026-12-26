package co.sanaa.agent.core

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SideEffectDispatchRaceTest {
    @Test fun databaseMustAcknowledgeAReceiptWriteAndRetainTheOriginalEvidence() {
        AmaraMemory(ApplicationProvider.getApplicationContext()).use { db ->
            val key = "receipt-cas"
            assertTrue(db.upsertSideEffectTransaction(SideEffectTransaction(
                key, CapabilityIds.REPLY_WHATSAPP, "Customer", ContentHashing.hash("Message"),
                null, SideEffectState.VERIFICATION_PENDING, 1, 1, "Original proof")))
            // Simulate a lost compare-and-set without relying on thread timing.
            db.writableDatabase.execSQL("""CREATE TRIGGER ignore_receipt BEFORE UPDATE ON side_effect_transactions
                WHEN OLD.idempotency_key='receipt-cas' BEGIN SELECT RAISE(IGNORE); END""")
            try {
                assertFalse(db.transitionSideEffectTransaction(key, SideEffectState.VERIFIED, "Late proof"))
                assertEquals(SideEffectState.VERIFICATION_PENDING, db.findSideEffectTransaction(key)?.state)
            } finally { db.writableDatabase.execSQL("DROP TRIGGER ignore_receipt") }
            assertTrue(db.transitionSideEffectTransaction(key, SideEffectState.UNCERTAIN, "Interrupted"))
            assertFalse(db.transitionSideEffectTransaction(key, SideEffectState.UNCERTAIN, "Replacement"))
            assertFalse(db.transitionSideEffectTransaction(key, SideEffectState.VERIFIED, "Late proof"))
            assertEquals("Interrupted", db.findSideEffectTransaction(key)?.evidence)
        }
    }

    @Test fun competingInsertCannotChangeDestinationOrOverwriteEvidence() {
        AmaraMemory(ApplicationProvider.getApplicationContext()).use { db ->
            val tx = SideEffectTransaction("race-target", CapabilityIds.REPLY_WHATSAPP, "First",
                ContentHashing.hash("Message"), null, SideEffectState.CLAIMED, 1, 1, "Original")
            assertFalse(db.upsertSideEffectTransaction(tx.copy(target = "x".repeat(301))))
            assertTrue(db.upsertSideEffectTransaction(tx))
            assertFalse(db.upsertSideEffectTransaction(tx.copy(target = "Second")))
            assertFalse(db.upsertSideEffectTransaction(tx.copy(evidence = "Replaced")))
            assertEquals(tx, db.findSideEffectTransaction(tx.idempotencyKey))
        }
    }

    @Test fun separateDatabaseHelpersCannotReacquireActing() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        AmaraMemory(context).use { first ->
            AmaraMemory(context).use { second ->
                assertTrue(first.upsertSideEffectTransaction(SideEffectTransaction(
                    "database-cas", CapabilityIds.REPLY_WHATSAPP, "Customer", ContentHashing.hash("Hello"),
                    null, SideEffectState.CLAIMED, 1, 1, "Test claim")))
                assertTrue(SideEffectLedger.from(first).beginActing("database-cas", "Winner"))
                assertFalse(SideEffectLedger.from(second).beginActing("database-cas", "Loser"))
                assertEquals("Winner", second.findSideEffectTransaction("database-cas")?.evidence)
            }
        }
    }
    @Test fun overlappingPreflightsWithOneDurableKeyDispatchOnlyOnce() = runBlocking {
        AmaraMemory(ApplicationProvider.getApplicationContext()).use { memory ->
            val gate = CompletableDeferred<Unit>()
            var entered = 0
            var sends = 0
            val results = coroutineScope {
                (1..2).map {
                    async {
                        // Separate runners/wrappers share the actual SQLite ledger.
                        SideEffectRunner(SideEffectLedger.from(memory)).execute(
                            CapabilityIds.REPLY_WHATSAPP, "overlapping-preflight", "Customer", "Hello",
                            inputs = mapOf("target" to "Customer", "content" to "Hello"),
                            preflight = { if (++entered == 2) gate.complete(Unit); gate.await(); null },
                            act = { sends++; true },
                            verify = { VerificationEvidence(true, 1.0, "com.whatsapp", "sent", 1L) })
                    }
                }.awaitAll()
            }
            assertEquals("Two overlapping preflights must not dispatch the same reply twice", 1, sends)
            assertEquals(1, results.count { it is SideEffectOutcome.Verified })
            assertEquals(SideEffectState.VERIFIED, memory.findSideEffectTransaction("overlapping-preflight")?.state)
        }
    }
}
