package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class PublicationReportingConnectionTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    @Before fun reset() {PublicationEvidenceView.resetSharedForTests();context.deleteDatabase("publication_reporting.db")}
    @After fun close() {PublicationEvidenceView.resetSharedForTests()}
    @Test fun repeatedHealthRefreshKeepsOneOpenConnectionAndOriginalCutover() {
        val first=PublicationEvidenceView.withShared(context) { it.initialize(emptyList(),1);it.writableDatabase }
        repeat(5) { round ->
            PublicationEvidenceView.withShared(context) {
                it.initialize(emptyList(),100L+round)
                assertSame(first,it.writableDatabase)
                assertEquals(1L,it.report(emptyList())["cutover"])
            }
        }
    }
    @Test fun concurrentReportingCyclesSerializeAndCannotRecutOrDuplicateLegacy() {
        val tx=SideEffectTransaction("fixture-key",CapabilityIds.POST_TIKTOK,"@fixture","hash",null,SideEffectState.UNCERTAIN,1,2,"unknown")
        PublicationEvidenceView.withShared(context) {it.initialize(listOf(tx),3)}
        val active=AtomicInteger();val maximum=AtomicInteger();val pool=Executors.newFixedThreadPool(4)
        try {
            val jobs=(1..12).map {pool.submit {
                PublicationEvidenceView.withShared(context) {
                    val count=active.incrementAndGet();maximum.updateAndGet { old -> maxOf(old,count) }
                    try {
                        it.initialize(emptyList(),999)
                        it.refresh(listOf(tx),emptyMap(),emptyMap(),1000)
                        assertEquals(3L,it.report(listOf(tx))["cutover"])
                        assertEquals(1,it.report(listOf(tx))["historicalUnconfirmed"])
                    } finally {active.decrementAndGet()}
                }
            }}
            jobs.forEach {it.get(30,TimeUnit.SECONDS)}
            assertEquals(1,maximum.get())
            PublicationEvidenceView.withShared(context) {
                assertEquals(1,it.readableDatabase.rawQuery("SELECT COUNT(*) FROM legacy_keys",null).use {c->c.moveToFirst();c.getInt(0)})
                assertEquals(1,it.readableDatabase.rawQuery("SELECT COUNT(*) FROM alerts",null).use {c->c.moveToFirst();c.getInt(0)})
            }
        } finally {pool.shutdownNow()}
    }
    @Test fun failedRefreshDoesNotPoisonTheFollowingCycleOrOriginalTransaction() {
        val tx=SideEffectTransaction("preserve-key",CapabilityIds.POST_TIKTOK,"@fixture","hash",null,SideEffectState.UNCERTAIN,1,2,"original unknown")
        AmaraMemory(context).use {it.upsertSideEffectTransaction(tx)}
        var first:PublicationEvidenceView?=null
        try {PublicationEvidenceView.withShared(context) {first=it;it.initialize(listOf(tx),3);throw IllegalStateException("synthetic failure")};fail()}
        catch(_:IllegalStateException) { }
        PublicationEvidenceView.withShared(context) {
            assertSame(first,it)
            assertEquals(1,it.refresh(listOf(tx),emptyMap(),emptyMap(),1000).size)
            assertEquals(1,it.report(listOf(tx))["historicalUnconfirmed"])
        }
        AmaraMemory(context).use {assertEquals(tx,it.findSideEffectTransaction(tx.idempotencyKey))}
    }
}
