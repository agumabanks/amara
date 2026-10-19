package co.sanaa.agent.core
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class SalesPilotLedgerTest {
    @Test fun retriesDoNotBecomeNewRepliesAndTenantsRemainSeparate() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_sales_pilot.db")
        SalesPilotLedger(c).use { l ->
            l.record("customer-phone-and-secret-body","shop1","reply","reply_sent",now=1000)
            l.record("customer-phone-and-secret-body","shop1","reply","reply_sent",now=1001)
            l.record("another-event","shop2","reply","reply_sent",now=1001)
            assertEquals(1,l.counts("shop1",0,2000)["reply:reply_sent"])
            assertEquals(1,l.counts("shop2",0,2000)["reply:reply_sent"])
            val raw=l.readableDatabase.rawQuery("SELECT fields FROM events",null).use { x -> buildString { while(x.moveToNext())append(x.getString(0)) } }
            assertFalse(raw.contains("customer-phone"));assertFalse(raw.contains("secret-body"));assertFalse(raw.contains("shop1"))
        }
        SalesPilotLedger(c).use { assertEquals(1,it.counts("shop1",0,2000)["reply:reply_sent"]) }
    }
    @Test fun unresolvedCountsFollowTheLatestOutcomeWithoutInventingDelivery() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_sales_pilot.db")
        SalesPilotLedger(c).use { l ->
            l.record("event","shop","reply","failed",now=1000)
            l.record("event","shop","reply","reply_sent",now=1001)
            val counts=l.counts("shop",0,2000)
            assertNull(counts["reply:failed"])
            assertEquals(1,counts["reply:reply_sent"])
            assertNull(counts["delivery:reply_whatsapp_VERIFIED"])
        }
    }
    @Test fun repeatedFailureAfterADifferentOutcomeRemainsLatestAcrossRestart() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_sales_pilot.db")
        SalesPilotLedger(c).use { l ->
            l.record("event","shop","reply","failed",now=1000)
            l.record("event","shop","reply","reply_sent",now=1001)
            l.record("event","shop","reply","failed",now=1002)
            l.record("event","shop","reply","failed",now=1003)
        }
        SalesPilotLedger(c).use { l ->
            assertEquals(1,l.counts("shop",0,2000)["reply:failed"])
            assertNull(l.counts("shop",0,2000)["reply:reply_sent"])
            l.readableDatabase.rawQuery("SELECT COUNT(*) FROM events",null).use { c -> c.moveToFirst();assertEquals(3,c.getInt(0)) }
        }
    }
    @Test fun changedReasonSurvivesWhileIdenticalObservationIsDeduplicated() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_sales_pilot.db")
        SalesPilotLedger(c).use { l ->
            l.record("event","shop","admission","not_qualified",now=1000,reasonCode="PRODUCT_SETUP_MISSING")
            l.record("event","shop","admission","not_qualified",now=1001,reasonCode="PRODUCT_UNRESOLVED")
            l.record("event","shop","admission","not_qualified",now=1002,reasonCode="PRODUCT_UNRESOLVED")
            l.readableDatabase.rawQuery("SELECT COUNT(*) FROM events",null).use { x -> x.moveToFirst();assertEquals(2,x.getInt(0)) }
        }
    }
    @Test fun freeFormCustomerTextCannotBeAnOutcome() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        SalesPilotLedger(c).use { l ->
            try { l.record("event","shop","reply","Customer said private text");fail("free text forbidden") }
            catch(_:IllegalArgumentException) {}
        }
    }
}
