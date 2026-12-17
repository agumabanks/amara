package co.sanaa.agent.core.work

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import co.sanaa.agent.core.Redactor
import co.sanaa.agent.notifications.NotificationReporter
import org.json.JSONObject

/** Unresolved work is independent of the most recent successful/idle cycle. */
class WorkBlockers(private val context: Context) {
    data class GroupPromotionEvidence(val id: String, val name: String, val verifiedAt: Long)
    private val prefs = context.getSharedPreferences("work_blockers", Context.MODE_PRIVATE)
    private val history = context.getSharedPreferences("resolved_work_blockers", Context.MODE_PRIVATE)
    private val reporter by lazy { NotificationReporter(context, co.sanaa.agent.core.CredentialVault(context)) }
    private val batteryHold = BatteryWorkHold(context)

    /** WG-04: Typed blocker categories for alert throttling. */
    enum class BlockerCategory {
        GROUP_RECOVERY_UNRESOLVED,
        GROUP_RECOVERY_BACKOFF,
        GROUP_PERMISSION_DENIED,
        GROUP_DESTINATION_ERROR,
        DEVICE_NOT_READY,
        FOREGROUND_WAIT,
        POLICY_BLOCKED,
        GENERIC
    }

    /** WG-04: Alert throttling intervals per category (ms). */
    private val categoryAlertIntervals = mapOf(
        BlockerCategory.GROUP_RECOVERY_UNRESOLVED to 6 * 60 * 60_000L,  // 6h cap for unchanged holds
        BlockerCategory.GROUP_RECOVERY_BACKOFF to 6 * 60 * 60_000L,
        BlockerCategory.GROUP_PERMISSION_DENIED to 60 * 60_000L,       // 1h for permission issues
        BlockerCategory.GROUP_DESTINATION_ERROR to 60 * 60_000L,
        BlockerCategory.DEVICE_NOT_READY to 30 * 60_000L,
        BlockerCategory.FOREGROUND_WAIT to 30 * 60_000L,
        BlockerCategory.POLICY_BLOCKED to 60 * 60_000L,
        BlockerCategory.GENERIC to 30 * 60_000L
    )

    @Synchronized fun flag(key: String, task: String, reason: String, ownerAction: Boolean = false,
                           action: String = "Amara will retry when eligible. If this persists, inspect the affected app.",
                           global: Boolean = false, managerReport: Boolean = false, now: Long = System.currentTimeMillis(),
                           failureClass: String = "", repeatAlert: Boolean = true) {
        val old = JSONObject(prefs.getString(key, "{}")!!)
        val category = classifyCategory(reason)
        val alertInterval = categoryAlertIntervals[category] ?: (30 * 60_000L)
        // WG-04: Alert on first observation, then throttle by category
        val alert = old.optLong("lastAlert") == 0L || old.optString("category") != category.name ||
            old.optBoolean("ownerAction") != ownerAction || if (repeatAlert) now - old.optLong("lastAlert") >= alertInterval
            else old.optString("reason") != Redactor.redact(reason).take(600) || old.optString("action") != action
        val row = JSONObject().put("task", task).put("reason", Redactor.redact(reason).take(600))
            .put("managerReport", managerReport || old.optBoolean("managerReport")).put("ownerAction", ownerAction).put("action", action).put("global", global)
            .put("category", category.name)
            .put("failure_class", failureClass)
            .put("continuation", if (global) "Autonomous work is waiting for this device condition to clear."
                else "Other eligible tasks can continue. This task is not confirmed successful.")
            .put("observedAt", now).put("firstObservedAt", old.optLong("firstObservedAt", now))
            .put("lastAlert", if (alert) now else old.optLong("lastAlert"))
            .put("alertCount", old.optInt("alertCount", 0) + if (alert) 1 else 0)
        check(prefs.edit().putString(key, row.toString()).commit())
        if (alert) runCatching {
            reporter.report("Amara: $task needs attention", "${row.getString("reason")}\n$action\n${row.getString("continuation")}",
                if (ownerAction) NotificationReporter.Priority.ACTION_NEEDED else NotificationReporter.Priority.INFO,
                notificationId = notificationId(key), ongoing = key.startsWith("device:"))
        }
    }

