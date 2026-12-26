package co.sanaa.agent.core

import co.sanaa.agent.core.work.*
import org.json.JSONObject

/** Queue each permitted destination independently; this entry point never taps Send. */
internal object OwnerGroupPromotions {
    data class Admission(val allowed: Int, val queued: Int, val existing: Int, val blocked: Int, val held: Int, val full: Int, val destinations: List<Map<String,String>> = emptyList()) {
        fun counts(): Map<String, Int> = mapOf("allowed" to allowed, "queued" to queued,
            "existing" to existing, "blocked" to blocked, "held" to held, "full" to full)
        fun asMap(): Map<String,Any> = counts() + ("destinations" to destinations)
        fun message() = "Group promotions: $queued queued, $existing already queued, $blocked need identity review, $held on hold, $full could not fit in the queue. Check the confirmed delivery for each group."
    }
    internal fun eligible(entry: DirectoryEntry, directory: ContactDirectory): Boolean =
        entry.isGroup && entry.canSend && entry.ambiguity == Ambiguity.UNIQUE &&
            !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(entry.displayName) &&
            !co.sanaa.agent.actions.WhatsAppTargetMatching.isTruncated(entry.displayName) &&
            (directory.authorizeOutgoingSend(entry.displayName, null, entry.displayName, true) as? DispatchDecision.Allowed)
                ?.entry?.id == entry.id

    internal fun canRecheck(entry:DirectoryEntry,row:Map<String,Any>,receipt:SideEffectTransaction?):Boolean {
        // The latest attempt may be verified or pre-send while an older receipt
        // still holds this group. Keep that check on the read-only recovery path.
        if (row["priorDeliveryHold"] == true || row["needsRecoveryReview"] == true) return false
        val workKey = (row["lastWorkKey"] as? String).orEmpty()
        val verified = receipt?.let { it.idempotencyKey == workKey && it.state == SideEffectState.VERIFIED &&
            it.capability == CapabilityIds.BROADCAST_GROUP_WHATSAPP && it.target in (entry.aliases + entry.displayName) } == true
        return co.sanaa.agent.modules.GroupRecoveryPolicy.canResumeFuture(
            workKey,(row["lastDispatchState"] as? String).orEmpty(),false,verified)
    }

    internal fun canRetryUnsent(groupId:String,key:String,status:String,payload:JSONObject?,
        effect:SideEffectTransaction?,outcome:String):Boolean =
        groupId.isNotBlank() && key.startsWith("owner-group-batch:") && status=="COMPLETED" && effect==null &&
            outcome==ModuleActivityStore.Receipt.OUTCOME_FAILED_BEFORE_DISPATCH && payload!=null &&
            payload.optString("group_id")==groupId && payload.optBoolean("owner_group_batch") && payload.optBoolean("owner_command")

    @Synchronized fun retryUnsent(runtime:AgentRuntime,groupId:String):Boolean {
        check(runtime.config.ownerAllowsWork() && runtime.config.whatsAppGroupsEnabled)
        check(!CreativeQualityHold(runtime.applicationContext).active)
        val entry=requireNotNull(runtime.contacts.byId(groupId))
        check(runtime.groupSettings.allows(entry,"promote") && eligible(entry,runtime.contacts))
        val request=requireNotNull(runtime.workQueue.groupPromotionRequestDetails()[groupId])
        val outcome=ModuleActivityStore(runtime.applicationContext).use { it.receiptOutcome(request.first) }
        check(canRetryUnsent(groupId,request.first,request.second,runtime.workQueue.boundPayload(request.first),
            runtime.memory.findSideEffectTransaction(request.first),outcome)) { "Only a confirmed unsent request can be retried" }
        check(runtime.workQueue.retryUnsentOwnerGroup(request.first,groupId,System.currentTimeMillis())) { "This request changed; refresh its result" }
        runtime.evaluation.record("owner_group_unsent_retry_queued",request.first,JSONObject()
            .put("dispatch_attempted",false).put("receipt_changed",false))
        runtime.workLoop.wake(WakeReason.ExternalEvent("owner_group_unsent_retry",request.first))
        return true
    }

    @Synchronized fun queue(runtime: AgentRuntime, request: GroupPromotionCommand.Request, requestId: String): Admission {
        check(runtime.config.ownerAllowsWork()) { "Amara is paused" }
        check(runtime.config.whatsAppGroupsEnabled) { "Enable WhatsApp group promotions first" }
        require(requestId.isNotBlank())
        val allowed = runtime.contacts.listAll().filter { it.isGroup && runtime.groupSettings.allows(it, "promote") }
        val destinations = mutableListOf<Map<String,String>>()
        fun note(entry:DirectoryEntry,state:String,detail:String) { destinations.add(mapOf("id" to entry.id,"name" to entry.displayName,"state" to state,"detail" to detail)) }
        var queued = 0
        var existing = 0
        var blocked = 0
        var held = 0
        var full = 0
        val pendingRequests=runtime.workQueue.groupPromotionRequests()
        for (entry in allowed) {
            request.intervalMinutes?.let { runtime.groupSettings.update(runtime.contacts,entry.id,"intervalMinutes",it) }
            if (!eligible(entry, runtime.contacts)) { blocked++; note(entry,"review","Exact group identity or posting permission needs review"); continue }
            // Scheduled read-only checks continue through the group work source.
            val row = runtime.groupSettings.row(entry)
            if (!request.reset && row["paused"] == true &&
                !canRecheck(entry,row,runtime.memory.findSideEffectTransaction(row["lastWorkKey"].toString()))) {
                held++
                note(entry,"held", if (row["needsRecoveryReview"] == true)
                    "Four attempts failed. Review the group and run a read-only check."
                    else "Earlier delivery needs review before another ad")
                continue
            }
            val pending = pendingRequests[entry.id] in setOf("PENDING", "IN_FLIGHT")
            if (pending) { existing++; note(entry,"pending","A request for this group is already waiting or running"); continue }
            val payload = JSONObject().put("group_id",entry.id).put("group_target",entry.displayName)
                .put("owner_group_batch",true).put("owner_command",true)
                .put("owner_always_on",true)
                .put("owner_reset_campaign",request.reset)
            val key="owner-group-batch:${ContentHashing.hash(requestId)}:${ContentHashing.hash(entry.id)}"
            val result = runtime.workQueue.offer(WorkItem(key, Domain.WHATSAPP, WorkKind.WA_BROADCAST, payload,
                baseValueKes=1000.0, urgencyHalfLifeHours=8.0, estimatedScreenSeconds=120,
                requires=setOf(Capability.SCREEN,Capability.NETWORK,Capability.CONSENT_TIER_2), riskTier=RiskTier.MEDIUM))
            when(result) {
                WorkQueue.OfferResult.ACCEPTED -> {
                    queued++; note(entry,"queued","Waiting for the phone, then posting to this group")
                }
                WorkQueue.OfferResult.DEDUPED -> { existing++; note(entry,"pending","A request for this group already exists") }
                else -> { full++; note(entry,"full","Queue is full; this group was not added") }
            }
        }
        val admission=Admission(allowed.size,queued,existing,blocked,held,full,destinations)
        runtime.evaluation.record("owner_group_promotions_queued",fields=JSONObject(admission.counts())
            .put("reset",request.reset).put("interval_minutes",request.intervalMinutes ?: JSONObject.NULL)
            .put("delivery_verified",false))
        if(queued>0 || existing>0) runtime.workLoop.wake(WakeReason.ExternalEvent("owner_group_promotions",requestId))
        return admission
    }
}
