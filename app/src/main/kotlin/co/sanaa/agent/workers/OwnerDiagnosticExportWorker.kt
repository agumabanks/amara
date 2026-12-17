package co.sanaa.agent.workers

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.ExistingWorkPolicy
import androidx.work.workDataOf
import co.sanaa.agent.core.AgentRuntime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class DiagnosticExportKind { OBSERVATION, GROUPS }

/** Read-only export work must outlive the receiver without retaining its deadline. */
class OwnerDiagnosticExportWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val kind = DiagnosticExportKind.entries.firstOrNull { it.name == inputData.getString("kind") }
            ?: return Result.failure()
        return try {
            withContext(Dispatchers.IO) {
                when (kind) {
                    DiagnosticExportKind.OBSERVATION -> observation(inputData.getBoolean("include_surface", false),inputData.getString("reply_contact_hash"))
                    DiagnosticExportKind.GROUPS -> groups()
                }
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Read-only diagnostic export failed: ${error.javaClass.simpleName}")
            Result.failure()
        }
    }

    private suspend fun observation(includeSurface: Boolean,replyContactHash:String?) {
        val context = applicationContext
        val runtime = AgentRuntime.get(context).awaitReady()
        val shopCheck = org.json.JSONObject().put("signed",false)
        runCatching {
            val scope=runtime.currentShopScope()
            // Report agreement without exporting the shop, handles, grants or proof.
            fun checkAccount(platform:String,handle:String):String {
                val account=runtime.dailyPosting.storedSettingsAccount(platform, handle) ?: return "unbound"
                return if (account.shop == scope) "current" else "different"
            }
            shopCheck.put("signed",true)
                .put("tiktok",checkAccount("tiktok",runtime.dailyPosting.tikTokHandle()))
                .put("youtube",checkAccount("youtube",co.sanaa.agent.core.shorts.ShortsSettings(context).channel))
                .put("group_status_enrolled",co.sanaa.agent.core.work.GroupStatusEnrollment.enabled(context,scope))
                .put("selection_matches",co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(context)==scope)
            val now=System.currentTimeMillis()
            val entries=runtime.contacts.listAll()
            val samples=co.sanaa.agent.modules.ConversationLearningProfile.eligible(
                co.sanaa.agent.modules.ConversationLearningProfile.ownerTurns(runtime.chatStore,entries,scope,now),now)
            runtime.evaluation.record("conversation_learning_status",fields=org.json.JSONObject()
                .put("revision",co.sanaa.agent.modules.ConversationLearningProfile.REVISION)
                .put("verified_owner_sources",co.sanaa.agent.modules.ConversationLearningProfile.ownerSources(entries).size)
                .put("eligible_owner_messages",samples.size).put("owner_voice_ready",samples.size>=3)
                .put("fleet_sync_enabled",runtime.config.telemetryOptIn && runtime.config.configSyncEnabled)
                .put("raw_messages_shared",false).put("model_weights_trained",false))
        }
        runtime.evaluation.record("queue_inspection", fields = org.json.JSONObject()
            .put("reply_wait_evidence", co.sanaa.agent.core.WhatsAppIntakeStore(context).use { it.waitEvidence() })
            .put("reply_effect_audit", runtime.workQueue.replyEffectAudit { runtime.memory.findSideEffectTransaction(it) })
            .put("queue", runtime.workQueue.evaluationSnapshot())
            .put("ad_publishing_hold", co.sanaa.agent.core.CreativeQualityHold(context).active)
            .put("ad_publishing_hold_reason", if(co.sanaa.agent.core.CreativeQualityHold(context).active) co.sanaa.agent.core.CreativeQualityHold.REASON else "")
            .put("nightly_doctor", org.json.JSONObject(co.sanaa.agent.core.work.NightlyDoctorCleanup.diagnostics(context)))
            .put("business_cycle",org.json.JSONObject().put("enabled",runtime.activityCycle.enabled).put("interval_minutes",runtime.config.tikTokPostIntervalMinutes))
            .put("loop", org.json.JSONObject(runtime.workLoop.diagnostics())))
        co.sanaa.agent.core.WhatsAppIntakeStore(context).use { intake ->
            runtime.evaluation.record("whatsapp_reply_cases",fields=co.sanaa.agent.core.work.WhatsAppReplyCaseAudit.read(
                runtime.workQueue,intake,runtime.memory::findSideEffectTransaction,contactHashFilter=replyContactHash))
        }
        runtime.evaluation.record("model_failure_summary", fields = org.json.JSONObject()
            .put("failures", org.json.JSONArray().apply {
                runtime.memory.recentBrainFailures(20).forEach { row ->
                    put(org.json.JSONObject().put("at", row.createdAt).put("stage", row.stage)
                        .put("disposition", row.disposition).put("terminal_outcome", row.terminalOutcome)
                        .put("retryable", row.retryable).put("attempts", row.attemptCount))
                }
            }))
        runtime.evaluation.record("whatsapp_status_delivery_audit",fields=org.json.JSONObject().put("effects",org.json.JSONArray(
            runtime.memory.allSideEffectTransactions().filter {it.capability==co.sanaa.agent.core.CapabilityIds.POST_WHATSAPP_MEDIA_STATUS}
                .takeLast(40).map {effect ->
                    val p=runtime.workQueue.boundPayload(effect.idempotencyKey)
                    org.json.JSONObject().put("key_hash",co.sanaa.agent.core.ContentHashing.hash(effect.idempotencyKey))
                        .put("state",effect.state.name).put("created_at",effect.createdAt).put("updated_at",effect.updatedAt)
                        .put("payload_retained",p!=null).put("listing_bound",!p?.optString("listing_id").isNullOrBlank())
                        .put("owner_retired",co.sanaa.agent.core.OwnerBacklogArchive(context).contains(effect))
                })))
        runtime.evaluation.record("tiktok_sound_surface", fields = runtime.actions.tikTokSoundDiagnostics())
        // Optional native read: no UiAutomation registration or service suppression.
        if (includeSurface) {
            co.sanaa.agent.services.AccessibilityAgentService.instance?.refreshScreenObservation()
            val root = runtime.actions.foregroundRoot()
            if (root?.packageName?.toString() in setOf("co.sanaa.agent", "com.whatsapp", "com.zhiliaoapp.musically", "com.google.android.youtube", "com.instagram.android", "com.olx.ssa.ug", "com.jumia.android") &&
                co.sanaa.agent.core.ProtectedScreenClassifier.classify(runtime.actions.snapshot().visibleText) == null) {
                root?.let(runtime.actions::tikTokSoundFrame)?.let { frame ->
                    runtime.evaluation.record("native_surface_read", fields = org.json.JSONObject()
                        .put("package", frame.packageName).put("window_id", frame.windowId)
                        .put("nodes", org.json.JSONArray(frame.nodes.filter(frame::usable).map { node ->
                            org.json.JSONObject().put("id", node.id).put("text", node.text).put("description", node.description)
                                .put("class",node.className).put("package",node.packageName).put("path",node.path).put("parent",node.parent)
                                .put("left",node.bounds.left).put("top",node.bounds.top).put("right",node.bounds.right).put("bottom",node.bounds.bottom)
                                .put("clickable",node.clickable).put("editable",node.editable).put("selected",node.selected)
                        })))
                }
            }
        }
        val settings = co.sanaa.agent.core.AmaraSettings(context).getAll()
            .filterKeys { it !in setOf("managerWhatsApp", "publicAdWhatsApp") }
        val verifiedCounts = org.json.JSONObject()
        val uncertainCounts = org.json.JSONObject()
        runtime.memory.allSideEffectTransactions().groupBy { it.capability }.forEach { (capability, rows) ->
            verifiedCounts.put(capability, rows.count { it.state == co.sanaa.agent.core.SideEffectState.VERIFIED })
            uncertainCounts.put(capability, rows.count { it.state == co.sanaa.agent.core.SideEffectState.UNCERTAIN })
        }
        runtime.evaluation.record("module_readiness", fields = org.json.JSONObject()
            .put("current_shop",shopCheck)
            .put("settings", org.json.JSONObject(settings))
            .put("health", org.json.JSONObject(runtime.health.snapshot()))
            .put("model_credentials", org.json.JSONObject()
                .put("configured_count", runtime.groq.configuredKeyCount())
                .put("all_rejected", runtime.groq.replyCredentialsRejected())
                .put("reply_wait_ms", runtime.groq.replyCredentialWaitMs() ?: 0L)
                .put("capacity_headers", runtime.config.groqCapacityObservation()))
            .put("reply_ai",runtime.groq.whatsAppAiStatus().also {it.remove("available");it.remove("reserved")})
            .put("verified_by_capability", verifiedCounts).put("uncertain_by_capability", uncertainCounts)
            .put("community", runtime.tikTokSocialStore.summary()))
        co.sanaa.agent.core.shorts.ShortsQueue(context).use { queue ->
            val sources = org.json.JSONArray()
            runtime.memory.allSideEffectTransactions().filter {
                it.capability == co.sanaa.agent.core.CapabilityIds.POST_TIKTOK
            }.takeLast(30).forEach { receipt ->
                sources.put(org.json.JSONObject()
                    .put("source", co.sanaa.agent.core.ContentHashing.hash(receipt.idempotencyKey))
                    .put("state", receipt.state.name)
                    .put("retained", queue.sourcePayload(receipt.idempotencyKey) != null))
            }
            runtime.evaluation.record("shorts_source_diagnostics", fields = org.json.JSONObject()
                .put("sources", sources).put("queue", queue.summary())
                .put("next_source", queue.next()?.first?.let { co.sanaa.agent.core.ContentHashing.hash(it) }))
        }
        val file = runtime.evaluation.exportObservation()
        Log.i(TAG, "Observation export=${file?.absolutePath ?: "unavailable"}")
    }

    private suspend fun groups() {
        val context = applicationContext
        val runtime = AgentRuntime.get(context).awaitReady()
        val export = co.sanaa.agent.core.GroupDiagnosticExport()
        val groups = runtime.contacts.listAll().filter { it.isGroup }
        val accessibilityReady = co.sanaa.agent.services.AccessibilityAgentService.isBound()
        val whatsappVersion = runCatching { context.packageManager.getPackageInfo("com.whatsapp", 0).versionName }.getOrNull()
        val readiness = when {
            !runtime.config.whatsAppGroupsEnabled -> co.sanaa.agent.core.GroupDiagnosticExport.ReadinessState.FEATURE_OFF
            !accessibilityReady -> co.sanaa.agent.core.GroupDiagnosticExport.ReadinessState.ACCESSIBILITY_UNBOUND
            whatsappVersion == null -> co.sanaa.agent.core.GroupDiagnosticExport.ReadinessState.WHATSAPP_MISSING
            // Account and current UI readiness have not been observed by this export.
            else -> co.sanaa.agent.core.GroupDiagnosticExport.ReadinessState.UNKNOWN
        }
        val groupRequests = runtime.workQueue.groupPromotionRequests()
        val groupRecords = groups.take(co.sanaa.agent.core.GroupDiagnosticExport.MAX_GROUPS).map { entry ->
            val settings = runtime.groupSettings.row(entry)
            val reconciliation = co.sanaa.agent.core.GroupEffectReconciliation(context)
            val groupIdHash = co.sanaa.agent.core.ContentHashing.hash(entry.id)
            val lastTx = settings["lastWorkKey"]?.toString()?.takeIf { it.isNotBlank() }
                ?.let(runtime.memory::findSideEffectTransaction)?.takeIf {
                    it.target in (entry.aliases + entry.displayName) && it.capability == co.sanaa.agent.core.CapabilityIds.BROADCAST_GROUP_WHATSAPP
                }
            val candidates = runtime.memory.groupRecoveryCandidates(entry.aliases + entry.displayName)
            val unresolvedCount = candidates.size
            val directoryMatches = when (val resolved = runtime.contacts.resolve(
                co.sanaa.agent.core.ContactQuery(name = entry.displayName, isGroup = true))) {
                is co.sanaa.agent.core.Resolution.Unique -> 1
                is co.sanaa.agent.core.Resolution.Ambiguous -> resolved.entries.size
                co.sanaa.agent.core.Resolution.NotFound -> 0
            }
            val reconCount = (candidates.map { it.idempotencyKey } + listOfNotNull(lastTx?.idempotencyKey))
                .distinct().sumOf { reconciliation.recordsForEffect(it).size }
            co.sanaa.agent.core.GroupDiagnosticExport.GroupDiagnosticRecord(
                groupIdHash = groupIdHash,
                shopScopeHash = null, // Legacy settings do not establish a shop binding.
                targetPackage = "com.whatsapp",
                whatsappVersion = whatsappVersion ?: "unknown",
                enabled = runtime.config.whatsAppGroupsEnabled,
                listen = settings["listen"] as? Boolean ?: false,
                reply = settings["reply"] as? Boolean ?: false,
                promote = settings["promote"] as? Boolean ?: false,
                paused = settings["paused"] as? Boolean ?: false,
                reasonCode = settings["reasonCode"].toString(),
                lastAttempt = settings["lastAttempt"] as? Long,
                lastSuccess = settings["lastPromotionAt"] as? Long,
                nextDue = settings["nextPromotionAt"] as? Long,
                nextRecovery = settings["nextRecoveryAt"] as? Long,
                lastWorkKeyHash = settings["lastWorkKey"]?.toString()?.takeIf(String::isNotBlank)?.let { co.sanaa.agent.core.ContentHashing.hash(it) },
                lastEffectIdHash = lastTx?.idempotencyKey?.let { co.sanaa.agent.core.ContentHashing.hash(it) },
                persistedState = settings["paused"]?.let { if (it as Boolean) "PAUSED" else "ACTIVE" } ?: "UNKNOWN",
                dispatchState = settings["lastDispatchState"]?.toString() ?: "UNKNOWN",
                dispatchProven = lastTx?.state == co.sanaa.agent.core.SideEffectState.VERIFIED,
                reconciliationStatus = if (unresolvedCount == 0) "NO_UNCERTAIN_EFFECT" else "UNRESOLVED_EFFECTS",
                reconciliationCount = reconCount,
                candidateCount = null,
                selectorStage = "export",
                accessibilityReady = accessibilityReady,
                readinessState = readiness.name,
                unresolvedEffectCount = unresolvedCount,
                directoryMatchCount = directoryMatches,
                directoryAmbiguity = entry.ambiguity.name,
                lastCheckPassed = settings["lastCheckPassed"] as? Boolean,
                lastCheckAt = settings["lastCheckAt"] as? Long,
                savedNameTruncated = co.sanaa.agent.actions.WhatsAppTargetMatching.isTruncated(entry.displayName),
                intervalMinutes = runtime.groupSettings.interval(entry),
                requestStatus = groupRequests[entry.id],
                reservedDestination = settings["unsupportedDestination"] as? Boolean
            )
        }
        val metadata = co.sanaa.agent.core.GroupDiagnosticExport.ExportMetadata(
            packageVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown",
            buildSegment = "export",
            observationStart = System.currentTimeMillis(), // Point-in-time snapshot; not seven-day coverage.
            observationEnd = System.currentTimeMillis(),
            deviceModel = android.os.Build.MODEL,
            androidVersion = android.os.Build.VERSION.RELEASE
        )
        val exportJson = export.buildExport(groupRecords, metadata, mapOf("local" to readiness))
            .put("adPublishingPaused", co.sanaa.agent.core.CreativeQualityHold(context).active)
            .put("totalGroupCount", groups.size)
            .put("truncated", groups.size > groupRecords.size)
        runtime.evaluation.record("group_diagnostics_export", fields = exportJson)
        val file = runtime.evaluation.exportObservation()
        Log.i(TAG, "Group diagnostic export=${file?.absolutePath ?: "unavailable"}")
    }

    companion object {
        private const val TAG = "SanaaAgentPOC"
        internal fun request(kind: DiagnosticExportKind, surface: Boolean,replyContactHash:String?=null): OneTimeWorkRequest {
            require(replyContactHash==null || replyContactHash.matches(Regex("[a-f0-9]{64}")))
            return OneTimeWorkRequestBuilder<OwnerDiagnosticExportWorker>()
                .setInputData(workDataOf("kind" to kind.name,
                    "reply_contact_hash" to replyContactHash.takeIf {kind==DiagnosticExportKind.OBSERVATION},
                    "include_surface" to (kind == DiagnosticExportKind.OBSERVATION && surface)))
                .build()
        }

        internal fun enqueue(context: Context, kind: DiagnosticExportKind, surface: Boolean,replyContactHash:String?=null) {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "owner-diagnostic-${kind.name.lowercase()}", ExistingWorkPolicy.KEEP, request(kind, surface,replyContactHash))
        }
    }
}