    @Synchronized fun clear(key: String, evidence: String = "Condition checked and no longer present") {
        if (!prefs.contains(key)) return
        val old=JSONObject(prefs.getString(key,"{}")!!).put("resolvedAt",System.currentTimeMillis()).put("evidence",evidence)
        history.edit().putString(key,old.toString()).commit()
        val retained=history.all.entries.sortedByDescending { runCatching { JSONObject(it.value.toString()).optLong("resolvedAt") }.getOrDefault(0L) }
        if(retained.size>50) history.edit().apply { retained.drop(50).forEach { remove(it.key) } }.commit()
        check(prefs.edit().remove(key).commit())
        runCatching { context.getSystemService(android.app.NotificationManager::class.java).cancel(notificationId(key)) }
    }

    fun refreshBattery() {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return
        val percent = level * 100 / scale
        if (batteryHold.observe(percent)) flag("device:battery", "Device battery",
            "Battery is $percent%; autonomous work is paused until charge rises above 15%.",
            ownerAction = true, action = "Connect a reliable charger. Work resumes automatically above 15%.", global = true)
        else clear("device:battery")
        // Publication follows the owner's battery/internet policy. Old global
        // temperature alerts must not claim that posting is held while it continues.
        clear("device:temperature", "Posting is not paused for heat under the owner's resource policy")
    }

    fun deferred(item: WorkItem, reason: String) {
        if (reason.contains("Battery", true) && !reason.contains("too hot", true)) { refreshBattery(); return }
        val help = ownerHelp(reason)
        flag("wait:${scope(item)}", label(item.kind), reason, help != null,
            help ?: "Waiting for the stated condition or retry time. Other eligible work can continue.")
    }

    fun reconcileYouTubeAlerts(enabled: Boolean, reviewed: Boolean, priorUploadHeld: Boolean) {
        if (!enabled || reviewed) clear("youtube-policy", "Current YouTube settings no longer need this policy alert")
        if (!enabled) clear("youtube-rate-cap", "YouTube Shorts is switched off")
        for ((key, value) in prefs.all) {
            if (!key.startsWith("failure:YOUTUBE_SHORT_PUBLISH:") && !key.startsWith("wait:YOUTUBE_SHORT_PUBLISH:")) continue
            val reason = runCatching { JSONObject(value.toString()).optString("reason") }.getOrDefault("")
            if (!enabled || reviewed && reason in setOf("POLICY_STATE_UNKNOWN", "POLICY_STATE_DETECTED") ||
                (!priorUploadHeld && reason.startsWith("A previous YouTube upload on this channel is unconfirmed."))) {
                clear(key, "YouTube settings and receipt evidence were rechecked; upload history was preserved")
            }
        }
    }

    fun clearDisabledWhatsApp() {
        for((key,value) in prefs.all) {
            val row=runCatching { JSONObject(value.toString()) }.getOrNull() ?: continue
            if(row.optString("reason") in setOf("WhatsApp autopilot is off","WhatsApp autopilot or inbound replies are off","Group autopilot is off","WhatsApp group autopilot is off"))
                clear(key,"Owner disabled this automation; no send or repair claimed")
        }
    }

    fun admitted(item: WorkItem) = clear("wait:${scope(item)}")

