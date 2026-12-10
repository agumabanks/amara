package co.sanaa.agent.core.work

import android.content.Context
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.QuietHoursPolicy
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class NightlyDoctorResult(
    val ran: Boolean,
    val reason: String,
    val learned: Int = 0,
    val compacted: Int = 0,
    val clearedStaleWaits: Int = 0,
)

/** Quiet-hours maintenance. It learns and reconciles state, never invents delivery proof. */
class NightlyDoctorCleanup(private val context: Context) {
    companion object {
        private val maintenanceLock = Mutex()
        internal fun canRetireOldEffects(effects: List<co.sanaa.agent.core.SideEffectTransaction>, now: Long): Boolean =
            effects.isNotEmpty() && effects.all {
                it.capability == co.sanaa.agent.core.CapabilityIds.BROADCAST_GROUP_WHATSAPP &&
                    it.state == co.sanaa.agent.core.SideEffectState.UNCERTAIN && it.createdAt < now - 86_400_000L
            }
        /** Explicit owner maintenance preference overrides a stale commercial-policy zone. */
        internal fun ownerZone(explicit: String?, commercial: String?): ZoneId? =
            sequenceOf(explicit, commercial).filterNotNull().filter(String::isNotBlank)
                .mapNotNull { runCatching { ZoneId.of(it) }.getOrNull() }.firstOrNull()
        fun diagnostics(context: Context): Map<String, Any> {
            val prefs = context.getSharedPreferences("nightly_doctor", Context.MODE_PRIVATE)
            return mapOf("lastCheckAt" to prefs.getLong("last_check_at", 0L),
                "lastCheckReason" to prefs.getString("last_check_reason", "not_checked").orEmpty(),
                "lastRunAt" to prefs.getLong("last_run_at", 0L),
                "lastSessionDay" to prefs.getString("last_run_day", "").orEmpty())
        }
        /** A quiet interval crossing midnight is one maintenance session. */
        internal fun sessionDay(now: Long, zone: ZoneId, quiet: QuietHoursPolicy): String? {
            val local = Instant.ofEpochMilli(now).atZone(zone)
            if (!quiet.contains(local.toLocalTime())) return null
            val date = if (quiet.start > quiet.end && local.toLocalTime() < quiet.end) local.toLocalDate().minusDays(1) else local.toLocalDate()
            return date.toString()
        }
    }
    private val prefs = context.getSharedPreferences("nightly_doctor", Context.MODE_PRIVATE)

