package co.sanaa.agent.modules

import android.content.Context
import co.sanaa.agent.core.*
import org.json.JSONObject

/** Owner settings keyed by directory/origin ID, never display name. */
class WhatsAppGroupSettings(context: Context, private val now: () -> Long = System::currentTimeMillis) {
    companion object {
        const val STATUS_DEFAULT = 180
        val STATUS_MINUTES = setOf(0,120,180,240,300,360,720,1440)
    }
    private val prefs=context.getSharedPreferences("whatsapp_group_settings",Context.MODE_PRIVATE)

    private fun rounds(data: JSONObject): Int = data.optInt("failedRounds",
        maxOf(data.optInt("consecutiveFailures"), data.optInt("recoveryBackoffIndex")).coerceIn(0, 3))
    private fun exhausted(data: JSONObject) = rounds(data) >= 4

    /** Display evidence only; dispatch still checks the original effect ledger. */
    private fun priorDeliveryHold(data:JSONObject):Boolean = if(data.has("priorDeliveryHold"))
        data.optBoolean("priorDeliveryHold") else data.optBoolean("paused") &&
        !data.optBoolean("lastCheckPassed") && data.optString("lastCheck")==GroupPromotionReadiness.PRIOR_DISPATCH_REVIEW

    // WG-04: Bounded backoff schedule for recovery checks
    private val backoffSchedule = listOf(
        30 * 60_000L,   // initial: 30 min
        60 * 60_000L,   // then: 1 hour
        2 * 60 * 60_000L, // then: 2 hours
        4 * 60 * 60_000L, // then: 4 hours
        6 * 60 * 60_000L  // cap: 6 hours
    )