    fun outcome(result: WorkResult, recovery: RecoveryDecision? = null) {
        val key = failureKey(result.item, result.failure?.summary.orEmpty())
        if (result.status == WorkStatus.DONE) {
            resolveSuccess(result.item,System.currentTimeMillis(),"Completed and verified by the task executor")
            return
        }
        if(result.item.kind==WorkKind.TIKTOK_COMMENT_REPLY && result.status==WorkStatus.SKIPPED && result.failure==null) {
            val old=runCatching { JSONObject(prefs.getString(key,"{}")!!) }.getOrNull()
            if(old!=null && !old.optBoolean("ownerAction") && !old.optBoolean("global")) {
                val reason=old.optString("reason")
                // Only known pre-dispatch reader/brain faults are eligible. Never
                // infer resolution of an uncertain send from browsing or a model skip.
                val code=when {
                    reason.matches(Regex("Community decision service unavailable(?: \\((?:RATE_LIMITED|TIMEOUT|TRANSPORT|CIRCUIT_OPEN|SERVER_RETRYABLE|SCHEMA_VIOLATION|MALFORMED_ENVELOPE|MALFORMED_ASSISTANT_JSON)\\))?; no comment dispatched")) -> "TRANSIENT_NETWORK"
                    reason=="Community decision preparation failed locally; no comment dispatched" -> "APP_STATE"
                    reason=="TikTok post captions could not be read; community discovery is unverified" ||
                        reason=="TikTok feed unavailable" || reason=="Own TikTok profile identity unavailable" ||
                        reason=="TikTok did not advance to a different readable post; discovery remains unverified" ||
                        reason=="TikTok search or post navigation did not produce a readable result; no comment dispatched" -> "UI_MISMATCH"
                    else -> ""
                }
                if(code.isNotBlank() && old.optString("failure_class") in setOf("",code) && CommunityRecoveryEvidence.qualifies(result,code))
                    clear(key,"Fresh community evidence resolved the pre-dispatch fault; no comment delivery claimed")
            }
        }
        if(result.status == WorkStatus.SKIPPED && result.failure?.summary == "Group schedule is paused or not due") return
        val failure = result.failure ?: if (result.status in setOf(WorkStatus.FAILED, WorkStatus.ESCALATED, WorkStatus.PARTIAL))
            FailureInfo(FailureClass.UNKNOWN, "Task ended as ${result.status.name.lowercase()} without a failure reason. Its outcome is not confirmed.", false)
            else return
        val review = result.status == WorkStatus.ESCALATED || !failure.recoverable ||
            recovery is RecoveryDecision.Drop || recovery is RecoveryDecision.Escalate
        val help = ownerHelp(failure.summary)
        flag(key, label(result.item.kind), failure.summary, review || help != null,
            help ?: if (review) "Open Work and inspect this task and the affected app. Confirm the outcome before another attempt."
            else if (recovery is RecoveryDecision.Requeue)
                "Retry queued in ${(recovery.delayMs / 60_000L).coerceAtLeast(1)} minute(s). Other eligible work can continue."
            else "Recovery is pending; no successful outcome has been confirmed.",
            managerReport = result.item.payload.optBoolean("manager_report"), failureClass = failure.klass.name)
    }

    /** Legacy keys are resolved only for the same destination after a newer verified success. */
    fun resolveSuccess(item: WorkItem, verifiedAt: Long, evidence: String) {
        val oldDestination=listOf("group_target","chat_key","contact_id").joinToString(":") { item.payload.optString(it) }
        val receipt = receiptKey(item)
        if (prefs.contains(receipt) && runCatching {
                JSONObject(prefs.getString(receipt,"{}")!!).getLong("observedAt") <= verifiedAt
            }.getOrDefault(false)) clear(receipt,evidence)
        val scopes=mutableSetOf(scope(item))
        if(item.kind != WorkKind.WA_REPLY_INBOUND &&
            !(item.kind == WorkKind.WA_BROADCAST && item.payload.optString("group_id").isNotBlank()))
            scopes += "${item.kind}:${co.sanaa.agent.core.ContentHashing.hash(oldDestination)}"
        for(scope in scopes) for(prefix in listOf("wait:","failure:")) {
            val key=prefix+scope
            val row=runCatching { JSONObject(prefs.getString(key,"{}")!!) }.getOrNull() ?: continue
            if(row.optLong("observedAt") <= verifiedAt) clear(key,evidence)
        }
    }

    fun reconcileGroups(groups: List<GroupPromotionEvidence>) {
        refreshBattery()
        // Being not due is a scheduling state, never an unresolved delivery failure.
        for((key,value) in prefs.all) {
            val row=runCatching { JSONObject(value.toString()) }.getOrNull() ?: continue
            if(row.optString("reason")=="Group schedule is paused or not due") clear(key,"Reclassified as a normal schedule wait; no delivery claimed")
        }
        for(group in groups) if(group.id.isNotBlank() && group.verifiedAt>0) resolveSuccess(
            WorkItem("reconcile",Domain.WHATSAPP,WorkKind.WA_BROADCAST,
                JSONObject().put("group_id",group.id).put("group_target",group.name),
                baseValueKes=0.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=0),
            group.verifiedAt,"A later group promotion was verified at ${java.time.Instant.ofEpochMilli(group.verifiedAt)}")
    }