    suspend fun run(runtime: AgentRuntime, now: Long = System.currentTimeMillis()): NightlyDoctorResult =
        maintenanceLock.withLock {
            try {
                runOnce(runtime, now).also { recordCheck(it.reason, now) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (busy:MaintenanceDeferred) {
                recordCheck(busy.reason,now)
                NightlyDoctorResult(false,busy.reason)
            }
            catch (error: Exception) {
                recordCheck("failed:${error.javaClass.simpleName}", now)
                throw error
            }
        }

    private fun recordCheck(reason: String, now: Long) {
        check(prefs.edit().putLong("last_check_at", now).putString("last_check_reason", reason).commit())
    }

    private suspend fun runOnce(runtime: AgentRuntime, now: Long): NightlyDoctorResult {
        if (!runtime.config.nightlyDoctorEnabled) return NightlyDoctorResult(false, "disabled")
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return NightlyDoctorResult(false, "owner_off")
        val quiet = QuietHoursPolicy.parse(runtime.config.quietHoursStart, runtime.config.quietHoursEnd)
            ?: return NightlyDoctorResult(false, "invalid_quiet_hours")
        val zone = ownerZone(prefs.getString("owner_timezone", null), runtime.commercialPolicy()?.ownerTimeZoneId)
            ?: return NightlyDoctorResult(false, "owner_timezone_missing")
        val day = sessionDay(now, zone, quiet)
            ?: return NightlyDoctorResult(false, "outside_quiet_hours")
        val policyVersion = if (prefs.getBoolean("all_channel_backlog_cleanup", false)) 3 else 1
        if (prefs.getString("last_run_day", "") == day && prefs.getInt("last_policy_version", 1) == policyVersion)
            return NightlyDoctorResult(false, "already_ran_today")

        val quietStart = java.time.LocalDate.parse(day).atTime(quiet.start).atZone(zone).toInstant().toEpochMilli()
        val blockers = runtime.workBlockers.rows()
        blockers.forEach { row ->
            runtime.learningLoop.recordAction(
                actionType = "NIGHTLY_BLOCKER_LEARNING",
                domain = "INTERNAL",
                success = false,
                details = "${row["task"]}: ${row["reason"]}",
            )
        }
        val backlog = if (prefs.getBoolean("all_channel_backlog_cleanup", false))
            OwnerBacklogCleanup(context).run(runtime, quietStart, now,promotionalOnly=true) else org.json.JSONObject()
        val maintenance=runtime.queue.withExclusiveDeviceAction {
            MaintenanceReadiness.blocker(co.sanaa.agent.core.OwnerPower(context).isOn(),runtime.workQueue.activeClaimCount(now),runtime.memory.allSideEffectTransactions())?.let { throw MaintenanceDeferred(it) }
            val reclaimed=co.sanaa.agent.actions.BoundMediaCleanupPolicy(context.filesDir,runtime.memory,runtime.workQueue).reclaimOldVerified(now)
            val released=if(prefs.getBoolean("all_channel_backlog_cleanup",false)) runtime.safetyGovernor.resetPublishingBefore(quietStart) else 0
            val draftSaved=if(runtime.workLoop.idleForQuietMaintenance()) kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                co.sanaa.agent.actions.TikTokSocialSurface(runtime.actions).saveObservedResumeDraft()
            } ?: false else false
            org.json.JSONObject(reclaimed).put("old_publishing_cooldowns_reset",released).put("unfinished_popup_saved",draftSaved)
        }
        // Owner-enabled nightly housekeeping closes stale group review tasks,
        // not their delivery receipts. Preserve learning before removing holds.
        val retiredGroupReviews = runtime.queue.withExclusiveDeviceAction {
            val cutoff = now - 86_400_000L
            val scope = runCatching { co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope }.getOrNull()
            if (scope != null) for (entry in runtime.contacts.listAll().filter {
                it.isGroup && it.canSend && it.ambiguity == co.sanaa.agent.core.Ambiguity.UNIQUE &&
                    runtime.groupSettings.allows(it, "promote") &&
                    !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(it.displayName)
            }) {
                val targets = entry.aliases + entry.displayName
                val effects = runtime.memory.activeSideEffectTransactions().filter {
                    it.capability == co.sanaa.agent.core.CapabilityIds.BROADCAST_GROUP_WHATSAPP && it.target in targets &&
                        it.state in setOf(co.sanaa.agent.core.SideEffectState.UNCERTAIN,
                            co.sanaa.agent.core.SideEffectState.ACTING, co.sanaa.agent.core.SideEffectState.VERIFICATION_PENDING)
                }
                if (effects.isEmpty()) {
                    val row = runtime.groupSettings.row(entry)
                    if (row["paused"] == true && co.sanaa.agent.modules.GroupRecoveryPolicy.canRetry(
                            row["lastWorkKey"].toString(), row["lastDispatchState"].toString(), false))
                        runtime.groupSettings.update(runtime.contacts, entry.id, "resume", true)
                    continue
                }
                // A fresh uncertainty or active send is not an old failure to retire.
                if (!canRetireOldEffects(effects, now)) continue
                val listings = mutableSetOf<String>()
                val captions = mutableSetOf<String>()
                for (effect in effects) runtime.workQueue.readableDatabase.rawQuery(
                    "SELECT payload FROM work_items WHERE dedupe_key=?", arrayOf(effect.idempotencyKey)
                ).use { rows -> if (rows.moveToFirst()) {
                    val payload = org.json.JSONObject(rows.getString(0))
                    payload.optString("listing_id").takeIf(String::isNotBlank)?.let(listings::add)
                    payload.optString("message").takeIf(String::isNotBlank)?.let {
                        captions.add(co.sanaa.agent.core.ContentHashing.hash(it))
                    }
                } }
                val pending = runtime.workQueue.allPending().filter {
                    it.kind == WorkKind.WA_BROADCAST && it.payload.optString("group_target") in targets && it.createdAt < cutoff
                }
                pending.forEach { runtime.workQueue.archivePending(it.dedupeKey) }
                co.sanaa.agent.core.OwnerGroupCampaignRestart(context).authorize(entry.id, scope, effects, listings, captions, now)
                runtime.groupSettings.update(runtime.contacts, entry.id, "resume", true)
                runtime.groupSettings.recordCheck(entry, true,
                    "Owner-enabled nightly reset retired old campaign work. ${effects.size} original receipts remain unknown; next campaign must verify its destination again.")
            }
            val keys = runtime.workQueue.readableDatabase.rawQuery(
                "SELECT dedupe_key,payload FROM work_items WHERE kind='WA_BROADCAST' AND status='NEEDS_REVIEW' AND created_at<? LIMIT 1000",
                arrayOf(cutoff.toString()),
            ).use { rows -> buildList {
                while (rows.moveToNext()) {
                    val payload = org.json.JSONObject(rows.getString(1))
                    val receipt=runtime.memory.findSideEffectTransaction(rows.getString(0))
                    val safeReceipt=receipt==null || receipt.state !in setOf(
                        co.sanaa.agent.core.SideEffectState.ACTING,co.sanaa.agent.core.SideEffectState.VERIFICATION_PENDING) &&
                        receipt.createdAt < cutoff
                    if (safeReceipt && payload.optString("group_id").isNotBlank() && payload.optString("group_target").isNotBlank() &&
                        !payload.optBoolean("status_media")) add(rows.getString(0))
                }
            } }
            runtime.workQueue.closeReviews(keys, "no_longer_needed")
        }
        val compacted = runtime.workQueue.compactPendingBacklog()
        val cleared = runtime.workBlockers.clearStaleWaits(runtime.workQueue.activeScopes())
        runtime.health.run()
        val report = org.json.JSONObject().put("session_day",day).put("timezone",zone.id)
            .put("observed_at",now).put("blockers",org.json.JSONArray(blockers))
            .put("compacted_pending",compacted).put("cleared_stale_waits",cleared)
            .put("retired_group_reviews", retiredGroupReviews).put("owner_backlog", backlog).put("maintenance",maintenance)
            .put("delivery_claim", "Maintenance counts are not successful sends or sales; uncertain work remains held")
        check(prefs.edit().putString("report:$day",report.toString()).putString("last_run_day", day).putLong("last_run_at", now).putInt("last_policy_version", policyVersion).commit())
        runtime.evaluation.record(
            "nightly_doctor_cleanup",
            fields = org.json.JSONObject()
                .put("learned_blockers", blockers.size)
                .put("compacted_pending", compacted)
                .put("cleared_stale_waits", cleared)
                .put("retired_group_reviews", retiredGroupReviews)
                .put("quiet_start", runtime.config.quietHoursStart)
                .put("quiet_end", runtime.config.quietHoursEnd),
        )
        return NightlyDoctorResult(true, "completed", blockers.size, compacted, cleared)
    }
}
