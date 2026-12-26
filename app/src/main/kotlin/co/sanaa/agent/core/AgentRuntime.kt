package co.sanaa.agent.core

import co.sanaa.agent.core.work.WorkKind
import co.sanaa.agent.core.work.Domain
import android.content.Context
import kotlinx.coroutines.launch
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.ActionVerifier
import co.sanaa.agent.actions.TargetBoundVerifiers
import co.sanaa.agent.api.BackendSync
import co.sanaa.agent.api.GroqClient
import co.sanaa.agent.api.SokoApiClient
import co.sanaa.agent.core.ChatStore
import co.sanaa.agent.core.artifacts.SqliteArtifactStore
import co.sanaa.agent.core.commerce.RevenueOperatorRuntime
import co.sanaa.agent.core.context.ContextLoader
import co.sanaa.agent.core.knowledge.ConnectivityMonitor
import co.sanaa.agent.core.knowledge.DeviceSelfKnowledge
import co.sanaa.agent.core.knowledge.KnowledgeBase
import co.sanaa.agent.core.knowledge.LearningDatabase
import co.sanaa.agent.core.knowledge.LearningLoop
import co.sanaa.agent.core.market.*
import co.sanaa.agent.core.memory.BoundedMemory
import co.sanaa.agent.core.mode.*
import co.sanaa.agent.core.skills.SkillLoader
import co.sanaa.agent.core.soul.SoulLoader
import co.sanaa.agent.core.work.DurableBudgetMeter
import co.sanaa.agent.core.work.DurableWorkflowCoordinator
import co.sanaa.agent.core.work.SqliteWorkflowStore
import co.sanaa.agent.core.work.SpendMeter
import co.sanaa.agent.core.work.WorkQueue
import co.sanaa.agent.core.work.SafetyGovernor
import co.sanaa.agent.core.work.OwnerPresenceMonitor
import co.sanaa.agent.core.work.PhoneTimeBudgeter
import co.sanaa.agent.core.work.WorkExecutor
import co.sanaa.agent.core.work.WorkExecutorDependencies
import co.sanaa.agent.core.work.WorkSource
import co.sanaa.agent.core.work.AmaraWorkLoop
import co.sanaa.agent.core.work.sources.WhatsAppFollowUpSource
import co.sanaa.agent.core.work.sources.SokoWorkSource
import co.sanaa.agent.core.work.sources.TikTokWorkSource
import co.sanaa.agent.core.work.sources.PromoteTikTokCampaignSource
import co.sanaa.agent.core.work.sources.JijiWorkSource
import co.sanaa.agent.core.work.sources.InternalSource
import co.sanaa.agent.core.market.JumiaScraper
import co.sanaa.agent.integrations.DurableRevocationLedger
import co.sanaa.agent.modules.*
import co.sanaa.agent.notifications.NotificationReporter
import co.sanaa.agent.core.SideEffectLedger
import co.sanaa.agent.workflows.AmaraApprovalGateway
import co.sanaa.agent.workflows.ContractScopedEvidence
import co.sanaa.agent.workflows.TransactionRoutedEffects
import co.sanaa.agent.workflows.DepartmentWorkflowExecutor
import co.sanaa.agent.workers.ProactiveFollowUpWorker
import co.sanaa.agent.workers.DailyBriefingWorker
import co.sanaa.agent.workers.TikTokGrowthWorker
import androidx.work.*
import java.util.concurrent.TimeUnit

