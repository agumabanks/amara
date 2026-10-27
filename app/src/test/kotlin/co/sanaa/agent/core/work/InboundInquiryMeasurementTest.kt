package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.ClientInquiryCoverage
import co.sanaa.agent.core.SalesPilotLedger
import co.sanaa.agent.modules.WhatsAppInbound
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [28])
class InboundInquiryMeasurementTest {
    private lateinit var context: Context

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("amara_sales_pilot.db")
        context.deleteDatabase("amara_client_coverage.db")
        scope("123:456")
        consent("123:456")
    }

    @After fun tearDown() {
        context.deleteDatabase("amara_sales_pilot.db")
        context.deleteDatabase("amara_client_coverage.db")
    }

    private fun consent(value: String) {
        context.getSharedPreferences("pilot_measurement_consent", Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", true).putString("scope", value)
            .putString("consent_revision", "synthetic-v1").putLong("expires_at", Long.MAX_VALUE).commit()
    }

    private fun scope(value: String) {
        context.getSharedPreferences("terminal_shop_identity", Context.MODE_PRIVATE)
            .edit().putString("scope", value).commit()
    }

    private fun inbound(
        sender: String = "Customer",
        message: String = "Is this available?",
        isGroup: Boolean = false,
        messageTimestamp: Long = 1_000,
        identity: String = "wa:customer",
    ) = WhatsAppInbound(sender, message, sender, isGroup, false, messageTimestamp, identity)

    private fun report(scope: String = "123:456", until: Long = 20_000) =
        SalesPilotLedger(context).use { it.report(scope, 0, until, maturityWindowMs = 1_000) }

    private fun eligibleAt(): Long = SalesPilotLedger(context).use { l ->
        l.readableDatabase.rawQuery("SELECT eligible_at FROM opportunities", null).use {
            if (it.moveToFirst()) it.getLong(0) else -1
        }
    }

    @Test fun disabledCollectionDoesNotOpenDatabase() {
        context.getSharedPreferences("pilot_measurement_consent", Context.MODE_PRIVATE).edit().clear().commit()
        assertNull(InboundInquiryMeasurement.open(context, inbound(), 9000))
        assertFalse(context.getDatabasePath("amara_sales_pilot.db").exists())
    }

    @Test fun revocationStopsDispositionButPreservesOriginalOpportunity() {
        val opened = InboundInquiryMeasurement.open(context, inbound(), 9000)!!
        context.getSharedPreferences("pilot_measurement_consent", Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", false).commit()
        InboundInquiryMeasurement.disposition(context, opened, "VERIFIED", "REPLY_VERIFIED")
        assertEquals(1, report().getInt("total"))
        assertEquals(0, report().getInt("verified"))
    }

    @Test fun disabledMeasurementDoesNotDisableOperationalCoverage() {
        context.getSharedPreferences("pilot_measurement_consent", Context.MODE_PRIVATE).edit().clear().commit()
        ClientInquiryCoverage(context).use { coverage ->
            coverage.observed("123:456:client", "123:456", "source", 1000, 1000)
            coverage.answered("123:456:client", "Hello", 2000, "source")
            assertEquals("WAITING_CLIENT", coverage.row("123:456:client")!!.getString("state"))
        }
        assertFalse(context.getDatabasePath("amara_sales_pilot.db").exists())
    }

    @Test fun opensAtOriginalMessageTimeNotObservationTime() {
        val opened = InboundInquiryMeasurement.open(context, inbound(messageTimestamp = 1_000), 9_000)
        assertNotNull(opened)
        assertEquals(1_000, eligibleAt())
        val r = report()
        assertEquals(1, r.getInt("total"))
        assertEquals(1, r.getInt("matured"))
        assertEquals(0, r.getInt("verified"))
        assertEquals(1, r.getInt("missing_observation"))
    }

    @Test fun replayedNotificationSharesOneOpportunity() {
        val first = InboundInquiryMeasurement.open(context, inbound(), 5_000)
        val second = InboundInquiryMeasurement.open(context, inbound(), 6_000)
        assertNotNull(first)
        assertEquals(first!!.opportunityId, second!!.opportunityId)
        assertEquals(1, report().getInt("total"))
    }

    @Test fun pausedIntakeStaysBlockedInDenominator() {
        val opened = InboundInquiryMeasurement.open(context, inbound(), 5_000)!!
        InboundInquiryMeasurement.disposition(context, opened, "BLOCKED", "AUTOMATION_PAUSED", "AUTOMATION_PAUSED", 5_000)
        val r = report()
        assertEquals(1, r.getInt("total"))
        assertEquals(1, r.getInt("blocked"))
        assertEquals(0, r.getInt("verified"))
        assertEquals(1, r.getInt("missing_observation"))
    }

    @Test fun unresolvedTargetIsBlockedNotSuccess() {
        val opened = InboundInquiryMeasurement.open(context, inbound(sender = "Unknown"), 5_000)!!
        InboundInquiryMeasurement.disposition(context, opened, "BLOCKED", "UNRESOLVED_TARGET", "UNRESOLVED_TARGET", 5_000)
        val r = report()
        assertEquals(1, r.getInt("blocked"))
        assertEquals(0, r.getInt("verified"))
    }

    @Test fun queueDeferralIsPendingNotBlockedOrVerified() {
        val opened = InboundInquiryMeasurement.open(context, inbound(), 5_000)!!
        InboundInquiryMeasurement.disposition(context, opened, "DEFERRED", "QUEUE_CAPACITY", "QUEUE_CAPACITY", 5_000)
        val r = report()
        assertEquals(1, r.getInt("total"))
        assertEquals(0, r.getInt("blocked"))
        assertEquals(0, r.getInt("verified"))
        assertEquals(1, r.getInt("pending"))
        assertEquals(1, r.getInt("missing_observation"))
    }

    @Test fun queueRejectionIsBlocked() {
        val opened = InboundInquiryMeasurement.open(context, inbound(), 5_000)!!
        InboundInquiryMeasurement.disposition(context, opened, "BLOCKED", "QUEUE_CAPACITY", "QUEUE_CAPACITY", 5_000)
        assertEquals(1, report().getInt("blocked"))
    }

    @Test fun queueResultsMapToTruthfulDispositions() {
        val accepted = InboundInquiryMeasurement.admission(WorkQueue.OfferResult.ACCEPTED)
        assertEquals("ADMITTED", accepted.kind)
        assertEquals("QUEUE_ACCEPTED", accepted.outcome)
        val deduped = InboundInquiryMeasurement.admission(WorkQueue.OfferResult.DEDUPED)
        assertEquals("ADMITTED", deduped.kind)
        assertEquals("QUEUE_RECORDED", deduped.outcome)
        val deferred = InboundInquiryMeasurement.admission(WorkQueue.OfferResult.DEFERRED_CAP)
        assertEquals("DEFERRED", deferred.kind)
        assertEquals("QUEUE_CAPACITY", deferred.reason)
        val rejected = InboundInquiryMeasurement.admission(WorkQueue.OfferResult.REJECTED_CAP)
        assertEquals("BLOCKED", rejected.kind)
        assertEquals("QUEUE_CAPACITY", rejected.reason)
    }

    @Test fun admissionAndCoverageJoinTheSameOpportunity() {
        val opened = InboundInquiryMeasurement.open(context, inbound(), 5_000)!!
        InboundInquiryMeasurement.disposition(context, opened, "ADMITTED", "QUEUE_ACCEPTED", at = 5_000)
        ClientInquiryCoverage(context).use { coverage ->
            coverage.observed("123:456:chat", "123:456", opened.workKey, 1_000, 5_000)
            coverage.answered("123:456:chat", "Yes, it is available", 6_000, source = opened.workKey)
        }
        val r = report()
        assertEquals(1, r.getInt("total"))
        assertEquals(1, r.getInt("attempted"))
        assertEquals(1, r.getInt("verified"))
        assertEquals(0, r.getInt("missing_observation"))
    }

    @Test fun groupChatIsNotCountedAsDirectInquiry() {
        assertNull(InboundInquiryMeasurement.open(context, inbound(isGroup = true), 5_000))
        assertEquals(0, report().getInt("total"))
    }

    @Test fun statusAndSendingEchoesAreNotInquiries() {
        assertNull(InboundInquiryMeasurement.open(context,
            inbound(message = "Reacted to your status using your 😍 sticker"), 5_000))
        assertNull(InboundInquiryMeasurement.open(context, inbound(message = "Sending message"), 5_000))
        assertEquals(0, report().getInt("total"))
    }

    @Test fun blankScopeDoesNotCreateUnscopedOpportunity() {
        scope("")
        assertNull(InboundInquiryMeasurement.open(context, inbound(), 5_000))
        assertEquals(0, report().getInt("total"))
    }

    @Test fun ownerCommandIsNotACustomerInquiry() {
        assertNull(InboundInquiryMeasurement.open(context, inbound(), 5_000, customerInquiry = false))
        assertEquals(0, report().getInt("total"))
    }

    @Test fun scopeSwitchKeepsBusinessesIsolated() {
        val first = InboundInquiryMeasurement.open(context, inbound(), 5_000)!!
        scope("999:111")
        consent("999:111")
        val second = InboundInquiryMeasurement.open(context, inbound(), 5_000)!!
        assertNotEquals(first.opportunityId, second.opportunityId)
        assertEquals(1, report("123:456").getInt("total"))
        assertEquals(1, report("999:111").getInt("total"))
    }

    @Test fun missingEligibleTimeReturnsNullWithoutThrowing() {
        assertNull(InboundInquiryMeasurement.open(context, inbound(messageTimestamp = 0), 0))
        assertEquals(0, report().getInt("total"))
    }
}
