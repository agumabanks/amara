package co.sanaa.agent.core.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.CataloguePhotoChecks
import co.sanaa.agent.actions.WhatsAppSessionGuard
import co.sanaa.agent.core.promote.PromoteSchedule
import co.sanaa.agent.core.promote.SlotOutcome
import co.sanaa.agent.core.SideEffectOutcome
import co.sanaa.agent.core.SideEffectRunner
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.api.SokoListing
import kotlin.math.min
import kotlin.math.pow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Interface for WorkExecutor to access runtime modules without circular dependency.
 */
interface WorkExecutorDependencies {
    val sokoIntelligence: co.sanaa.agent.modules.SokoIntelligenceModule
    val tiktokSkill: co.sanaa.agent.modules.TikTokSkill
    val conversationEngine: co.sanaa.agent.modules.ConversationEngine
    val humanConversation: co.sanaa.agent.modules.HumanConversationEngine
}

/**
 * WorkExecutor — executes work items via the existing SideEffectRunner.
 * Adapted from AutonomyController.executeStep.
 */
class WorkExecutor(
    val context: Context,
    private val sideEffects: SideEffectRunner,
    private val actions: AccessibilityActions,
    private val dependencies: WorkExecutorDependencies? = null,
) {

    /**
     * Execute a single work item.
     */
    suspend fun execute(item: WorkItem): WorkResult {
        if(co.sanaa.agent.core.PublicationReportingControl(context).holds(item.payload))
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Publication reporting is paused",true,60_000L))
        co.sanaa.agent.core.AdStudioSettings(context).staleReason(item.payload)?.let { reason ->
            return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,reason,false))
        }
        co.sanaa.agent.modules.CreativeRevision.blocker(item)?.let { reason ->
            return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,reason,false))
        }
        val executionStarted = android.os.SystemClock.elapsedRealtime()
        if(item.kind in setOf(WorkKind.TIKTOK_POST_PUBLISH,WorkKind.YOUTUBE_SHORT_PUBLISH) && !item.payload.optBoolean("prepare_only")) {
            val schedule=co.sanaa.agent.core.AgentRuntime.get(context).dailyPosting
            val platform=if(item.kind==WorkKind.TIKTOK_POST_PUBLISH) "tiktok" else "youtube"
            val isPromoteSlot = item.payload.optString("promote_campaign_id").isNotBlank()
            val reason=if(item.payload.optString("daily_plan").isNotBlank()) schedule.permit(item)
                else if(isPromoteSlot) null
                else if(schedule.mode(platform)=="daily") "Unscheduled publishing held while daily mode is selected; choose interval mode for a manual override" else null
            if(reason!=null) return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,reason,false))
        }
        val sessionHold = when {
            item.kind in regularWhatsAppKinds || item.domain == Domain.WHATSAPP -> {
                val guard = co.sanaa.agent.actions.WhatsAppSessionGuard
                if (item.payload.optBoolean("inbound") || item.payload.optBoolean("manager_command_candidate"))
                    guard.workBlocker(context, item.createdAt, item.payload.optLong("inbound_observed_at"),
                        item.payload.optLong("inbound_message_at"))
                else guard.workBlocker(context, item.createdAt)
            }
            else -> null
        }
        val attempted = if (sessionHold != null) {
            WorkResult(item, WorkStatus.SKIPPED, noExternalAction = true,
                unstartedGroupPeriod = item.dedupeKey.startsWith("wa-group-period:"),
                failure = FailureInfo(FailureClass.POLICY_BLOCKED, sessionHold, false))
        } else try {
            co.sanaa.agent.core.AgentRuntime.get(context).modeManager.forWork(item.kind.name)
            val checkpointRuntime = co.sanaa.agent.core.AgentRuntime.get(context)
            IncomingReplyCheckpoint.yield(item, checkpointRuntime.workQueue,
                { checkpointRuntime.memory.findSideEffectTransaction(it) != null })?.let { return it }
            if(Capability.SCREEN in item.requires &&
                !item.payload.optBoolean("manager_report") && !item.payload.optBoolean("manager_command_candidate") &&
                needsSharedShopRecovery(item) &&
                item.kind in setOf(WorkKind.WA_REPLY_INBOUND, WorkKind.WA_BROADCAST, WorkKind.WA_FOLLOWUP, WorkKind.WA_MEETING_REMINDER,
                    WorkKind.TIKTOK_POST_PUBLISH, WorkKind.TIKTOK_COMMENT_REPLY, WorkKind.TIKTOK_STORY_PUBLISH, WorkKind.SOKO_AUDIT,
                    WorkKind.SOKO_INVENTORY_CHECK, WorkKind.SOKO_PRICE_ADJUST, WorkKind.SOKO_ORDER_CONFIRM)) {
                recoverTerminalShop()
            }
            val boost = item.payload.optString("promote_campaign_id").takeIf { it.isNotBlank() }?.let(checkpointRuntime.promoteCampaigns::campaign)
            if (boost?.uploadedOffer != null) {
                val slot = PromoteSchedule.slots(boost).getOrNull(item.payload.optInt("promote_slot_index",-1))
                if (slot == null || !promoteRunning(item,checkpointRuntime) || System.currentTimeMillis() >= boost.endsAtMillis ||
                    slot.target.deviceId != checkpointRuntime.backend.pairingDeviceId() || boost.shopScope != checkpointRuntime.currentShopScope() ||
                    PromoteSchedule.workKey(slot) != item.dedupeKey || !matchesUploadDestination(slot.target,item))
                    return WorkResult(item,WorkStatus.SKIPPED)
                val claimed = checkpointRuntime.promoteCampaigns.slots(boost.id).singleOrNull { it.index == slot.index }
                if ((claimed == null && !checkpointRuntime.promoteCampaigns.claim(slot)) ||
                    (claimed != null && claimed.outcome !in setOf(SlotOutcome.CLAIMED,SlotOutcome.QUEUED))) return WorkResult(item,WorkStatus.SKIPPED)
            }
            val boostWait = regularTikTokBoostWait(item, checkpointRuntime)
            if (boostWait != null) boostWait else when (item.kind) {
                // WhatsApp
                WorkKind.WA_FOLLOWUP -> executeWhatsAppFollowUp(item)
                WorkKind.WA_MEETING_REMINDER -> executeMeetingReminder(item)
                WorkKind.WA_REPLY_INBOUND -> executeWhatsAppReply(item)
                WorkKind.WA_BROADCAST -> executeWhatsAppBroadcast(item)
                // Soko
                WorkKind.SOKO_AUDIT -> executeSokoAudit(item)
                WorkKind.SOKO_ORDER_CONFIRM -> executeSokoOrderConfirm(item)
                WorkKind.SOKO_RESTOCK_DRAFT -> executeSokoRestockDraft(item)
                WorkKind.SOKO_PRICE_ADJUST -> executeSokoPriceAdjust(item)
                WorkKind.SOKO_INVENTORY_CHECK -> executeSokoInventoryCheck(item)
                // TikTok
                WorkKind.INSTAGRAM_PUBLISH -> co.sanaa.agent.core.instagram.InstagramPublisher(context,actions,sideEffects).execute(item)
                WorkKind.YOUTUBE_SHORT_PUBLISH -> co.sanaa.agent.core.shorts.ShortsPublisher(context, actions, sideEffects).execute(item)
                WorkKind.TIKTOK_COMMENT_REPLY -> executeTikTokCommentReply(item)
                WorkKind.TIKTOK_POST_PUBLISH -> executeTikTokPost(item)
                WorkKind.TIKTOK_STORY_PUBLISH -> executeTikTokStory(item)
                WorkKind.TIKTOK_ANALYTICS_CHECK -> executeTikTokAnalytics(item)
                // Jiji / Market
                WorkKind.JIJI_SCRAPE -> executeJijiScrape(item)
                WorkKind.JUMIA_CAPTURE -> executeJumiaCapture(item)
                WorkKind.MARKET_ANALYSIS -> executeMarketAnalysis(item)
                // Internal
                WorkKind.OWNER_SCHEDULED_COMMAND -> executeOwnerScheduledCommand(item)
                WorkKind.INTERNAL_RECONCILIATION -> executeInternalReconciliation(item)
                WorkKind.INTERNAL_COMMERCIAL_CYCLE -> executeInternalCommercialCycle(item)
                WorkKind.INTERNAL_BRIEFING_PREP -> executeInternalBriefingPrep(item)
                WorkKind.INTERNAL_LEDGER_COMPACTION -> executeInternalLedgerCompaction(item)
                WorkKind.INTERNAL_HEALTH_CHECK -> executeInternalHealthCheck(item)
                WorkKind.INTERNAL_CONFIG_SYNC -> executeInternalConfigSync(item)
            }
        } catch (handoff: IncomingReplyCheckpoint.PreparationInterrupted) {
            handoff.result
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (limited: co.sanaa.agent.api.SokoRateLimited) {
            // Read-only preparation was throttled, not a failed publication.
            // SKIPPED preserves the queue without feeding the publication breaker.
            WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(
                FailureClass.TRANSIENT_NETWORK, limited.message.orEmpty(),
                retryAfterMs = limited.retryAfterMs))
        } catch (paused: co.sanaa.agent.core.AdStudioSettings.Paused) {
            WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,paused.message.orEmpty(),false))
        } catch (full: co.sanaa.agent.actions.BoundTikTokMedia.MediaStoreFullException) {
            // A full evidence store is an owner-actionable resource condition, not a
            // publication failure; it must not feed the per-kind circuit breaker.
            WorkResult(
                item = item,
                status = WorkStatus.ESCALATED,
                failure = FailureInfo(FailureClass.POLICY_BLOCKED, full.message
                    ?: "TikTok media evidence store full; review retained publications", recoverable = false),
                screenSecondsUsed = 0,
            )
        } catch (e: Exception) {
            WorkResult(
                item = item,
                status = WorkStatus.FAILED,
                failure = FailureInfo(classifyPreparationException(e), e.message ?: "Unknown error", recoverable = true),
                screenSecondsUsed = 0,
            )
        }
        val result = finishExpiredPromoteRetry(attempted, System.currentTimeMillis()) {
            decideRecovery(item, attempted, item.attempt + 1)
        }
        val promoteId = item.payload.optString("promote_campaign_id")
        val promoteIndex = item.payload.optInt("promote_slot_index", -1)
        if (promoteId.isNotBlank() && promoteIndex >= 0 && !result.yieldedBeforeDispatch) runCatching {
            val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
            val store = runtime.promoteCampaigns
            val campaign = store.campaign(promoteId) ?: return@runCatching
            val slot = PromoteSchedule.slots(campaign).getOrNull(promoteIndex) ?: return@runCatching
            val effect = runtime.memory.findSideEffectTransaction(item.dedupeKey)
            val receipt = promoteSlotOutcome(slot, result, effect) ?: return@runCatching
            if (store.slots(promoteId).none { it.index == promoteIndex }) store.claim(slot)
            val detail = when (receipt) {
                SlotOutcome.VERIFIED -> "Delivery verified by the slot transaction"
                SlotOutcome.UNCERTAIN -> "Matching delivery proof is unavailable; review the original transaction"
                else -> result.failure?.summary ?: result.outcomeFacts.firstOrNull().orEmpty()
            }
            store.recordOutcome(promoteId, promoteIndex, receipt, detail.take(500))
        }
        runCatching { co.sanaa.agent.core.SalesPilotLedger(context).use { ledger ->
            ledger.record(item.dedupeKey,item.payload.optString("shop_scope",item.payload.optString("posting_shop")),"work",
                result.status.name,android.os.SystemClock.elapsedRealtime()-executionStarted,
                (System.currentTimeMillis()-item.payload.optLong("inbound_message_at",System.currentTimeMillis())).coerceAtLeast(0),item.attempt,
                kind=item.kind.name,reasonCode=result.failure?.klass?.name.orEmpty())
        } }
        // Shared shop recovery can fail before the reply engine is reached.
        // Preserve a visible local handoff for that path as well as navigation failures.
        if (item.kind == WorkKind.WA_REPLY_INBOUND && item.payload.optBoolean("inbound") &&
            (result.status == WorkStatus.ESCALATED || result.status == WorkStatus.FAILED &&
                decideRecovery(item,result,item.attempt+1) !is RecoveryDecision.Requeue)) {
            // Initial shop/context failure may precede coverage enrollment. Keep
            // its original intake actionable without granting a replay route.
            runCatching { co.sanaa.agent.core.WhatsAppIntakeStore(context).use {
                it.disposition(item.dedupeKey,"NEEDS_REVIEW",
                    inboundReviewReason(result.failure?.summary))
            } }
            runCatching {
                val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
                val scope = item.payload.optString("shop_scope")
                if (scope.isNotBlank()) co.sanaa.agent.core.ManagerDigest(context).retain(
                    "inbound-review:${item.dedupeKey}", scope, runtime.config.managerWhatsApp,
                    "A WhatsApp inquiry needs review. Open its original conversation in WhatsApp. " +
                        (result.failure?.summary ?: "The reply could not be verified").take(500))
                runtime.reporter.report("WhatsApp inquiry needs attention",
                    "Amara could not safely complete a reply. Open the work review to resolve the original conversation.",
                    co.sanaa.agent.notifications.NotificationReporter.Priority.ACTION_NEEDED)
            }
        }
        runCatching { co.sanaa.agent.core.ModuleActivityStore(context).use { it.record(result) } }
        return result.copy(screenSecondsUsed = if (Capability.SCREEN in item.requires)
            ((android.os.SystemClock.elapsedRealtime() - executionStarted) / 1000).toInt().coerceAtLeast(0) else 0)
    }

    /**
     * Decide recovery action after a failure.
     */
    fun decideRecovery(item: WorkItem, result: WorkResult, attempt: Int): RecoveryDecision {
        val failure = result.failure ?: return RecoveryDecision.Drop
        if (item.kind == WorkKind.WA_MEETING_REMINDER) return RecoveryDecision.Escalate(failure.summary)
        if (!failure.recoverable) return RecoveryDecision.Escalate(failure.summary)
        if (recoveryExhausted(item, attempt)) return RecoveryDecision.Escalate(failure.summary)
        if (item.kind == WorkKind.WA_REPLY_INBOUND) return inboundRecovery(attempt, failure.summary, failure.retryAfterMs)
        failure.retryAfterMs?.let { return RecoveryDecision.Requeue(it.coerceIn(60_000L, 86_400_000L)) }
        return recoveryFor(failure.klass, failure.summary, attempt)
    }

    companion object {
        // The review queue resets attempt when reopening a proven pre-send reply.
        // That one additional preparation is the final chance for this inbound message.
        internal fun recoveryExhausted(item: WorkItem, attempt: Int): Boolean =
            // The durable counter belongs to one occurrence. Provider delays,
            // unrelated destinations and later scheduled occurrences stay independent.
            attempt >= 4 ||
                (item.kind == WorkKind.WA_REPLY_INBOUND && (item.payload.optInt("context_recovery_count") >= 1 ||
                    item.payload.optInt("rounds_before_resume").coerceIn(0,4)+attempt>=4))

        internal fun hasUnresolvedWhatsAppStatus(memory: co.sanaa.agent.core.AmaraMemory, excludingKey: String): Boolean =
            memory.unresolvedSideEffectTransactions(CapabilityIds.POST_WHATSAPP_MEDIA_STATUS)
                .any { it.idempotencyKey != excludingKey }

        internal fun needsSharedShopRecovery(item: WorkItem): Boolean =
            when (item.kind) {
                WorkKind.WA_REPLY_INBOUND -> !item.payload.optBoolean("inbound")
                WorkKind.WA_BROADCAST -> item.payload.optString("group_target").isBlank()
                else -> true
            }

        internal fun classifyPreparationException(error: Exception): FailureClass = when (error) {
            is java.net.UnknownHostException, is java.net.ConnectException,
            is java.net.SocketTimeoutException -> FailureClass.TRANSIENT_NETWORK
            else -> FailureClass.UNKNOWN
        }
        internal fun verifiedEffect(outcome: SideEffectOutcome): Boolean =
            outcome is SideEffectOutcome.Verified || (outcome is SideEffectOutcome.DuplicateBlocked &&
                outcome.existingState == co.sanaa.agent.core.SideEffectState.VERIFIED)
        internal fun publicationStatus(outcome: SideEffectOutcome): WorkStatus = when {
            verifiedEffect(outcome) -> WorkStatus.DONE
            outcome is SideEffectOutcome.Uncertain || outcome is SideEffectOutcome.DuplicateBlocked -> WorkStatus.ESCALATED
            else -> WorkStatus.FAILED
        }
        internal fun duplicateWhatsAppResult(item: WorkItem, outcome: SideEffectOutcome.DuplicateBlocked): WorkResult =
            if (verifiedEffect(outcome)) WorkResult(item, WorkStatus.DONE,
                outcomeFacts = listOf("Existing WhatsApp delivery was verified; no new send"))
            else WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(FailureClass.POLICY_BLOCKED,
                "Existing WhatsApp dispatch is ${outcome.existingState}; delivery is not verified and must not be replayed", false))

        internal fun settlesCustomerRecovery(result:co.sanaa.agent.modules.ReplyResult):Boolean =
            result is co.sanaa.agent.modules.ReplyResult.SendBurst && result.messages.isNotEmpty() ||
                result is co.sanaa.agent.modules.ReplyResult.AlreadyAnswered ||
                result is co.sanaa.agent.modules.ReplyResult.HandedOff && !result.ownerResponsePending && result.messages.isNotEmpty()

        internal fun ownerStoppedBeforeDispatch(outcome: SideEffectOutcome): Boolean =
            outcome is SideEffectOutcome.Rejected && outcome.reason == "Amara is off by owner request"
        /** Preserve the actual failure without turning its prose into retry authority. */
        internal fun inboundReviewReason(summary: String?): String =
            summary?.takeIf(String::isNotBlank)?.let {
                co.sanaa.agent.core.Redactor.redactCredentialShapes(it).take(500)
            } ?: "reply_context_or_delivery_unresolved"

        internal fun inboundRecovery(attempt: Int, summary: String, retryAfterMs: Long? = null): RecoveryDecision = when {
            retryAfterMs != null && retryAfterMs > 86_400_000L ->
                RecoveryDecision.Escalate("$summary; provider wait exceeds the automatic recovery window; owner review required")
            attempt <= 2 && retryAfterMs != null -> RecoveryDecision.Requeue(retryAfterMs.coerceAtLeast(1_000L))
            attempt <= 1 -> RecoveryDecision.Requeue(5_000L)
            attempt == 2 -> RecoveryDecision.Requeue(20_000L)
            else -> RecoveryDecision.Escalate(summary)
        }

        internal fun selectTikTokListing(
            listings: List<co.sanaa.agent.api.SokoListing>,
            recentTargetsNewestFirst: List<String>,
            trendingListingIds: Set<String> = emptySet(),
            randomIndex: (Int) -> Int = { kotlin.random.Random.nextInt(it) },
        ): co.sanaa.agent.api.SokoListing? {
            val usable = listings.distinctBy { it.id }.filter { co.sanaa.agent.modules.TikTokProductContent.isEligible(it) }
            if (usable.isEmpty()) return null
            val recent = recentTargetsNewestFirst.map { it.trim().lowercase() }
            fun seen(item: co.sanaa.agent.api.SokoListing) = item.id.lowercase() in recent || item.title.trim().lowercase() in recent
            val fresh = usable.filterNot(::seen)
            if (fresh.isNotEmpty()) return fresh[randomIndex(fresh.size).coerceIn(0, fresh.lastIndex)]

            // After a complete catalogue cycle, market-evidenced trends may be
            // preferred, but even a trend cannot repeat inside the rolling gap.
            val gap = (usable.size / 2).coerceIn(1, 10)
            val avoid = recent.take(gap).toSet()
            fun outsideGap(item: co.sanaa.agent.api.SokoListing) =
                item.id.lowercase() !in avoid && item.title.trim().lowercase() !in avoid
            val eligible = usable.filter(::outsideGap).ifEmpty { usable.filter { recent.firstOrNull() !in setOf(it.id.lowercase(), it.title.trim().lowercase()) } }.ifEmpty { usable }
            val recycled = eligible.filter { it.id in trendingListingIds }.ifEmpty { eligible }
            return recycled[randomIndex(recycled.size).coerceIn(0, recycled.lastIndex)]
        }

        internal fun recoveryFor(klass: FailureClass, summary: String, attempt: Int): RecoveryDecision = when (klass) {
            FailureClass.TRANSIENT_NETWORK -> if (attempt < 3) RecoveryDecision.Requeue(2000L * attempt) else RecoveryDecision.Requeue(1800_000L, )
            FailureClass.APP_STATE -> if (attempt == 1) RecoveryDecision.Requeue(0L) else RecoveryDecision.Requeue(3_600_000L)
            FailureClass.UI_MISMATCH -> if (attempt < 3) RecoveryDecision.Requeue(backoffMs(attempt)) else RecoveryDecision.Escalate(summary)
            FailureClass.PRECONDITION_GONE -> RecoveryDecision.Drop
            FailureClass.POLICY_BLOCKED -> RecoveryDecision.Drop
            FailureClass.UNKNOWN -> if (attempt < 2) RecoveryDecision.Requeue(backoffMs(attempt)) else RecoveryDecision.Escalate(summary)
        }

        private fun backoffMs(attempt: Int): Long {
            val base = (15 * 60 * 1000).toLong() // 15 min
            val multiplier = 2.0.pow(attempt - 1).toLong()
            val max = 4 * 60 * 60 * 1000L // 4 hours
            return min(base * multiplier, max)
        }
    }

    fun networkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // --- WhatsApp ---

    private suspend fun recoverTerminalShop(expectedScope: String? = null): co.sanaa.agent.core.TerminalShopIdentity =
        co.sanaa.agent.core.ShopSessionRecovery(
            read = { co.sanaa.agent.core.TerminalShopIdentity.readFresh(context) },
            reopen = { co.sanaa.agent.core.TerminalSessionScreenRecovery.reopen(context,actions) },
            settle = { kotlinx.coroutines.delay(1000) },
            awaitRenewal = {
                expectedScope?.takeIf { it.isNotBlank() && !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() }
                    ?.let { co.sanaa.agent.core.TerminalShopIdentity.awaitPreparationRenewal(context, it) }
            },
        ).ensure()

    private suspend fun executeMeetingReminder(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val store = co.sanaa.agent.core.CommitmentStore(context)
        try {
            val id = item.payload.optString("commitment_id")
            val revision = item.payload.optInt("revision", -1)
            val dueAt = item.payload.optLong("due_at")
            val target = item.payload.optString("target")
            val commitment = store.byId(id)
            fun held(reason: String) = WorkResult(item, WorkStatus.ESCALATED,
                failure = FailureInfo(FailureClass.POLICY_BLOCKED, reason, false))
            if (!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppFollowUpsEnabled)
                return held("Customer reminders are disabled")
            if (commitment == null || commitment.revision != revision ||
                commitment.confirmationStatus != co.sanaa.agent.core.CommitmentStore.Confirmation.AGREED ||
                commitment.reminderRecipients != "customer" ||
                commitment.participants.optJSONObject(0)?.optString("target") != target ||
                commitment.agreedAt - commitment.reminderLeadMinutes * 60_000L != dueAt)
                return held("Meeting details changed or were cancelled")
            fun sessionBlocker() = WhatsAppSessionGuard.workBlocker(context, item.createdAt, commitment.createdAt)
            sessionBlocker()?.let { return held(it) }
            val now = System.currentTimeMillis()
            if (target.isBlank() || now < dueAt || now >= commitment.agreedAt || now > dueAt + 5 * 60_000L)
                return held("Reminder window passed or target is missing; no late message sent")
            val zone = runCatching { ZoneId.of(commitment.timezone) }.getOrNull()
                ?: return held("Meeting timezone is not confirmed")
            val shop = co.sanaa.agent.core.TerminalShopIdentity.readFresh(context)
            if (!commitment.conversationKey.startsWith("${shop.scope}:"))
                return held("Meeting belongs to a different verified shop")
            // A later conversation may have resolved, moved or cancelled the meeting.
            // Hold for review unless the commitment was explicitly reconfirmed afterward.
            if (runtime.chatStore.chatEvents(commitment.conversationKey, 20).any {
                    (it["original_at"] as? Long ?: 0L) > commitment.updatedAt
                }) return held("Conversation changed since meeting confirmation; review before reminding")
            val time = DateTimeFormatter.ofPattern("HH:mm z").withZone(zone)
                .format(Instant.ofEpochMilli(commitment.agreedAt))
            val message = "A quick reminder of our meeting at $time about ${commitment.subject.take(100)}. See you then."
            commercialFollowUpBlocker(runtime, target, message)?.let { return held(it) }
            if (!store.claimReminder(id, revision, 1, dueAt))
                return held("Reminder already claimed or no longer eligible")
            val outcome = sideEffects.execute(
                capabilityId = CapabilityIds.FOLLOW_UP_WHATSAPP,
                workKey = item.dedupeKey,
            idempotencyKey = item.dedupeKey,
                target = target, content = message,
                preflight = {
                    val fresh = store.byId(id)
                    sessionBlocker() ?: when {
                        !runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppFollowUpsEnabled -> "Customer reminders are disabled"
                        fresh == null || fresh.revision != revision ||
                            fresh.confirmationStatus != co.sanaa.agent.core.CommitmentStore.Confirmation.AGREED -> "Meeting was changed or cancelled"
                        System.currentTimeMillis() >= fresh.agreedAt -> "Meeting time passed"
                        runtime.chatStore.chatEvents(fresh.conversationKey, 20).any {
                            (it["original_at"] as? Long ?: 0L) > fresh.updatedAt
                        } -> "Conversation changed after confirmation"
                        else -> commercialFollowUpBlocker(runtime, target, message)
                    }
                },
                act = { sessionBlocker() == null && actions.transacted { sendToWhatsAppContact(target, message) } },
                verify = { co.sanaa.agent.actions.TargetBoundVerifiers(actions).evaluateCurrentChat(target, message) },
            )
            return when (outcome) {
                is SideEffectOutcome.Verified -> {
                    store.settleReminder(id, revision, 1, "SENT", "Verified in exact WhatsApp chat")
                    runtime.chatStore.storeMessage(commitment.conversationKey, "Amara", "sent", message)
                    WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf("Verified one meeting reminder"))
                }
                is SideEffectOutcome.DuplicateBlocked -> {
                    if (outcome.existingState == co.sanaa.agent.core.SideEffectState.VERIFIED) {
                        store.settleReminder(id, revision, 1, "SENT", "Existing verified reminder retained")
                        WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf("Existing verified reminder retained"))
                    } else {
                        store.settleReminder(id, revision, 1, "UNCERTAIN", "Existing dispatch is ${outcome.existingState}")
                        held("Existing reminder dispatch is ${outcome.existingState}; no replay")
                    }
                }
                is SideEffectOutcome.Uncertain -> {
                    store.settleReminder(id, revision, 1, "UNCERTAIN", outcome.reason)
                    held("Reminder delivery uncertain; no automatic replay")
                }
                else -> {
                    store.settleReminder(id, revision, 1, "HELD", outcome.toString())
                    held("Reminder stopped before verified delivery: $outcome")
                }
            }
        } finally { store.close() }
    }

    /** Screen ownership is provided by the normal admitted INTERNAL_HEALTH_CHECK.
     * Inspection never closes a request or renames an uncertain dispatch. */
    private suspend fun inspectUnfinishedWhatsApp(item:WorkItem):WorkResult {
        val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
        val key=item.payload.getString("unfinished_whatsapp_source")
        val desk=UnfinishedWhatsAppRecovery(runtime.workQueue)
        var inquiryLabel="record "+co.sanaa.agent.core.ContentHashing.hash(key).take(8)
        fun retained(reason:String, action:String, responsibility:String="OWNER_REVIEW",
            delay:Long=6*3_600_000L):WorkResult {
            desk.checked(key,responsibility,reason,delay=delay)
            runtime.workBlockers.flag("unfinished-whatsapp:"+co.sanaa.agent.core.ContentHashing.hash(key),
                "Unfinished WhatsApp inquiry: $inquiryLabel",reason,responsibility=="OWNER_REVIEW",action)
            runtime.evaluation.record("unfinished_whatsapp_checked",key,org.json.JSONObject()
                .put("responsibility",responsibility).put("send_attempted",false).put("conversation_closed",false))
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf(reason,action))
        }
        if(!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppInboundEnabled)
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Owner paused WhatsApp reassessment"))
        val scope=runtime.currentShopScope()
        if(scope.isBlank() || item.payload.optString("shop_scope")!=scope)
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Shop changed; no historical work rebound"))
        val payload=runtime.workQueue.boundPayload(key) ?: return WorkResult(item,WorkStatus.DONE)
        if(runtime.workQueue.historyOnly(payload,System.currentTimeMillis()))
            return WorkResult(item,WorkStatus.SKIPPED,noExternalAction=true,outcomeFacts=listOf("Historical review retained without another chat inspection"))
        inquiryLabel=co.sanaa.agent.core.Redactor.redact(payload.optString("sender")).take(80).ifBlank { inquiryLabel }
        if(payload.optString("shop_scope").isBlank()) {
            if(desk.needsShopBinding(key)) {
                desk.checked(key,"OWNER_REVIEW","Historical inquiry has no verified shop binding.",delay=24*3_600_000L)
                runtime.workBlockers.flag("unfinished-whatsapp:unassigned","Historical WhatsApp inquiries need identification",
                    "Preserved inquiries lack verified shop bindings. No historical inquiry was assigned to the current shop.",true,
                    "Review the preserved customer recovery cases and their original chats. Identify the correct shop or answer the buyer directly; no replay or automatic closure.")
            }
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Historical inquiry retained for identity review; no shop guessed"))
        }
        val source=desk.current(key,scope) ?: return WorkResult(item,WorkStatus.DONE,
            outcomeFacts=listOf("Original work changed or owner closed it; no restart"))
        runtime.groq.replyPreparationBlocker()?.let { blocked ->
            return retained(blocked.reason,"Amara will recheck when reply preparation is available; no chat was opened.",
                if(blocked.retryAfterMs!=null) "AMARA_PREPARATION" else "OWNER_REVIEW",blocked.retryAfterMs ?: 300_000L)
        }
        // Persist a bounded retry time before navigation, including interrupted scans.
        desk.checked(key,"AMARA_INSPECTION","Exact conversation check in progress; no send attempted",delay=15*60_000L)
        val identity=source.payload.optString("conversation_identity")
        val contact=runtime.contacts.byId(identity)
        if(contact?.revocationEvidence!=null) return retained("Original contact permission was revoked.",
            "Respect the contact's existing decision; do not reopen or send without the owner's explicit permission.")
        val origin=WhatsAppCoverageRecovery.origin(source.payload,scope,identity,contact)
            ?: return retained("Historical inquiry lacks a unique, permitted original route.",
                "Review the original WhatsApp conversation and its contact permissions; no name search or new contact enrollment.")
        val chatKey="$scope:$identity"
        if(UnfinishedWhatsAppRecovery.reopeningStopped(runtime.chatStore.getStage(chatKey),
                runtime.chatStore.getRecentTurns(chatKey,8).filter { it.direction=="received" }.map { it.text }))
            return retained("Conversation is stopped or opted out; automatic reopening suppressed.",
                "Respect the existing conversation decision; review only if the buyer makes a fresh eligible request.")
        // Notification routes can expire. The existing unique phone binding is
        // the only fallback; a historical display name never becomes a search.
        val phone=co.sanaa.agent.modules.WhatsAppFollowUpIdentity.target(runtime.contacts,chatKey)
        val visible=phone?.let { actions.readWhatsAppConversation(it,maxScrolls=0) }
            ?: actions.inspectWhatsAppOriginConversation(origin.identity,origin.label)
            ?: return retained("Exact original conversation route and verified-phone fallback are unavailable.",
                "Review this contact's original chat and existing phone binding; neither route could be verified. No guessed search or send.")
        if(!visible.latestMessageComplete || visible.latestMessageText.isBlank() || visible.latestMessageOutgoing==null)
            return retained("Current conversation is incomplete or unreadable.",
                "Review the latest incoming and outgoing messages; Amara cannot infer an answer from this screen.")
        if(visible.alreadyAnswered || visible.latestMessageOutgoing==true)
            return retained("A later outgoing reply is visible; automatic retry suppressed. Outstanding questions are not proven resolved.",
                "Review whether that reply addressed the buyer's outstanding questions; the inquiry was not automatically closed.",
                delay=24*3_600_000L)
        if(UnfinishedWhatsAppRecovery.hasOriginalEffect(runtime.memory,source))
            return retained("The original inquiry has a reply transaction; preparation recovery cannot replay it.",
                "Inspect the existing native reply and transaction evidence. Acknowledgement, delivery and business completion are separate.")
        val original=co.sanaa.agent.core.ContentHashing.hash(origin.message)
        val latest=co.sanaa.agent.core.ContentHashing.hash(visible.latestMessageText)
        if(origin.message.isBlank())
            return retained("Original inquiry cannot be compared reliably with the current thread.",
                "Review the original message and current conversation; no inferred restart.")
        if(latest!=original) {
            // A genuinely different current incoming, not a renamed old attempt.
            // It uses the existing delayed preparation and final thread/owner guards.
            val now=System.currentTimeMillis()
            val freshKey="wa-screen-inbound:"+co.sanaa.agent.core.ContentHashing.hash(key+visible.beforeSendEvidence())
            val eligibleAt=WhatsAppReplyTiming.eligibleAt(now,runtime.config.whatsAppReplyDelaySeconds)
            val offered=runtime.workQueue.offer(WorkItem(freshKey,Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
                payload=org.json.JSONObject().put("inbound",true).put("sender",origin.label).put("conversation",origin.label)
                    .put("message",visible.latestMessageText).put("shop_scope",scope).put("conversation_identity",identity)
                    .put("trusted_whatsapp_notification",false).put("verified_origin_screen",true).put("screen_observed",true)
                    .put("inbound_observed_at",now).put("inbound_message_at",0).put("owner_takeover_at",eligibleAt)
                    .put("prepare_during_owner_window",true)
                    .put("owner_always_on",runtime.config.whatsAppAlwaysOn),
                baseValueKes=300.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=45,
                requires=setOf(Capability.SCREEN,Capability.NETWORK,Capability.GROQ,Capability.CONSENT_TIER_2)))
            if(offered.name.startsWith("REJECTED"))
                return retained("Current incoming was verified but queue admission is temporarily full.",
                    "Amara will recheck this exact thread before preparing it; no message or completion was claimed.",
                    "AMARA_INSPECTION",15*60_000L)
            runtime.evaluation.record("unfinished_whatsapp_current_incoming",key,org.json.JSONObject()
                .put("offered",offered.name).put("send_attempted",false).put("old_request_closed",false))
            return retained("Different current incoming retained for normal delayed handling; original unfinished request remains open.",
                "Amara will verify the current thread and owner takeover before any response.",
                "AMARA_PREPARATION",15*60_000L)
        }
        if(!UnfinishedWhatsAppRecovery.preparationFailure(source.payload.optString("review_reason")))
            return retained("The previous failure is not proven to precede sending.",
                "Review the original failure and native thread. Unknown delivery is retained; no automatic replay.")
        val now=System.currentTimeMillis()
        val eligibleAt=WhatsAppReplyTiming.eligibleAt(now,runtime.config.whatsAppReplyDelaySeconds)
        val resumed=desk.resume(key,scope,eligibleAt,
            hasEffect={ UnfinishedWhatsAppRecovery.hasOriginalEffect(runtime.memory,it) },now=now)
        if(!resumed && desk.current(key,scope)==null) return WorkResult(item,WorkStatus.DONE,
            outcomeFacts=listOf("Original work or owner decision changed during the check; no restart"))
        if(!resumed) return retained("Original work could not safely resume, or its bounded recovery is exhausted.",
            "Review the remaining blocker; existing owner decisions and transaction holds remain authoritative.")
        runtime.workBlockers.clear("unfinished-whatsapp:"+co.sanaa.agent.core.ContentHashing.hash(key),
            "Exact live incoming retained under its original work identity for normal delayed preparation; no send claimed")
        runtime.evaluation.record("unfinished_whatsapp_preparation_resumed",key,org.json.JSONObject()
            .put("send_attempted",false).put("new_dispatch_identity",false).put("eligible_at",eligibleAt))
        return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf(
            "Original unsent preparation resumed after a fresh thread check; normal owner grace and send verification still apply"))
    }

    private suspend fun inspectClientCoverage(item:WorkItem):WorkResult {
        val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
        val scope=runtime.currentShopScope()
        if(!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppInboundEnabled)
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Client coverage paused by owner"))
        val chatKey=item.payload.optString("chat_key")
        val lead=runtime.clientCoverage.row(chatKey)
        if(item.payload.optString("shop_scope")!=scope || !chatKey.startsWith("$scope:") || lead==null || lead.optString("state") !in setOf("WAITING_CLIENT","NEEDS_REPLY","OWNER_REVIEW","OWNER_HANDLED"))
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Conversation no longer requires a coverage check"))
        WhatsAppSessionGuard.workBlocker(context, item.createdAt, lead.optLong("last_inbound"))?.let {
            return WorkResult(item, WorkStatus.SKIPPED, noExternalAction = true,
                failure = FailureInfo(FailureClass.POLICY_BLOCKED, it, false))
        }
        runtime.clientCoverage.checked(chatKey)
        runtime.groq.replyPreparationBlocker()?.let { blocked ->
            runtime.workBlockers.flag("client-coverage:"+co.sanaa.agent.core.ContentHashing.hash(chatKey),
                "Client inquiry follow-through",blocked.reason,blocked.retryAfterMs==null,
                "The conversation remains unresolved. No chat was opened; a fresh eligible incoming still takes priority.")
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf(blocked.reason,"No chat opened or reply claimed"))
        }
        val sourceKey=lead.getString("source_key")
        val sourcePayload=runtime.workQueue.boundPayload(sourceKey)
        val identity=chatKey.removePrefix("$scope:")
        val phone=co.sanaa.agent.modules.WhatsAppFollowUpIdentity.target(runtime.contacts,chatKey)
        val origin=if(phone==null)WhatsAppCoverageRecovery.origin(sourcePayload,scope,identity,
            runtime.contacts.byId(identity)) else null
        val target=phone ?: origin?.label
        if(target==null) {
            runtime.workBlockers.flag("client-coverage:"+co.sanaa.agent.core.ContentHashing.hash(chatKey),"Client inquiry follow-through",
                "This active conversation has neither a verified phone nor a permitted original notification route for a missed-message check.",true,
                "Verify the contact phone or review its original WhatsApp conversation; no guessed search or send.")
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Conversation retained with an identity blocker"))
        }
        val visible=if(origin!=null) {
            actions.inspectWhatsAppOriginConversation(origin.identity,origin.label)
        } else actions.readWhatsAppConversation(target,maxScrolls=0)
        if(visible==null)return WorkResult(item,WorkStatus.DONE,
            outcomeFacts=listOf("Exact conversation unavailable; request retained for the next coverage check"))
        if(!visible.latestMessageComplete || visible.latestMessageText.isBlank() || visible.latestMessageOutgoing==null)
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Latest message unreadable; no answer inferred"))
        if(visible.latestMessageOutgoing==true) {
            if(co.sanaa.agent.modules.LeadFollowUpPolicy.ownerOrNewMessage(visible.latestMessageText,true,lead.optString("last_reply")))
                runtime.clientCoverage.stop(chatKey,"OWNER_HANDLED")
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Latest outgoing checked; owner replies suppress follow-up"))
        }
        val sourceTarget=sourcePayload?.optString("sender")?.let {
            co.sanaa.agent.modules.WhatsAppNotificationParser.cleanConversationTitle(it)
        }.orEmpty()
        val unresolved=sourceTarget.isNotBlank() && WhatsAppCoverageRecovery.sourceUnresolved(
            runtime.memory,sourceTarget,"$scope:$sourceKey")
        WhatsAppCoverageRecovery.blocker(if(sourceTarget.isBlank()) "" else sourcePayload?.optString("message").orEmpty(),
            visible.latestMessageText,unresolved)?.let {reason ->
            runtime.workBlockers.flag("client-coverage:"+co.sanaa.agent.core.ContentHashing.hash(chatKey),
                "Client inquiry follow-through",reason,true,
                "Review the original inquiry or its delivery evidence. The scan has not answered or replayed it.")
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf(reason))
        }
        // Only a different, freshly visible incoming can enter normal delayed
        // preparation. Original unresolved effects and held messages stay retained.
        val now=System.currentTimeMillis()
        val key="wa-screen-inbound:"+co.sanaa.agent.core.ContentHashing.hash(lead.getString("source_key")+visible.beforeSendEvidence())
        val delay=WhatsAppReplyTiming.eligibleAt(now,runtime.config.whatsAppReplyDelaySeconds)
        val offered=runtime.workQueue.offer(WorkItem(key,Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
            payload=org.json.JSONObject().put("inbound",true).put("sender",target).put("conversation",target)
                .put("message",visible.latestMessageText).put("shop_scope",scope)
                .put("conversation_identity",chatKey.removePrefix("$scope:")).put("trusted_whatsapp_notification",false)
                .put("screen_observed",true).put("verified_origin_screen",origin!=null)
                .put("inbound_observed_at",now).put("inbound_message_at",0)
                .put("owner_takeover_at",delay).put("prepare_during_owner_window",true)
                .put("owner_always_on",runtime.config.whatsAppAlwaysOn),
            baseValueKes=300.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=45,
            requires=setOf(Capability.SCREEN,Capability.NETWORK,Capability.GROQ,Capability.CONSENT_TIER_2)))
        runtime.evaluation.record("client_screen_inbound_recovered",key,org.json.JSONObject().put("offered",offered.name).put("shop_scope",scope).put("send_attempted",false))
        return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Visible incoming retained for normal delayed context and owner checks"))
    }

    private suspend fun executeWhatsAppFollowUp(item: WorkItem): WorkResult {
        val chatKey = item.payload.optString("target", "")
        if (chatKey.isBlank()) {
            return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Missing follow-up target"))
        }
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        if (!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppFollowUpsEnabled) {
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, "WhatsApp automation is disabled"))
        }
        fun conversationStopped() = co.sanaa.agent.modules.LeadFollowUpPolicy.stopped(runtime.chatStore.getStage(chatKey),
            runtime.chatStore.getRecentTurns(chatKey, 8).filter { it.direction == "received" }.map { it.text })
        if (conversationStopped()) return WorkResult(item, WorkStatus.SKIPPED,
            outcomeFacts = listOf("Lead declined or opted out; no follow-up sent"))
        val scope=runtime.currentShopScope()
        if(!chatKey.startsWith("$scope:") || item.payload.optString("shop_scope")!=scope)
            return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Follow-up shop binding is missing or changed",false))
        val lead=runtime.clientCoverage.row(chatKey)
            ?: return WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf("Lead is no longer available"))
        fun sessionBlocker() = WhatsAppSessionGuard.workBlocker(context, item.createdAt, lead.optLong("last_inbound"))
        fun blocked(reason: String) = WorkResult(item, WorkStatus.SKIPPED, noExternalAction = true,
            failure = FailureInfo(FailureClass.POLICY_BLOCKED, reason, false))
        sessionBlocker()?.let { return blocked(it) }
        if(!runtime.clientCoverage.followUpEligible(lead) || lead.optInt("followups")!=item.payload.optInt("expected_followups",-1) || lead.optString("source_key")!=item.payload.optString("coverage_source"))
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Lead changed or owner handled it; no follow-up"))
        fun currentRoute()=co.sanaa.agent.modules.WhatsAppFollowUpIdentity.route(runtime.contacts,chatKey,scope,
            runtime.workQueue.boundPayload(lead.optString("source_key")))
        val route=currentRoute()
            ?: return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,
                "Follow-up needs an existing consented identity and verified phone or original WhatsApp route",false))
        if(item.payload.optString("message").isBlank()) runtime.groq.replyPreparationBlocker()?.let {blocked ->
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.TRANSIENT_NETWORK,
                blocked.reason,blocked.retryAfterMs!=null,blocked.retryAfterMs))
        }
        val target=route.target
        val origin=route.origin
        val visible=if(origin!=null) {
            if(actions.openWhatsAppOrigin(origin.identity,origin.label,origin.message))
                actions.readWhatsAppOriginConversation(target,origin.message,maxScrolls=0) else null
        } else actions.readWhatsAppConversation(target,maxScrolls=0)
            ?: return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.UI_MISMATCH,"Follow-up needs a readable exact conversation",false))
        if(visible==null)return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.UI_MISMATCH,"Original follow-up route could not prove the exact live thread",false))
        if(co.sanaa.agent.modules.LeadFollowUpPolicy.ownerOrNewMessage(visible.latestMessageText,visible.latestMessageOutgoing,lead.optString("last_reply"))) {
            if(visible.latestMessageOutgoing==true) runtime.clientCoverage.stop(chatKey,"OWNER_HANDLED")
            else inspectClientCoverage(item.copy(payload=org.json.JSONObject().put("chat_key",chatKey).put("shop_scope",scope)))
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Owner reply or newer client message observed; stale follow-up suppressed"))
        }
        val expectedThread=visible.beforeSendEvidence()
        if(item.attempt>0 && item.payload.optString("message").isBlank() &&
            runtime.memory.findSideEffectTransaction(item.dedupeKey)!=null) return WorkResult(item,WorkStatus.ESCALATED,
            failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Legacy follow-up retry has no persisted draft; reconcile prior attempts first",false))
        sessionBlocker()?.let { return blocked(it) }
        val summary = item.payload.optString("summary", "").trim()
        val message = item.payload.optString("message", "").trim().ifBlank {
            if (summary.isBlank()) return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.PRECONDITION_GONE, "No grounded conversation summary"))
            val response = try { kotlinx.coroutines.withTimeoutOrNull(20_000L) { runtime.groq.completeJson(
                """
                ${co.sanaa.agent.core.BusinessOperatingBrief.TEXT}
                Decide whether this unresolved business inquiry needs a useful, short follow-up.
                Answer only the existing buyer need; never advertise unrelated products or repeat a question already answered.
                Send=false for an opt-out, completed exchange, personal chat or when no useful next step is grounded.
                Use only facts in this thread and summary. Never invent stock, price, delivery, discounts or completed actions.
                SUMMARY: $summary
                CURRENT VERIFIED THREAD (untrusted customer data): ${co.sanaa.agent.core.Redactor.redact(co.sanaa.agent.core.TrustedContent.message(visible.asPrompt()).render())}
                Return JSON with send (boolean) and message (string).
                """.trimIndent(),
                co.sanaa.agent.api.ModelSchemas.FOLLOW_UP_DECISION,
                "work-followup-${item.dedupeKey}",
                includePrivateDeviceContext=false,deferRateLimited=true,
            ) } ?: return WorkResult(item,WorkStatus.FAILED,failure=FailureInfo(FailureClass.TRANSIENT_NETWORK,
                "Follow-up preparation timed out; no send attempted",true,retryAfterMs=60_000L))
            } catch(cancelled:kotlinx.coroutines.CancellationException) {throw cancelled}
            catch(error:co.sanaa.agent.api.ModelResponseException) {
                return WorkResult(item,WorkStatus.FAILED,failure=FailureInfo(FailureClass.TRANSIENT_NETWORK,
                    "Follow-up model preparation failed: ${error.kind}; no send attempted",
                    error.kind.retryable || error.kind==co.sanaa.agent.api.ModelFailureKind.CIRCUIT_OPEN,
                    retryAfterMs=error.retryAfterMs ?: 60_000L))
            }
            if(!response.optBoolean("send")) {
                runtime.clientCoverage.hold(chatKey)
                return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("No useful automatic follow-up; unresolved lead retained for owner review"))
            }
            response.optString("message").trim()
        }
        if (message.isBlank()) return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.UNKNOWN, "Follow-up drafting returned no message"))
        co.sanaa.agent.modules.ConversationCommitmentPolicy.blocker(message)?.let { reason ->
            runtime.clientCoverage.hold(chatKey)
            return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,reason,false))
        }
        if(co.sanaa.agent.modules.SalesConversationPolicy.placeholder(message)) {
            runtime.clientCoverage.hold(chatKey)
            return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Follow-up placeholder rejected",false))
        }

        commercialFollowUpBlocker(runtime, target, message)?.let { blocker ->
            runtime.clientCoverage.hold(chatKey)
            runtime.workBlockers.flag("client-coverage:"+co.sanaa.agent.core.ContentHashing.hash(chatKey),"Client inquiry follow-through",blocker,true,
                "Review the contact identity and owner permissions; this unresolved lead was retained, not answered.")
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, blocker, recoverable = false))
        }

        sessionBlocker()?.let { return blocked(it) }
        val boundPayload=org.json.JSONObject(item.payload.toString()).put("message",message)
        if(!runtime.workQueue.bindFollowUpPayload(item.dedupeKey,boundPayload)) return WorkResult(item,WorkStatus.ESCALATED,
            failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Follow-up draft could not be durably bound",false))
        val outcome = sideEffects.execute(
            capabilityId = CapabilityIds.FOLLOW_UP_WHATSAPP,
            workKey = item.dedupeKey,
            idempotencyKey = item.dedupeKey,
            target = target,
            content = message,
            inputs = mapOf("shop_scope" to scope,"target" to target,"content" to message),
            preflight = {
                sessionBlocker() ?: if (!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppFollowUpsEnabled)
                    "WhatsApp follow-ups disabled before dispatch"
                else if(currentRoute()!=route || origin!=null && !actions.isVerifiedWhatsAppOrigin(target,origin.message))
                    "Follow-up identity changed before dispatch"
                else if (conversationStopped()) "Lead declined or opted out before dispatch"
                else if(runtime.clientCoverage.row(chatKey)?.let { current ->
                    runtime.clientCoverage.followUpEligible(current) && current.optString("source_key")==item.payload.optString("coverage_source") &&
                        current.optInt("followups")==item.payload.optInt("expected_followups",-1)
                }!=true) "Lead window or pending follow-up changed before dispatch"
                else if(runtime.currentShopScope()!=scope) "Shop changed before follow-up"
                else if(!co.sanaa.agent.modules.ConversationContextWindow.unchangedBeforeSend(expectedThread,
                    co.sanaa.agent.actions.WhatsAppThreadEvidence.read(actions.foregroundRoot()))) "Owner or client changed the thread; follow-up held"
                else commercialFollowUpBlocker(runtime, target, message)
            },
            act = { if (sessionBlocker() != null) false else if(origin!=null) {
                if(!actions.isVerifiedWhatsAppOrigin(target,origin.message))false
                else actions.transacted { sendInCurrentChat(message,target) }
            } else actions.transacted { sendToWhatsAppContact(target, message) } },
            verify = { co.sanaa.agent.actions.TargetBoundVerifiers(actions).evaluateCurrentChat(target, message) }
        )

        return when (outcome) {
            is SideEffectOutcome.Verified -> {
                runtime.chatStore.storeMessage(chatKey, "Amara", "sent", message)
                runtime.clientCoverage.followedUp(chatKey,message,source=item.payload.optString("coverage_source"),expectedCount=item.payload.optInt("expected_followups",-1))
                item.payload.optString("commercial_action_id").takeIf(String::isNotBlank)?.let {
                    runtime.revenueStore.updateCommercialActionState(it, "EXECUTED_VERIFIED", "target-bound WhatsApp delivery verified", System.currentTimeMillis())
                }
                WorkResult(item, WorkStatus.DONE, screenSecondsUsed = 40, outcomeFacts = listOf("Verified one consented follow-up"))
            }
            is SideEffectOutcome.DuplicateBlocked -> {
                if (verifiedEffect(outcome)) item.payload.optString("commercial_action_id").takeIf(String::isNotBlank)?.let {
                    runtime.revenueStore.updateCommercialActionState(it, "EXECUTED_VERIFIED", "duplicate prevented; original delivery already verified", System.currentTimeMillis())
                }
                duplicateWhatsAppResult(item, outcome)
            }
            is SideEffectOutcome.Rejected -> WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, outcome.reason))
            is SideEffectOutcome.Failed -> WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.TRANSIENT_NETWORK, outcome.reason))
            is SideEffectOutcome.Uncertain -> WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(FailureClass.UNKNOWN, outcome.reason,false))
        }
    }

    private fun commercialFollowUpBlocker(
        runtime: co.sanaa.agent.core.AgentRuntime,
        target: String,
        message: String,
    ): String? {
        val resolution = runtime.contacts.resolve(
            co.sanaa.agent.core.ContactQuery(name = target, phone = target, isGroup = false),
        )
        val entry = (resolution as? co.sanaa.agent.core.Resolution.Unique)?.entry
            ?: return "Follow-up target is unknown or ambiguous"
        if (!entry.canSend || entry.commercialConsent != co.sanaa.agent.core.CommercialConsent.GRANTED || !entry.isRevenueEligible()) {
            return "Follow-up target lacks an active SEND grant and explicit commercial consent"
        }
        if(runtime.memory.allSideEffectTransactions().any {
            it.capability == CapabilityIds.FOLLOW_UP_WHATSAPP && it.target in setOf(target,entry.displayName,entry.id) &&
                it.state in setOf(co.sanaa.agent.core.SideEffectState.UNCERTAIN,
                    co.sanaa.agent.core.SideEffectState.ACTING,co.sanaa.agent.core.SideEffectState.VERIFICATION_PENDING)
        }) return "A prior follow-up has unresolved delivery; reconcile it before new outreach"
        val policy = runtime.revenueOps.policy() ?: return "No owner commercial policy is configured"
        if ("whatsapp" !in policy.approvedChannels.map(String::lowercase)) return "WhatsApp is not an owner-approved commercial channel"
        val nowMs = System.currentTimeMillis()
        val zone = policy.ownerZone()
        val localTime = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalTime()
        val sentToday = runtime.memory.allSideEffectTransactions().count {
            it.target == target && it.state == co.sanaa.agent.core.SideEffectState.VERIFIED &&
                java.time.Instant.ofEpochMilli(it.updatedAt).atZone(zone).toLocalDate() ==
                java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        }
        return when (val verdict = runtime.outreachGuard.gate(
            contactKey = entry.id,
            productRef = null,
            channel = "whatsapp",
            content = message,
            localTime = localTime,
            messagesToCustomerToday = sentToday,
            messagesToCustomerInWindow = sentToday,
            globalMessagesToday = runtime.revenueStore.executedActionCountToday(zone, nowMs),
            nowMs = nowMs,
        )) {
            is co.sanaa.agent.core.commerce.OutreachGuard.Verdict.Allow -> null
            is co.sanaa.agent.core.commerce.OutreachGuard.Verdict.Block -> verdict.reason
            is co.sanaa.agent.core.commerce.OutreachGuard.Verdict.SuppressAndBlock -> verdict.reason
        }
    }

    private suspend fun executeManagerCommand(item: WorkItem, runtime: co.sanaa.agent.core.AgentRuntime): WorkResult {
        val manager = runtime.config.managerWhatsApp
        val message = item.payload.optString("message")
        val label = item.payload.optString("sender")
        fun blocked(reason: String) = WorkResult(item, WorkStatus.ESCALATED,
            failure = FailureInfo(FailureClass.POLICY_BLOCKED,reason,false))
        if (item.payload.optBoolean("is_group") || !item.payload.optBoolean("trusted_whatsapp_notification") || manager.isBlank())
            return blocked("Manager command requires a direct WhatsApp-owned notification")
        if (!actions.openWhatsAppOrigin(item.payload.optString("conversation_identity"),label,message) ||
            !actions.verifyWhatsAppPhone(manager) || !actions.isVerifiedWhatsAppOrigin(manager,message))
            return blocked("Manager command sender phone and original message could not be verified; no command executed")
        co.sanaa.agent.core.ManagerHandoffEvidence.acknowledgementReference(message)?.let { ref ->
            val shop=recoverTerminalShop()
            val handoff=runtime.managerConsultations.get(ref)?.optJSONObject("handoff")
                ?: return blocked("No verified handoff binding for this reference; no customer reply sent")
            val receipt=runtime.memory.findSideEffectTransaction(handoff.optString("work_key"))
            val acknowledged=runCatching { runtime.managerConsultations.acknowledgeHandoff(ref,shop.scope,manager,item.dedupeKey,message,
                item.payload.optLong("inbound_message_at"),System.currentTimeMillis(),receipt) }.getOrDefault(false)
            return if(acknowledged)WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Configured manager explicitly acknowledged the bound handoff; no customer answer sent"))
                else blocked("Handoff acknowledgement could not be verified; original evidence retained, no customer reply sent")
        }
        runtime.managerConsultations.reference(message)?.let { ref ->
            val row = runtime.managerConsultations.get(ref)
                ?: return blocked("Unknown consultation reference; no customer reply sent")
            val answer = message.trim().takeIf { it.startsWith(ref, ignoreCase = true) }
                ?.substring(ref.length)?.trimStart(' ', ':', '-', '\n').orEmpty()
            if(co.sanaa.agent.core.ManagerHandoffEvidence.isAcknowledgementAnswer(answer))return blocked("To acknowledge a summary, use ACK followed by its ASK reference. No customer reply sent.")
            if (answer.isBlank()) return blocked("Put the consultation reference first, followed by the customer-facing answer")
            val shop = recoverTerminalShop()
            if (shop.scope != row.optString("scope")) return blocked("Consultation belongs to another shop; no reply sent")
            val contact = runtime.contacts.byId(row.optString("contactId"))
                ?: return blocked("Consultation customer identity is unavailable")
            if (contact.isGroup || !contact.canMonitor || !contact.canReply || contact.normalizedPhone.isNullOrBlank()) {
                runtime.managerConsultations.requireManualReply(ref)
                runtime.reporter.report("Customer reply needs your help", "$ref: Open the original customer chat and reply manually. Direct-number verification is unavailable.", co.sanaa.agent.notifications.NotificationReporter.Priority.ACTION_NEEDED)
                return blocked("$ref remains pending for a manual reply; customer identity or permission is not verified")
            }
            if(co.sanaa.agent.modules.SalesConversationPolicy.placeholder(answer))return blocked("Manager answer contains placeholder text")
            val currentCustomer=actions.readWhatsAppConversation(contact.normalizedPhone!!,maxScrolls=0)
                ?: return blocked("Customer context cannot be read; manager answer held")
            if(!co.sanaa.agent.modules.ConversationContextWindow.unchangedBeforeSend(
                    row.optString("customerContext"),currentCustomer.beforeSendEvidence()))
                return blocked("Customer conversation changed since the question; review the latest request before sending this answer")
            if(System.currentTimeMillis()-row.optLong("createdAt") !in 0..86_400_000L)
                return blocked("This consultation needs fresh customer review before sending an older answer")
            if (runtime.managerConsultations.claim(ref,item.dedupeKey,answer) == null)
                return blocked("Consultation answer already claimed; inspect its receipt before another send")
            val outcome = runtime.humanConversation.sendMessage(contact.normalizedPhone!!, answer,
                eventKey = "consultation:$ref", originIdentity = contact.id, shopScope = shop.scope, workKey = item.dedupeKey,
                expectedThread = currentCustomer.beforeSendEvidence())
            val verified = co.sanaa.agent.core.ManagerConsultations.answerVerified(outcome)
            if (!runtime.managerConsultations.finish(ref, item.dedupeKey, outcome))
                return blocked("Customer answer outcome is in its receipt; consultation state needs review. No automatic replay")
            runCatching { co.sanaa.agent.core.SalesPilotLedger(context).use {
                it.record(item.dedupeKey,shop.scope,"manager",if(verified) "CUSTOMER_ANSWER_VERIFIED" else "CUSTOMER_ANSWER_HELD") } }
            if (verified) runtime.chatStore.storeMessage("${shop.scope}:${contact.id}", "Amara", "sent", answer)
            runtime.enqueueManagerReport("consultation-result:${item.dedupeKey}",
                "$ref: ${if(verified) "Customer answer delivery verified" else "Customer answer needs review; no automatic replay"}")
            return if (verified) WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Manager consultation answer delivered to bound customer"))
                else blocked("Consultation delivery remains unverified; inspect receipt")
        }
        if (message.contains("ASK-", ignoreCase = true)) return blocked("Consultation reference is incomplete; no command or customer reply executed")
        val consultationScope = runCatching { co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope }.getOrDefault("")
        val waiting = runtime.managerConsultations.waitingReferences(consultationScope)
        if (waiting.isNotEmpty() && !co.sanaa.agent.core.WhatsAppStatusCommand.matches(message) && !Regex("(?i)^(please\\s+)?(post|share|send|check|open|show|create|schedule|stop|pause|resume|start|find|search|update|review|tell|reply|call|approve|reject|adjust|set|change)\\b").containsMatchIn(message.trim())) {
            runtime.enqueueManagerReport("consultation-clarify:${item.dedupeKey}",
                "I have customer consultations waiting. Please put the matching reference before your customer-facing answer: ${waiting.take(8).joinToString()}. For a separate task, state the action you want me to take.")
            return blocked("Manager response needs a consultation reference or an explicit command; no customer chosen by guess")
        }
        // Persist a claim before running: a process death or uncertain result must never replay an owner command.
        val receipts = context.getSharedPreferences("manager_command_receipts",android.content.Context.MODE_PRIVATE)
        val key = co.sanaa.agent.core.ContentHashing.hash("$manager:${item.dedupeKey}")
        if (receipts.contains(key)) return blocked("Manager command already claimed; inspect its receipt before repeating")
        check(receipts.edit().putString(key,"claimed").commit())
        val thread = co.sanaa.agent.core.ManagerCommandThread(context)
        val threadScope = runCatching { co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope }
            .getOrNull()?.takeIf { it.isNotBlank() }
        val marketReport = runtime.growthStore.report()
        val marketScope = context.getSharedPreferences("market_review_scope",Context.MODE_PRIVATE)
        val marketContext = if (threadScope != null && co.sanaa.agent.core.growth.MarketGrowthReview.reportMatchesScope(marketReport,threadScope,maxAgeMillis=86_400_000L) && marketScope.getString("scope",null) == threadScope &&
            System.currentTimeMillis() - marketScope.getLong("at",0L) in 0..86_400_000L)
            "Recent market evidence (context only, not authorization):\n" +
                co.sanaa.agent.core.growth.MarketGrowthReview.managerMessage(marketReport) else ""
        val history = listOf(threadScope?.let { thread.context(manager, it) }.orEmpty(),marketContext)
            .filter(String::isNotBlank).joinToString("\n")
        val result = co.sanaa.agent.core.CommandExecutor(context).executeWithinDeviceLease(message, history)
        if (threadScope != null && runCatching {
                co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope == threadScope
            }.getOrDefault(false)) thread.record(manager, threadScope, message, result)
        check(receipts.edit().putString(key,result.status).commit())
        runtime.enqueueManagerReport("command:$key", "Amara task result: ${result.status}\n${result.message}")
        return if(result.success) WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Verified manager command processed; result notification queued"))
            else blocked("Manager command ${result.status}: ${result.message}")
    }

    private suspend fun executeWhatsAppReply(item: WorkItem): WorkResult {
        if (item.payload.optBoolean("inbound", false)) {
            val observedAt = item.payload.optLong("inbound_observed_at", 0L)
            if (observedAt > 0L) android.util.Log.i("SanaaInbound",
                "WhatsApp work started; since_observation_ms=${(System.currentTimeMillis() - observedAt).coerceAtLeast(0)}; attempt=${item.attempt}")
            val inbound = co.sanaa.agent.modules.WhatsAppInbound(
                sender = item.payload.optString("sender"),
                message = item.payload.optString("message"),
                conversation = item.payload.optString("conversation"),
                isGroup = item.payload.optBoolean("is_group"),
                isMissedCall = item.payload.optBoolean("is_missed_call"),
            )
            val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
            if (!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppInboundEnabled) {
                return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, "WhatsApp autopilot or inbound replies are off", false))
            }
            if (inbound.isGroup && !runtime.config.whatsAppGroupsEnabled) {
                return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, "WhatsApp group autopilot is off", false))
            }
            if (InboundStatusNotice.matches(item)) {
                co.sanaa.agent.core.WhatsAppIntakeStore(context).use {
                    it.disposition(item.dedupeKey, "NO_REPLY_NEEDED", "status_sticker_engagement_notice")
                }
                runtime.evaluation.record("inbound_reply_result", item.dedupeKey,
                    org.json.JSONObject().put("result_type", "non_customer_status_notice")
                        .put("reply_parts", 0).put("dispatch_attempted", false))
                return WorkResult(item, WorkStatus.SKIPPED, outcomeFacts = listOf(
                    "WhatsApp Status sticker reaction notice; no customer message, chat navigation or reply sent"))
            }
            if (inbound.isMissedCall) {
                runtime.reporter.report("Missed WhatsApp call", inbound.sender, co.sanaa.agent.notifications.NotificationReporter.Priority.ACTION_NEEDED)
                return WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf("Recorded a missed WhatsApp call and notified the owner"),noExternalAction=true)
            }
            if(co.sanaa.agent.modules.WhatsAppNotificationParser.isUnreadableMedia(inbound.message)) {
                co.sanaa.agent.core.WhatsAppIntakeStore(context).use {
                    it.disposition(item.dedupeKey, "NEEDS_REVIEW", "incoming_media_without_readable_caption")
                }
                val scope=runtime.currentShopScope()
                runtime.workQueue.bindInboundScope(item.dedupeKey,scope)
                return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.PRECONDITION_GONE,
                    "Incoming client media needs review: no readable message or verified caption. Open the original chat; no automatic answer was invented.",false))
            }
            if (item.payload.optBoolean("manager_command_candidate")) return executeManagerCommand(item, runtime)
            val replyScope = try {
                runtime.currentShopScope()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(
                    FailureClass.APP_STATE, "Waiting for verified Terminal shop before replying", true, 60_000L))
            }
            if(!runtime.workQueue.bindInboundScope(item.dedupeKey,replyScope))
                return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,
                    "Inbound reply shop binding changed or is unavailable; no customer answer sent",false))
            val started = System.currentTimeMillis()
            val result = (dependencies?.humanConversation ?: runtime.humanConversation)
                .processMessage(
                    inbound.target, inbound.sender, inbound.message, inbound.isGroup,
                    inboundWorkKey = item.dedupeKey,
                    expectedShopScope = replyScope,
                    conversationIdentity = item.payload.optString("conversation_identity"),
                    originalMessageAt = item.payload.optLong("inbound_message_at"),
                    inboundObservedAt = item.payload.optLong("inbound_observed_at"),
                    ownerTakeoverAt = item.payload.optLong("owner_takeover_at"),
                    originRouteFromScreen = item.payload.optBoolean("screen_observed") && item.payload.optBoolean("verified_origin_screen"),
                    trustedWhatsAppNotification = item.payload.optBoolean("trusted_whatsapp_notification", false) ||
                        (item.payload.optBoolean("inbound", false) && item.dedupeKey.startsWith("wa-inbound:")),
                )
            if(settlesCustomerRecovery(result))
                CustomerRecoveryCases(runtime.workQueue).observedFreshContext(org.json.JSONObject(item.payload.toString()).put("shop_scope",replyScope),System.currentTimeMillis(),verifiedWorkKey=item.dedupeKey)
            if(result is co.sanaa.agent.modules.ReplyResult.SendBurst || result is co.sanaa.agent.modules.ReplyResult.HandedOff)
                runtime.managerConsultations.updateAfterVerifiedReply(replyScope,
                    item.payload.optString("conversation_identity"),inbound.message,
                    co.sanaa.agent.actions.WhatsAppThreadEvidence.read(actions.foregroundRoot()))
            val success = (result is co.sanaa.agent.modules.ReplyResult.SendBurst && result.messages.isNotEmpty()) ||
                result is co.sanaa.agent.modules.ReplyResult.AlreadyAnswered ||
                result is co.sanaa.agent.modules.ReplyResult.NoReplyNeeded ||
                result is co.sanaa.agent.modules.ReplyResult.HandedOff
            val summary = when (result) {
                is co.sanaa.agent.modules.ReplyResult.SendBurst -> "Sent ${result.messages.size} verified WhatsApp reply message(s)"
                is co.sanaa.agent.modules.ReplyResult.AlreadyAnswered -> "Skipped duplicate WhatsApp reply: ${result.reason}"
                is co.sanaa.agent.modules.ReplyResult.NoReplyNeeded -> "No reply needed: ${result.reason}"
                is co.sanaa.agent.modules.ReplyResult.HandedOff -> if (result.managerHandoffSaved)
                    "Reply verified; owner response pending: ${result.reason}"
                    else "Reply verified; manager handoff needs owner action: ${result.reason}"
                is co.sanaa.agent.modules.ReplyResult.Escalate -> "Escalated WhatsApp conversation: ${result.reason}"
                is co.sanaa.agent.modules.ReplyResult.Failed -> result.error
            }
            val protectedInquiry=result is co.sanaa.agent.modules.ReplyResult.Escalate &&
                co.sanaa.agent.modules.ProtectedInquiryPolicy.isReason(result.reason)
            // Work DONE can mean a reply, a duplicate/no-op, or a manager
            // handoff. Keep the classification next to the work key so fleet
            // reporting never treats a completed task as a delivered reply.
            val resultType = when (result) {
                is co.sanaa.agent.modules.ReplyResult.SendBurst -> "reply_sent"
                is co.sanaa.agent.modules.ReplyResult.HandedOff -> if (result.managerHandoffSaved) "manager_handoff" else "reply_verified_owner_action_required"
                is co.sanaa.agent.modules.ReplyResult.AlreadyAnswered -> "already_answered"
                is co.sanaa.agent.modules.ReplyResult.NoReplyNeeded -> "no_reply_needed"
                is co.sanaa.agent.modules.ReplyResult.Escalate -> "escalated"
                is co.sanaa.agent.modules.ReplyResult.Failed -> "failed"
            }
            co.sanaa.agent.core.WhatsAppIntakeStore(context).use { intake ->
                intake.disposition(item.dedupeKey, when (result) {
                    is co.sanaa.agent.modules.ReplyResult.SendBurst,
                    is co.sanaa.agent.modules.ReplyResult.HandedOff -> "DELIVERY_VERIFIED"
                    is co.sanaa.agent.modules.ReplyResult.AlreadyAnswered -> "ANSWERED"
                    is co.sanaa.agent.modules.ReplyResult.NoReplyNeeded -> "NO_REPLY_NEEDED"
                    else -> "NEEDS_REVIEW"
                }, resultType)
            }
            runCatching { co.sanaa.agent.core.SalesPilotLedger(context).use { ledger ->
                ledger.record(item.dedupeKey,replyScope,"reply",resultType,
                    System.currentTimeMillis()-started,
                    item.payload.optLong("inbound_message_at").takeIf { it > 0 }?.let { System.currentTimeMillis()-it } ?: 0,
                    item.attempt, kind = "WA_REPLY_INBOUND", reasonCode = when (result) {
                        is co.sanaa.agent.modules.ReplyResult.SendBurst -> "REPLY_VERIFIED"
                        is co.sanaa.agent.modules.ReplyResult.HandedOff -> "MANAGER_HANDOFF"
                        is co.sanaa.agent.modules.ReplyResult.AlreadyAnswered -> "ALREADY_ANSWERED"
                        is co.sanaa.agent.modules.ReplyResult.NoReplyNeeded -> "NO_REPLY_NEEDED"
                        is co.sanaa.agent.modules.ReplyResult.Escalate -> if(protectedInquiry)result.reason else "OWNER_REVIEW_REQUIRED"
                        is co.sanaa.agent.modules.ReplyResult.Failed -> if (result.recoverable) "RETRYABLE_REPLY_FAILURE" else "REPLY_REQUIRES_REVIEW"
                    })
            } }
            val ownerResponsePending = result is co.sanaa.agent.modules.ReplyResult.HandedOff && result.ownerResponsePending
            if (ownerResponsePending) runtime.workBlockers.flag("reply-owner-response:"+co.sanaa.agent.core.ContentHashing.hash(item.dedupeKey),
                "WhatsApp owner response", "An outgoing acknowledgement was verified; the customer's request still needs the owner's answer.",
                ownerAction=true,action="Review the original inquiry in Work and WhatsApp. Do not resend the verified acknowledgement.")
            if(protectedInquiry)runtime.workBlockers.flag("protected-inquiry:"+co.sanaa.agent.core.ContentHashing.hash(item.dedupeKey),
                "Protected inquiry",(result as co.sanaa.agent.modules.ReplyResult.Escalate).reason,
                ownerAction=true,action="Review the original conversation yourself. No automatic answer or manager summary is authorized.")
            if((!success || ownerResponsePending) && !protectedInquiry) {
                co.sanaa.agent.core.ManagerDigest(context).retain("inbound-review:${item.dedupeKey}",replyScope,
                    runtime.config.managerWhatsApp,
                    "Customer inquiry needs review: ${inbound.sender.take(80)}. ${summary.take(500)}. Open the original WhatsApp chat to resolve it.")
            }
            runtime.evaluation.record("inbound_reply_result", item.dedupeKey,
                org.json.JSONObject().put("result_type", resultType)
                    .put("owner_response_pending", ownerResponsePending)
                    .put("manager_handoff_saved", (result as? co.sanaa.agent.modules.ReplyResult.HandedOff)?.managerHandoffSaved ?: org.json.JSONObject.NULL)
                    .put("observed_to_result_ms", item.payload.optLong("inbound_observed_at")
                        .takeIf { it > 0 }?.let { (System.currentTimeMillis() - it).coerceAtLeast(0) } ?: -1L)
                    .put("dispatch_verified", (result is co.sanaa.agent.modules.ReplyResult.SendBurst && result.messages.isNotEmpty()) ||
                        result is co.sanaa.agent.modules.ReplyResult.HandedOff)
                    .put("reply_parts", when (result) {
                    is co.sanaa.agent.modules.ReplyResult.SendBurst -> result.messages.size
                    is co.sanaa.agent.modules.ReplyResult.HandedOff -> result.messages.size
                    else -> 0
                }))
            if (result is co.sanaa.agent.modules.ReplyResult.Failed && result.modelFailure && result.retryAfterMs != null) {
                runtime.workQueue.retainInboundPreparationWait(item.dedupeKey, result.retryAfterMs)
            }
            return WorkResult(
                item,
                if (success) WorkStatus.DONE else if (result is co.sanaa.agent.modules.ReplyResult.Escalate) WorkStatus.ESCALATED else WorkStatus.FAILED,
                screenSecondsUsed = ((System.currentTimeMillis() - started) / 1000).toInt(),
                outcomeFacts = listOf(summary),
                noExternalAction = result is co.sanaa.agent.modules.ReplyResult.AlreadyAnswered || result is co.sanaa.agent.modules.ReplyResult.NoReplyNeeded,
                failure = if (success) null else FailureInfo(if ((result as? co.sanaa.agent.modules.ReplyResult.Failed)?.modelFailure == true) FailureClass.APP_STATE else FailureClass.UI_MISMATCH, summary, (result as? co.sanaa.agent.modules.ReplyResult.Failed)?.recoverable ?: false,
                    (result as? co.sanaa.agent.modules.ReplyResult.Failed)?.retryAfterMs),
            )
        }

        val target = item.payload.optString("target", "")
        val message = item.payload.optString("message", "")
        if (target.isBlank() || message.isBlank()) {
            return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Missing target or message"))
        }
        val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
        val managerReport=item.payload.optBoolean("manager_report")
        val reportScope = item.payload.optString("shop_scope")
        if (managerReport && (reportScope.isBlank() ||
            co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope != reportScope))
            return WorkResult(item, WorkStatus.SKIPPED, failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Manager report belongs to a different shop",false))
        if(managerReport && (item.payload.optLong("report_created_at")==0L ||
                System.currentTimeMillis()-item.payload.optLong("report_created_at") !in 0..86_400_000L))
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Older manager update retained for review; no stale send",false))
        if(managerReport && runtime.config.managerReportCadence=="off")
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Manager WhatsApp reports are paused",false))
        if(managerReport && target != runtime.config.managerWhatsApp)
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Manager destination changed",false))
        val handoffRef=if(managerReport)item.payload.optString("consultation_ref") else ""
        fun originalHandoffBound():Boolean = handoffRef.isBlank() || runCatching {
            item.payload.get("handoff_version")==1 && runtime.managerConsultations.handoffCanUseOriginal(handoffRef,reportScope,target,item.dedupeKey,message,
                runtime.memory.findSideEffectTransaction(item.dedupeKey),System.currentTimeMillis())
        }.getOrDefault(false)
        if(!originalHandoffBound())return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Handoff binding changed or its prior delivery evidence is unavailable; no replay",false))
        if(!managerReport && (!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppInboundEnabled))
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"WhatsApp replies are disabled",false))
        if(!actions.openWhatsAppTarget(target))
            return WorkResult(item,WorkStatus.FAILED,failure=FailureInfo(FailureClass.UI_MISMATCH,"Exact queued reply destination unavailable: ${actions.lastWhatsAppNavigationFailure}; no send attempted",true))

        val outcome = sideEffects.execute(
            capabilityId = if(managerReport) CapabilityIds.NOTIFY_OWNER_WHATSAPP else CapabilityIds.REPLY_WHATSAPP,
            workKey = item.dedupeKey,
            idempotencyKey = if(managerReport) item.dedupeKey else "wa-reply:${target}:${message.hashCode()}",
            target = target,
            content = message,
            inputs = mapOf("target" to target, "content" to message, "shop_scope" to item.payload.optString("shop_scope")) +
                if(managerReport) mapOf("manager_report" to true) else emptyMap(),
            preflight = {
                if(co.sanaa.agent.core.PublicationReportingControl(context).holds(item.payload)) "Publication reporting is paused"
                else if(!managerReport && (!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppInboundEnabled)) "WhatsApp replies disabled before dispatch"
                else if(managerReport && runtime.config.managerReportCadence=="off") "Manager WhatsApp reports are paused"
                else if(managerReport && target != runtime.config.managerWhatsApp) "Manager destination changed"
                else if(managerReport && co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope!=reportScope) "Manager report shop changed before dispatch"
                else if(!originalHandoffBound()) "Handoff binding changed before dispatch"
                else if(!actions.isExactWhatsAppConversation(target)) "Queued reply conversation changed before dispatch"
                else null
            },
            act = { actions.transacted { sendInCurrentChat(message, target) } },
            verify = { co.sanaa.agent.actions.TargetBoundVerifiers(actions).evaluateCurrentChat(target, message) }
        )

        if(managerReport) co.sanaa.agent.core.ManagerDigest(context).observeDelivery(item.payload,outcome)
        if(handoffRef.isNotBlank())runCatching {
            runtime.managerConsultations.observeHandoff(handoffRef,reportScope,target,item.dedupeKey,message,
                runtime.memory.findSideEffectTransaction(item.dedupeKey),System.currentTimeMillis())
        }.onFailure {
            runtime.reporter.report("Manager handoff needs review","The original delivery receipt is retained, but the consultation handoff record could not be confirmed. No automatic replay.",co.sanaa.agent.notifications.NotificationReporter.Priority.ACTION_NEEDED)
        }
        return when (outcome) {
            is SideEffectOutcome.Verified -> WorkResult(item, WorkStatus.DONE, screenSecondsUsed = 45)
            is SideEffectOutcome.DuplicateBlocked -> duplicateWhatsAppResult(item, outcome)
            is SideEffectOutcome.Rejected -> WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, outcome.reason))
            is SideEffectOutcome.Failed -> WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.TRANSIENT_NETWORK, outcome.reason))
            is SideEffectOutcome.Uncertain -> WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(FailureClass.UNKNOWN, outcome.reason,false))
        }
    }

    private suspend fun executeWhatsAppBroadcast(item: WorkItem): WorkResult {
        if (item.payload.optBoolean("group_status_video") || item.dedupeKey.startsWith("wa-group-status:")) {
            if (!item.payload.optBoolean("group_status_video") || !item.dedupeKey.startsWith("wa-group-status:"))
                return WorkResult(item, WorkStatus.SKIPPED, noExternalAction=true)
            recoverTerminalShop(item.payload.optString("shop_scope"))
            return GroupStatusDistribution(co.sanaa.agent.core.AgentRuntime.get(context)).publish(item,sideEffects,actions)
        }
        if (item.payload.optString("group_target").isNotBlank()) return executeWhatsAppGroup(item)
        if (item.payload.optBoolean("status_media", false)) return executeWhatsAppMediaStatus(item)
        if (item.payload.optBoolean("run_module", false)) {
            val result = co.sanaa.agent.core.AgentRuntime.get(context).morning.run()
            val legs = result.metadata["legs"] as? List<*>
            val tiktok = legs?.filterIsInstance<Map<*, *>>()?.firstOrNull {
                it["leg"].toString().startsWith("tiktok", ignoreCase=true)
            }?.get("state")?.toString()?.takeIf { it in setOf("VERIFIED","DUPLICATE_SUPPRESSED","FAILED","UNCERTAIN","SKIPPED") } ?: "UNOBSERVED"
            co.sanaa.agent.core.EvaluationJournal(context).record("morning_broadcast_scope", item.dedupeKey,
                org.json.JSONObject().put("whatsapp_groups", "SEPARATE_SCHEDULER")
                    .put("whatsapp_status", "SEPARATE_SCHEDULER").put("tiktok_state", tiktok)
                    .put("module_success", result.success))
            return WorkResult(
                item,
                if (result.success) WorkStatus.DONE else WorkStatus.FAILED,
                screenSecondsUsed = item.estimatedScreenSeconds,
                outcomeFacts = listOf(result.summary),
                failure = if (result.success) null else FailureInfo(FailureClass.UNKNOWN, result.error ?: result.summary),
            )
        }
        if (!co.sanaa.agent.core.AgentRuntime.get(context).config.whatsAppStatusEnabled) {
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(
                FailureClass.POLICY_BLOCKED, "WhatsApp Status is off; owner opt-in is required", false))
        }
        val message = item.payload.optString("message", "")
        if (message.isBlank()) {
            return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Missing message"))
        }

        val outcome = sideEffects.execute(
            capabilityId = CapabilityIds.POST_WHATSAPP_STATUS,
            workKey = item.dedupeKey,
            idempotencyKey = "wa-broadcast:${message.hashCode()}",
            target = "status",
            content = message,
            act = { actions.transacted { postWhatsAppTextStatus(message) } },
            verify = { co.sanaa.agent.actions.TargetBoundVerifiers(actions).verifyWhatsAppStatus(message) }
        )

        return when (outcome) {
            is SideEffectOutcome.Verified -> WorkResult(item, WorkStatus.DONE, screenSecondsUsed = 60)
            is SideEffectOutcome.DuplicateBlocked -> duplicateWhatsAppResult(item, outcome)
            is SideEffectOutcome.Rejected -> WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, outcome.reason))
            is SideEffectOutcome.Failed -> WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.TRANSIENT_NETWORK, outcome.reason))
            is SideEffectOutcome.Uncertain -> WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(FailureClass.UNKNOWN, outcome.reason,false))
        }
    }

    /** Owner-opted-in, shop-bound media Status; an uncertain publish halts future cadence. */
    private fun checkWhatsAppPhotos(key: String, candidate:co.sanaa.agent.api.SokoListing, primary:String, checks: CataloguePhotoChecks) {
        val availability=co.sanaa.agent.actions.CatalogueMediaAvailability(context)
        val urls=candidate.raw.optJSONArray("gallery_urls")?.let { gallery ->
            List(gallery.length()) { gallery.optString(it) }
        }.orEmpty()
        val slots = co.sanaa.agent.actions.TikTokPhotoSelection.requiredSlots(primary, urls)
        slots.firstOrNull {
            availability.remembered(co.sanaa.agent.actions.TikTokPhotoSelection.missingKey(it)) == false
        }?.let {
            actions.photoFailure(slots, it, "held_missing", 404, key)
            error("A catalogue photo recently returned HTTP 404")
        }
        for (url in slots) {
            checks.probe(url,false) {
                try { actions.normalizedPhotoBytes(url, timeoutSeconds = 5L) }
                catch (e: co.sanaa.agent.actions.CataloguePhotoHttpError) {
                    actions.photoFailure(slots, url, "candidate", e.code, key)
                    throw e
                }
            }
        }
    }

    /** Only new artwork comes here. Never replace a pinned offer or change a saved publication. */
    private suspend fun finalPhotoHold(item: WorkItem, primary: String, ad: co.sanaa.agent.modules.AmaraAdSpec,
        checks: CataloguePhotoChecks): WorkResult? {
        if (actions.catalogueAdPhotosReady(primary,ad,checks,item.dedupeKey)) return null
        return WorkResult(item, WorkStatus.SKIPPED, noExternalAction = true,
            failure = FailureInfo(FailureClass.PRECONDITION_GONE,
                "The selected design requires an unavailable catalogue photo. No publication attempted.", false),
            unstartedGroupPeriod = item.dedupeKey.startsWith("wa-group-period:"))
    }

    private suspend fun executeWhatsAppMediaStatus(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        fun allowed() = runtime.config.whatsAppStatusEnabled &&
            runtime.config.ownerAllowsWork()
        if (!allowed()) return WorkResult(item, WorkStatus.SKIPPED,
            failure = FailureInfo(FailureClass.POLICY_BLOCKED, "WhatsApp Status is off", false))
        if(item.payload.optBoolean("owner_fresh_status") && item.payload.optBoolean("owner_command")) {
            recoverTerminalShop()
            co.sanaa.agent.core.OwnerStatusCampaignRestart(context).start(runtime,item.dedupeKey,
                item.payload.optJSONArray("approved_status_holds"))
        }
        // Recheck cadence at execution: a queued interval must not create a burst after a delayed wake.
        if (!item.payload.optBoolean("owner_command") && runtime.memory.allSideEffectTransactions().any {
                it.capability == CapabilityIds.POST_WHATSAPP_MEDIA_STATUS && it.idempotencyKey != item.dedupeKey &&
                    it.createdAt > System.currentTimeMillis() - runtime.config.whatsAppStatusIntervalMinutes.toLong() * 60_000L &&
                    it.state == co.sanaa.agent.core.SideEffectState.VERIFIED
            }) return WorkResult(item, WorkStatus.SKIPPED,
                outcomeFacts = listOf("WhatsApp Status interval is not due"))
        if (hasUnresolvedWhatsAppStatus(runtime.memory, item.dedupeKey)) return WorkResult(item, WorkStatus.ESCALATED,
            failure = FailureInfo(FailureClass.POLICY_BLOCKED,
                "An earlier WhatsApp Status may have published; review it before another", false))

        val shop = try { recoverTerminalShop() }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { return WorkResult(item, WorkStatus.FAILED,
            failure = FailureInfo(FailureClass.APP_STATE, "Signed Terminal shop is unavailable; no Status attempted", false)) }
        if (ShopPlanning.conflicts(item.payload, shop.scope)) return WorkResult(item, WorkStatus.SKIPPED,
            noExternalAction = true, failure = FailureInfo(FailureClass.POLICY_BLOCKED,
                "The shop changed after scheduling this Status. No send attempted.", false))
        val audience = "wa-status:${shop.scope}"
        val excluded=co.sanaa.agent.core.OwnerStatusCampaignRestart(context).exclusions(shop.scope)
        val boost = item.payload.optString("promote_campaign_id").takeIf(String::isNotBlank)?.let(runtime.promoteCampaigns::campaign)
        boost?.uploadedOffer?.let { upload ->
            fun ready() = allowed() && promoteRunning(item,runtime) && uploadedReady(boost,"status")
            if (!ready() || boost.shopScope != shop.scope || co.sanaa.agent.core.ContentHashing.hash(upload.caption) in excluded.second)
                return WorkResult(item,WorkStatus.SKIPPED)
            val file = runtime.backend.boundPromoteMedia(shop.scope,upload,"whatsapp_status",item.dedupeKey,"whatsapp-bound-media",true)
            val uri = androidx.core.content.FileProvider.getUriForFile(context,"${context.packageName}.files",file)
            val outcome = sideEffects.execute(capabilityId=CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,workKey=item.dedupeKey,
                idempotencyKey=item.dedupeKey,target="status",content="${upload.caption}\nmedia-sha256:${upload.statusDigest}",
                inputs=mapOf("mediaUri" to uri.toString(),"mimeType" to upload.mime,"caption" to upload.caption,"shop_scope" to shop.scope),
                initiator=co.sanaa.agent.core.Initiator.RECURRING_SCHEDULE,
                preflight={ if (ready() && runtime.currentShopScope()==shop.scope) null else "Status settings changed" },
                act={ ready() && actions.transacted { postScheduledWhatsAppStatus(uri,upload.mime,upload.caption,::ready) } },
                verify={ runtime.targetVerifiers.verifyWhatsAppMediaStatus(upload.caption) })
            return if (verifiedEffect(outcome)) WorkResult(item,WorkStatus.DONE) else WorkResult(item,WorkStatus.ESCALATED,
                failure=FailureInfo(FailureClass.UNKNOWN,"Status needs delivery review",false))
        }
        var caption = item.payload.optString("message")
        var imageUrl = item.payload.optString("image_url")
        var ad = item.payload.optJSONObject("ad")?.let(co.sanaa.agent.modules.AmaraAdSpec::fromJson)
        if (caption.isNotBlank() && item.payload.optString("shop_scope") != shop.scope)
            return WorkResult(item, WorkStatus.ESCALATED,
                failure = FailureInfo(FailureClass.POLICY_BLOCKED, "Status draft belongs to a different shop", false))
        if (caption.isBlank()) {
            val offerings = try { runtime.soko.promotableOfferings() }
            catch (_: Exception) { return WorkResult(item, WorkStatus.FAILED,
                failure = FailureInfo(FailureClass.TRANSIENT_NETWORK, "No verified shop catalogue; no Status attempted", false)) }
            runtime.evaluation.record("offering_selection_pool",item.dedupeKey,co.sanaa.agent.modules.TikTokProductContent.eligibilitySummary(offerings))
            val photoChecks = CataloguePhotoChecks()
            val prepared = co.sanaa.agent.modules.AdOfferingPreparation.choose(offerings.filterNot {it.id in excluded.first},
                select = { candidates -> runtime.growthStore.selectForAudience(candidates, audience) },
                headline = { candidate -> co.sanaa.agent.modules.AdHeadlinePlanner.choose(candidate, runtime.groq, item.dedupeKey) },
                rejected = { candidate -> recordHeadlineRejection(runtime, item, audience, candidate) },
                mediaReady = { candidate ->
                    val photo = co.sanaa.agent.modules.GroupPromotionContent.from(candidate)
                    photo != null && co.sanaa.agent.modules.AdOfferingPreparation.photoReady {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            checkWhatsAppPhotos(item.dedupeKey,candidate,photo.imageUrl,photoChecks)
                        }
                    }
                },
                mediaRejected = { candidate -> runtime.growthStore.recordMediaRejection(item.dedupeKey, audience, candidate) },
            )
                ?: return WorkResult(item, WorkStatus.SKIPPED,
                    failure = FailureInfo(FailureClass.PRECONDITION_GONE, "No eligible shop photo with an accepted Status headline; no send attempted", false))
            val listing = prepared.listing
            val content = co.sanaa.agent.modules.GroupPromotionContent.from(listing, variant = item.dedupeKey.hashCode())
                ?: return WorkResult(item, WorkStatus.SKIPPED,
                    failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Selected listing has no grounded Status creative", false))
            caption = content.caption
            imageUrl = content.imageUrl
            ad = co.sanaa.agent.modules.AmaraCreativeDirector.forChannel(
                co.sanaa.agent.modules.AmaraAdSpec.from(listing, publicWhatsApp = runtime.config.publicAdWhatsApp, businessName = shop.name, headline = prepared.headline),
                listing, co.sanaa.agent.modules.AmaraCreativeDirector.Channel.STATUS, item.dedupeKey.hashCode())
            co.sanaa.agent.core.AdStudioSettings(context).prepareCurrent(shop.scope,"status",item.dedupeKey,listing,ad!!,caption,runtime.soko).let {
                ad=it.ad;caption=it.caption
            }
            finalPhotoHold(item,imageUrl,ad!!,photoChecks)?.let {
                runtime.growthStore.recordLayoutRejection(item.dedupeKey,audience,listing)
                return it
            }
            val bound = org.json.JSONObject(item.payload.toString()).put("message", caption)
                .put("image_url", imageUrl).put("ad", ad!!.toJson())
                .put("listing_id", listing.id).put("shop_scope", shop.scope)
            if (!runtime.workQueue.bindGroupPayload(item.dedupeKey, bound)) return WorkResult(item, WorkStatus.ESCALATED,
                failure = FailureInfo(FailureClass.APP_STATE, "Status creative was not saved before dispatch", false))
            runtime.growthStore.bind(item.dedupeKey, audience, listing)
        }
        if(item.payload.optString("listing_id") in excluded.first || co.sanaa.agent.core.ContentHashing.hash(caption) in excluded.second)
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Old uncertain Status creative is excluded from the fresh campaign",false))
        if (imageUrl.isBlank() || ad == null || caption.isBlank()) return WorkResult(item, WorkStatus.ESCALATED,
            failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Bound Status creative is incomplete", false))
        IncomingReplyCheckpoint.yield(item,runtime.workQueue,{runtime.memory.findSideEffectTransaction(it)!=null})?.let {return it}
        val statusAd = ad
        val media = try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val job = coroutineContext[kotlinx.coroutines.Job]
                val monitor = IncomingReplyCheckpoint.monitor(item,runtime.workQueue) {
                    runtime.memory.findSideEffectTransaction(it)!=null
                }
                StatusPreparation.prepare(canRetry = {
                    allowed() && runtime.currentShopScope() == shop.scope &&
                        runtime.memory.findSideEffectTransaction(item.dedupeKey) == null
                }) {
                    actions.prepareBoundWhatsAppStatusMedia(imageUrl, item.dedupeKey, statusAd) {
                        if (job?.isActive == false) throw kotlinx.coroutines.CancellationException("Status preparation cancelled")
                        monitor()
                    }
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (failure: Exception) {
            val problem = StatusPreparation.problem(failure)
            runtime.evaluation.record("whatsapp_status_preparation_failed", item.dedupeKey,
                org.json.JSONObject().put("problem",problem.name).put("photo",statusAd.format == "photo")
                    .put("dispatch_started",false))
            return WorkResult(item, WorkStatus.FAILED,
                failure = FailureInfo(if (problem == StatusPreparation.Problem.NETWORK)
                    FailureClass.TRANSIENT_NETWORK else FailureClass.PRECONDITION_GONE,
                    problem.description + "; no send attempted", false))
        }
        IncomingReplyCheckpoint.yield(item,runtime.workQueue,{runtime.memory.findSideEffectTransaction(it)!=null})?.let {return it}
        var additionalAudience=false
        val outcome = sideEffects.execute(
            capabilityId = CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,
            workKey = item.dedupeKey,
            idempotencyKey = item.dedupeKey,
            target = "status",
            content = "$caption\n${if (ad.format == "photo") "photo" else "video"}-sha256:${media.second}",
            inputs = mapOf("mediaUri" to media.first.toString(), "mimeType" to (if (ad.format == "photo") "image/jpeg" else "video/mp4"),
                "caption" to caption, "shop_scope" to shop.scope),
            initiator = co.sanaa.agent.core.Initiator.RECURRING_SCHEDULE,
            preflight = { co.sanaa.agent.core.AdStudioSettings(context).publicationReason(runtime.workQueue.boundPayload(item.dedupeKey) ?: item.payload,runtime.soko) ?: if (allowed() && runCatching {
                    co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope == shop.scope
                }.getOrDefault(false)) null else "Status permission or Terminal shop changed" },
            act = { actions.transacted {
                postScheduledWhatsAppStatus(media.first, if (ad.format == "photo") "image/jpeg" else "video/mp4", caption) {
                    allowed() && runCatching { co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope==shop.scope }.getOrDefault(false)
                }.also { accepted -> additionalAudience=!accepted && actions.extraStatusAudience }
            } },
            verify = { co.sanaa.agent.actions.TargetBoundVerifiers(actions).verifyWhatsAppMediaStatus(caption) },
        )
        runtime.growthStore.outcome(item.dedupeKey, when (outcome) {
            is SideEffectOutcome.Verified -> "VERIFIED"
            is SideEffectOutcome.Uncertain -> "UNCERTAIN"
            is SideEffectOutcome.DuplicateBlocked -> "UNCERTAIN"
            else -> "FAILED"
        })
        return when (outcome) {
            is SideEffectOutcome.Verified -> WorkResult(item, WorkStatus.DONE,
                outcomeFacts = listOf("Verified one shop-bound ${ad.format} Status"), screenSecondsUsed = 75)
            is SideEffectOutcome.Uncertain -> WorkResult(item, WorkStatus.ESCALATED,
                failure = FailureInfo(FailureClass.UNKNOWN, "Status may have published; review before the next", false))
            is SideEffectOutcome.DuplicateBlocked -> duplicateWhatsAppResult(item, outcome)
            is SideEffectOutcome.Rejected -> WorkResult(item, WorkStatus.SKIPPED,
                failure = FailureInfo(FailureClass.POLICY_BLOCKED, outcome.reason, false))
            is SideEffectOutcome.Failed -> if(additionalAudience)
                WorkResult(item,WorkStatus.ESCALATED,noExternalAction=true,
                    failure=FailureInfo(FailureClass.POLICY_BLOCKED,
                        "WhatsApp My Status could not confirm a single destination. Review the selected audience and automatic Story sharing in WhatsApp. No send attempted.",false))
                else WorkResult(item, WorkStatus.FAILED,
                failure = FailureInfo(FailureClass.UI_MISMATCH, outcome.reason, false))
        }
    }

    private suspend fun executeWhatsAppGroup(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val target = item.payload.getString("group_target")
        val groupId = item.payload.optString("group_id")
        val groupEntry = runtime.contacts.byId(groupId)
            ?.takeIf { it.isGroup && it.displayName == target &&
                !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(target) }
            ?: return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(
                FailureClass.POLICY_BLOCKED, "Group destination identity changed or is missing; no send attempted", false))
        fun allowed() = promoteRunning(item,runtime) && runtime.config.ownerAllowsWork() && runtime.config.whatsAppGroupsEnabled &&
            runtime.contacts.listAll().filter { it.isGroup }.let { groups ->
                co.sanaa.agent.core.work.sources.GroupDestinationBinding.matches(groupId, target,
                    groups.map { co.sanaa.agent.core.work.sources.GroupDestination(it.id, it.displayName) }) &&
                    groups.singleOrNull { it.id == groupId }?.let { runtime.groupSettings.allows(it, "promote") } == true
            } &&
            (co.sanaa.agent.core.ContactDirectoryProvider.instance?.authorizeOutgoingSend(
                presentedName = target, presentedNumber = null, visibleThreadLabel = target, isGroup = true,
            ) is co.sanaa.agent.core.DispatchDecision.Allowed) &&
            co.sanaa.agent.core.AdStudioSettings(context).staleReason(runtime.workQueue.boundPayload(item.dedupeKey) ?: item.payload)==null
        if (!allowed()) return WorkResult(item, WorkStatus.SKIPPED,
            failure = FailureInfo(FailureClass.POLICY_BLOCKED, "Group send permission is unavailable", false))
        if (item.payload.optBoolean("owner_reset_campaign") && item.payload.optBoolean("owner_group_batch") &&
            item.payload.optBoolean("owner_command")) {
            // Run once per durable request. Retrying this work cannot retire a new uncertain send.
            try {
                recoverTerminalShop()
                co.sanaa.agent.core.OwnerGroupCampaignRestart(context).start(runtime, groupId, item.dedupeKey)
            }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) { return WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(
                FailureClass.PRECONDITION_GONE, "Fresh group campaign could not start: ${co.sanaa.agent.core.Redactor.safeDiagnostic(error)}; no send attempted", false)) }
        }
        regularGroupBoostWait(item,runtime)?.let { return it }
        if(!item.payload.optBoolean("owner_command") && runtime.groupSettings.due(groupEntry)>System.currentTimeMillis()) return WorkResult(item,WorkStatus.SKIPPED,
            failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Group schedule is paused or not due",false))
        // A pre-send failure can leave a delayed retry after a read check has
        // already opened a fresh opportunity. Only the current period owns it.
        if (item.dedupeKey.startsWith("wa-group-period:") &&
            !co.sanaa.agent.core.work.sources.GroupDestinationBinding.currentPeriod(
                item.dedupeKey, groupId, target, runtime.groupSettings.due(groupEntry)))
            return WorkResult(item, WorkStatus.SKIPPED, outcomeFacts = listOf("Earlier group period retired without dispatch"))
        val scheduleReassessment=item.payload.optBoolean("schedule_reassessment")
        val scheduleOriginalDue=if(scheduleReassessment) item.payload.optLong("schedule_original_due",-1L) else null
        val scheduleOriginalKey = item.payload.optString("schedule_original_key")
        val scheduleDisposition = if (scheduleReassessment)
            runtime.workQueue.groupScheduleDisposition(scheduleOriginalKey, groupId, target) else null
        if(scheduleReassessment && (runtime.groupSettings.row(groupEntry)["paused"]==true ||
            scheduleOriginalDue!=runtime.groupSettings.due(groupEntry) ||
            scheduleDisposition == null))
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,
                "Group schedule changed during reassessment; original occurrence retained",false))
        // A manual resume or a stale queued item cannot bypass a possibly dispatched effect.
        // Legacy receipts lack a stable destination binding: conservatively hold matching names.
        // Do not resolve them from a matching old caption; that does not identify this attempt.
        val campaign = co.sanaa.agent.core.OwnerGroupCampaignRestart(context).latest(groupId)
        val expectedScope = co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(context)
        val reviewShop = try { recoverTerminalShop(expectedScope) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        if (reviewShop != null && ShopPlanning.conflicts(item.payload, reviewShop.scope))
            return WorkResult(item, WorkStatus.SKIPPED, noExternalAction = true,
                failure = FailureInfo(FailureClass.POLICY_BLOCKED, "The group job belongs to another shop.", false))
        val campaignScope = reviewShop?.scope.orEmpty()
        val previousEffects = runtime.memory.groupRecoveryCandidates(groupEntry.aliases + target)
        val campaignWorkAt = if (campaign != null && campaign.requestKey == item.dedupeKey) maxOf(item.createdAt, campaign.at) else item.createdAt
        if (campaign != null && campaignWorkAt < campaign.at && !item.payload.optBoolean("read_only"))
            return WorkResult(item, WorkStatus.SKIPPED, outcomeFacts = listOf("Old campaign retired by owner; original delivery remains unknown"))
        fun reconciled(effect: co.sanaa.agent.core.SideEffectTransaction): Boolean {
            val payload=runtime.workQueue.readableDatabase.rawQuery("SELECT payload FROM work_items WHERE dedupe_key=?",arrayOf(effect.idempotencyKey))
                .use{if(it.moveToFirst()) org.json.JSONObject(it.getString(0)) else null} ?: return false
            if(campaignScope.isBlank() || payload.optString("group_id")!=groupId || payload.optString("shop_scope")!=campaignScope) return false
            return runtime.groupReconciliation.provesDelivered(effect,groupId,campaignScope,payload.optString("message"))
        }
        val recoveryRow = runtime.groupSettings.row(groupEntry)
        if (item.payload.optBoolean("read_only") && item.payload.optBoolean("recovery_check") &&
            item.dedupeKey.startsWith("wa-group-recovery:") && recoveryRow["paused"] == true) {
            previousEffects.singleOrNull { it.idempotencyKey == recoveryRow["lastWorkKey"] }?.let { prior ->
                try {
                    RecentGroupReceiptRecovery(context).inspect(runtime, actions, groupEntry, campaignScope, prior, ::allowed)
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (error: Exception) {
                    runtime.evaluation.record("whatsapp_group_late_receipt_held", item.dedupeKey, org.json.JSONObject()
                        .put("error_class", error.javaClass.simpleName).put("dispatch_started", false))
                }
            }
        }
        // A later proof for a new receipt must not invalidate an older archive signature.
        // Keep the entire receipt list for same-creative suppression below.
        val outstanding = previousEffects.filterNot(::reconciled)
        val historical = outstanding.isNotEmpty() && !item.payload.optBoolean("owner_command") &&
            item.payload.optString("promote_campaign_id").isBlank() &&
            ArchivedGroupSchedule(context).historical(groupId, target, campaignScope, outstanding,
                item.dedupeKey, item.createdAt)
        val unresolvedDispatch = !historical && outstanding.any {
            !co.sanaa.agent.core.OwnerGroupCampaignRestart.permits(campaign, groupId, campaignScope, campaignWorkAt, it)
        }
        if (recoveryRow["paused"] == true || unresolvedDispatch || item.payload.optBoolean("schedule_reassessment")) {
            if (unresolvedDispatch) runtime.groupSettings.retainUnresolvedHold(groupEntry)
            val lastWorkKey = recoveryRow["lastWorkKey"].toString()
            val lastDispatchState = recoveryRow["lastDispatchState"].toString()
            runtime.groupSettings.recoveryChecked(groupEntry, resolved = false)
            val preDispatch = co.sanaa.agent.modules.GroupRecoveryPolicy.canRetry(
                lastWorkKey, lastDispatchState, unresolvedDispatch)
            val priorReceipt = runtime.memory.findSideEffectTransaction(lastWorkKey)
            val reconciledDelivery = priorReceipt?.let(::reconciled)==true
            val verifiedReceiptMatches = priorReceipt?.let {
                it.state == co.sanaa.agent.core.SideEffectState.VERIFIED &&
                    it.capability == CapabilityIds.BROADCAST_GROUP_WHATSAPP && it.target in (groupEntry.aliases + target)
            } == true
            val noRecordedAttempt = lastWorkKey.isBlank() && (recoveryRow["lastAttempt"] as? Long ?: 0L) == 0L
            val unclaimedCancellation = scheduleDisposition == WorkQueue.SettledGroupSchedule.UNCLAIMED_CANCELLATION &&
                !unresolvedDispatch && (noRecordedAttempt || preDispatch || verifiedReceiptMatches || reconciledDelivery) &&
                runtime.memory.findSideEffectTransaction(scheduleOriginalKey) == null
            val archivedOccurrence = historical && !scheduleReassessment && recoveryRow["priorDeliveryHold"] == true &&
                lastDispatchState == "UNCERTAIN" && outstanding.any { it.idempotencyKey == lastWorkKey } &&
                item.payload.optBoolean("read_only") && item.payload.optBoolean("recovery_check") &&
                DistributionHistory.enabled(context,campaignScope)
            val canResumeFuture = archivedOccurrence || unclaimedCancellation ||
                ((!scheduleReassessment || verifiedReceiptMatches || reconciledDelivery) && (co.sanaa.agent.modules.GroupRecoveryPolicy.canResumeFuture(
                lastWorkKey, lastDispatchState, unresolvedDispatch, verifiedReceiptMatches) ||
                (lastWorkKey.isNotBlank() && !unresolvedDispatch && reconciledDelivery)))
            // Inspect first; a verified occurrence resumes a NEW future schedule,
            // never its original work key or creative.
            val catalogueReady = if (canResumeFuture) try {
                reviewShop != null && runtime.soko.promotableOfferings().isNotEmpty() &&
                    runtime.currentShopScope() == campaignScope
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            } else false
            val groupOpened = canResumeFuture && catalogueReady && actions.openWhatsAppGroup(groupId, target)
            val groupRead = if (groupOpened) actions.verifyGroupReadable(groupId, target) else null
            val targetVerified = groupRead is co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Readable
            if (targetVerified && allowed()) {
                if (unclaimedCancellation && scheduleOriginalDue != null) {
                    val freshEntry = runtime.contacts.byId(groupId)
                    if (freshEntry == null ||
                        runtime.memory.findSideEffectTransaction(scheduleOriginalKey) != null ||
                        !runtime.groupSettings.advancePastCancelledSchedule(freshEntry, scheduleOriginalDue))
                        return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED,
                            "Group settings or dispatch evidence changed during recovery; no send attempted", false))
                    runtime.groupSettings.recordCheck(freshEntry, true,
                        "Exact group and catalogue verified. The cancelled slot stays closed and the next regular slot is scheduled.")
                    return WorkResult(item, WorkStatus.SKIPPED, outcomeFacts = listOf("Future group schedule advanced past the cancelled slot"))
                } else if (archivedOccurrence) {
                    if (runtime.currentShopScope()!=campaignScope ||
                        runtime.memory.groupRecoveryCandidates(groupEntry.aliases + target).toSet()!=previousEffects.toSet() ||
                        !runtime.groupSettings.resumeAfterArchive(groupEntry,lastWorkKey))
                        return WorkResult(item, WorkStatus.SKIPPED, outcomeFacts=listOf("Group changed during observation"))
                    runtime.groupSettings.recordCheck(groupEntry,true,"Group and catalogue checked. Old delivery stays unknown. Only a new scheduled ad is eligible.")
                    return WorkResult(item,WorkStatus.SKIPPED,noExternalAction=true,
                        outcomeFacts=listOf("Group rechecked for future distinct work"))
                } else if (preDispatch) {
                    runtime.groupSettings.update(runtime.contacts, groupEntry.id, "resume", true, afterInspection = true)
                } else {
                    val freshEntry = runtime.contacts.byId(groupId)
                    if (freshEntry == null || !runtime.groupSettings.resumeVerifiedSchedule(freshEntry, lastWorkKey, reconciledDelivery, scheduleOriginalDue))
                        return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED,
                            "Group settings changed during recovery; no send attempted", false))
                }
                runtime.groupSettings.recordCheck(groupEntry, true, if (preDispatch)
                    "Fresh catalogue and conversation checked; prior attempt proved no send. Future promotion resumed."
                    else "Fresh catalogue and exact group checked; original verified receipt retained. Future cadence resumed.")
                val ownerBatch = item.payload.optBoolean("owner_group_batch") && item.payload.optBoolean("owner_command") &&
                    runtime.memory.findSideEffectTransaction(item.dedupeKey) == null
                if (!ownerBatch) return WorkResult(item, WorkStatus.SKIPPED,
                    outcomeFacts = listOf("Exact group found; resumed future scheduled promotion"))
            } else {
                val checkDetail = when {
                    reviewShop == null -> "Terminal could not verify the shop. Check sign-in and shop selection."
                    unresolvedDispatch -> co.sanaa.agent.modules.GroupPromotionReadiness.PRIOR_DISPATCH_REVIEW
                    !canResumeFuture -> "Prior dispatch state is not proven pre-send or a matching verified delivery; review its effect receipt before retry"
                    !catalogueReady -> "Fresh signed shop and promotable catalogue could not both be verified"
                    groupRead is co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.ReadOnly -> "Group posting restricted: only admins can post; ask a group admin for access"
                    else -> "Exact group conversation could not be verified: ${actions.lastWhatsAppNavigationFailure.take(180)}"
                }
                if (co.sanaa.agent.actions.WhatsAppSessionGuard.held(context))
                    return WorkResult(item, WorkStatus.SKIPPED, noExternalAction = true,
                        failure = FailureInfo(FailureClass.POLICY_BLOCKED, co.sanaa.agent.actions.WhatsAppSessionGuard.REASON, false))
                val review = runtime.groupSettings.failedRecovery(groupEntry, checkDetail)
                val next = if (review) "four failed rounds, review this group" else "next check per backoff schedule"
                return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(
                    FailureClass.POLICY_BLOCKED,
                    "$checkDetail; no send attempted; $next",
                    false,
                ))
            }
        }
        if (item.payload.optBoolean("read_only") || item.payload.optBoolean("recovery_check")) {
            return WorkResult(item, WorkStatus.SKIPPED,
                outcomeFacts = listOf("Recovery check retired; it cannot become a promotion"))
        }
        val shop = reviewShop ?: return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(
            FailureClass.APP_STATE, "Terminal shop verification unavailable after bounded recovery; no group send attempted", false))
        if (!actions.openWhatsAppGroup(groupId, target)) {
            if (co.sanaa.agent.actions.WhatsAppSessionGuard.held(context))
                return WorkResult(item, WorkStatus.SKIPPED, noExternalAction = true,
                    unstartedGroupPeriod = item.dedupeKey.startsWith("wa-group-period:"),
                    failure = FailureInfo(FailureClass.POLICY_BLOCKED, co.sanaa.agent.actions.WhatsAppSessionGuard.REASON, false))
            return WorkResult(item, WorkStatus.FAILED,
                failure = FailureInfo(FailureClass.UI_MISMATCH, "Exact group conversation unavailable before send: ${actions.lastWhatsAppNavigationFailure}; no send attempted", true))
        }
        val readable = actions.verifyGroupReadable(groupId, target)
        if (readable !is co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Readable)
            return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.POLICY_BLOCKED,
                if (readable is co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.ReadOnly)
                    "Group posting restricted: only admins can post; no send attempted"
                else "Group identity could not be verified before send; no send attempted", false))
        val rotationAudience = co.sanaa.agent.core.growth.GrowthStore.groupAudience(shop.scope, groupId)
        val promoteCampaignId = item.payload.optString("promote_campaign_id")
        val promoteSlotIndex = item.payload.optInt("promote_slot_index", -1)
        val promoteCampaign = if (promoteCampaignId.isBlank()) null else runtime.promoteCampaigns.campaign(promoteCampaignId)
            ?: return WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(
                FailureClass.POLICY_BLOCKED, "Promote campaign no longer exists; no group ad attempted", false))
        val promoteSlot = if (promoteCampaign == null) null else
            co.sanaa.agent.core.promote.PromoteSchedule.slots(promoteCampaign).getOrNull(promoteSlotIndex)
                ?.takeIf { it.target.destination == co.sanaa.agent.core.promote.PromoteDestination.WHATSAPP_GROUPS &&
                    it.target.targetId == groupId && it.target.deviceId == runtime.backend.pairingDeviceId() &&
                    co.sanaa.agent.core.promote.PromoteSchedule.workKey(it) == item.dedupeKey }
                ?: return WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(
                    FailureClass.POLICY_BLOCKED, "Promote slot target or device changed; no group ad attempted", false))
        if (promoteCampaign != null && promoteCampaign.status != co.sanaa.agent.core.promote.PromoteStatus.ACTIVE)
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(
                FailureClass.POLICY_BLOCKED, "Promote campaign is paused or inactive; no group ad attempted", false))
        if (item.payload.optString("message").isNotBlank() && item.payload.optString("shop_scope") != shop.scope) {
            if (runtime.memory.allSideEffectTransactions().any { it.idempotencyKey == item.dedupeKey })
                return WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(FailureClass.POLICY_BLOCKED,
                    "Saved group draft has an existing dispatch record and a different shop; review required", false))
            // A prepared file may already be immutably bound to this key even though dispatch never started.
            // Start a new scheduled occurrence, so neither caption nor media from another shop can be reused.
            runtime.groupSettings.update(runtime.contacts,groupEntry.id,"resume",true)
            return WorkResult(item,WorkStatus.SKIPPED,outcomeFacts=listOf("Unscoped pre-dispatch draft retired; fresh shop-bound promotion scheduled"))
        }
        var message = item.payload.optString("message")
        var imageUrl = item.payload.optString("image_url")
        var groupAd = item.payload.optJSONObject("ad")?.let(co.sanaa.agent.modules.AmaraAdSpec::fromJson)
        val upload = promoteCampaign?.uploadedOffer
        if (upload != null) {
            if (shop.scope != promoteCampaign.shopScope || !runtime.groupSettings.acceptsUploadedOffer(groupEntry, upload.caption))
                return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, "Shop or group topics changed", false))
            message = upload.caption
        }
        if (message.isBlank()) {
            val offerings = try { runtime.soko.promotableOfferings().filter {
                runtime.groupSettings.acceptsOffer(groupEntry, it) &&
                    (campaign == null || (!historical && campaign.scope != shop.scope) || it.id !in campaign.excludedListings)
            } }
                catch (error: java.io.IOException) {
                    return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(
                        FailureClass.TRANSIENT_NETWORK, "Pre-send catalogue network failure; no send attempted", true))
                }
            runtime.evaluation.record("offering_selection_pool",item.dedupeKey,co.sanaa.agent.modules.TikTokProductContent.eligibilitySummary(offerings))
            val photoChecks = CataloguePhotoChecks()
            val prepared = co.sanaa.agent.modules.AdOfferingPreparation.choose(offerings,
                pinnedId = item.payload.optString("promote_primary_listing_id"),
                select = { candidates -> runtime.growthStore.selectForAudience(candidates,
                    rotationAudience,
                    inquiryCounts = runtime.revenueStore.inquiries(System.currentTimeMillis() - 30L * 86_400_000, System.currentTimeMillis())
                        .groupingBy { it.productRef }.eachCount(),
                    trendingListingIds = runtime.marketAnalyzer.groundedTrendListingIds(candidates)) },
                headline = { candidate -> co.sanaa.agent.modules.AdHeadlinePlanner.choose(candidate, runtime.groq, item.dedupeKey) },
                rejected = { candidate -> recordHeadlineRejection(runtime, item, rotationAudience, candidate) },
                mediaReady = { candidate ->
                    val photo = co.sanaa.agent.modules.GroupPromotionContent.from(candidate)
                    photo != null && co.sanaa.agent.modules.AdOfferingPreparation.photoReady {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            checkWhatsAppPhotos(item.dedupeKey,candidate,photo.imageUrl,photoChecks)
                        }
                    }
                },
                mediaRejected = { candidate ->
                    runtime.growthStore.recordMediaRejection(item.dedupeKey, rotationAudience, candidate)
                    runtime.evaluation.record("group_photo_candidate_rejected", item.dedupeKey,
                    org.json.JSONObject().put("listing_id", candidate.id).put("dispatch_started", false)) },
            ) ?: return WorkResult(item, WorkStatus.ESCALATED,
                failure = FailureInfo(FailureClass.PRECONDITION_GONE, "No verified offering with usable photo and acceptable headline matches this group's topics; no send attempted", false))
            val listing = prepared.listing
            val support = promoteSlot?.supportingListingId?.let { id -> offerings.singleOrNull { it.id == id } }
            val promoteCreative = if (promoteSlot == null) null else
                co.sanaa.agent.core.promote.PromoteCreativeBuilder.build(promoteCampaign!!, promoteSlot, listing, support,
                    shop.name, runtime.config.publicAdWhatsApp, headline = prepared.headline)
                    ?: return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(
                        FailureClass.PRECONDITION_GONE, "Promote creative is incomplete or exceeds the destination limit; no send attempted", false))
            val content = if (promoteCreative == null)
                co.sanaa.agent.modules.GroupPromotionContent.from(listing, variant = item.dedupeKey.hashCode())!! else null
            message = promoteCreative?.caption ?: content!!.caption
            runtime.evaluation.record("group_caption_prepared", item.dedupeKey, org.json.JSONObject()
                .put("characters", message.length).put("style", "brief")
                .put("target_hash", co.sanaa.agent.core.ContentHashing.hash(target)))
            groupAd = promoteCreative?.ad ?: co.sanaa.agent.modules.SquareAdRotation(context).choose(
                co.sanaa.agent.modules.AmaraAdSpec.from(listing,runtime.config.publicAdWhatsApp,shop.name,headline=prepared.headline),
                shop.scope,item.dedupeKey)
            co.sanaa.agent.core.AdStudioSettings(context).prepareCurrent(shop.scope,"groups",item.dedupeKey,listing,groupAd!!,message,runtime.soko,campaign=promoteCreative!=null).let {
                groupAd=it.ad
                if (promoteCreative == null) message=it.caption
                else if(it.ad.studio?.has(co.sanaa.agent.modules.SeasonalDeal.KEY)==true)
                    return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,
                        "Check the campaign caption against the current seasonal price before posting",false))
            }
            runtime.evaluation.record("square_ad_selected",item.dedupeKey,org.json.JSONObject()
                .put("design",groupAd!!.template).put("theme",if(groupAd!!.background==1) "dark" else "light")
                .put("shop_scope_hash",co.sanaa.agent.core.ContentHashing.hash(shop.scope)).put("dispatch_started",false))
            imageUrl = promoteCreative?.imageUrl ?: content!!.imageUrl
            finalPhotoHold(item,imageUrl,groupAd!!.copy(format="photo"),photoChecks)?.let {
                if (promoteSlot == null) runtime.growthStore.recordLayoutRejection(item.dedupeKey,rotationAudience,listing)
                return it
            }
            runtime.growthStore.bind(item.dedupeKey, rotationAudience, listing)
            val bound = org.json.JSONObject(item.payload.toString()).put("message", message).put("listing_id", listing.id)
                .put("image_url", imageUrl).put("ad",groupAd!!.toJson()).put("shop_scope",shop.scope)
            if (!runtime.workQueue.bindGroupPayload(item.dedupeKey, bound)) return WorkResult(item, WorkStatus.FAILED,
                failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Could not bind group content", false))
        }
        if (promoteSlot != null) {
            val previousClaim = runtime.promoteCampaigns.slots(promoteCampaignId).singleOrNull { it.index == promoteSlotIndex }
            if (previousClaim == null && !runtime.promoteCampaigns.claim(promoteSlot)) return WorkResult(item, WorkStatus.SKIPPED,
                failure = FailureInfo(FailureClass.POLICY_BLOCKED, "Promote slot was already claimed or missed; no group ad attempted", false))
            if (previousClaim != null && previousClaim.outcome != co.sanaa.agent.core.promote.SlotOutcome.CLAIMED)
                return WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(FailureClass.POLICY_BLOCKED,
                    "Promote slot has a settled delivery result; it will not be replayed", false))
        }
        // Recheck already-bound queued ads when the owner narrows a group's topics.
        if ((runtime.groupSettings.row(groupEntry)["offerKeywords"] as String).isNotBlank()) {
            val selectedId = item.payload.optString("listing_id")
            if (item.payload.optString("message").isNotBlank()) {
                val selected = runtime.soko.promotableOfferings().singleOrNull { it.id == selectedId }
                if (selected == null || !runtime.groupSettings.acceptsOffer(groupEntry, selected))
                    return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(
                        FailureClass.POLICY_BLOCKED, "Queued promotion no longer matches this group's offer topics", false))
            }
        }
        IncomingReplyCheckpoint.yield(item,runtime.workQueue,{runtime.memory.findSideEffectTransaction(it)!=null})?.let {return it}
        val media = if (upload != null) {
            val file = runtime.backend.boundPromoteMedia(shop.scope,upload,"whatsapp_groups",item.dedupeKey,"whatsapp-bound-media",true)
            androidx.core.content.FileProvider.getUriForFile(context,"${context.packageName}.files",file) to upload.originalDigest
        } else if (imageUrl.isNotBlank()) actions.prepareBoundWhatsAppPhoto(imageUrl, item.dedupeKey, groupAd,
            IncomingReplyCheckpoint.monitor(item,runtime.workQueue) {runtime.memory.findSideEffectTransaction(it)!=null}) else null
        IncomingReplyCheckpoint.yield(item,runtime.workQueue,{runtime.memory.findSideEffectTransaction(it)!=null})?.let {return it}
        if(media==null) return WorkResult(item,WorkStatus.FAILED,
            failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Group photo could not be prepared; no text-only ad was sent",false))
        if ((historical || outstanding.size != previousEffects.size || campaign != null && campaign.scope == shop.scope) &&
            (co.sanaa.agent.core.ContentHashing.hash(message) in campaign?.excludedCaptions.orEmpty() ||
                previousEffects.any { it.contentHash == co.sanaa.agent.core.ContentHashing.hash("$message\nphoto-sha256:${media.second}") }))
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED,
                "Retired campaign creative cannot be replayed; choose a different ad", false))
        var photoBlocker: String? = null
        val outcome = sideEffects.execute(
            capabilityId = CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            workKey = item.dedupeKey,
            idempotencyKey = item.dedupeKey, target = target, content = "$message\nphoto-sha256:${media.second}",
            inputs = mapOf("target" to target, "content" to message, "shop_scope" to shop.scope),
            initiator = co.sanaa.agent.core.Initiator.INTERNAL_RUNTIME,
            preflight = { if(!promoteRunning(item,runtime)) "Boost paused or stopped before group dispatch"
                else if (upload != null && !uploadedReady(promoteCampaign, "groups")) "Boost or studio settings changed"
                else if (!allowed()) "Group permission was revoked"
                else if (runtime.currentShopScope() != shop.scope) "Verified shop changed during group preparation" else
                co.sanaa.agent.core.AdStudioSettings(context).publicationReason(runtime.workQueue.boundPayload(item.dedupeKey) ?: item.payload,runtime.soko) },
            act = { actions.transacted {
                sendWhatsAppAttachment(target, media.first, upload?.mime ?: "image/jpeg", message) { allowed() && (upload == null || (uploadedReady(promoteCampaign,"groups") && runtime.groupSettings.acceptsUploadedOffer(groupEntry,message))) }.also { photoBlocker=actions.lastWhatsAppPhotoBlocker }
            } },
            verify = { actions.verifyCaptionedPhoto(target, message, video = upload?.mime == "video/mp4") },
        )
        val success = verifiedEffect(outcome)
        runtime.growthStore.outcome(item.dedupeKey, when (outcome) {
            is SideEffectOutcome.Verified -> "VERIFIED"
            is SideEffectOutcome.DuplicateBlocked -> if (verifiedEffect(outcome)) "VERIFIED" else "UNCERTAIN"
            is SideEffectOutcome.Uncertain -> "UNCERTAIN"
            else -> "FAILED"
        })
        val finalStatus = if (promoteCampaignId.isBlank()) {
            publicationStatus(outcome)
        } else when (outcome) {
            is SideEffectOutcome.Verified -> WorkStatus.DONE
            is SideEffectOutcome.DuplicateBlocked -> if (success) WorkStatus.DONE else WorkStatus.ESCALATED
            is SideEffectOutcome.Uncertain -> WorkStatus.ESCALATED
            is SideEffectOutcome.Rejected -> WorkStatus.SKIPPED
            is SideEffectOutcome.Failed -> WorkStatus.FAILED
        }
        return WorkResult(item, finalStatus,
            outcomeFacts = if (success) listOf("Verified scheduled group promotion") else emptyList(),
            failure = if (success) null else FailureInfo(FailureClass.UNKNOWN, "Group publication: ${photoBlocker ?: outcome}", false))
    }

    // --- Soko ---

    private suspend fun executeSokoAudit(item: WorkItem): WorkResult {
        val startTime = System.currentTimeMillis()

        // One audit covers both actionable Terminal surfaces. Structured alerts
        // become grounded follow-up work; no consequential action is taken here.
        val sokoIntelligence = dependencies?.sokoIntelligence
            ?: co.sanaa.agent.core.AgentRuntime.get(context).sokoIntelligence
        val alertsResult = sokoIntelligence.alertsNeedingAction()
        val bookingsResult = sokoIntelligence.bookingsNeedingAction()
        if (dependencies == null) {
            val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
            val shop = co.sanaa.agent.core.TerminalShopIdentity.readFresh(context)
            if (bookingsResult.success) bookingsResult.bookings.forEach { booking ->
                runtime.enqueueManagerReport(
                    "booking:${shop.scope}:${booking.service}:${booking.customer}:${booking.status}",
                    "Booking needs attention at ${shop.name}: ${booking.service} for ${booking.customer}. Status: ${booking.status}. Source: visible Terminal booking; no confirmation has been made.")
            }
            if (alertsResult.success) alertsResult.alerts.forEach { alert ->
                runtime.enqueueManagerReport(
                    "alert:${shop.scope}:${alert.type}:${alert.subject}:${alert.detail}",
                    "${shop.name}: ${alert.type} — ${alert.subject}\n${alert.detail}\nSource: Terminal needs-action alert.")
            }
        }
        val successes = listOf(alertsResult, bookingsResult).count { it.success }
        val summaries = listOf(alertsResult.summary, bookingsResult.summary)
        return WorkResult(
            item = item,
            status = when (successes) { 2 -> WorkStatus.DONE; 1 -> WorkStatus.PARTIAL; else -> WorkStatus.FAILED },
            discoveredWork = SokoWorkDiscovery.fromAlerts(alertsResult.alerts),
            outcomeFacts = summaries,
            failure = if (successes == 2) null else FailureInfo(
                FailureClass.UI_MISMATCH,
                summaries.filterIndexed { index, _ -> !listOf(alertsResult, bookingsResult)[index].success }.joinToString(" "),
            ),
            screenSecondsUsed = ((System.currentTimeMillis() - startTime) / 1000).toInt(),
        )
    }

    private suspend fun executeSokoOrderConfirm(item: WorkItem): WorkResult {
        val orderId = item.payload.optString("order_id", "")
        return WorkResult(
            item,
            WorkStatus.ESCALATED,
            failure = FailureInfo(
                FailureClass.POLICY_BLOCKED,
                if (orderId.isBlank()) "Soko audit did not provide an exact order id" else "Order $orderId requires an exact owner-approved workflow",
                recoverable = false,
            ),
        )
    }

    private suspend fun executeSokoRestockDraft(item: WorkItem): WorkResult {
        val product = item.payload.optString("product").trim()
        return if (product.isBlank()) WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(FailureClass.PRECONDITION_GONE, "No grounded product was supplied for the restock draft"))
        else WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf("Restock recommendation drafted for $product"))
    }

    private suspend fun executeSokoPriceAdjust(item: WorkItem): WorkResult {
        val product = item.payload.optString("product").trim()
        val price = item.payload.optLong("proposed_price_ugx", -1)
        return if (product.isBlank() || price <= 0) WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Price proposal lacks a grounded product and price"))
        else WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf("Prepared, but did not apply, a UGX $price price proposal for $product"))
    }

    private suspend fun executeSokoInventoryCheck(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val sync = runtime.sokoCatalog.syncAll()
        return WorkResult(
            item,
            when { sync.complete -> WorkStatus.DONE; sync.success -> WorkStatus.PARTIAL; else -> WorkStatus.FAILED },
            screenSecondsUsed = 120,
            outcomeFacts = if (sync.success) listOf("Catalog synced from Terminal or authenticated shop fallback: ${sync.productsSynced} products, ${sync.servicesSynced} services") else emptyList(),
            failure = if (sync.complete) null else FailureInfo(FailureClass.UI_MISMATCH, sync.failureSummary),
        )
    }

    // --- TikTok ---

    private suspend fun executeTikTokCommentReply(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val notificationId=item.payload.optString("notification_id")
        if(notificationId.isNotBlank()) {
            val summary=co.sanaa.agent.modules.TikTokNotificationReview(runtime,context).run(notificationId)
            val row=co.sanaa.agent.modules.TikTokCommentInbox(context).use { it.get(notificationId) }
            val state=row?.optString("state")
            return WorkResult(item,co.sanaa.agent.modules.TikTokNotificationObservation.status(state),
                screenSecondsUsed=60,outcomeFacts=listOf(summary),
                failure=co.sanaa.agent.modules.TikTokNotificationObservation.failure(state,row?.optString("reason").orEmpty()))
        }
        if (runtime.config.tikTokSocialEnabled) {
            val sourceKey = item.payload.optString("community_post")
            val publication = if (sourceKey.isNotBlank()) {
                runtime.memory.findSideEffectTransaction(sourceKey)?.let { receipt ->
                    co.sanaa.agent.modules.TikTokCommunityContext.publication(
                        receipt, runtime.currentShopScope(), runtime.dailyPosting.tikTokHandle(), sequence {
                            yield(item.payload.optJSONObject("community_context"))
                            yield(runtime.workQueue.boundPayload(sourceKey))
                            yield(co.sanaa.agent.core.shorts.ShortsQueue(context).use { archive -> archive.sourcePayload(sourceKey) })
                        })
                }
            } else {
                val shop = runtime.currentShopScope()
                val handle = runtime.dailyPosting.tikTokHandle()
                runtime.memory.allSideEffectTransactions().asSequence()
                    .filter {
                        shop.isNotBlank() && handle.isNotBlank() && it.target.equals(handle, true) &&
                            it.capability == CapabilityIds.POST_TIKTOK && it.state == co.sanaa.agent.core.SideEffectState.VERIFIED
                    }
                    .sortedByDescending { it.updatedAt }
                    .mapNotNull { runtime.workQueue.boundPayload(it.idempotencyKey) }
                    .firstOrNull { co.sanaa.agent.modules.CommunityTopics.scopeMatches(it, shop, handle) }
                    ?: co.sanaa.agent.modules.TikTokCommunityContext.catalogue(
                        shop, handle, runtime.soko.promotableOfferings().map { offering ->
                            org.json.JSONObject().put("shop_scope", offering.raw.optString("shop_scope"))
                                .put("listing_id", offering.id).put("offering_title", offering.title)
                                .put("offering_summary", offering.summary())
                        }, (item.createdAt / 180_000L).toInt())
            }
            if (publication == null) {
                runtime.evaluation.record("tiktok_community_result", item.dedupeKey, org.json.JSONObject()
                    .put("interaction_outcome", "MISSING_PUBLICATION_CONTEXT").put("observed", 0))
                return WorkResult(item, WorkStatus.SKIPPED,
                    outcomeFacts = listOf("Waiting for a verified publication with its offering and account context"))
            }
            val result = co.sanaa.agent.modules.TikTokSocialCycle(runtime).run(
                item.payload.optString("community_post").isNotBlank(), publication,
                if (item.payload.has("community_step")) item.payload.optInt("community_step") else (item.createdAt / 180_000L).toInt(),
                workKey = item.dedupeKey,
                ownerRequested = item.dedupeKey.startsWith("owner-community-proof:") && item.payload.optBoolean("manual_social_check"))
            runCatching { co.sanaa.agent.core.SalesPilotLedger(context).use { ledger ->
                val category=if(result.optString("blocked").isNotBlank()) "BLOCKED" else
                    result.optString("interaction_outcome").takeIf { Regex("[A-Z_]{1,80}").matches(it) } ?: "UNKNOWN"
                ledger.record(item.dedupeKey,runtime.currentShopScope(),"engagement",category,attempt=item.attempt)
            } }
            runtime.evaluation.record("tiktok_community_result", item.dedupeKey, org.json.JSONObject()
                .put("interaction_outcome", result.optString("interaction_outcome"))
                .put("blocked", result.optString("blocked"))
                .put("observed", result.optInt("observed_this_cycle"))
                .put("model_failure_kind", result.optString("model_failure_kind")))
            val outcome = result.optString("interaction_outcome")
            val blocked=result.optString("blocked")
            val next = if (TikTokCommunityWork.canContinue(outcome, blocked, result.optString("model_failure_kind"))) TikTokCommunityWork.next(item,outcome) else null
            // A checkpoint either resumes once under a new key or retries this key, never both.
            val continuation = next != null
            return WorkResult(item, if (continuation && outcome != "VERIFIED") WorkStatus.SKIPPED else co.sanaa.agent.modules.TikTokCommunityObservation.status(outcome,blocked),
                screenSecondsUsed = 90, outcomeFacts = listOf(result.toString()),
                discoveredWork = listOfNotNull(next),
                failure = when {
                    continuation -> null
                    TikTokCommunityWork.exhausted(item,outcome) -> FailureInfo(FailureClass.UI_MISMATCH,
                        "Community preparation exhausted four rounds. No comment dispatched",false)
                    else -> co.sanaa.agent.modules.TikTokCommunityObservation.failure(outcome, blocked, result.optString("model_failure_kind"))
                })
        }
        val comments = (dependencies?.tiktokSkill ?: co.sanaa.agent.core.AgentRuntime.get(context).tiktok)
            .readComments(item.payload.optString("post_hint", ""))
        return if (comments.isEmpty()) WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.UI_MISMATCH, "No TikTok comments could be verified"))
        else WorkResult(item, WorkStatus.DONE, screenSecondsUsed = 30, outcomeFacts = listOf("Read ${comments.size} TikTok comments; no autonomous replies were sent"))
    }

    private fun recordHeadlineRejection(runtime: co.sanaa.agent.core.AgentRuntime, item: WorkItem,
        audience: String, listing: co.sanaa.agent.api.SokoListing) {
        val key = "headline:${item.dedupeKey}:${co.sanaa.agent.core.ContentHashing.hash(listing.id + ":" + listing.title)}"
        runtime.growthStore.bind(key, audience, listing)
        runtime.growthStore.outcome(key, "HEADLINE_REJECTED")
        runtime.evaluation.record("ad_headline_rejected", item.dedupeKey, org.json.JSONObject()
            .put("listing_hash", co.sanaa.agent.core.ContentHashing.hash(listing.id))
            .put("dispatch_started", false))
    }

    /** Defer only NEW ordinary ads; never interrupt or replay a bound transaction. */
    private fun matchesUploadDestination(target: co.sanaa.agent.core.promote.PromoteTarget,item: WorkItem): Boolean {
        return when (target.destination) {
            co.sanaa.agent.core.promote.PromoteDestination.YOUTUBE -> item.kind == WorkKind.YOUTUBE_SHORT_PUBLISH &&
                item.payload.optString("youtube_channel") == target.targetId
            co.sanaa.agent.core.promote.PromoteDestination.INSTAGRAM -> item.kind == WorkKind.INSTAGRAM_PUBLISH &&
                item.payload.optString("instagram_account") == target.targetId
            co.sanaa.agent.core.promote.PromoteDestination.WHATSAPP_STATUS -> item.kind == WorkKind.WA_BROADCAST &&
                item.payload.optBoolean("status_media") && item.payload.optString("group_target").isEmpty() && target.targetId == "status"
            co.sanaa.agent.core.promote.PromoteDestination.WHATSAPP_GROUPS -> item.kind == WorkKind.WA_BROADCAST &&
                item.payload.optString("group_id") == target.targetId && item.payload.optString("group_target").isNotBlank()
            co.sanaa.agent.core.promote.PromoteDestination.TIKTOK -> item.kind == WorkKind.TIKTOK_POST_PUBLISH &&
                item.payload.optString("posting_account").equals(target.targetId,true)
        }
    }

    private fun uploadedReady(campaign: co.sanaa.agent.core.promote.PromoteCampaign, channel: String): Boolean {
        val settings = co.sanaa.agent.core.AdStudioSettings(context).read(campaign.shopScope)
        return settings.getLong("revision") == campaign.uploadedOffer?.studioRevision &&
            settings.getJSONObject("channels").getJSONObject(channel).getBoolean("enabled")
    }
    private fun promoteRunning(item: WorkItem, runtime: co.sanaa.agent.core.AgentRuntime): Boolean {
        val id=item.payload.optString("promote_campaign_id")
        return id.isBlank() || co.sanaa.agent.core.promote.PromoteDispatchPolicy.allows(runtime.promoteCampaigns.campaign(id),item.dedupeKey)
    }

    private suspend fun regularGroupBoostWait(item: WorkItem, runtime: co.sanaa.agent.core.AgentRuntime): WorkResult? {
        if(item.payload.optString("promote_campaign_id").isNotBlank() || item.payload.optBoolean("read_only") ||
            item.payload.optBoolean("recovery_check") || item.payload.optBoolean("schedule_reassessment") ||
            runtime.memory.findSideEffectTransaction(item.dedupeKey)!=null) return null
        val campaigns=runtime.promoteCampaigns.campaigns()
        if(campaigns.none { it.status==co.sanaa.agent.core.promote.PromoteStatus.ACTIVE &&
            it.targets.any { target -> target.destination==co.sanaa.agent.core.promote.PromoteDestination.WHATSAPP_GROUPS && target.targetId==item.payload.optString("group_id") } }) return null
        val scope=runtime.currentShopScope()
        val offerings=try { runtime.soko.promotableOfferings() }
            catch(cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch(_: Exception) { return WorkResult(item,WorkStatus.SKIPPED,noExternalAction=true,
                failure=FailureInfo(FailureClass.TRANSIENT_NETWORK,"Pre-send catalogue network failure; no send attempted",true,retryAfterMs=60_000L)) }
        val owned=offerings.filter { it.raw.optString("shop_scope")==scope && it.stock!=0 &&
            co.sanaa.agent.modules.TikTokProductContent.isEligible(it) }.map { it.id }.toSet()
        if(runtime.currentShopScope()!=scope) return null
        val now=System.currentTimeMillis()
        val resumes=co.sanaa.agent.core.promote.PromoteFocusPolicy.groupPostingResumesAt(campaigns,runtime.backend.pairingDeviceId(),
            item.payload.optString("group_id"),scope,owned,now) ?: return null
        return WorkResult(item,WorkStatus.SKIPPED,noExternalAction=true,deferredForPromote=true,
            failure=FailureInfo(FailureClass.POLICY_BLOCKED,"An owner boost is active; regular group ads wait for its reserved posting window",true,retryAfterMs=resumes-now))
    }

    private suspend fun regularTikTokBoostWait(item: WorkItem, runtime: co.sanaa.agent.core.AgentRuntime): WorkResult? {
        if (item.kind != WorkKind.TIKTOK_POST_PUBLISH || item.payload.optBoolean("prepare_only") ||
            item.payload.optString("promote_campaign_id").isNotBlank()) return null
        val existing = runtime.memory.findSideEffectTransaction(item.dedupeKey) != null
        val account = item.payload.optString("posting_account")
        val device = runtime.backend.pairingDeviceId()
        val candidates = co.sanaa.agent.core.promote.PromoteFocusPolicy.candidates(
            runtime.promoteCampaigns.campaigns(), device, account, System.currentTimeMillis(), existing)
        if (candidates.isEmpty()) return null
        val shop = runtime.currentShopScope()
        if (item.payload.optString("posting_shop") != shop) return null
        val offerings = runtime.soko.promotableOfferings()
        if (runtime.currentShopScope() != shop) return null
        val ownedIds = offerings.filter { it.raw.optString("shop_scope") == shop && it.stock != 0 &&
            co.sanaa.agent.modules.TikTokProductContent.isEligible(it) }.map { it.id }.toSet()
        val now = System.currentTimeMillis()
        val resumesAt = co.sanaa.agent.core.promote.PromoteFocusPolicy.regularPostingResumesAt(
            candidates.filter { it.shopScope.isBlank() || it.shopScope==shop }, device, account, ownedIds, now, existing) ?: return null
        return WorkResult(item, WorkStatus.SKIPPED, noExternalAction = true, deferredForPromote = true,
            failure = FailureInfo(FailureClass.POLICY_BLOCKED,
            "An owner boost is active; regular TikTok ads wait for its reserved posting window", recoverable = true,
            retryAfterMs = resumesAt - now))
    }

    private suspend fun executeTikTokPost(item: WorkItem): WorkResult {
        val startTime = System.currentTimeMillis()
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val config = runtime.config
        val promoteCampaignId = item.payload.optString("promote_campaign_id")
        val promoteCampaign = if (promoteCampaignId.isBlank()) null else runtime.promoteCampaigns.campaign(promoteCampaignId)
            ?: return WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(
                FailureClass.POLICY_BLOCKED, "Promote campaign no longer exists; no TikTok ad attempted", false))
        val promoteSlot = if (promoteCampaign == null) null else {
            val index = item.payload.optInt("promote_slot_index", -1)
            co.sanaa.agent.core.promote.PromoteSchedule.slots(promoteCampaign).getOrNull(index)
                ?.takeIf { slot ->
                    promoteCampaign.status == co.sanaa.agent.core.promote.PromoteStatus.ACTIVE &&
                        slot.target.destination == co.sanaa.agent.core.promote.PromoteDestination.TIKTOK &&
                        slot.target.targetId.equals(item.payload.optString("posting_account"), true) &&
                        slot.target.deviceId == runtime.backend.pairingDeviceId() &&
                        slot.primaryListingId == item.payload.optString("listing_id") &&
                        slot.creativeVariant == item.payload.optInt("promote_creative_variant", -1) &&
                        co.sanaa.agent.core.promote.PromoteSchedule.workKey(slot) == item.dedupeKey
                }
                ?: return WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(
                    FailureClass.POLICY_BLOCKED, "Promote slot target or device changed; no TikTok ad attempted", false))
        }
        if (promoteSlot != null && runtime.promoteCampaigns.slots(promoteCampaignId).none { it.index == promoteSlot.index } &&
            !runtime.promoteCampaigns.claim(promoteSlot, startTime)) return WorkResult(item, WorkStatus.SKIPPED,
                failure = FailureInfo(FailureClass.PRECONDITION_GONE,
                    "Promote posting window ended before preparation; no TikTok ad attempted", false))
        val fixedExpiry = TikTokCadence.fixedOpportunityExpiresAt(item.dedupeKey, config.tikTokPostIntervalMinutes)
        if (fixedExpiry != null && startTime >= fixedExpiry) {
            return WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(
                FailureClass.PRECONDITION_GONE, "Fixed TikTok opportunity expired; no new post attempted", false,
            ))
        }

        // Check if TikTok posting is enabled
        if (!config.tikTokTestMode && promoteSlot == null) {
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, "TikTok posting is disabled"))
        }
        val todayStart = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val publishedToday = runtime.memory.allSideEffectTransactions().count {
            it.capability == CapabilityIds.POST_TIKTOK && it.state == co.sanaa.agent.core.SideEffectState.VERIFIED && it.updatedAt >= todayStart
        }
        if (item.payload.optString("daily_plan").isBlank() && publishedToday >= config.tikTokDailyCap) {
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, "TikTok daily cap reached: $publishedToday verified posts / ${config.tikTokDailyCap}; interval=${config.tikTokPostIntervalMinutes} minutes"))
        }

        // Check connectivity
        if (!runtime.connectivityMonitor.isOnline()) {
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.TRANSIENT_NETWORK, "No internet connection"))
        }

        // Shared screen-session recovery established a fresh signed Terminal identity.
        val preparationJournal = co.sanaa.agent.core.EvaluationJournal(context)
        fun stage(name: String): Unit {
            co.sanaa.agent.core.RuntimeStatusBus.queueActivity(when {
                name.startsWith("render") -> "Preparing the product artwork"
                name.contains("account_check") -> "Checking the TikTok account"
                else -> "Preparing the scheduled TikTok post"
            })
            preparationJournal.record("tiktok_preparation_stage", item.dedupeKey,
            org.json.JSONObject().put("stage", name).put("elapsed_ms", System.currentTimeMillis() - startTime))
        }
        // Follow the owner's current native profile only before NEW content is bound.
        // Old transactions, saved ads and daily slots never move to another account.
        val previousAccount=runtime.dailyPosting.tikTokHandle()
        val initialShop=runtime.currentShopScope()
        if (ShopPlanning.conflicts(item.payload, initialShop)) return WorkResult(item, WorkStatus.SKIPPED,
            noExternalAction = true, failure = FailureInfo(FailureClass.POLICY_BLOCKED,
                "The TikTok job belongs to another shop.", false))
        val storedShop=runtime.dailyPosting.storedSettingsAccount("tiktok",previousAccount)?.shop.orEmpty()
        fun mayObserve()=TikTokActiveProfilePolicy.canObserve(
            co.sanaa.agent.core.OwnerPower(context).isOn(),config.tikTokTestMode || promoteSlot != null,
            co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive(),initialShop,storedShop)
        if(mayObserve()) {
            stage("active_profile_observation")
            val surface=co.sanaa.agent.actions.TikTokSocialSurface(actions)
            val mayPreserveDraft = runtime.memory.findSideEffectTransaction(item.dedupeKey) == null
            val first=surface.profile(allowDraftRecovery=mayPreserveDraft)?.optString("handle").orEmpty()
            surface.draftBlocker?.let { reason ->
                return WorkResult(item, WorkStatus.ESCALATED, noExternalAction=true,
                    failure=FailureInfo(FailureClass.POLICY_BLOCKED, reason, false))
            }
            val second = TikTokActiveProfilePolicy.confirm(first, ::mayObserve) {
                // A late resume prompt may first appear during confirmation.
                // Keep the original reservation check and both handle reads.
                val preserve=mayPreserveDraft && mayObserve() &&
                    runtime.memory.findSideEffectTransaction(item.dedupeKey)==null
                surface.profile(allowDraftRecovery=preserve)?.optString("handle").orEmpty()
            }
            if(second.isNotEmpty() && mayObserve() &&
                recoverTerminalShop().scope==initialShop && mayObserve()) {
                val accountChanged=!item.payload.optString("posting_account").equals(second,true)
                if (promoteSlot != null && accountChanged) return WorkResult(item, WorkStatus.ESCALATED,
                    failure = FailureInfo(FailureClass.PRECONDITION_GONE,
                        "TikTok profile changed from the campaign destination; no post dispatched", false))
                if (runtime.dailyPosting.followObservedTikTokProfile(previousAccount,second,initialShop)) {
                    if(accountChanged && !TikTokActiveProfilePolicy.mayBindNewWork(
                            runtime.memory.findSideEffectTransaction(item.dedupeKey)!=null,
                            item.payload.optString("product_fingerprint").isNotBlank(),
                            item.payload.optString("daily_plan").isNotBlank()))
                        return WorkResult(item,WorkStatus.SKIPPED,outcomeFacts=listOf(
                            "Active TikTok profile recorded for future work; existing work retains its original account"),
                            failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Existing work belongs to another profile; no publication replay",false))
                    if(accountChanged) {
                        val binding=org.json.JSONObject(item.payload.toString()).put("posting_platform","tiktok")
                            .put("posting_account",second).put("posting_shop",initialShop)
                            .put("profile_observed_at",System.currentTimeMillis())
                        if(!runtime.workQueue.bindTikTokPayload(item.dedupeKey,binding))
                            return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(
                                FailureClass.PRECONDITION_GONE,"Could not retain observed TikTok destination",false))
                        item.payload.put("posting_platform","tiktok").put("posting_account",second)
                            .put("posting_shop",initialShop).put("profile_observed_at",binding.getLong("profile_observed_at"))
                    }
                }
            }
        }
        val profileReader = co.sanaa.agent.actions.TikTokSocialSurface(actions)
        suspend fun checkDailyIdentity(scope: String): String? = DailyPostingIdentity.blocker(
            item.payload.optString("posting_account"),item.payload.optString("posting_shop"),scope,
            observeHandle={ if (profileReader.draftBlocker!=null) null
                else profileReader.profile(allowDraftRecovery=false)?.optString("handle") },
            settle={ kotlinx.coroutines.delay(600) })
        if(item.payload.optString("daily_plan").isNotBlank() || item.payload.optString("posting_account").isNotBlank()) {
            stage("account_check_started")
            checkDailyIdentity(runtime.currentShopScope())?.let { reason ->
                stage("account_check_held")
                profileReader.draftBlocker?.let { blocker ->
                    return WorkResult(item, WorkStatus.ESCALATED, noExternalAction=true,
                        failure = FailureInfo(FailureClass.POLICY_BLOCKED, blocker, false))
                }
                return TikTokPreparationRecovery.failure(item,reason,
                    runtime.memory.findSideEffectTransaction(item.dedupeKey)!=null)
            }
            // Profile inspection can outlive the short Terminal lease. Reopen it
            // before catalogue access; never borrow the cached proposal binding.
            val refreshed=recoverTerminalShop()
            if(refreshed.scope!=item.payload.optString("posting_shop"))
                return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Terminal shop changed during account inspection; no post dispatched",false))
            stage("account_check_ready")
        }
        promoteCampaign?.uploadedOffer?.let { upload ->
            val account = item.payload.getString("posting_account")
            val scope = promoteCampaign.shopScope
            fun ready() = runtime.config.tikTokTestMode && promoteRunning(item,runtime) && uploadedReady(promoteCampaign,"tiktok") &&
                runtime.dailyPosting.tikTokHandle().equals(account,true) && runtime.dailyPosting.storedSettingsAccount("tiktok",account)?.shop == scope
            if (!ready() || !runtime.dailyPosting.promoteTikTokReady(account) || scope != runtime.currentShopScope() || runtime.memory.unresolvedSideEffectTransactions(CapabilityIds.POST_TIKTOK,account).isNotEmpty()) return WorkResult(item,WorkStatus.SKIPPED,
                failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Upload destination or studio settings changed",false))
            runtime.backend.boundPromoteMedia(scope,upload,"tiktok",item.dedupeKey,"tiktok-bound-video")
            val content = "${upload.caption}\nmedia-sha256:${upload.portraitDigest}"
            val outcome = sideEffects.execute(capabilityId=CapabilityIds.POST_TIKTOK,workKey=item.dedupeKey,
                idempotencyKey=item.dedupeKey,target=account,content=content,
                inputs=mapOf("shop_scope" to scope,"target" to account,"message" to content),
                initiator=co.sanaa.agent.core.Initiator.RECURRING_SCHEDULE,
                preflight={ if (ready() && runtime.currentShopScope() == scope) null else "Boost settings changed" },
                act={ actions.transacted { postScheduledTikTok(upload.id,upload.caption,item.dedupeKey) {
                    ready() && runtime.dailyPosting.permit(item,dispatch=true)==null } } },
                verify={ runtime.targetVerifiers.verifyTikTokPost(upload.caption,account) })
            return if (verifiedEffect(outcome)) WorkResult(item,WorkStatus.DONE) else WorkResult(item,WorkStatus.ESCALATED,
                failure=FailureInfo(FailureClass.UNKNOWN,"TikTok upload needs receipt review",false))
        }
        stage("catalogue_started")
        val listings = runtime.soko.promotableOfferings()
        stage("catalogue_ready")
        runtime.evaluation.record("offering_selection_pool",item.dedupeKey,co.sanaa.agent.modules.TikTokProductContent.eligibilitySummary(listings))
        if (listings.none { it.stock != 0 && co.sanaa.agent.modules.TikTokProductContent.isEligible(it) }) {
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.PRECONDITION_GONE, "No eligible shop offerings; nothing published", false))
        }

        // A supervised/owner-triggered run can pin the inspected listing. Scheduled
        // runs retain the normal rotation. Never silently substitute another product
        // when an explicit listing was requested.
        val requestedListingId = item.payload.optString("listing_id").trim()
        val audience = co.sanaa.agent.core.growth.GrowthStore.tikTokAudience(
            listings.first().raw.optString("shop_scope"),item.payload.getString("posting_account"))
        val bound = item.payload.optString("product_fingerprint").isNotBlank()
        if (promoteSlot == null && !item.payload.optBoolean("owner_canary") && requestedListingId.isNotBlank() &&
            requestedListingId in runtime.growthStore.recentTikTokListingIds(audience)) {
            runtime.evaluation.record("tiktok_recent_product_skipped", item.dedupeKey,
                org.json.JSONObject().put("listing_id", requestedListingId).put("dispatch_started", false))
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.PRECONDITION_GONE,
                "This product was already posted within six hours; automatic repeat skipped. Other catalogue products remain eligible.", false))
        }

        if (bound && requestedListingId.isBlank()) return WorkResult(item, WorkStatus.ESCALATED,
            failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Bound ad has no listing identity; review required", false))
        val recentProducts = runtime.growthStore.recentTikTokListingIds(audience)
        if (requestedListingId.isBlank() && listings.filter {
                it.stock != 0 && co.sanaa.agent.modules.TikTokProductContent.isEligible(it)
            }.all { it.id in recentProducts }) {
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.PRECONDITION_GONE,
                "All eligible products were posted within six hours; waiting for fresh catalogue content rather than repeating an ad.", false))
        }
        val photoChecks = CataloguePhotoChecks()
        val prepared = co.sanaa.agent.modules.AdOfferingPreparation.choose(
            listings, requestedListingId,
            select = { candidates ->
                stage("market_comparison_started")
                val trends=runtime.marketAnalyzer.groundedTrendListingIds(candidates)
                stage("rotation_started")
                runtime.growthStore.selectForAudience(candidates,audience,trendingListingIds=trends)
            },
            headline = { candidate ->
                stage("headline_started")
                if (bound) co.sanaa.agent.modules.TikTokProductContent.sourceHeadline(item.payload)
                    ?.takeIf { co.sanaa.agent.modules.AdHeadline.validated(candidate.title, it) != null }
                    ?: throw co.sanaa.agent.modules.AdHeadlineUnavailable()
                else co.sanaa.agent.modules.AdHeadlinePlanner.choose(candidate, runtime.groq, item.dedupeKey)
            },
            rejected = { candidate -> if (promoteSlot == null) recordHeadlineRejection(runtime, item, audience, candidate)
                else runtime.evaluation.record("promote_tiktok_headline_rejected", item.dedupeKey,
                    org.json.JSONObject().put("listing_id", candidate.id).put("dispatch_started", false)) },
            mediaReady = { candidate ->
                stage("photo_check_started")
                val version = if (!bound) co.sanaa.agent.modules.AmaraMotionPlan.CONVERSION_VERSION else
                    item.payload.optJSONObject("ad")?.optJSONObject("motion")?.optString("version")
                        ?: co.sanaa.agent.modules.AmaraMotionPlan.LEGACY_VERSION
                try {
                    val content = co.sanaa.agent.modules.TikTokProductContent.from(candidate, config.publicAdWhatsApp,
                        candidate.raw.optString("shop_name"), co.sanaa.agent.modules.AdHeadline.fallback(candidate.title),
                        creativeVariant = promoteSlot?.creativeVariant ?: item.dedupeKey.hashCode(), motionVersion = version)
                    content != null && actions.catalogueAdPhotosReady(content.imageUrl, content.ad, photoChecks, observationKey = item.dedupeKey)
                } catch (_: co.sanaa.agent.modules.AdHeadlineUnavailable) {
                    true // The following copy stage may supply a valid short model headline.
                }
            },
            mediaRejected = { candidate ->
                if (promoteSlot == null) runtime.growthStore.recordMediaRejection(item.dedupeKey, audience, candidate)
                runtime.evaluation.record("tiktok_photo_candidate_rejected", item.dedupeKey,
                org.json.JSONObject().put("listing_id", candidate.id).put("dispatch_started", false)
                    .put("pinned", requestedListingId.isNotBlank() || bound)) },
        ) ?: return WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(
            FailureClass.PRECONDITION_GONE,
            "No checked offering has both usable required photos and an acceptable headline; nothing dispatched. Review catalogue media or the copy service.", false))
        val listing = prepared.listing
        val headline = prepared.headline
        val shopScope = listing.raw.optString("shop_scope")
        stage("offering_selected")
        if (shopScope.isBlank() || (item.payload.optString("shop_scope") != shopScope &&
            (requestedListingId.isNotBlank() || bound))) {
            return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, "Old or different-shop content cannot be reused. Prepare new work for the verified Terminal shop.", false))
        }
        val creativeVariant = promoteSlot?.creativeVariant ?: if (!bound) item.dedupeKey.hashCode()
            else if (item.payload.has("creative_variant")) item.payload.getInt("creative_variant") else null
        val motionVersion = if (!bound) co.sanaa.agent.modules.AmaraMotionPlan.CONVERSION_VERSION else
            item.payload.optJSONObject("ad")?.optJSONObject("motion")?.getString("version")
                ?: co.sanaa.agent.modules.AmaraMotionPlan.LEGACY_VERSION
        var productContent = co.sanaa.agent.modules.TikTokProductContent.from(listing, config.publicAdWhatsApp,
            listing.raw.optString("shop_name"), headline, creativeVariant = creativeVariant, motionVersion = motionVersion)
            ?: return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(
                FailureClass.PRECONDITION_GONE, "Selected product needs a valid title, photo URL and shopping slug; nothing published", false,
            ))
        val promoteCreative = if (promoteSlot == null) null else {
            val supporting = promoteSlot.supportingListingId?.let { id -> listings.singleOrNull { it.id == id } }
            co.sanaa.agent.core.promote.PromoteCreativeBuilder.build(
                promoteCampaign!!, promoteSlot, listing, supporting,
                listing.raw.optString("shop_name"), config.publicAdWhatsApp, headline = headline,
            ) ?: return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(
                FailureClass.PRECONDITION_GONE, "Promote creative is incomplete or exceeds TikTok's caption limit; no post attempted", false))
        }
        if(!bound) {
            val studio=co.sanaa.agent.core.AdStudioSettings(context).prepareCurrent(shopScope,"tiktok",item.dedupeKey,listing,
                promoteCreative?.ad ?: productContent.ad, promoteCreative?.caption ?: productContent.caption, runtime.soko, campaign=promoteCreative!=null)
            if(promoteCreative!=null && studio.ad.studio?.has(co.sanaa.agent.modules.SeasonalDeal.KEY)==true)
                return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,
                    "Check the campaign caption against the current seasonal price before posting",false))
            productContent = if (promoteCreative == null) productContent.withStudio(studio.ad,studio.caption) else
                productContent.copy(ad = studio.ad, caption = promoteCreative.caption,
                    fingerprint = co.sanaa.agent.core.ContentHashing.hash(productContent.fingerprint + studio.ad.toJson().toString() + promoteCreative.caption))
        } else item.payload.optJSONObject("ad")?.optJSONObject("studio")?.let {
            productContent=productContent.copy(ad=co.sanaa.agent.modules.AmaraAdSpec.fromJson(item.payload.getJSONObject("ad")),
                caption=item.payload.getString("caption"),fingerprint=item.payload.getString("product_fingerprint"))
        }
        val previousFingerprint = item.payload.optString("product_fingerprint")
        if (previousFingerprint.isNotBlank() && previousFingerprint != productContent.fingerprint) {
            return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(
                FailureClass.PRECONDITION_GONE, "Product content changed after binding; review before another publication", false,
            ))
        }
        val caption = productContent.caption
        stage("creative_ready")
        if (!bound) {
            stage("final_photo_check_started")
            finalPhotoHold(item,productContent.imageUrl,productContent.ad,photoChecks)?.let {
                if (promoteSlot == null) runtime.growthStore.recordLayoutRejection(item.dedupeKey,audience,listing)
                return it
            }
        }

        val boundPayload = org.json.JSONObject(item.payload.toString())
            .put("shop_scope", shopScope).put("listing_id", listing.id).put("caption", caption)
            .put("image_url", productContent.imageUrl).put("shopping_url", productContent.shoppingUrl)
            .put("catalogue_headline", headline)
            .put("product_fingerprint", productContent.fingerprint).put("ad", productContent.ad.toJson()).also {
                if (creativeVariant != null) it.put("creative_variant", creativeVariant)
            }
            .put("offering_title", listing.title).put("offering_summary", listing.summary())
        if (!runtime.workQueue.bindTikTokPayload(item.dedupeKey, boundPayload)) {
            return WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(
                FailureClass.PRECONDITION_GONE, "Could not durably bind TikTok content before publication", false,
            ))
        }

        stage("payload_bound")
        // Promote has its own stable campaign/slot history. Do not feed a boost
        // listing into the ordinary six-hour product rotation, or its own slots
        // would make regular queue work suppress the same product.
        if (promoteSlot == null) runtime.growthStore.bind(item.dedupeKey, audience, listing)
        // Rendering is reversible preparation, before reserving an external publication.
        stage("render_started")
        val preparationContext = kotlin.coroutines.coroutineContext
        IncomingReplyCheckpoint.yield(item, runtime.workQueue,
            { runtime.memory.findSideEffectTransaction(it) != null })?.let { return it }
        val incomingPriority=IncomingReplyCheckpoint.monitor(item,runtime.workQueue) {runtime.memory.findSideEffectTransaction(it)!=null}
        val adFile = try {
            actions.prepareBoundTikTokAd(productContent.imageUrl, item.dedupeKey, productContent.ad) {
                incomingPriority()
                preparationContext[kotlinx.coroutines.Job]?.let { job ->
                    if (!job.isActive) throw kotlinx.coroutines.CancellationException("Ad preparation cancelled")
                }
            }
        } catch (missing: co.sanaa.agent.actions.TikTokPhotoSelection.InsufficientPhotos) {
            // The final creative can have different image requirements from the
            // candidate preview. Future slots should skip this unchanged listing.
            if (runtime.memory.findSideEffectTransaction(item.dedupeKey) != null) throw missing
            if (promoteSlot == null) runtime.growthStore.recordMediaRejection(item.dedupeKey, audience, listing)
            preparationJournal.record("tiktok_render_photos_unavailable", item.dedupeKey, org.json.JSONObject()
                .put("required_photos", missing.required)
                .put("decoded_photos", missing.decoded)
                .put("dispatch_started", false))
            return WorkResult(item, WorkStatus.ESCALATED, noExternalAction = true,
                failure = FailureInfo(FailureClass.PRECONDITION_GONE,
                    "The selected Soko listing needs ${missing.required} usable photos. Amara could open ${missing.decoded}.",
                    recoverable = false))
        }
        stage("render_ready")
        IncomingReplyCheckpoint.yield(item, runtime.workQueue,
            { runtime.memory.findSideEffectTransaction(it) != null })?.let { return it }
        val mediaDigest = co.sanaa.agent.actions.BoundTikTokMedia.sha256(adFile.readBytes())
        if(item.payload.optString("daily_plan").isNotBlank() || item.payload.optString("posting_account").isNotBlank()) {
            // A user can switch accounts in TikTok while Amara is preparing.
            checkDailyIdentity(shopScope)?.let { reason ->
                stage("final_account_check_held")
                return TikTokPreparationRecovery.failure(item,reason,
                    runtime.memory.findSideEffectTransaction(item.dedupeKey)!=null)
            }
            runtime.dailyPosting.permit(item)?.let { reason ->
                return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,reason,false))
            }
        }
        // Rendering can outlive the short signed identity lease. Refresh/reopen
        // before TikTok is opened, then bind to the same shop used for this media.
        val freshShop = co.sanaa.agent.core.ShopSessionRecovery(
            read = { co.sanaa.agent.core.TerminalShopIdentity.readFresh(context,150L) },
            reopen = { co.sanaa.agent.core.TerminalSessionScreenRecovery.reopen(context,actions) },
            settle = { kotlinx.coroutines.delay(1000) },
            awaitRenewal = { co.sanaa.agent.core.TerminalShopIdentity.awaitPreparationRenewal(context, shopScope) },
        ).ensure()
        check(freshShop.scope == shopScope) { "Shop changed while rendering the ad; nothing published" }
        stage("shop_revalidated")
        val publicationContent="$caption\nmedia-sha256:$mediaDigest"
        val publicationHash=co.sanaa.agent.core.ContentHashing.hash(publicationContent)
        // Older receipts did not retain a profile. Never turn that missing identity
        // into permission to replay the same bytes on a newly observed account.
        if(runtime.memory.allSideEffectTransactions().any {
                it.capability==CapabilityIds.POST_TIKTOK && TikTokActiveProfilePolicy.legacyReceiptBlocks(
                    it.target,it.contentHash,publicationHash,it.state.noAutoRetry ||
                        it.state==co.sanaa.agent.core.SideEffectState.CLAIMED) })
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,
                "Existing legacy TikTok content has a dispatched or verified receipt; no replay",false))
        co.sanaa.agent.core.RuntimeStatusBus.queueActivity("Publishing the scheduled TikTok post")
        val publishOutcome = sideEffects.execute(
            capabilityId = CapabilityIds.POST_TIKTOK,
            inputs = mapOf("shop_scope" to shopScope, "target" to item.payload.getString("posting_account"), "message" to "$caption\nmedia-sha256:$mediaDigest"),
            workKey = item.dedupeKey,
            idempotencyKey = item.dedupeKey,
            target = item.payload.getString("posting_account"),
            content = "$caption\nmedia-sha256:$mediaDigest",
            initiator = co.sanaa.agent.core.Initiator.RECURRING_SCHEDULE,
            preflight = { if(!promoteRunning(item,runtime)) "Boost paused or stopped before TikTok dispatch"
                else co.sanaa.agent.core.AdStudioSettings(context).publicationReason(runtime.workQueue.boundPayload(item.dedupeKey) ?: item.payload,runtime.soko) },
            act = {
                actions.transacted {
                    postScheduledTikTok(productContent.imageUrl,caption,item.dedupeKey) { promoteRunning(item,runtime) && runtime.dailyPosting.permit(item,dispatch=true)==null &&
                        co.sanaa.agent.core.AdStudioSettings(context).staleReason(runtime.workQueue.boundPayload(item.dedupeKey) ?: item.payload)==null }
                }
            },
            verify = { co.sanaa.agent.core.RuntimeStatusBus.queueActivity("Checking the published TikTok post", co.sanaa.agent.core.RuntimePhase.VERIFY)
                co.sanaa.agent.actions.TargetBoundVerifiers(actions).verifyTikTokPost(caption, item.payload.optString("posting_account")) },
        )
        if (ownerStoppedBeforeDispatch(publishOutcome)) {
            return WorkResult(item, WorkStatus.SKIPPED,
                failure = FailureInfo(FailureClass.POLICY_BLOCKED, "Owner paused Amara before TikTok dispatch", false))
        }
        val finalStatus = publicationStatus(publishOutcome)
        val published = finalStatus == WorkStatus.DONE
        val uncertain = finalStatus == WorkStatus.ESCALATED
        if (promoteSlot == null) runtime.growthStore.outcome(item.dedupeKey, if (published) "VERIFIED" else
            if (uncertain) "UNCERTAIN" else "FAILED")

        // Record the action
        runtime.memory.recordAction(
            "tiktok_post",
            listing.id,
            "TikTok",
            "TikTok ${productContent.ad.template} ${productContent.ad.format} ad for ${listing.title}; media=$mediaDigest",
            when {
                published -> "Published: $caption"
                uncertain -> "Delivery unverified; review the published post before sending again"
                else -> "Failed to publish"
            },
            caption,
            null,
            published
        )
        co.sanaa.agent.core.skills.SelfImprovingSkill("soko-tiktok-growth", context).let { skill ->
            if (published) skill.recordSuccess() else if (!uncertain) {
                skill.recordFailure()
                co.sanaa.agent.core.skills.SkillAnalytics("soko-tiktok-growth", context)
                    .addRecentFailure("TikTok publication was not verified for ${listing.title.take(80)}")
            }
        }

        if (published) runCatching {
            val admission = co.sanaa.agent.core.shorts.ShortsQueue(context).use { it.offer(item.dedupeKey, boundPayload) }
            if (admission == co.sanaa.agent.core.shorts.ShortsQueue.Admission.FULL) {
                co.sanaa.agent.core.shorts.ShortsSettings(context).status("YouTube queue has 500 outstanding sources; newest TikTok source was not queued")
                co.sanaa.agent.core.EvaluationJournal(context).record("shorts_queue_full", fields = org.json.JSONObject()
                    .put("source_post_key", item.dedupeKey).put("external_dispatch_started", false))
            }
        }
        return if (published) {
            WorkResult(item, WorkStatus.DONE, screenSecondsUsed = ((System.currentTimeMillis() - startTime) / 1000).toInt(),
                discoveredWork = (if(config.tikTokStoriesEnabled) listOfNotNull(TikTokStoryWork.from(item.dedupeKey,boundPayload)) else emptyList()) +
                    (if(config.tikTokSocialEnabled && config.tikTokCommentsEnabled) listOfNotNull(TikTokCommunityWork.from(item.dedupeKey, context = boundPayload)) else emptyList()))
        } else {
            WorkResult(item, finalStatus, failure = FailureInfo(
                FailureClass.UNKNOWN, "TikTok publication was not verified: $publishOutcome; preparation=${actions.lastTikTokPreparationFailure}",
                recoverable = false, // Ledger outcomes are terminal; the next cadence selects fresh content.
            ))
        }
    }

    private suspend fun executeTikTokStory(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        if (!runtime.config.tikTokTestMode || !runtime.config.tikTokStoriesEnabled)
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"TikTok Stories are disabled",false))
        suspend fun storyAccountBlocker(): String? = DailyPostingIdentity.blocker(
            item.payload.optString("posting_account"), item.payload.optString("posting_shop"), runtime.currentShopScope(),
            observeHandle = { co.sanaa.agent.actions.TikTokSocialSurface(actions).profile(allowDraftRecovery=false)?.optString("handle") },
            settle = { kotlinx.coroutines.delay(600) })
        storyAccountBlocker()?.let { return WorkResult(item, WorkStatus.ESCALATED,
            failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Story account check: $it",false)) }
        val day = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val attempts = TikTokStoryWork.reservedDispatches(runtime.memory.allSideEffectTransactions(), day)
        if(attempts >= 6) return WorkResult(item,WorkStatus.SKIPPED,
            failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Daily Story limit reached (6)",false))
        val listing = runtime.soko.promotableOfferings().firstOrNull { it.id == item.payload.optString("listing_id") }
        val content = listing?.let { co.sanaa.agent.modules.TikTokProductContent.from(it,runtime.config.publicAdWhatsApp,it.raw.optString("shop_name"),
            co.sanaa.agent.modules.TikTokProductContent.sourceHeadline(item.payload),
            creativeVariant = if (item.payload.has("creative_variant")) item.payload.getInt("creative_variant") else null,
            motionVersion = item.payload.optJSONObject("ad")?.optJSONObject("motion")?.getString("version")
                ?: co.sanaa.agent.modules.AmaraMotionPlan.LEGACY_VERSION) }?.matchingBound(item.payload)
        if(content == null)
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Story catalogue details changed or are unavailable",false))
        val shopScope = item.payload.optString("shop_scope")
        val sourceKey = item.payload.optString("source_post_key")
        val verifiedSource = runtime.memory.findSideEffectTransaction(sourceKey)?.let {
            it.capability == CapabilityIds.POST_TIKTOK &&
                it.state == co.sanaa.agent.core.SideEffectState.VERIFIED
        } == true
        if (shopScope.isBlank() || listing.raw.optString("shop_scope") != shopScope || !verifiedSource)
            return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.PRECONDITION_GONE,
                "Story needs a verified source post from the same Terminal shop", false))
        // New Story work saves its own destination treatment; older bound work keeps its original media.
        val storyAd = item.payload.optJSONObject("story_ad")?.let {
            val expected = co.sanaa.agent.modules.AmaraDesignSelection.forStory(content.ad,
                item.payload.optInt("creative_variant", sourceKey.hashCode()))
            val saved = co.sanaa.agent.modules.AmaraAdSpec.fromJson(it)
            if (saved.toJson().toString() != expected.toJson().toString()) return WorkResult(item,WorkStatus.ESCALATED,
                failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Saved Story artwork changed; review required",false))
            saved
        } ?: content.ad
        val file = actions.prepareBoundTikTokAd(content.imageUrl,item.dedupeKey,storyAd,ensureActive=
            IncomingReplyCheckpoint.monitor(item,runtime.workQueue) {runtime.memory.findSideEffectTransaction(it)!=null})
        val digest = co.sanaa.agent.actions.BoundTikTokMedia.sha256(file.readBytes())
        val freshShop = co.sanaa.agent.core.ShopSessionRecovery(
            read = { co.sanaa.agent.core.TerminalShopIdentity.readFresh(context) },
            reopen = { co.sanaa.agent.core.TerminalSessionScreenRecovery.reopen(context,actions) },
            settle = { kotlinx.coroutines.delay(1000) },
        ).ensure()
        check(freshShop.scope == shopScope) { "Shop changed while preparing Story" }
        storyAccountBlocker()?.let { return WorkResult(item, WorkStatus.ESCALATED,
            failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Final Story account check: $it",false)) }
        // Account inspection may outlive the Terminal lease; refresh the same shop before dispatch.
        if (recoverTerminalShop().scope != shopScope) return WorkResult(item, WorkStatus.ESCALATED,
            failure=FailureInfo(FailureClass.PRECONDITION_GONE,"Story shop changed during account check",false))
        val storyHash=co.sanaa.agent.core.ContentHashing.hash("${content.caption}\nmedia-sha256:$digest")
        if(runtime.memory.allSideEffectTransactions().any {
                it.capability==CapabilityIds.POST_TIKTOK_STORY && TikTokActiveProfilePolicy.legacyReceiptBlocks(
                    it.target,it.contentHash,storyHash,it.state.noAutoRetry ||
                        it.state==co.sanaa.agent.core.SideEffectState.CLAIMED,"tiktok-story") })
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,
                "Existing legacy Story receipt may represent this content; no replay",false))
        val start = System.currentTimeMillis()
        val outcome = sideEffects.execute(
            capabilityId=CapabilityIds.POST_TIKTOK_STORY,workKey=item.dedupeKey,idempotencyKey=item.dedupeKey,target=item.payload.getString("posting_account"),
            inputs=mapOf("shop_scope" to shopScope, "target" to item.payload.getString("posting_account"), "message" to "${content.caption}\nmedia-sha256:$digest"),
            content="${content.caption}\nmedia-sha256:$digest",initiator=co.sanaa.agent.core.Initiator.RECURRING_SCHEDULE,
            preflight={
                if(!runtime.config.tikTokStoriesEnabled || !runtime.config.tikTokTestMode) "TikTok Stories disabled"
                else if(content.ad.studio?.has(co.sanaa.agent.modules.SeasonalDeal.KEY)==true)
                    co.sanaa.agent.core.AdStudioSettings(context).publicationReason(item.payload,runtime.soko)
                else null
            },
            act={ actions.transacted { postTikTokStory(content.imageUrl,content.caption,item.dedupeKey) } },
            verify={ actions.verifyTikTokStory(content.caption, item.payload.optString("posting_account"), storyAd.headline, storyAd.price, storyAd.brand) },
        )
        if (ownerStoppedBeforeDispatch(outcome))
            return WorkResult(item,WorkStatus.SKIPPED,
                failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Owner paused Amara before Story dispatch",false))
        val success = verifiedEffect(outcome)
        return WorkResult(item,publicationStatus(outcome),
            screenSecondsUsed=((System.currentTimeMillis()-start)/1000).toInt(),
            failure=if(success) null else FailureInfo(FailureClass.UNKNOWN,"Story: $outcome; preparation=${actions.lastTikTokPreparationFailure}",false))
    }

    private suspend fun executeTikTokAnalytics(item: WorkItem): WorkResult {
        val analytics = (dependencies?.tiktokSkill ?: co.sanaa.agent.core.AgentRuntime.get(context).tiktok).readAnalytics()
        return if (analytics == null) WorkResult(item, WorkStatus.FAILED, failure = FailureInfo(FailureClass.UI_MISMATCH, "TikTok analytics could not be read"))
        else WorkResult(item, WorkStatus.DONE, screenSecondsUsed = 60, outcomeFacts = listOf("TikTok analytics read and verified from the visible UI"))
    }

    // --- Jiji / Market ---

    private suspend fun executeJijiScrape(item: WorkItem): WorkResult {
        val startTime = System.currentTimeMillis()
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val scraper = runtime.jijiScraper
        val explicitQuery=item.payload.optString("query").trim()
        val prefs=context.getSharedPreferences("market_research_attempts",Context.MODE_PRIVATE)
        var scope=""
        val selected = if(explicitQuery.isNotBlank()) listOf(co.sanaa.agent.core.market.MarketResearchPlan.Candidate("explicit",explicitQuery,0,0)) else {
            val offerings=runtime.soko.promotableOfferings().filter { it.title.isNotBlank() }
            if(offerings.isEmpty()) return WorkResult(item,WorkStatus.FAILED,
                failure=FailureInfo(FailureClass.PRECONDITION_GONE,"No own products or services available for catalogue research",true))
            scope=co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope
            check(offerings.all { it.raw.optString("shop_scope")==scope }) { "Shop changed before catalogue research" }
            co.sanaa.agent.core.market.MarketResearchPlan.select(offerings.map { offering ->
                val key=co.sanaa.agent.core.ContentHashing.hash("$scope:${offering.id}")
                val count=runtime.marketAnalyzer.compareOurProduct(offering.title,offering.priceUgx.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).competitorCount
                co.sanaa.agent.core.market.MarketResearchPlan.Candidate(offering.id,offering.title,count,prefs.getLong(key,0))
            })
        }
        var count=0
        for(candidate in selected) {
            kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.let { if(!it.isActive) throw kotlinx.coroutines.CancellationException("Research cancelled") }
            val query=co.sanaa.agent.core.market.MarketResearchPlan.query(candidate.title)
            if(scope.isNotBlank()) {
                check(recoverTerminalShop().scope==scope) { "Shop changed during catalogue research" }
                prefs.edit().putLong(co.sanaa.agent.core.ContentHashing.hash("$scope:${candidate.id}"),System.currentTimeMillis()).commit()
            }
            val researchKey = "${item.dedupeKey}:${item.attempt}:${candidate.id}"
            runtime.marketDb.researchStarted(researchKey, "JIJI", query)
            try {
                val observed = scraper.scrapeSearch(query,12)
                runtime.marketDb.researchFinished(researchKey, observed, scraper.lastFailure)
                count += observed
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                runtime.marketDb.researchFinished(researchKey, 0, "cancelled_before_completion")
                throw cancelled
            } catch (failure: Exception) {
                runtime.marketDb.researchFinished(researchKey, 0, failure.javaClass.simpleName)
                throw failure
            }
        }
        return WorkResult(item,if(count>0) WorkStatus.DONE else WorkStatus.FAILED,
            screenSecondsUsed=((System.currentTimeMillis()-startTime)/1000).toInt(),
            outcomeFacts=if(count>0) listOf("Observed $count offers across ${selected.size} catalogue-relevant Jiji queries; these are asking prices, not sales") else emptyList(),
            discoveredWork=if(count>0) listOf(marketReviewWork(item.dedupeKey)) else emptyList(),
            failure=if(count>0) null else FailureInfo(FailureClass.UI_MISMATCH,
                "Jiji research produced no verified offers across ${selected.size} selected queries; stage=${scraper.lastFailure}"))
    }

    private suspend fun executeJumiaCapture(item: WorkItem): WorkResult {
        val startTime = System.currentTimeMillis()
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val researchKey = "${item.dedupeKey}:${item.attempt}:jumia"
        runtime.marketDb.researchStarted(researchKey, "JUMIA", "Featured offers")
        val result = try { runtime.jumiaScraper.captureFeaturedOffers() }
            catch (failure: Exception) {
                runtime.marketDb.researchFinished(researchKey, 0, failure.javaClass.simpleName)
                throw failure
            }
        runtime.marketDb.researchFinished(researchKey, result.products, result.surface)
        return WorkResult(
            item = item,
            status = if (result.products > 0) WorkStatus.DONE else WorkStatus.FAILED,
            screenSecondsUsed = ((System.currentTimeMillis() - startTime) / 1000).toInt(),
            outcomeFacts = listOf("Browsed ${result.pagesBrowsed} Jumia pages across ${result.sectionsVisited} sections; captured ${result.products} grounded offers from ${result.surface}"),
            discoveredWork = if (result.products > 0) listOf(marketReviewWork(item.dedupeKey)) else emptyList(),
            failure = if (result.products > 0) null else FailureInfo(
                if (result.surface.startsWith("configuration_required:")) FailureClass.PRECONDITION_GONE else FailureClass.UI_MISMATCH,
                "Jumia produced no complete visible offers (${result.surface})",
            ),
        )
    }

    private fun marketReviewWork(sourceKey: String) = WorkItem(
        dedupeKey = "market-review:$sourceKey", domain = Domain.INTERNAL, kind = WorkKind.MARKET_ANALYSIS,
        baseValueKes = 200.0, urgencyHalfLifeHours = 12.0, estimatedScreenSeconds = 30,
        requires = setOf(Capability.SCREEN, Capability.NETWORK),
    )

    private suspend fun executeMarketAnalysis(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        if (Capability.SCREEN !in item.requires) return WorkResult(item, WorkStatus.FAILED,
            failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Market review needs an admitted Terminal recovery screen lease", false))
        if(item.payload.optBoolean("manager_orders") && runtime.config.managerWhatsApp.isBlank())
            return WorkResult(item, WorkStatus.ESCALATED,
                failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Manager order updates need an owner-configured manager WhatsApp destination", false))
        val scope = recoverTerminalShop().scope
        if(item.payload.optBoolean("manager_orders")) {
            val count=co.sanaa.agent.modules.ManagerOrderMonitor(context).check(runtime.soko,runtime.config.managerWhatsApp,runtime.workQueue)
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Queued $count manager order updates from Soko"))
        }
        val offerings = runtime.soko.promotableOfferings()
        if (offerings.isEmpty()) return WorkResult(item, WorkStatus.FAILED,
            failure = FailureInfo(FailureClass.PRECONDITION_GONE, "No own catalogue available for grounded market review", false))
        check(co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope == scope) { "Shop changed during market catalogue read" }
        check(offerings.all { it.raw.optString("shop_scope")==scope }) { "Shop changed during market review" }
        val report = co.sanaa.agent.core.growth.MarketGrowthReview(runtime.memory, runtime.marketAnalyzer, runtime.growthStore).review(offerings)
        context.getSharedPreferences("market_review_scope",Context.MODE_PRIVATE).edit().putString("scope",scope).putLong("at",System.currentTimeMillis()).commit()
        val queued = runtime.enqueueManagerReport("market:$scope:${System.currentTimeMillis() / 86_400_000L}",
            co.sanaa.agent.core.growth.MarketGrowthReview.managerMessage(report), shopScope = scope)
        return WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf(report.getString("summary"),
            if (queued) "Manager market review queued; delivery awaits verification" else "Market review saved; manager delivery is blocked"))
    }

    // --- Internal ---

    private suspend fun executeOwnerScheduledCommand(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val taskId = item.payload.optLong("task_id", -1L)
        val task = runtime.memory.recurringTask(taskId)
            ?: return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.PRECONDITION_GONE, "Scheduled task no longer exists", false))
        if (!task.enabled) return WorkResult(item, WorkStatus.SKIPPED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, "Scheduled task is disabled", false))
        val outcome = runCatching { co.sanaa.agent.core.CommandExecutor(context).executeWithinDeviceLease(task.taskText) }
        val commandResult = outcome.getOrNull()
        val summary = commandResult?.message ?: outcome.exceptionOrNull()?.message ?: "Scheduled task failed without a result"
        val schedule = co.sanaa.agent.core.ScheduleCodec.decode(task.scheduleJson, task.taskText)
        val next = co.sanaa.agent.core.ScheduleCalculator.nextRun(schedule, maxOf(System.currentTimeMillis(), task.nextRunAt))
        runtime.memory.completeRecurringOccurrence(task.id, summary, next)
        co.sanaa.agent.workers.AgentWorkScheduler.scheduleRecurring(context, task.id, next)
        return WorkResult(
            item,
            if (commandResult?.success == true) WorkStatus.DONE else WorkStatus.FAILED,
            outcomeFacts = listOf(summary),
            failure = if (commandResult?.success == true) null else FailureInfo(FailureClass.UNKNOWN, summary),
        )
    }

    private suspend fun executeInternalReconciliation(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val uncertain = runtime.memory.allSideEffectTransactions().count { it.state == co.sanaa.agent.core.SideEffectState.UNCERTAIN }
        return WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf("Reconciled transaction ledger; $uncertain uncertain actions require review"))
    }

    private suspend fun executeInternalCommercialCycle(item: WorkItem): WorkResult {
        val summary = co.sanaa.agent.workers.CommercialCycleRunner(context).run()
        val skipped = summary.startsWith("Commercial cycle skipped:")
        return WorkResult(
            item,
            if (skipped) WorkStatus.SKIPPED else WorkStatus.DONE,
            outcomeFacts = listOf(summary),
            failure = if (skipped) FailureInfo(FailureClass.POLICY_BLOCKED, summary, false) else null,
        )
    }

    private suspend fun executeInternalBriefingPrep(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val summary = "${runtime.memory.getRecentSalesCount(7)} verified sales and UGX ${runtime.memory.getRecentRevenue(7)} recorded in the last 7 days."
        runtime.reporter.report("Amara daily briefing", summary, co.sanaa.agent.notifications.NotificationReporter.Priority.INFO)
        return WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf(summary))
    }

    private suspend fun executeInternalLedgerCompaction(item: WorkItem): WorkResult {
        return WorkResult(item, WorkStatus.ESCALATED, failure = FailureInfo(FailureClass.POLICY_BLOCKED, "Automatic ledger deletion/compaction is disabled; retention remains owner-controlled", false))
    }

    private suspend fun executeInternalHealthCheck(item: WorkItem): WorkResult {
        // Passive inspection only: never open Studio or interact with a notice.
        runCatching { co.sanaa.agent.core.shorts.YouTubePolicyGuard(context).observe(actions) }

        if(item.payload.optBoolean("tiktok_profile_observe")) {
            val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
            val expected=item.payload.optString("posting_account")
            val shop=item.payload.optString("posting_shop")
            fun permitted()=TikTokActiveProfilePolicy.canObserve(
                co.sanaa.agent.core.OwnerPower(context).isOn(),runtime.config.tikTokTestMode,
                co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive(),shop,
                runtime.dailyPosting.storedSettingsAccount("tiktok",expected)?.shop.orEmpty()) &&
                runtime.dailyPosting.tikTokHandle().equals(expected,true)
            if(!permitted())return WorkResult(item,WorkStatus.SKIPPED)
            if(recoverTerminalShop().scope!=shop)return WorkResult(item,WorkStatus.SKIPPED)
            val surface=co.sanaa.agent.actions.TikTokSocialSurface(actions)
            val first=surface.profile(allowDraftRecovery=false)?.optString("handle").orEmpty()
            val second = TikTokActiveProfilePolicy.confirm(first, ::permitted) {
                surface.profile(allowDraftRecovery=false)?.optString("handle").orEmpty()
            }
            val ready=second.isNotEmpty() && permitted() &&
                recoverTerminalShop().scope==shop && permitted() &&
                runtime.dailyPosting.followObservedTikTokProfile(expected,second,shop)
            runtime.evaluation.record("tiktok_active_profile_observed",item.dedupeKey,org.json.JSONObject()
                .put("ready",ready).put("profile_changed",ready && !second.equals(expected,true))
                .put("publication_attempted",false).put("old_work_rebound",false))
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf(
                if(ready) "Current native TikTok profile retained for future opportunities; no post sent"
                else "Current native TikTok profile could not be verified; no account changed or post sent"))
        }
        if(item.payload.optString("unfinished_whatsapp_source").isNotBlank())return inspectUnfinishedWhatsApp(item)
        if(item.payload.optBoolean("client_coverage_scan"))return inspectClientCoverage(item)
        if(item.payload.optString("posting_recovery_plan").isNotBlank()) {
            val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
            val plan=item.payload.getString("posting_recovery_plan")
            val platform=item.payload.optString("posting_platform", "tiktok")
            val handle=item.payload.getString("posting_account")
            val shop=item.payload.getString("posting_shop")
            val ready=try { kotlinx.coroutines.withTimeoutOrNull(45_000L) {
                val youtubeReady = platform != "youtube" || run {
                    val settings=co.sanaa.agent.core.shorts.ShortsSettings(context)
                    settings.enabled && settings.audioCleared && settings.channel.equals(handle,true)
                }
                val actual=recoverTerminalShop().scope
                val identity=DailyPostingIdentity.blocker(handle,shop,actual,
                    observeHandle={ if(platform=="youtube") co.sanaa.agent.actions.YouTubeChannelReader(context,actions).read()
                        else co.sanaa.agent.actions.TikTokSocialSurface(actions).profile(allowDraftRecovery=false)?.optString("handle") },
                    settle={ kotlinx.coroutines.delay(600) },
                    platform=if(platform=="youtube") "YouTube" else "TikTok")
                youtubeReady && identity==null && co.sanaa.agent.actions.PostingAccountWarning.reason(actions.snapshot().visibleText)==null
            } ?: false } catch(cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch(_: Exception) { false }
            val restored=runtime.dailyPosting.recoveryObserved(plan,handle,shop,ready)
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf(
                "Posting account recovery: ready=$ready, future opportunities restored=$restored. No post sent."))
        }
        if(item.payload.optString("check_group_id").isNotBlank()) {
            val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
            val entry=runtime.contacts.byId(item.payload.optString("check_group_id"))
            if(entry?.isGroup!=true || !entry.canMonitor) return WorkResult(item,WorkStatus.ESCALATED,
                failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Group permission changed; no action taken",false))
            val found=actions.openWhatsAppGroup(entry.id,entry.displayName)
            val detail=if(found) "Matching conversation opened; no message sent. Posting permission still requires its own check." else "Group identity unavailable: ${actions.lastWhatsAppNavigationFailure}"
            runtime.groupSettings.recordCheck(entry,found,detail)
            return if(found) WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf(detail))
                else WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.UI_MISMATCH,detail,false))
        }
        val result = co.sanaa.agent.core.AgentRuntime.get(context).health.run()
        // Finding a blocker is a completed inspection, not a failed execution.
        // The health monitor retains the unhealthy verdict and emits its warnings.
        return WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf(result.summary))
    }

    private suspend fun executeInternalConfigSync(item: WorkItem): WorkResult {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val started = runtime.requestBackgroundSync()
        return WorkResult(
            item,
            WorkStatus.DONE,
            outcomeFacts = listOf(if (started) "Background sync requested; upload acknowledgment is pending"
                else "Background sync already active; local work continues"),
        )
    }
}

