package co.sanaa.agent.core.work

import co.sanaa.agent.core.*
import org.json.JSONObject
import java.io.File

/** The owner's rollout applies only to the enrolled installation and signed shop. */
internal class DistributionHistory(private val runtime: AgentRuntime) {
    private val context get() = runtime.applicationContext
    private val prefs by lazy { context.getSharedPreferences("distribution_cycles", 0) }
    private val archive by lazy { OwnerBacklogArchive(context) }

    companion object {
        fun enabled(context: android.content.Context, scope: String): Boolean =
            scope.isNotBlank() && runCatching {
                File(context.noBackupFilesDir, "distribution-v1").readText().trim() == ContentHashing.hash(scope)
            }.getOrDefault(false)

        fun eligible(effect: SideEffectTransaction): Boolean =
            effect.state == SideEffectState.UNCERTAIN && effect.evidence.startsWith("verified=false; confidence=") &&
                !effect.evidence.contains("orphan", true) && effect.contentHash.isNotBlank() &&
                effect.capability in setOf(CapabilityIds.POST_WHATSAPP_MEDIA_STATUS, CapabilityIds.POST_TIKTOK,
                    CapabilityIds.POST_TIKTOK_STORY, CapabilityIds.BROADCAST_GROUP_WHATSAPP, CapabilityIds.POST_WHATSAPP_GROUP_STATUS)

        fun rounds(previous: Int, updated: Long, now: Long) =
            if (updated > 0 && now - updated >= 86_400_000L) 4 else (previous + 1).coerceIn(1,4)

        fun scopeOf(payload: JSONObject?): String = payload?.optString("shop_scope").orEmpty()
            .ifBlank { payload?.optString("posting_shop").orEmpty() }
    }