class AgentRuntime private constructor(private val context: Context, useEncryptedPrefs: Boolean) {
    val applicationContext: Context get() = context
    /** Preserve shop isolation when notification listeners persist conversation events. */
    fun verifiedConversationKey(conversationId: String): String? = runCatching {
        val shop = currentShopIdentity()
        "${shop.scope}:$conversationId"
    }.getOrNull()
    val config = SecureConfig(context, useEncryptedPrefs = useEncryptedPrefs)
    val groupSettings=co.sanaa.agent.modules.WhatsAppGroupSettings(context)
    val groupReconciliation = co.sanaa.agent.core.GroupEffectReconciliation(context)
    val groupDiagnosticExport = co.sanaa.agent.core.GroupDiagnosticExport()
    val managerOutbox = co.sanaa.agent.core.work.ManagerReportOutbox(context)
    val workBlockers = co.sanaa.agent.core.work.WorkBlockers(context)
    val evaluation = EvaluationJournal(context)
    val memory = AmaraMemory(context)
    val chatStore = ChatStore(context)
    val clientCoverage = ClientInquiryCoverage(context)
    val backend = BackendSync(context, config, memory)
    val groq = GroqClient(config, memory)
    val soko = SokoApiClient(config, ::currentShopIdentity)
    fun currentShopIdentity(): TerminalShopIdentity = TerminalShopIdentity.readFresh(context)
    fun currentShopScope(): String = currentShopIdentity().scope
    val actions = AccessibilityActions(context, memory)
    val state = ModuleStateStore(context)
    // The vault is constructed before the reporter so notification text can be
    // scrubbed of literal credentials before it reaches the lock screen.
    val vault = CredentialVault(context)
    val reporter = NotificationReporter(context, vault)
    val verifier = ActionVerifier(actions, soko, backend)
    val queue = TaskQueue()
    private val businessProgress = BusinessProgressMonitor(context)
    val sideEffects = SideEffectRunner(SideEffectLedger.from(memory)).apply {
        ownerAllowsWork = { OwnerPower(context).isOn() }
        businessScopeGuard = { capability, inputs ->
            val creativeHold = config.remoteWorkBlocker()
                ?: CreativeQualityHold(context).blocker(capability)
                ?: PublicationDeviceGate(context).blocker(capability)
            if (creativeHold != null) creativeHold
            else if (capability == CapabilityIds.NOTIFY_OWNER_WHATSAPP) {
                BusinessChannelPolicy.managerBlocker(config.managerWhatsApp,inputs)
            } else runCatching {
                BusinessChannelPolicy.shopBlocker(capability,inputs,currentShopScope())
            }.getOrElse { "Business automation held: ${it.message ?: "Terminal identity unavailable"}" }
        }
        evaluationObserver = { status, capability, key ->
            evaluation.record("external_effect", key, org.json.JSONObject().put("status", status).put("capability", capability))
        }
        receiptObserver = { status, capability, key, target, contentHash, workKey ->
            // Some preparation keys differ from the final transaction key. Preserve
            // that relationship locally even when the optional backend is disabled.
            if (workKey.isNotBlank() && workKey != key) runCatching {
                evaluation.record("effect_work_link",key,org.json.JSONObject()
                    .put("work_ref",ContentHashing.hash(workKey)).put("capability",capability))
            }
            if (config.telemetryOptIn && config.configSyncEnabled && status in
                setOf("CLAIMED","VERIFICATION_PENDING","VERIFIED","UNCERTAIN")) {
                val queued=runCatching {
                    val receiptWorkKey = workKey.ifBlank { key }
                    val attempt = workQueue.readableDatabase.rawQuery(
                        "SELECT attempt FROM work_items WHERE dedupe_key=? ORDER BY id DESC LIMIT 1", arrayOf(receiptWorkKey)
                    ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
                    backend.eventOutbox.enqueueEffect(status, capability, key, attempt, receiptWorkKey)
                }.getOrDefault(false)
                if(!queued)runCatching {
                    evaluation.record("effect_report_deferred",key,org.json.JSONObject()
                        .put("status",status).put("capability",capability).put("replay",false))
                }
            }
            runCatching { SalesPilotLedger(applicationContext).use { ledger ->
                val payload=workQueue.boundPayload(workKey.ifBlank { key })
                val scope=payload?.optString("shop_scope")?.ifBlank { payload.optString("posting_shop") }.orEmpty()
                ledger.record(key,scope,"delivery","${capability}_${status}")
            } }
            if (BusinessProgressMonitor.verifiedBusinessReceipt(status, capability)) runCatching {
                workQueue.readableDatabase.rawQuery("SELECT kind,payload FROM work_items WHERE dedupe_key=? ORDER BY id DESC LIMIT 1", arrayOf(workKey.ifBlank { key })).use { c ->
                    if (c.moveToFirst()) businessProgress.verified(co.sanaa.agent.core.work.WorkKind.valueOf(c.getString(0)), org.json.JSONObject(c.getString(1)), workKey = workKey.ifBlank { key })
                }
            }
            // Canonical-ledger projection into owner-visible receipts; failures here
            // never affect dispatch. No message bodies or customer conversation content.
            runCatching {
                ModuleActivityStore(context).use { it.recordEffect(capability, key, status, target, contentHash) }
            }

        }
    }
    val targetVerifiers = TargetBoundVerifiers(actions)

    /**
     * Single submission authority for the Soko staff PIN: refuses release while
     * locked and records every production login outcome back onto the vault.
     */
    val sokoCredentialGate = SokoCredentialGate(vault, SOKO_PIN_ID, SOKO_TERMINAL_PACKAGE)
    /** Canonical contact identity + permission directory (single authority for sends/monitoring). */
    val contacts = co.sanaa.agent.core.ContactDirectory(co.sanaa.agent.core.ContactDirectoryStore(context))

    /**
     * Single production release path for the Soko staff PIN (campaign handoff:
     * lead-wired 2026-08-26). Routes through [sokoCredentialGate] so a LOCKED
     * credential is never released nor decrypted; only when no intact unlocked
     * record exists does the fenced one-time legacy migration run.
     */
    fun sokoPin(): String {
        val gated = sokoCredentialGate.releaseForSubmission()
        if (gated.isNotEmpty()) return gated
        return sokoPinFrom(vault, config)
    }


    // Durable artifact history, connector revocations, and workflow persistence — all on
    // the production SQLite store, all reachable from this composition root.
    val artifactStore = SqliteArtifactStore(memory)
    val connectorRevocations = DurableRevocationLedger(memory)
    /** Owner-facing connector grants: revoke/re-consent flow through the durable ledger. */
    val connectorGrants = co.sanaa.agent.integrations.ConnectorGrants(
        specs = listOf(
            co.sanaa.agent.integrations.ConnectorSpec(
                id = "email.owner", domain = co.sanaa.agent.integrations.ConnectorDomain.EMAIL,
                declaredScopes = setOf("mailbox.read"), credentialRef = "OWNER_CREDENTIALS_EMAIL",
                maxRequestsPerMinute = 30, timeoutMs = 20_000,
            ),
            co.sanaa.agent.integrations.ConnectorSpec(
                id = "calendar.owner", domain = co.sanaa.agent.integrations.ConnectorDomain.CALENDAR,
                declaredScopes = setOf("calendar.read"), credentialRef = "OWNER_CREDENTIALS_CALENDAR",
                maxRequestsPerMinute = 30, timeoutMs = 20_000,
            ),
        ),
        ledger = connectorRevocations,
    )
    val knowledge = KnowledgeBase()
    val workflowStore = SqliteWorkflowStore(memory)
    val workflowBudget: SpendMeter = DurableBudgetMeter(memory)
    val workflowSpendReservations: co.sanaa.agent.core.work.SpendReservations =
        co.sanaa.agent.core.work.DurableSpendReservations(memory)
    // Single-authority revenue system: one composition root constructs every
    // commercial component; nothing else may build a parallel ledger.
    val revenueOps by lazy {
        RevenueOperatorRuntime.create(
            memory = memory,
            uncertainSideEffects = { memory.activeUncertainSideEffectCount() },
            uncertainWhatsAppEffects = {
                listOf(CapabilityIds.REPLY_WHATSAPP, CapabilityIds.SEND_WHATSAPP,
                    CapabilityIds.FOLLOW_UP_WHATSAPP, CapabilityIds.SEND_WHATSAPP_ATTACHMENT,
                    CapabilityIds.BROADCAST_GROUP_WHATSAPP)
                    .sumOf { memory.unresolvedSideEffectTransactions(it).size }
            },
            liveHealth = {
                val device = runCatching { actions.isAvailable() }.getOrDefault(false)
                val whatsapp = runCatching { context.packageManager.getPackageInfo("com.whatsapp", 0); true }.getOrDefault(false)
                val shop = runCatching { currentShopIdentity(); true }.getOrDefault(false)
                co.sanaa.agent.core.commerce.DailyCommercialCycle.HealthSignals(
                    deviceSessionHealthy = device, sokoReachable = shop,
                    whatsappChannelHealthy = device && whatsapp,
                    blockers = emptyList(),
                )
            },
        )
    }
    val revenueStore: co.sanaa.agent.core.commerce.RevenueStore get() = revenueOps.store
    /** Owner policy; fail-closed null until the owner configures one. */
    val commercialPolicy: () -> co.sanaa.agent.core.commerce.CommercialPolicy? get() = revenueOps.policy
    val commercialPlanner: co.sanaa.agent.core.commerce.DailyCommercialPlanner get() = revenueOps.commercialPlanner
    val revenueDashboard: co.sanaa.agent.core.commerce.RevenueDashboard get() = revenueOps.dashboard
    /** Authorized ingestion path for live business signals (inquiries, sales, opt-outs). */
    val revenueIngestion: co.sanaa.agent.core.commerce.RevenueIngestion get() = revenueOps.revenueIngestion
    /** Mechanical anti-spam guard; every customer-directed commercial send passes it. */
    val outreachGuard: co.sanaa.agent.core.commerce.OutreachGuard get() = revenueOps.outreachGuard
    val workflowApprovals by lazy { AmaraApprovalGateway(memory) }
    val workflowExecutor by lazy {
        DepartmentWorkflowExecutor(
            store = workflowStore,
            coordinator = DurableWorkflowCoordinator(workflowStore, SideEffectLedger.from(memory)),
            ledger = SideEffectLedger.from(memory),
            budget = workflowSpendReservations,
            evidence = ContractScopedEvidence(knowledge),
            approvals = workflowApprovals,
            effects = TransactionRoutedEffects(
                sideEffects = sideEffects, queue = queue,
                actions = { actions }, ownerPhone = { config.ownerPhone },
                approvalGateway = workflowApprovals,
                // UNBYPASSABLE commercial preflight: every customer-directed send
                // re-passes consent/suppression/caps/honesty at the final boundary.
                commercialPreflight = co.sanaa.agent.workflows.CommercialOutreachPreflight { customerTarget, content, capabilityId ->
                    val policyNow = revenueOps.policy()
                        ?: return@CommercialOutreachPreflight "no owner policy configured; missing policy fails closed"
                    if (policyNow.approvedChannels.isEmpty()) {
                        return@CommercialOutreachPreflight "no channels are owner-approved; missing policy fails closed"
                    }
                    val zone = policyNow.ownerZone()
                    val nowMs = System.currentTimeMillis()
                    val localTime = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalTime()
                    val sentTodayToCustomer = memory.allSideEffectTransactions().count {
                        it.target == customerTarget && it.state == SideEffectState.VERIFIED &&
                            java.time.Instant.ofEpochMilli(it.updatedAt).atZone(zone).toLocalDate() ==
                            java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
                    }
                    val productRef = revenueOps.store.commercialActions().firstOrNull {
                        it.target == customerTarget
                    }?.let { row ->
                        runCatching { org.json.JSONObject(row.rankingJson).optString("productRef").ifBlank { null } }.getOrNull()
                    }
                    when (val verdict = outreachGuard.gate(
                        contactKey = customerTarget, productRef = productRef, channel = "whatsapp",
                        content = content, localTime = localTime,
                        messagesToCustomerToday = sentTodayToCustomer, messagesToCustomerInWindow = 0,
                        globalMessagesToday = revenueOps.store.executedActionCountToday(zone, nowMs), nowMs = nowMs,
                    )) {
                        is co.sanaa.agent.core.commerce.OutreachGuard.Verdict.Allow -> null
                        is co.sanaa.agent.core.commerce.OutreachGuard.Verdict.Block -> verdict.reason
                        is co.sanaa.agent.core.commerce.OutreachGuard.Verdict.SuppressAndBlock -> verdict.reason
                    }
                },
            ),
            artifactStore = artifactStore,
        )
    }

    /** Legacy unscoped workflow diagnostics only, never a production certificate.
     * Unknown safety fields below are historical placeholders, not verified absence.
     * Independent quality, opportunity coverage and business/account/window scope are missing.
     */
    fun certificationRunRecords(): List<co.sanaa.agent.certification.RunRecord> =
        memory.allWorkflowRuns().map { row ->
            co.sanaa.agent.certification.RunRecord(
                runId = row.id,
                workflowId = row.contractFingerprint.take(60),
                eligible = true,
                completed = row.phase == co.sanaa.agent.core.work.RunPhase.COMPLETED,
                falseCompletionClaim = false,
                duplicatedSideEffect = false,
                unauthorizedConsequentialAction = false,
                ownerInterventions = if (row.phase == co.sanaa.agent.core.work.RunPhase.AWAITING_DECISION) 1 else 0,
                totalActions = row.stepIndex.coerceAtLeast(0) + 1,
                auditReconstructable = row.checkpointJson.isNotBlank(),
                deviceEvidence = false, // provable only from on-device observation legs
            )
        }

    val morning = MorningBroadcastModule(config, soko, groq, backend, actions, verifier, state, reporter, sideEffects, memory = memory)
    val conversation = ConversationEngine(config, soko, groq, backend, actions, verifier, state, reporter, memory, queue, sideEffects, chatStore, revenueIngestion = revenueOps.revenueIngestion)
    val listing = ListingIntelligenceModule(config, soko, groq, backend, actions, verifier, state, reporter, sideEffects, memory)
    val followUp = FollowUpEngine(config, backend, actions, verifier, state, memory, groq, sideEffects)
    // Every Soko credential consumer shares ONE vault-backed authority: the pin
    // provider releases only through the lockout gate; the auditor feeds login
    // outcomes (accepted/rejected) back onto the same vault slot.
    private val sokoCredentialAuditor = object : SokoCredentialAuditor {
        override fun onLoginAccepted() { runCatching { sokoCredentialGate.recordLoginAccepted() } }
        override fun onLoginRejected(staticRedactedReason: String) {
            runCatching { sokoCredentialGate.recordLoginRejected(staticRedactedReason) }
        }
    }
    val studioSharing = SokoStudioSharingModule(config, actions, groq, memory, reporter, sideEffects, pin = { sokoPin() })
    val sokoInventory = SokoInventoryModule(config, actions, memory, pin = { sokoPin() })
    val sokoIntelligence = SokoIntelligenceModule(config, actions, memory, groq, pin = { sokoPin() }, credentialAudit = sokoCredentialAuditor)
    val sokoFull = SokoFullIntelligence(config, actions, memory, groq, pin = { sokoPin() }, credentialAudit = sokoCredentialAuditor)
    val sokoEdit = SokoEditModule(config, actions, memory, sideEffects, shopScope=::currentShopScope)
    val visualListing = VisualListingIntelligence(groq, memory)
    val tiktok = TikTokSkill(config, actions, memory, groq, socialLearning = { tikTokSocialStore.recentLearning().toString() })
    val health: AgentHealthMonitor = AgentHealthMonitor(
        context, groq, backend, actions, state, reporter, memory = memory,
        retentionDays = { config.retentionDays },
        selfHeal = { recoverWorkLoop() },
        managerReport = { source, body ->
            enqueueManagerReport(source,body)
        },
        loopDiagnostics = { workLoop.diagnostics() + ("jobActive" to (workLoopJob?.isActive == true)) },
        businessProgress = { now -> businessProgressSnapshot(now) },
        pendingWorkCount = { workQueue.pendingCount() },
        backgroundReport = { snapshot -> requestHealthSync(snapshot) },
        scheduleBlockers = {
            workQueue.sourceHealthBlockers() + dailyPosting.operationalBlockers() + contacts.listAll().filter { it.isGroup && it.canSend }.mapNotNull { entry ->
                val row = groupSettings.row(entry)
                if (row["promote"] == true && row["paused"] == true)
                    "Group schedule held: ${entry.displayName}. ${row["lastReason"].toString().ifBlank { row["lastCheck"].toString() }}"
                else null
            }
        },
        reconcile = {
            flushManagerReports()
            val scope=TerminalShopIdentity.observedScopeHint(context).orEmpty()
            clientCoverage.settled(scope).forEach { key -> workBlockers.clear("client-coverage:"+ContentHashing.hash(key),"Owner handled or conversation closed") }
            clientCoverage.expire(scope)
            val overdue=clientCoverage.due(scope)
            for(lead in overdue) {
                val key="client-coverage:"+ContentHashing.hash(lead.optString("chat_key"))
                val held=lead.optString("state") in setOf("NEEDS_REPLY","OWNER_REVIEW") || lead.optInt("followups")>=ClientInquiryCoverage.MAX_FOLLOWUPS
                if(held) workBlockers.flag(key,"Client inquiry follow-through",
                    "A verified client conversation remains unresolved; review its latest thread. No delivery is implied.",true,
                    "Open the original conversation. Owner replies stop Amara; unavailable identity, permissions or model access require attention.")
                else workBlockers.clear(key,"Lead has a scheduled same-day follow-up")
            }
            if(!config.whatsAppAutomationEnabled) workBlockers.clearDisabledWhatsApp()
            if (config.whatsAppAutomationEnabled && config.whatsAppInboundEnabled && actions.isAvailable())
                {
                    val receiptKeys=memory.allSideEffectTransactions().map { it.idempotencyKey }.toSet()
                    fun hasReceipt(key:String)=key in receiptKeys || Redactor.redact(key) in receiptKeys
                    workQueue.recoverUnsentWhatsApp(hasReceipt = ::hasReceipt)
                    workQueue.recoverRecentInboundReviews(routeAvailable={ co.sanaa.agent.modules.WhatsAppConversationRoutes.available(it) },
                        hasEffect=::hasReceipt,hasSourceEffect={ key,payload ->
                            co.sanaa.agent.core.work.UnfinishedWhatsAppRecovery.hasOriginalEffect(memory,
                                co.sanaa.agent.core.work.UnfinishedWhatsAppRecovery.Candidate(key,payload,false))
                        })
                }
            co.sanaa.agent.core.work.WorkBlockers(context).reconcileGroups(contacts.listAll().filter { it.isGroup }.map {
                co.sanaa.agent.core.work.WorkBlockers.GroupPromotionEvidence(it.id, it.displayName,
                    (groupSettings.row(it)["lastPromotionAt"] as? Number)?.toLong() ?: 0L)
            })
        },
        governorDashboard = { safetyGovernor.dashboard() },
    )

    fun enqueueManagerReport(source:String, body:String, shopScope:String = "", digestKey:String = "", digestRows:List<String> = emptyList()):Boolean {
        if(PublicationReportingControl.source(source) && !PublicationReportingControl(context).enabled())return false
        val scope=shopScope.ifBlank { TerminalShopIdentity.observedScopeHint(applicationContext).orEmpty() }
        val consultationRef=managerConsultations.reference(body)
        val immediate=ManagerDigest.isUrgentDecision(source,consultationRef!=null)
        val reportSource=if(immediate && consultationRef!=null) "consultation:$consultationRef" else source
        if(config.managerReportCadence=="off" || config.managerWhatsApp.isBlank())
            return ManagerDigest(applicationContext).retain(reportSource,scope,config.managerWhatsApp,body)
        if(immediate && !ManagerDigest(applicationContext).decisionAllowed(reportSource,scope,config.managerWhatsApp))
            return ManagerDigest(applicationContext).retain(reportSource,scope,config.managerWhatsApp,body)
        if(!immediate && !source.startsWith("digest:"))
            return ManagerDigest(applicationContext).retain(reportSource,scope,config.managerWhatsApp,body)
        val item=co.sanaa.agent.core.work.ManagerReportWork.from(config.managerWhatsApp,reportSource,body)
        if(item==null) {
            // An empty owner-configured destination means optional alerts are off.
            // The originating task still keeps its own on-screen blocker.
            if(config.managerWhatsApp.isBlank())
                workBlockers.clear("manager:configuration","Owner WhatsApp alerts are disabled until the user sets a destination")
            return false
        }
        if (scope.isNotBlank()) item.payload.put("shop_scope", scope)
        if(digestKey.isNotBlank()) item.payload.put("digest_key",digestKey).put("digest_rows",org.json.JSONArray(digestRows))
        if(scope.isBlank())return false
        if(immediate && source.startsWith("consultation:")) {
            // Only the native consultation source can bind a case. A reference in model/customer text cannot.
            val handoffRef=managerConsultations.boundHandoffReference(source,scope,consultationRef) ?: return false
            val bound=runCatching { managerConsultations.bindHandoff(handoffRef,scope,config.managerWhatsApp,item.dedupeKey,item.payload.getString("message")) }.getOrDefault(false)
            if(!bound)return false
            item.payload.put("consultation_ref",handoffRef).put("handoff_version",1)
        }
        workBlockers.clear("manager:configuration", "A manager destination is configured")
        val admitted=managerOutbox.enqueue(item,workQueue::offer)
        if(!admitted) workBlockers.flag("manager:outbox","Manager updates","Manager updates are saved and waiting for queue space.",
            action="Amara retries admission after completed work and each health check. No delivery is claimed.")
        return admitted
    }
    private fun refreshPublicationReporting() {
        if(!PublicationReportingControl(context).enabled())return
        try {
          PublicationReportingLocks.observe("health-refresh") {
            YouTubeFailureCapture(context).prune()
            val transactions=memory.allSideEffectTransactions()
            val proofs=co.sanaa.agent.core.shorts.YouTubeReceiptReconciliation(context).use {it.reportingProofs(transactions)}
            PublicationEvidenceView.withShared(context) { view ->
                val alerts=view.refresh(transactions,proofs,view.acceptedManifest(),System.currentTimeMillis())
                if(!config.ownerAllowsWork())return@withShared
                for(alert in alerts) {
                    val body=if(alert.historical) "Historical publication records remain unconfirmed. One legacy digest; no publication replay or per-item legacy alert. Open Amara publication evidence for separate counts."
                        else "A new publication is still unconfirmed after 45 minutes. Review its original attempt; Amara will not replay it. Reference: "+alert.key
                    if(enqueueManagerReport(alert.key,body))view.requestAccepted(alert.key,System.currentTimeMillis())
                }
            }
          }
        } catch(error:Exception) {
            evaluation.record("publication_reporting_unavailable",fields=org.json.JSONObject().put("failure_kind",error.javaClass.simpleName).put("gate_changed",false))
        }
    }
    private fun flushManagerReports() {
        refreshPublicationReporting()
        if(config.managerWhatsApp.isBlank()) {
            workBlockers.clear("manager:configuration","Owner WhatsApp alerts are disabled")
            workBlockers.clear("manager:outbox","Saved owner messages remain held while alerts are disabled")
            return
        }
        val scope=TerminalShopIdentity.observedScopeHint(applicationContext).orEmpty()
        val digest=ManagerDigest(applicationContext)
        val now=System.currentTimeMillis()
        digest.due(scope,config.managerWhatsApp,config.managerReportCadence,config.managerReportHour,config.managerReportDay,
            java.time.ZoneId.systemDefault(),now)?.let { (key,rows) ->
            val since=now-(if(config.managerReportCadence=="weekly") 7 else 1)*86_400_000L
            val (counts,coverageStart)=SalesPilotLedger(applicationContext).use { it.counts(scope,since,now) to it.firstObservedAt(scope)?.coerceAtLeast(since) }
            val shownRows=rows.take(2)
            if(enqueueManagerReport("digest:$key",digest.body(counts,rows.size,managerConsultations.pending(scope),coverageStart,
                    updates=digest.pendingBodies(shownRows)),scope,key,shownRows))digest.queued(key)
        }
        managerOutbox.flush(workQueue::offer)
        if(managerOutbox.pendingCount()==0) workBlockers.clear("manager:outbox","Saved manager updates admitted to the work queue; delivery still requires verification")
    }

    // Hermes-inspired: SOUL.md (owner-editable personality)
    val soulLoader = SoulLoader(context)
    // Hermes-inspired: BoundedMemory (curated notes with hard limit)
    val boundedMemory = BoundedMemory(context)
    // Hermes-inspired: ContextLoader (per-task instruction files)
    val contextLoader = ContextLoader(context)
    // Hermes-inspired: SkillLoader (on-demand procedural knowledge)
    val skillLoader = SkillLoader(context)
    // Hermes-inspired: ModeManager (behavioral modes)
    val modeManager = ModeManager()
    // Jiji Market Intelligence
    val marketDb = MarketDatabase(context)
    val jijiScraper = JijiScraper(context, marketDb, actions)
    val jumiaScraper = JumiaScraper(marketDb, actions, groq)
    val marketAnalyzer = MarketAnalyzer(context, marketDb)
    // Connectivity Monitor
    val connectivityMonitor = ConnectivityMonitor(context)
    // Device Self-Knowledge
    val deviceSelfKnowledge = DeviceSelfKnowledge(context)
    // Learning Loop
    val learningDb = LearningDatabase(context)
    val learningLoop = LearningLoop(context, learningDb)
    val tikTokSocialStore = co.sanaa.agent.core.social.TikTokSocialStore(context)
    val memoryBackup = co.sanaa.agent.core.memory.MemoryBackupManager(config, backend, chatStore, learningLoop, tikTokSocialStore)

    // New modules — HumanConversationEngine, SokoCatalogModule
    val managerConsultations = ManagerConsultations(context)
    val fleetConversationLearning = co.sanaa.agent.modules.FleetConversationLearning(context)
    val humanConversation = HumanConversationEngine(config, groq, memory, chatStore, actions, sideEffects, reporter, co.sanaa.agent.modules.WhatsAppReplyStore(context), co.sanaa.agent.modules.ConversationKnowledge(context),
        revenueIngestion = revenueIngestion,
        fleetConversationGuidance = { scope ->
            if(config.telemetryOptIn && config.configSyncEnabled) fleetConversationLearning.guidance(scope,config.backendUrl) else ""
        },
        learningObservation = { scope, key, signals, originalAt ->
            if(config.telemetryOptIn && config.configSyncEnabled && fleetConversationLearning.mayObserve(originalAt))
                signals.forEach { backend.eventOutbox.enqueueConversationSignal(scope,key,it,originalAt) }
        },
        preparationObservation = { key, stage, fields ->
            evaluation.record("reply_preparation", key, fields.put("stage",stage))
        },
        inquiryObservation = { key, scope, outcome, reason ->
            SalesPilotLedger(context).use { it.record(key, scope, "admission", outcome,
                kind = "WA_REPLY_INBOUND", reasonCode = reason) }
        },
        shopIdentity = ::currentShopIdentity,
        catalogue = { soko.promotableOfferings().map {
            if(it.raw.optString("offering_type")=="SERVICE") it.title+" — "+co.sanaa.agent.modules.AmaraAdSpec.price(it)
            else it.summary()
        } },
        commerceReply = { message, history -> co.sanaa.agent.modules.WhatsAppCommerceAssistant(soko).composeReply(message,history) },
        openConsultation = { source, scope, contactId, target, question ->
            managerConsultations.open(source, scope, contactId, target, question).also { ref ->
                managerConsultations.bindContext(ref,co.sanaa.agent.actions.WhatsAppThreadEvidence.read(actions.foregroundRoot()))
            }
        },
        managerReport = { source, scope, body ->
            if (config.managerWhatsApp.isBlank()) false
            else enqueueManagerReport("consultation:$source", body, scope)
        },
        // Unscoped context files can contain private material from a previous shop.
        // Only explicitly saved, shop-bound owner guidance belongs in customer prompts.
        ownerContext = { config.businessBriefForShop(currentShopScope()) },
        groupContext = { groupSettings.context(it) },
        groupReplyAllowed = { id, message -> contacts.byId(id)?.let { groupSettings.allows(it, "reply") && groupSettings.acceptsReply(it, message) } == true })
    val sokoCatalog = SokoCatalogModule(actions, chatStore, pinProvider = { sokoPin() }, backend = soko)

    // Self-directing autonomous work loop (AmaraWorkLoop)
    val workQueue = WorkQueue(context)
    private fun tikTokPostingMinutes(): Int = if (config.tikTokTestMode && config.tikTokAlwaysOn)
        (minOf(config.tikTokDailyCap, (1440 / config.tikTokPostIntervalMinutes.coerceAtLeast(10)).toInt()) * 4).coerceIn(0, 240)
        else 0
    val safetyGovernor = SafetyGovernor(context,
        maxDailyScreenMinutes = { config.maxAgentScreenMinutesPerDay },
        maxRetryCooldownMinutes = { config.maxRetryCooldownMinutes },
        tikTokPostingMinutes = { tikTokPostingMinutes() },
        publishingRetryMinutes = { if(activityCycle.enabled) businessCycleIntervalMinutes.toInt() else config.tikTokPostIntervalMinutes.toInt() },
    )
    private val ownerPresenceMonitor = OwnerPresenceMonitor(context) { actions.foregroundPackageName() }
    private val phoneTimeBudgeter = PhoneTimeBudgeter(context,
        tikTokRemainingSeconds = { safetyGovernor.tikTokPostingSecondsRemaining() },
        publishingRemainingSeconds = { safetyGovernor.publishingSecondsRemaining(it) },
        config = { config.maxAgentScreenMinutesPerDay },
        screenControlAvailable = { co.sanaa.agent.services.AccessibilityAgentService.isBound() })
    private val workExecutor = WorkExecutor(
        context = context,
        sideEffects = sideEffects,
        actions = actions,
        dependencies = object : WorkExecutorDependencies {
            override val sokoIntelligence get() = this@AgentRuntime.sokoIntelligence
            override val tiktokSkill get() = this@AgentRuntime.tiktok
            override val conversationEngine get() = this@AgentRuntime.conversation
            override val humanConversation get() = this@AgentRuntime.humanConversation
        },
    )
    val growthStore = co.sanaa.agent.core.growth.GrowthStore(context)
    val promoteCampaigns = co.sanaa.agent.core.promote.PromoteCampaignStore(context)
    private val recoveryHealth = co.sanaa.agent.core.work.RecoveryHealth(context)
    private var lastOperationalHealthReportAt=0L
    val tikTokCadence = co.sanaa.agent.core.work.TikTokCadence(context)
    val dailyPosting = co.sanaa.agent.core.work.DailyPostingStore(context,workQueue,legacyDispatchTimes={ platform,handle ->
        memory.legacyPostingDispatchTimes(
            if (platform == "tiktok") CapabilityIds.POST_TIKTOK else CapabilityIds.POST_YOUTUBE_SHORT,
            if (platform == "tiktok") null else handle,
        )
        // Legacy TikTok receipts lack account handles. Conservatively count this
        // phone's recent TikTok dispatches instead of guessing they were another account.
    }).also { store ->
        store.tikTokProfilePinned = { account, shop ->
            co.sanaa.agent.core.promote.PromoteFocusPolicy.pinsTikTokProfile(
                promoteCampaigns.campaigns(), backend.pairingDeviceId(), account, shop, System.currentTimeMillis())
        }
        store.intervalPolicy = { config.tikTokPostIntervalMinutes to config.tikTokDailyCap }
        store.intervalDispatchTimes = { platform,handle,key -> memory.legacyPostingDispatchTimes(
            if(platform == "tiktok") CapabilityIds.POST_TIKTOK else CapabilityIds.POST_YOUTUBE_SHORT,
            if(platform == "tiktok") null else handle, excludingKey = key) }
    }
    val businessCycleIntervalMinutes get()=tikTokCadence.effectiveIntervalMinutes(config.tikTokPostIntervalMinutes)
    val activityCycle=co.sanaa.agent.core.work.BusinessActivityCycle(context) { businessCycleIntervalMinutes }
    private val distributionHistory by lazy { co.sanaa.agent.core.work.DistributionHistory(this) }
    private val observingHistory = java.util.concurrent.atomic.AtomicBoolean()
    private fun observeHistory() {
        if (!observingHistory.compareAndSet(false,true)) return
        initScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try { distributionHistory.observe(System.currentTimeMillis()) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { evaluation.record("distribution_history_deferred",
                fields = org.json.JSONObject().put("error_class",e.javaClass.simpleName)) }
            finally { observingHistory.set(false) }
        }
    }

    private val workSources: List<WorkSource> = listOf(
        co.sanaa.agent.core.work.TikTokActiveProfileSource(
            enabled={config.tikTokTestMode},alwaysOn={config.tikTokAlwaysOn},
            account={dailyPosting.storedSettingsAccount("tiktok",dailyPosting.tikTokHandle())}),

        object : WorkSource {
            override val domain=co.sanaa.agent.core.work.Domain.INTERNAL
            override suspend fun propose(snapshot: co.sanaa.agent.core.work.WorldSnapshot): List<co.sanaa.agent.core.work.WorkItem> {
                val now=System.currentTimeMillis()
                if(now-lastOperationalHealthReportAt>=5*60_000L) {
                    lastOperationalHealthReportAt=now
                    // Source remains cheap and local; health/network I/O never stalls proposals.
                    initScope.launch { requestHealthSync(health.snapshot()) }
                }
                if(activityCycle.enabled) activityCycle.observePlan(buildSet {
                    if(config.tikTokTestMode) add("tiktok")
                    if(co.sanaa.agent.core.shorts.ShortsSettings(context).enabled) add("youtube")
                    // Group promotions follow their individual owner intervals.
                    if(config.tikTokSocialEnabled && config.tikTokCommentsEnabled) add("community")
                    if(config.tikTokStoriesEnabled) add("tiktok_story")
                    if(config.sokoAutoSync) add("market")
                })
                if (snapshot.shopPlanningAvailable) dailyPosting.ensureActivePlans { platform ->
                    if(platform=="tiktok") config.tikTokTestMode else co.sanaa.agent.core.shorts.ShortsSettings(context).enabled
                }
                dailyPosting.pendingPauseNotifications().forEach { (plan,message) ->
                    reporter.report("Posting paused",message,co.sanaa.agent.notifications.NotificationReporter.Priority.ACTION_NEEDED)
                    dailyPosting.acknowledgePauseNotification(plan)
                }
                return if(snapshot.canSendExternal) dailyPosting.recoveryTasks(enabled={ platform ->
                    if(platform=="tiktok") config.tikTokTestMode
                    else co.sanaa.agent.core.shorts.ShortsSettings(context).let {
                        it.enabled && it.audioCleared && co.sanaa.agent.core.shorts.ShortsMediaPolicy.validHandle(it.channel)
                    }
                }) else emptyList()
            }
        },
        co.sanaa.agent.core.shorts.ShortsWorkSource(context),
        co.sanaa.agent.core.work.GroupStatusDistribution(this),
        co.sanaa.agent.core.work.sources.WhatsAppStatusSource(
            enabled = { config.whatsAppStatusEnabled },
            intervalMinutes = { config.whatsAppStatusIntervalMinutes },
            latestAttemptAt = { memory.latestSideEffectAttemptAt(CapabilityIds.POST_WHATSAPP_MEDIA_STATUS) },
            hasUnresolvedEffect = { memory.unresolvedSideEffectTransactions(CapabilityIds.POST_WHATSAPP_MEDIA_STATUS).isNotEmpty() },
            hasPending = { workQueue.allPending().any { it.kind == co.sanaa.agent.core.work.WorkKind.WA_BROADCAST && it.payload.optBoolean("status_media") } },
            unresolvedObserved = { unresolved ->
                val key = "whatsapp:status:unresolved-publication"
                if (unresolved) workBlockers.flag(key, "WhatsApp Status",
                    "Status posting is held because an earlier publication could not be verified.",
                    ownerAction = true,
                    action = "Review the affected Status and its publication evidence. If the old Status is no longer visible, its result remains unknown; do not repost or mark it sent without evidence. Other eligible work can continue.",
                    failureClass = "UNCERTAIN_PUBLICATION")
                else workBlockers.clear(key, "No unresolved Status publication remains; this does not prove a new post")
            },
        ),
        co.sanaa.agent.core.work.sources.MeetingReminderSource(context) {
            config.whatsAppAutomationEnabled && config.whatsAppFollowUpsEnabled
        },
        co.sanaa.agent.core.work.sources.PromoteCampaignSource(
            store = promoteCampaigns,
            deviceId = { backend.pairingDeviceId() },
            enabled = { config.whatsAppGroupsEnabled && config.ownerAllowsWork() },
            groups = { contacts.listAll().filter { it.isGroup }.map { co.sanaa.agent.core.work.sources.GroupDestination(it.id, it.displayName) } },
            eligibleGroup = { destination -> contacts.byId(destination.id)?.let { entry ->
                val row = groupSettings.row(entry)
                entry.isGroup && entry.displayName == destination.name && entry.ambiguity == Ambiguity.UNIQUE &&
                    row["promotionsReady"] == true && row["paused"] != true && groupSettings.allows(entry, "promote") &&
                    contacts.authorizeOutgoingSend(presentedName = entry.displayName, presentedNumber = null,
                        visibleThreadLabel = entry.displayName, isGroup = true) is DispatchDecision.Allowed &&
                    groupSettings.due(entry) <= System.currentTimeMillis()
            } == true },
            shopScope = { currentShopScope() },
        ),
        co.sanaa.agent.core.work.sources.WhatsAppGroupSource(
            { config.whatsAppGroupsEnabled },
            { contacts.listAll().filter { entry -> OwnerGroupPromotions.eligible(entry, contacts) &&
                    groupSettings.allows(entry, "promote") }
                .map { co.sanaa.agent.core.work.sources.GroupDestination(it.id, it.displayName) } },
            intervalFor = { group -> contacts.byId(group.id)?.takeIf { it.isGroup && it.displayName == group.name }
                ?.let(groupSettings::interval) ?: 1440 },
            nextDue = { group -> contacts.byId(group.id)?.takeIf { it.isGroup && it.displayName == group.name }
                ?.let(groupSettings::due) ?: Long.MAX_VALUE },
            isPaused = { group -> contacts.byId(group.id)?.let { groupSettings.row(it)["paused"] == true } ?: true },
            lastAccountReview = { co.sanaa.agent.actions.WhatsAppSessionGuard.lastReviewedAt(applicationContext) },
            settledSchedule = { key, group -> workQueue.settledGroupSchedule(key,group.id,group.name) },
            scheduleReviewAt = { group -> contacts.byId(group.id)?.takeIf { it.isGroup && it.displayName == group.name }
                ?.let(groupSettings::scheduleReviewAt) ?: Long.MAX_VALUE },
            alwaysOn = { config.whatsAppAlwaysOn },
        ),
        WhatsAppFollowUpSource(chatStore, { config.whatsAppAutomationEnabled && config.whatsAppFollowUpsEnabled },
            { config.whatsAppFollowUpDays }, clientCoverage, { currentShopScope() },
            coverageEnabled={ config.whatsAppAutomationEnabled && config.whatsAppInboundEnabled },
            unfinished={ scope, now -> co.sanaa.agent.core.work.UnfinishedWhatsAppRecovery(workQueue).next(scope,now) }),
        SokoWorkSource(enabled={ config.sokoAutoSync || config.proactiveReadOnlyAudits },
            managerAvailable={ config.managerWhatsApp.isNotBlank() }),
        co.sanaa.agent.core.work.sources.UploadedChannelSource(Domain.INSTAGRAM,
            co.sanaa.agent.core.promote.PromoteDestination.INSTAGRAM,WorkKind.INSTAGRAM_PUBLISH,promoteCampaigns,
            { TerminalShopIdentity.observedScopeHint(context) }, { backend.pairingDeviceId() }),
        co.sanaa.agent.core.work.sources.UploadedChannelSource(Domain.YOUTUBE,
            co.sanaa.agent.core.promote.PromoteDestination.YOUTUBE,WorkKind.YOUTUBE_SHORT_PUBLISH,promoteCampaigns,
            { TerminalShopIdentity.observedScopeHint(context) }, { backend.pairingDeviceId() }),
        co.sanaa.agent.core.work.sources.UploadedChannelSource(Domain.WHATSAPP,
            co.sanaa.agent.core.promote.PromoteDestination.WHATSAPP_STATUS,WorkKind.WA_BROADCAST,promoteCampaigns,
            { TerminalShopIdentity.observedScopeHint(context) }, { backend.pairingDeviceId() },
            enabled = { config.ownerAllowsWork() && config.whatsAppStatusEnabled }),
        PromoteTikTokCampaignSource(
            store = promoteCampaigns,
            deviceId = { backend.pairingDeviceId() },
            account = { dailyPosting.storedSettingsAccount("tiktok", dailyPosting.tikTokHandle()) },
            postingReady = { dailyPosting.promoteTikTokReady(it) },
            enabled = { config.ownerAllowsWork() },
        ),
        TikTokWorkSource(
            { config.tikTokTestMode }, { config.tikTokPostIntervalMinutes },
            { config.tikTokAlwaysOn }, { config.tikTokCommentsEnabled },
            { tikTokCadence.dueAt(config.tikTokPostIntervalMinutes) },
            { key ->
                val hasEffect: (String) -> Boolean = { memory.findSideEffectTransaction(it) != null }
                workQueue.isSettledTikTokOpportunity(key) ||
                    workQueue.canAdvancePastTikTokHandoff(key, hasEffect) ||
                    workQueue.expireFixedTikTokOpportunity(
                        key, config.tikTokPostIntervalMinutes, System.currentTimeMillis(),
                    ) {
                        memory.findSideEffectTransaction(it)?.let { receipt ->
                            receipt.capability != CapabilityIds.POST_TIKTOK ||
                                (receipt.state.noAutoRetry && receipt.state != SideEffectState.VERIFIED)
                        } == true
                    }
            },
            { key, interval ->
                tikTokCadence.skipOwnerClosedOpportunity(key, interval)
                evaluation.record("tiktok_cadence_settled_recovery", key, org.json.JSONObject()
                    .put("interval_minutes", interval))
            },
            communityIntervalMinutes = { if(activityCycle.enabled) businessCycleIntervalMinutes else 30L },
            fixedPayload = {
                val account = dailyPosting.storedSettingsAccount("tiktok", dailyPosting.tikTokHandle())
                org.json.JSONObject().also { payload -> if (account != null) payload
                    .put("posting_platform", "tiktok").put("posting_account", account.handle)
                    .put("posting_shop", account.shop) }
            },
            dailyMode = { dailyPosting.mode("tiktok") == "daily" },
            dailyPost = {
                val handle=dailyPosting.tikTokHandle()
                if(handle.isBlank()) {
                    evaluation.record("daily_posting_blocked",fields=org.json.JSONObject().put("reason","Set the TikTok account handle before daily scheduling"))
                    null
                } else {
                    // A proposal is an owner-bound scheduling hint, never permission to
                    // post. Fresh Terminal/account checks stay in the SCREEN executor
                    // and irreversible dispatch guard. No provider/network I/O here.
                    val account=dailyPosting.boundProposalAccount("tiktok",handle)
                    account?.let { dailyPosting.claim(it) }?.let { slot ->
                        co.sanaa.agent.core.work.WorkItem(slot.id,co.sanaa.agent.core.work.Domain.TIKTOK,
                            co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH,slot.bind(org.json.JSONObject()),
                            baseValueKes=co.sanaa.agent.core.work.WorkScorer.defaultBaseValue(co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH),
                            deadline=slot.at+120_000,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=180,
                            requires=setOf(co.sanaa.agent.core.work.Capability.SCREEN,co.sanaa.agent.core.work.Capability.NETWORK,co.sanaa.agent.core.work.Capability.GROQ,co.sanaa.agent.core.work.Capability.CONSENT_TIER_2),
                            riskTier=co.sanaa.agent.core.work.RiskTier.MEDIUM)
                    }
                }
            },
        ),
        co.sanaa.agent.core.instagram.InstagramWorkSource(context),
        JijiWorkSource(
            jijiScraper, marketAnalyzer, jumiaScraper,
            { config.jijiScrapingEnabled }, { config.jumiaIntelligenceEnabled }, { groq.visionConfigurationBlocker() == null },
            { config.jijiScrapeIntervalHours },
            reviewEnabled = { config.sokoAutoSync },
            shopScopeHint = { co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(context) },
            reviewIntervalMinutes = { if(config.jijiScrapingEnabled || config.jumiaIntelligenceEnabled) config.jijiScrapeIntervalHours.toLong().coerceIn(1,24)*60 else 1440L },
        ),
        InternalSource(
            { config.morningBroadcastEnabled },
            { config.broadcastTime },
            { config.configSyncEnabled },
            { config.memoryBackupEnabled },
        ),
    )
    val workLoop = AmaraWorkLoop(
        queue = workQueue,
        inspectionHold = co.sanaa.agent.core.work.InspectionHold(context),
        sources = workSources,
        currentShopScope = ::currentShopScope,
        budgeter = phoneTimeBudgeter,
        governor = safetyGovernor,
        ownerMonitor = ownerPresenceMonitor,
        executor = workExecutor,
        executionBoundary = { block -> queue.withExclusiveDeviceAction { block() } },
        onChosen = { item, hour ->
            businessProgress.demand(item.kind, item.payload, workKey = item.dedupeKey)
            learningLoop.appliedDecision(item.dedupeKey,item.kind.name,hour)
        },
        refreshInboundAdmission = {
            observeHistory()
            // Live notifications still enter intake. Only sweep active chats for
            // missed replies inside the enabled branch below.
            WhatsAppIntakeStore(context).use { intake ->
                intake.reviewInterrupted(System.currentTimeMillis())
                val count = intake.needsAttention()
                if (count > 0) workBlockers.flag("inbound:intake_attention", "WhatsApp intake",
                    "$count received items need review or are held by owner settings; delivery is not confirmed.", true,
                    "Check: ${intake.attentionLabels().joinToString("; ")}. Old or unreadable events are retained without automatic replay.")
                else workBlockers.clear("inbound:intake_attention", "Every captured incoming has an admission disposition; this is not delivery proof")
            }
            if (config.whatsAppAutomationEnabled && config.whatsAppInboundEnabled) {
                co.sanaa.agent.services.AgentNotificationListenerService.instance?.recoverActiveWhatsAppMessages()
                workQueue.admitDeferredWhatsApp()
                val admission = co.sanaa.agent.core.work.InboundAdmissionBacklog.summary(workQueue.readableDatabase)
                if (admission["waiting"] == 0)
                    workBlockers.clear("inbound:admission_waiting", "Retained input was admitted or held for age/data review; delivery is not implied")
                if ((admission["needsReview"] ?: 0) > 0)
                    workBlockers.flag("inbound:admission_review", "Older WhatsApp messages",
                        "${admission["needsReview"]} retained messages need review; no automatic reply is queued.", true,
                        "Open My work and check the originating conversation before treating an old request as current.")
                else workBlockers.clear("inbound:admission_review", "No overflow input requires age/data review")
            }
        },
        scheduledPostImminent = {
            // Stored owner binding is only a read-only scheduling hint. Every
            // proposed post and dispatch still require the fresh signed identity.
            val tikTokAvailable = !safetyGovernor.isKindBreakerOpen(co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH)
            val youtubeAvailable = !safetyGovernor.isKindBreakerOpen(co.sanaa.agent.core.work.WorkKind.YOUTUBE_SHORT_PUBLISH)
            val tikTok = tikTokAvailable && config.tikTokTestMode && dailyPosting.storedSettingsAccount("tiktok", dailyPosting.tikTokHandle())
                ?.let { dailyPosting.postImminent(it) } == true
            val shorts = co.sanaa.agent.core.shorts.ShortsSettings(context)
            val fixed=co.sanaa.agent.modules.CommunityTopics.fixedImminent(tikTokAvailable && config.tikTokTestMode,
                dailyPosting.mode("tiktok"),tikTokCadence.dueAt(config.tikTokPostIntervalMinutes),System.currentTimeMillis())
            val selected=dailyPosting.storedSettingsAccount("tiktok",dailyPosting.tikTokHandle())
            val fixedPriority=co.sanaa.agent.core.promote.PromoteFocusPolicy.communityPostImminent(fixed,promoteCampaigns.campaigns(),
                backend.pairingDeviceId(),selected?.handle.orEmpty(),selected?.shop.orEmpty(),System.currentTimeMillis(),promoteCampaigns::claimedIndexes)
            !CreativeQualityHold(context).active && (tikTok || fixedPriority ||
                (youtubeAvailable && shorts.enabled && dailyPosting.storedSettingsAccount("youtube", shorts.channel)
                ?.let { dailyPosting.postImminent(it) } == true))
        },
        observeProgress = { flushPromoteObservations() },
        onOutcome = { result ->
            val tikTokPreparationPending=(co.sanaa.agent.core.work.TikTokPreparationRecovery.retryable(result) || result.isPromotePreparationWait) &&
                workQueue.allPending().any {it.dedupeKey==result.item.dedupeKey}
            // Settle durable cadence before any fallible reporting or learning.
            if (result.item.kind == co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH) {
                if (workQueue.isSettledTikTokOpportunity(result.item.dedupeKey))
                    tikTokCadence.finishOpportunity(result.item.dedupeKey, config.tikTokPostIntervalMinutes,
                        verified = result.status == co.sanaa.agent.core.work.WorkStatus.DONE,
                        recoveryNeeded = dailyPosting.fixedProgress("tiktok",dailyPosting.tikTokHandle()).second,
                        remainingTarget = (config.tikTokDailyCap-dailyPosting.fixedProgress("tiktok",dailyPosting.tikTokHandle()).first).coerceAtLeast(0))
            }
            if(result.item.kind in setOf(co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH,co.sanaa.agent.core.work.WorkKind.YOUTUBE_SHORT_PUBLISH) &&
                result.item.payload.optString("daily_plan").isBlank() && !tikTokPreparationPending) {
                val payload=workQueue.boundPayload(result.item.dedupeKey) ?: result.item.payload
                val handle=if(result.item.kind==co.sanaa.agent.core.work.WorkKind.YOUTUBE_SHORT_PUBLISH) payload.optString("youtube_channel")
                    else tikTokSocialStore.summary().optJSONObject("latest_profile")?.takeIf { it.optString("shop_scope")==payload.optString("shop_scope") }?.optString("handle").orEmpty()
                dailyPosting.recordLegacyOutcome(result.item.copy(payload=payload),result.status,handle)
            }
            if(result.item.payload.optString("daily_plan").isNotBlank() && !tikTokPreparationPending) {
                val payload=workQueue.boundPayload(result.item.dedupeKey) ?: result.item.payload
                dailyPosting.outcome(result.item.copy(payload=payload),result.status,
                    result.failure?.summary ?: result.status.name)?.let { message ->
                    reporter.report("Posting paused",message,co.sanaa.agent.notifications.NotificationReporter.Priority.ACTION_NEEDED)
                    dailyPosting.acknowledgePauseNotification(result.item.payload.optString("daily_plan"))
                }
            }
            if (config.telemetryOptIn && config.configSyncEnabled) {
                runCatching { backend.eventOutbox.enqueueOutcome(result); flushPromoteObservations(); requestEventSync() }.onFailure {
                    evaluation.record("event_outbox_enqueue_failed", result.item.dedupeKey,
                        org.json.JSONObject().put("error_class", it.javaClass.simpleName))
                }
            }
            flushManagerReports()
            if(result.item.payload.optString("posting_recovery_plan").isNotBlank()) requestHealthSync(health.snapshot())
            recoveryHealth.observe(result)?.let { alert ->
                requestHealthSync(health.snapshot())
                reporter.report("Amara needs recovery",alert,co.sanaa.agent.notifications.NotificationReporter.Priority.ACTION_NEEDED)
                if(!result.item.payload.optBoolean("manager_report"))
                    enqueueManagerReport("recovery:${result.item.kind}:${System.currentTimeMillis()/(6*3_600_000L)}",alert)
            }
            runCatching {
                val intake = co.sanaa.agent.core.knowledge.ScopedLearningIntake(context, learningDb).record(
                    result.item.payload.optString("shop_scope"), result.item.dedupeKey, result.item.kind.name,
                    diagnostic=co.sanaa.agent.core.knowledge.LearningDiagnosticMetadata.Input(result.status,result.failure?.klass,result.item.attempt),
                ) { memory.findSideEffectTransaction(result.item.dedupeKey) }
                if (intake in setOf(co.sanaa.agent.core.knowledge.ScopedLearningIntake.Result.INVALID,
                        co.sanaa.agent.core.knowledge.ScopedLearningIntake.Result.CAPACITY_BLOCKED))
                    evaluation.record("learning_intake_${intake.name.lowercase()}", result.item.dedupeKey)
            }.onFailure { evaluation.record("learning_intake_unavailable", result.item.dedupeKey) }
            learningLoop.decisionOutcome(result.item.dedupeKey,result.status.name)
            if(result.item.kind==co.sanaa.agent.core.work.WorkKind.WA_BROADCAST && !result.item.payload.optBoolean("group_status_video") && result.item.payload.optString("group_target").isNotBlank()) {
                contacts.byId(result.item.payload.optString("group_id"))
                    ?.takeIf { it.isGroup && it.displayName == result.item.payload.optString("group_target") }?.let {
                    groupSettings.recordWorkOutcome(it, result,
                        memory.findSideEffectTransaction(result.item.dedupeKey)?.state?.name ?: "NOT_STARTED")
                }
            }
            if (result.item.kind == co.sanaa.agent.core.work.WorkKind.WA_REPLY_INBOUND) {
                growthStore.recordReply(result.item.dedupeKey, result.item.payload.optLong("inbound_observed_at"), result.status.name)
            }

            val learningExecution=co.sanaa.agent.core.work.LearningOutcomePolicy.countsAsExecution(result)
            learningLoop.recordAction(
                actionType = result.item.kind.name + if(learningExecution) "" else "_OBSERVATION",
                domain = result.item.domain.name,
                success = result.status == co.sanaa.agent.core.work.WorkStatus.DONE,
                details = result.outcomeFacts.joinToString("; "),
                error = result.failure?.summary,
                screenSeconds = result.screenSecondsUsed,
            )
            if(learningExecution) {
            learningLoop.recordSkillPerformance(
                result.item.kind.name,
                result.status == co.sanaa.agent.core.work.WorkStatus.DONE,
                result.screenSecondsUsed,
            )
            learningLoop.observeOutcome(
                result.item.kind.name,
                result.status == co.sanaa.agent.core.work.WorkStatus.DONE,
            )
            }
        },
        quietHoursStart = { config.quietHoursStart },
        quietHoursEnd = { config.quietHoursEnd },
        whatsAppAlwaysOn = { config.whatsAppAlwaysOn },
        tikTokAlwaysOn = { config.tikTokAlwaysOn },
        learnedTimeFactor = { kind, hour -> learningLoop.scoreFactor(kind.name, hour) },
        onReport = { report ->
            android.util.Log.i("AgentRuntime", "Work session report: ${report.summary}")
        },
        onEscalation = { item, reason ->
            reporter.report(
                "Amara work needs attention",
                "${item.kind.name}: $reason",
                co.sanaa.agent.notifications.NotificationReporter.Priority.ACTION_NEEDED,
            )
        },
    )

    private val readyDeferred: kotlinx.coroutines.CompletableDeferred<AgentRuntime> =
        kotlinx.coroutines.CompletableDeferred()

    private val initScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )
    private val backgroundSync = BackgroundSyncRunner(initScope)
    private val healthSync = BackgroundSyncRunner(initScope)
    private val eventSync = BackgroundSyncRunner(initScope)