    fun row(entry: DirectoryEntry): Map<String,Any> {
        val data=JSONObject(prefs.getString(entry.id,"{}")!!)
        val reserved=co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(entry.displayName)
        return mapOf("id" to entry.id,"name" to entry.displayName,
            "unsupportedDestination" to reserved,
            "listen" to (entry.canMonitor && data.optBoolean("listen",true)),
            "reply" to (entry.canReply && data.optBoolean("reply",true)),
            "promote" to (!reserved && entry.canSend && data.optBoolean("promote",true)),
            "purpose" to data.optString("purpose"),
            "rules" to data.optString("rules"),
            "offerKeywords" to data.optString("offerKeywords"),
            "replyKeywords" to data.optString("replyKeywords"),
            "groupStatusMinutes" to data.optInt("groupStatusMinutes",STATUS_DEFAULT).let { if (it in STATUS_MINUTES) it else 0 },
            "intervalMinutes" to data.optInt("intervalMinutes",1440),
            "originVerified" to (entry.id.startsWith("wa-origin:") ||
                entry.whatsappSurfaceEvidence=="Complete group name observed on WhatsApp group profile icon"),
            "promotionsReady" to (!reserved && entry.ambiguity==Ambiguity.UNIQUE && entry.canSend),
            "lastSeen" to maxOf(entry.lastVerifiedAt ?: 0L,data.optLong("lastObservedAt")),
            "paused" to data.optBoolean("paused"),
            "priorDeliveryHold" to priorDeliveryHold(data),
            "lastReason" to readableReason(data.optString("lastReason")),
            "reasonCode" to GroupRecoveryState.classify(data.optString("lastReason")).name,
            "consecutiveFailures" to data.optInt("consecutiveFailures"),
            "lastWorkKey" to data.optString("lastWorkKey"),
            "lastDispatchState" to data.optString("lastDispatchState", "UNKNOWN"),
            "lastCheckAt" to data.optLong("lastCheckAt"),
            "lastAttempt" to data.optLong("lastAttempt"),
            "lastCheck" to data.optString("lastCheck"),
            "lastCheckPassed" to data.optBoolean("lastCheckPassed"),
            "lastOutcome" to data.optString("lastOutcome","No scheduled outcome yet"),
            "lastPromotionAt" to data.optLong("lastSuccess", if(data.optString("lastOutcome") in setOf("DONE","VERIFIED")) data.optLong("lastAttempt") else 0L),
            "nextPromotionAt" to data.optLong("nextDue"),
            "failedRounds" to rounds(data),
            "needsRecoveryReview" to exhausted(data),
            "nextRecoveryAt" to if(data.optBoolean("paused") && !exhausted(data)) due(entry) else 0L,
            "recoveryBackoffIndex" to data.optInt("recoveryBackoffIndex", 0),
            "reconciliationCount" to data.optInt("reconciliationCount", 0))
    }
    @Synchronized fun update(directory: ContactDirectory,id: String,field: String,value: Any, afterInspection: Boolean = false) {
        val entry=requireNotNull(directory.byId(id));require(entry.isGroup)
        val data=JSONObject(prefs.getString(id,"{}")!!)
        if(priorDeliveryHold(data))data.put("priorDeliveryHold",true)
        when(field) {
            "name" -> {
                require(value is String && value.trim().length in 1..200)
                val name=value.trim()
                require(!name.contains("[REDACTED:") && !name.endsWith("…") && !name.endsWith("...")) { "Enter the complete group name from WhatsApp" }
                require(Redactor.redactCredentialShapes(name)==name) { "Group name cannot contain credentials" }
                if (name != entry.displayName) data.put("failedRounds", 0)
                directory.upsert(entry.copy(displayName=name, aliases=entry.aliases + entry.displayName, lastVerifiedAt=null))
                listOf("lastCheckAt", "lastCheck", "lastCheckPassed").forEach { data.remove(it) }
            }
            "purpose", "rules", "offerKeywords", "replyKeywords" -> {
                require(value is String && value.length <= 1000)
                data.put(field, value.trim())
            }
            "listen","reply","promote" -> {
                require(value is Boolean)
                val op=when(field){"listen"->Operation.MONITOR;"reply"->Operation.REPLY;else->Operation.SEND}
                if(value) { directory.setPermission(id,Operation.MONITOR,true);data.put("listen",true) }
                directory.setPermission(id,op,value)
                if (field == "promote" && value && !entry.canSend) data.put("failedRounds", 0)
                data.put(field,value)
                if(field=="listen" && !value) { data.put("reply",false);directory.setPermission(id,Operation.REPLY,false) }
            }
            "resume" -> {
                require(value == true)
                require(entry.canSend)
                if (!afterInspection) data.put("failedRounds", 0)
                data.put("paused",false).put("priorDeliveryHold",false).put("consecutiveFailures",0).put("nextDue",now())
                    .put("recoveryBackoffIndex", 0)
                data.remove("recoveryRequestedAt")
                data.remove("lastRecoveryCheck")
            }
            "groupStatusMinutes" -> {
                require(value is Int && value in STATUS_MINUTES)
                data.put(field,value)
            }
            "intervalMinutes" -> {
                require(value is Number)
                val minutes=value.toInt().coerceIn(10,10080)
                data.put(field,minutes)
                if(data.optLong("lastAttempt")>0) data.put("nextDue",data.optLong("lastAttempt")+minutes*60_000L)
            }
            else -> error("Unsupported group setting")
        }
        check(prefs.edit().putString(id,data.toString()).commit())
    }
    /** Resume one future opportunity without replaying the verified occurrence. */
    @Synchronized fun resumeVerifiedSchedule(entry: DirectoryEntry, expectedWorkKey: String, reconciledDelivery: Boolean = false, expectedUnpausedDue: Long? = null): Boolean {
        if (!entry.isGroup || !entry.canSend || entry.ambiguity != Ambiguity.UNIQUE || expectedWorkKey.isBlank()) return false
        val data = JSONObject(prefs.getString(entry.id, "{}")!!)
        if(expectedUnpausedDue!=null && (data.optBoolean("paused") || data.optLong("nextDue")!=expectedUnpausedDue)) return false
        if (data.optString("lastWorkKey") != expectedWorkKey ||
            (data.optString("lastDispatchState") != "VERIFIED" && !(reconciledDelivery && data.optString("lastDispatchState")=="UNCERTAIN"))) return false
        val lastSuccess = data.optLong("lastSuccess", data.optLong("lastAttempt"))
        if (lastSuccess <= 0L) return false
        val interval = data.optInt("intervalMinutes", 1440).coerceIn(10, 10080) * 60_000L
        data.put("failedRounds", 0)
        data.put("paused", false).put("priorDeliveryHold",false).put("consecutiveFailures", 0).put("recoveryBackoffIndex", 0)
            .put("nextDue", if(reconciledDelivery) now()+interval else maxOf(now(), lastSuccess + interval))
        data.remove("recoveryRequestedAt")
        data.remove("lastRecoveryCheck")
        check(prefs.edit().putString(entry.id, data.toString()).commit())
        return true
    }