    @Synchronized fun clearStaleWaits(activeScopes: Set<String>): Int {
        var cleared = 0
        prefs.all.keys.filter { it.startsWith("wait:") }.forEach { key ->
            if (key.removePrefix("wait:") !in activeScopes && prefs.contains(key)) {
                clear(key, "Nightly Doctor found no live queued work for this wait")
                cleared++
            }
        }
        return cleared
    }

    /** Owner retires stale task notices; active work and permission/device safeguards remain visible. */
    @Synchronized fun retireOwnerBacklog(cutoff: Long, activeScopes: Set<String>, promotionalOnly: Boolean = false, whatsAppOnly: Boolean = false): Int {
        val keys = prefs.all.entries.mapNotNull { (key, value) ->
            val row = runCatching { JSONObject(value.toString()) }.getOrNull() ?: return@mapNotNull null
            val scope = key.removePrefix("failure:")
            if (promotionalOnly && scope.substringBefore(':') !in setOf("TIKTOK_POST_PUBLISH", "TIKTOK_STORY_PUBLISH", "YOUTUBE_SHORT_PUBLISH", "INSTAGRAM_PUBLISH", "TIKTOK_COMMENT_REPLY", "WA_BROADCAST", "WA_MEDIA_STATUS", "MARKET_ANALYSIS")) return@mapNotNull null
            if (whatsAppOnly && scope.substringBefore(':') !in setOf("WA_REPLY_INBOUND", "WA_FOLLOWUP", "WA_MEETING_REMINDER", "WA_BROADCAST", "WA_MEDIA_STATUS")) return@mapNotNull null
            val category = runCatching { BlockerCategory.valueOf(row.optString("category")) }.getOrDefault(BlockerCategory.GENERIC)
            val failure = row.optString("failure_class")
            val unknown = category == BlockerCategory.GROUP_RECOVERY_UNRESOLVED
            val protectedReason = co.sanaa.agent.core.ProtectedScreenClassifier.classify(listOf(row.optString("reason"))) != null ||
                Regex("(?i)\\b(warning|security|password|owner paused|owner off)\\b").containsMatchIn(row.optString("reason"))
            val retire = key.startsWith("failure:") && scope !in activeScopes && !row.optBoolean("global") && !protectedReason &&
                row.optLong("observedAt", Long.MAX_VALUE) < cutoff &&
                category !in setOf(BlockerCategory.GROUP_PERMISSION_DENIED, BlockerCategory.DEVICE_NOT_READY) &&
                (failure !in setOf("POLICY_BLOCKED", "PERMISSION_DENIED") || unknown)
            key.takeIf { retire }
        }
        keys.forEach { clear(it, "Owner archived this unfinished task notice. No delivery, repair, or permission change is claimed.") }
        return keys.size
    }

    /** Owner-confirmed administrative reset; retains every row in resolved history. */
    @Synchronized fun clearAllOwnerReviewed(evidence: String): Int {
        val keys = prefs.all.keys.toList()
        keys.forEach { clear(it, evidence) }
        return keys.size
    }

    @Synchronized fun resolved(): List<Map<String,Any>> = history.all.values.mapNotNull {
        runCatching { val row=JSONObject(it.toString()); row.keys().asSequence().associateWith { k->row.get(k) } }.getOrNull()
    }.sortedByDescending { it["resolvedAt"] as? Long ?: 0L }

    @Synchronized fun rows(): List<Map<String, Any>> = prefs.all.entries.mapNotNull { (key,value) ->
        runCatching { val row = JSONObject(value.toString()).put("id",key)
            row.keys().asSequence().associateWith { k -> row.get(k) } }.getOrNull()
    }.sortedWith(compareByDescending<Map<String, Any>> { it["global"] == true }
        .thenByDescending { it["ownerAction"] == true }.thenByDescending { it["observedAt"] as? Long ?: 0L })