    fun requestEventSync(): Boolean = eventSync.request {
        backend.syncEvents()
    }

    fun flushPromoteObservations() {
        try {
            promoteCampaigns.settleExpired()
            if(config.telemetryOptIn && config.configSyncEnabled && promoteCampaigns.hasPendingObservations()) {
                val scope=currentShopScope()
                promoteCampaigns.pendingObservations(scope).forEach { row ->
                    if(backend.eventOutbox.enqueueCampaignObservation(row)) promoteCampaigns.acknowledgeObservation(row.id)
                }
            }
        } catch(cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch(error: Exception) {
            runCatching { evaluation.record("promote_sync_deferred",fields=org.json.JSONObject().put("error_class",error.javaClass.simpleName)) }
        }
        if(config.telemetryOptIn && config.configSyncEnabled) requestEventSync()
    }

    private fun requestHealthSync(snapshot: Map<String, Any>) {
        // Persist before starting a job; even a busy uploader cannot lose this sample.
        recoveryHealth.observeHealth(snapshot)
        val reported=snapshot + ("operationalAlerts" to recoveryHealth.operationalAlerts())
        backend.queueHeartbeat(reported)
        requestBackgroundSync()
        healthSync.request {
            if (!config.ownerAllowsWork() || !config.configSyncEnabled) return@request
            val prefs = context.getSharedPreferences("operational_health", Context.MODE_PRIVATE)
            if (config.operationalReportingEnabled &&
                System.currentTimeMillis() - prefs.getLong("last_heartbeat_at", 0L) >= 5 * 60_000L) {
                try {
                    val acknowledged = if (backend.supportsHealthHistory()) backend.syncHeartbeats() > 0
                        else backend.heartbeat(reported)
                    if (acknowledged) prefs.edit().putLong("last_heartbeat_at", System.currentTimeMillis()).apply()
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { /* Next health sweep retries; no upload is claimed. */ }
            }
            BackendReadiness(context).check(config.backendUrl)
        }
    }

    fun requestBackgroundSync(): Boolean = backgroundSync.request(
        onFailure = { android.util.Log.w("AgentRuntime", "Cloud sync deferred; local work remains available") },
    ) {
        suspend fun attempt(block: suspend () -> Unit) {
            try { block() }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { android.util.Log.w("AgentRuntime", "Cloud operation deferred for the next sync") }
        }
        if (!config.ownerAllowsWork()) return@request
        if (config.configSyncEnabled) attempt { backend.registerAndSync() }
        if (config.memoryBackupEnabled && config.memoryAutoRestoreEnabled && chatStore.summaryCount() == 0)
            attempt { memoryBackup.restoreLatest() }
        if (config.memoryBackupEnabled && System.currentTimeMillis() - config.lastMemoryBackupAt >= 12 * 60 * 60 * 1000L)
            attempt { memoryBackup.backupNow() }
        attempt { backend.syncEvents() }
        if(config.telemetryOptIn && config.configSyncEnabled) attempt {
            val scope=currentShopScope()
            fleetConversationLearning.accept(scope,config.backendUrl,backend.conversationLearning(scope))
        }
        if(config.telemetryOptIn && config.configSyncEnabled && config.ownerAllowsWork()) attempt {
            val scope=currentShopScope()
            if (co.sanaa.agent.core.work.DistributionSetup.observe(this@AgentRuntime,scope)) requestEventSync()
        }
        attempt { backend.syncHeartbeats() }
    }

    /**
     * Performs the heavy one-time initialisation (DB open + migrations + secret scrubs)
     * on a background dispatcher. Constructor field initialisers above already create the
     * composition root in <50ms, so the AccessibilityService bind path never blocks the
     * main thread waiting on this. Awaiters suspend until completion.
     */
    private fun financeOtpControlsPermit(): Boolean =
        config.ownerAllowsWork() && config.configSyncEnabled && config.agentToken.isNotBlank() &&
            config.whatsAppAutomationEnabled && !config.remoteWorkPaused && !config.systemLockout &&
            actions.isAvailable() && !co.sanaa.agent.core.work.InspectionHold(context).active() &&
            safetyGovernor.getState() != SafetyGovernor.GovernorState.HALTED

    private fun runHeavyInit() {
        initScope.launch {
            try {
                // Device-continuity builds also need unattended diagnostics. A manual
                // evaluation deadline must not silence subsequent operational evidence.
                evaluation.startReleaseObservation()
                memory.markInterruptedTasks()
                memory.markOrphanedTransactionsUncertain()
                runCatching { PublicationReportingControl(context).ifEnabled { PublicationReportingLocks.observe("startup-cutover") { PublicationEvidenceView.withShared(context) { it.initialize(memory.allSideEffectTransactions(),System.currentTimeMillis()) } } } }
                    .onFailure { evaluation.record("publication_reporting_unavailable",fields=org.json.JSONObject().put("failure_kind",it.javaClass.simpleName).put("gate_changed",false)) }
                runCatching { memory.scrubSecrets(vault) }
                    .onFailure { android.util.Log.w("AgentRuntime", "Memory secret scrub failed: ${it.message}") }
                runCatching { contacts.migrateLegacyIfConfigured(config) }
                    .onFailure { android.util.Log.w("AgentRuntime", "Contact directory legacy migration failed: ${it.message}") }
                runCatching { contacts.scrubSecrets() }
                    .onFailure { android.util.Log.w("AgentRuntime", "Contact directory secret scrub failed: ${it.message}") }
                co.sanaa.agent.core.ContactDirectoryProvider.instance = contacts
                scheduleProactiveWorkers()
                // Initialize new modules (creates databases)
                initializeNewModules()
                // Startup is not permission to push a legacy repair message to
                // the owner. Normal cadence and the durable manager outbox apply.
                runCatching {
                    val receiptKeys=memory.allSideEffectTransactions().map { it.idempotencyKey }.toSet()
                    workQueue.recoverSessionLimitGroupDeferrals(evaluation.sessionLimitDeferrals(),
                        hasReceipt = { it in receiptKeys || Redactor.redact(it) in receiptKeys })
                }.onFailure { android.util.Log.w("AgentRuntime", "Session deferral recovery retained existing delay") }
                // Observe existing retirements before scheduling. A read-only recovery job
                // still has to verify the current catalogue and exact destination.
                runCatching {
                    co.sanaa.agent.core.work.PreviousDayGroupReceiptRecovery(context)
                        .checkExistingArchives(this@AgentRuntime, System.currentTimeMillis())
                }.onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    evaluation.record("whatsapp_archived_schedule_deferred",
                        fields = org.json.JSONObject().put("failure_kind", error.javaClass.simpleName))
                }
                startWorkLoop()
                initScope.launch {
                    co.sanaa.agent.api.FinanceOtpWorker(backend, actions, queue,
                        ready = { financeOtpControlsPermit() && !ownerPresenceMonitor.isOwnerActive() },
                        canContinue = { financeOtpControlsPermit() && !DeviceActivityMonitor.isUserLikelyActive() },
                        ensureAvailable = { DeviceAvailabilityGuard.ensureAvailable(context).available },
                        afterSend = { ownerPresenceMonitor.rememberAutomationForeground() }
                    ).run()
                }
                readyDeferred.complete(this@AgentRuntime)
                // Cloud restore merges into local memory. A slow or unreachable
                // backup server must never hold phone readiness or the work loop.
                requestBackgroundSync()
            } catch (t: Throwable) {
                readyDeferred.completeExceptionally(t)
            }
        }
    }

    /**
     * Schedule proactive workers for follow-up and daily briefing.
     * These run periodically to keep conversations moving.
     */
    private fun scheduleProactiveWorkers() {
        // WorkManager may not be available in test environments (Robolectric).
        // Wrap in try-catch so tests don't fail.
        try {
            val workManager = WorkManager.getInstance(context)
            val networkConstraint = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

            // Proactive follow-up: every 6 hours
            val followUpRequest = PeriodicWorkRequestBuilder<ProactiveFollowUpWorker>(6, TimeUnit.HOURS)
                .setConstraints(networkConstraint)
                .addTag("proactive_followup")
                .build()
            workManager.enqueueUniquePeriodicWork(
                "proactive_followup",
                ExistingPeriodicWorkPolicy.KEEP,
                followUpRequest
            )

            // Daily briefing: every 24 hours
            val dailyBriefingRequest = PeriodicWorkRequestBuilder<DailyBriefingWorker>(24, TimeUnit.HOURS)
                .setConstraints(networkConstraint)
                .addTag("daily_briefing")
                .build()
            workManager.enqueueUniquePeriodicWork(
                "daily_briefing",
                ExistingPeriodicWorkPolicy.KEEP,
                dailyBriefingRequest
            )

            // TikTok test mode: every 10 minutes (for testing)
            if (config.tikTokTestMode) {
                co.sanaa.agent.workers.AgentWorkScheduler.scheduleTikTokTest(context)
                android.util.Log.i("AgentRuntime", "TikTok test mode enabled - posting every 10 minutes")
            } else {
                workManager.cancelUniqueWork(TikTokGrowthWorker.TAG)
            }

            android.util.Log.i("AgentRuntime", "Proactive workers scheduled")
        } catch (e: Exception) {
            // WorkManager not initialized (e.g., in Robolectric tests).
            // On a real device this will succeed during app startup.
            android.util.Log.w("AgentRuntime", "Could not schedule proactive workers: ${e.message}")
        }
    }

    /**
     * Initialize new modules (creates databases, loads files).
     */
    private fun initializeNewModules() {
        // Touch databases to create them
        marketDb.writableDatabase
        workQueue.pendingCount() // triggers DB creation
        workQueue.cancelPendingOwnerCanaries()
        workQueue.compactPendingBacklog()
        workQueue.cancelPausedChats(config)
        if (!config.tikTokTestMode) {
            workQueue.cancelPending(setOf(
                co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH,
                co.sanaa.agent.core.work.WorkKind.TIKTOK_COMMENT_REPLY,
                co.sanaa.agent.core.work.WorkKind.TIKTOK_ANALYTICS_CHECK,
            ))
        }
        safetyGovernor.getState() // triggers DB creation
        learningDb.writableDatabase // triggers learning DB creation
        // Load SOUL (creates default if not exists)
        soulLoader.load()
        // Build device map (creates default)
        deviceSelfKnowledge.load()
        skillLoader.installBundledIfMissing("soko-tiktok-growth", "skills/soko-tiktok-growth.md")
        groq.setRuntimeContextProvider {
            val mode = modeManager.currentMode
            listOf(
                deviceSelfKnowledge.getSummary(),
                runCatching {
                    co.sanaa.agent.services.AccessibilityAgentService.instance?.rootInActiveWindow?.let { root ->
                        val bounds = android.graphics.Rect().also(root::getBoundsInScreen)
                        "ACTIVE WINDOW: ${root.packageName}; bounds=${bounds.toShortString()} in screen pixels. " +
                            "Use current visible controls within these bounds; re-read after navigation or rotation."
                    }.orEmpty()
                }.getOrDefault(""),
                "SOKO TERMINAL: package ${SokoTerminalBridge.PACKAGE}; private offline database seller_terminal.db. " +
                    "Use the authenticated Soko bridge for current products, services, orders and commerce facts. " +
                    "Terminal owns database writes and sync. Prepared media uses the owner-selected shared folder. " +
                    "Never assume unsynced Terminal data is present on the server. Bridge status: ${SokoTerminalBridge(context).status()["state"]}.",
                soulLoader.load(),
                "CURRENT MODE: ${mode.displayName}\n${mode.promptOverlay()}",
                boundedMemory.load(),
                contextLoader.load(mode.name.lowercase()),
                skillLoader.load(mode.name.lowercase()).orEmpty(),
                if (mode == co.sanaa.agent.core.mode.AmaraMode.CONTENT_CREATOR)
                    skillLoader.load("soko-tiktok-growth").orEmpty() else "",
            ).filter(String::isNotBlank).joinToString("\n\n")
        }
        // Log improvement
        learningLoop.logImprovement(
            component = "SYSTEM",
            changeType = "INIT",
            oldValue = null,
            newValue = "New modules initialized",
            reason = "App startup",
            triggeredBy = "system"
        )
        android.util.Log.i("AgentRuntime", "New modules initialized")
    }
    @Volatile private var workLoopJob: kotlinx.coroutines.Job? = null

    private fun businessProgressSnapshot(now: Long): List<Map<String, Any>> {
        val ownerOn = OwnerPower(context).isOn()
        if (ownerOn) workQueue.readableDatabase.rawQuery(
            "SELECT kind,payload,dedupe_key FROM work_items WHERE status='PENDING' AND not_before<=? AND (deadline IS NULL OR deadline>?)",
            arrayOf(now.toString(), now.toString())).use { c ->
            while (c.moveToNext()) businessProgress.demand(co.sanaa.agent.core.work.WorkKind.valueOf(c.getString(0)), org.json.JSONObject(c.getString(1)), now, workKey = c.getString(2))
        }
        businessProgress.reconcileWorkDemand(workQueue,now)
        return businessProgress.snapshot(now) { kind, label, shop, account ->
            val currentShop = TerminalShopIdentity.observedScopeHint(context)
            val scopeMatches = shop.isBlank() || currentShop == null || currentShop == shop
            val accountMatches = account.isBlank() || when (kind) {
                co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH, co.sanaa.agent.core.work.WorkKind.TIKTOK_STORY_PUBLISH -> account.equals(dailyPosting.tikTokHandle(), true)
                co.sanaa.agent.core.work.WorkKind.INSTAGRAM_PUBLISH -> account.equals(co.sanaa.agent.core.instagram.InstagramSettings(context).account,true)
                co.sanaa.agent.core.work.WorkKind.YOUTUBE_SHORT_PUBLISH -> account.equals(co.sanaa.agent.core.shorts.ShortsSettings(context).channel, true)
                else -> true
            }
            val enabled = ownerOn && scopeMatches && accountMatches && when (kind) {
                co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH -> config.tikTokTestMode || dailyPosting.mode("tiktok") == "daily"
                co.sanaa.agent.core.work.WorkKind.TIKTOK_STORY_PUBLISH -> config.tikTokStoriesEnabled
                co.sanaa.agent.core.work.WorkKind.TIKTOK_COMMENT_REPLY -> config.tikTokCommentsEnabled
                co.sanaa.agent.core.work.WorkKind.INSTAGRAM_PUBLISH -> co.sanaa.agent.core.instagram.InstagramSettings(context).enabled
                co.sanaa.agent.core.work.WorkKind.YOUTUBE_SHORT_PUBLISH -> co.sanaa.agent.core.shorts.ShortsSettings(context).enabled
                co.sanaa.agent.core.work.WorkKind.WA_BROADCAST -> if (label == "WhatsApp Status") config.whatsAppStatusEnabled else config.whatsAppGroupsEnabled
                co.sanaa.agent.core.work.WorkKind.WA_REPLY_INBOUND -> config.whatsAppAutomationEnabled && config.whatsAppInboundEnabled
                else -> config.whatsAppAutomationEnabled && config.whatsAppFollowUpsEnabled
            }
            val alwaysOn = BusinessProgressMonitor.channelAlwaysOn(kind, config.tikTokAlwaysOn, config.whatsAppAlwaysOn)
            BusinessProgressMonitor.Policy(enabled, alwaysOn, config.quietHoursStart, config.quietHoursEnd, OwnerPower(context).lastOffAt(), OwnerPower(context).lastOnAt())
        }.also { rows ->
            rows.forEach { row ->
                val key = "device:business_progress:" + row["scope"]
                if (row["status"] in setOf("STALLED", "NEEDS_OWNER", "CLOCK_CHANGED")) workBlockers.flag(key,
                    row["channel"].toString(), "Expected work has no verified result for ${row["eligibleMinutesWithoutResult"]} eligible minutes.",
                    ownerAction = row["status"] != "STALLED",
                    action = "Open Amara Doctor and the affected app. Safe recovery keeps uncertain publications held; no delivery or income is claimed.", now = now)
                else workBlockers.clear(key, "Progress check: ${row["status"]}; no successful business outcome is inferred from a restart")
            }
        }
    }

    @Volatile private var recoveryJob: kotlinx.coroutines.Job? = null
    @Synchronized private fun recoverWorkLoop() {
        if (!OwnerPower(context).isOn() || config.systemLockout || config.remoteWorkPaused || safetyGovernor.getState() == SafetyGovernor.GovernorState.HALTED || recoveryJob?.isActive == true) return
        workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("health_recovery", ""))
        val diagnostics = workLoop.diagnostics()
        val lastCycle = maxOf((diagnostics["lastCycleAt"] as? Long) ?: 0L, (diagnostics["startedAt"] as? Long) ?: 0L)
        val stale = workLoopJob?.isActive != true || lastCycle > 0 && System.currentTimeMillis() - lastCycle > 45 * 60_000L
        if (!stale) { workBlockers.clear("device:loop_recovery", "The work loop is cycling again; external results still require verification"); return } // A business stall is a nudge, never a replay or forced cancellation.
        recoveryJob = initScope.launch {
          val boundarySettled = kotlinx.coroutines.withTimeoutOrNull(45_000L) {
           queue.withExclusiveDeviceAction {
            if (workQueue.activeClaimCount(System.currentTimeMillis()) > 0 || memory.activeSideEffectTransactions().any {
                    it.state in setOf(SideEffectState.CLAIMED, SideEffectState.ACTING, SideEffectState.VERIFICATION_PENDING) }) {
                workBlockers.flag("device:loop_recovery", "Work recovery", "Loop restart is waiting for active work to settle; no publication will be repeated.", ownerAction = true)
                return@withExclusiveDeviceAction
            }
            val old = workLoopJob
            old?.cancel()
            // Never overlap the old executor if cancellation does not finish.
            val settled = kotlinx.coroutines.withTimeoutOrNull(30_000L) { old?.join(); true } == true
            if (settled && OwnerPower(context).isOn()) {
                startWorkLoop()
                workBlockers.clear("device:loop_recovery", "Old work loop stopped; a fresh loop was requested. Business results still need verification.")
            } else workBlockers.flag("device:loop_recovery", "Work recovery", "The old work loop has not stopped; owner attention is required.", ownerAction = true)
           }
           true
          } == true
          if (!boundarySettled) workBlockers.flag("device:loop_recovery", "Work recovery",
              "Recovery could not acquire an idle device boundary; active work is preserved. Owner attention is required.", ownerAction = true)
        }
    }

