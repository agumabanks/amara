package co.sanaa.agent.core.work

import android.content.Context
import co.sanaa.agent.core.*
import org.json.JSONObject

/** Local owner-authorized housekeeping: no UI interaction, external sends or fabricated receipts. */
class OwnerBacklogCleanup(private val context: Context) {
    suspend fun run(runtime: AgentRuntime, cutoff: Long, now: Long, promotionalOnly:Boolean=false, whatsAppOnly:Boolean=false): JSONObject = runtime.queue.withExclusiveDeviceAction {
        require(!whatsAppOnly || !promotionalOnly && cutoff in 1L..(now-86_400_000L)) { "WhatsApp cleanup requires an explicit cutoff at least one day old" }
        val running = runtime.workQueue.activeClaimCount(now)
        if(!whatsAppOnly && running==0 && runtime.workLoop.idleForQuietMaintenance())
            runtime.memory.holdStaleOrphanTransactions(now-2*3_600_000L,now)
        val effects = runtime.memory.allSideEffectTransactions()
        MaintenanceReadiness.blocker(OwnerPower(context).isOn(),running,effects)?.let { throw MaintenanceDeferred(it) }
        // Preserve the full pre-cleanup notice set before its bounded UI history changes.
        if (whatsAppOnly) {
            val snapshot = JSONObject().put("cutoff", cutoff).put("at", now)
                .put("blockers", org.json.JSONArray(runtime.workBlockers.rows()))
                .put("effects", org.json.JSONArray(effects.map { JSONObject()
                    .put("key",it.idempotencyKey).put("capability",it.capability).put("state",it.state.name)
                    .put("target",it.target).put("content_hash",it.contentHash).put("evidence",it.evidence)
                    .put("created_at",it.createdAt).put("updated_at",it.updatedAt) }))
            val directory=java.io.File(context.filesDir,"owner-maintenance-archives").apply { mkdirs() }
            val file=java.io.File(directory,"whatsapp-$cutoff-$now.json")
            java.io.FileOutputStream(file).use { output -> output.write(snapshot.toString().toByteArray()); output.fd.sync() }
        }
        val archive = OwnerBacklogArchive(context)
        val whatsappCapabilities=setOf(CapabilityIds.SEND_WHATSAPP,CapabilityIds.FOLLOW_UP_WHATSAPP,
            CapabilityIds.SEND_WHATSAPP_ATTACHMENT,CapabilityIds.REPLY_WHATSAPP,CapabilityIds.NOTIFY_OWNER_WHATSAPP,
            CapabilityIds.BROADCAST_GROUP_WHATSAPP,CapabilityIds.POST_WHATSAPP_STATUS,CapabilityIds.POST_WHATSAPP_MEDIA_STATUS)
        val retirementEffects=if(whatsAppOnly) effects.filter { it.capability in whatsappCapabilities } else if(promotionalOnly) effects.filter { it.capability in setOf(CapabilityIds.POST_TIKTOK,CapabilityIds.POST_INSTAGRAM,CapabilityIds.POST_TIKTOK_STORY,CapabilityIds.POST_YOUTUBE_SHORT,CapabilityIds.BROADCAST_GROUP_WHATSAPP,CapabilityIds.POST_WHATSAPP_STATUS,CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,CapabilityIds.TIKTOK_PUBLIC_COMMENT) } else effects
        val customerAttempts = if(!promotionalOnly && !whatsAppOnly) CustomerRecoveryCases(runtime.workQueue).archive(cutoff,now,runtime.memory.allSideEffectTransactions()) else 0
        val retired = archive.retire(retirementEffects, cutoff, now)
        // Never acquire the memory monitor while WorkQueue holds its monitor:
        // background media cleanup takes memory then queue to validate bindings.
        val activeEffectKeys=effects.filter { it.state in setOf(SideEffectState.CLAIMED,
            SideEffectState.ACTING,SideEffectState.VERIFICATION_PENDING) }.map { it.idempotencyKey }.toSet()
        val counts = runtime.workQueue.retireOwnerBacklog(cutoff, now,promotionalOnly,whatsAppOnly) { key ->
            key in activeEffectKeys || co.sanaa.agent.core.Redactor.redact(key) in activeEffectKeys
        }
        // Resume only an uncertainty hold belonging to an already permitted, exact group.
        // Destination verification and signed shop checks remain mandatory at dispatch.
        val scope = runCatching { TerminalShopIdentity.readFresh(context).scope }.getOrNull()
        var groups = 0
        if (scope != null) for (entry in runtime.contacts.listAll().filter {
            it.isGroup && it.canSend && it.ambiguity == Ambiguity.UNIQUE && runtime.groupSettings.allows(it, "promote") &&
                !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(it.displayName)
        }) {
            val row = runtime.groupSettings.row(entry)
            val relevant = effects.filter { it.capability == CapabilityIds.BROADCAST_GROUP_WHATSAPP &&
                it.target in entry.aliases + entry.displayName }
            val old = relevant.filter { archive.contains(it) }
            if (old.isEmpty() || row["lastDispatchState"] != "UNCERTAIN" || row["paused"] != true) continue
            if (!OwnerGroupCampaignRestart.canResumeArchivedHold(
                    row["lastWorkKey"] as? String ?: "", relevant, archive::contains)) continue
            val listings = mutableSetOf<String>(); val captions = mutableSetOf<String>()
            for (effect in old) runtime.workQueue.boundPayload(effect.idempotencyKey)?.let { payload ->
                payload.optString("listing_id").takeIf(String::isNotBlank)?.let(listings::add)
                payload.optString("message").takeIf(String::isNotBlank)?.let { captions.add(ContentHashing.hash(it)) }
            }
            val previous = OwnerGroupCampaignRestart(context).latest(entry.id)
            if (previous?.scope == scope) { listings.addAll(previous.excludedListings); captions.addAll(previous.excludedCaptions) }
            OwnerGroupCampaignRestart(context).authorize(entry.id, scope, old, listings, captions, now)
            runtime.groupSettings.update(runtime.contacts, entry.id, "resume", true)
            runtime.groupSettings.recordCheck(entry, false, "Owner retired old uncertain work; future ads require fresh destination verification")
            groups++
        }
        val activeScopes = runtime.workQueue.activeScopes()
        val notices = runtime.workBlockers.retireOwnerBacklog(cutoff, activeScopes, promotionalOnly,whatsAppOnly)
        val waits = if(whatsAppOnly) 0 else runtime.workBlockers.clearStaleWaits(activeScopes)
        val coverageArchived=if(whatsAppOnly) runtime.clientCoverage.archiveBefore(cutoff,now) else emptyList()
        coverageArchived.forEach { key -> runtime.workBlockers.clear("client-coverage:"+ContentHashing.hash(key),
            "Owner archived the historical inquiry; no answer or delivery is claimed.") }
        val casesArchived=if(whatsAppOnly) CustomerRecoveryCases(runtime.workQueue).retireOwnerBefore(cutoff,now) else 0
        val intakeArchived=if(whatsAppOnly) WhatsAppIntakeStore(context).use { it.archiveBefore(cutoff,now) } else 0
        val media=if(whatsAppOnly) emptyMap<String,Any>() else co.sanaa.agent.actions.BoundMediaCleanupPolicy(context.filesDir,runtime.memory,runtime.workQueue).reclaimOldVerified(now)
        val cooldowns=if(whatsAppOnly) 0 else runtime.safetyGovernor.resetPublishingBefore(cutoff)
        val result = JSONObject().put("whatsapp_only",whatsAppOnly).put("archived_intake",intakeArchived).put("archived_coverage",coverageArchived.size).put("archived_recovery_cases",casesArchived).put("media_cleanup",JSONObject(media)).put("old_cooldowns_reset",cooldowns).put("cutoff", cutoff).put("at", now).put("retired_uncertain", retired)
            .put("customer_attempts_preserved",customerAttempts).put("closed_reviews", counts.reviews).put("archived_pending", counts.pending)
            .put("archived_inbound", counts.inbound).put("resumed_uncertainty_groups", groups)
            .put("cleared_stale_waits", waits).put("archived_task_notices", notices).put("delivery_verified", false)
        check(context.getSharedPreferences("owner_backlog_archive", Context.MODE_PRIVATE).edit()
            .putString("last_cleanup", result.toString()).commit())
        runtime.evaluation.record("owner_backlog_cleanup", fields = result)
        result
    }
}
