package co.sanaa.agent.core

import co.sanaa.agent.core.work.*
import org.json.JSONObject

/** Queue each permitted destination independently; this entry point never taps Send. */
internal object OwnerGroupPromotions {
    data class Admission(val allowed: Int, val queued: Int, val existing: Int, val blocked: Int, val held: Int, val full: Int) {
        fun asMap(): Map<String, Int> = mapOf("allowed" to allowed, "queued" to queued,
            "existing" to existing, "blocked" to blocked, "held" to held, "full" to full)
        fun message() = "Group promotions: $queued queued, $existing already queued, $blocked need identity review, $held on hold, $full could not fit in the queue. Check the confirmed delivery for each group."
    }
    internal fun eligible(entry: DirectoryEntry, directory: ContactDirectory): Boolean =
        entry.isGroup && entry.canSend && entry.ambiguity == Ambiguity.UNIQUE &&
            !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(entry.displayName) &&
            !co.sanaa.agent.actions.WhatsAppTargetMatching.isTruncated(entry.displayName) &&
            (directory.authorizeOutgoingSend(entry.displayName, null, entry.displayName, true) as? DispatchDecision.Allowed)
                ?.entry?.id == entry.id

    @Synchronized fun queue(runtime: AgentRuntime, request: GroupPromotionCommand.Request, requestId: String): Admission {
        check(runtime.config.ownerAllowsWork()) { "Amara is paused" }
        check(runtime.config.whatsAppAutomationEnabled && runtime.config.whatsAppGroupsEnabled) { "Enable WhatsApp Autopilot and group promotions first" }
        require(requestId.isNotBlank())
        val allowed = runtime.contacts.listAll().filter { it.isGroup && runtime.groupSettings.allows(it, "promote") }
        var queued = 0
        var existing = 0
        var blocked = 0
        var held = 0
        var full = 0
        for (entry in allowed) {
            request.intervalMinutes?.let { runtime.groupSettings.update(runtime.contacts,entry.id,"intervalMinutes",it) }
            if (!eligible(entry, runtime.contacts)) { blocked++; continue }
            // Scheduled read-only checks continue through the group work source.
            if (!request.reset && runtime.groupSettings.row(entry)["paused"] == true) { held++; continue }
            val pending = runtime.workQueue.groupPromotionRequests()[entry.id] in setOf("PENDING", "IN_FLIGHT")
            if (pending) { existing++; continue }
            val payload = JSONObject().put("group_id",entry.id).put("group_target",entry.displayName)
                .put("owner_group_batch",true).put("owner_command",true)
                .put("owner_always_on",runtime.config.whatsAppAlwaysOn)
                .put("owner_reset_campaign",request.reset)
            val key="owner-group-batch:${ContentHashing.hash(requestId)}:${ContentHashing.hash(entry.id)}"
            val result = runtime.workQueue.offer(WorkItem(key, Domain.WHATSAPP, WorkKind.WA_BROADCAST, payload,
                baseValueKes=1000.0, urgencyHalfLifeHours=8.0, estimatedScreenSeconds=120,
                requires=setOf(Capability.SCREEN,Capability.NETWORK,Capability.CONSENT_TIER_2), riskTier=RiskTier.MEDIUM))
            when(result) {
                WorkQueue.OfferResult.ACCEPTED -> {
                    queued++
                }
                WorkQueue.OfferResult.DEDUPED -> existing++
                else -> full++
            }
        }
        val admission=Admission(allowed.size,queued,existing,blocked,held,full)
        runtime.evaluation.record("owner_group_promotions_queued",fields=JSONObject(admission.asMap())
            .put("reset",request.reset).put("interval_minutes",request.intervalMinutes ?: JSONObject.NULL)
            .put("delivery_verified",false))
        if(queued>0 || existing>0) runtime.workLoop.wake(WakeReason.ExternalEvent("owner_group_promotions",requestId))
        return admission
    }
}
