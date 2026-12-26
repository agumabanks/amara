package co.sanaa.agent.core.commerce

import org.json.JSONObject
import java.time.Instant

/** A single-product order with a verified payment and an unambiguous creation time. */
data class CompletedOrderEvidence(
    val sourceRecordId: String,
    val state: String,
    val contactKey: String,
    val productRef: String,
    val amountUgx: Long,
    val occurredAtMs: Long,
)

object CommercialEvidence {
    private val paidStates = setOf("paid", "completed")
    private val deliveryStates = setOf(
        "pending", "confirmed", "processing", "picked_up", "on_the_way",
        "shipped", "delivered", "fulfilled", "completed",
    )

    private fun JSONObject.identifier(field: String): String? {
        val raw = opt(field)
        if (raw !is String && raw !is Number) return null
        return raw.toString().trim().takeIf { it.isNotBlank() && !it.equals("null", true) && it != "0" }
    }

    fun completedOrder(row: JSONObject, nowMs: Long = System.currentTimeMillis()): CompletedOrderEvidence? {
        // The API repeats the order total for every line, and the client keeps
        // the first row per order. Never assign a basket total to that product.
        if (row.opt("order_line_count")?.toString() != "1") return null
        val scope = row.identifier("shop_scope")?.takeIf { it.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")) } ?: return null
        val orderId = row.identifier("id")?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        val sourceRecordId = "$scope:order:$orderId"
        val contactKey = row.identifier("buyer_id") ?: return null
        val productRef = row.identifier("product_id") ?: return null
        val state = row.optString("payment_status").trim().lowercase()
        if (state !in paidStates || row.optString("delivery_status").trim().lowercase() !in deliveryStates) return null
        val raw = row.opt("grand_total")?.toString() ?: return null
        if (!raw.matches(Regex("[0-9]{1,19}(?:[.]0{1,8})?"))) return null
        val amount = raw.substringBefore('.').toLongOrNull()?.takeIf { it > 0 } ?: return null
        val occurredAt = runCatching { Instant.parse(row.optString("created_at")).toEpochMilli() }.getOrNull()
            ?: return null
        if (occurredAt !in 1..nowMs) return null
        return CompletedOrderEvidence(sourceRecordId, state, contactKey, productRef, amount, occurredAt)
    }
}