    /** One observation per actual discovery pass. No network, UI or active job mutation. */
    fun observe(now: Long) {
        if (!runtime.config.ownerAllowsWork()) return
        val scope = TerminalShopIdentity.observedScopeHint(context) ?: return
        if (!enabled(context,scope) || TerminalShopIdentity.readFresh(context).scope != scope) return
        val effects = runtime.memory.unknownReceipts()
        val payloads = effects.map { it.idempotencyKey }.chunked(300).flatMap { keys ->
            val slots=keys.joinToString(",") { "?" }
            runtime.workQueue.readableDatabase.rawQuery("SELECT dedupe_key,payload FROM work_items WHERE dedupe_key IN ($slots)",
                keys.toTypedArray()).use { c -> buildList {
                while(c.moveToNext()) add(c.getString(0) to JSONObject(c.getString(1)))
            } }
        }.toMap()
        val outbox = runtime.backend.eventOutbox
        val reports = mutableListOf<HistorySignal>()
        val edit = prefs.edit()
        val retire = mutableListOf<SideEffectTransaction>()
        val blockedGroups = mutableSetOf<String>()
        val groupReceipts = mutableMapOf<String,MutableList<SideEffectTransaction>>()
        for (effect in effects) {
            val payload = payloads[effect.idempotencyKey]
            val origin = scopeOf(payload)
            if (origin.isNotBlank() && origin != scope) continue
            val fingerprint = OwnerBacklogArchive.fingerprint(effect)
            val archived = archive.contains(effect)
            val count = if (archived) 4 else rounds(prefs.getInt(fingerprint,0), effect.updatedAt, now)
            if (!archived && eligible(effect)) {
                if (count == 4 && now > effect.updatedAt) retire.add(effect)
                else edit.putInt(fingerprint,count)
            }
            if (effect.capability == CapabilityIds.BROADCAST_GROUP_WHATSAPP) {
                groupReceipts.getOrPut(effect.target) { mutableListOf() }.add(effect)
                if (!archived && effect !in retire) blockedGroups.add(effect.target)
            }
            reports.add(HistorySignal(fingerprint, effect.capability, effect.updatedAt, count,
                if (eligible(effect)) "delivery_unconfirmed" else "receipt_review", origin.isBlank()))
        }
        edit.apply()
        // Archival never rewrites an effect or drops its exact key/content from the ledger.
        // Persist Status exclusions before removing a channel-level hold.
        val status = retire.filter { it.capability == CapabilityIds.POST_WHATSAPP_MEDIA_STATUS }
        if (status.isNotEmpty()) OwnerStatusCampaignRestart(context).exclude(scope,
            status.mapNotNull { runtime.workQueue.boundPayload(it.idempotencyKey) })
        if (retire.isNotEmpty()) {
            archive.retireObserved(retire,now)
            runtime.evaluation.record("distribution_history_archived", fields=JSONObject()
                .put("count",retire.size).put("delivery_verified",false).put("send_attempted",false))
        }
        if (runtime.config.whatsAppGroupsEnabled) {
            for (entry in runtime.contacts.listAll().filter { it.isGroup && it.displayName in groupReceipts.keys }) {
                if (entry.displayName in blockedGroups || !runtime.groupSettings.allows(entry,"promote") ||
                    !OwnerGroupPromotions.eligible(entry,runtime.contacts)) continue
                val row = runtime.groupSettings.row(entry)
                if (row["paused"] != true || row["priorDeliveryHold"] != true) continue
                val prior = runtime.memory.groupRecoveryCandidates(entry.aliases + entry.displayName)
                val sameName = groupReceipts.getValue(entry.displayName)
                if (prior.toSet() != sameName.toSet() || sameName.any { !archive.contains(it) }) continue
                val held = sameName.filterNot { receipt ->
                    val payload=payloads[receipt.idempotencyKey]
                    payload!=null && payload.optString("group_id")==entry.id && scopeOf(payload)==scope &&
                        runtime.groupReconciliation.provesDelivered(receipt,entry.id,scope,payload.optString("message"))
                }
                if (ArchivedGroupSchedule(context).remember(entry.id, entry.displayName, scope, held, now))
                    runtime.groupSettings.requestRecovery(entry)
            }
        }
        runtime.workQueue.readableDatabase.rawQuery(
            "SELECT kind,dedupe_key,attempt,payload,created_at FROM work_items WHERE status='NEEDS_REVIEW' OR (status='OWNER_CLOSED' AND instr(payload,'request_preserved_in_recovery_case')>0)",null).use { c ->
            while (c.moveToNext()) {
                val p = runCatching { JSONObject(c.getString(3)) }.getOrNull() ?: continue
                val origin = scopeOf(p)
                if (origin.isNotBlank() && origin != scope) continue
                val reason = p.optString("review_reason")
                val code = outbox.safeReasonCode(reason) ?: when {
                    "remains collapsed" in reason -> "origin_collapsed"
                    "stale draft" in reason -> "stale_draft"
                    p.optBoolean("manager_report") -> "manager_report_review"
                    "changed" in reason.lowercase() -> "context_changed"
                    "unverified" in reason.lowercase() -> "delivery_unconfirmed"
                    else -> "work_needs_review"
                }
                val at = p.optLong("review_at",c.getLong(4))
                reports.add(HistorySignal(ContentHashing.hash(c.getString(1)+":"+at), c.getString(0).lowercase(),
                    at, runtime.workQueue.reviewRounds(p,c.getInt(2)), code, origin.isBlank()))
            }
        }
        if(runtime.config.telemetryOptIn && runtime.config.configSyncEnabled && outbox.enqueueHistory(scope,reports)>0)
            runtime.requestEventSync()
    }
}

internal data class HistorySignal(val key:String, val operation:String, val at:Long, val rounds:Int,
    val reason:String, val unbound:Boolean) {
    fun facts() = JSONObject().put("retry_count",rounds.coerceIn(0,4))
        .put("trace_step",if(unbound) "device_history" else "shop_history")
        .put("outcome","unresolved").put("elapsed_ms",(System.currentTimeMillis()-at).coerceAtLeast(0))
    val platform get() = when {
        operation.startsWith("wa_") || "whatsapp" in operation -> "whatsapp"
        "tiktok" in operation -> "tiktok"
        "youtube" in operation -> "youtube"
        "instagram" in operation -> "instagram"
        else -> "local"
    }
}
