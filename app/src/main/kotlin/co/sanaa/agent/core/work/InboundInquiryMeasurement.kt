package co.sanaa.agent.core.work

import android.content.Context
import co.sanaa.agent.core.PilotMeasurementPolicy
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.SalesPilotLedger
import co.sanaa.agent.core.TerminalShopIdentity
import co.sanaa.agent.modules.WhatsAppInbound
import co.sanaa.agent.modules.WhatsAppNotificationParser

/**
 * Opens the pilot opportunity at the earliest durable WhatsApp intake point.
 *
 * BP-21 originally opened opportunities only inside ClientInquiryCoverage.observed,
 * after admission. Paused, unresolved or queue-rejected notifications never reached
 * that point and vanished from the denominator. This helper records the same
 * opportunity key before admission so those outcomes stay visible.
 *
 * It is observational: it never sends, retries, grants permission or upgrades a
 * delivery. Failures are contained so intake and reply preparation continue.
 */
internal object InboundInquiryMeasurement {
    const val WORKFLOW = "WHATSAPP_INQUIRY"
    const val CONTRACT_VERSION = "wa-inquiry-v1"
    const val COHORT = "whatsapp_inquiry"

    data class Opened(val opportunityId: String, val workKey: String, val scope: String)
    data class Disposition(val kind: String, val outcome: String, val reason: String = "")

    internal fun admission(offered: WorkQueue.OfferResult): Disposition = when (offered) {
        WorkQueue.OfferResult.ACCEPTED -> Disposition("ADMITTED", "QUEUE_ACCEPTED")
        WorkQueue.OfferResult.DEDUPED -> Disposition("ADMITTED", "QUEUE_RECORDED")
        WorkQueue.OfferResult.DEFERRED_CAP -> Disposition("DEFERRED", "QUEUE_CAPACITY", "QUEUE_CAPACITY")
        WorkQueue.OfferResult.REJECTED_CAP -> Disposition("BLOCKED", "QUEUE_CAPACITY", "QUEUE_CAPACITY")
    }

    fun open(context: Context, inbound: WhatsAppInbound, observedAt: Long, customerInquiry: Boolean = true): Opened? {
        if (!customerInquiry || inbound.isGroup || !isConversational(inbound)) return null
        val scope = TerminalShopIdentity.observedScopeHint(context).orEmpty()
        if (!PilotMeasurementPolicy.enabled(context, scope)) return null
        val eligibleAt = inbound.messageTimestamp.takeIf { it > 0 } ?: observedAt
        if (eligibleAt <= 0) return null
        val workKey = "wa-inbound:${ContentHashing.hash(inbound.signature)}"
        return runCatching {
            SalesPilotLedger(context.applicationContext).use { ledger ->
                val id = ledger.opportunity(scope, workKey, WORKFLOW, eligibleAt,
                    cohort = COHORT, contractVersion = CONTRACT_VERSION)
                Opened(id, workKey, scope)
            }
        }.getOrNull()
    }

    fun disposition(context: Context, opened: Opened?, kind: String, outcome: String,
                    reasonCode: String = "", at: Long = System.currentTimeMillis()) {
        if (opened == null || !PilotMeasurementPolicy.enabled(context, opened.scope)) return
        runCatching {
            SalesPilotLedger(context.applicationContext).use { ledger ->
                ledger.event(opened.opportunityId, kind, outcome, at,
                    certainty = "NOT_APPLICABLE", reasonCode = reasonCode)
            }
        }
    }

    /** Only a parsed, addressed customer conversation is an inquiry candidate. */
    internal fun isConversational(inbound: WhatsAppInbound): Boolean {
        if (inbound.message.startsWith("Sending ", true)) return false
        return inbound.isMissedCall || !WhatsAppNotificationParser.isNonConversationalEvent(inbound.message)
    }

    internal fun hasResolvedTarget(inbound: WhatsAppInbound): Boolean {
        val target = inbound.target
        return target.isNotBlank() && !target.equals("WhatsApp", true) && !target.equals("Unknown", true)
    }
}