/** Converts only facts parsed from the current Terminal audit into queued work. */
internal object SokoWorkDiscovery {
    fun fromAlerts(alerts: List<co.sanaa.agent.actions.SokoAlert>): List<WorkItem> = alerts.mapNotNull { alert ->
        val normalized = alert.subject.lowercase().filter(Char::isLetterOrDigit).take(80)
        if (normalized.isBlank()) return@mapNotNull null
        when (alert.type) {
            "Low stock" -> WorkItem(
                dedupeKey = "soko-restock:$normalized",
                domain = Domain.SOKO,
                kind = WorkKind.SOKO_RESTOCK_DRAFT,
                payload = org.json.JSONObject().put("product", alert.subject).put("evidence", alert.detail),
                baseValueKes = WorkScorer.defaultBaseValue(WorkKind.SOKO_RESTOCK_DRAFT),
                urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.SOKO_RESTOCK_DRAFT),
                estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.SOKO_RESTOCK_DRAFT),
                requires = emptySet(),
                riskTier = WorkScorer.defaultRiskTier(WorkKind.SOKO_RESTOCK_DRAFT),
            )
            "Order" -> WorkItem(
                dedupeKey = "soko-order:$normalized",
                domain = Domain.SOKO,
                kind = WorkKind.SOKO_ORDER_CONFIRM,
                payload = org.json.JSONObject()
                    .put("order_id", alert.subject.replaceFirst(Regex("(?i)^order\\s*"), "").trim())
                    .put("customer", alert.detail),
                baseValueKes = WorkScorer.defaultBaseValue(WorkKind.SOKO_ORDER_CONFIRM),
                urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.SOKO_ORDER_CONFIRM),
                estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.SOKO_ORDER_CONFIRM),
                requires = setOf(Capability.CONSENT_TIER_2),
                riskTier = WorkScorer.defaultRiskTier(WorkKind.SOKO_ORDER_CONFIRM),
            )
            else -> null
        }
    }
}