    companion object {
    /** WG-04: Classify a reason string into a typed category. */
    fun classifyCategory(reason: String): BlockerCategory = when {
        reason.contains("recovery check unresolved", true) -> BlockerCategory.GROUP_RECOVERY_UNRESOLVED
        reason.contains("may have been dispatched", true) -> BlockerCategory.GROUP_RECOVERY_UNRESOLVED
        reason.contains("backoff", true) -> BlockerCategory.GROUP_RECOVERY_BACKOFF
        reason.contains("permission is unavailable", true) || reason.contains("send permission", true) -> BlockerCategory.GROUP_PERMISSION_DENIED
        reason.contains("recipient_unavailable", true) || reason.contains("recipient_not_unique", true) -> BlockerCategory.GROUP_DESTINATION_ERROR
        reason.contains("identity changed", true) || reason.contains("destination", true) -> BlockerCategory.GROUP_DESTINATION_ERROR
        reason.contains("foreground", true) || reason.contains("device not ready", true) || reason.contains("Terminal shop verification unavailable", true) -> BlockerCategory.DEVICE_NOT_READY
        reason.contains("schedule is paused", true) || reason.contains("not due", true) -> BlockerCategory.POLICY_BLOCKED
        else -> BlockerCategory.GENERIC
    }


        // A later post can prove platform recovery, never a different delivery.
        private fun receiptKey(item:WorkItem) =
            "failure:${item.kind}:receipt:${co.sanaa.agent.core.ContentHashing.hash(item.dedupeKey)}"
        private fun failureKey(item:WorkItem, reason:String):String =
            if (item.kind in setOf(WorkKind.INSTAGRAM_PUBLISH, WorkKind.TIKTOK_POST_PUBLISH,
                    WorkKind.TIKTOK_STORY_PUBLISH, WorkKind.YOUTUBE_SHORT_PUBLISH) &&
                (reason.contains("Uncertain(") || reason.contains("Any external effect is unproven")))
                receiptKey(item) else "failure:${scope(item)}"

        internal fun scope(item: WorkItem): String {
            val fields = listOf("group_target", "chat_key", "contact_id", "target", "conversation_identity", "manager_report", "manager_command_candidate")
            val destination = (if(item.kind == WorkKind.WA_BROADCAST && item.payload.optString("group_id").isNotBlank())
                listOf("group_id") + fields else fields).joinToString(":") { item.payload.optString(it) }
            val channel = if (item.kind==WorkKind.WA_BROADCAST && item.payload.optBoolean("group_status_video"))
                "group-status:${item.payload.optString("shop_scope")}:" else ""
            return "${item.kind}:${co.sanaa.agent.core.ContentHashing.hash(channel+destination)}"
        }
        private fun notificationId(key: String) = 0x40000000 or (key.hashCode() and 0x0fffffff)
        private fun label(kind: WorkKind) = kind.name.lowercase().split('_').joinToString(" ").replaceFirstChar { it.uppercase() }
        private fun ownerHelp(reason: String): String? = when {
            reason == co.sanaa.agent.actions.TikTokDraftResume.COMMENT_MESSAGE -> "Review the open comment in TikTok. Amara left its text untouched."
            reason == co.sanaa.agent.actions.TikTokDraftResume.OWNER_MESSAGE -> "Open TikTok and choose Save draft."
            reason.contains("accessibility", true) -> "Open Phone access and enable Amara's Accessibility service."
            reason.contains("unlock", true) || reason.contains("keyguard", true) -> "Unlock this device so Amara can access the app."
            reason.contains("Terminal", true) && reason.contains("identity", true) || reason.contains("logged-in shop", true) -> "Open Soko Terminal, then verify the logged-in shop in Amara Settings."
            reason.contains("sign-in", true) || reason.contains("login", true) || reason.contains("log in", true) -> "Open the affected app and complete its sign-in."
            reason.contains("too hot", true) -> "Let the device cool; work resumes when its temperature is safe."
            else -> null
        }
    }
}