    /** Separate the next slot from an archived receipt without writing lastSuccess. */
    @Synchronized internal fun resumeAfterArchive(entry:DirectoryEntry, expected:String):Boolean {
        val data=JSONObject(prefs.getString(entry.id,"{}")!!)
        if (!entry.isGroup || !entry.canSend || entry.ambiguity!=Ambiguity.UNIQUE ||
            !data.optBoolean("paused") || !priorDeliveryHold(data) || !data.optBoolean("promote",true) ||
            expected.isBlank() || data.optString("lastWorkKey")!=expected ||
            data.optString("lastDispatchState")!="UNCERTAIN") return false
        val interval=data.optInt("intervalMinutes",1440).coerceIn(10,10080)*60_000L
        data.put("nextDue",maxOf(now()+60_000L,data.optLong("lastAttempt")+interval))
            .put("paused",false).put("priorDeliveryHold",false).put("consecutiveFailures",0)
            .put("failedRounds",0).put("recoveryBackoffIndex",0)
        data.remove("recoveryRequestedAt")
        return prefs.edit().putString(entry.id,data.toString()).commit()
    }

    /** Skip a cancelled occurrence while keeping the next regular slot and all prior receipts. */
    @Synchronized
    fun advancePastCancelledSchedule(entry: DirectoryEntry, expectedDue: Long): Boolean {
        if (!entry.isGroup || !entry.canSend || entry.ambiguity != Ambiguity.UNIQUE || expectedDue < 0L) return false
        val data = JSONObject(prefs.getString(entry.id, "{}")!!)
        if (data.optBoolean("paused") || data.optLong("nextDue") != expectedDue) return false
        val interval = data.optInt("intervalMinutes", 1440).coerceIn(10, 10080) * 60_000L
        data.put("nextDue", maxOf(now(), expectedDue + interval))
        check(prefs.edit().putString(entry.id, data.toString()).commit())
        return true
    }

    /** Keep the original attempt evidence when a manual resume meets an unresolved receipt. */
    @Synchronized fun retainUnresolvedHold(entry: DirectoryEntry) {
        val data = JSONObject(prefs.getString(entry.id, "{}")!!)
        data.put("paused", true).put("priorDeliveryHold",true)
        check(prefs.edit().putString(entry.id, data.toString()).commit())
    }

    @Synchronized fun recordCheck(entry: DirectoryEntry, passed: Boolean, detail: String) {
        val data=JSONObject(prefs.getString(entry.id,"{}")!!)
        if(priorDeliveryHold(data))data.put("priorDeliveryHold",true)
        data.put("lastCheckAt",now()).put("lastCheck",detail.take(500)).put("lastCheckPassed",passed)
        check(prefs.edit().putString(entry.id,data.toString()).commit())
    }
    /** Count completed failures only. Preserve the dispatch evidence and the original cadence. */
    @Synchronized fun failedRecovery(entry: DirectoryEntry, detail: String): Boolean {
        val data = JSONObject(prefs.getString(entry.id, "{}")!!)
        if (priorDeliveryHold(data)) data.put("priorDeliveryHold", true)
        data.put("failedRounds", (rounds(data) + 1).coerceAtMost(4))
        val review = exhausted(data)
        if (review) data.put("paused", true)
        val message = if (review) "Four failed rounds. Check this group before retrying. " else ""
        data.put("lastCheckAt", now()).put("lastCheck", message + detail.take(420)).put("lastCheckPassed", false)
        check(prefs.edit().putString(entry.id, data.toString()).commit())
        return review
    }

