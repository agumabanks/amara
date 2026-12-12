package co.sanaa.agent.core.work

import android.content.Context
import co.sanaa.agent.actions.WhatsAppReservedGroupTarget
import co.sanaa.agent.core.Ambiguity
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.DirectoryEntry
import co.sanaa.agent.core.OwnerBacklogArchive
import co.sanaa.agent.core.OwnerGroupCampaignRestart
import co.sanaa.agent.core.SideEffectTransaction
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.TerminalShopIdentity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId

/** Review yesterday's unknown group sends and release only a safe new-day campaign. */
internal class PreviousDayGroupReceiptRecovery(private val context: Context) {
    private data class RecoveryCounts(val rows: JSONArray, val resumed: Int)

    fun run(runtime: co.sanaa.agent.core.AgentRuntime, now: Long, cutoff: Long, timezone: String): JSONObject {
        val result = JSONObject()
        result.put("policy", "previous_local_day_unknown_receipts_v1")
        result.put("cutoff", cutoff)
        result.put("timezone", timezone)
        result.put("delivery_verified", false)

        val all = runtime.memory.allSideEffectTransactions()
        val old = NightlyDoctorCleanup.previousDayUnknownGroupEffects(all, cutoff)
        if (old.isEmpty()) {
            result.put("archived_receipts", 0)
            result.put("groups_resumed", 0)
            return result
        }

        val scope = try { TerminalShopIdentity.readFresh(context).scope }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { "" }
        val archive = OwnerBacklogArchive(context)
        val archivedCount = archive.retire(old, cutoff, now)
        val groupRecovery = recoverGroups(runtime, archive, scope, now, all)

        val worksheet = JSONObject()
        worksheet.put("schema_version", 1)
        worksheet.put("policy", "previous_local_day_unknown_receipts_v1")
        worksheet.put("created_at", now)
        worksheet.put("cutoff", cutoff)
        worksheet.put("timezone", timezone)
        worksheet.put("groups", groupRecovery.rows)
        worksheet.put("archived_receipts", archivedCount)
        worksheet.put("groups_resumed", groupRecovery.resumed)
        worksheet.put("delivery_verified", false)
        worksheet.put("learning", "Unknown outcomes are retained; they are not replayed or counted as delivered.")

        val directory = File(context.filesDir, "whatsapp-receipt-worksheets")
        if (!directory.exists()) check(directory.mkdirs())
        val localDay = Instant.ofEpochMilli(cutoff).atZone(ZoneId.of(timezone)).toLocalDate().minusDays(1)
        val output = File(directory, "receipt-review-$localDay.json")
        java.io.FileOutputStream(output).use { stream ->
            stream.write(worksheet.toString().toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }

        val event = JSONObject()
        event.put("policy", "previous_local_day_unknown_receipts_v1")
        event.put("archived_receipts", archivedCount)
        event.put("groups_resumed", groupRecovery.resumed)
        event.put("shop_scope_available", scope.isNotBlank())
        event.put("delivery_verified", false)
        event.put("worksheet", output.name)
        runtime.evaluation.record("whatsapp_previous_day_receipts_reviewed", fields = event)
        if (runtime.config.telemetryOptIn && runtime.config.configSyncEnabled) {
            runtime.backend.eventOutbox.enqueueWhatsAppReceiptReview(localDay.toString(), archivedCount,
                groupRecovery.resumed, ContentHashing.hash(worksheet.toString()))
        }

        result.put("archived_receipts", archivedCount)
        result.put("groups_resumed", groupRecovery.resumed)
        result.put("worksheet", output.name)
        result.put("delivery_verified", false)
        return result
    }

    /** An update can arrive after the nightly sweep. Observe existing archived evidence only.
     * No new archiving, campaign authorization, unpause, UI action or send occurs here. */
    fun checkExistingArchives(runtime: co.sanaa.agent.core.AgentRuntime, now: Long) {
        if (!runtime.config.ownerAllowsWork() || !runtime.config.whatsAppGroupsEnabled ||
            runtime.workQueue.activeClaimCount() != 0) return
        val archive = OwnerBacklogArchive(context)
        val history = ArchivedGroupSchedule(context)
        val ledger by lazy { runtime.memory.allSideEffectTransactions() }
        val scope by lazy { TerminalShopIdentity.readFresh(context).scope }
        var requested = 0
        for (entry in runtime.contacts.listAll()) {
            if (!eligibleDestination(runtime, entry)) continue
            val row = runtime.groupSettings.row(entry)
            if (row["paused"] != true || row["priorDeliveryHold"] != true) continue
            val old = archivedUnknownFor(runtime, entry, archive) ?: continue
            if (!old.all { OwnerBacklogArchive.eligible(it, now - 86_400_000L) }) continue
            if (!laterDeliveryProven(entry.id, entry.displayName, row["lastWorkKey"].toString(),
                    row["lastDispatchState"].toString(), row["lastAttempt"] as? Long ?: 0L, old, ledger)) continue
            if (!co.sanaa.agent.core.OwnerGroupPromotions.eligible(entry, runtime.contacts)) continue
            if (!runtime.config.ownerAllowsWork() || !runtime.config.whatsAppGroupsEnabled) break
            if (history.remember(entry.id, entry.displayName, scope, old, now)) {
                runtime.groupSettings.requestRecovery(entry)
                requested++
            }
        }
        runtime.evaluation.record("whatsapp_archived_schedule_inspection",
            fields = JSONObject().put("requested", requested).put("send_attempted", false))
    }

    private fun recoverGroups(runtime: co.sanaa.agent.core.AgentRuntime, archive: OwnerBacklogArchive,
        scope: String, now: Long, ledger: List<SideEffectTransaction>): RecoveryCounts {
        val rows = JSONArray()
        var resumed = 0
        val restart = OwnerGroupCampaignRestart(context)
        val entries = runtime.contacts.listAll()
        for (entry in entries) {
            if (!eligibleDestination(runtime, entry)) continue
            val old = archivedUnknownFor(runtime, entry, archive) ?: continue
            val settings = runtime.groupSettings.row(entry)
            if (settings["paused"] != true) continue
            val latestUnknown = latestReceiptIsIncluded(runtime, entry, old)
            if (!latestUnknown) {
                val key = settings["lastWorkKey"] as? String ?: continue
                if (settings["priorDeliveryHold"] != true || !laterDeliveryProven(
                        entry.id, entry.displayName, key, settings["lastDispatchState"].toString(),
                        settings["lastAttempt"] as? Long ?: 0L, old, ledger)) continue
            }
            rows.put(groupRow(entry, old))
            if (scope.isBlank()) continue
            val previous = restart.latest(entry.id)
            if (!latestUnknown && old.all { OwnerGroupCampaignRestart.permits(previous, entry.id, scope, now, it) }) continue
            if (!latestUnknown) {
                // A restart from another shop cannot authorize work here. Only mark historical
                // receipts for the current schedule. Keep the hold until live inspection succeeds.
                if (!co.sanaa.agent.core.OwnerGroupPromotions.eligible(entry, runtime.contacts)) continue
                val history = ArchivedGroupSchedule(context)
                if (history.remember(entry.id, entry.displayName, scope, old, now)) {
                    runtime.groupSettings.requestRecovery(entry)
                }
                continue
            }
            val exclusions = creativeExclusions(runtime, restart, entry, old, scope)
            restart.authorize(entry.id, scope, old, exclusions.first, exclusions.second, now)
            runtime.groupSettings.update(runtime.contacts, entry.id, "resume", true)
            runtime.groupSettings.recordCheck(entry, true, "Previous-day unknown receipts archived for review; fresh catalogue and exact-group checks required before a new send.")
            resumed++
        }
        return RecoveryCounts(rows, resumed)
    }

    private fun eligibleDestination(runtime: co.sanaa.agent.core.AgentRuntime, entry: DirectoryEntry): Boolean {
        if (!entry.isGroup) return false
        if (!entry.canSend) return false
        if (entry.ambiguity != Ambiguity.UNIQUE) return false
        if (!runtime.groupSettings.allows(entry, "promote")) return false
        if (WhatsAppReservedGroupTarget.matches(entry.displayName)) return false
        return true
    }

    private fun archivedUnknownFor(runtime: co.sanaa.agent.core.AgentRuntime, entry: DirectoryEntry,
        archive: OwnerBacklogArchive): List<co.sanaa.agent.core.SideEffectTransaction>? {
        val targets = entry.aliases + entry.displayName
        val effects = runtime.memory.groupRecoveryCandidates(targets)
        val result = mutableListOf<co.sanaa.agent.core.SideEffectTransaction>()
        for (effect in effects) {
            if (!isUnresolved(effect.state)) continue
            if (effect.state != SideEffectState.UNCERTAIN) return null
            if (!archive.contains(effect)) return null
            result.add(effect)
        }
        if (result.isEmpty()) return null
        return result
    }

    private fun latestReceiptIsIncluded(runtime: co.sanaa.agent.core.AgentRuntime, entry: DirectoryEntry,
        effects: List<co.sanaa.agent.core.SideEffectTransaction>): Boolean {
        val settings = runtime.groupSettings.row(entry)
        if (settings["lastDispatchState"] != "UNCERTAIN") return false
        val lastKey = settings["lastWorkKey"] as? String ?: return false
        if (lastKey.isBlank()) return false
        for (effect in effects) if (effect.idempotencyKey == lastKey) return true
        return false
    }

    private fun groupRow(entry: DirectoryEntry, effects: List<co.sanaa.agent.core.SideEffectTransaction>): JSONObject {
        var oldest = Long.MAX_VALUE
        var newest = 0L
        for (effect in effects) {
            if (effect.createdAt < oldest) oldest = effect.createdAt
            if (effect.createdAt > newest) newest = effect.createdAt
        }
        val row = JSONObject()
        row.put("group_id_hash", ContentHashing.hash(entry.id))
        row.put("unknown_receipts", effects.size)
        row.put("oldest_at", oldest)
        row.put("newest_at", newest)
        row.put("fresh_send_checks_required", true)
        row.put("delivery_verified", false)
        return row
    }

    private fun creativeExclusions(runtime: co.sanaa.agent.core.AgentRuntime, restart: OwnerGroupCampaignRestart,
        entry: DirectoryEntry, effects: List<co.sanaa.agent.core.SideEffectTransaction>, scope: String): Pair<Set<String>, Set<String>> {
        val listings = mutableSetOf<String>()
        val captions = mutableSetOf<String>()
        for (effect in effects) {
            val payload = runtime.workQueue.boundPayload(effect.idempotencyKey) ?: continue
            val listing = payload.optString("listing_id")
            if (listing.isNotBlank()) listings.add(listing)
            val message = payload.optString("message")
            if (message.isNotBlank()) captions.add(ContentHashing.hash(message))
        }
        val previous = restart.latest(entry.id)
        if (previous != null && previous.scope == scope) {
            listings.addAll(previous.excludedListings)
            captions.addAll(previous.excludedCaptions)
        }
        return Pair(listings, captions)
    }

    private fun isUnresolved(state: SideEffectState): Boolean = state == SideEffectState.CLAIMED ||
        state == SideEffectState.ACTING || state == SideEffectState.VERIFICATION_PENDING ||
        state == SideEffectState.UNCERTAIN
}

/** Queue payloads can expire. Require the exact scheduled group binding in the durable ledger. */
internal fun laterDeliveryProven(groupId: String, target: String, key: String, state: String,
    attemptedAt: Long, archived: List<SideEffectTransaction>, ledger: List<SideEffectTransaction>): Boolean {
    val binding = ContentHashing.hash("$groupId:$target")
    fun bound(value: String): Boolean {
        val parts = value.split(':')
        return parts.size == 3 && parts[0] == "wa-group-period" &&
            parts[1].toLongOrNull() != null && parts[2] == binding
    }
    if (!bound(key) || archived.isEmpty() || archived.any {
            it.state != SideEffectState.UNCERTAIN || it.capability != CapabilityIds.BROADCAST_GROUP_WHATSAPP ||
                it.target != target || it.idempotencyKey == key
        }) return false
    val newest = archived.maxOf { maxOf(it.createdAt, it.updatedAt) }
    if (state == "NOT_STARTED" && ledger.any { it.idempotencyKey == key }) return false
    return ledger.any {
        it.capability == CapabilityIds.BROADCAST_GROUP_WHATSAPP && it.target == target &&
            it.state == SideEffectState.VERIFIED && it.createdAt > newest && it.updatedAt <= attemptedAt &&
            bound(it.idempotencyKey) && (state == "NOT_STARTED" || state == "VERIFIED" && it.idempotencyKey == key)
    }
}
