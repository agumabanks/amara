package co.sanaa.agent.core.commerce

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class CommercialEvidenceTest {
    private val now = Instant.parse("2026-12-24T09:00:00Z").toEpochMilli()
    private fun order() = JSONObject()
        .put("shop_scope", "7:12").put("id", 42).put("code", JSONObject.NULL).put("buyer_id", 7).put("product_id", 9)
        .put("order_line_count", 1).put("grand_total", "125000.00")
        .put("payment_status", "paid").put("delivery_status", "pending")
        .put("created_at", "2026-12-24T09:00:00Z")

    @Test fun signedShopOrderUsesExactIntegerAmountAndSourceTime() {
        val evidence = CommercialEvidence.completedOrder(order(), now)
        assertEquals(CompletedOrderEvidence("7:12:order:42", "paid", "7", "9", 125000L, now), evidence)
        assertEquals(evidence, CommercialEvidence.completedOrder(order()
            .put("created_at", "2026-12-24T12:00:00+03:00").put("grand_total", 125000), now))
    }

    @Test fun pendingCancelledRefundedAndUnpaidDeliveriesAreWithheld() {
        for (state in listOf("unpaid", "pending", "refunded", "failed", "cancelled", "unknown")) {
            assertNull(CommercialEvidence.completedOrder(order().put("payment_status", state)
                .put("delivery_status", "delivered"), now))
        }
        for (state in listOf("cancelled", "returned", "refunded", "unknown")) {
            assertNull(CommercialEvidence.completedOrder(order().put("delivery_status", state), now))
        }
    }

    @Test fun missingAmbiguousAndInvalidRowsAreWithheld() {
        for (key in listOf("shop_scope", "buyer_id", "product_id", "id", "order_line_count", "grand_total", "delivery_status", "created_at")) {
            assertNull(key, CommercialEvidence.completedOrder(order().put(key, JSONObject.NULL), now))
        }
        assertNull(CommercialEvidence.completedOrder(order().put("order_line_count", 2), now))
        for (amount in listOf("0", "-1", "12.55", "9999999999999999999", "1e9")) {
            assertNull(CommercialEvidence.completedOrder(order().put("grand_total", amount), now))
        }
        for (time in listOf("2026-12-24 09:00:00", "2026-12-24T09:00:01Z", "bad date")) {
            assertNull(CommercialEvidence.completedOrder(order().put("created_at", time), now))
        }
    }
}