    @Synchronized fun observe(id:String,signature:String,at:Long): Boolean {
        val data=JSONObject(prefs.getString(id,"{}")!!)
        val hash=ContentHashing.hash(signature)
        if(data.optString("lastObservation")==hash) return false
        data.put("lastObservation",hash).put("lastObservedAt",at)
        check(prefs.edit().putString(id,data.toString()).commit())
        return true
    }

    @Synchronized fun requestRecovery(entry: DirectoryEntry, automatic: Boolean = false) {
        val data = JSONObject(prefs.getString(entry.id, "{}")!!)
        if (!data.optBoolean("paused")) return
        if (automatic && exhausted(data)) return
        if (!automatic) data.put("failedRounds", 0)
        val pending = data.optLong("recoveryRequestedAt")
        if (pending > data.optLong("lastRecoveryCheck") && pending >= data.optLong("lastAttempt")) return
        data.put("recoveryRequestedAt", now())
        check(prefs.edit().putString(entry.id, data.toString()).commit())
    }

    /**
     * WG-04: Due time with bounded backoff for paused groups.
     * Uses recovery check count to determine backoff tier.
     * Resets only on meaningful evidence or owner-directed check.
     */
    fun due(entry:DirectoryEntry): Long {
        val data=JSONObject(prefs.getString(entry.id,"{}")!!)
        if(!data.optBoolean("paused")) return data.optLong("nextDue")
        if (exhausted(data)) return Long.MAX_VALUE
        val requested = data.optLong("recoveryRequestedAt")
        val lastRecoveryCheck = data.optLong("lastRecoveryCheck")
        val lastAttempt = data.optLong("lastAttempt")
        if (requested > lastRecoveryCheck && requested >= lastAttempt) return requested
        // An unavailable search control is not a missing group. Start a read-only
        // inspection promptly, only for a proven pre-send scheduled lookup.
        val reason = data.optString("lastReason")
        val beforeSelection = when (data.optString("lastDispatchState")) {
            "NOT_STARTED" -> listOf("search_input:", "search_surface:", "search_result:").any {
                reason.startsWith("Exact group conversation unavailable before send: $it")
            }
            "FAILED" -> reason == "Group publication: picker_search" ||
                reason == "Group publication: picker_import_unavailable"
            else -> false
        }
        if (lastAttempt > 0L && lastRecoveryCheck < lastAttempt && !priorDeliveryHold(data) &&
            data.optString("lastWorkKey").startsWith("wa-group-period:") && beforeSelection)
            return lastAttempt + 5 * 60_000L
        val backoffIndex = data.optInt("recoveryBackoffIndex", 0).coerceIn(0, backoffSchedule.size - 1)
        val backoffMs = backoffSchedule[backoffIndex]
        val baseTime = maxOf(lastRecoveryCheck, lastAttempt)
        return baseTime + backoffMs
    }

