package co.sanaa.agent.core.work

import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.modules.WhatsAppInbound
import co.sanaa.agent.modules.WhatsAppNotificationParser
import org.json.JSONObject

/** Converts an observed notification into durable work; it never executes the reply. */
object InboundWorkProposer {
    fun offerWhatsApp(runtime: AgentRuntime, inbound: WhatsAppInbound, observedAt: Long = System.currentTimeMillis()) {
        val intake = co.sanaa.agent.core.WhatsAppIntakeStore(runtime.applicationContext)
        val intakeId = intake.use {
            val id=it.received(inbound, inbound.conversationIdentity, observedAt)
            when (it.state(id)) {
                "OWNER_ARCHIVED", "ANSWERED", "NO_REPLY_NEEDED", "DELIVERY_VERIFIED" -> return
                "QUEUED", "QUEUE_RECORDED", "DEFERRED", "NEEDS_REVIEW" ->
                    if (runtime.workQueue.retainsInbound(id)) return
            }
            id
        }
        fun retained(state: String, reason: String) {
            co.sanaa.agent.core.WhatsAppIntakeStore(runtime.applicationContext).use { it.disposition(intakeId, state, reason) }
        }
        // Pure identity read, moved before the policy returns so measurement can
        // distinguish a customer inquiry from an owner command. It grants nothing.
        val managerCommand = !inbound.isGroup && !inbound.isMissedCall &&
            runtime.actions.isManagerCandidate(runtime.config.managerWhatsApp,inbound.sender,inbound.senderPhone)
        if(managerCommand) co.sanaa.agent.core.WhatsAppIntakeStore(runtime.applicationContext).use {
            it.noteManagerCandidate(intakeId)
        }
        // Open the opportunity before any policy return or queue decision. Later
        // ClientInquiryCoverage events join it by the same work identity and scope.
        val inquiry = InboundInquiryMeasurement.open(runtime.applicationContext, inbound, observedAt,
            customerInquiry = !managerCommand)
        runtime.evaluation.record("inbound_observed", "wa-inbound:${ContentHashing.hash(inbound.signature)}",
            JSONObject().put("observed_at", observedAt).put("is_group", inbound.isGroup)
                .put("automation_enabled", runtime.config.whatsAppAutomationEnabled && runtime.config.whatsAppInboundEnabled))
        runCatching { co.sanaa.agent.core.SalesPilotLedger(runtime.applicationContext).use { ledger ->
            val scope=co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(runtime.applicationContext).orEmpty()
            val enabled=runtime.config.whatsAppAutomationEnabled && runtime.config.whatsAppInboundEnabled
            ledger.record("wa-inbound:${ContentHashing.hash(inbound.signature)}",scope,"inbound",
                if(enabled) "OBSERVED_ENABLED" else "OBSERVED_PAUSED",now=observedAt,
                ageMs=if(inbound.messageTimestamp>0) observedAt-inbound.messageTimestamp else 0,
                kind=if(inbound.isGroup) "WA_GROUP" else "WA_DIRECT")
        } }
        co.sanaa.agent.actions.WhatsAppSessionGuard.workBlocker(runtime.applicationContext,
            observedAt, observedAt, inbound.messageTimestamp)?.let { hold ->
            val reason = hold.substringBefore(':')
            InboundInquiryMeasurement.disposition(runtime.applicationContext, inquiry,
                "BLOCKED", reason.uppercase(), reason.uppercase(), observedAt)
            retained("HELD_POLICY", reason)
            return
        }
        // Discover group identities even while replies are off, so the owner can
        // find and configure them. Listening does not imply permission to reply.
        if(inbound.isGroup && inbound.conversationIdentity.isNotBlank()) {
            val directory=co.sanaa.agent.core.ContactDirectoryProvider.instance
            var entry=directory?.byId(inbound.conversationIdentity)
            if(entry==null && directory!=null) entry=directory.upsert(co.sanaa.agent.core.DirectoryEntry(
                inbound.conversationIdentity,inbound.target,null,emptySet(),true,
                co.sanaa.agent.core.EntrySource.WHATSAPP,System.currentTimeMillis(),co.sanaa.agent.core.Ambiguity.UNIQUE,
                co.sanaa.agent.core.Classification.UNKNOWN,co.sanaa.agent.core.CommercialConsent.UNKNOWN,emptyMap(),
                "WhatsApp notification origin",null))
            if(entry==null || !runtime.groupSettings.allows(entry,"listen")) {
                retained("HELD_POLICY", "group_listening_not_authorized"); return
            }
            // Group speakers are tracked inside the group; the original notification
            // message time (not observation time) is kept as the event's original time.
            runtime.verifiedConversationKey(entry.id)?.let { scopedKey ->
                if(runtime.groupSettings.observe(entry.id,inbound.signature,observedAt))
                    runtime.chatStore.storeMessage(scopedKey,inbound.sender,"received",inbound.message,
                        originalAt = inbound.messageTimestamp.takeIf { it>0 } ?: observedAt)
            }
            if(!runtime.groupSettings.allows(entry,"reply") || !runtime.groupSettings.acceptsReply(entry,inbound.message)) {
                retained("HELD_POLICY", "group_reply_not_authorized_or_not_addressed"); return
            }
        }
        if (!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppInboundEnabled) {
            InboundInquiryMeasurement.disposition(runtime.applicationContext, inquiry,
                "BLOCKED", "AUTOMATION_PAUSED", "AUTOMATION_PAUSED", observedAt)
            retained("HELD_POLICY", "whatsapp_replies_paused"); return
        }
        if (inbound.isGroup && !runtime.config.whatsAppGroupsEnabled) {
            retained("HELD_POLICY", "group_replies_disabled"); return
        }
        // WhatsApp's own transport/status notifications are not customer messages,
        // and an unresolved target must never become an autonomous send target.
        if (inbound.target.isBlank() || inbound.target.equals("WhatsApp", true) ||
            inbound.target.equals("Unknown", true) || inbound.message.startsWith("Sending ", true) ||
            (!inbound.isMissedCall && WhatsAppNotificationParser.isNonConversationalEvent(inbound.message))) {
            InboundInquiryMeasurement.disposition(runtime.applicationContext, inquiry,
                "BLOCKED", "UNRESOLVED_TARGET", "UNRESOLVED_TARGET", observedAt)
            retained("NEEDS_REVIEW", "unresolved_target_or_non_conversation"); return
        }
        // An observed scheduling phrase is a candidate only. Neither a proposed
        // time nor an AI reply is evidence that both people agreed to a meeting.
        if (!inbound.isGroup && Regex("\\b(meet|meeting|appointment|callback|call me)\\b", RegexOption.IGNORE_CASE)
                .containsMatchIn(inbound.message)) {
            runtime.verifiedConversationKey(inbound.conversationIdentity.ifBlank { inbound.target })?.let { key ->
                runCatching {
                    co.sanaa.agent.core.CommitmentStore(runtime.applicationContext).use { store ->
                        val id = "wa-candidate:${ContentHashing.hash(inbound.signature)}"
                        if (store.byId(id) == null) store.upsert(co.sanaa.agent.core.Commitment(
                            id = id, conversationKey = key,
                            participants = org.json.JSONArray().put(org.json.JSONObject()
                                .put("name", inbound.sender).put("target", "")),
                            type = "meeting", subject = inbound.message.take(180), agreedAt = 0,
                            timezone = "", originalPhrase = inbound.message.take(300),
                            sourceMessages = org.json.JSONArray().put(inbound.signature),
                            confirmationStatus = co.sanaa.agent.core.CommitmentStore.Confirmation.CLARIFICATION_NEEDED,
                            location = "", link = "", nextAction = "Confirm date, timezone, participant and agreement",
                            reminderLeadMinutes = 5, revision = 0, reminderRecipients = "owner",
                            createdAt = 0, updatedAt = 0,
                        ), "Observed possible scheduling request; not confirmed")
                    }
                }
            }
        }
        val ownerTakeoverAt = WhatsAppReplyTiming.eligibleAt(observedAt,
            runtime.config.whatsAppReplyDelaySeconds, managerCommand || inbound.isMissedCall)
        val offered=runtime.workQueue.offer(
            WorkItem(
                dedupeKey = "wa-inbound:${ContentHashing.hash(inbound.signature)}",
                domain = Domain.WHATSAPP,
                kind = WorkKind.WA_REPLY_INBOUND,
                payload = JSONObject()
                    .put("inbound", true)
                    .put("shop_scope", co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(runtime.applicationContext).orEmpty())
                    .put("sender", inbound.sender)
                    .put("sender_phone", inbound.senderPhone)
                    .put("manager_command_candidate", managerCommand)
                    .put("message", inbound.message)
                    .put("conversation", inbound.conversation)
                    .put("conversation_identity", inbound.conversationIdentity)
                    .put("is_group", inbound.isGroup)
                    .put("is_missed_call", inbound.isMissedCall)
                    .put("trusted_whatsapp_notification", true)
                    .put("inbound_observed_at", observedAt)
                    .put("inbound_message_at", inbound.messageTimestamp)
                    .put("owner_takeover_at", ownerTakeoverAt)
                    .put("prepare_during_owner_window", true)
                    .put("reply_delay_seconds", if (managerCommand || inbound.isMissedCall) 0 else runtime.config.whatsAppReplyDelaySeconds)
                    .put("owner_always_on", runtime.config.whatsAppAlwaysOn),
                baseValueKes = WorkScorer.defaultBaseValue(WorkKind.WA_REPLY_INBOUND),
                urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.WA_REPLY_INBOUND),
                estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.WA_REPLY_INBOUND),
                requires = setOf(Capability.SCREEN, Capability.NETWORK, Capability.GROQ, Capability.CONSENT_TIER_2),
                riskTier = WorkScorer.defaultRiskTier(WorkKind.WA_REPLY_INBOUND),
            ),
        )
        retained(when(offered) {
            WorkQueue.OfferResult.ACCEPTED -> "QUEUED"
            WorkQueue.OfferResult.DEDUPED -> "QUEUE_RECORDED"
            WorkQueue.OfferResult.DEFERRED_CAP -> "DEFERRED"
            WorkQueue.OfferResult.REJECTED_CAP -> "NEEDS_REVIEW"
        }, "queue_${offered.name.lowercase()}")
        // Admission outcomes stay in the denominator. Deferred work is not success;
        // rejected work is blocked; accepted work still needs a later verified reply.
        val admission = InboundInquiryMeasurement.admission(offered)
        InboundInquiryMeasurement.disposition(runtime.applicationContext, inquiry,
            admission.kind, admission.outcome, admission.reason, observedAt)
        runCatching { co.sanaa.agent.core.SalesPilotLedger(runtime.applicationContext).use { ledger ->
            ledger.record("wa-inbound:${ContentHashing.hash(inbound.signature)}",
                co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(runtime.applicationContext).orEmpty(),
                "admission",offered.name,now=observedAt,kind=if(managerCommand) "WA_MANAGER" else "WA_CUSTOMER")
        } }
        if(offered==WorkQueue.OfferResult.DEFERRED_CAP) {
            runtime.evaluation.record("inbound_queue_deferred", "wa-inbound:${ContentHashing.hash(inbound.signature)}",
                JSONObject().put("reason", "queue_capacity_durably_retained").put("observed_at", observedAt))
            runtime.workBlockers.flag("inbound:admission_waiting", "WhatsApp auto-reply",
                "A received message is durably waiting for queue space; no reply has been sent.",
                action="Amara admits waiting messages when space opens. Exact chat and incoming-message checks still apply.")
        }
        if(offered==WorkQueue.OfferResult.REJECTED_CAP) {
            runtime.evaluation.record("inbound_queue_rejected", "wa-inbound:${ContentHashing.hash(inbound.signature)}",
                JSONObject().put("reason", "queue_capacity").put("observed_at", observedAt))
            runtime.workBlockers.flag("inbound:queue_capacity", "WhatsApp auto-reply",
                "The work queue is full; a received message has no scheduled reply.", ownerAction=true,
                action="Review unanswered chats and queued work. Free queue space does not confirm those messages were answered.")
        }
        runtime.workLoop.wake(WakeReason.WhatsAppNotification(inbound.sender, inbound.message))
    }
}