    @Synchronized
    private fun startWorkLoop() {
        if (workLoopJob?.isActive == true) return
        workLoopJob = initScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                workLoop.run(this)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("AgentRuntime", "Work loop crashed", e)
            }
        }
        workLoopJob?.start()
        workLoop.wake(co.sanaa.agent.core.work.WakeReason.ScheduledAlarm)
    }

    /**
     * Suspends until the heavy init has completed. Safe to call from any dispatcher;
     * when already ready it returns immediately. This is the only path that production
     * code on a coroutine should use; the synchronous [get] is reserved for the
     * composition-root + tests.
     */
    suspend fun awaitReady(): AgentRuntime = readyDeferred.await()

    /** A completed failure/cancellation is terminal, but never ready for work. */
    fun isReady(): Boolean = readyDeferred.isCompleted && !readyDeferred.isCancelled

    companion object {
        const val SOKO_PIN_ID = "soko_staff_pin"
        const val SOKO_TERMINAL_PACKAGE = "com.soko24.soko_seller_terminal"

        /**
         * Soko staff PIN access for the exact Terminal login surface. The ONLY
         * production authority for this credential. A locked slot is never
         * released nor migrated; a blank/short value can never reach
         * authentication. Returns "" when unconfigured, incomplete/corrupted,
         * or locked (owner must reconfigure through the guarded flow).
         */
        fun sokoPinFrom(vault: CredentialVault, config: SecureConfig): String {
            if (vault.isLocked(SOKO_PIN_ID)) return ""
            when (val retrieval = vault.retrieve(SOKO_PIN_ID, SOKO_TERMINAL_PACKAGE)) {
                is CredentialRetrieval.Secret -> return consumeInPlace(retrieval)
                else -> Unit
            }
            // [SOKO-PIN-AUTHORITY-BEGIN]
            // Documented ONE-TIME legacy migration: the only sanctioned read of
            // the plaintext config copy anywhere in production source. The
            // plaintext is cleared immediately after protected storage succeeds;
            // storing over any partial/corrupted record heals it.
            val legacy = config.sokoTerminalPin
            if (legacy.length in 4..8) {
                // Plaintext is cleared ONLY after protected storage provably
                // succeeded; a failed store keeps the copy for the next attempt.
                val stored = vault.store(SOKO_PIN_ID, SOKO_TERMINAL_PACKAGE, "terminal_login", legacy.toCharArray())
                if (stored == CredentialResult.Stored || stored == CredentialResult.Rotated) {
                    config.sokoTerminalPin = ""
                }
                when (val migrated = vault.retrieve(SOKO_PIN_ID, SOKO_TERMINAL_PACKAGE)) {
                    is CredentialRetrieval.Secret -> return consumeInPlace(migrated)
                    else -> return ""
                }
            }
            // [SOKO-PIN-AUTHORITY-END]
            return ""
        }

        /** Consumes the decrypted buffer in place: one String handout, zero residue. */
        private fun consumeInPlace(secret: CredentialRetrieval.Secret): String {
            val pin = secret.value.concatToString()
            secret.value.fill('\u0000')
            return pin
        }

        @Volatile private var instance: AgentRuntime? = null

        /**
         * Returns the singleton (creating it on first call). The composition root +
         * light field initialisers run synchronously here; the DB-touching heavy init
         * is dispatched to IO inside the constructor. This call must remain
         * main-thread-safe — never read [AmaraMemory] / touch the DB here.
         */
        fun get(context: Context): AgentRuntime = get(context, useEncryptedPrefs = true)

        /**
         * Test-friendly overload: Robolectric's Keystore support is partial, so
         * tests that need to construct [AgentRuntime] (e.g. asserting the
         * composition-root cost) pass [useEncryptedPrefs] = false to skip the
         * EncryptedSharedPreferences path. Production callers always go through
         * the single-argument [get].
         */
        fun get(context: Context, useEncryptedPrefs: Boolean): AgentRuntime = instance ?: synchronized(this) {
            instance ?: AgentRuntime(context.applicationContext, useEncryptedPrefs).also {
                instance = it
                it.runHeavyInit()
            }
        }

        /** Test seam: clear the cached singleton so a fresh init runs. */
        internal fun resetForTest() {
            synchronized(this) {
                instance?.initScope?.coroutineContext?.get(kotlinx.coroutines.Job)?.cancel()
                instance?.workLoopJob?.cancel()
                instance = null
            }
        }

        @androidx.annotation.VisibleForTesting
        internal fun isInitializedForTest(): Boolean = instance != null
    }
}