    /**
     * WG-04: Record a recovery check and advance backoff if still unresolved.
     * Resets backoff on meaningful evidence (passed check or owner action).
     */
    @Synchronized fun recoveryChecked(entry: DirectoryEntry, resolved: Boolean = false) {
        val data=JSONObject(prefs.getString(entry.id,"{}")!!)
        val now=now()
        data.put("failedRounds", if (resolved) 0 else rounds(data))
        data.put("lastRecoveryCheck",now)
        if (data.optLong("recoveryRequestedAt") <= now) data.remove("recoveryRequestedAt")
        if(resolved) {
            // Reset backoff on meaningful resolution
            data.put("recoveryBackoffIndex", 0)
        } else {
            // Advance backoff for next check
            val current = data.optInt("recoveryBackoffIndex", 0)
            data.put("recoveryBackoffIndex", (current + 1).coerceAtMost(backoffSchedule.size - 1))
        }
        check(prefs.edit().putString(entry.id,data.toString()).commit())
    }

    fun scheduleReviewAt(entry: DirectoryEntry): Long {
        val data = JSONObject(prefs.getString(entry.id, "{}")!!)
        val lastRecoveryCheck = data.optLong("lastRecoveryCheck")
        return if (lastRecoveryCheck > 0L) lastRecoveryCheck + backoffSchedule.last() else 0L
    }

    /**
     * WG-02: Record reconciliation evidence for this group.
     */
    @Synchronized fun recordReconciliation(entry: DirectoryEntry, reconciliationId: String, resolution: String) {
        val data=JSONObject(prefs.getString(entry.id,"{}")!!)
        if (data.optString("lastReconciliationId") != reconciliationId) data.put("failedRounds", 0)
        val count = data.optInt("reconciliationCount", 0)
        data.put("reconciliationCount", count + 1)
        data.put("lastReconciliationId", reconciliationId)
        data.put("lastReconciliationResolution", resolution)
        data.put("lastReconciliationAt", now())
        check(prefs.edit().putString(entry.id,data.toString()).commit())
    }

    @Synchronized fun outcome(entry:DirectoryEntry,status:String,reason:String="", workKey:String="", dispatchState:String="UNKNOWN") {
        val data=JSONObject(prefs.getString(entry.id,"{}")!!)

        val success=status in setOf("DONE","VERIFIED")
        // Only the executor's before-dispatch classification permits automatic
        // retry. Generic historical errors and uncertain sends remain held.
        val preSendNetwork = !success && reason == "Pre-send catalogue network failure; no send attempted"
        if (preSendNetwork && data.optBoolean("paused")) return
        data.put("lastWorkKey",workKey).put("lastDispatchState",dispatchState)
        data.put("failedRounds", if (success) 0 else (rounds(data) + 1).coerceAtMost(4))
        if (preSendNetwork && !exhausted(data)) {
            data.put("lastOutcome", status).put("lastReason", reason)
                .put("lastAttempt", now())
                .put("nextDue", now() + 5 * 60_000L)
            check(prefs.edit().putString(entry.id, data.toString()).commit())
            return
        }
        val failures=if(success) 0 else data.optInt("consecutiveFailures")+1
        val reasonCode = GroupRecoveryState.classify(reason)
        val hold=!success && (exhausted(data) || failures>=2 || GroupRecoveryState.isUncertain(reasonCode) ||
            GroupRecoveryState.isPermissionBlock(reasonCode) ||
            reasonCode in setOf(GroupRecoveryState.ReasonCode.DEVICE_NOT_READY,
                GroupRecoveryState.ReasonCode.DESTINATION_NOT_FOUND, GroupRecoveryState.ReasonCode.DESTINATION_AMBIGUOUS))
        if (hold && dispatchState=="UNCERTAIN") data.put("priorDeliveryHold",true)
        data.put("consecutiveFailures",failures).put("paused",hold).put("lastReason",reason.take(500))
        data.put("lastOutcome",status).put("lastAttempt",now()).put("nextDue",now()+interval(entry)*60_000L)
        if(success) {
            data.put("lastSuccess",now()).put("recoveryBackoffIndex",0)
            data.remove("recoveryRequestedAt")
            data.remove("lastRecoveryCheck")
        }
        check(prefs.edit().putString(entry.id,data.toString()).commit())
    }

