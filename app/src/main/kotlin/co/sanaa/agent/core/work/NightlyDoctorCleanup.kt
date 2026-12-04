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
        internal fun previousDayUnknownGroupEffects(
            effects: List<co.sanaa.agent.core.SideEffectTransaction>, cutoff: Long,
        ) = effects.filter {
            it.capability == co.sanaa.agent.core.CapabilityIds.BROADCAST_GROUP_WHATSAPP &&
                it.state == co.sanaa.agent.core.SideEffectState.UNCERTAIN &&
                it.createdAt < cutoff && it.updatedAt < cutoff
        }
        /** Explicit owner maintenance preference overrides a stale commercial-policy zone. */
        internal fun ownerZone(explicit: String?, commercial: String?): ZoneId? =
            sequenceOf(explicit, commercial).filterNotNull().filter(String::isNotBlank)
                .mapNotNull { runCatching { ZoneId.of(it) }.getOrNull() }.firstOrNull()
        fun diagnostics(context: Context): Map<String, Any> {
            val prefs = context.getSharedPreferences("nightly_doctor", Context.MODE_PRIVATE)
            val config = co.sanaa.agent.core.SecureConfig(context)
            val report = runCatching { org.json.JSONObject(prefs.getString("report:" + prefs.getString("last_run_day", ""), "{}")!!) }.getOrDefault(org.json.JSONObject())
            val maintenance = report.optJSONObject("maintenance") ?: org.json.JSONObject()
            val backlog = report.optJSONObject("owner_backlog") ?: org.json.JSONObject()
            return mapOf("enabled" to config.nightlyDoctorEnabled,
                "quietStart" to config.quietHoursStart, "quietEnd" to config.quietHoursEnd,
                "timezone" to prefs.getString("owner_timezone", "").orEmpty(),
                "retireOldPromotionalWork" to prefs.getBoolean("all_channel_backlog_cleanup", false),
                "learnedBlockers" to report.optInt("learned_blockers", report.optJSONArray("blockers")?.length() ?: 0),
                "compactedPending" to report.optInt("compacted_pending"),
                "clearedStaleWaits" to report.optInt("cleared_stale_waits"),
                "closedOldReviews" to backlog.optInt("closed_reviews"),
                "archivedUnknownPromotions" to backlog.optInt("retired_uncertain"),
                "freedMediaBytes" to (maintenance.optLong("reclaimedBytes")+(backlog.optJSONObject("media_cleanup")?.optLong("reclaimedBytes") ?: 0L)),
                "orphanedActionsHeld" to report.optInt("orphaned_actions_held"),
                "customerAttemptsPreserved" to report.optInt("customer_attempts_preserved"),
                "customerRecoveryEnabled" to prefs.getBoolean("customer_backlog_cleanup",false),
                "lastCheckAt" to prefs.getLong("last_check_at", 0L),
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
        val policyVersion = 7
        if (prefs.getString("last_run_day", "") == day && prefs.getInt("last_policy_version", 1) == policyVersion)
            return NightlyDoctorResult(false, "already_ran_today")

        // The current local midnight is the day boundary. A cross-midnight quiet
        // session may start the prior evening, but only yesterday's completed
        // work is eligible for carry-forward.
        val dayCutoff = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        // A deferred sweep must not repeatedly learn identical failures. Do not
        // touch a live job; only old, ownerless transaction states may be held.
        val orphaned = runtime.queue.withExclusiveDeviceAction {
            if (!runtime.workLoop.idleForQuietMaintenance()) throw MaintenanceDeferred("waiting_for_current_work")
            runtime.memory.holdStaleOrphanTransactions(now - 2 * 3_600_000L, now)
        }
        val blockers = runtime.workBlockers.rows()
        var learned = 0
        val learnedKeys = prefs.getStringSet("learned:$day", emptySet()).orEmpty().toMutableSet()
        blockers.take(250).forEach { row ->
            val signature = co.sanaa.agent.core.ContentHashing.hash("${row["task"]}:${row["reason"]}")
            if (signature !in learnedKeys) {
                runtime.learningLoop.recordAction(
                    actionType = "NIGHTLY_BLOCKER_LEARNING", domain = "INTERNAL", success = false,
                    details = "${row["task"]}: ${row["reason"]}",
                )
                learnedKeys.add(signature)
                check(prefs.edit().putStringSet("learned:$day", learnedKeys).commit())
                learned++
            }
        }
        // General backlog retirement stays owner controlled. The narrow group
        // receipt carry-forward below is separately authorized by the owner here.
        val backlog = org.json.JSONObject().put("authorization_required", true)
        val receiptRecovery = runtime.queue.withExclusiveDeviceAction {
            if (!runtime.workLoop.idleForQuietMaintenance()) throw MaintenanceDeferred("waiting_for_current_work")
            MaintenanceReadiness.blocker(co.sanaa.agent.core.OwnerPower(context).isOn(),
                runtime.workQueue.activeClaimCount(now), runtime.memory.allSideEffectTransactions())
                ?.let { throw MaintenanceDeferred(it) }
            PreviousDayGroupReceiptRecovery(context).run(runtime, now, dayCutoff, zone.id)
        }
        val maintenance=runtime.queue.withExclusiveDeviceAction {
            MaintenanceReadiness.blocker(co.sanaa.agent.core.OwnerPower(context).isOn(),runtime.workQueue.activeClaimCount(now),runtime.memory.allSideEffectTransactions())?.let { throw MaintenanceDeferred(it) }
            val reclaimed=co.sanaa.agent.actions.BoundMediaCleanupPolicy(context.filesDir,runtime.memory,runtime.workQueue).reclaimOldVerified(now)
            val released=0
            val draftSaved=if(runtime.workLoop.idleForQuietMaintenance()) kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                co.sanaa.agent.actions.TikTokSocialSurface(runtime.actions).saveObservedResumeDraft()
            } ?: false else false
            org.json.JSONObject(reclaimed).put("old_publishing_cooldowns_reset",released).put("unfinished_popup_saved",draftSaved)
        }
        // Retain review responsibility and owner pause semantics. A failed attempt
        // may be compacted only by an explicit owner disposition, never by age.
        val retiredGroupReviews = 0
        val customerAttempts = 0
        val compacted = runtime.workQueue.compactPendingBacklog()
        val cleared = runtime.workBlockers.clearStaleWaits(runtime.workQueue.activeScopes())
        runtime.health.run()
        val report = org.json.JSONObject()
        report.put("session_day", day)
        report.put("timezone", zone.id)
        report.put("observed_at", now)
        report.put("blockers", org.json.JSONArray(blockers))
        report.put("learned_blockers", learned)
        report.put("orphaned_actions_held", orphaned)
        report.put("customer_attempts_preserved", customerAttempts)
        report.put("compacted_pending", compacted)
        report.put("cleared_stale_waits", cleared)
        report.put("retired_group_reviews", retiredGroupReviews)
        report.put("owner_backlog", backlog)
        report.put("whatsapp_receipt_recovery", receiptRecovery)
        report.put("maintenance", maintenance)
        report.put("delivery_claim", "Maintenance counts are not successful sends or sales; uncertain work remains held")
        check(prefs.edit().putString("report:$day",report.toString()).putString("last_run_day", day).putLong("last_run_at", now).putInt("last_policy_version", policyVersion).commit())
        val reportCutoff = java.time.LocalDate.parse(day).minusDays(30).toString()
        val cleanup = prefs.edit()
        prefs.all.keys.filter { it.startsWith("report:") || it.startsWith("learned:") }.forEach { key ->
            val storedDay = key.substringAfter(':')
            if (storedDay.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) && storedDay < reportCutoff) cleanup.remove(key)
        }
        check(cleanup.commit())
        runtime.evaluation.record(
            "nightly_doctor_cleanup",
            fields = org.json.JSONObject()
                .put("learned_blockers", learned)
                .put("compacted_pending", compacted)
                .put("cleared_stale_waits", cleared)
                .put("retired_group_reviews", retiredGroupReviews)
                .put("whatsapp_unknown_receipts_archived", receiptRecovery.optInt("archived_receipts"))
                .put("whatsapp_groups_resumed", receiptRecovery.optInt("groups_resumed"))
                .put("quiet_start", runtime.config.quietHoursStart)
                .put("quiet_end", runtime.config.quietHoursEnd),
        )
        return NightlyDoctorResult(true, "completed", learned, compacted, cleared)
    }
}
