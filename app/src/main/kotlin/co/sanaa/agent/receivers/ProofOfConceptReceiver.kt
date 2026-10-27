package co.sanaa.agent.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.util.Base64
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.content.FileProvider
import java.io.File
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.core.ModuleStateStore
import co.sanaa.agent.core.AgentRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Shell-only calibration hook. Android's DUMP permission prevents third-party apps from invoking it. */
class ProofOfConceptReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Explicit ADB owner maintenance. Uses the same guarded archive as owner housekeeping;
        // no send hook, receipt rewriting, nightly scheduling or other-channel cleanup.
        if (intent.action == "co.sanaa.agent.action.OWNER_ARCHIVE_WHATSAPP") {
            val cutoff=intent.getLongExtra("cutoff_at",0L)
            if(!intent.getBooleanExtra("acknowledge_unknown",false) ||
                cutoff !in 1L..(System.currentTimeMillis()-86_400_000L)) return
            val request=androidx.work.OneTimeWorkRequestBuilder<co.sanaa.agent.workers.OwnerBacklogCleanupWorker>()
                .setInputData(androidx.work.workDataOf("explicit_owner_retirement_v1" to true,
                    "whatsapp_only" to true,"cutoff_at" to cutoff)).build()
            androidx.work.WorkManager.getInstance(context).enqueueUniqueWork("owner-whatsapp-cleanup",
                androidx.work.ExistingWorkPolicy.KEEP,request)
            return
        }
        // This owner-requested hold only blocks promotional publication. It cannot send or resume ads.
        if (intent.action == "co.sanaa.agent.action.OWNER_HOLD_AD_PUBLISHING") {
            co.sanaa.agent.core.CreativeQualityHold(context).holdForReview()
            AgentRuntime.get(context).evaluation.record("owner_ad_quality_hold",
                fields = org.json.JSONObject().put("active", true)
                    .put("reason", co.sanaa.agent.core.CreativeQualityHold.REASON))
            return
        }
        // DUMP-protected, bounded scheduling hold only. Does not cancel in-flight
        // actions, change owner power, or expose any production canary/send hook.
        if (intent.action == "co.sanaa.agent.action.TEST_INSPECTION_PAUSE") {
            AgentRuntime.get(context).workLoop.pauseForInspection(intent.getLongExtra("duration_ms", 180_000))
            return
        }
        // DUMP-protected fixed read-only probe; long model work belongs in WorkManager.
        if (intent.action == "co.sanaa.agent.action.TEST_REPLY_PREPARATION") {
            androidx.work.WorkManager.getInstance(context).enqueueUniqueWork("reply-preparation-probe",
                androidx.work.ExistingWorkPolicy.KEEP,
                androidx.work.OneTimeWorkRequestBuilder<co.sanaa.agent.workers.ReplyPreparationProbeWorker>().build())
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_WHATSAPP_QUALITY_CASE") {
            val id = intent.getStringExtra("case_id").orEmpty()
            if (!id.matches(Regex("R8-(FOLLOWUP|CORRECTION|PRODUCT|SERVICE|PERSONAL|TOPIC)-(0[1-9]|10)"))) return
            androidx.work.WorkManager.getInstance(context).enqueueUniqueWork("reply-quality-$id",
                androidx.work.ExistingWorkPolicy.KEEP,
                androidx.work.OneTimeWorkRequestBuilder<co.sanaa.agent.workers.WhatsAppQualityWorker>()
                    .setInputData(androidx.work.workDataOf("case_id" to id)).build())
            return
        }
        if (intent.action == "co.sanaa.agent.action.INSPECT_WHATSAPP_GROUP") {
            val hash = intent.getStringExtra("group_hash").orEmpty()
            if (!hash.matches(Regex("[a-f0-9]{64}"))) return
            androidx.work.WorkManager.getInstance(context).enqueueUniqueWork("group-read-$hash",
                androidx.work.ExistingWorkPolicy.KEEP,
                androidx.work.OneTimeWorkRequestBuilder<co.sanaa.agent.workers.WhatsAppGroupReadWorker>()
                    .setInputData(androidx.work.workDataOf("group_hash" to hash)).build())
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_TERMINAL_SESSION_READ") {
            androidx.work.WorkManager.getInstance(context).enqueueUniqueWork("terminal-session-read",
                androidx.work.ExistingWorkPolicy.KEEP,
                androidx.work.OneTimeWorkRequestBuilder<co.sanaa.agent.workers.TerminalSessionReadWorker>().build())
            return
        }
        if(intent.action=="co.sanaa.agent.action.RELIABILITY_READ_PROBE") {
            val mode=intent.getStringExtra("mode").orEmpty()
            if(mode !in setOf("social","catalogue","coordination","youtube_public"))return
            androidx.work.WorkManager.getInstance(context).enqueueUniqueWork("reliability-read-$mode",
                androidx.work.ExistingWorkPolicy.KEEP,
                androidx.work.OneTimeWorkRequestBuilder<co.sanaa.agent.workers.ReliabilityReadWorker>()
                    .setInputData(androidx.work.workDataOf("mode" to mode)).build())
            return
        }
        // DUMP-protected, individually reviewed public evidence. Cannot publish, retry,
        // cancel an effect, mutate its original transaction or alter owner settings.
        if(intent.action=="co.sanaa.agent.action.APPLY_REVIEWED_NATIVE_YOUTUBE_RECEIPT") {
            co.sanaa.agent.core.shorts.ReviewedNativeYouTubeReceiptWorker.enqueueApproved(context,
                intent.getStringExtra("review_id").orEmpty(),intent.getBooleanExtra("owner_approved",false),
                intent.getStringExtra("approval_reference").orEmpty())
            return
        }
        if(intent.action=="co.sanaa.agent.action.RECONCILE_YOUTUBE_RECEIPTS") {
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime=AgentRuntime.get(context).awaitReady()
                    val file=File(context.filesDir,"youtube-reconciliation.json")
                    require(file.length() in 2..2_000_000) { "Bounded reviewed manifest required" }
                    val manifest=org.json.JSONArray(file.readText())
                    require(manifest.length()<=300)
                    var verified=0;var rejected=0
                    co.sanaa.agent.core.shorts.YouTubeReceiptReconciliation(context).use { proof ->
                        co.sanaa.agent.core.shorts.ShortsQueue(context).use { queue ->
                            for(i in 0 until manifest.length()) {
                                val row=manifest.getJSONObject(i)
                                val tx=runtime.memory.findSideEffectTransaction(row.optString("effect_key"))
                                val key=tx?.idempotencyKey.orEmpty().let { if(it.startsWith("youtube:"))it.removePrefix("youtube:").substringBefore(":@") else it }
                                val payload=queue.sourcePayload(key) ?: runtime.workQueue.boundPayload(tx?.idempotencyKey.orEmpty())
                                if(tx==null || payload==null) { rejected++;continue }
                                val source=co.sanaa.agent.core.shorts.ShortsHistoricalProof.Source(key,payload.optString("shop_scope"),
                                    payload.optJSONObject("ad")?.optString("headline").orEmpty(),payload.optString("caption"))
                                val video=co.sanaa.agent.core.shorts.ShortsHistoricalProof.PublicVideo(row.optString("video_id"),
                                    row.optString("channel_id"),row.optString("channel_handle"),row.optString("inventory_channel_id"),
                                    row.optString("inventory_channel_handle"),row.optString("title"),row.optString("description"),
                                    row.optLong("published_at"),row.optBoolean("public"),row.optInt("matching_candidates"))
                                if(proof.record(tx,row.optString("expected_content_hash"),source,video)) {
                                    verified++;queue.update(key,"VERIFIED","Original upload independently verified: https://www.youtube.com/watch?v=${video.id}; original transaction retained")
                                    runtime.evaluation.record("youtube_original_reconciled",tx.idempotencyKey,org.json.JSONObject()
                                        .put("video_id",video.id).put("verification_method","exact_public_channel_content_and_original_upload_window")
                                        .put("original_transaction_retained",true).put("publication_attempted",false))
                                } else rejected++
                            }
                        }
                    }
                    File(context.filesDir,"youtube-reconciliation-result.json").writeText(org.json.JSONObject()
                        .put("verified",verified).put("rejected",rejected).put("publication_attempted",false).toString())
                } catch(e:Exception) {
                    File(context.filesDir,"youtube-reconciliation-result.json").writeText(org.json.JSONObject()
                        .put("error",e.javaClass.simpleName).put("publication_attempted",false).toString())
                } finally { pending.finish() }
            }
            return
        }
        // Shell-only calibration hook. Compile-isolated from release builds so no POC
        // path can bypass the universal side-effect boundary in production.
        // Read-only export remains available to ADB shell (receiver requires DUMP).
        if (intent.action == "co.sanaa.agent.action.EXPORT_OBSERVATION") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    runtime.evaluation.record("queue_inspection", fields = org.json.JSONObject()
                        .put("reply_wait_evidence", co.sanaa.agent.core.WhatsAppIntakeStore(context).use { it.waitEvidence() })
                        .put("reply_effect_audit", runtime.workQueue.replyEffectAudit { runtime.memory.findSideEffectTransaction(it) })
                        .put("queue", runtime.workQueue.evaluationSnapshot())
                        .put("ad_publishing_hold", co.sanaa.agent.core.CreativeQualityHold(context).active)
                        .put("ad_publishing_hold_reason", if(co.sanaa.agent.core.CreativeQualityHold(context).active) co.sanaa.agent.core.CreativeQualityHold.REASON else "")
                        .put("nightly_doctor", org.json.JSONObject(co.sanaa.agent.core.work.NightlyDoctorCleanup.diagnostics(context)))
                        .put("business_cycle",org.json.JSONObject().put("enabled",runtime.activityCycle.enabled).put("interval_minutes",runtime.config.tikTokPostIntervalMinutes))
                        .put("loop", org.json.JSONObject(runtime.workLoop.diagnostics())))
                    runtime.evaluation.record("model_failure_summary", fields = org.json.JSONObject()
                        .put("failures", org.json.JSONArray().apply {
                            runtime.memory.recentBrainFailures(20).forEach { row ->
                                put(org.json.JSONObject().put("at", row.createdAt).put("stage", row.stage)
                                    .put("disposition", row.disposition).put("terminal_outcome", row.terminalOutcome)
                                    .put("retryable", row.retryable).put("attempts", row.attemptCount))
                            }
                        }))
                    runtime.evaluation.record("tiktok_sound_surface", fields = runtime.actions.tikTokSoundDiagnostics())
                    // Optional native read: no UiAutomation registration or service suppression.
                    if (intent.getBooleanExtra("include_surface", false)) {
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
                        .put("settings", org.json.JSONObject(settings))
                        .put("health", org.json.JSONObject(runtime.health.snapshot()))
                        .put("model_credentials", org.json.JSONObject()
                            .put("configured_count", runtime.groq.configuredKeyCount())
                            .put("all_rejected", runtime.groq.replyCredentialsRejected())
                            .put("reply_wait_ms", runtime.groq.replyCredentialWaitMs() ?: 0L)
                            .put("capacity_headers", runtime.config.groqCapacityObservation()))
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
                } finally { pending.finish() }
            }
            return
        }
        // WG-01: DUMP-protected group diagnostic export — allowlisted metadata only.
        // No names, group text, captions, images, credentials, URLs, or raw UI trees.
        // No wake/send/toggle or receipt mutation.
        if (intent.action == "co.sanaa.agent.action.EXPORT_GROUP_DIAGNOSTICS") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    val export = co.sanaa.agent.core.GroupDiagnosticExport()
                    val groups = runtime.contacts.listAll().filter { it.isGroup }
                    val accessibilityReady = co.sanaa.agent.services.AccessibilityAgentService.isBound()
                    val whatsappVersion = runCatching { context.packageManager.getPackageInfo("com.whatsapp", 0).versionName }.getOrNull()
                    val readiness = when {
                        !runtime.config.whatsAppAutomationEnabled -> co.sanaa.agent.core.GroupDiagnosticExport.ReadinessState.AUTOPILOT_OFF
                        !runtime.config.whatsAppGroupsEnabled -> co.sanaa.agent.core.GroupDiagnosticExport.ReadinessState.FEATURE_OFF
                        !accessibilityReady -> co.sanaa.agent.core.GroupDiagnosticExport.ReadinessState.ACCESSIBILITY_UNBOUND
                        whatsappVersion == null -> co.sanaa.agent.core.GroupDiagnosticExport.ReadinessState.WHATSAPP_MISSING
                        // Account and current UI readiness have not been observed by this export.
                        else -> co.sanaa.agent.core.GroupDiagnosticExport.ReadinessState.UNKNOWN
                    }
                    val groupRecords = groups.take(co.sanaa.agent.core.GroupDiagnosticExport.MAX_GROUPS).map { entry ->
                        val settings = runtime.groupSettings.row(entry)
                        val reconciliation = co.sanaa.agent.core.GroupEffectReconciliation(context)
                        val groupIdHash = co.sanaa.agent.core.ContentHashing.hash(entry.id)
                        val lastTx = settings["lastWorkKey"]?.toString()?.takeIf { it.isNotBlank() }
                            ?.let(runtime.memory::findSideEffectTransaction)?.takeIf {
                                it.target == entry.displayName && it.capability == co.sanaa.agent.core.CapabilityIds.BROADCAST_GROUP_WHATSAPP
                            }
                        val unresolvedCount = (entry.aliases + entry.displayName)
                            .sumOf { runtime.memory.unresolvedGroupEffectCount(it) }
                        val directoryMatches = when (val resolved = runtime.contacts.resolve(
                            co.sanaa.agent.core.ContactQuery(name = entry.displayName, isGroup = true))) {
                            is co.sanaa.agent.core.Resolution.Unique -> 1
                            is co.sanaa.agent.core.Resolution.Ambiguous -> resolved.entries.size
                            co.sanaa.agent.core.Resolution.NotFound -> 0
                        }
                        val reconCount = if (lastTx != null) reconciliation.recordsForEffect(lastTx.idempotencyKey).size else 0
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
                            lastWorkKeyHash = settings["lastWorkKey"]?.toString()?.let { co.sanaa.agent.core.ContentHashing.hash(it) },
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
                            savedNameTruncated = co.sanaa.agent.actions.WhatsAppTargetMatching.isTruncated(entry.displayName)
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
                        .put("totalGroupCount", groups.size)
                        .put("truncated", groups.size > groupRecords.size)
                    runtime.evaluation.record("group_diagnostics_export", fields = exportJson)
                    val file = runtime.evaluation.exportObservation()
                    Log.i(TAG, "Group diagnostic export=${file?.absolutePath ?: "unavailable"}")
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.CLEAR_PREUPDATE_TIKTOK_BREAKERS") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
                    val kinds = setOf(
                        co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH,
                        co.sanaa.agent.core.work.WorkKind.TIKTOK_COMMENT_REPLY,
                        co.sanaa.agent.core.work.WorkKind.TIKTOK_STORY_PUBLISH,
                    )
                    val cleared = runtime.safetyGovernor.clearCooldownsTrippedBefore(kinds, updated)
                    val released = runtime.workQueue.releaseOwnerTikTokDeferrals()
                    runtime.evaluation.record("owner_tiktok_breakers_cleared", fields = org.json.JSONObject()
                        .put("build_updated_at", updated).put("cooldowns_cleared", cleared)
                        .put("owner_tasks_released", org.json.JSONArray(released)))
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_tiktok_breaker_clear", ""))
                    Log.i(TAG, "Pre-update TikTok breakers cleared=$cleared ownerTasksReleased=${released.size}")
                } finally { pending.finish() }
            }
            return
        }
        // Shell-only and read-only (receiver requires android.permission.DUMP):
        // keep this available in release certification so profile parsing can be
        // proven without publishing a comment or changing account state.
        if(intent.action == "co.sanaa.agent.action.TEST_SOCIAL_SURFACE_READ") {
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    // A diagnostic waiting behind real work must finish before
                    // Android's broadcast ANR deadline; never cancel real work.
                    val completed=kotlinx.coroutines.withTimeoutOrNull(45_000) {
                    val runtime=AgentRuntime.get(context).awaitReady()
                    runtime.workLoop.pauseForInspection(120_000)
                    var profile: org.json.JSONObject? = null
                    var home = false
                    var post: co.sanaa.agent.actions.TikTokSocialSurface.Post? = null
                    var advanceAttempted = false
                    var postAdvanced = false
                    var initiallyReadable = false
                    var unreadableSeekCompleted = false
                    var readableAfterSeek = false
                    runtime.queue.withExclusiveDeviceAction {
                        val surface=co.sanaa.agent.actions.TikTokSocialSurface(runtime.actions)
                        profile=surface.profile()
                        home=if(profile!=null) surface.home() else false
                        val query=intent.getStringExtra("inspect_query").orEmpty()
                        val discovered=home && query.isNotBlank() && query.length<=80 && surface.discover(query)
                        post=if(home && (query.isBlank() || discovered)) surface.readPost() else null
                        if(query.isNotBlank()) runtime.evaluation.record("social_search_read",fields=org.json.JSONObject()
                            .put("query_hash",co.sanaa.agent.core.ContentHashing.hash(query))
                            .put("discovered",discovered).put("post_readable",post!=null)
                            .put("publication_attempted",false))
                        initiallyReadable=post!=null
                        if(home && post==null && intent.getBooleanExtra("inspect_advance",false)) {
                            unreadableSeekCompleted=surface.skipUnreadableFeedPost()
                            if(unreadableSeekCompleted) post=surface.readPost()
                            readableAfterSeek=post!=null
                        }
                        if(post!=null && intent.getBooleanExtra("inspect_advance",false)) {
                            advanceAttempted=true
                            val before=post!!.key
                            postAdvanced=surface.next() && surface.readPost()?.key?.let { it!=before } == true
                        }
                    }
                    Log.i(TAG,"Social surface read: profile=${profile?.optString("handle")} home=$home postReadable=${post!=null}")
                    runtime.evaluation.record("social_surface_read",fields=org.json.JSONObject()
                        .put("profile_readable",profile!=null).put("home_readable",home).put("post_readable",post!=null)
                        .put("advance_attempted",advanceAttempted).put("post_advanced",postAdvanced)
                        .put("initial_post_readable",initiallyReadable)
                        .put("unreadable_seek_completed",unreadableSeekCompleted)
                        .put("readable_after_seek",readableAfterSeek))
                    true
                    }
                    if(completed!=true) {
                        co.sanaa.agent.core.EvaluationJournal(context).record("social_surface_read_deferred",
                            fields=org.json.JSONObject().put("reason", "bounded_diagnostic_timeout").put("publication_attempted", false))
                        Log.i(TAG,"Social surface read deferred: bounded diagnostic time budget; no publication attempted")
                    }
                } finally { pending.finish() }
            }
            return
        }
        if(intent.action=="co.sanaa.agent.action.TEST_INSTAGRAM_ACCOUNT_READ") {
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime=AgentRuntime.get(context).awaitReady()
                    runtime.workLoop.pauseForInspection(120_000)
                    kotlinx.coroutines.withTimeoutOrNull(45_000) {
                        runtime.queue.withExclusiveDeviceAction {
                            val account=co.sanaa.agent.actions.InstagramDeviceSurface(context,runtime.actions).detectAccount()
                            runtime.evaluation.record("instagram_account_read",fields=org.json.JSONObject()
                                .put("account",account.orEmpty()).put("verified",account!=null).put("publication_attempted",false))
                        }
                    }
                } finally { AgentRuntime.get(context).workLoop.pauseForInspection(0);pending.finish() }
            }
            return
        }
        if (!co.sanaa.agent.BuildConfig.DEBUG) return
        // Offline hardware-encoder acceptance. Fixed private fixtures only; no UI,
        // network, sharing, scheduled work, catalogue edits or publication receipts.
        if (intent.action == "co.sanaa.agent.action.TEST_MOTION_RENDER") {
            val pending = goAsync()
            val receipt = co.sanaa.agent.core.growth.BoundedBroadcastReceipt(CoroutineScope(Dispatchers.Default)) { pending.finish() }
            CoroutineScope(Dispatchers.IO).launch {
                val started = android.os.SystemClock.elapsedRealtime()
                val output = File(context.cacheDir, "readiness-motion.mp4")
                try {
                    val specFile = File(context.cacheDir, "readiness-motion-brief.json")
                    val photoFile = File(context.cacheDir, "readiness-motion-photo.jpg")
                    require(specFile.isFile && specFile.length() in 1..20_000L)
                    require(photoFile.isFile && photoFile.length() in 1..10_000_000L)
                    val spec = co.sanaa.agent.modules.AmaraAdSpec.fromJson(org.json.JSONObject(specFile.readText()))
                    require(spec.motion != null && spec.format == "video" && spec.aspect == "portrait")
                    val job = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
                    val photos=listOf(photoFile)+listOf(2,3,4).map { File(context.cacheDir,"readiness-motion-photo-$it.jpg") }.filter { it.isFile }
                    require(photos.all { it.length() in 1..10_000_000L })
                    co.sanaa.agent.actions.AmaraVideoEncoder.render(output, spec, photos.map { it.readBytes() }) {
                        if (job?.isActive == false) throw kotlinx.coroutines.CancellationException("Preview cancelled")
                    }
                    val reader = android.media.MediaMetadataRetriever()
                    val result = try {
                        reader.setDataSource(output.absolutePath)
                        org.json.JSONObject().put("width", reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                            .put("height", reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                            .put("duration_ms", reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION))
                            .put("frame_count", reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT))
                    } finally { reader.release() }
                    result.put("photo_count",photos.size).put("elapsed_ms", android.os.SystemClock.elapsedRealtime()-started)
                        .put("bytes", output.length()).put("sha256", co.sanaa.agent.actions.BoundTikTokMedia.sha256(output.readBytes()))
                        .put("motion_version", spec.motion!!.version).put("external_dispatch_started", false)
                    File(context.cacheDir, "readiness-motion-result.json").writeText(result.toString(2))
                } catch (error: Exception) {
                    output.delete()
                    File(context.cacheDir, "readiness-motion-result.json").writeText(org.json.JSONObject()
                        .put("error", error.javaClass.simpleName)
                        .put("detail", co.sanaa.agent.core.Redactor.safeDiagnostic(error))
                        .put("external_dispatch_started", false).toString())
                } finally { receipt.finish() }
            }
            return
        }
        // DUMP-protected, debug-only pixel probe. Fixed private fixture, no UI,
        // upload, catalogue edit, queue proposal or receipt mutation.
        if(intent.action == "co.sanaa.agent.action.TEST_STAMP_PHOTO_READ") {
            val pending=goAsync()
            val receipt=co.sanaa.agent.core.growth.BoundedBroadcastReceipt(CoroutineScope(Dispatchers.Default)) { pending.finish() }
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val fixture=File(context.cacheDir,"readiness-stamp-photo.png")
                    require(fixture.isFile && fixture.length() in 1..10_000_000L) { "Missing or oversized private pixel fixture" }
                    val bytes=fixture.readBytes()
                    val matches=org.json.JSONObject()
                    for(word in listOf("COPY","APPROVED")) {
                        matches.put(word,co.sanaa.agent.actions.LocalStampPhotoText.matches(bytes,word))
                    }
                    co.sanaa.agent.core.EvaluationJournal(context).record("stamp_photo_read",fields=org.json.JSONObject()
                        .put("photo_sha256",co.sanaa.agent.actions.BoundTikTokMedia.sha256(bytes))
                        .put("matches",matches).put("external_dispatch_started",false))
                } catch(error: Exception) {
                    Log.i(TAG,"Local stamp photo read held: ${error.javaClass.simpleName}; no dispatch")
                } finally { receipt.finish() }
            }
            return
        }
        if(intent.action=="co.sanaa.agent.action.TEST_DAILY_POSTING_IDENTITY_CHECK") {
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val completed=kotlinx.coroutines.withTimeoutOrNull(45_000) {
                    val runtime=AgentRuntime.get(context).awaitReady()
                    runtime.workLoop.pauseForInspection(120_000)
                    runtime.queue.withExclusiveDeviceAction {
                        val shop=co.sanaa.agent.core.ShopSessionRecovery(
                            read={co.sanaa.agent.core.TerminalShopIdentity.readFresh(context)},
                            reopen={runtime.actions.openSokoTerminal() && runtime.actions.waitForForegroundPackage("com.soko24.soko_seller_terminal")!=null},
                            settle={kotlinx.coroutines.delay(1000)}).ensure()
                        val account=runtime.dailyPosting.boundProposalAccount("tiktok",runtime.dailyPosting.tikTokHandle())
                        val blocker=if(account==null) "No owner-bound daily TikTok account" else
                            co.sanaa.agent.core.work.DailyPostingIdentity.blocker(account.handle,account.shop,shop.scope,
                                observeHandle={co.sanaa.agent.actions.TikTokSocialSurface(runtime.actions).profile()?.optString("handle")},
                                settle={kotlinx.coroutines.delay(600)})
                        runtime.evaluation.record("daily_posting_identity_check",fields=org.json.JSONObject()
                            .put("ready",blocker==null).put("reason",blocker.orEmpty()).put("dispatch_started",false))
                        Log.i(TAG,"Daily TikTok identity check ready=${blocker==null} blocker=${blocker.orEmpty()} dispatch_started=false")
                    }
                    true
                    }
                    if(completed!=true) Log.i(TAG,"Daily identity check deferred: bounded diagnostic time budget; no dispatch")
                } catch(cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch(e: Exception) { Log.w(TAG,"Daily identity check failed closed: ${e.javaClass.simpleName}") }
                finally { pending.finish() }
            }
            return
        }
        if(intent.action == "co.sanaa.agent.action.OWNER_POSTING_SETTINGS") {
            if(!co.sanaa.agent.BuildConfig.DEBUG) return
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val changes=co.sanaa.agent.core.OwnerPostingSettingsPatch.values(
                        org.json.JSONObject(intent.getStringExtra("settings_json").orEmpty()))
                    val runtime=AgentRuntime.get(context).awaitReady()
                    check(runtime.config.ownerAllowsWork())
                    runtime.queue.withExclusiveDeviceAction {
                        val inFlight=runtime.workQueue.activeClaimCount()
                        check(inFlight==0) { "Live work is running; settings update deferred" }
                        val settings=co.sanaa.agent.core.AmaraSettings(context)
                        val before=settings.getAll().filterKeys { it in changes }
                        changes.forEach { (key,value) -> check(settings.set(key,value)) }
                        runtime.evaluation.record("owner_posting_settings",fields=org.json.JSONObject()
                            .put("before",org.json.JSONObject(before)).put("after",org.json.JSONObject(settings.getAll().filterKeys { it in changes }))
                            .put("schedules_preserved",true).put("receipts_preserved",true).put("test_post_dispatched",false))
                    }
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_posting_settings",""))
                } catch(error: Exception) {
                    Log.w(TAG,"Owner posting settings deferred: ${error.javaClass.simpleName}")
                } finally { pending.finish() }
            }
            return
        }
        if(intent.action=="co.sanaa.agent.action.TEST_DAILY_POSTING_SETUP" ||
            intent.action=="co.sanaa.agent.action.TEST_DAILY_POSTING_CHECK") {
            val setup=intent.action=="co.sanaa.agent.action.TEST_DAILY_POSTING_SETUP"
            val platform=intent.getStringExtra("platform").orEmpty()
            if(platform !in setOf("tiktok","youtube")) return
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime=AgentRuntime.get(context).awaitReady()
                    val account=if(setup) {
                        runtime.workLoop.pauseForInspection(120_000)
                        runtime.queue.withExclusiveDeviceAction {
                            val shop=co.sanaa.agent.core.ShopSessionRecovery(
                                read={co.sanaa.agent.core.TerminalShopIdentity.readFresh(context)},
                                reopen={runtime.actions.openSokoTerminal() && runtime.actions.waitForForegroundPackage("com.soko24.soko_seller_terminal")!=null},
                                settle={kotlinx.coroutines.delay(1000)},
                            ).ensure()
                            val handle=if(platform=="tiktok") {
                                val profile=co.sanaa.agent.actions.TikTokSocialSurface(runtime.actions).profile()
                                    ?: error("Own TikTok account was not observed; no schedule enabled")
                                runtime.tikTokSocialStore.metrics(profile.put("shop_scope",shop.scope))
                                profile.optString("handle")
                            } else {
                                val detected=co.sanaa.agent.actions.YouTubeChannelReader(context,runtime.actions).read()
                                check(co.sanaa.agent.core.shorts.ShortsSettings(context).set("youtubeChannel",detected))
                                detected
                            }
                            val refreshed=co.sanaa.agent.core.TerminalShopIdentity.readFresh(context)
                            check(refreshed.scope==shop.scope) { "Shop changed; no schedule enabled" }
                            co.sanaa.agent.core.work.PostingAccount(platform,handle,shop.scope)
                        }.also {
                            runtime.dailyPosting.save(it,runtime.dailyPosting.config(it))
                            if(platform=="tiktok")runtime.dailyPosting.setTikTokHandle(it.handle)
                            runtime.dailyPosting.setMode(platform,"daily")
                        }
                    } else {
                        val scope=runtime.currentShopScope()
                        val handle=if(platform=="tiktok")runtime.dailyPosting.tikTokHandle() else co.sanaa.agent.core.shorts.ShortsSettings(context).channel
                        co.sanaa.agent.core.work.PostingAccount(platform,handle,scope)
                    }
                    val plan=runtime.dailyPosting.ensurePlan(account)
                    runtime.evaluation.record("daily_posting_device_check",fields=runtime.dailyPosting.summary(account).put("plan",plan).put("setup",setup))
                    Log.i(TAG,"Daily posting ${if(setup) "setup" else "check"} succeeded: $platform; plan=$plan; no test post dispatched")
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("daily_schedule_device_test",""))
                } catch(cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch(error: Exception) {
                    AgentRuntime.get(context).evaluation.record("daily_posting_device_check_failed",fields=org.json.JSONObject().put("platform",platform).put("error_class",error.javaClass.simpleName))
                    Log.w(TAG,"Daily posting device check failed: ${error.message}")
                } finally { pending.finish() }
            }
            return
        }
        if(intent.action == "co.sanaa.agent.action.SET_FIXED_TIKTOK_CADENCE") {
            if(!co.sanaa.agent.BuildConfig.DEBUG) return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    val interval = intent.getLongExtra("interval_minutes", 30L)
                    require(interval in 10..480)
                    check(runtime.config.ownerAllowsWork() && runtime.config.tikTokTestMode)
                    val binding = requireNotNull(runtime.dailyPosting.storedSettingsAccount("tiktok", runtime.dailyPosting.tikTokHandle()))
                    val approvedCeiling = runtime.dailyPosting.config(binding).dailyCeiling
                    val oldMode = runtime.dailyPosting.mode("tiktok")
                    if(intent.hasExtra("active_start_hour")) runtime.tikTokCadence.setActivityWindow(
                        intent.getIntExtra("active_start_hour",8),intent.getIntExtra("active_end_hour",20),
                        intent.getLongExtra("outside_interval_minutes",38),intent.getStringExtra("activity_timezone") ?: "Africa/Kampala")
                    runtime.config.tikTokPostIntervalMinutes = interval
                    // Carry the existing saved plan ceiling into the interval setting;
                    // cadence capacity never exceeds that already-approved ceiling.
                    runtime.config.tikTokDailyCap = minOf(approvedCeiling, (1440L/interval).toInt())
                    runtime.dailyPosting.setMode("tiktok", "fixed")
                    if(oldMode != "fixed") runtime.tikTokCadence.restartInterval(interval)
                    runtime.evaluation.record("owner_interval_cadence_restored", fields = org.json.JSONObject()
                        .put("interval_minutes", interval).put("daily_cap", runtime.config.tikTokDailyCap)
                        .put("account", binding.handle).put("shop", binding.shop).put("old_mode", oldMode)
                        .put("next_due", runtime.tikTokCadence.dueAt(interval)).put("saved_plans_retained", true))
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_interval_cadence_restored", ""))
                    Log.i(TAG,"Owner interval restored: $interval minutes; saved plans retained; no test post sent")
                } catch(error: Exception) { Log.w(TAG,"Interval configuration refused: ${error.javaClass.simpleName}") }
                finally { pending.finish() }
            }
            return
        }
        if(intent.action == "co.sanaa.agent.action.OWNER_CORRECT_GROUP_NAME") {
            if (!co.sanaa.agent.BuildConfig.DEBUG) return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    kotlinx.coroutines.withTimeout(60_000) {
                        val runtime = AgentRuntime.get(context).awaitReady()
                        check(runtime.config.ownerAllowsWork())
                        val id = requireNotNull(intent.getStringExtra("group_id"))
                        val oldName = requireNotNull(intent.getStringExtra("old_name"))
                        val fullName = requireNotNull(intent.getStringExtra("full_name"))
                        val entry = requireNotNull(runtime.contacts.byId(id))
                        check(entry.isGroup && entry.canMonitor && entry.displayName == oldName &&
                            entry.ambiguity == co.sanaa.agent.core.Ambiguity.UNIQUE &&
                            co.sanaa.agent.actions.WhatsAppTargetMatching.isTruncated(oldName) &&
                            fullName.startsWith(co.sanaa.agent.actions.WhatsAppTargetMatching.searchQuery(oldName)))
                        runtime.workLoop.pauseForInspection(120_000)
                        runtime.queue.withExclusiveDeviceAction {
                            check(runtime.actions.openWhatsAppGroup(id, fullName))
                            check(runtime.actions.verifyGroupReadable(id, fullName) !is
                                co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Unreadable)
                            check(runtime.contacts.byId(id)?.displayName == oldName)
                            runtime.groupSettings.update(runtime.contacts, id, "name", fullName)
                            runtime.groupSettings.requestRecovery(requireNotNull(runtime.contacts.byId(id)))
                        }
                        runtime.evaluation.record("owner_group_name_corrected", co.sanaa.agent.core.ContentHashing.hash(id),
                            org.json.JSONObject().put("old_name_hash", co.sanaa.agent.core.ContentHashing.hash(oldName))
                                .put("full_name_hash", co.sanaa.agent.core.ContentHashing.hash(fullName))
                                .put("old_identity_retained", true).put("no_send", true))
                        Log.i(TAG, "Saved group name corrected from fresh exact WhatsApp identity; no send")
                    }
                } catch (error: Exception) { Log.w(TAG, "Group name correction refused: ${error.javaClass.simpleName}") }
                finally { pending.finish() }
            }
            return
        }
        if(intent.action == "co.sanaa.agent.action.TEST_GROUP_REPAIR_READ") {
            val target=intent.getStringExtra("target").orEmpty()
            if(target.isBlank()) return
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    kotlinx.coroutines.withTimeoutOrNull(45_000) {
                        val runtime=AgentRuntime.get(context).awaitReady()
                        runtime.workLoop.pauseForInspection(120_000)
                        val entry=runtime.contacts.listAll().singleOrNull { it.isGroup && it.displayName==target }
                        // No send, resume or receipt reconciliation. Diagnostic navigation
                        // still owns the same screen lease as ordinary work.
                        var found=false
                        if(entry!=null) runtime.queue.withExclusiveDeviceAction {
                            found=runtime.actions.openWhatsAppGroup(entry.id, target)
                        }
                        runtime.evaluation.record("owner_group_read_inspection",
                            entry?.id?.let(co.sanaa.agent.core.ContentHashing::hash).orEmpty(),
                            org.json.JSONObject().put("conversation_found",found).put("resumed",false)
                                .put("directory_found",entry!=null)
                                .put("navigation_failure",co.sanaa.agent.core.Redactor.redactForExport(runtime.actions.lastWhatsAppNavigationFailure,180)))
                        Log.i(TAG,"Group read inspection: found=$found resumed=false")
                    }
                } finally { pending.finish() }
            }
            return
        }
        if(intent.action == "co.sanaa.agent.action.TEST_ENABLE_TIKTOK_STORIES") {
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime=AgentRuntime.get(context).awaitReady()
                    runtime.config.tikTokStoriesEnabled=true
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_stories_enabled",""))
                    Log.i(TAG,"TikTok Stories enabled for subsequent verified feed ads")
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_TIKTOK_IMPORT_REPAIR") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
                    val key = "owner-tiktok-import-repair:$updated"
                    val queue = runtime.workQueue.readableDatabase
                    val repairState = ModuleStateStore(context)
                    val alreadyRun = repairState.string(key) == "released" || queue.rawQuery("SELECT 1 FROM work_items WHERE dedupe_key=?", arrayOf(key)).use { it.moveToFirst() }
                    val importFailedBeforeUpdate = runtime.learningDb.readableDatabase.rawQuery(
                        "SELECT started_at,success,error FROM action_log WHERE action_type='TIKTOK_POST_PUBLISH' ORDER BY id DESC LIMIT 1", null
                    ).use { it.moveToFirst() && it.getLong(0) < updated && it.getInt(1) == 0 &&
                        it.getString(2).orEmpty().contains("external trigger was never dispatched") &&
                        it.getString(2).orEmpty().contains("preparation=composer_timeout") }
                    if (alreadyRun || !importFailedBeforeUpdate) {
                        Log.w(TAG, "Import repair retry refused: already released or no pre-dispatch import failure"); return@launch
                    }
                    val existing = runtime.workQueue.allPending().firstOrNull {
                        it.kind == co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH
                    }
                    val payload = queue.rawQuery("SELECT payload FROM work_items WHERE kind='TIKTOK_POST_PUBLISH' ORDER BY id DESC LIMIT 1", null).use {
                        if (it.moveToFirst()) org.json.JSONObject(it.getString(0)) else null
                    } ?: return@launch
                    // A fresh transaction revalidates the same catalogue facts and media.
                    // Keep all historical outcomes and failure counters intact.
                    val item = co.sanaa.agent.core.work.WorkItem(
                        dedupeKey = key, domain = co.sanaa.agent.core.work.Domain.TIKTOK,
                        kind = co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH,
                        payload = payload.put("owner_canary", true), baseValueKes = 10_000.0,
                        urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120,
                        requires = setOf(co.sanaa.agent.core.work.Capability.SCREEN, co.sanaa.agent.core.work.Capability.NETWORK,
                            co.sanaa.agent.core.work.Capability.GROQ, co.sanaa.agent.core.work.Capability.CONSENT_TIER_2),
                        riskTier = co.sanaa.agent.core.work.RiskTier.MEDIUM)
                    if (existing == null) runtime.workQueue.offer(item)
                    runtime.safetyGovernor.writableDatabase.execSQL(
                        "UPDATE kind_breakers SET cooldown_until=0 WHERE kind='TIKTOK_POST_PUBLISH' AND last_trip_at<?", arrayOf(updated))
                    repairState.putString(key, "released")
                    runtime.evaluation.record("owner_import_repair_retry", key,
                        org.json.JSONObject().put("build_updated_at", updated).put("listing_id", payload.optString("listing_id")))
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_import_repair", key))
                    Log.i(TAG, "Import repair retry released: ${existing?.dedupeKey ?: key}")
                } finally { pending.finish() }
            }
            return
        }
        if(intent.action=="co.sanaa.agent.action.TEST_WHATSAPP_REVIEW_RESTORE") {
            val key=intent.getStringExtra("work_key").orEmpty()
            if(!key.startsWith("wa-inbound:")) return
            val runtime=AgentRuntime.get(context)
            val db=runtime.workQueue.writableDatabase
            val payload=db.rawQuery("SELECT payload FROM work_items WHERE dedupe_key=? AND kind='WA_REPLY_INBOUND' AND status='COMPLETED'",arrayOf(key)).use {
                if(it.moveToFirst()) org.json.JSONObject(it.getString(0)) else null
            }
            if(payload!=null) {
                payload.put("review_reason","Historical reply delivery was not proven; read-only reconciliation required before any further action")
                    .put("review_at",System.currentTimeMillis())
                db.execSQL("UPDATE work_items SET status='NEEDS_REVIEW',payload=?,in_flight_until=NULL WHERE dedupe_key=? AND status='COMPLETED'",arrayOf(payload.toString(),key))
            }
            runtime.evaluation.record("needs_review",key,org.json.JSONObject().put("kind","WA_REPLY_INBOUND").put("restored_historical",true))
            Log.i(TAG,"Historical inbound retained for review; no send queued")
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_OWNER_CADENCE_30") {
            val runtime=AgentRuntime.get(context)
            runtime.config.tikTokPostIntervalMinutes=30
            runtime.config.tikTokDailyCap=48
            runtime.evaluation.record("owner_cadence_update",fields=org.json.JSONObject().put("interval_minutes",30).put("daily_cap",48)
                .put("build","cadence-return-v2"))
            runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_cadence_update",""))
            Log.i(TAG,"Owner cadence applied: interval=30 minutes; daily cap=48")
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_EVALUATION_START") {
            val window = co.sanaa.agent.core.EvaluationJournal(context).start(intent.getLongExtra("duration_ms", 5 * 3_600_000L))
            Log.i(TAG, "Evaluation window=$window")
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_EVALUATION_HEALTH") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    val commercial = runtime.revenueOps.dashboard.build().filterValues { it is Number || it is Boolean }
                    runtime.evaluation.record("health", fields = org.json.JSONObject(runtime.workLoop.diagnostics()
                        .filterKeys { it != "lastSummary" }).put("pending", runtime.workQueue.pendingCount())
                        .put("commercial", org.json.JSONObject(commercial))
                        .put("social_states", runtime.tikTokSocialStore.summary().optJSONObject("states"))
                        .put("queue", runtime.workQueue.evaluationSnapshot()))
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_TIKTOK_SOCIAL") {
            Log.i(TAG, "TikTok social owner hook received")
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    if (intent.getBooleanExtra("enable_owner_policy", false)) {
                        runtime.config.tikTokSocialEnabled = true
                        runtime.config.tikTokCommentsEnabled = true
                        runtime.config.memoryBackupEnabled = true
                    }
                    if (intent.getBooleanExtra("verify_existing", false)) {
                        runtime.workLoop.pauseForInspection(180000)
                        runtime.queue.withExclusiveDeviceAction {
                            val row=runtime.tikTokSocialStore.readableDatabase.rawQuery(
                                "SELECT creator,payload,response FROM observations WHERE reserved_at>0 ORDER BY reserved_at DESC LIMIT 1",null
                            ).use { c -> if(c.moveToFirst()) Triple(c.getString(0),org.json.JSONObject(c.getString(1)),c.getString(2)) else null }
                            if(row!=null) {
                                val surface=co.sanaa.agent.actions.TikTokSocialSurface(runtime.actions)
                                val profile=surface.profile()
                                val query=row.first
                                var verified=false
                                if(profile!=null && surface.discover(query)) for(i in 0 until 4) {
                                    val post=surface.readPost()
                                    if(post!=null && post.creator==row.first && post.caption==row.second.optString("caption")) {
                                        val evidence=surface.verify(post,row.third,profile.optString("display_name"))
                                        verified=evidence.verified
                                        Log.i(TAG,"Existing TikTok comment read-only verification=$evidence")
                                        break
                                    }
                                    if(!surface.next()) break
                                }
                                runtime.actions.captureScreenshot("tiktok_existing_comment_read")
                                Log.i(TAG,"Existing TikTok comment checked; verified=$verified; no dispatch attempted")
                            }
                        }
                    } else if (intent.hasExtra("inspect_query")) {
                        runtime.workLoop.pauseForInspection(180000)
                        runtime.queue.withExclusiveDeviceAction {
                            val surface=co.sanaa.agent.actions.TikTokSocialSurface(runtime.actions)
                            check(runtime.workQueue.activeClaimCount()==0)
                            val query=intent.getStringExtra("inspect_query").orEmpty()
                            val searched=if(intent.getBooleanExtra("inspect_discover",false)) surface.discover(query) else surface.search(query)
                            runtime.evaluation.record("social_discovery_read",fields=org.json.JSONObject()
                                .put("opened",searched).put("post_readable",if(searched && intent.getBooleanExtra("inspect_discover",false)) surface.readPost()!=null else false)
                                .put("dispatch_started",false))
                            val evidence=runtime.actions.captureScreenshot("tiktok_social_search")
                            val screen=runtime.actions.snapshot()
                            Log.i(TAG, "TikTok search inspected=$searched; screenshot=${evidence.path}; labels=${screen.visibleText.take(30)}")
                        }
                    } else if (intent.getBooleanExtra("backup_only", false)) {
                        val result = runtime.memoryBackup.backupNow()
                        Log.i(TAG, "TikTok learning backup: success=${result.success}; social=${runtime.tikTokSocialStore.summary()}")
                    } else {
                        val offered = runtime.workQueue.offer(co.sanaa.agent.core.work.WorkItem(
                            dedupeKey = "owner-social-discovery-check:${java.time.LocalDate.now()}",
                            domain = co.sanaa.agent.core.work.Domain.TIKTOK,
                            kind = co.sanaa.agent.core.work.WorkKind.TIKTOK_COMMENT_REPLY,
                            payload = org.json.JSONObject().put("owner_always_on", true).put("manual_social_check", true),
                            baseValueKes = 1000.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 90,
                            requires = setOf(co.sanaa.agent.core.work.Capability.SCREEN, co.sanaa.agent.core.work.Capability.NETWORK),
                        ))
                        Log.i(TAG, "TikTok social policy enabled=${runtime.config.tikTokSocialEnabled}; queue=$offered")
                        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_social_check", ""))
                    }
                } catch (error: Exception) { Log.w(TAG, "TikTok social check: ${error.javaClass.simpleName}") }
                finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_OPERATIONAL_HEALTH_READ") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    val snapshot = runtime.health.snapshot()
                    runtime.evaluation.record("operational_health_read", fields = org.json.JSONObject()
                        .put("healthy", snapshot["healthy"]).put("blockers", org.json.JSONArray(snapshot["blockers"] as? List<*> ?: emptyList<Any>()))
                        .put("service_running", snapshot["serviceRunning"]).put("accessibility_bound", snapshot["accessibilityBound"])
                        .put("active_uncertain", runtime.memory.activeSideEffectTransactions().count { it.state == co.sanaa.agent.core.SideEffectState.UNCERTAIN }))
                } finally { pending.finish() }
            }
            return
        }
        if(intent.action == "co.sanaa.agent.action.TEST_BOUND_GROUP_READ") {
            if(!co.sanaa.agent.BuildConfig.DEBUG) return
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    kotlinx.coroutines.withTimeout(45_000) {
                        val runtime=AgentRuntime.get(context).awaitReady()
                        runtime.workLoop.pauseForInspection(120_000)
                        runtime.queue.withExclusiveDeviceAction {
                            check(runtime.workQueue.activeClaimCount()==0)
                            val entry=requireNotNull(runtime.contacts.byId(intent.getStringExtra("group_id").orEmpty()))
                            check(entry.isGroup)
                            val key=runtime.groupSettings.row(entry)["lastWorkKey"].toString()
                            val effect=requireNotNull(runtime.memory.findSideEffectTransaction(key))
                            check(effect.capability==co.sanaa.agent.core.CapabilityIds.BROADCAST_GROUP_WHATSAPP && effect.target==entry.displayName)
                            val payload=runtime.workQueue.readableDatabase.rawQuery("SELECT payload FROM work_items WHERE dedupe_key=?",arrayOf(key))
                                .use{check(it.moveToFirst());org.json.JSONObject(it.getString(0))}
                            check(payload.optString("group_id")==entry.id && payload.optString("shop_scope")==runtime.currentShopScope())
                            val caption=payload.getString("message")
                            val opened=runtime.actions.openWhatsAppGroup(entry.id,entry.displayName)
                            val proof=if(opened) runtime.actions.verifyCaptionedPhoto(entry.displayName,caption) else
                                co.sanaa.agent.core.VerificationEvidence.impossible("Exact group unavailable")
                            runtime.actions.captureScreenshot("bound_group_read")
                            runtime.evaluation.record("bound_group_read",key,org.json.JSONObject()
                                .put("group_id_hash",co.sanaa.agent.core.ContentHashing.hash(entry.id))
                                .put("caption_hash",co.sanaa.agent.core.ContentHashing.hash(caption))
                                .put("captioned_photo_row_observed",proof.verified).put("reason",proof.blocker.orEmpty())
                                .put("original_attempt_at",effect.createdAt).put("receipt_changed",false).put("dispatch_started",false))
                        }
                    }
                } catch(error: Exception) {
                    Log.i(TAG,"Bound group read held: ${error.javaClass.simpleName}; no dispatch or receipt change")
                } finally { pending.finish() }
            }
            return
        }
        if(intent.action == "co.sanaa.agent.action.TEST_OWN_STORY_PROFILE_READ") {
            if(!co.sanaa.agent.BuildConfig.DEBUG) return
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    kotlinx.coroutines.withTimeout(45_000) {
                        val runtime=AgentRuntime.get(context).awaitReady()
                        runtime.workLoop.pauseForInspection(120_000)
                        runtime.queue.withExclusiveDeviceAction {
                            check(runtime.workQueue.activeClaimCount()==0)
                            val profile=requireNotNull(co.sanaa.agent.actions.TikTokSocialSurface(runtime.actions).profile())
                            val handle=profile.optString("handle")
                            check(handle.equals(runtime.dailyPosting.tikTokHandle(),true))
                            val frame=co.sanaa.agent.services.AccessibilityAgentService.instance?.rootInActiveWindow?.let(runtime.actions::tikTokSoundFrame)
                            runtime.evaluation.record("own_story_profile_read",fields=org.json.JSONObject()
                                .put("account_matches",true).put("story_open_control_bound",
                                    co.sanaa.agent.actions.TikTokOwnStorySurface.openPoint(frame,handle)!=null)
                                .put("dispatch_started",false))
                            runtime.actions.captureScreenshot("own_story_profile_read")
                        }
                    }
                } catch(error:Exception) { Log.i(TAG,"Own Story profile inspection held: ${error.javaClass.simpleName}; no dispatch") }
                finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_VERIFIED_MEDIA_CLEANUP") {
            if (!co.sanaa.agent.BuildConfig.DEBUG) return
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime=AgentRuntime.get(context).awaitReady()
                    val result=co.sanaa.agent.actions.BoundMediaCleanupPolicy(
                        context.filesDir,runtime.memory,runtime.workQueue).reclaimOldVerified()
                    runtime.evaluation.record("verified_media_cleanup",fields=org.json.JSONObject(result))
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_RETIRE_OWNER_BACKLOG") {
            if (!co.sanaa.agent.BuildConfig.DEBUG || !intent.getBooleanExtra("acknowledge_unknown", false)) return
            val now=System.currentTimeMillis()
            val input=androidx.work.workDataOf("explicit_owner_retirement_v1" to true,
                "cutoff_at" to intent.getLongExtra("cutoff_at",now).coerceIn(1L,now),
                "enable_nightly" to intent.getBooleanExtra("enable_nightly",false),
                "owner_timezone" to (intent.getStringExtra("owner_timezone") ?: "Africa/Kampala"))
            val request=androidx.work.OneTimeWorkRequestBuilder<co.sanaa.agent.workers.OwnerBacklogCleanupWorker>()
                .setInputData(input).build()
            androidx.work.WorkManager.getInstance(context).enqueueUniqueWork("owner-backlog-cleanup",
                androidx.work.ExistingWorkPolicy.KEEP,request)
            Log.i(TAG,"Owner backlog cleanup queued as durable background work")
            return
        }
        if(intent.action == "co.sanaa.agent.action.ENABLE_BUSINESS_ACTIVITY_CYCLE") {
            if(!co.sanaa.agent.BuildConfig.DEBUG) return
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime=AgentRuntime.get(context).awaitReady()
                    runtime.activityCycle.enable()
                    val shorts=co.sanaa.agent.core.shorts.ShortsSettings(context)
                    if(shorts.enabled) {
                        runtime.dailyPosting.setMode("youtube","fixed")
                        shorts.set("youtubeDailyCap",runtime.config.tikTokDailyCap.coerceIn(1,144))
                        context.getSharedPreferences("youtube_shorts",Context.MODE_PRIVATE).edit().putLong("next_at",0L).commit()
                    }
                    check(context.getSharedPreferences("nightly_doctor",Context.MODE_PRIVATE).edit()
                        .putString("owner_timezone","Africa/Kampala").putBoolean("all_channel_backlog_cleanup",true).commit())
                    runtime.config.nightlyDoctorEnabled=true
                    runtime.evaluation.record("business_cycle_enabled",fields=org.json.JSONObject()
                        .put("interval_minutes",runtime.config.tikTokPostIntervalMinutes).put("nightly_cleanup",true)
                        .put("group_strategy","rotate_due_groups").put("unknown_receipts_preserved",true))
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("business_cycle_enabled",""))
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_ENABLE_NIGHTLY_GROUP_CLEANUP") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    runtime.config.nightlyDoctorEnabled = true
                    intent.getStringExtra("owner_timezone")?.let { timezone ->
                        val zone = java.time.ZoneId.of(timezone)
                        check(context.getSharedPreferences("nightly_doctor", Context.MODE_PRIVATE).edit()
                            .putString("owner_timezone", zone.id).commit())
                    }
                    val result = co.sanaa.agent.core.work.NightlyDoctorCleanup(context).run(runtime)
                    Log.i(TAG, "Owner enabled quiet-hours group cleanup: ${result.reason}")
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_START_FRESH_GROUP_CAMPAIGN") {
            val target = intent.getStringExtra(EXTRA_TARGET)?.trim().orEmpty()
            if (target.isBlank() || !intent.getBooleanExtra("acknowledge_unknown", false)) return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    val entry = runtime.contacts.listAll().singleOrNull { it.isGroup && it.displayName == target && it.canSend }
                        ?: return@launch
                    val restart = runtime.queue.withExclusiveDeviceAction {
                        co.sanaa.agent.core.OwnerGroupCampaignRestart(context).start(runtime, entry.id)
                    }
                    runtime.workQueue.offer(co.sanaa.agent.core.work.WorkItem(
                        dedupeKey = "owner-fresh-group:${entry.id}:${restart.at}",
                        domain = co.sanaa.agent.core.work.Domain.WHATSAPP,
                        kind = co.sanaa.agent.core.work.WorkKind.WA_BROADCAST,
                        payload = org.json.JSONObject().put("group_id", entry.id).put("group_target", target)
                            .put("owner_command", true).put("owner_always_on", true),
                        baseValueKes = 10_000.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 60,
                        requires = setOf(co.sanaa.agent.core.work.Capability.SCREEN, co.sanaa.agent.core.work.Capability.NETWORK,
                            co.sanaa.agent.core.work.Capability.CONSENT_TIER_2), riskTier = co.sanaa.agent.core.work.RiskTier.MEDIUM))
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_fresh_group", ""))
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (error: Exception) { Log.w(TAG, "Fresh group campaign refused: ${co.sanaa.agent.core.Redactor.safeDiagnostic(error)}") }
                finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_GROUP_PROMOTION") {
            val target = intent.getStringExtra(EXTRA_TARGET)?.trim().orEmpty()
            if (target.isBlank()) return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    val entry = runtime.contacts.listAll().singleOrNull { it.isGroup && it.displayName == target && it.canSend }
                    if(entry==null) { Log.w(TAG,"Group check held: exact permitted destination not found");return@launch }
                    if (!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppGroupsEnabled ||
                        !runtime.groupSettings.allows(entry, "promote")) {
                        Log.w(TAG,"Group check held: owner autopilot or destination promotion permission is off");return@launch
                    }
                    val offered=runtime.workQueue.offer(co.sanaa.agent.core.work.WorkItem(
                        dedupeKey = "owner-photo-group-check-v7:${co.sanaa.agent.BuildConfig.VERSION_CODE}:${java.time.LocalDate.now()}:${entry.id}",
                        domain = co.sanaa.agent.core.work.Domain.WHATSAPP,
                        kind = co.sanaa.agent.core.work.WorkKind.WA_BROADCAST,
                        payload = org.json.JSONObject().put("group_id", entry.id).put("group_target", target)
                            .put("owner_command", true).put("owner_always_on", true),
                        baseValueKes = 10_000.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 60,
                        requires = setOf(co.sanaa.agent.core.work.Capability.SCREEN, co.sanaa.agent.core.work.Capability.NETWORK, co.sanaa.agent.core.work.Capability.CONSENT_TIER_2),
                        riskTier = co.sanaa.agent.core.work.RiskTier.MEDIUM,
                    ))
                    Log.i(TAG,"Owner group task queued=$offered; existing delivery holds remain enforced")
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_group_check", ""))
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_WHATSAPP_STATUS_PROMOTION") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    if (!runtime.config.whatsAppAutomationEnabled || !runtime.config.whatsAppStatusEnabled ||
                        !runtime.config.ownerAllowsWork()) return@launch
                    val key = "owner-media-status-check-v5:${java.time.LocalDate.now()}"
                    val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
                    val cleared = runtime.safetyGovernor.clearMediaStatusCooldownTrippedBefore(updated)
                    runtime.evaluation.record("owner_status_preupdate_cooldown", fields = org.json.JSONObject()
                        .put("cleared", cleared).put("build_updated_at", updated))
                    // A supervised retry may release an unattempted policy deferral only.
                    // Never reset a claimed, failed, or uncertain publication.
                    runtime.workQueue.releaseUnattemptedOwnerMediaStatus(key)
                    val currentScope = runCatching { co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope }.getOrDefault("")
                    val savedCreative = runtime.workQueue.latestPreparedMediaStatus(currentScope)
                    val offered = runtime.workQueue.offer(co.sanaa.agent.core.work.WorkItem(
                        dedupeKey = key, domain = co.sanaa.agent.core.work.Domain.WHATSAPP,
                        kind = co.sanaa.agent.core.work.WorkKind.WA_BROADCAST,
                        payload = (savedCreative ?: org.json.JSONObject()).put("status_media", true).put("owner_command", true)
                            .put("owner_always_on", true),
                        baseValueKes = 10_000.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 75,
                        requires = setOf(co.sanaa.agent.core.work.Capability.SCREEN, co.sanaa.agent.core.work.Capability.NETWORK,
                            co.sanaa.agent.core.work.Capability.CONSENT_TIER_2),
                        riskTier = co.sanaa.agent.core.work.RiskTier.MEDIUM,
                    ))
                    runtime.evaluation.record("owner_status_check_queued", key,
                        org.json.JSONObject().put("offered", offered.toString()))
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_status_check", key))
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_TIKTOK_VERIFY_READ") {
            val caption = intent.getStringExtra("caption").orEmpty()
            if (caption.isBlank()) return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val evidence = co.sanaa.agent.actions.TargetBoundVerifiers(AccessibilityActions(context)).verifyTikTokPost(caption)
                    Log.i(TAG, "Read-only TikTok verification=$evidence")
                    if(evidence.verified && intent.getBooleanExtra("queue_story",false)) {
                        val runtime=AgentRuntime.get(context).awaitReady()
                        if(runtime.config.tikTokStoriesEnabled) runtime.workQueue.readableDatabase.rawQuery(
                            "SELECT dedupe_key,payload FROM work_items WHERE kind='TIKTOK_POST_PUBLISH' ORDER BY id DESC LIMIT 30",null
                        ).use { rows ->
                            while(rows.moveToNext()) {
                                val payload=org.json.JSONObject(rows.getString(1))
                                if(payload.optString("caption")==caption) {
                                    co.sanaa.agent.core.work.TikTokStoryWork.from(rows.getString(0),payload)?.let { runtime.workQueue.offer(it) }
                                    Log.i(TAG,"Story queued from exact read-verified feed caption")
                                    break
                                }
                            }
                        }
                    }
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_CHAT_NAVIGATION") {
            val target = intent.getStringExtra(EXTRA_TARGET)?.trim().orEmpty()
            if (target.isBlank()) return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val actions = AccessibilityActions(context)
                    val verified = actions.openWhatsAppTarget(target)
                    Log.i(TAG, "Read-only exact chat navigation verified=$verified stage=${actions.lastWhatsAppNavigationFailure}")
                    val content = intent.getStringExtra("content").orEmpty()
                    if (verified && content.isNotBlank()) {
                        val evidence = if (intent.getBooleanExtra("photo", false)) actions.verifyCaptionedPhoto(target, content)
                            else co.sanaa.agent.actions.TargetBoundVerifiers(actions).verifyWhatsAppSend(target, content)
                        Log.i(TAG, "Read-only WhatsApp delivery verification=$evidence")
                    }
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_JUMIA_REPAIR") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    if (!runtime.config.visionConsent) {
                        Log.i(TAG, "Jumia repair blocked: screenshot consent is not enabled")
                        return@launch
                    }
                    val model = intent.getStringExtra("vision_model").orEmpty()
                    if (runtime.config.groqVisionModel.isBlank() && model.matches(Regex("[A-Za-z0-9._/-]{1,160}"))) runtime.config.groqVisionModel = model
                    runtime.workQueue.offer(co.sanaa.agent.core.work.WorkItem(
                        dedupeKey = "jumia-repair:${System.currentTimeMillis()}", domain = co.sanaa.agent.core.work.Domain.INTERNAL,
                        kind = co.sanaa.agent.core.work.WorkKind.JUMIA_CAPTURE,
                        payload = org.json.JSONObject().put("owner_always_on", true),
                        baseValueKes = 1000.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 180,
                        requires = setOf(co.sanaa.agent.core.work.Capability.SCREEN, co.sanaa.agent.core.work.Capability.NETWORK),
                    ))
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("jumia_repair", ""))
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_SOKO_LOGIN_READ") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    val ok = runtime.queue.withExclusiveDeviceAction {
                        val actions = AccessibilityActions(context)
                        actions.recoverSokoHome(runtime.sokoPin())
                    }
                    if (ok) runtime.sokoCredentialGate.recordLoginAccepted()
                    Log.i(TAG, "Owner-authorized Terminal login read: homeVerified=$ok")
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_READINESS") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    val status = runtime.vault.status(AgentRuntime.SOKO_PIN_ID)
                    Log.i(TAG, "Readiness: terminalCredential=$status; visionConsent=${runtime.config.visionConsent}; visionModelConfigured=${runtime.config.groqVisionModel.isNotBlank()}; visionBlocker=${runtime.groq.visionConfigurationBlocker()}; queueCounts=${runtime.workQueue.dashboard()["counts"]}; growth=${runtime.growthStore.dashboard().filterKeys { it in setOf("promotionOutcomes", "replyOutcomes") }}")
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_GROWTH_REVIEW") {
            val pending = goAsync()
            val receipt = co.sanaa.agent.core.growth.BoundedBroadcastReceipt(CoroutineScope(Dispatchers.Default)) { pending.finish() }
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    var runtime: AgentRuntime? = null
                    val outcome = co.sanaa.agent.core.growth.GuardedGrowthReview.run {
                        val ready = AgentRuntime.get(context).awaitReady()
                        runtime = ready
                        val offerings = ready.soko.promotableOfferings()
                        co.sanaa.agent.core.growth.MarketGrowthReview(ready.memory, ready.marketAnalyzer, ready.growthStore).review(offerings)
                    }
                    when (outcome) {
                        is co.sanaa.agent.core.growth.GuardedGrowthReview.Outcome.Complete ->
                            Log.i(TAG, "Read-only growth review: ${outcome.report.optString("summary")}")
                        is co.sanaa.agent.core.growth.GuardedGrowthReview.Outcome.Held -> {
                            Log.i(TAG, "Read-only growth review held: ${outcome.reasonCode}; shop/catalogue verification remains required")
                            runtime?.evaluation?.record("growth_review_held", fields=org.json.JSONObject()
                                .put("reason_code", outcome.reasonCode).put("report_completed", false)
                                .put("external_dispatch_started", false))
                        }
                    }
                } finally { receipt.finish() }
            }
            return
        }
        if (intent.action == "co.sanaa.agent.action.TEST_JIJI_READ") {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val runtime = AgentRuntime.get(context).awaitReady()
                    if(intent.getBooleanExtra("enable_automatic",false)) runtime.config.jijiScrapingEnabled=true
                    val query=intent.getStringExtra("query").orEmpty().trim().take(120)
                    runtime.workQueue.offer(co.sanaa.agent.core.work.WorkItem(
                        dedupeKey = "jiji-repair-check:${System.currentTimeMillis()}",
                        domain = co.sanaa.agent.core.work.Domain.INTERNAL,
                        kind = co.sanaa.agent.core.work.WorkKind.JIJI_SCRAPE,
                        payload = org.json.JSONObject().put("catalogue_research",query.isBlank()).put("query",query),
                        baseValueKes = 10_000.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120,
                        requires = setOf(co.sanaa.agent.core.work.Capability.SCREEN, co.sanaa.agent.core.work.Capability.NETWORK),
                    ))
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("jiji_read_check", ""))
                } finally { pending.finish() }
            }
            return
        }
        if (intent.action == ACTION_WORK_LOOP_WAKE) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                val runtime = AgentRuntime.get(context).awaitReady()
                runtime.workLoop.wake(
                    co.sanaa.agent.core.work.WakeReason.ExternalEvent("supervised_device_test", ""),
                )
                Log.i(TAG, "Governed work loop wake requested for supervised device test")
                pending.finish()
            }
            return
        }
        if (intent.action == ACTION_TIKTOK_PREPARE) {
            val savedMedia=intent.getStringExtra("saved_media").orEmpty()
            if(savedMedia.matches(Regex("[a-f0-9]{64}\\.(mp4|jpg)"))) {
                val file=java.io.File(context.filesDir,"amara-creative-library/$savedMedia")
                if(!file.isFile) return
                val shared=co.sanaa.agent.actions.BoundTikTokMedia.prepare(java.io.File(context.filesDir,
                    if(file.extension=="mp4") "tiktok-bound-video" else "tiktok-bound-media"),
                    "inspection:$savedMedia",extension=file.extension,maxBytes=40*1024*1024) { file.readBytes() }
                val uri=androidx.core.content.FileProvider.getUriForFile(context,"${context.packageName}.files",shared)
                context.grantUriPermission("com.zhiliaoapp.musically",uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent(Intent.ACTION_SEND).apply {
                    type=if(file.extension=="mp4") "video/mp4" else "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM,uri)
                    clipData=android.content.ClipData.newRawUri("Ad",uri)
                    setPackage("com.zhiliaoapp.musically")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
                return
            }
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                val runtime = AgentRuntime.get(context).awaitReady()
                val candidate = runCatching {
                    runtime.soko.activeListings()
                        .filter { !it.imageUrl.isNullOrBlank() }
                        .maxWithOrNull(compareBy<co.sanaa.agent.api.SokoListing> { it.viewCount }.thenBy { it.photoCount })
                }.getOrNull()
                if (candidate == null) {
                    Log.w(TAG, "TikTok canary preparation failed: no active Soko listing with media")
                } else {
                    val content = try { co.sanaa.agent.modules.TikTokProductContent.from(candidate, runtime.config.publicAdWhatsApp, runtime.config.businessName) }
                    catch(cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch(_: co.sanaa.agent.modules.AdHeadlineUnavailable) { null }
                    if (content == null) { Log.w(TAG, "Ad preview refused: missing catalogue facts"); pending.finish(); return@launch }
                    val caption = content.caption
                    val previewAd=if(intent.getBooleanExtra("static_preview",false)) content.ad.copy(format="photo") else content.ad
                    val previewFile=runtime.actions.prepareBoundTikTokAd(content.imageUrl, "owner-ad-preview:${content.fingerprint}:${previewAd.format}:${intent.getStringExtra("preview_id").orEmpty()}", previewAd)
                    if(intent.getBooleanExtra("open_editor",false)) {
                        val uri=androidx.core.content.FileProvider.getUriForFile(context,"${context.packageName}.files",previewFile)
                        context.startActivity(Intent(Intent.ACTION_SEND).apply {
                            type=if(previewFile.extension=="mp4") "video/mp4" else "image/jpeg"
                            putExtra(Intent.EXTRA_STREAM,uri)
                            setPackage("com.zhiliaoapp.musically")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        })
                    }
                    Log.i(TAG, "Ad preview ready: headline=${content.ad.headline}; price=${content.ad.price}; WhatsApp configured=${content.ad.whatsapp != null}")
                    run {
                        ModuleStateStore(context).apply {
                            putString(TIKTOK_LISTING_ID, candidate.id)
                            putString(TIKTOK_LISTING_TITLE, candidate.title)
                            putString(TIKTOK_CAPTION, caption)
                        }
                        Log.i(TAG, "TikTok canary ready listing=${candidate.id} title=${candidate.title} caption=$caption")
                    }
                }
                pending.finish()
            }
            return
        }
        if (intent.action == ACTION_TIKTOK_POST_CANARY) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                val runtime = AgentRuntime.get(context).awaitReady()
                val state = ModuleStateStore(context)
                val listingId = state.string(TIKTOK_LISTING_ID).trim()
                val caption = state.string(TIKTOK_CAPTION).trim()
                if (listingId.isBlank() || caption.isBlank()) {
                    Log.w(TAG, "TikTok canary refused: prepare an exact candidate first")
                } else {
                    val item = co.sanaa.agent.core.work.WorkItem(
                        dedupeKey = "owner-tiktok-canary:$listingId:${System.currentTimeMillis()}",
                        domain = co.sanaa.agent.core.work.Domain.TIKTOK,
                        kind = co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH,
                        payload = org.json.JSONObject().put("listing_id", listingId).put("caption", caption).put("owner_canary", true),
                        baseValueKes = 10_000.0,
                        urgencyHalfLifeHours = 1.0,
                        estimatedScreenSeconds = 120,
                        requires = setOf(
                            co.sanaa.agent.core.work.Capability.SCREEN,
                            co.sanaa.agent.core.work.Capability.NETWORK,
                            co.sanaa.agent.core.work.Capability.GROQ,
                            co.sanaa.agent.core.work.Capability.CONSENT_TIER_2,
                        ),
                        riskTier = co.sanaa.agent.core.work.RiskTier.MEDIUM,
                    )
                    val existing = runtime.workQueue.allPending().firstOrNull {
                        it.kind == co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH &&
                            it.payload.optBoolean("owner_canary", false) &&
                            it.payload.optString("listing_id") == listingId
                    }
                    val offered = if (existing != null) {
                        runtime.workQueue.requeue(existing.dedupeKey, System.currentTimeMillis(), existing.attempt)
                        co.sanaa.agent.core.work.WorkQueue.OfferResult.DEDUPED
                    } else {
                        runtime.workQueue.offer(item)
                    }
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_tiktok_canary", listingId))
                    Log.i(TAG, "TikTok canary queued result=$offered listing=$listingId title=${state.string(TIKTOK_LISTING_TITLE)}")
                }
                pending.finish()
            }
            return
        }
        if (intent.action == ACTION_READ_CHATS) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                val groupsOnly = intent.getBooleanExtra(EXTRA_GROUPS_ONLY, false)
                val chats = runCatching { AccessibilityActions(context).discoverWhatsAppChats(groupsOnly = groupsOnly) }.getOrDefault(emptyList())
                Log.i(TAG, "WhatsApp read-only discovery groupsOnly=$groupsOnly count=${chats.size} labels=${chats.joinToString(" | ")}")
                pending.finish()
            }
            return
        }
        if (intent.action == ACTION_MONITOR) {
            val target = intent.getStringExtra(EXTRA_TARGET)?.trim().orEmpty()
            if (target.isNotBlank()) {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    val runtime = AgentRuntime.get(context)
                    // Single authority: the durable ContactDirectory identity receives the
                    // MONITOR grant (legacy preference lists are never written).
                    val resolution = runtime.contacts.resolve(co.sanaa.agent.core.ContactQuery(name = target))
                    val entryId = when (resolution) {
                        is co.sanaa.agent.core.Resolution.Unique -> resolution.entry.id
                        else -> runtime.contacts.upsert(
                            co.sanaa.agent.core.DirectoryEntry(
                                id = "", displayName = target,
                                normalizedPhone = co.sanaa.agent.core.Normalizer.normalizeUganda(target),
                                aliases = emptySet(), isGroup = false,
                                source = co.sanaa.agent.core.EntrySource.OWNER_CREATED,
                                lastVerifiedAt = System.currentTimeMillis(),
                                ambiguity = co.sanaa.agent.core.Ambiguity.UNIQUE,
                                classification = co.sanaa.agent.core.Classification.UNKNOWN,
                                commercialConsent = co.sanaa.agent.core.CommercialConsent.UNKNOWN,
                                permissions = co.sanaa.agent.core.ContactDirectoryStore.operationsForLevel(co.sanaa.agent.core.ContactPermission.NONE),
                                whatsappSurfaceEvidence = null, revocationEvidence = null,
                            ),
                        ).id
                    }
                    val outcome = runtime.sideEffects.execute(
                        capabilityId = co.sanaa.agent.core.CapabilityIds.MONITOR_WHATSAPP,
                        idempotencyKey = "poc-monitor:$target",
                        target = target,
                        content = target,
                        initiator = co.sanaa.agent.core.Initiator.INTERNAL_RUNTIME,
                        act = { runtime.contacts.setPermission(entryId, co.sanaa.agent.core.Operation.MONITOR, true); true },
                        verify = {
                            val granted = runtime.contacts.byId(entryId)?.canMonitor == true
                            co.sanaa.agent.core.VerificationEvidence(granted, if (granted) 1.0 else 0.0, "co.sanaa.agent", "monitoring_enabled", System.currentTimeMillis())
                        },
                    )
                    Log.i(TAG, "WhatsApp monitoring verified=${outcome.verified} for $target")
                    pending.finish()
                }
            }
            return
        }
        if (intent.action == ACTION_READ_GROUP) {
            val target = intent.getStringExtra(EXTRA_TARGET)?.trim().orEmpty()
            if (target.isBlank()) return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                val labels = runCatching { AccessibilityActions(context).readWhatsAppGroupParticipants(target) }.getOrDefault(emptyList())
                Log.i(TAG, "WhatsApp group read target=$target count=${labels.size} labels=${labels.joinToString(" | ")}")
                pending.finish()
            }
            return
        }
        if (intent.action == ACTION_ATTACHMENT) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                val directory = File(context.cacheDir, "agent-creatives").apply { mkdirs() }
                val file = File(directory, "amara-whatsapp-test.png")
                val bitmap = Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).apply {
                    drawColor(Color.rgb(8, 10, 10))
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(80, 227, 194); textAlign = Paint.Align.CENTER }
                    paint.textSize = 80f
                    drawText("AMARA", 360f, 320f, paint)
                    paint.textSize = 34f
                    drawText("WhatsApp attachment test", 360f, 390f, paint)
                }
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val runtime = AgentRuntime.get(context)
                val outcome = runtime.queue.withExclusiveDeviceAction {
                    runtime.sideEffects.execute(
                        capabilityId = co.sanaa.agent.core.CapabilityIds.SEND_WHATSAPP_ATTACHMENT,
                        idempotencyKey = "poc-attachment:${System.currentTimeMillis()}",
                        target = CONTACT_NAME,
                        content = "attachment:amara-whatsapp-test.png",
                        initiator = co.sanaa.agent.core.Initiator.INTERNAL_RUNTIME,
                        inputs = mapOf("target" to CONTACT_NAME, "content" to "Amara attachment test"),
                        act = { AccessibilityActions(context).transacted { sendWhatsAppAttachment(CONTACT_NAME, uri, "image/png", "Amara attachment test") } },
                        verify = { co.sanaa.agent.actions.TargetBoundVerifiers(AccessibilityActions(context)).verifyAttachment(CONTACT_NAME, "Amara attachment test") },
                    )
                }
                Log.i(TAG, "WhatsApp attachment test verified=${outcome.verified} state=${outcome.javaClass.simpleName} target=$CONTACT_NAME")
                pending.finish()
            }
            return
        }
        if (intent.action == ACTION_STUDIO_SHARE) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                val result = AgentRuntime.get(context).queue.withExclusiveDeviceAction {
                    AgentRuntime.get(context).studioSharing.shareOne(CONTACT_NAME)
                }
                Log.i(TAG, "Soko Studio share success=${result.success} product=${result.productName} summary=${result.summary}")
                pending.finish()
            }
            return
        }
        if (intent.action == ACTION_CONFIRM_STUDIO_SHARE) {
            val result = AgentRuntime.get(context).studioSharing.confirmVisibleShare(CONTACT_NAME, "Thermal Mini Printer")
            Log.i(TAG, "Soko Studio visible confirmation success=${result.success} summary=${result.summary}")
            return
        }
        if (intent.action != ACTION_SEND) return
        val encoded = intent.getStringExtra(EXTRA_MESSAGE_BASE64)
        val message = if (encoded.isNullOrBlank()) {
            intent.getStringExtra(EXTRA_MESSAGE)?.trim().orEmpty()
        } else {
            runCatching { String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8) }.getOrDefault("").trim()
        }
        if (message.isBlank() || message.length > 1_000) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val runtime = AgentRuntime.get(context)
            val actions = AccessibilityActions(context)
            val target = intent.getStringExtra(EXTRA_TARGET)?.trim().orEmpty().ifBlank { CONTACT_NAME }
            val outcome = runtime.queue.withExclusiveDeviceAction {
                runtime.sideEffects.execute(
                    capabilityId = co.sanaa.agent.core.CapabilityIds.REPLY_WHATSAPP,
                    idempotencyKey = "poc-send:${target}:${message.hashCode()}",
                    target = target,
                    content = message,
                    inputs = mapOf("target" to target, "content" to message, "shop_scope" to runtime.currentShopScope()),
                    initiator = co.sanaa.agent.core.Initiator.INTERNAL_RUNTIME,
                    act = { actions.transacted { sendToWhatsAppContact(target, message) } },
                    verify = { co.sanaa.agent.actions.TargetBoundVerifiers(actions).verifyWhatsAppSend(target, message) },
                )
            }
            val state = ModuleStateStore(context)
            val verified = outcome is co.sanaa.agent.core.SideEffectOutcome.Verified
            val sent = verified || outcome is co.sanaa.agent.core.SideEffectOutcome.Uncertain
            state.putString("poc_status", if (verified) "verified" else if (sent) "sent_unverified" else "failed")
            state.putString("poc_message", message)
            Log.i(TAG, "WhatsApp proof-of-concept target=$target status=${state.string("poc_status")}")
            pending.finish()
        }
    }

    companion object {
        const val ACTION_SEND = "co.sanaa.agent.action.POC_WHATSAPP_SEND"
        const val ACTION_READ_CHATS = "co.sanaa.agent.action.TEST_WHATSAPP_READ_CHATS"
        const val ACTION_MONITOR = "co.sanaa.agent.action.TEST_WHATSAPP_MONITOR"
        const val ACTION_READ_GROUP = "co.sanaa.agent.action.TEST_WHATSAPP_READ_GROUP"
        const val ACTION_ATTACHMENT = "co.sanaa.agent.action.TEST_WHATSAPP_ATTACHMENT"
        const val ACTION_STUDIO_SHARE = "co.sanaa.agent.action.TEST_SOKO_STUDIO_SHARE"
        const val ACTION_CONFIRM_STUDIO_SHARE = "co.sanaa.agent.action.TEST_CONFIRM_STUDIO_SHARE"
        const val ACTION_WORK_LOOP_WAKE = "co.sanaa.agent.action.TEST_WORK_LOOP_WAKE"
        const val ACTION_TIKTOK_PREPARE = "co.sanaa.agent.action.TEST_TIKTOK_SOKO_PREPARE"
        const val ACTION_TIKTOK_POST_CANARY = "co.sanaa.agent.action.TEST_TIKTOK_SOKO_POST"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_MESSAGE_BASE64 = "message_base64"
        const val EXTRA_TARGET = "target"
        const val EXTRA_GROUPS_ONLY = "groups_only"
        const val CONTACT_NAME = "Sanaa Office Airtel"
        private const val TIKTOK_LISTING_ID = "poc_tiktok_listing_id"
        private const val TIKTOK_LISTING_TITLE = "poc_tiktok_listing_title"
        private const val TIKTOK_CAPTION = "poc_tiktok_caption"
        private const val TAG = "SanaaAgentPOC"
    }
}