    /** A recovery check observes the original delivery; it is not another promotion.
     * Its failure must not replace the original receipt or restart its cadence. */
    @Synchronized fun recordWorkOutcome(entry: DirectoryEntry, result: co.sanaa.agent.core.work.WorkResult,
        dispatchState: String): Boolean {
        val item = result.item
        if (item.kind != co.sanaa.agent.core.work.WorkKind.WA_BROADCAST ||
            item.payload.optString("group_id") != entry.id ||
            item.payload.optString("group_target") != entry.displayName ||
            item.payload.optBoolean("read_only") || item.payload.optBoolean("recovery_check") ||
            item.payload.optBoolean("schedule_reassessment") || result.yieldedBeforeDispatch ||
            item.payload.optBoolean("group_status_video")) return false
        if (result.unstartedGroupPeriod) {
            // A consumed, unbound occurrence cannot be proposed a second time.
            // Move only its own due time, leaving every attempt and receipt intact.
            val data = JSONObject(prefs.getString(entry.id, "{}")!!)
            val due = data.optLong("nextDue")
            val at = now()
            if (dispatchState != "NOT_STARTED" || !result.noExternalAction ||
                result.status != co.sanaa.agent.core.work.WorkStatus.SKIPPED ||
                data.optBoolean("paused") || priorDeliveryHold(data) || exhausted(data) || due > at ||
                item.payload.optBoolean("owner_command") || item.payload.optString("promote_campaign_id").isNotBlank() ||
                item.payload.has("listing_id") || item.payload.has("message") ||
                !co.sanaa.agent.core.work.sources.GroupDestinationBinding.currentPeriod(
                    item.dedupeKey, entry.id, entry.displayName, due)) return false
            data.put("nextDue", at + interval(entry).coerceIn(10,10080) * 60_000L)
            check(prefs.edit().putString(entry.id, data.toString()).commit())
            return true
        }
        if (result.noExternalAction || result.status == co.sanaa.agent.core.work.WorkStatus.SKIPPED) return false
        outcome(entry, result.status.name, result.failure?.summary.orEmpty(), item.dedupeKey, dispatchState)
        return true
    }
    private fun readableReason(reason:String): String = when {
        reason.contains("recipient_unavailable") -> "WhatsApp returned no matching recipient. Check the saved group name, membership and whether you can post there."
        reason.contains("recipient_not_unique") -> "A single exact recipient could not be selected. Check similarly named groups and the saved group name."
        else -> reason
    }
    private fun matches(id: String, field: String, text: String): Boolean {
        val data = JSONObject(prefs.getString(id, "{}")!!)
        val terms = data.optString(field).split(',').map { it.trim() }.filter { it.isNotBlank() }
        return terms.isEmpty() || terms.any { term ->
            Regex("(?i)(?<![\\p{L}\\p{N}])" + Regex.escape(term) + "(?![\\p{L}\\p{N}])").containsMatchIn(text)
        }
    }
    fun acceptsOffer(entry: DirectoryEntry, listing: co.sanaa.agent.api.SokoListing): Boolean =
        matches(entry.id, "offerKeywords", "${listing.title} ${listing.category}")
    fun acceptsUploadedOffer(entry: DirectoryEntry, caption: String) = matches(entry.id, "offerKeywords", caption)
    fun acceptsReply(entry: DirectoryEntry, message: String): Boolean = matches(entry.id, "replyKeywords", message)
    fun context(id: String): String {
        val data = JSONObject(prefs.getString(id, "{}")!!)
        return "Group purpose: ${data.optString("purpose")}\nOwner group rules: ${data.optString("rules")}\nKeep participation relevant. Never reuse private group messages in public advertising."
    }
    fun allows(entry: DirectoryEntry, field:String): Boolean = row(entry)[field]==true
    fun statusInterval(entry:DirectoryEntry):Int = row(entry)["groupStatusMinutes"] as Int
    fun interval(entry: DirectoryEntry): Int = row(entry)["intervalMinutes"] as Int
}
