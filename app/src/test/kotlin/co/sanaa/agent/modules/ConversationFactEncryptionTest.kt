package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ConversationFactEncryptionTest {
    private lateinit var context:Context
    private lateinit var codec:TestCustomerFactCodec
    private var now=10000L
    @Before fun reset() { context=ApplicationProvider.getApplicationContext();context.deleteDatabase("amara_conversation_knowledge.db");codec=TestCustomerFactCodec();now=10000 }
    private fun memory()=ConversationKnowledge(context,codec) { now }
    private fun facts(kind:String="delivery_area",quote:String="Synthetic area")=JSONArray().put(JSONObject().put("kind",kind).put("evidence",quote))
    private fun learn() { memory().use { it.learn("12:34:customer", "Deliver to Synthetic area",facts(),ConversationKnowledge.Source("seed",now)) } }
    private fun raw():String=memory().use { it.readableDatabase.rawQuery("SELECT evidence FROM facts WHERE chat_key=? AND kind=?",arrayOf("12:34:customer","delivery_area")).use { c -> assertTrue(c.moveToFirst());c.getString(0) } }
    @Test fun quoteIsEncryptedOnDiskAndReopenIsScopedUntrustedRecall() {
        learn();val raw=raw();assertFalse(raw.contains("Synthetic area"));assertTrue(raw.contains("customer_fact_envelope"))
        memory().use { assertTrue(it.recall("12:34:customer").contains("Synthetic area"));assertEquals("",it.recall("56:78:customer")) }
    }
    @Test fun ciphertextCannotBeCopiedToAnotherConversationKindOrTimestamp() {
        learn();val original=raw();now=20000
        memory().use { db ->
            db.writableDatabase.execSQL("INSERT INTO facts(chat_key,kind,evidence,updated_at,encoding) VALUES(?,?,?,?,1)",arrayOf("56:78:other","delivery_area",original,10000))
            db.writableDatabase.execSQL("INSERT INTO facts(chat_key,kind,evidence,updated_at,encoding) VALUES(?,?,?,?,1)",arrayOf("12:34:customer","budget",original,10000))
            assertThrows(IllegalStateException::class.java) { db.recall("56:78:other") }
            assertThrows(IllegalStateException::class.java) { db.recall("12:34:customer") }
            db.writableDatabase.execSQL("DELETE FROM facts WHERE kind='budget'")
            db.writableDatabase.execSQL("UPDATE facts SET updated_at=10001 WHERE chat_key='12:34:customer'")
            assertThrows(IllegalStateException::class.java) { db.recall("12:34:customer") }
        }
        assertEquals(original,raw())
    }
    @Test fun lostKeyCannotBeRecreatedBySameOrDifferentKindOrExpiredHistory() {
        learn();val original=raw();codec.loseKeys()
        memory().use { db ->
            assertThrows(IllegalStateException::class.java) { db.recall("12:34:customer") }
            for(kind in listOf("delivery_area","budget"))assertThrows(IllegalStateException::class.java) { db.learn("12:34:customer","New quote",facts(kind,"New quote"),ConversationKnowledge.Source("new-$kind",now)) }
            now=10000+91L*86400000
            assertThrows(IllegalStateException::class.java) { db.learn("12:34:customer","New quote",facts("language","New quote"),ConversationKnowledge.Source("new-language",now)) }
        }
        assertEquals(original,raw())
    }
    @Test fun encodingMarkerPreventsDamagedCiphertextFallingBackToPlaintext() {
        learn()
        val corruptions=listOf("Synthetic fake plaintext",JSONObject(raw()).put("customer_fact_envelope",2).toString(),JSONObject(raw()).put("iv","bad").toString(),"x".repeat(4097))
        for(corrupt in corruptions)memory().use { db ->
            db.writableDatabase.execSQL("UPDATE facts SET evidence=?",arrayOf(corrupt))
            assertThrows(IllegalStateException::class.java) { db.recall("12:34:customer") }
            assertEquals(corrupt,raw())
        }
    }
    private fun legacy() {
        context.openOrCreateDatabase("amara_conversation_knowledge.db",0,null).use { db ->
            db.execSQL("CREATE TABLE facts(chat_key TEXT NOT NULL,kind TEXT NOT NULL,evidence TEXT NOT NULL,updated_at INTEGER NOT NULL,PRIMARY KEY(chat_key,kind))")
            db.execSQL("INSERT INTO facts VALUES('12:34:customer','delivery_area','Synthetic legacy quote',1000)");db.version=1
        }
    }
    @Test fun additiveMigrationPreservesLegacyTimeAndLabelsUnverifiedOriginalProvenance() {
        legacy();memory().use { db ->
            val rendered=db.recall("12:34:customer");assertTrue(rendered.contains("Synthetic legacy quote"));assertTrue(rendered.contains("original provenance unverified"))
            db.readableDatabase.rawQuery("SELECT updated_at,encoding,evidence FROM facts",null).use { assertTrue(it.moveToFirst());assertEquals(1000,it.getLong(0));assertEquals(1,it.getInt(1));assertFalse(it.getString(2).contains("Synthetic legacy quote")) }
            assertEquals(2,db.readableDatabase.version)
        }
        assertTrue(memory().use {it.recall("12:34:customer")}.contains("original provenance unverified"))
    }
    @Test fun failedEncryptionOrVerificationKeepsOriginalPlaintextAndTimestamp() {
        legacy();codec.failEncryption=true
        memory().use { db -> assertThrows(IllegalStateException::class.java) { db.recall("12:34:customer") } }
        assertEquals("Synthetic legacy quote",raw())
        codec.failEncryption=false;codec.failDecryption=true
        memory().use { db -> assertThrows(IllegalStateException::class.java) { db.recall("12:34:customer") } }
        assertEquals("Synthetic legacy quote",raw());codec.failDecryption=false
        assertTrue(memory().use { it.recall("12:34:customer") }.contains("Synthetic legacy quote"))
    }
    @Test fun failedDatabaseConversionPreservesOriginalUntilVerifiedRetry() {
        legacy();memory().use { db ->
            db.writableDatabase.execSQL("CREATE TRIGGER refuse_fact_conversion BEFORE UPDATE OF evidence ON facts BEGIN SELECT RAISE(ABORT,'synthetic conversion refused'); END")
            assertThrows(IllegalStateException::class.java) { db.recall("12:34:customer") }
            assertEquals("Synthetic legacy quote",raw())
            db.readableDatabase.rawQuery("SELECT updated_at,encoding FROM facts",null).use { assertTrue(it.moveToFirst());assertEquals(1000,it.getLong(0));assertEquals(0,it.getInt(1)) }
            db.writableDatabase.execSQL("DROP TRIGGER refuse_fact_conversion")
            assertTrue(db.recall("12:34:customer").contains("Synthetic legacy quote"))
            assertFalse(raw().contains("Synthetic legacy quote"))
        }
    }
    @Test fun failedNewQuoteWriteCannotDestroyPreviousEncryptedQuote() {
        learn();val original=raw()
        memory().use { db ->
            db.writableDatabase.execSQL("CREATE TRIGGER refuse_fact_insert BEFORE INSERT ON facts BEGIN SELECT RAISE(ABORT,'synthetic insert refused'); END")
            now=20000
            assertThrows(IllegalStateException::class.java) { db.learn("12:34:customer","New quote",facts(quote="New quote"),ConversationKnowledge.Source("new-quote",now)) }
            assertEquals(original,raw());assertTrue(db.recall("12:34:customer").contains("Synthetic area"))
        }
    }
    @Test fun futureClockAndMalformedLegacyNeverBecomeGuessedPreferences() {
        legacy();memory().use { db ->
            db.writableDatabase.execSQL("UPDATE facts SET updated_at=20000")
            assertThrows(IllegalStateException::class.java) { db.recall("12:34:customer") }
            db.writableDatabase.execSQL("UPDATE facts SET updated_at=1000,evidence='my PIN is 1234'")
            assertThrows(IllegalStateException::class.java) { db.recall("12:34:customer") }
            assertEquals("my PIN is 1234",raw())
        }
    }
    @Test fun twoInstancesKeepLatestStatementWithoutOverwritingItDuringMigration() {
        legacy();val pool=java.util.concurrent.Executors.newFixedThreadPool(2);val start=java.util.concurrent.CountDownLatch(1)
        try {
            val reads=pool.submit<String> {start.await();memory().use {it.recall("12:34:customer")} }
            val writes=pool.submit { start.await();memory().use {it.learn("12:34:customer","Synthetic legacy quote",facts(quote="Synthetic legacy quote"),ConversationKnowledge.Source("reaffirm",now))} }
            start.countDown();reads.get(10,java.util.concurrent.TimeUnit.SECONDS);writes.get(10,java.util.concurrent.TimeUnit.SECONDS)
            val result=memory().use {it.recall("12:34:customer")};assertTrue(result.contains("Synthetic legacy quote"));assertFalse(result.contains("original provenance unverified"))
        } finally {pool.shutdownNow()}
    }
}
