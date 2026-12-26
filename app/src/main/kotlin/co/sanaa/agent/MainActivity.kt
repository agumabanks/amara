package co.sanaa.agent

import co.sanaa.agent.core.promote.*
import android.content.Intent
import android.app.Activity
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import co.sanaa.agent.api.GroqClient
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.Initiator
import co.sanaa.agent.core.ModuleStateStore
import co.sanaa.agent.core.SideEffectOutcome
import co.sanaa.agent.core.SecureConfig
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.AutonomyController
import co.sanaa.agent.core.CommandExecutor
import co.sanaa.agent.core.ContactPermission
import co.sanaa.agent.core.RuntimePhase
import co.sanaa.agent.core.RuntimeStatusBus
import co.sanaa.agent.core.Redactor
import co.sanaa.agent.core.WorkStatus
import co.sanaa.agent.permissions.PermissionManager
import co.sanaa.agent.permissions.SelfHealingPermissionManager
import co.sanaa.agent.services.AgentService
import co.sanaa.agent.workers.AgentWorkScheduler
import co.sanaa.agent.workers.OwnerCommandWorker
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class MainActivity : FlutterActivity() {
    private lateinit var permissions: PermissionManager
    private lateinit var config: SecureConfig
    private lateinit var lightweightState: ModuleStateStore
    private val runtime: AgentRuntime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AgentRuntime.get(applicationContext)
    }
    private val statusRefresher by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        co.sanaa.agent.core.RuntimeStatusRefresher(applicationContext)
    }
    private val mediaCleanup by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        co.sanaa.agent.actions.BoundMediaCleanupPolicy(applicationContext.filesDir, runtime.memory, runtime.workQueue)
    }
    private var pendingAttachmentResult: MethodChannel.Result? = null
    private var pendingFolderResult: MethodChannel.Result? = null
    private var pendingContactResult: MethodChannel.Result? = null
    private var ownerAuthorization: co.sanaa.agent.core.owner.OwnerAuthorizationFlow? = null
    private var accessibilityPromptShown = false
    private var accessibilityPrompt: android.app.AlertDialog? = null
    private val accessibilityPromptHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val accessibilityPromptCheck = Runnable { checkAccessibilityRecovery() }

    private fun checkAccessibilityRecovery() {
        if (isFinishing || isDestroyed || !::permissions.isInitialized) return
        val on = co.sanaa.agent.core.OwnerPower(applicationContext).isOn()
        val ready = permissions.statusMap()["accessibility"] == true &&
            co.sanaa.agent.services.AccessibilityAgentService.isBound()
        if (!on || ready) {
            accessibilityPromptShown = false
            accessibilityPrompt?.dismiss()
            accessibilityPrompt = null
            return
        }
        if (accessibilityPromptShown) {
            if (accessibilityPrompt?.isShowing == true)
                accessibilityPromptHandler.postDelayed(accessibilityPromptCheck, 1500L)
            return
        }
        accessibilityPromptShown = true
        accessibilityPrompt = android.app.AlertDialog.Builder(this)
            .setTitle("Turn on Amara phone access")
            .setMessage("Amara is On, but Android Accessibility is not connected. Open Accessibility settings, select Sanaa Agent and enable its service. If it is already enabled, turn it off and back on. Amara will check the connection when you return.")
            .setPositiveButton("Open settings") { _, _ -> permissions.openAccessibilitySettings() }
            .setNegativeButton("Later", null)
            .show()
        // Binding can finish after onResume. Dismiss a stale recovery prompt without
        // asking the owner to toggle a service that is already connected.
        accessibilityPromptHandler.postDelayed(accessibilityPromptCheck, 1500L)
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        co.sanaa.agent.core.UiStartupWindow.begin()
        permissions = PermissionManager(this)
        config = SecureConfig(this)
        lightweightState = ModuleStateStore(this)
        // AgentRuntime performs durable-ledger recovery and secret/contact
        // migrations. Never construct it on Android's UI thread: a large
        // production ledger otherwise leaves Flutter on a blank launch frame.
        CoroutineScope(Dispatchers.IO).launch {
            val initialized = runtime
            statusRefresher.start()
            withContext(Dispatchers.Main) {
                ensureAgentRunning()
                handleTestCommand(intent)
                handleTikTokTest(intent)
            }
            // Device startup and the first status frame must not wait for a
            // remote configuration request. BackendSync retains its own guards.
            runCatching { initialized.backend.registerAndSync() }
        }
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL).setMethodCallHandler { call, result ->
            when (call.method) {
                "learningInvestigationHistory" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val history=co.sanaa.agent.core.knowledge.LearningInvestigationService(applicationContext).recent()
                        withContext(Dispatchers.Main) { result.success(history.toString()) }
                    } catch(_:Exception) {
                        withContext(Dispatchers.Main) { result.error("INVESTIGATION_HISTORY_UNAVAILABLE","Saved proposals could not be verified. Existing records are kept.",null) }
                    }
                }
                "proposeLearningInvestigation" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val service=co.sanaa.agent.core.knowledge.LearningInvestigationService(applicationContext)
                        val prepared=service.prepare();val c=prepared.context
                        val request=co.sanaa.agent.core.owner.OwnerActionChallenge.Request(
                            co.sanaa.agent.core.owner.OwnerActionChallenge.Purpose.PROPOSE_LEARNING_INVESTIGATION,c.scope,1,
                            ContentHashing.hash("investigation-v1:${c.scope}:${c.generation}:${c.snapshotHash}:${c.endpoint}:${c.model}"))
                        withContext(Dispatchers.Main) {
                            val flow=ownerAuthorization ?: co.sanaa.agent.core.owner.OwnerAuthorizationFlow(this@MainActivity).also { ownerAuthorization=it }
                            flow.request(request,"Send one bounded snapshot of coded work evidence for ${prepared.name} to api.groq.com using model ${c.model}. It contains pseudonymous case/receipt references, timestamps, build and reported failure codes; no chat, phone, names or media. One provider attempt only. Output is an unreviewed investigation, not a verified cause or permission to change anything. Stopping receipt observations invalidates this request; sent data cannot be recalled.",result) {
                                service.generate(prepared).toString()
                            }
                        }
                    } catch(_:Exception) {
                        withContext(Dispatchers.Main) { result.error("INVESTIGATION_UNAVAILABLE","A verified business, active recording consent, reviewable evidence and configured official Groq model are required. No proposal is confirmed.",null) }
                    }
                }
                "learningReviewStatus", "stopReceiptLearning" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val service=co.sanaa.agent.core.knowledge.LearningReviewService(applicationContext)
                        val payload=if(call.method=="stopReceiptLearning")service.stop() else service.status()
                        withContext(Dispatchers.Main) { result.success(payload.toString()) }
                    } catch(_:Exception) {
                        withContext(Dispatchers.Main) { result.error("LEARNING_REVIEW_UNAVAILABLE","Recording or review could not be verified. Existing history is retained.",null) }
                    }
                }
                "allowReceiptLearning" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val service=co.sanaa.agent.core.knowledge.LearningReviewService(applicationContext)
                        val prepared=service.prepare()
                        val request=co.sanaa.agent.core.owner.OwnerActionChallenge.Request(
                            co.sanaa.agent.core.owner.OwnerActionChallenge.Purpose.RECORD_CANONICAL_RECEIPT_OBSERVATIONS,
                            prepared.scope,3,ContentHashing.hash("receipt-observation-v3:${prepared.scope}:${prepared.generation}:7"))
                        withContext(Dispatchers.Main) {
                            val flow=ownerAuthorization ?: co.sanaa.agent.core.owner.OwnerAuthorizationFlow(this@MainActivity).also { ownerAuthorization=it }
                            flow.request(request,"Record local coded receipt outcomes, executor-reported failure categories and retry attempts for ${prepared.name} for 7 days. No chat text, prompts, names, media or external model processing in these observations. Stopping collection retains history. Receipts do not prove correct answers or improvement; no rules change automatically.",result) {
                                service.allow(prepared).toString()
                            }
                        }
                    } catch(_:Exception) {
                        withContext(Dispatchers.Main) { result.error("LEARNING_CONSENT_UNAVAILABLE","Current business or recording consent changed. Open Soko Terminal to verify the business, then try again.",null) }
                    }
                }
                "businessChannelInventory" -> CoroutineScope(Dispatchers.IO).launch {
                    val payload = co.sanaa.agent.core.business.KnownChannelInventory(applicationContext).snapshot()
                    withContext(Dispatchers.Main) { result.success(payload) }
                }
                "businessDraftPracticeStatus", "revokeBusinessDraftPractice" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val id=call.argument<String>("businessId").orEmpty();val revision=call.argument<Int>("revision") ?: 0
                        val practice=co.sanaa.agent.core.business.BusinessDraftPractice(applicationContext)
                        val payload=if(call.method=="revokeBusinessDraftPractice") { practice.revoke(id);org.json.JSONObject().put("revoked",true) }
                            else practice.status(id,revision)
                        withContext(Dispatchers.Main) { result.success(payload.toString()) }
                    } catch(_:Exception) {
                        withContext(Dispatchers.Main) { result.error("PRACTICE_DIAGNOSTICS_UNAVAILABLE","Practice diagnostics could not be verified. No production score is available.",null) }
                    }
                }
                "allowBusinessDraftPractice" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val id=call.argument<String>("businessId").orEmpty();val revision=call.argument<Int>("revision") ?: 0
                        val profile=co.sanaa.agent.core.business.BusinessProfileStore(applicationContext).read(id) ?: error("PROFILE_MISSING")
                        check(profile.getInt("revision")==revision)
                        val practice=co.sanaa.agent.core.business.BusinessDraftPractice(applicationContext)
                        val generation=practice.generation(id)
                        val request=co.sanaa.agent.core.owner.OwnerActionChallenge.Request(
                            co.sanaa.agent.core.owner.OwnerActionChallenge.Purpose.RECORD_PUBLIC_DRAFT_PRACTICE,id,revision,
                            ContentHashing.hash("LOCAL_DRAFT_PRACTICE:$id:$revision:$generation:7"))
                        withContext(Dispatchers.Main) {
                            val flow=ownerAuthorization ?: co.sanaa.agent.core.owner.OwnerAuthorizationFlow(this@MainActivity).also { ownerAuthorization=it }
                            flow.request(request,"Record local practice draft-request timing, coded blockers and saved-artifact references for this profile for 7 days. No prompts, names, chats or generated copy in these counters. Practice data is not real pilot proof or a production score. Revocation stops future collection; history stays retained.",result) {
                                practice.grant(id,revision,generation,7);practice.status(id,revision).toString()
                            }
                        }
                    } catch(_:Exception) {
                        withContext(Dispatchers.Main) { result.error("PRACTICE_CONSENT_UNAVAILABLE","Reopen the saved business before granting local practice recording.",null) }
                    }
                }
                "businessMarketingStatus", "businessMarketingDraftHistory", "revokeBusinessMarketingDrafts", "generateBusinessMarketingDraft" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val id=call.argument<String>("businessId").orEmpty()
                        val revision=call.argument<Int>("revision") ?: 0
                        val service=co.sanaa.agent.core.business.BusinessMarketingService(applicationContext)
                        val payload=when(call.method) {
                            "businessMarketingDraftHistory" -> service.recent(id,revision)
                            "revokeBusinessMarketingDrafts" -> { service.revoke(id); org.json.JSONObject().put("revoked",true) }
                            "generateBusinessMarketingDraft" -> service.generate(co.sanaa.agent.core.business.BusinessMarketingContract.Request(id,revision,
                                co.sanaa.agent.core.business.BusinessMarketingContract.Channel.valueOf(call.argument<String>("channel").orEmpty()),
                                co.sanaa.agent.core.business.BusinessMarketingContract.Language.valueOf(call.argument<String>("language").orEmpty())))
                            else -> service.status(id,revision)
                        }
                        withContext(Dispatchers.Main) { result.success(payload.toString()) }
                    } catch(_:Exception) {
                        withContext(Dispatchers.Main) { result.error("BUSINESS_DRAFT_UNAVAILABLE",
                            "Drafting could not complete. Check current fact review, public-data consent, owner power and model configuration. Nothing was posted or sent to a customer.",null) }
                    }
                }
                "allowBusinessMarketingDrafts" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val id=call.argument<String>("businessId").orEmpty();val revision=call.argument<Int>("revision") ?: 0
                        val days=call.argument<Int>("validDays") ?: 0;require(days in 1..30)
                        val service=co.sanaa.agent.core.business.BusinessMarketingService(applicationContext)
                        val prepared=service.prepare(id,revision)
                        val request=co.sanaa.agent.core.owner.OwnerActionChallenge.Request(
                            co.sanaa.agent.core.owner.OwnerActionChallenge.Purpose.ALLOW_PUBLIC_BUSINESS_MODEL_DRAFTS,id,revision,
                            ContentHashing.hash("${prepared.scope}:${prepared.generation}:$days"))
                        withContext(Dispatchers.Main) {
                            val flow=ownerAuthorization ?: co.sanaa.agent.core.owner.OwnerAuthorizationFlow(this@MainActivity).also { ownerAuthorization=it }
                            flow.request(request,"Allow this business's reviewed PUBLIC facts to be sent to api.groq.com, model ${prepared.scope.model}, for marketing drafts for $days days. No private chats/screenshots. No posting, customer messages or paid ads. Revocation stops future requests; already sent data cannot be recalled.",result) {
                                service.grant(prepared,days).toString()
                            }
                        }
                    } catch(_:Exception) {
                        withContext(Dispatchers.Main) { result.error("BUSINESS_DRAFT_CONSENT_UNAVAILABLE",
                            "Review the current public business facts and configured model before granting draft-processing consent.",null) }
                    }
                }
                "reviewWhatsAppSession" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        require(call.argument<Boolean>("accountChecked") == true)
                        val guard = co.sanaa.agent.actions.WhatsAppSessionGuard
                        val shop = co.sanaa.agent.core.TerminalShopIdentity.readFresh(applicationContext)
                        val request = guard.reviewRequest(applicationContext, shop.scope)
                        withContext(Dispatchers.Main) {
                            val flow = ownerAuthorization ?: co.sanaa.agent.core.owner.OwnerAuthorizationFlow(this@MainActivity).also { ownerAuthorization = it }
                            flow.request(request, "Confirm you checked the intended regular WhatsApp account for ${shop.name}. Only new eligible work may resume. Existing settings stay unchanged.", result) {
                                val current = co.sanaa.agent.core.TerminalShopIdentity.readFresh(applicationContext)
                                guard.recordReview(applicationContext, current.scope, request)
                                true
                            }
                        }
                    } catch (_: Exception) {
                        withContext(Dispatchers.Main) { result.error("WHATSAPP_REVIEW_UNAVAILABLE", "Check Terminal and open Chats in regular WhatsApp before reviewing.", null) }
                    }
                }
                "reviewYouTubePolicy" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        require(call.argument<Boolean>("noRestrictionsConfirmed") == true)
                        val store = co.sanaa.agent.core.shorts.YouTubePolicyStore(applicationContext)
                        val request = store.reviewRequest()
                        require(call.argument<String>("channel").equals(request.businessId, true)) { "YouTube channel changed; review again" }
                        withContext(Dispatchers.Main) {
                            val flow = ownerAuthorization ?: co.sanaa.agent.core.owner.OwnerAuthorizationFlow(this@MainActivity).also { ownerAuthorization = it }
                            flow.request(request, "Confirm you checked ${request.businessId} and it has no current upload restrictions. Allow future scheduled work for 24 hours. Old parked uploads will not be replayed.", result) {
                                store.recordOwnerReview(co.sanaa.agent.core.owner.OwnerActionChallenge.Outcome.Authorized(request))
                                runCatching { runtime.workBlockers.clear("youtube-policy", "Owner authenticated a review of the configured channel; old parked work is retained") }
                                runCatching { co.sanaa.agent.core.shorts.ShortsSettings(applicationContext).status("Owner policy review recorded for 24 hours; future eligible work can resume. Old parked uploads remain held.") }
                                runCatching { runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("youtube_owner_review", "")) }
                                mapOf("reviewRecorded" to true, "parkedJobsReleased" to false)
                            }
                        }
                    } catch (_: Exception) {
                        withContext(Dispatchers.Main) { result.error("POLICY_REVIEW_UNAVAILABLE", "Select the channel and confirm you checked its current upload restrictions. YouTube remains held.", null) }
                    }
                }
                "viewYouTubePolicyEvidence" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val evidence=co.sanaa.agent.core.shorts.YouTubePolicyStore(applicationContext).evidence()
                        val request=co.sanaa.agent.core.owner.OwnerActionChallenge.Request(
                            co.sanaa.agent.core.owner.OwnerActionChallenge.Purpose.READ_YOUTUBE_POLICY_EVIDENCE,
                            "youtube-policy-device",1,evidence.fingerprint)
                        withContext(Dispatchers.Main) {
                            val flow=ownerAuthorization ?: co.sanaa.agent.core.owner.OwnerAuthorizationFlow(this@MainActivity).also { ownerAuthorization=it }
                            flow.request(request,"View the locally captured YouTube notice and screenshot. This does not release the policy hold or interact with the notice.",result) {
                                val ticket=co.sanaa.agent.core.owner.OwnerEvidenceAccess.issue(evidence.fingerprint)
                                withContext(Dispatchers.Main) {
                                    startActivity(Intent(this@MainActivity,co.sanaa.agent.core.owner.PolicyEvidenceActivity::class.java).putExtra("ticket",ticket))
                                }
                                mapOf("viewerRequested" to true,"policyReleased" to false)
                            }
                        }
                    } catch(_:Exception) {
                        withContext(Dispatchers.Main) { result.error("POLICY_EVIDENCE_UNAVAILABLE","Policy evidence could not be opened. YouTube remains held.",null) }
                    }
                }
                "businessDraftKnowledge" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val knowledge=co.sanaa.agent.core.business.BusinessProfileStore(applicationContext).draftKnowledge(
                            call.argument<String>("businessId").orEmpty(),call.argument<Int>("revision") ?: 0)
                        withContext(Dispatchers.Main) { result.success(knowledge.toString()) }
                    } catch (_:Exception) {
                        withContext(Dispatchers.Main) { result.error("FACTS_UNAVAILABLE","Reviewed facts could not be verified. No unreviewed fallback was used.",null) }
                    }
                }
                "reviewBusinessFacts" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val id=call.argument<String>("businessId").orEmpty()
                        val revision=call.argument<Int>("revision") ?: 0
                        val days=call.argument<Int>("validDays") ?: 0
                        require(days in 1..90)
                        val store=co.sanaa.agent.core.business.BusinessProfileStore(applicationContext)
                        val profile=store.read(id) ?: error("PROFILE_MISSING")
                        check(profile.getInt("revision")==revision)
                        val request=co.sanaa.agent.core.owner.OwnerActionChallenge.Request(
                            co.sanaa.agent.core.owner.OwnerActionChallenge.Purpose.REVIEW_BUSINESS_FACTS,id,revision,
                            ContentHashing.hash("REVIEW_BUSINESS_FACTS:$id:$revision:$days"))
                        withContext(Dispatchers.Main) {
                            val flow=ownerAuthorization ?: co.sanaa.agent.core.owner.OwnerAuthorizationFlow(this@MainActivity).also { ownerAuthorization=it }
                            flow.request(request,"Review public details for ${profile.getString("public_name")} for drafting only, valid for $days days. This does not allow posting or customer messages.",result) {
                                store.reviewFacts(id,revision,days).toString()
                            }
                        }
                    } catch (_:Exception) {
                        withContext(Dispatchers.Main) { result.error("FACT_REVIEW_UNAVAILABLE","Save the complete business draft and reopen it before reviewing its facts.",null) }
                    }
                }
                "deleteBusinessProfile" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val id=call.argument<String>("businessId").orEmpty()
                        val revision=call.argument<Int>("revision") ?: 0
                        val store=co.sanaa.agent.core.business.BusinessProfileStore(applicationContext)
                        val profile=store.read(id) ?: error("PROFILE_MISSING")
                        check(profile.getInt("revision")==revision)
                        val request=co.sanaa.agent.core.owner.OwnerActionChallenge.Request(
                            co.sanaa.agent.core.owner.OwnerActionChallenge.Purpose.DELETE_BUSINESS_DRAFT,id,revision,
                            ContentHashing.hash("DELETE_BUSINESS_DRAFT:$id:$revision"))
                        withContext(Dispatchers.Main) {
                            val flow=ownerAuthorization ?: co.sanaa.agent.core.owner.OwnerAuthorizationFlow(this@MainActivity).also { ownerAuthorization=it }
                            flow.request(request,"Delete only the saved business draft: ${profile.getString("public_name")}. Other business records and activity receipts are kept.",result) {
                                mapOf("deleted" to true,"keyCleanupConfirmed" to store.delete(id,revision))
                            }
                        }
                    } catch (_:Exception) {
                        withContext(Dispatchers.Main) { result.error("PROFILE_UNAVAILABLE","Reload the business before deleting it. Nothing was authorized.",null) }
                    }
                }
                "importTerminalBusinessProfile" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val profile = co.sanaa.agent.core.business.BusinessProfileStore(applicationContext).importTerminalBusiness()
                        withContext(Dispatchers.Main) { result.success(profile.toString()) }
                    } catch (_: Exception) {
                        withContext(Dispatchers.Main) { result.error("TERMINAL_IDENTITY_UNAVAILABLE",
                            "Open Soko Terminal and verify its signed-in business, then try again. Existing drafts are kept.",null) }
                    }
                }
                "businessIntakePreview" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val payload = co.sanaa.agent.core.business.BusinessProfileStore(applicationContext).intakePreview(
                            call.argument<String>("businessId").orEmpty(), call.argument<Int>("revision") ?: 0)
                        withContext(Dispatchers.Main) { result.success(payload.toString()) }
                    } catch (_: Exception) {
                        withContext(Dispatchers.Main) { result.error("INTAKE_PREVIEW_UNAVAILABLE", "Reopen the saved business to preview intake questions. No message was sent.", null) }
                    }
                }
                "businessProfiles", "saveBusinessProfile" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val store = co.sanaa.agent.core.business.BusinessProfileStore(applicationContext)
                        val payload: String = if (call.method == "businessProfiles")
                            org.json.JSONArray(store.list()).toString()
                        else store.save(org.json.JSONObject(call.argument<String>("profile") ?: "{}"),
                            call.argument<Int>("expectedRevision") ?: 0).toString()
                        withContext(Dispatchers.Main) { result.success(payload) }
                    } catch (_: Exception) {
                        withContext(Dispatchers.Main) { result.error("PROFILE_UNAVAILABLE",
                            "Business information could not be loaded or saved. Reload before trying again; your existing records are retained.", null) }
                    }
                }
                "restScreen" -> CoroutineScope(Dispatchers.Main).launch {
                    val screen = co.sanaa.agent.core.ScreenController
                    val service = co.sanaa.agent.services.AccessibilityAgentService.instance
                    val outcome = try {
                        runtime.queue.tryWithExclusiveDeviceAction {
                            when {
                                !hasWindowFocus() || !co.sanaa.agent.core.OwnerPower(applicationContext).isOn() -> "unavailable"
                                android.os.Build.VERSION.SDK_INT < 28 || service == null -> "unavailable"
                                !service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) -> "unavailable"
                                else -> {
                                    for (attempt in 1..12) {
                                        if (!screen.isScreenOn(applicationContext)) break
                                        kotlinx.coroutines.delay(150)
                                    }
                                    if (!screen.isScreenOn(applicationContext)) "asleep" else "unconfirmed"
                                }
                            }
                        } ?: "busy"
                    } catch (_: RuntimeException) { "unavailable" }
                    result.success(outcome)
                }
                "permissionStatus" -> result.success(permissions.statusMap())
                "capabilityHealth" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val permissionState = permissions.statusMap()
                        fun installed(packageName: String) = packageManager.getLaunchIntentForPackage(packageName) != null
                        val payload = permissionState + mapOf(
                            "accessibilityBound" to co.sanaa.agent.services.AccessibilityAgentService.isBound(),
                            "screenAwake" to co.sanaa.agent.core.ScreenController.isScreenOn(applicationContext),
                            "screenRestAvailable" to (android.os.Build.VERSION.SDK_INT >= 28 &&
                                co.sanaa.agent.services.AccessibilityAgentService.isBound() &&
                                co.sanaa.agent.core.OwnerPower(applicationContext).isOn()),
                            "groqConfigured" to config.groqApiKey.isNotBlank(),
                            "sokoTerminalInstalled" to installed("com.soko24.soko_seller_terminal"),
                            "sokoBuyerInstalled" to installed("com.sanaa.soko24u.buyer"),
                            // Single authority: vault health only. The legacy plaintext
                            // config copy is never treated as a stored credential.
                            "sokoPinStored" to runtime.vault.status(AgentRuntime.SOKO_PIN_ID).let { it.configured && !it.locked },
                            "contactsAccess" to permissions.isContactsGranted(),
                            "screenshotSupported" to runtime.actions.isScreenshotSupported(),
                        )
                        withContext(Dispatchers.Main) { result.success(payload) }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { result.error("CHECK_FAILED", co.sanaa.agent.core.Redactor.safeDiagnostic(e), null) }
                    }
                }
                "doctorStatus" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                    val store=co.sanaa.agent.core.work.WorkBlockers(applicationContext)
                    val payload=mapOf("health" to runtime.health.snapshot(),"issues" to store.rows(),"resolved" to store.resolved(),
                        "customerRecoveryUnassigned" to co.sanaa.agent.core.work.CustomerRecoveryCases(runtime.workQueue).unassignedCount(),
                        "customerRecovery" to co.sanaa.agent.core.work.CustomerRecoveryCases(runtime.workQueue).snapshot(co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(applicationContext).orEmpty()))
                    withContext(Dispatchers.Main) { result.success(payload) }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { result.error("CHECK_FAILED", co.sanaa.agent.core.Redactor.safeDiagnostic(e), null) }
                    }
                }
                "deepRepairWhatsAppGroups" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val repair = runtime.queue.withExclusiveDeviceAction { repairWhatsAppGroups(runtime) }
                        val outcome = runtime.health.run()
                        co.sanaa.agent.core.ModuleActivityStore(applicationContext).use {
                            it.record("owner-repair:${java.util.UUID.randomUUID()}","DOCTOR_REPAIR",
                                if (!co.sanaa.agent.core.OwnerPower(applicationContext).isOn()) "SKIPPED" else if(outcome.success) "DONE" else "ESCALATED",outcome.summary)
                        }
                        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_group_repair", ""))
                        mapOf("success" to outcome.success, "summary" to "$repair\n${outcome.summary}")
                    }.fold(
                        onSuccess = { withContext(Dispatchers.Main) { result.success(it) } },
                        onFailure = { withContext(Dispatchers.Main) { result.error("REPAIR_FAILED", it.message, null) } },
                    )
                }
                "closeAllReviewHolds" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val disposition = call.argument<String>("disposition").orEmpty()
                        val rows = runtime.workQueue.dashboard()["needsReview"] as? List<*> ?: emptyList<Any>()
                        val keys = rows.mapNotNull { (it as? Map<*, *>)?.get("key") as? String }
                        val closed = runtime.workQueue.closeReviews(keys, disposition)
                        val blockers = runtime.workBlockers.clearAllOwnerReviewed(
                            "Owner closed all review holds; no delivery, repair, or external success is claimed.",
                        )
                        closed + blockers
                    }.fold(
                        onSuccess = { withContext(Dispatchers.Main) { result.success(it) } },
                        onFailure = { withContext(Dispatchers.Main) { result.error("REVIEW_CLOSE_FAILED", it.message, null) } },
                    )
                }
                "runNightlyDoctorNow" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        co.sanaa.agent.core.work.NightlyDoctorCleanup(applicationContext).run(runtime)
                    }.fold(
                        onSuccess = { withContext(Dispatchers.Main) { result.success(mapOf("ran" to it.ran, "reason" to it.reason, "learned" to it.learned, "compacted" to it.compacted, "clearedStaleWaits" to it.clearedStaleWaits)) } },
                        onFailure = { withContext(Dispatchers.Main) { result.error("NIGHTLY_DOCTOR_FAILED", it.message, null) } },
                    )
                }
                "requestMarketResearch" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                    val query=call.argument<String>("query").orEmpty().trim()
                    require(query.length<=120) { "Research query must be 120 characters or fewer" }
                    val requested=mutableListOf<String>()
                    val held=mutableListOf<String>()
                    if(!co.sanaa.agent.core.OwnerPower(applicationContext).isOn()) held += "Turn Amara on to run research"
                    else {
                        fun offer(kind: co.sanaa.agent.core.work.WorkKind, label: String, payload: org.json.JSONObject) {
                            val item=co.sanaa.agent.core.work.WorkItem("owner-research:$kind:${co.sanaa.agent.core.ContentHashing.hash(query)}:${System.currentTimeMillis()/900000}",
                                co.sanaa.agent.core.work.Domain.INTERNAL,kind,payload,baseValueKes=240.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=120,
                                requires=setOf(co.sanaa.agent.core.work.Capability.SCREEN,co.sanaa.agent.core.work.Capability.NETWORK))
                            if(runtime.workQueue.offer(item.copy(payload=org.json.JSONObject(payload.toString()).put("owner_requested_research",true)))==co.sanaa.agent.core.work.WorkQueue.OfferResult.REJECTED_CAP) held += "$label queue is full"
                            else requested += label
                        }
                        if(runtime.jijiScraper.isInstalled())
                            offer(co.sanaa.agent.core.work.WorkKind.JIJI_SCRAPE,"Jiji",org.json.JSONObject().put("catalogue_research",query.isBlank()).put("query",query))
                        else held += "Install Jiji to run this read-only research"
                        if(runtime.jumiaScraper.isInstalled())
                            offer(co.sanaa.agent.core.work.WorkKind.JUMIA_CAPTURE,"Jumia",org.json.JSONObject())
                        else held += "Install Jumia to research its visible offers; vision is needed only if product cards are inaccessible"
                        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_market_research",""))
                    }
                    withContext(Dispatchers.Main) { result.success(mapOf("queued" to requested,"blockers" to held)) }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { result.error("CHECK_FAILED", co.sanaa.agent.core.Redactor.safeDiagnostic(e), null) }
                    }
                }
                "operationalHealth" -> CoroutineScope(Dispatchers.IO).launch {
                    val health = runtime.health.snapshot()
                    withContext(Dispatchers.Main) { result.success(health) }
                }
                "runOperationalHealth" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                    val outcome = runtime.health.run()
                    co.sanaa.agent.core.ModuleActivityStore(applicationContext).use {
                        it.record("owner-health:${java.util.UUID.randomUUID()}","DOCTOR_CHECK",
                            if (!co.sanaa.agent.core.OwnerPower(applicationContext).isOn()) "SKIPPED" else if(outcome.success) "DONE" else "ESCALATED",outcome.summary)
                    }
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_health_check", ""))
                    withContext(Dispatchers.Main) {
                        result.success(mapOf("success" to outcome.success, "summary" to outcome.summary, "health" to runtime.health.snapshot()))
                    }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { result.error("CHECK_FAILED", co.sanaa.agent.core.Redactor.safeDiagnostic(e), null) }
                    }
                }
                "openAccessibility" -> { permissions.openAccessibilitySettings(); result.success(null) }
                "openBattery" -> { permissions.requestBatteryExemption(); result.success(null) }
                "openOverlay" -> { permissions.openOverlaySettings(); result.success(null) }
                "openNotifications" -> { permissions.openNotificationAccess(); result.success(null) }
                "requestNotifications" -> { permissions.requestNotificationPermission(); result.success(null) }
                "isAccessibilityBound" -> result.success(co.sanaa.agent.services.AccessibilityAgentService.isBound())
                "selfHealingDiagnose" -> CoroutineScope(Dispatchers.IO).launch {
                    val healer = SelfHealingPermissionManager(this@MainActivity)
                    val diagnoses = healer.diagnoseAll().map { d ->
                        mapOf("key" to d.key, "label" to d.label, "status" to d.status.name, "description" to d.description)
                    }
                    withContext(Dispatchers.Main) { result.success(diagnoses) }
                }
                "selfHealingFix" -> {
                    val key = call.argument<String>("key")
                    val healer = SelfHealingPermissionManager(this)
                    val diagnosis = healer.diagnoseAll().firstOrNull { it.key == key }
                    if (diagnosis != null) {
                        if (key == "storage") {
                            // Runtime dialog first; App Info is the fallback the healer opens.
                            permissions.requestStoragePermission()
                        } else if (key == "contacts") {
                            permissions.requestContactsPermission()
                        } else healer.openFix(diagnosis)
                    }
                    result.success(diagnosis != null)
                }
                "requestStoragePermission" -> result.success(permissions.requestStoragePermission())
                "requestContactsPermission" -> result.success(permissions.requestContactsPermission())
                "selfHealingFixAll" -> {
                    val healer = SelfHealingPermissionManager(this)
                    healer.fixAll()
                    result.success(true)
                }
                "pickContact" -> {
                    if (pendingContactResult != null) result.error("BUSY", "Contact picker already open", null)
                    else {
                        pendingContactResult = result
                        val intent = Intent(Intent.ACTION_PICK).apply {
                            type = android.provider.ContactsContract.Contacts.CONTENT_TYPE
                        }
                        startActivityForResult(intent, PICK_CONTACT)
                    }
                }
                "pickWhatsAppContact" -> {
                    if (pendingContactResult != null) result.error("BUSY", "Picker already open", null)
                    else {
                        pendingContactResult = result
                        try {
                            val intent = Intent(Intent.ACTION_PICK).apply {
                                setPackage("com.whatsapp")
                                type = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
                            }
                            startActivityForResult(intent, PICK_CONTACT)
                        } catch (_: Exception) {
                            val intent = Intent(Intent.ACTION_PICK).apply {
                                type = android.provider.ContactsContract.Contacts.CONTENT_TYPE
                            }
                            startActivityForResult(intent, PICK_CONTACT)
                        }
                    }
                }
                "startAgent" -> {
                    ContextCompat.startForegroundService(this, Intent(this, AgentService::class.java))
                    // AgentService schedules work on IO after runtime readiness;
                    // this UI callback must return before its foreground deadline.
                    getSharedPreferences("agent_ui", MODE_PRIVATE).edit().putBoolean("setup_complete", true).apply()
                    result.success(true)
                }
                "setupComplete" -> {
                    // Only the explicit Start Amara action completes onboarding.
                    // Backend-managed model credentials are not a setup gate, and
                    // pre-granted permissions must not skip the service start path.
                    result.success(getSharedPreferences("agent_ui", MODE_PRIVATE).getBoolean("setup_complete", false))
                }
                "saveGroqKey" -> {
                    val key = call.argument<String>("key").orEmpty().trim()
                    if (key.isBlank()) result.error("EMPTY_KEY", "Enter a Groq API key", null)
                    else { config.groqApiKey = key; result.success(true) }
                }
                "storeSokoPin" -> CoroutineScope(Dispatchers.IO).launch {
                    // Dedicated owner-only credential ingress. Unlike chat, this
                    // value is never journaled, displayed, logged, or sent to a
                    // model/backend. CredentialVault encrypts it with Android
                    // Keystore and clears the mutable CharArray in every outcome.
                    val supplied = call.argument<String>("pin").orEmpty()
                    if (!supplied.matches(Regex("^[0-9]{4,12}$"))) {
                        result.error("INVALID_PIN", "Enter the 4–12 digit Terminal PIN", null)
                    } else {
                        val outcome = runtime.vault.store(
                            AgentRuntime.SOKO_PIN_ID,
                            AgentRuntime.SOKO_TERMINAL_PACKAGE,
                            "terminal_login",
                            supplied.toCharArray(),
                            ownerConfirmedReset = true,
                        )
                        withContext(Dispatchers.Main) { when (outcome) {
                            is co.sanaa.agent.core.CredentialResult.Stored,
                            is co.sanaa.agent.core.CredentialResult.Rotated -> result.success(true)
                            else -> result.error(
                                "PIN_STORE_FAILED",
                                "The Terminal PIN was not saved; retry from Phone access",
                                null,
                            )
                        } }
                    }
                }
                "hasGroqKey" -> result.success(config.groqApiKey.isNotBlank())
                "testGroq" -> CoroutineScope(Dispatchers.IO).launch { runtime.groq.testConnection(result) }
                "inspectTerminalShop" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { runtime.soko.inspectTerminalShop() }
                        .onSuccess { withContext(Dispatchers.Main) { result.success(it) } }
                        .onFailure { withContext(Dispatchers.Main) { result.error("SHOP_IDENTITY", it.message, null) } }
                }
                "pairingDeviceId" -> result.success(runtime.backend.pairingDeviceId())
                "pairDevice" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { runtime.backend.pair(call.argument<String>("code").orEmpty().trim()) }
                        .onSuccess { synced -> withContext(Dispatchers.Main) { result.success(synced) } }
                        .onFailure { withContext(Dispatchers.Main) { result.error("PAIR_ERROR", it.message, null) } }
                }
                "syncConfig" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { runtime.backend.registerAndSync() }
                        .onSuccess { withContext(Dispatchers.Main) { result.success(true) } }
                        .onFailure { withContext(Dispatchers.Main) { result.error("SYNC_ERROR", it.message, null) } }
                }
                "agentStatus" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { runtime.backend.status().toString() }
                        .onSuccess { withContext(Dispatchers.Main) { result.success(it) } }
                        .onFailure { withContext(Dispatchers.Main) { result.error("STATUS_ERROR", it.message, null) } }
                }
                "chatHistory" -> CoroutineScope(Dispatchers.IO).launch {
                    val history = runtime.memory.ownerChatHistory().map {
                        mapOf("owner" to (it.direction == "received"), "text" to it.text, "timestamp" to it.timestamp)
                    }
                    withContext(Dispatchers.Main) { result.success(history) }
                }
                "latestTaskReceipt" -> CoroutineScope(Dispatchers.IO).launch {
                    val receipt = runtime.memory.latestTaskReceipt()?.let { task ->
                        mapOf(
                            "success" to task.success,
                            "status" to task.status,
                            "message" to task.message,
                            "observation" to task.observation,
                            "analysis" to task.analysis,
                            "steps" to task.steps.map { step -> mapOf(
                                "action" to step.action,
                                "reason" to step.reason,
                                "success" to step.success,
                                "result" to step.result,
                            ) },
                        )
                    }
                    withContext(Dispatchers.Main) { result.success(receipt) }
                }
                "actionReceipts" -> CoroutineScope(Dispatchers.IO).launch {
                    // A failed read is unavailable evidence, never an empty action history.
                    try {
                        val receipts = co.sanaa.agent.core.ModuleActivityStore(applicationContext).use { store ->
                            store.receipts(
                                module = call.argument<String>("module"),
                                outcome = call.argument<String>("outcome"),
                                query = call.argument<String>("query"),
                                limit = call.argument<Int>("limit") ?: 50,
                                offset = call.argument<Int>("offset") ?: 0,
                            )
                        }
                        withContext(Dispatchers.Main) { result.success(receipts) }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        withContext(Dispatchers.Main) {
                            result.error("RECEIPTS_READ_UNAVAILABLE", "Saved records could not be checked. Existing records are kept.", null)
                        }
                    }
                }
                "receiptHistory" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val history = co.sanaa.agent.core.ModuleActivityStore(applicationContext).use { store ->
                            store.receiptHistory(call.argument<String>("key").orEmpty())
                        }
                        withContext(Dispatchers.Main) { result.success(history) }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        withContext(Dispatchers.Main) {
                            result.error("RECEIPT_HISTORY_UNAVAILABLE", "Saved history could not be checked. Existing records are kept.", null)
                        }
                    }
                }
                "meetingCommitments" -> CoroutineScope(Dispatchers.IO).launch {
                    val items = co.sanaa.agent.core.CommitmentStore(applicationContext).use { store ->
                        store.commitments().map { item -> mapOf(
                            "id" to item.id, "conversationKey" to item.conversationKey,
                            "subject" to item.subject, "type" to item.type,
                            "status" to item.confirmationStatus, "agreedAt" to item.agreedAt,
                            "timezone" to item.timezone, "reminderMinutes" to item.reminderLeadMinutes,
                            "recipients" to item.reminderRecipients, "nextAction" to item.nextAction,
                            "revision" to item.revision,
                            "missed" to (item.confirmationStatus == co.sanaa.agent.core.CommitmentStore.Confirmation.AGREED &&
                                item.agreedAt > 0 && System.currentTimeMillis() > item.agreedAt &&
                                store.remindersFor(item.id).none { it["state"] == "SENT" }),
                            "reminders" to store.remindersFor(item.id),
                        ) }
                    }
                    withContext(Dispatchers.Main) { result.success(items) }
                }
                "cancelMeetingCommitment" -> CoroutineScope(Dispatchers.IO).launch {
                    val cancelled = co.sanaa.agent.core.CommitmentStore(applicationContext).use { store ->
                        store.cancel(call.argument<String>("id").orEmpty(), "Owner cancelled in Amara")
                    }
                    withContext(Dispatchers.Main) { result.success(cancelled) }
                }
                "confirmMeetingCommitment" -> CoroutineScope(Dispatchers.IO).launch {
                    val outcome = runCatching {
                        val id = call.argument<String>("id").orEmpty()
                        val timezone = call.argument<String>("timezone").orEmpty().trim()
                        val target = co.sanaa.agent.core.Normalizer.normalizeUganda(call.argument<String>("target"))
                            ?: error("A verified Uganda phone number is required")
                        val zone = java.time.ZoneId.of(timezone)
                        val leadMinutes = (call.argument<Int>("reminderMinutes") ?: 5).coerceIn(1, 60)
                        val local = java.time.LocalDateTime.parse(call.argument<String>("localDateTime").orEmpty())
                        require(zone.rules.getValidOffsets(local).size == 1) { "This local time is ambiguous in the chosen timezone" }
                        val agreedAt = local.atZone(zone).toInstant().toEpochMilli()
                        require(agreedAt > System.currentTimeMillis() + leadMinutes * 60_000L) {
                            "Meeting must be later than the requested reminder lead time"
                        }
                        require(zone.id == timezone) { "Use an explicit IANA timezone" }
                        require(call.argument<Boolean>("agreementConfirmed") == true) { "Confirm both people agreed first" }
                        val scope = co.sanaa.agent.core.TerminalShopIdentity.readFresh(applicationContext).scope
                        co.sanaa.agent.core.CommitmentStore(applicationContext).use { store ->
                            val existing = store.byId(id) ?: error("Meeting request is missing")
                            require(existing.conversationKey.startsWith("$scope:")) { "Request belongs to another shop" }
                            require(existing.confirmationStatus != co.sanaa.agent.core.CommitmentStore.Confirmation.CANCELLED) { "Cancelled request cannot be reused" }
                            store.upsert(existing.copy(
                                participants = org.json.JSONArray().put(org.json.JSONObject().put("target", target)),
                                agreedAt = agreedAt, timezone = timezone,
                                confirmationStatus = co.sanaa.agent.core.CommitmentStore.Confirmation.AGREED,
                                reminderRecipients = if (call.argument<Boolean>("remindCustomer") == true) "customer" else "owner",
                                reminderLeadMinutes = leadMinutes.toLong(),
                                nextAction = "Meeting confirmed by owner",
                            ), "Owner confirmed agreement and time")
                        }
                    }
                    withContext(Dispatchers.Main) { outcome.fold(result::success) { result.error("MEETING_ERROR", it.message, null) } }
                }
                "runtimeStatusSnapshot" -> {
                    val snap = co.sanaa.agent.core.RuntimeStatusRegistry.snapshot()
                    val liveChip = RuntimeStatusBus.canonicalChipState()
                    val liveStatus = liveChip.status
                    val merged = mutableMapOf<String, Any>()
                    merged.putAll(snap.toMap())
                    liveStatus?.let { status ->
                        merged["targetApp"] = Redactor.redactCredentialShapes(status.targetApp ?: snap.targetApp).take(120)
                        merged["taskLabel"] = Redactor.redactForExport(status.taskLabel, 180)
                        merged["stepIndex"] = status.stepIndex
                        merged["stepCount"] = status.stepCount
                        merged["retryCount"] = status.retryCount
                        status.blocker?.let { merged["detail"] = Redactor.redactForExport(it, 600) }
                    }
                    merged["active"] = (snap.active || liveChip.working || liveChip.acting)
                    merged["blocked"] = (snap.blocked || liveChip.blocked)
                    result.success(merged)
                }
                "autonomyStatus" -> {
                    val snap = co.sanaa.agent.core.RuntimeStatusRegistry.snapshot()
                    val liveChip = RuntimeStatusBus.canonicalChipState()
                    val liveStatus = liveChip.status
                    val ownerTaskActive = lightweightState.bool("agent_active")
                    val detail = if (ownerTaskActive) lightweightState.string(AutonomyController.DETAIL_KEY, "Reading your request") else snap.detail.takeIf { it.isNotBlank() && it != "Ready for the next thing" }
                        ?: liveStatus?.blocker
                        ?: liveStatus?.taskLabel
                        ?: lightweightState.string(AutonomyController.DETAIL_KEY, "Ready for the next thing")
                    val phase = if (ownerTaskActive) lightweightState.string(AutonomyController.PHASE_KEY, "observe")
                        else snap.phase.takeIf { snap.isReady } ?: liveChip.phase.name.lowercase()
                    result.success(
                        mapOf(
                            "phase" to phase,
                            "active" to (snap.active || liveChip.working || liveChip.acting),
                            "blocked" to (snap.blocked || liveChip.blocked),
                            "detail" to Redactor.redactForExport(detail, 600),
                            "targetApp" to Redactor.redactCredentialShapes(liveStatus?.targetApp ?: snap.targetApp).take(120),
                            "taskLabel" to Redactor.redactForExport(liveStatus?.taskLabel ?: snap.taskLabel, 180),
                            "stepIndex" to (liveStatus?.stepIndex ?: snap.stepIndex),
                            "stepCount" to (liveStatus?.stepCount ?: snap.stepCount),
                            "retryCount" to (liveStatus?.retryCount ?: snap.retryCount),
                            // No scoped independent certificate exists. Status reads
                            // remain bounded and never infer authority from activity.
                            "certificationLevel" to 0,
                            "certificationStatus" to "NOT_CERTIFIED",
                            "certificationReason" to "SCOPED_INDEPENDENT_EVIDENCE_REQUIRED",
                            "productionReliability" to "UNMEASURED",
                            "isReady" to snap.isReady,
                        ),
                    )
                }
                "missionControl" -> CoroutineScope(Dispatchers.IO).launch {
                    val payload = mapOf(
                        "approvals" to runtime.memory.pendingApprovals().map { approval -> mapOf(
                            "id" to approval.id, "capability" to approval.capability, "target" to approval.target,
                            "description" to approval.description, "before" to approval.beforeJson, "after" to approval.afterJson,
                            "risk" to approval.risk, "expiresAt" to approval.expiresAt,
                        ) },
                        "findings" to runtime.memory.openBusinessFindings().map { finding -> mapOf(
                            "id" to finding.id, "source" to finding.sourceApp, "subject" to finding.subject,
                            "issue" to finding.issue, "severity" to finding.severity, "confidence" to finding.confidence,
                            "evidence" to finding.evidence, "recommendation" to finding.recommendation, "status" to finding.status,
                        ) },
                        "schedules" to runtime.memory.recurringTasks().map { task -> mapOf(
                            "id" to task.id, "instruction" to task.instruction, "taskText" to task.taskText,
                            "rule" to task.rule, "nextRunAt" to task.nextRunAt, "enabled" to task.enabled,
                        ) },
                        "systemSchedules" to listOf(
                            mapOf("id" to "work_loop_pulse", "name" to "Autonomous work pulse", "rule" to "Every 15 minutes", "enabled" to true, "authority" to "Safety-governed"),
                            mapOf("id" to "health", "name" to "System health check", "rule" to "Every 30 minutes", "enabled" to true, "authority" to "Internal only"),
                            mapOf("id" to "commercial_cycle", "name" to "Commercial planning cycle", "rule" to "Every 4 hours", "enabled" to true, "authority" to "Internal planning"),
                            mapOf("id" to "jiji_market", "name" to "Jiji market intelligence", "rule" to "Every ${config.jijiScrapeIntervalHours} hours, 08:00–20:00", "enabled" to config.jijiScrapingEnabled, "authority" to "Read only"),
                            mapOf("id" to "jumia_market", "name" to "Jumia market intelligence", "rule" to "Every ${config.jijiScrapeIntervalHours} hours, 08:00–20:00", "enabled" to config.jumiaIntelligenceEnabled, "configured" to config.jumiaIntelligenceEnabled, "authority" to if (config.visionConsent) "Read only + owner-approved vision" else "Read only; inaccessible cards need vision consent"),
                            mapOf("id" to "tiktok", "name" to "TikTok growth", "rule" to if(runtime.dailyPosting.mode("tiktok")=="daily") "Saved daily plan" else "Every ${config.tikTokPostIntervalMinutes} minutes", "enabled" to config.tikTokTestMode, "authority" to "Standing policy + verification"),
                            mapOf("id" to "morning", "name" to "Morning broadcast", "rule" to "Daily at ${config.broadcastTime}", "enabled" to config.morningBroadcastEnabled, "authority" to "Consent gated"),
                        ),
                        "templates" to co.sanaa.agent.workflows.WorkflowRegistry.all().map { workflow -> mapOf(
                            "id" to workflow.id,
                            "name" to workflow.name,
                            "inputs" to workflow.inputContract.sorted(),
                            "steps" to workflow.executionGraph.map { it.kind.name },
                            "approvals" to workflow.consequentialActions.sorted(),
                            "classification" to workflow.dataClassification.name,
                        ) },
                        "learnedRoutineSuggestions" to runtime.learningLoop.routineSuggestions().map { suggestion -> mapOf(
                            "id" to suggestion.id,
                            "name" to suggestion.label,
                            "action" to suggestion.actionType,
                            "rule" to suggestion.rule,
                            "evidenceCount" to suggestion.evidenceCount,
                            "confidence" to suggestion.confidence,
                            "averageScreenSeconds" to suggestion.averageScreenSeconds,
                            "authority" to "Suggestion only — owner activation required",
                        ) },
                        "skills" to runtime.skillLoader.list().sorted().map { skill ->
                            mapOf(
                                "id" to skill,
                                "name" to skill.replace('-', ' ').split(' ').joinToString(" ") { word -> word.replaceFirstChar(Char::uppercase) },
                                "command" to if (skill == "soko-tiktok-growth") "Post a Soko product on TikTok" else "Use $skill",
                                "learning" to if (skill == "soko-tiktok-growth") "Tracks attempted products and verified outcomes; avoids recent repeats." else "On-demand procedure",
                            )
                        },
                        "queue" to runtime.workQueue.dashboard(),
                        "sokoBridge" to co.sanaa.agent.core.SokoTerminalBridge(this@MainActivity).status(),
                        "terminalShop" to co.sanaa.agent.core.SokoTerminalBridge(this@MainActivity).shopStatus(),
                        "settings" to mapOf(
                            "proactiveReadOnlyAudits" to config.proactiveReadOnlyAudits,
                            "quietHoursStart" to config.quietHoursStart,
                            "quietHoursEnd" to config.quietHoursEnd,
                        ),
                        // Owner-visible data quality: knowledge conflicts surfaced by the
                        // evidence base, and artifact rows skipped as unparseable.
                        "dataQuality" to mapOf(
                            "knowledgeConflicts" to runtime.knowledge.recordedConflicts().size,
                            "artifactSkippedRows" to runtime.artifactStore.skippedRowIds().size,
                        ),
                        // Revenue workflow catalog with mechanical suite health (drift
                        // detection over the registered commercial workflows).
                        "revenueWorkflows" to co.sanaa.agent.workflows.WorkflowRegistry.revenueWorkflows().map { wf ->
                            val failures = co.sanaa.agent.workflows.WorkflowSimulator.runSuite(wf).count { !it.deliverableAccepted }
                            mapOf("id" to wf.id, "name" to wf.name, "scenarioFailures" to failures)
                        },
                    )
                    withContext(Dispatchers.Main) { result.success(payload) }
                }
                "activeCommitments" -> CoroutineScope(Dispatchers.IO).launch {
                    val payload = runtime.memory.activeCommitments().map { run -> mapOf(
                        "id" to run.id,
                        "phase" to run.phase.name,
                        "stepIndex" to run.stepIndex,
                        "decisionQuestion" to run.decisionQuestion,
                        "leaseOwner" to (run.leaseOwner ?: ""),
                        "updatedAt" to run.updatedAtMs,
                    ) }
                    withContext(Dispatchers.Main) { result.success(payload) }
                }
                "resolveCommitmentDecision" -> CoroutineScope(Dispatchers.IO).launch {
                    val id = call.argument<String>("id").orEmpty()
                    val answer = call.argument<String>("answer").orEmpty()
                    val resolved = runtime.memory.resolveWorkflowDecision(id, answer)
                    withContext(Dispatchers.Main) { result.success(resolved) }
                }
                "capabilityCatalog" -> result.success(
                    co.sanaa.agent.core.CapabilityCatalog.specs.values.map { spec -> mapOf(
                        "id" to spec.id,
                        "label" to spec.label,
                        "description" to spec.description,
                        "risk" to spec.risk.name,
                        "externalSideEffect" to spec.externalSideEffect,
                        "requiresFreshApproval" to spec.requiresApproval(),
                        "verifier" to spec.verifierKind.name,
                        "uiExposed" to spec.uiExposed,
                    ) },
                )
                "privacySettings" -> result.success(mapOf(
                    "telemetryOptIn" to config.telemetryOptIn,
                    "operationalReportingEnabled" to config.operationalReportingEnabled,
                    "configSyncEnabled" to config.configSyncEnabled,
                    "artifactUploadOptIn" to config.artifactUploadOptIn,
                    "visionConsent" to config.visionConsent,
                    "retainUnmonitoredContactEvents" to config.retainUnmonitoredContactEvents,
                    "retentionDays" to config.retentionDays,
                ))
                "setPrivacySetting" -> {
                    val key = call.argument<String>("key").orEmpty()
                    val enabled = call.argument<Boolean>("value") == true
                    var known = true
                    when (key) {
                        "telemetryOptIn" -> config.telemetryOptIn = enabled
                        "operationalReportingEnabled" -> config.operationalReportingEnabled = enabled
                        "configSyncEnabled" -> config.configSyncEnabled = enabled
                        "artifactUploadOptIn" -> config.artifactUploadOptIn = enabled
                        "visionConsent" -> config.visionConsent = enabled
                        "retainUnmonitoredContactEvents" -> config.retainUnmonitoredContactEvents = enabled
                        else -> known = false
                    }
                    if (known) result.success(true) else result.error("UNKNOWN_SETTING", "No such privacy setting: $key", null)
                }
                "setRetentionDays" -> {
                    val days = call.argument<Number>("days")?.toInt() ?: 90
                    config.retentionDays = days
                    // Retention takes effect immediately, not just on the next sweep.
                    CoroutineScope(Dispatchers.IO).launch { runCatching { runtime.memory.pruneExpiredData(config.retentionDays) } }
                    result.success(config.retentionDays)
                }
                "exportMyData" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { runtime.memory.exportOwnerData().toString() }
                        .onSuccess { withContext(Dispatchers.Main) { result.success(it) } }
                        .onFailure { withContext(Dispatchers.Main) { result.error("EXPORT_FAILED", it.message, null) } }
                }
                "deleteMyData" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { runtime.memory.deleteOwnerBusinessData() }
                        .onSuccess { withContext(Dispatchers.Main) { result.success(true) } }
                        .onFailure { withContext(Dispatchers.Main) { result.error("DELETE_FAILED", it.message, null) } }
                }
                "decideApproval" -> CoroutineScope(Dispatchers.IO).launch {
                    val id = call.argument<Number>("id")?.toLong() ?: -1L
                    val approve = call.argument<Boolean>("approve") == true
                    val decided = runtime.memory.decideApproval(id, approve)
                    withContext(Dispatchers.Main) { result.success(decided) }
                }
                "setScheduleEnabled" -> CoroutineScope(Dispatchers.IO).launch {
                    val id = call.argument<Number>("id")?.toLong() ?: -1L
                    val enabled = call.argument<Boolean>("enabled") == true
                    val changed = runtime.memory.setRecurringTaskEnabled(id, enabled)
                    if (changed && !enabled) AgentWorkScheduler.cancelRecurring(applicationContext, id)
                    else if (changed) runtime.memory.recurringTask(id)?.let { AgentWorkScheduler.scheduleRecurring(applicationContext, id, it.nextRunAt) }
                    withContext(Dispatchers.Main) { result.success(changed) }
                }
                "setProactiveReadOnlyAudits" -> {
                    config.proactiveReadOnlyAudits = call.argument<Boolean>("enabled") == true
                    AgentWorkScheduler.scheduleAll(applicationContext, config.broadcastTime)
                    result.success(true)
                }
                "postToAllowedWhatsAppGroups" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val admission = co.sanaa.agent.core.OwnerGroupPromotions.queue(runtime,
                            co.sanaa.agent.core.GroupPromotionCommand.Request(call.argument<Boolean>("reset") == true),
                            "group-screen:${System.currentTimeMillis()}")
                        withContext(Dispatchers.Main) { result.success(admission.asMap()) }
                    } catch (error: Exception) {
                        withContext(Dispatchers.Main) { result.error("GROUP_BATCH", "Group promotions could not be queued. Check owner power and WhatsApp settings.", null) }
                    }
                }
                "retryUnsentWhatsAppGroupPromotion" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val queued=co.sanaa.agent.core.OwnerGroupPromotions.retryUnsent(runtime,call.argument<String>("id").orEmpty())
                        withContext(Dispatchers.Main) { result.success(queued) }
                    } catch(error:Exception) {
                        withContext(Dispatchers.Main) { result.error("GROUP_RETRY","This request cannot be retried. Refresh its delivery result and permissions.",null) }
                    }
                }
                "startFreshWhatsAppGroupCampaign" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        require(call.argument<Boolean>("acknowledgeUnknown") == true) { "Owner acknowledgment is required" }
                        val id = call.argument<String>("id").orEmpty()
                        runtime.queue.withExclusiveDeviceAction {
                            co.sanaa.agent.core.OwnerGroupCampaignRestart(applicationContext).start(runtime, id)
                        }
                        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_fresh_group", ""))
                        withContext(Dispatchers.Main) { result.success(true) }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (error: Exception) {
                        withContext(Dispatchers.Main) { result.error("FRESH_CAMPAIGN", co.sanaa.agent.core.Redactor.safeDiagnostic(error), null) }
                    }
                }
                "previewWhatsappGroupInvite" -> {
                    val link = call.argument<String>("link").orEmpty().trim()
                    if (!Regex("https://chat[.]whatsapp[.]com/[A-Za-z0-9_-]{16,64}").matches(link)) {
                        result.success(false)
                    } else {
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link))
                            .setPackage("com.whatsapp")
                        result.success(runCatching { startActivity(intent); true }.getOrDefault(false))
                    }
                }
                "removeWhatsappGroup" -> {
                    val id = call.argument<String>("id").orEmpty()
                    val entry = runtime.contacts.byId(id)
                    if (entry?.isGroup != true) result.success(false)
                    else {
                        runtime.contacts.revokeAll(id, "Owner removed from WhatsApp groups")
                        result.success(runtime.contacts.byId(id)?.revocationEvidence == "Owner removed from WhatsApp groups")
                    }
                }
                "openWhatsappGroup" -> {
                    val id=call.argument<String>("id").orEmpty()
                    val entry=runtime.contacts.byId(id)
                    if (entry?.isGroup != true || !entry.canMonitor) result.success(false)
                    else CoroutineScope(Dispatchers.IO).launch {
                        val opened = runtime.queue.withExclusiveDeviceAction {
                            if (entry.ambiguity == co.sanaa.agent.core.Ambiguity.UNIQUE) {
                                runtime.actions.openWhatsAppGroup(entry.id, entry.displayName, ownerRequested = true)
                            } else {
                                // Owner inspection can use the selected group's own WhatsApp route.
                                // Name search cannot establish which same-name group the owner selected.
                                config.ownerAllowsWork() && entry.id == id &&
                                    co.sanaa.agent.modules.WhatsAppConversationRoutes.openWithIdentity(id, entry.displayName, "com.whatsapp")
                            }
                        }
                        withContext(Dispatchers.Main) { result.success(opened) }
                    }
                }
                "whatsAppStatusDeliveryHolds" -> CoroutineScope(Dispatchers.IO).launch {
                    val holds = runCatching {
                        runtime.memory.unresolvedSideEffectTransactions(co.sanaa.agent.core.CapabilityIds.POST_WHATSAPP_MEDIA_STATUS).size
                    }.getOrNull()
                    withContext(Dispatchers.Main) { result.success(holds) }
                }
                "startFreshWhatsappStatus" -> CoroutineScope(Dispatchers.IO).launch {
                    val accepted = call.argument<Boolean>("acknowledgeUnknown") == true && runCatching {
                        co.sanaa.agent.core.OwnerStatusCampaignRestart.queue(runtime,
                            "owner-fresh-status:${java.util.UUID.randomUUID()}")
                    }.getOrDefault(false)
                    withContext(Dispatchers.Main) { result.success(accepted) }
                }
                "openWhatsappGroupStatus" -> CoroutineScope(Dispatchers.IO).launch {
                    val id = call.argument<String>("id").orEmpty()
                    val draft = call.argument<String>("draft")
                    val entry = runtime.contacts.byId(id)
                    fun allowed(): Boolean = entry != null && runtime.contacts.byId(id)?.let {
                        it.id == id && it.isGroup && it.canMonitor && it.displayName == entry.displayName &&
                            (draft == null || (draft.isNotBlank() && draft.length <= 700 &&
                                call.argument<String>("name") == it.displayName && runtime.config.whatsAppGroupsEnabled &&
                                co.sanaa.agent.core.OwnerGroupPromotions.eligible(it, runtime.contacts) &&
                                runtime.groupSettings.row(it)["paused"] == false)) &&
                            it.ambiguity == co.sanaa.agent.core.Ambiguity.UNIQUE &&
                            !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(it.displayName)
                    } == true
                    val opened = runCatching {
                        entry != null && allowed() && runtime.queue.withExclusiveDeviceAction {
                            val picker = runtime.actions.openWhatsAppGroupStatus(id, entry.displayName, ::allowed)
                            if (picker) runtime.workLoop.pauseForInspection(if (draft == null) 30_000L else 120_000L)
                            picker && (draft == null || runtime.actions.draftGroupStatus(entry.displayName, draft, ::allowed))
                        }
                    }.getOrDefault(false)
                    withContext(Dispatchers.Main) { result.success(opened) }
                }
                "checkWhatsappGroup" -> {
                    val entry=runtime.contacts.byId(call.argument<String>("id").orEmpty())
                    if(entry?.isGroup!=true || !entry.canMonitor) result.error("GROUP_ACCESS","Group monitoring permission is required",null)
                    else if(entry.ambiguity != co.sanaa.agent.core.Ambiguity.UNIQUE)
                        result.error("GROUP_AMBIGUOUS","Group identity is ambiguous; check the saved directory entry",null)
                    else if(!co.sanaa.agent.core.OwnerPower(applicationContext).isOn())
                        result.error("GROUP_PAUSED","Amara is paused; the group check was not queued",null)
                    else {
                        val offered=runtime.workQueue.offer(co.sanaa.agent.core.work.WorkItem(
                            "group-doctor:${entry.id}:${System.currentTimeMillis()/300000}",co.sanaa.agent.core.work.Domain.INTERNAL,
                            co.sanaa.agent.core.work.WorkKind.INTERNAL_HEALTH_CHECK,org.json.JSONObject().put("check_group_id",entry.id).put("contact_id",entry.id),
                            baseValueKes=300.0,urgencyHalfLifeHours=0.5,estimatedScreenSeconds=60,
                            requires=setOf(co.sanaa.agent.core.work.Capability.SCREEN,co.sanaa.agent.core.work.Capability.NETWORK)))
                        if(offered!=co.sanaa.agent.core.work.WorkQueue.OfferResult.REJECTED_CAP && runtime.groupSettings.row(entry)["paused"]==true)
                            runtime.groupSettings.requestRecovery(entry)
                        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("group_doctor",""))
                        if(offered==co.sanaa.agent.core.work.WorkQueue.OfferResult.REJECTED_CAP)
                            result.error("QUEUE_FULL","Work queue is full; try again after queued work completes",null)
                        else result.success(mapOf("status" to if(offered==co.sanaa.agent.core.work.WorkQueue.OfferResult.DEDUPED)
                            "already_known" else "queued"))
                    }
                }
                "confirmSameWhatsAppGroup" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        require(call.argument<Boolean>("confirmedSameConversation") == true)
                        val keepId = requireNotNull(call.argument<String>("keepId"))
                        val duplicateId = requireNotNull(call.argument<String>("duplicateId"))
                        val name = requireNotNull(call.argument<String>("name"))
                        runtime.queue.withExclusiveDeviceAction {
                            co.sanaa.agent.core.OwnerGroupDuplicates.confirmSelected(runtime, keepId, duplicateId, name)
                        }
                        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_group_identity_confirmed", ""))
                        withContext(Dispatchers.Main) { result.success(true) }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (error: Exception) {
                        withContext(Dispatchers.Main) {
                            result.error("GROUP_IDENTITY", co.sanaa.agent.core.Redactor.safeDiagnostic(error), null)
                        }
                    }
                }
                "promoteAssetLibrary" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { runtime.backend.promoteAssetLibrary().toString() }.fold(
                        { withContext(Dispatchers.Main) { result.success(it) } },
                        { error -> withContext(Dispatchers.Main) { result.error("PROMOTE_ASSET", error.message, null) } })
                }
                "openPromoteTerminal" -> {
                    val launch=packageManager.getLaunchIntentForPackage(AgentRuntime.SOKO_TERMINAL_PACKAGE)
                    if(launch==null)result.error("PROMOTE_TERMINAL","Open Terminal to your shop before preparing this ad.",null)
                    else {startActivity(launch);result.success(true)}
                }
                "planPromoteAd" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val scope=call.argument<String>("scope").orEmpty()
                        check(scope==runtime.currentShopScope() && runtime.config.ownerAllowsWork())
                        val brief=call.argument<String>("brief").orEmpty().trim()
                        val assets=call.argument<List<Map<String,Any?>>>("assets").orEmpty()
                        val plan=co.sanaa.agent.core.promote.PromoteAdPlanner.plan(brief,assets,runtime.groq) {
                            runtime.config.ownerAllowsWork() && runCatching {runtime.currentShopScope()==scope}.getOrDefault(false)
                        }
                        check(scope == runtime.currentShopScope())
                        withContext(Dispatchers.Main){result.success(plan.toString())}
                    } catch(_:Exception){withContext(Dispatchers.Main){result.error("PROMOTE_PLAN","Couldn’t refine this draft. Your current design is unchanged.",null)}}
                }
                "promoteMediaInfo" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val designer=co.sanaa.agent.core.promote.OfferDesigner(applicationContext,call.arguments as Map<*,*>)
                        val layout=designer.composedLayout
                        val frame=co.sanaa.agent.core.promote.OfferStudioGeometry.boxes(layout.hero,call.argument<String>("arrangement") ?: "single",call.argument<Int>("assetCount") ?: 1).first()
                        val info=designer.mediaInfo(call.argument<String>("uri").orEmpty(),call.argument<Number>("atSeconds")?.toDouble() ?: 0.0) +
                            mapOf("frameRatio" to frame.w.toDouble()/frame.h)
                        withContext(Dispatchers.Main) {result.success(info)}
                    } catch(error:Exception) {withContext(Dispatchers.Main) {result.error("PROMOTE_MEDIA","Choose a readable photo or video.",null)}}
                }
                "reviewOfferMovie" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { runtime.backend.renderPromotePreview(call.arguments as Map<*, *>) }.fold({ uri ->
                        withContext(Dispatchers.Main) {
                            if (isFinishing || isDestroyed) { result.success(null); return@withContext }
                            val video = android.widget.VideoView(this@MainActivity)
                            val controls = android.widget.MediaController(this@MainActivity)
                            video.setMediaController(controls)
                            val dialog = android.app.AlertDialog.Builder(this@MainActivity)
                                .setTitle(if(call.argument<String>("previewLabel")=="Portrait version")"Portrait version" else "Your ad").setView(video)
                                .setNegativeButton("Keep editing") { _, _ -> result.success(null) }
                                .setPositiveButton("Use this video") { _, _ -> result.success(uri.toString()) }
                                .setOnCancelListener { result.success(null) }.create()
                            dialog.setOnDismissListener { video.stopPlayback() }
                            dialog.show()
                            val approve = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                            approve.isEnabled = false
                            video.setOnPreparedListener { it.isLooping = true; video.start(); approve.isEnabled = true }
                            video.setOnErrorListener { _, _, _ ->
                                dialog.dismiss()
                                result.error("PLAYBACK", "Could not play this preview. Try another clip.", null)
                                true
                            }
                            video.setVideoURI(uri)
                        }
                    }, { error -> withContext(Dispatchers.Main) { result.error("PROMOTE_ASSET", error.message, null) } })
                }
                "promoteEditorDrafts", "savePromoteEditorDraft", "deletePromoteEditorDraft" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val scope = runtime.currentShopScope()
                        val drafts = PromoteEditorDrafts(applicationContext, scope)
                        when (call.method) {
                            "promoteEditorDrafts" -> mapOf("scope" to scope, "drafts" to drafts.list())
                            else -> {
                                check(scope == call.argument<String>("scope")) { "Open the shop that owns this draft." }
                                val id = requireNotNull(call.argument<String>("briefId"))
                                if (call.method == "savePromoteEditorDraft") drafts.save(id, requireNotNull(call.argument<String>("recipe")))
                                else check(drafts.remove(id))
                                true
                            }
                        }
                    }.fold({ value -> withContext(Dispatchers.Main) { result.success(value) } },
                        { withContext(Dispatchers.Main) { result.error("PROMOTE_DRAFT", "Could not access drafts for this shop.", null) } })
                }
                "promoteUploadContext", "previewOfferDesign", "savePromoteAsset" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val copies = getSharedPreferences("promote_designs", MODE_PRIVATE)
                        if (call.method == "promoteUploadContext") {
                            val scope = runtime.currentShopScope()
                            val previous = call.argument<String>("copyId")?.let { copies.getString("$scope/$it", null) }
                            val draftId = call.argument<String>("draftId")
                            val recipe = if (draftId == null) previous else {
                                check(scope == call.argument<String>("scope")) { "Open the shop that owns this draft." }
                                requireNotNull(PromoteEditorDrafts(applicationContext, scope).read(draftId)) { "This saved draft is unavailable." }
                            }
                            mapOf("scope" to scope, "briefId" to (draftId ?: java.util.UUID.randomUUID().toString()), "recipe" to recipe)
                        } else if (call.method == "previewOfferDesign") {
                            require(runtime.currentShopScope() == call.argument<String>("scope")) { "Reopen the offer in your current shop." }
                            co.sanaa.agent.core.promote.OfferDesigner(applicationContext, call.arguments as Map<*, *>).render(draftPreview = call.argument<Boolean>("draftPreview") == true)
                        } else {
                            require(runtime.currentShopScope() == call.argument<String>("scope")) { "Reopen the offer in your current shop." }
                            val designer = call.argument<Int>("design")?.let {
                                co.sanaa.agent.core.promote.OfferDesigner(applicationContext, call.arguments as Map<*, *>)
                            }
                            val sources = call.argument<List<String>>("sources").orEmpty()
                            val motion = designer != null && (((call.argument<Number>("layoutVersion")?.toInt() ?: 0)>=2) || sources.size > 1 || sources.any { contentResolver.getType(Uri.parse(it)) == "video/mp4" })
                            fun approvedMovie(key:String):Uri = Uri.parse(requireNotNull(call.argument<String>(key)) {"Review this video before starting."}).also {
                                val scope=runtime.currentShopScope().replace(':','-')
                                require(it.authority=="$packageName.files" && it.pathSegments.size==3 &&
                                    it.pathSegments.take(2)==listOf("agent_creatives","promote-$scope") && it.lastPathSegment.orEmpty().endsWith(".mp4"))
                            }
                            val reviewed=if(motion)approvedMovie("reviewedMovie") else null
                            val portrait=if(motion && (call.argument<Number>("layoutVersion")?.toInt() ?: 0)>=2)
                                if(call.argument<String>("aspect")=="portrait")reviewed else approvedMovie("reviewedPortrait") else null
                            val saved = runtime.backend.savePromoteAsset(reviewed ?: Uri.parse(call.argument<String>("uri").orEmpty()),
                                call.argument<String>("scope").orEmpty(), call.argument<String>("briefId").orEmpty(),
                                call.argument<String>("title").orEmpty(), call.argument<String>("description").orEmpty(),
                                call.argument<String>("price").orEmpty(), call.argument<Int>("hours") ?: 6, designer?.takeUnless { motion }?.let { requireNotNull(call.argument<ByteArray>("approvedArtwork")) { "Preview this design before starting." } }, designer?.movieY ?: 0,portrait)
                            val scope = call.argument<String>("scope").orEmpty()
                            val title = call.argument<String>("title").orEmpty().trim()
                            val description = call.argument<String>("description").orEmpty().trim()
                            val price = call.argument<String>("price").orEmpty().trim()
                            val caption = if (call.argument<String>("captionOrder") == "title-price-details") {
                                listOf(title, price, description).filter(String::isNotBlank).joinToString("\n")
                            } else co.sanaa.agent.core.promote.UploadedOfferCopy.prepare(title,description,price) { prompt ->
                                runtime.groq.completeJson(prompt,co.sanaa.agent.api.ModelSchema("offer_layout",
                                    mapOf("lead" to co.sanaa.agent.api.FieldType.STRING)),saved.getString("brief_id")).optString("lead")
                            }
                            val studio = co.sanaa.agent.core.AdStudioSettings(applicationContext).read(scope)
                            val offer = UploadedOffer(saved.getString("brief_id"),saved.getString("original_digest"),
                                saved.getString("portrait_digest"),saved.getString("mime"),caption,studio.getLong("revision"),saved.optString("short_digest"),saved.optString("status_digest",saved.getString("original_digest")))
                            check(scope == runtime.currentShopScope()) { "Shop changed after upload. Switch back to start this boost." }
                            val campaign = runtime.promoteCampaigns.campaign(offer.id) ?: run {
                                val targets = uploadedTargets(scope, offer)
                                val requested = PromoteCampaign(id=offer.id,name=title.take(100),primaryListingId="",uploadedOffer=offer,
                                    startsAtMillis=System.currentTimeMillis(), durationMillis=(call.argument<Int>("hours") ?: 6)*3_600_000L,
                                    targetAdCount=targets.size.coerceAtLeast(1),targets=targets,shopScope=scope,
                                    primaryTitle=title,startOnActivation=true)
                                val draft = if (targets.isEmpty() || promoteAdmission(requested).blocker == null) requested else {
                                    val feasible = targets.fold(emptyList<PromoteTarget>()) { accepted,target ->
                                        val next = accepted + target
                                        if (promoteAdmission(requested.copy(targets=next,targetAdCount=next.size)).blocker == null) next else accepted
                                    }
                                    if (feasible.isEmpty()) requested else requested.copy(targets=feasible,targetAdCount=feasible.size)
                                }
                                check(runtime.promoteCampaigns.save(draft))
                                draft
                            }
                            if (campaign.status == PromoteStatus.DRAFT) {
                                val plan = promoteAdmission(campaign)
                                if (plan.blocker == null && campaign.targets.isNotEmpty() &&
                                    runtime.promoteCampaigns.setStatus(campaign.id,PromoteStatus.ACTIVE,plan.startsAt))
                                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("promote_campaign_activated",campaign.id))
                            }
                            if (designer != null) {
                                copies.edit().putString(scope+"/"+offer.id, org.json.JSONObject((call.arguments as Map<*, *>).filterKeys { it != "approvedArtwork" && it != "reviewedMovie" && it != "reviewedPortrait" }).toString()).apply()
                            }
                            PromoteEditorDrafts(applicationContext, scope).remove(offer.id)
                            runtime.flushPromoteObservations()
                            mapOf("active" to (runtime.promoteCampaigns.campaign(offer.id)?.status == PromoteStatus.ACTIVE),
                                "usedBytes" to saved.getLong("used_bytes"), "limitBytes" to saved.getLong("limit_bytes"))
                        }
                    }.fold({ withContext(Dispatchers.Main) { result.success(it) } },
                        { error -> withContext(Dispatchers.Main) { result.error("PROMOTE_ASSET", error.message, null) } })
                }
                "promoteCatalog" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val expected = call.argument<String>("scope")
                        if (expected != null) check(runtime.currentShopScope() == expected) { "Your shop changed. Reopen this boost." }
                        runtime.soko.promotableOfferings().distinctBy { it.id }.map { listing -> mapOf(
                            "id" to listing.id, "title" to listing.title, "description" to listing.description.take(220),
                            "priceUgx" to listing.priceUgx, "imageUrl" to listing.imageUrl, "type" to co.sanaa.agent.core.growth.GrowthStore.typeOf(listing),
                            "category" to listing.category, "viewCount" to listing.viewCount,
                            "imageAvailable" to (!listing.imageUrl.isNullOrBlank() && co.sanaa.agent.modules.TikTokProductContent.isPromotable(listing)),
                        ) }.also { if (expected != null) check(runtime.currentShopScope() == expected) { "Your shop changed. Reopen this boost." } }
                    }.fold({ rows -> withContext(Dispatchers.Main) { result.success(rows) } },
                        { error ->
                            val diagnostic = org.json.JSONObject().put("operation", "promote_catalog")
                                .put("error_class", error.javaClass.simpleName).put("app_build", co.sanaa.agent.BuildConfig.VERSION_CODE)
                            runCatching { runtime.evaluation.record("promote_api_error", fields = diagnostic) }
                            android.util.Log.w("AmaraPromote", diagnostic.toString())
                            withContext(Dispatchers.Main) { result.error("PROMOTE_CATALOG", error.message, null) }
                        })
                }
                "promoteTargets" -> {
                    val deviceId = runtime.backend.pairingDeviceId()
                    val groups = runtime.contacts.listAll().filter { it.isGroup }
                    val destinations = groups.map { co.sanaa.agent.core.work.sources.GroupDestination(it.id, it.displayName) }
                    val rows = groups.map { entry ->
                        val row = runtime.groupSettings.row(entry)
                        val matches = when (val found = runtime.contacts.resolve(co.sanaa.agent.core.ContactQuery(name = entry.displayName, isGroup = true))) {
                            is co.sanaa.agent.core.Resolution.Unique -> 1
                            is co.sanaa.agent.core.Resolution.Ambiguous -> found.entries.size
                            co.sanaa.agent.core.Resolution.NotFound -> 0
                        }
                        val readiness = co.sanaa.agent.modules.GroupPromotionReadiness.describe(row, matches,
                            co.sanaa.agent.core.work.sources.GroupDestinationBinding.matches(entry.id, entry.displayName, destinations))
                        val authorized = runtime.contacts.authorizeOutgoingSend(presentedName = entry.displayName,
                            presentedNumber = null, visibleThreadLabel = entry.displayName, isGroup = true) is co.sanaa.agent.core.DispatchDecision.Allowed
                        mapOf("id" to entry.id, "name" to entry.displayName, "deviceId" to deviceId,
                            "allowed" to (runtime.groupSettings.allows(entry, "promote") && authorized),
                            "ready" to (readiness["promotionsReady"] == true && !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(entry.displayName) && entry.canSend),
                            "paused" to (row["paused"] == true), "intervalMinutes" to runtime.groupSettings.interval(entry))
                    }
                    val tiktokHandle = runtime.dailyPosting.tikTokHandle()
                    val tiktokAccount = runtime.dailyPosting.storedSettingsAccount("tiktok", tiktokHandle)
                    val currentShop = runCatching { runtime.currentShopScope() }.getOrNull()
                    if (call.argument<String>("scope")?.let { it != currentShop } == true) {
                        result.error("PROMOTE_SCOPE", "Your shop changed. Refresh your boosts.", null)
                        return@setMethodCallHandler
                    }
                    val tiktokReady = deviceId.isNotBlank() && runtime.config.ownerAllowsWork() &&
                        co.sanaa.agent.core.work.TikTokActiveProfilePolicy.valid(tiktokHandle) &&
                        tiktokAccount?.let { it.handle.equals(tiktokHandle, true) && it.shop == currentShop } == true
                    result.success(rows + mapOf(
                        "id" to "tiktok",
                        "name" to if (tiktokHandle.isBlank()) "TikTok account not configured" else "TikTok $tiktokHandle",
                        "deviceId" to deviceId,
                        "allowed" to tiktokReady,
                        "ready" to tiktokReady,
                        "readinessReason" to if (tiktokReady) "TikTok account ready · every ${runtime.config.tikTokPostIntervalMinutes} min" else
                            "Confirm the selected TikTok account and Soko shop",
                        "paused" to false,
                        "intervalMinutes" to runtime.config.tikTokPostIntervalMinutes,
                        "destination" to "TIKTOK",
                    ))
                }
                "promoteCampaigns" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val campaigns = runtime.promoteCampaigns.campaigns()
                        val scope = runCatching { runtime.currentShopScope() }.getOrNull()
                        if (scope.isNullOrBlank()) {
                            withContext(Dispatchers.Main) { result.error("PROMOTE_SCOPE", "Open your shop to view its boosts.", null) }
                            return@launch
                        }
                        val rows = campaigns.filter { campaignMatchesShop(it, scope) }.map { savedCampaign ->
                        val campaign = refreshEmptyUploadPlan(savedCampaign)
                        val receipts = runtime.promoteCampaigns.slots(campaign.id)
                        val progress = co.sanaa.agent.core.promote.PromoteProgress.from(campaign, receipts)
                        val admission = if(campaign.status in setOf(co.sanaa.agent.core.promote.PromoteStatus.DRAFT,
                            co.sanaa.agent.core.promote.PromoteStatus.PAUSED)) promoteAdmission(campaign) else null
                        val selectedAccount = runtime.dailyPosting.tikTokHandle()
                        val neededTikTokAccount = if (campaign.status == co.sanaa.agent.core.promote.PromoteStatus.ACTIVE) {
                            campaign.targets.firstOrNull {
                                it.destination == co.sanaa.agent.core.promote.PromoteDestination.TIKTOK &&
                                    it.deviceId == runtime.backend.pairingDeviceId() &&
                                    !it.targetId.equals(selectedAccount, ignoreCase = true)
                            }?.targetId
                        } else null
                        val now = System.currentTimeMillis()
                        val nextAd = co.sanaa.agent.core.promote.PromoteSchedule.nextOpenOrUpcoming(
                            campaign, now, receipts.mapTo(mutableSetOf()) { it.index }
                        )?.scheduledAtMillis
                        mapOf("id" to campaign.id, "name" to campaign.name, "primaryListingId" to campaign.primaryListingId,
                            "supportingListingIds" to campaign.supportingListingIds, "startsAtMillis" to campaign.startsAtMillis,
                            "endsAtMillis" to campaign.endsAtMillis, "durationMillis" to campaign.durationMillis,
                            "targetAdCount" to campaign.targetAdCount, "targetCount" to campaign.targets.size,
                            "canCopyDesign" to getSharedPreferences("promote_designs", MODE_PRIVATE).contains(campaign.shopScope+"/"+campaign.id),
                            "uploadedDestinations" to campaign.uploadedOffer?.let { campaign.targets.map { target ->
                                when(target.destination) {
                                    PromoteDestination.WHATSAPP_GROUPS -> runtime.contacts.byId(target.targetId)?.displayName ?: "WhatsApp group"
                                    PromoteDestination.WHATSAPP_STATUS -> "WhatsApp Status"
                                    PromoteDestination.TIKTOK -> "TikTok ${target.targetId}"
                                    PromoteDestination.YOUTUBE -> "YouTube ${target.targetId}"
                                    PromoteDestination.INSTAGRAM -> "Instagram ${target.targetId}"
                                }
                            } },
                            "status" to campaign.status.name, "primaryTitle" to campaign.primaryTitle, "primaryImageUrl" to campaign.primaryImageUrl,
                            "activationBlocker" to admission?.blocker.orEmpty(),
                            "activationStartAt" to (admission?.startsAt ?: campaign.startsAtMillis),
                            "remainingToday" to admission?.remainingToday,
                            "neededTikTokAccount" to neededTikTokAccount,
                            "nextAdAt" to nextAd, "startOnActivation" to campaign.startOnActivation,
                            "verified" to progress.verified,
                            "uncertain" to progress.uncertain,
                            "failed" to progress.failed,
                            "held" to progress.held,
                            "missed" to progress.missed,
                            "pending" to progress.pending,
                            "receipts" to receipts.map { receipt ->
                                val target = campaign.targets.takeIf { it.isNotEmpty() }?.let { it.getOrNull(receipt.index % it.size) }
                                val displayed = progress.outcomes.getOrNull(receipt.index) ?: receipt.outcome
                                mapOf("index" to receipt.index, "targetKey" to receipt.targetKey,
                                    "destination" to target?.destination?.name.orEmpty(),
                                    "targetId" to target?.targetId.orEmpty(),
                                    "claimedAtMillis" to receipt.claimedAtMillis,
                                    "outcome" to displayed.name, "detail" to if (displayed != receipt.outcome)
                                        "Window ended before delivery was confirmed. Last recorded state: ${receipt.outcome.name.lowercase()}." else receipt.detail)
                            },
                            "targets" to campaign.targets.map { mapOf("destination" to it.destination.name, "targetId" to it.targetId) })
                        }
                        if (runCatching { runtime.currentShopScope() }.getOrNull() != scope) {
                            withContext(Dispatchers.Main) { result.error("PROMOTE_SCOPE", "Your shop changed. Refresh your boosts.", null) }
                            return@launch
                        }
                        if (call.argument<Boolean>("includeScope") == true) mapOf("scope" to scope, "campaigns" to rows) else rows
                    }.fold({ rows -> withContext(Dispatchers.Main) { result.success(rows) } },
                        { error ->
                            val diagnostic = org.json.JSONObject().put("operation", "promote_campaigns")
                                .put("error_class", error.javaClass.simpleName).put("app_build", co.sanaa.agent.BuildConfig.VERSION_CODE)
                            runCatching { runtime.evaluation.record("promote_api_error", fields = diagnostic) }
                            android.util.Log.w("AmaraPromote", diagnostic.toString())
                            withContext(Dispatchers.Main) { result.error("PROMOTE_CAMPAIGNS", error.message, null) }
                        })
                }
                "syncPromoteCampaignProgress" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val campaign=runtime.promoteCampaigns.campaign(call.argument<String>("id").orEmpty()) ?: error("Boost not found")
                        val scope=runtime.currentShopScope()
                        check(campaignMatchesShop(campaign, scope)) { "This boost's original shop could not be confirmed" }
                        check(runtime.promoteCampaigns.queueCurrentProgress(campaign.id,scope))
                        runtime.flushPromoteObservations()
                        true
                    }.fold({ value -> withContext(Dispatchers.Main) { result.success(value) } },
                        { withContext(Dispatchers.Main) { result.error("PROMOTE_SYNC","Could not sync this boost for the verified shop",null) } })
                }
                "createPromoteCampaign" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val args = call.arguments as? Map<*, *> ?: error("Campaign details are required")
                        val scope = runtime.currentShopScope()
                        check(args["scope"] == null || args["scope"] == scope) { "Your shop changed. Reopen this boost." }
                        val offerings = runtime.soko.promotableOfferings().associateBy { it.id }
                        val primaryId = args["primaryListingId"]?.toString().orEmpty()
                        check(offerings[primaryId]?.let { co.sanaa.agent.modules.TikTokProductContent.isPromotable(it) } == true) {
                            "Choose an active catalogue listing with a usable photo and product link"
                        }
                        val selectedIds = (args["targetIds"] as? List<*>)?.map { it.toString() }?.toSet().orEmpty()
                        val includeTikTok = "tiktok" in selectedIds
                        val selectedGroups = selectedIds - "tiktok"
                        val deviceId = runtime.backend.pairingDeviceId()
                        check(deviceId.isNotBlank()) { "Pair this device before creating a campaign" }
                        val allGroups = runtime.contacts.listAll().filter { it.isGroup }
                        val allDestinations = allGroups.map { co.sanaa.agent.core.work.sources.GroupDestination(it.id, it.displayName) }
                        val targets = selectedGroups.map { groupId ->
                            val group = allGroups.singleOrNull { it.id == groupId } ?: error("A selected group is no longer saved")
                            val readiness = co.sanaa.agent.modules.GroupPromotionReadiness.describe(runtime.groupSettings.row(group),
                                when (val found = runtime.contacts.resolve(co.sanaa.agent.core.ContactQuery(name = group.displayName, isGroup = true))) {
                                    is co.sanaa.agent.core.Resolution.Unique -> 1
                                    is co.sanaa.agent.core.Resolution.Ambiguous -> found.entries.size
                                    co.sanaa.agent.core.Resolution.NotFound -> 0
                                }, co.sanaa.agent.core.work.sources.GroupDestinationBinding.matches(group.id, group.displayName, allDestinations))
                            val authorized = runtime.contacts.authorizeOutgoingSend(presentedName = group.displayName,
                                presentedNumber = null, visibleThreadLabel = group.displayName, isGroup = true) is co.sanaa.agent.core.DispatchDecision.Allowed
                            val policy = runtime.groupSettings.row(group)
                            check(group.ambiguity == co.sanaa.agent.core.Ambiguity.UNIQUE && group.canSend &&
                                readiness["promotionsReady"] == true && !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(group.displayName) &&
                                authorized && policy["paused"] != true && runtime.groupSettings.allows(group, "promote")) {
                                "${group.displayName} needs identity review, posting permission, or resume before it can be selected"
                            }
                            co.sanaa.agent.core.promote.PromoteTarget(co.sanaa.agent.core.promote.PromoteDestination.WHATSAPP_GROUPS,
                                group.id, deviceId, runtime.groupSettings.interval(group).coerceIn(60, 10080) * 60_000L)
                        }.toMutableList()
                        if (includeTikTok) {
                            val handle = runtime.dailyPosting.tikTokHandle()
                            val account = runtime.dailyPosting.storedSettingsAccount("tiktok", handle)
                            check(runtime.config.ownerAllowsWork() &&
                                co.sanaa.agent.core.work.TikTokActiveProfilePolicy.valid(handle) &&
                                account?.let { it.handle.equals(handle, true) && it.shop == runtime.currentShopScope() } == true) {
                                "Enable TikTok posting and confirm the selected account belongs to this paired Soko shop"
                            }
                            targets.add(co.sanaa.agent.core.promote.PromoteTarget(
                                co.sanaa.agent.core.promote.PromoteDestination.TIKTOK,
                                handle, deviceId, runtime.config.tikTokPostIntervalMinutes.coerceIn(10L, 480L) * 60_000L))
                        }
                        val supportIds = (args["supportingListingIds"] as? List<*>)?.map { it.toString() }?.distinct().orEmpty()
                        check(supportIds.all { id -> offerings[id]?.let { co.sanaa.agent.modules.TikTokProductContent.isPromotable(it) } == true }) {
                            "Every supporting item must be an active catalogue listing with a usable photo and link"
                        }
                        val discountLabel = args["discountLabel"]?.toString()?.trim().orEmpty()
                        val discountAmount = args["discountAmount"]?.toString()?.trim().orEmpty()
                        val widgets = (args["widgets"] as? List<*>)?.mapNotNull { raw ->
                            val widget = raw as? Map<*, *> ?: return@mapNotNull null
                            co.sanaa.agent.core.promote.PromoteWidget(
                                co.sanaa.agent.core.promote.PromoteWidget.Type.valueOf(widget["type"].toString()),
                                widget["value"]?.toString().orEmpty())
                        }.orEmpty()
                        val campaign = co.sanaa.agent.core.promote.PromoteCampaign(
                            id = java.util.UUID.randomUUID().toString(), name = args["name"]?.toString()?.trim().orEmpty(),
                            primaryListingId = primaryId, supportingListingIds = supportIds,
                            startsAtMillis = (args["startsAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                            durationMillis = ((args["durationHours"] as? Number)?.toLong() ?: 24L) * 60 * 60 * 1000,
                            targetAdCount = (args["targetAdCount"] as? Number)?.toInt() ?: 1, targets = targets,
                            shopScope = scope, startOnActivation = args["startOnActivation"] == true,
                            primaryTitle = offerings.getValue(primaryId).title.take(240),
                            primaryImageUrl = offerings.getValue(primaryId).imageUrl.orEmpty().takeIf { it.length<=4096 }.orEmpty(),
                            discount = if (discountLabel.isBlank() && discountAmount.isBlank()) null else
                                co.sanaa.agent.core.promote.PromoteDiscount(discountLabel, discountAmount), widgets = widgets)
                        check(campaign.draftValidationError() == null) { campaign.draftValidationError().orEmpty() }
                        check(scope == runtime.currentShopScope()) { "Your shop changed. Reopen this boost." }
                        check(runtime.promoteCampaigns.save(campaign)) { "A campaign with this ID already exists" }
                        runtime.flushPromoteObservations()
                        mapOf("id" to campaign.id, "status" to campaign.status.name,
                            "slotIntervalMinutes" to (campaign.durationMillis / campaign.targetAdCount / 60_000L),
                            "activationBlocker" to campaign.validationError().orEmpty(),
                            "message" to "Draft saved. Cadence and daily limits are checked when you activate it; nothing has been posted.")
                    }.fold({ value -> withContext(Dispatchers.Main) { result.success(value) } },
                        { error ->
                            val diagnostic = org.json.JSONObject().put("operation", "promote_create")
                                .put("error_class", error.javaClass.simpleName).put("app_build", co.sanaa.agent.BuildConfig.VERSION_CODE)
                            runCatching { runtime.evaluation.record("promote_api_error", fields = diagnostic) }
                            android.util.Log.w("AmaraPromote", diagnostic.toString())
                            withContext(Dispatchers.Main) { result.error("PROMOTE_CREATE", error.message, null) }
                        })
                }
                "setPromoteCampaignStatus" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val id = call.argument<String>("id").orEmpty()
                        val status = co.sanaa.agent.core.promote.PromoteStatus.valueOf(call.argument<String>("status").orEmpty())
                        val stored = runtime.promoteCampaigns.campaign(id) ?: error("Campaign was not found")
                        val original = if (status == PromoteStatus.ACTIVE) refreshEmptyUploadPlan(stored) else stored
                        check(campaignMatchesShop(original, runtime.currentShopScope())) { "Open the shop that owns this boost." }
                        val admission = if(status==co.sanaa.agent.core.promote.PromoteStatus.ACTIVE) promoteAdmission(original) else null
                        if(admission?.blocker!=null) error(admission.blocker.orEmpty())
                        val campaign = if(admission!=null) original.copy(startsAtMillis=admission.startsAt) else original
                        if (status == co.sanaa.agent.core.promote.PromoteStatus.ACTIVE) {
                            check(runtime.config.ownerAllowsWork()) { "Turn Amara on before activating this campaign" }
                            check(campaign.shopScope==runtime.currentShopScope()) { "This boost belongs to another shop. Create a new one." }
                            if (campaign.uploadedOffer != null) {
                                val available = uploadedTargets(campaign.shopScope,campaign.uploadedOffer)
                                check(campaign.targets.all { it in available }) { "A destination changed. Review the saved boost." }
                            } else {
                            val offerings = runtime.soko.promotableOfferings().associateBy { it.id }
                            val primary = offerings[campaign.primaryListingId]?.takeIf {
                                co.sanaa.agent.modules.TikTokProductContent.isPromotable(it)
                            } ?: error("This item is no longer eligible; review the catalogue before activation")
                            check(campaign.supportingListingIds.all { id -> offerings[id]?.let {
                                co.sanaa.agent.modules.TikTokProductContent.isPromotable(it)
                            } == true }) { "A supporting listing is no longer eligible; review the catalogue before activation" }
                            val headline = co.sanaa.agent.modules.AdHeadlinePlanner.choose(primary, runtime.groq, "promote-activation:$id")
                            val preparedSlots = co.sanaa.agent.core.promote.PromoteSchedule.slots(campaign).all { slot ->
                                val supporting = slot.supportingListingId?.let(offerings::get)
                                co.sanaa.agent.core.promote.PromoteCreativeBuilder.build(
                                    campaign, slot, primary, supporting, primary.raw.optString("shop_name"),
                                    runtime.config.publicAdWhatsApp, headline = headline,
                                ) != null
                            }
                            check(preparedSlots) { "Amara could not prepare every campaign ad variation; no campaign was activated" }
                            }
                            if (campaign.targets.any { it.destination == co.sanaa.agent.core.promote.PromoteDestination.WHATSAPP_GROUPS })
                                check(runtime.config.whatsAppGroupsEnabled) {
                                    "Turn WhatsApp group ads on before activating this campaign"
                                }
                            val deviceId = runtime.backend.pairingDeviceId()
                            check(campaign.targets.all { it.deviceId == deviceId && (campaign.uploadedOffer != null || it.destination in setOf(
                                co.sanaa.agent.core.promote.PromoteDestination.WHATSAPP_GROUPS,
                                co.sanaa.agent.core.promote.PromoteDestination.TIKTOK,
                            )) }) {
                                "This app can activate WhatsApp groups and TikTok assigned to this paired device"
                            }
                            campaign.targets.forEach { target ->
                                if (campaign.uploadedOffer != null) return@forEach
                                if (target.destination == co.sanaa.agent.core.promote.PromoteDestination.TIKTOK) {
                                    val handle = runtime.dailyPosting.tikTokHandle()
                                    val account = runtime.dailyPosting.storedSettingsAccount("tiktok", handle)
                                    check(co.sanaa.agent.core.work.TikTokActiveProfilePolicy.valid(handle) &&
                                        target.targetId.equals(handle, true) && account?.let {
                                            it.handle.equals(handle, true) && it.shop == runtime.currentShopScope()
                                        } == true && target.minIntervalMillis == runtime.config.tikTokPostIntervalMinutes.coerceIn(10L, 480L) * 60_000L) {
                                        "TikTok account or posting interval changed; review the campaign before resuming"
                                    }
                                    return@forEach
                                }
                                val group = runtime.contacts.byId(target.targetId) ?: error("A campaign group is no longer saved")
                                val allGroups = runtime.contacts.listAll().filter { it.isGroup }
                                val allDestinations = allGroups.map { co.sanaa.agent.core.work.sources.GroupDestination(it.id, it.displayName) }
                                val resolution = runtime.contacts.resolve(co.sanaa.agent.core.ContactQuery(name = group.displayName, isGroup = true))
                                val matchCount = when (resolution) {
                                    is co.sanaa.agent.core.Resolution.Unique -> 1
                                    is co.sanaa.agent.core.Resolution.Ambiguous -> resolution.entries.size
                                    co.sanaa.agent.core.Resolution.NotFound -> 0
                                }
                                val readiness = co.sanaa.agent.modules.GroupPromotionReadiness.describe(runtime.groupSettings.row(group), matchCount,
                                    co.sanaa.agent.core.work.sources.GroupDestinationBinding.matches(group.id, group.displayName, allDestinations))
                                val authorized = runtime.contacts.authorizeOutgoingSend(presentedName = group.displayName,
                                    presentedNumber = null, visibleThreadLabel = group.displayName, isGroup = true) is co.sanaa.agent.core.DispatchDecision.Allowed
                                check(group.isGroup && group.ambiguity == co.sanaa.agent.core.Ambiguity.UNIQUE && group.canSend &&
                                    readiness["promotionsReady"] == true && authorized && !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(group.displayName) &&
                                    runtime.groupSettings.allows(group, "promote") && runtime.groupSettings.row(group)["paused"] != true) {
                                    "${group.displayName} is no longer ready for promotion"
                                }
                                check(runtime.groupSettings.interval(group).coerceIn(60, 10080) * 60_000L == target.minIntervalMillis) {
                                    "${group.displayName} posting interval changed; create a new schedule for the new cadence"
                                }
                            }

                        }
                        val finalPlan = if(status==co.sanaa.agent.core.promote.PromoteStatus.ACTIVE) promoteAdmission(original) else null
                        check(finalPlan?.blocker==null) { finalPlan?.blocker.orEmpty() }
                        check(campaignMatchesShop(original, runtime.currentShopScope())) { "Open the shop that owns this boost." }
                        val refreshedTargets = original.targets.takeIf {
                            original.uploadedOffer != null && it.isNotEmpty() && it != stored.targets
                        }
                        check(runtime.promoteCampaigns.setStatus(id, status, finalPlan?.startsAt, refreshedTargets)) { "Campaign status change is not allowed" }
                        runtime.flushPromoteObservations()
                        if (status == co.sanaa.agent.core.promote.PromoteStatus.ACTIVE)
                            runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("promote_campaign_activated", id))
                        mapOf("id" to id, "status" to status.name)
                    }.fold({ value -> withContext(Dispatchers.Main) { result.success(value) } },
                        { error ->
                            val diagnostic = org.json.JSONObject().put("operation", "promote_status")
                                .put("error_class", error.javaClass.simpleName).put("app_build", co.sanaa.agent.BuildConfig.VERSION_CODE)
                            runCatching { runtime.evaluation.record("promote_api_error", fields = diagnostic) }
                            android.util.Log.w("AmaraPromote", diagnostic.toString())
                            withContext(Dispatchers.Main) { result.error("PROMOTE_STATUS", error.message, null) }
                        })
                }
                "whatsappGroupDiscovery" -> result.success(
                    co.sanaa.agent.core.WhatsAppGroupDiscovery(applicationContext).snapshot(runtime.contacts))
                "whatsappGroupsOverview" -> result.success(mapOf(
                    "publicAdWhatsApp" to runtime.config.publicAdWhatsApp,
                    "groupsEnabled" to runtime.config.whatsAppGroupsEnabled,
                    "whatsAppEnabled" to runtime.config.whatsAppAutomationEnabled,
                    "ownerOn" to co.sanaa.agent.core.OwnerPower(applicationContext).isOn(),
                    "publishingPaused" to co.sanaa.agent.core.CreativeQualityHold(applicationContext).active))
                "discoverWhatsAppGroups" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val snapshot=runtime.queue.tryWithExclusiveDeviceAction {
                            check(hasWindowFocus()) { "Keep Amara open to start discovery." }
                            check(co.sanaa.agent.core.OwnerPower(applicationContext).isOn()) { "Turn Amara on to discover groups." }
                            check(runtime.actions.isAvailable()) { "Restore phone access to discover groups." }
                            runtime.workLoop.pauseForInspection(90_000)
                            try {
                                kotlinx.coroutines.withTimeout(80_000) {
                                    val knownNames=runtime.contacts.listAll().filter { it.isGroup &&
                                        it.ambiguity==co.sanaa.agent.core.Ambiguity.UNIQUE && it.revocationEvidence==null }
                                        .map { it.displayName }
                                    val names=runtime.actions.discoverWhatsAppGroups(co.sanaa.agent.actions.WhatsAppKnownGroupNames.MANAGEMENT_PAGES, knownNames)
                                    check(co.sanaa.agent.core.OwnerPower(applicationContext).isOn()) { "Amara was paused during discovery." }
                                    val discovery=co.sanaa.agent.core.WhatsAppGroupDiscovery(applicationContext)
                                    val duplicates=runtime.actions.lastWhatsAppGroupDiscoveryDuplicates
                                    val repaired=repairObservedGroupNames(runtime,names)
                                    discovery.record(names,duplicates,runtime.actions.lastWhatsAppGroupDiscoveryComplete,
                                        runtime.actions.lastWhatsAppGroupDiscoveryKnownNames)
                                    discovery.snapshot(runtime.contacts)+("namesRepaired" to repaired)
                                }
                            } finally {
                                withContext(kotlinx.coroutines.NonCancellable) {
                                    try {
                                        if(runtime.actions.snapshot().packageName=="com.whatsapp") withContext(Dispatchers.Main) {
                                            startActivity(Intent(applicationContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                                        }
                                    } finally { runtime.workLoop.pauseForInspection(0) }
                                }
                            }
                        } ?: error("The phone is busy finishing another action. Try discovery again shortly.")
                        withContext(Dispatchers.Main) { result.success(snapshot) }
                    } catch(cancelled:kotlinx.coroutines.CancellationException) {
                        withContext(Dispatchers.Main) { result.error("GROUP_DISCOVERY", "Discovery stopped before completion. Try again when the phone is free.", null) }
                    } catch(error:Exception) {
                        withContext(Dispatchers.Main) { result.error("GROUP_DISCOVERY",error.message,null) }
                    }
                }
                "addDiscoveredWhatsAppGroup", "addWhatsAppGroupByName" -> {
                    try {
                        val entry=co.sanaa.agent.core.WhatsAppGroupDiscovery(applicationContext).add(runtime.contacts,
                            call.argument<String>("name").orEmpty(),call.method=="addDiscoveredWhatsAppGroup")
                        result.success(mapOf("id" to entry.id,"name" to entry.displayName))
                    } catch(error:Exception) { result.error("GROUP_ADD",error.message,null) }
                }
                "whatsappGroupSettings" -> {
                    val publicationPaused = co.sanaa.agent.core.CreativeQualityHold(applicationContext).active
                    val requests = runtime.workQueue.groupPromotionRequestDetails()
                    val requestDetails=runCatching { co.sanaa.agent.core.ModuleActivityStore(applicationContext).use { store ->
                        requests.mapValues { store.receiptEvidence(it.value.first) to store.receiptOutcome(it.value.first) }
                    } }.getOrDefault(emptyMap())
                    val statusRows=co.sanaa.agent.core.work.GroupStatusDistribution(runtime).receiptRows()
                    val groups=runtime.contacts.listAll().filter {it.isGroup}
                    val duplicatePairs = co.sanaa.agent.core.OwnerGroupDuplicates.reviewPairs(groups)
                    val destinations=groups.map {co.sanaa.agent.core.work.sources.GroupDestination(it.id,it.displayName)}
                    result.success(groups.filter { it.revocationEvidence != "Owner removed from WhatsApp groups" }.map {
                        val row=runtime.groupSettings.row(it)
                        val matches=when(val found=runtime.contacts.resolve(co.sanaa.agent.core.ContactQuery(name=it.displayName,isGroup=true))) {
                            is co.sanaa.agent.core.Resolution.Unique -> 1
                            is co.sanaa.agent.core.Resolution.Ambiguous -> found.entries.size
                            co.sanaa.agent.core.Resolution.NotFound -> 0
                        }
                        val request=requests[it.id]
                        val receipt=requestDetails[it.id]
                        val effect=request?.let { row -> runtime.memory.findSideEffectTransaction(row.first) }
                        val canRetry=if(request!=null && request.second=="COMPLETED" && effect==null &&
                            receipt?.second==co.sanaa.agent.core.ModuleActivityStore.Receipt.OUTCOME_FAILED_BEFORE_DISPATCH)
                            co.sanaa.agent.core.OwnerGroupPromotions.canRetryUnsent(it.id,request.first,request.second,
                                runtime.workQueue.boundPayload(request.first),effect,receipt.second) else false
                        row + statusRows(it) + co.sanaa.agent.modules.GroupPromotionReadiness.describe(row,matches,
                            co.sanaa.agent.core.work.sources.GroupDestinationBinding.matches(it.id,it.displayName,destinations)) +
                            mapOf("requestStatus" to (request?.second ?: ""),
                                "requestEffectState" to (effect?.state?.name ?: ""),
                                "requestDetail" to receipt?.first.orEmpty(),
                                "requestCanRetry" to canRetry,
                                "publicationPaused" to publicationPaused,
                                "duplicateGroupId" to duplicatePairs[it.id].orEmpty(),
                                "automationEnabled" to runtime.config.whatsAppGroupsEnabled)
                    })
                }
                "updateWhatsappGroup" -> {
                    try {
                        runtime.groupSettings.update(runtime.contacts,requireNotNull(call.argument<String>("id")),
                            requireNotNull(call.argument<String>("field")),requireNotNull(call.argument<Any>("value")))
                        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("group_settings_changed", ""))
                        result.success(true)
                    } catch(e:Exception) { result.error("GROUP_SETTING",e.message,null) }
                }
                "detectYouTubeChannel" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        check(co.sanaa.agent.core.OwnerPower(applicationContext).isOn()) { "Enable Amara first" }
                        runtime.workLoop.pauseForInspection(90_000)
                        try {
                            val channel = runtime.queue.withExclusiveDeviceAction {
                                co.sanaa.agent.actions.YouTubeChannelReader(applicationContext, runtime.actions).read()
                            }
                            check(co.sanaa.agent.core.shorts.ShortsSettings(applicationContext).set("youtubeChannel", channel)) { "YouTube returned an unsupported handle" }
                            channel
                        } finally {
                            withContext(Dispatchers.Main) {
                                startActivity(Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                            }
                            runtime.workLoop.pauseForInspection(0)
                            runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("youtube_channel_detected", ""))
                        }
                    }.fold({ withContext(Dispatchers.Main) { result.success(it) } },
                        { withContext(Dispatchers.Main) { result.error("YOUTUBE_CHANNEL", it.message, null) } })
                }
                "recoverYouTubePreparation" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val settings = co.sanaa.agent.core.shorts.ShortsSettings(applicationContext)
                        check(settings.enabled && co.sanaa.agent.core.OwnerPower(applicationContext).isOn()) { "Enable Amara and YouTube first" }
                        check(settings.audioCleared && co.sanaa.agent.core.shorts.ShortsMediaPolicy.validHandle(settings.channel)) { "Confirm the destination and soundtrack permission first" }
                        val scope = runtime.queue.withExclusiveDeviceAction {
                            co.sanaa.agent.core.ShopSessionRecovery(
                                read = { co.sanaa.agent.core.TerminalShopIdentity.readFresh(applicationContext) },
                                reopen = { runtime.actions.openSokoTerminal() && runtime.actions.waitForForegroundPackage("com.soko24.soko_seller_terminal") != null },
                                settle = { kotlinx.coroutines.delay(1000) },
                            ).ensure().scope
                        }
                        val receipts = runtime.memory.allSideEffectTransactions()
                        val token = System.currentTimeMillis().toString()
                        val count = co.sanaa.agent.core.shorts.ShortsQueue(applicationContext).use { queue ->
                            queue.recoverPrepared(scope, token) { source ->
                                val sourceVerified = runtime.memory.findSideEffectTransaction(source)?.let {
                                    it.capability == CapabilityIds.POST_TIKTOK && it.state == co.sanaa.agent.core.SideEffectState.VERIFIED
                                } == true
                                val closed = runtime.workQueue.readableDatabase.rawQuery(
                                    "SELECT payload FROM work_items WHERE kind='YOUTUBE_SHORT_PUBLISH' AND status='OWNER_CLOSED'", null,
                                ).use { rows ->
                                    var found = false
                                    while (rows.moveToNext()) if (org.json.JSONObject(rows.getString(0)).optString("source_post_key") == source) found = true
                                    found
                                }
                                sourceVerified && !closed &&
                                    co.sanaa.agent.core.shorts.ShortsMediaPolicy.priorDispatch(source, receipts) == null &&
                                    co.sanaa.agent.actions.TikTokFinishedExport.retained(applicationContext, source) != null
                            }
                        }
                        settings.status("Recovered $count prepared Shorts; normal channel, interval and daily limits still apply")
                        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_shorts_recovery", token))
                        "$count held Shorts recovered. Published, uncertain and missing-media items remain unchanged."
                    }.fold({ withContext(Dispatchers.Main) { result.success(it) } },
                        { withContext(Dispatchers.Main) { result.error("SHORTS_RECOVERY", it.message, null) } })
                }
                "checkYouTubePreparation" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val settings=co.sanaa.agent.core.shorts.ShortsSettings(applicationContext)
                        check(settings.enabled && co.sanaa.agent.core.OwnerPower(applicationContext).isOn()) { "Enable Amara and YouTube first" }
                        check(co.sanaa.agent.core.shorts.ShortsMediaPolicy.validHandle(settings.channel)) { "Choose a YouTube channel first" }
                        check(co.sanaa.agent.core.shorts.YouTubePolicyStore(applicationContext).state() ==
                            co.sanaa.agent.core.shorts.YouTubePolicyStore.State.OWNER_REVIEWED) { "Review upload eligibility first" }
                        val shop = co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(applicationContext)
                            ?: error("Open Soko Terminal and select the shop first")
                        val key = "youtube-original:check:${System.currentTimeMillis()}"
                        val payload = org.json.JSONObject().put("source_post_key", key).put("catalogue_cycle", true)
                            .put("shop_scope", shop).put("youtube_channel", settings.channel)
                            .put("prepare_only", true).put("owner_always_on", true)
                        val item = co.sanaa.agent.core.work.WorkItem(key, co.sanaa.agent.core.work.Domain.YOUTUBE,
                            co.sanaa.agent.core.work.WorkKind.YOUTUBE_SHORT_PUBLISH, payload, 220.0,
                            deadline = System.currentTimeMillis() + 15 * 60_000L, urgencyHalfLifeHours = 1.0,
                            estimatedScreenSeconds = 180, requires = setOf(
                                co.sanaa.agent.core.work.Capability.SCREEN, co.sanaa.agent.core.work.Capability.NETWORK),
                            riskTier = co.sanaa.agent.core.work.RiskTier.LOW)
                        check(runtime.workQueue.offer(item)==co.sanaa.agent.core.work.WorkQueue.OfferResult.ACCEPTED) { "Preparation check could not be queued" }
                        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("youtube_preparation",""))
                        settings.preparationStatus("Preparation check queued")
                        "Preparation check queued. Refresh YouTube Shorts here to see the result."
                    }.fold({ withContext(Dispatchers.Main) { result.success(it) } },
                        { withContext(Dispatchers.Main) { result.error("SHORTS_CHECK",it.message,null) } })
                }
                "checkYouTubeReceipts" -> {
                    co.sanaa.agent.core.shorts.YouTubeProofRecoveryWorker.enqueue(applicationContext)
                    result.success("Receipt check queued. If Amara finds a matching upload, the hold will update here.")
                }
                "setPublicationReportingEnabled" -> {
                    val enabled=call.argument<Boolean>("enabled")
                    if(enabled==null)result.error("REPORTING_SETTING","enabled must be boolean",null)
                    else {co.sanaa.agent.core.PublicationReportingControl(applicationContext).setEnabled(enabled);result.success(enabled)}
                }
                "setYouTubeFailureCapture" -> {
                    val enabled=call.argument<Boolean>("enabled")
                    if(enabled==null) result.error("DIAGNOSTIC_SETTING","enabled must be boolean",null)
                    else if(!co.sanaa.agent.core.PublicationReportingControl(applicationContext).enabled())result.error("REPORTING_DISABLED","Publication reporting is paused",null)
                    else {
                        co.sanaa.agent.core.YouTubeFailureCapture(applicationContext).setEnabled(enabled)
                        result.success(enabled)
                    }
                }
                "scopedManagerUpdates" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val snapshot = co.sanaa.agent.core.AmaraSettings(applicationContext, config = config)
                            .managerUpdatesSnapshot()
                        withContext(Dispatchers.Main) { result.success(mapOf(
                            "scope" to snapshot.scopeHash, "updates" to snapshot.updates)) }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (_: Exception) {
                        withContext(Dispatchers.Main) { result.error("MANAGER_UPDATES_READ",
                            "Saved manager updates could not be read for the current business", null) }
                    }
                }
                "whatsAppReplyHealth" -> CoroutineScope(Dispatchers.IO).launch {
                    // This local read must not wait for other module history,
                    // Terminal IPC, catalogue sync or model availability.
                    val snapshot=try {
                        co.sanaa.agent.core.WhatsAppIntakeStore(applicationContext).use { it.replyHealth() }
                    } catch(cancelled:kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch(error:Exception) {
                        android.util.Log.w("WhatsAppReplyHealth","Snapshot unavailable: ${error.javaClass.simpleName}")
                        mapOf("available" to false)
                    }
                    withContext(Dispatchers.Main) { result.success(snapshot) }
                }
                "whatsAppAiSettings", "saveWhatsAppAiSettings", "testWhatsAppAi" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val ready=runtime.awaitReady()
                        val value:Any=when(call.method) {
                            "whatsAppAiSettings"->ready.groq.whatsAppAiStatus().toString()
                            "saveWhatsAppAiSettings"->{
                                co.sanaa.agent.api.WhatsAppAiRouting(config).save(call.argument<String>("mode").orEmpty(),
                                    call.argument<String>("model").orEmpty(),call.argument<List<String>>("reserved") ?: emptyList(),
                                    call.argument<String>("newKeys"),call.argument<Boolean>("clearKeys")==true)
                                ready.groq.whatsAppAiStatus().toString()
                            }
                            else->{
                                check(!ready.workQueue.hasReadyIncomingReply() && ready.workQueue.allPending().none {
                                    it.kind==co.sanaa.agent.core.work.WorkKind.WA_REPLY_INBOUND && it.payload.optBoolean("inbound") &&
                                        !it.payload.optBoolean("manager_report") && it.payload.optLong("inbound_observed_at")>System.currentTimeMillis()-300000
                                }) {"A recent customer inquiry is waiting; let it finish before running a synthetic connection check"}
                                val started=System.currentTimeMillis()
                                val response=kotlinx.coroutines.withTimeout(25_000L) {ready.groq.completeJson(
                                    "Synthetic connection check only. A customer says hello to Example Shop. Return a short greeting in the sales_reply schema, conversation_intent NEW_INQUIRY, next_step Await the question. No order, payment, availability or completed action is confirmed.",
                                    co.sanaa.agent.modules.SalesReplyUnderstanding.schema,"whatsapp-ai-probe-$started",includePrivateDeviceContext=false,deferRateLimited=true)}
                                org.json.JSONObject().put("ready",co.sanaa.agent.modules.SalesReplyUnderstanding.blocker(response)==null)
                                    .put("elapsedMs",System.currentTimeMillis()-started).put("sendAttempted",false).toString()
                            }
                        }
                        withContext(Dispatchers.Main) {result.success(value)}
                    } catch(cancelled:kotlinx.coroutines.CancellationException) {
                        withContext(kotlinx.coroutines.NonCancellable+Dispatchers.Main) {result.error("WHATSAPP_AI_UNAVAILABLE","WhatsApp AI check timed out; no message was sent",null)}
                    } catch(e:Exception) {withContext(Dispatchers.Main) {result.error("WHATSAPP_AI_UNAVAILABLE",e.message ?: "WhatsApp AI settings unavailable",null)}}
                }
                "adStudioOpenArtwork" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val scope=call.argument<String>("scope").orEmpty()
                        require(co.sanaa.agent.core.TerminalShopIdentity.readFresh(applicationContext).scope==scope) {"Business changed; reload Ad Studio"}
                        val file=co.sanaa.agent.core.AdStudioLibrary(applicationContext).file(scope,call.argument<String>("id").orEmpty())
                        val uri=androidx.core.content.FileProvider.getUriForFile(applicationContext,"$packageName.files",file)
                        withContext(Dispatchers.Main) {
                            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,if(file.extension=="mp4")"video/mp4" else "image/jpeg")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            result.success(true)
                        }
                    } catch(e:Exception) {withContext(Dispatchers.Main) {result.error("ARTWORK_VIEW_UNAVAILABLE","No compatible viewer is available, or this artwork is no longer stored",null)}}
                }
                "adStudioTemplates" -> result.success(co.sanaa.agent.core.AdStudioService.templateChannels().toString())
                "adPublishingPaused" -> result.success(co.sanaa.agent.core.CreativeQualityHold(applicationContext).active)
                "adStudio", "saveAdStudio", "adStudioCatalogue", "adStudioPreview", "adStudioPlayPreview", "adStudioSample", "adStudioThumbnail" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                        if (call.method == "adStudioSample") {
                            co.sanaa.agent.actions.SanaaFonts.initialize(applicationContext)
                            val sample = co.sanaa.agent.actions.AdStudioPreview.sample(
                                call.argument<String>("channel").orEmpty(), call.argument<String>("template").orEmpty())
                            withContext(Dispatchers.Main) { result.success(sample) }
                            return@launch
                        }
                        val studio=co.sanaa.agent.core.AdStudioService(applicationContext,runtime.awaitReady())
                        val scope=call.argument<String>("scope").orEmpty()
                        if(call.method=="adStudioPlayPreview") {
                            val file=studio.videoPreview(scope,call.argument<String>("channel").orEmpty(),
                                call.argument<String>("template").orEmpty(),call.argument<String>("listingId").orEmpty(),
                                call.argument<Map<String,Any>>("options")?.let {org.json.JSONObject(it)},
                                call.argument<Number>("revision")?.toLong(),call.argument<String>("offerFingerprint"))
                            val uri=androidx.core.content.FileProvider.getUriForFile(applicationContext,"$packageName.files",file)
                            withContext(Dispatchers.Main) {
                                startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                result.success(true)
                            }
                            return@launch
                        }
                        val value:Any=when(call.method) {
                            "adStudio"->studio.snapshot(call.argument<Boolean>("includeLibrary") ?: true).toString()
                            "saveAdStudio"->studio.save(scope,call.argument<Number>("revision")!!.toLong(),
                                org.json.JSONObject(call.argument<Map<String,Any>>("channels") ?: emptyMap<String,Any>())).toString()
                            "adStudioCatalogue"->studio.catalogue(scope).toString()
                            "adStudioPreview"->studio.preview(scope,call.argument<String>("channel").orEmpty(),
                                call.argument<String>("template").orEmpty(),call.argument<String>("listingId").orEmpty(),
                                call.argument<Map<String,Any>>("options")?.let { org.json.JSONObject(it) },
                                call.argument<Number>("revision")?.toLong())
                            else->studio.thumbnail(scope,call.argument<String>("id").orEmpty())
                        }
                        withContext(Dispatchers.Main) { result.success(value) }
                    } catch(cancelled:kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch(e:Exception) { withContext(Dispatchers.Main) {result.error("AD_STUDIO_UNAVAILABLE",e.message ?: "Ad Studio could not complete this request",null)} }
                }
                "amaraSettings", "youtubeManagement" -> CoroutineScope(Dispatchers.IO).launch {
                    try {
                    fun youtubeSettings() = mapOf(
                        "youtubeQueue" to co.sanaa.agent.core.shorts.ShortsQueue(applicationContext).use { it.summary() },
                        "youtubeManagement" to co.sanaa.agent.core.shorts.ShortsManagement.read(applicationContext, runtime.memory),
                    )
                    if (call.method == "youtubeManagement") {
                        val shorts = youtubeSettings()
                        withContext(Dispatchers.Main) { result.success(shorts) }
                        return@launch
                    }
                    val settings = co.sanaa.agent.core.AmaraSettings(applicationContext, config = config)
                    // Preferences must not wait for ledger scans or Terminal provider IPC.
                    // Defaults preserve the full snapshot for existing bridge callers.
                    val summaryOnly = call.argument<Boolean>("summaryOnly") == true
                    val detailsOnly = call.argument<Boolean>("detailsOnly") == true
                    val basic = if (detailsOnly) emptyMap() else settings.getAll(includeManagerUpdates = false) + mapOf(
                        "appVersion" to BuildConfig.VERSION_NAME,
                        "appBuild" to BuildConfig.VERSION_CODE,
                        "whatsAppSessionHeld" to co.sanaa.agent.actions.WhatsAppSessionGuard.held(applicationContext),
                        "deviceModel" to listOf(android.os.Build.MANUFACTURER, android.os.Build.MODEL)
                            .filter(String::isNotBlank).joinToString(" "),
                        "publicationReportingEnabled" to co.sanaa.agent.core.PublicationReportingControl(applicationContext).enabled(),
                        "youtubeFailureCaptureEnabled" to (co.sanaa.agent.core.PublicationReportingControl(applicationContext).enabled() && applicationContext.getSharedPreferences("publication_diagnostics",Context.MODE_PRIVATE).getBoolean("youtube_failure_capture",false)),
                    )
                    val requested = call.argument<List<String>>("detailKeys")?.toSet()
                    val details = mutableMapOf<String, Any>()
                    fun detail(key: String, read: () -> Any) {
                        if (!summaryOnly && (requested == null || key in requested)) details[key] = read()
                    }
                    detail("managerPendingUpdates") { settings.managerPendingUpdates() }
                    detail("publicationEvidence") { co.sanaa.agent.core.PublicationReportRead.read(applicationContext,countsOnly=false) }
                    detail("moduleStats") { co.sanaa.agent.core.ModuleActivityStore(applicationContext).use {
                        it.dashboard(runtime.memory.sideEffectTransactionsSince(System.currentTimeMillis()-86_400_000L)) } }
                    detail("tiktokCommentInbox") { co.sanaa.agent.modules.TikTokCommentInbox(applicationContext).use { it.summary() } }
                    detail("sokoPinStored") { runtime.vault.status(AgentRuntime.SOKO_PIN_ID).let { it.configured && !it.locked } }
                    detail("terminalShop") { co.sanaa.agent.core.SokoTerminalBridge(applicationContext).shopStatus() }
                    if (!summaryOnly && (requested == null || requested.any { it in setOf("youtubeQueue","youtubeManagement") }))
                        details.putAll(youtubeSettings())
                    withContext(Dispatchers.Main) { result.success(basic + details) }
                    } catch(e: Exception) { withContext(Dispatchers.Main) { result.error("SETTINGS_READ",e.message,null) } }
                }
                "checkAppUpdate" -> CoroutineScope(Dispatchers.IO).launch {
                    val update = co.sanaa.agent.core.AppUpdateChecker(applicationContext).check()
                    withContext(Dispatchers.Main) { result.success(update) }
                }
                "openAppUpdate" -> {
                    val url = call.argument<String>("url")
                    if (url.isNullOrBlank() || !url.startsWith("https://github.com/agumabanks/amara/releases/")) {
                        result.error("UPDATE_URL", "Release link is not valid", null)
                    } else runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }.fold({ result.success(true) }, { result.error("UPDATE_OPEN", it.message, null) })
                }
                "marketReport" -> CoroutineScope(Dispatchers.IO).launch {
                    val report = runCatching { runtime.marketAnalyzer.generateReport() }
                    withContext(Dispatchers.Main) {
                        report.fold(result::success) { result.error("MARKET_REPORT_FAILED", it.message, null) }
                    }
                }
                "marketDashboard" -> CoroutineScope(Dispatchers.IO).launch {
                    if(call.argument<Boolean>("summaryOnly")==true) {
                        val sources=runtime.marketDb.readableDatabase.rawQuery("SELECT source,COUNT(*),MAX(last_seen) FROM jiji_listings GROUP BY source",null).use { c -> buildList {
                            while(c.moveToNext()) add(mapOf("source" to c.getString(0),"listings" to c.getInt(1),"lastObservedAt" to c.getLong(2)))
                        } }
                        withContext(Dispatchers.Main) { result.success(mapOf("summaryOnly" to true,"sources" to sources,
                            "totalListings" to sources.sumOf { (it["listings"] as Number).toInt() },"updatedAt" to System.currentTimeMillis())) }
                        return@launch
                    }
                    val dashboard = runCatching {
                        val catalogue=runCatching { runtime.soko.promotableOfferings().map { it.summary() } }
                        runtime.marketAnalyzer.dashboard(catalogue.getOrDefault(emptyList())) + mapOf(
                            "growth" to if(catalogue.isSuccess && applicationContext.getSharedPreferences("market_review_scope",MODE_PRIVATE).getString("scope",null)==
                                runCatching { co.sanaa.agent.core.TerminalShopIdentity.readFresh(applicationContext).scope }.getOrNull()) runtime.growthStore.dashboard()
                                else mapOf("review" to "A fresh review for this shop is needed before showing recommendations."),
                            "catalogueBlocker" to (catalogue.exceptionOrNull()?.message ?: ""),
                            "researchScope" to "Jiji: selected search or your products and services · Jumia: featured offers",
                            "researchAvailability" to listOf(
                                mapOf("source" to "Jiji","enabled" to config.jijiScrapingEnabled,"installed" to runtime.jijiScraper.isInstalled()),
                                mapOf("source" to "Jumia","enabled" to config.jumiaIntelligenceEnabled,"installed" to runtime.jumiaScraper.isInstalled())),
                            "operational" to runtime.health.snapshot(),"updatedAt" to System.currentTimeMillis())
                    }
                    withContext(Dispatchers.Main) {
                        dashboard.fold(result::success) { result.error("MARKET_DASHBOARD_FAILED", it.message, null) }
                    }
                }
                "autonomousDashboard" -> CoroutineScope(Dispatchers.IO).launch {
                    val overviewOnly = call.argument<Boolean>("overviewOnly") == true
                    val payload = runCatching { mapOf(
                        "loop" to runtime.workLoop.diagnostics(),
                        "queue" to runtime.workQueue.dashboard(),
                        "sokoBridge" to if (overviewOnly) mapOf("state" to "not_checked") else co.sanaa.agent.core.SokoTerminalBridge(this@MainActivity).status(),
                        "terminalShop" to if (overviewOnly) emptyMap<String,Any>() else co.sanaa.agent.core.SokoTerminalBridge(this@MainActivity).shopStatus(),
                        "governor" to runtime.safetyGovernor.dashboard(),
                        "learning" to runtime.learningLoop.dashboard(),
                        "moduleStats" to if (overviewOnly) emptyMap<String,Any>() else co.sanaa.agent.core.ModuleActivityStore(applicationContext).use {
                            it.dashboard(runtime.memory.sideEffectTransactionsSince(System.currentTimeMillis()-86_400_000L))
                        },
                        "settings" to co.sanaa.agent.core.AmaraSettings(this@MainActivity).getAll(includeManagerUpdates = false),
                    ) }
                    withContext(Dispatchers.Main) { payload.fold(result::success) {
                        android.util.Log.w("AmaraOverview", org.json.JSONObject().put("operation","overview").put("error_class",it.javaClass.simpleName).toString())
                        result.error("OVERVIEW_UNAVAILABLE","Could not refresh the overview",null)
                    } }
                }
                "acknowledgeHealthAlerts" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { runtime.health.acknowledgeAlerts() }.fold(
                        onSuccess = { withContext(Dispatchers.Main) { result.success(true) } },
                        onFailure = { withContext(Dispatchers.Main) { result.error("ACK_FAILED", it.message, null) } },
                    )
                }
                "archivePendingWork" -> CoroutineScope(Dispatchers.IO).launch {
                    val key = call.argument<String>("key").orEmpty()
                    val changed = runtime.workQueue.archivePending(key)
                    withContext(Dispatchers.Main) { result.success(changed) }
                }
                "closeWorkReviews" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { runtime.workQueue.closeReviews(
                        call.argument<List<String>>("keys").orEmpty(), call.argument<String>("disposition").orEmpty())
                    }.fold(onSuccess = { withContext(Dispatchers.Main) { result.success(it) } },
                        onFailure = { withContext(Dispatchers.Main) { result.error("REVIEW_CLOSE_FAILED", it.message, null) } })
                }
                "closeWorkReview" -> CoroutineScope(Dispatchers.IO).launch {
                    val closed = runCatching { runtime.workQueue.closeReview(
                        call.argument<String>("key").orEmpty(), call.argument<String>("disposition").orEmpty(),
                    ) }
                    withContext(Dispatchers.Main) {
                        closed.fold(result::success) { result.error("REVIEW_CLOSE_FAILED", it.message, null) }
                    }
                }
                "wakeAutonomousLoop" -> {
                    runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_dashboard_refresh", ""))
                    result.success(true)
                }
                "getDailyPostingSchedule" -> CoroutineScope(Dispatchers.IO).launch {
                    val loaded=runCatching {
                        val platform=call.argument<String>("platform").orEmpty()
                        require(platform in setOf("tiktok","youtube"))
                        val handle=if(platform=="tiktok") runtime.dailyPosting.tikTokHandle() else co.sanaa.agent.core.shorts.ShortsSettings(applicationContext).channel
                        // Viewing preferences is not a publishing authorization. A short
                        // Terminal lease must not hide the controls in background use.
                        val scope=try { runtime.currentShopScope() }
                            catch(cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                            catch(_: Exception) { runtime.dailyPosting.storedSettingsAccount(platform,handle)?.shop.orEmpty() }
                        if(handle.isBlank()) mapOf("platform" to platform,"account" to "","shop" to scope,"mode" to runtime.dailyPosting.mode(platform),
                            "config" to co.sanaa.agent.core.work.DailyPostingStore.configJson(co.sanaa.agent.core.work.DailyPostingConfig.defaults(platform)).toString(),"days" to "[]")
                        else if(scope.isNotBlank()) {
                            val summary=runtime.dailyPosting.summary(co.sanaa.agent.core.work.PostingAccount(platform,handle,scope))
                            mapOf("platform" to platform,"account" to handle,"shop" to scope,"mode" to summary.getString("mode"),
                                "config" to summary.getJSONObject("config").toString(),"days" to summary.getJSONArray("days").toString())
                        } else mapOf("platform" to platform,"account" to handle,"shop" to "","mode" to runtime.dailyPosting.mode(platform),
                            "config" to co.sanaa.agent.core.work.DailyPostingStore.configJson(co.sanaa.agent.core.work.DailyPostingConfig.defaults(platform)).toString(),"days" to "[]")
                    }
                    withContext(Dispatchers.Main) { loaded.fold(result::success) { result.error("POSTING_PLAN_READ",it.message,null) } }
                }
                "saveDailyPostingSchedule" -> CoroutineScope(Dispatchers.IO).launch {
                    val saved=runCatching {
                        val platform=call.argument<String>("platform").orEmpty()
                        val mode=call.argument<String>("mode").orEmpty()
                        require(platform in setOf("tiktok","youtube") && mode in setOf("fixed","daily"))
                        val scope=runtime.currentShopScope()
                        val expected=call.argument<String>("shop").orEmpty()
                        check(scope==expected) { "Shop changed; reload settings before saving" }
                        val handle=call.argument<String>("account").orEmpty().trim()
                        if(mode=="fixed" && handle.isBlank()) {
                            runtime.dailyPosting.setMode(platform,mode)
                            return@runCatching true
                        }
                        val config=co.sanaa.agent.core.work.DailyPostingStore.parseConfig(org.json.JSONObject(call.argument<String>("config").orEmpty()))
                        val account=co.sanaa.agent.core.work.PostingAccount(platform,handle,scope)
                        if(platform=="youtube") check(handle==co.sanaa.agent.core.shorts.ShortsSettings(applicationContext).channel) { "YouTube channel changed" }
                        runtime.dailyPosting.save(account,config)
                        if(platform=="tiktok") runtime.dailyPosting.setTikTokHandle(handle)
                        runtime.dailyPosting.setMode(platform,mode)
                        runtime.evaluation.record("daily_posting_config_saved",fields=org.json.JSONObject().put("platform",platform).put("account",handle).put("shop",scope).put("mode",mode))
                        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("posting_schedule_updated",""))
                        true
                    }
                    withContext(Dispatchers.Main) { saved.fold(result::success) { result.error("POSTING_PLAN_SAVE",it.message,null) } }
                }
                "setAmaraSetting" -> {
                    val key = call.argument<String>("key").orEmpty()
                    val value = call.argument<Any>("value")
                    val settings = co.sanaa.agent.core.AmaraSettings(this@MainActivity)
                    val success = if (value != null) settings.set(key, value) else false
                    if (success && key == "amaraOn") {
                        accessibilityPromptShown = false
                        accessibilityPromptHandler.removeCallbacks(accessibilityPromptCheck)
                        accessibilityPromptHandler.postDelayed(accessibilityPromptCheck, 1500L)
                    }
                    if (success && key == "youtubeEnabled" && value == true) {
                        val permission = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_VIDEO else android.Manifest.permission.READ_EXTERNAL_STORAGE
                        if (androidx.core.content.ContextCompat.checkSelfPermission(this@MainActivity,permission) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                            androidx.core.app.ActivityCompat.requestPermissions(this@MainActivity,arrayOf(permission),804)
                    }
                    if (success && key in setOf("tikTokEnabled", "tikTokIntervalMinutes")) {
                        if (config.tikTokTestMode) AgentWorkScheduler.scheduleTikTokTest(applicationContext)
                        else WorkManager.getInstance(applicationContext).cancelUniqueWork(co.sanaa.agent.workers.TikTokGrowthWorker.TAG)
                    }
                    if (success && value == false) {
                        val disabledKinds = when (key) {
                            "whatsAppEnabled", "whatsAppInboundEnabled", "whatsAppFollowUpsEnabled" -> {
                                runtime.workQueue.cancelPausedChats(runtime.config)
                                emptySet()
                            }
                            "tikTokEnabled" -> setOf(
                                co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH,
                                co.sanaa.agent.core.work.WorkKind.TIKTOK_COMMENT_REPLY,
                                co.sanaa.agent.core.work.WorkKind.TIKTOK_ANALYTICS_CHECK,
                            )
                            else -> emptySet()
                        }
                        runtime.workQueue.cancelPending(disabledKinds)
                    }
                    if (success) runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("settings_changed", key))
                    result.success(success)
                }
                "backupMemoryNow" -> CoroutineScope(Dispatchers.IO).launch {
                    val outcome = runCatching { runtime.memoryBackup.backupNow() }
                    withContext(Dispatchers.Main) {
                        outcome.fold(
                            { result.success(mapOf("success" to it.success, "message" to it.message, "items" to it.mergedItems)) },
                            { result.success(mapOf("success" to false, "message" to (it.message ?: "Backup failed"), "items" to 0)) },
                        )
                    }
                }
                "restoreMemoryNow" -> CoroutineScope(Dispatchers.IO).launch {
                    val outcome = runCatching { runtime.memoryBackup.restoreLatest() }
                    withContext(Dispatchers.Main) {
                        outcome.fold(
                            { result.success(mapOf("success" to it.success, "message" to it.message, "items" to it.mergedItems)) },
                            { result.success(mapOf("success" to false, "message" to (it.message ?: "Restore failed"), "items" to 0)) },
                        )
                    }
                }
                "chooseSokoSharedFolder" -> {
                    if (pendingFolderResult != null) result.error("busy", "Folder selection already open", null)
                    else {
                        pendingFolderResult = result
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), 8104)
                    }
                }
                "runStorageCleanup" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        runtime.awaitReady()
                        runtime.queue.withExclusiveDeviceAction {
                            if (runtime.workQueue.activeClaimCount(System.currentTimeMillis()) > 0) {
                                mapOf<String, Any>("deferred" to true)
                            } else {
                                mediaCleanup.reclaimOldVerified().also {
                                    runtime.evaluation.record("verified_media_cleanup",
                                        fields = org.json.JSONObject(it).put("source", "doctor"))
                                }
                            }
                        }
                    }.fold(
                        onSuccess = { withContext(Dispatchers.Main) { result.success(it) } },
                        onFailure = { withContext(Dispatchers.Main) { result.error("MEDIA_CLEANUP_FAILED", null, null) } },
                    )
                }
                "previewMediaCleanup" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching { mediaCleanup.previewMediaCleanup() }.fold(
                        onSuccess = { withContext(Dispatchers.Main) { result.success(it) } },
                        onFailure = { withContext(Dispatchers.Main) { result.error("MEDIA_CLEANUP_FAILED", co.sanaa.agent.core.Redactor.safeDiagnostic(it), null) } },
                    )
                }
                "confirmMediaCleanup" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val ids = call.argument<List<*>>("candidateIds")
                        require(ids != null && ids.all { it is String }) { "candidateIds must be a list of strings" }
                        mediaCleanup.confirmMediaCleanup(ids.map { it as String })
                    }.fold(
                        onSuccess = { withContext(Dispatchers.Main) { result.success(it) } },
                        onFailure = { withContext(Dispatchers.Main) { result.error("MEDIA_CLEANUP_FAILED", co.sanaa.agent.core.Redactor.safeDiagnostic(it), null) } },
                    )
                }
                "exportSokoSharedMedia" -> CoroutineScope(Dispatchers.IO).launch {
                    val exported = runCatching { co.sanaa.agent.core.SokoSharedFolder(applicationContext).exportPreparedMedia() }
                    withContext(Dispatchers.Main) {
                        exported.fold({ result.success(it) }, { result.error("export_failed", it.message, null) })
                    }
                }
                "stopCurrentTask" -> {
                    lightweightState.putBool(AutonomyController.CANCEL_KEY, true)
                    result.success(true)
                }
                "contactPermissions" -> CoroutineScope(Dispatchers.IO).launch {
                    // Single authority: the durable ContactDirectory is the listing source.
                    val payload = contactPayload(runtime)
                    withContext(Dispatchers.Main) { result.success(payload) }
                }
                "classifyContact" -> CoroutineScope(Dispatchers.IO).launch {
                    val id = call.argument<String>("contactId").orEmpty()
                    val classification = runCatching {
                        co.sanaa.agent.core.Classification.valueOf(call.argument<String>("classification").orEmpty())
                    }.getOrNull()
                    val changed = classification != null && runtime.contacts.classifyByOwner(id, classification)
                    withContext(Dispatchers.Main) { result.success(changed) }
                }
                "setContactPermission" -> CoroutineScope(Dispatchers.IO).launch {
                    val name = call.argument<String>("name").orEmpty()
                    val number = call.argument<String>("number")?.takeIf { it.isNotBlank() }
                    val isGroup = call.argument<Boolean>("isGroup") == true
                    val permission = call.argument<String>("permission") ?: "NONE"
                    val contactId = call.argument<String>("contactId")?.takeIf { it.isNotBlank() }
                    val perm = runCatching { ContactPermission.valueOf(permission) }.getOrDefault(ContactPermission.NONE)
                    // Durable identity first: grants land on the canonical directory row.
                    // The legacy JSON lists are migration input only and are never written.
                    val resolvedId = contactId?.takeIf { runtime.contacts.byId(it) != null } ?: when (val resolution =
                        runtime.contacts.resolve(co.sanaa.agent.core.ContactQuery(
                            name = name.trim().takeIf { it.isNotBlank() && co.sanaa.agent.core.Normalizer.normalizeUganda(number) == null },
                            phone = co.sanaa.agent.core.Normalizer.normalizeUganda(number), isGroup = isGroup,
                        ))) {
                        is co.sanaa.agent.core.Resolution.Unique -> resolution.entry.id
                        is co.sanaa.agent.core.Resolution.NotFound -> runtime.contacts.upsert(
                            co.sanaa.agent.core.DirectoryEntry(
                                id = "", displayName = name, normalizedPhone = co.sanaa.agent.core.Normalizer.normalizeUganda(number),
                                aliases = emptySet(), isGroup = isGroup, source = co.sanaa.agent.core.EntrySource.OWNER_CREATED,
                                lastVerifiedAt = System.currentTimeMillis(), ambiguity = co.sanaa.agent.core.Ambiguity.UNIQUE,
                                classification = co.sanaa.agent.core.Classification.UNKNOWN,
                                commercialConsent = co.sanaa.agent.core.CommercialConsent.UNKNOWN,
                                permissions = co.sanaa.agent.core.ContactDirectoryStore.operationsForLevel(co.sanaa.agent.core.ContactPermission.NONE),
                                whatsappSurfaceEvidence = null, revocationEvidence = null,
                            ),
                        ).id
                        else -> null // Ambiguous: fail closed, no grant lands until the owner disambiguates
                    }
                    if (resolvedId != null) {
                        when (perm) {
                            ContactPermission.NONE -> runtime.contacts.revokeAll(resolvedId, "owner revoked via app UI")
                            else -> runtime.contacts.authorizeLevel(resolvedId, perm)
                        }
                    }
                    withContext(Dispatchers.Main) { result.success(resolvedId != null || perm == ContactPermission.NONE) }
                }
                "setAllContactPermissions" -> CoroutineScope(Dispatchers.IO).launch {
                    val permission = call.argument<String>("permission") ?: "NONE"
                    val perm = runCatching { ContactPermission.valueOf(permission) }.getOrDefault(ContactPermission.NONE)
                    RuntimeStatusBus.report(contactWorkStatus(RuntimePhase.ACT, "Updating contact permissions"))
                    try {
                        var changed = 0
                        var skippedAmbiguous = 0
                        runtime.contacts.listAll().forEach { entry ->
                            if (entry.ambiguity != co.sanaa.agent.core.Ambiguity.UNIQUE) {
                                skippedAmbiguous++
                            } else {
                                if (perm == ContactPermission.NONE) {
                                    runtime.contacts.revokeAll(entry.id, "owner revoked all via app UI")
                                } else runtime.contacts.authorizeLevel(entry.id, perm)
                                changed++
                            }
                        }
                        withContext(Dispatchers.Main) {
                            result.success(mapOf("changed" to changed, "skippedAmbiguous" to skippedAmbiguous))
                        }
                        RuntimeStatusBus.clear(CONTACT_WORKER_ID)
                    } catch (failure: Exception) {
                        RuntimeStatusBus.report(
                            contactWorkStatus(RuntimePhase.FAILED, "Contact permission update failed", "Retry from Contact directory"),
                        )
                        withContext(Dispatchers.Main) {
                            result.error("CONTACT_PERMISSION_UPDATE_FAILED", failure.message ?: "Contact permission update failed", null)
                        }
                    }
                }
                "runtimeStatus" -> result.success(
                    RuntimeStatusBus.snapshot().map {
                        mapOf(
                            "workerId" to it.workerId, "targetApp" to (it.targetApp ?: ""),
                            "taskLabel" to it.taskLabel, "phase" to it.phase.name,
                            "stepIndex" to it.stepIndex, "stepCount" to it.stepCount,
                            "retryCount" to it.retryCount, "blocker" to (it.blocker ?: ""),
                        )
                    },
                )
                "discoverWhatsAppContacts" -> CoroutineScope(Dispatchers.IO).launch {
                    RuntimeStatusBus.report(contactWorkStatus(RuntimePhase.OBSERVE, "Discovering WhatsApp contacts"))
                    try {
                        importWhatsAppContacts(runtime)
                        val payload = contactPayload(runtime)
                        withContext(Dispatchers.Main) { result.success(payload) }
                        RuntimeStatusBus.clear(CONTACT_WORKER_ID)
                    } catch (failure: Exception) {
                        RuntimeStatusBus.report(
                            contactWorkStatus(RuntimePhase.FAILED, "WhatsApp discovery failed", "Open WhatsApp and retry discovery"),
                        )
                        withContext(Dispatchers.Main) {
                            result.error("WHATSAPP_DISCOVERY_FAILED", failure.message ?: "WhatsApp discovery failed", null)
                        }
                    }
                }
                "discoverAllContacts" -> CoroutineScope(Dispatchers.IO).launch {
                    if (!permissions.isContactsGranted()) {
                        withContext(Dispatchers.Main) {
                            result.error("CONTACTS_PERMISSION_REQUIRED", "Allow Contacts access, then retry discovery", null)
                        }
                    } else {
                        RuntimeStatusBus.report(contactWorkStatus(RuntimePhase.OBSERVE, "Discovering phone and WhatsApp contacts"))
                        try {
                            importAndroidContacts(runtime)
                            importWhatsAppContacts(runtime)
                            val payload = contactPayload(runtime)
                            withContext(Dispatchers.Main) { result.success(payload) }
                            RuntimeStatusBus.clear(CONTACT_WORKER_ID)
                        } catch (failure: Exception) {
                            RuntimeStatusBus.report(
                                contactWorkStatus(RuntimePhase.FAILED, "Contact discovery failed", "Check phone access and retry"),
                            )
                            withContext(Dispatchers.Main) {
                                result.error("CONTACT_DISCOVERY_FAILED", failure.message ?: "Contact discovery failed", null)
                            }
                        }
                    }
                }
                "pickAttachment" -> {
                    if (pendingAttachmentResult != null) result.error("PICKER_BUSY", "The attachment picker is already open", null)
                    else {
                        val multiple = call.argument<Boolean>("multiple") == true
                        pendingAttachmentResult = result
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                            if (call.argument<Boolean>("mediaOnly") == true) putExtra(Intent.EXTRA_MIME_TYPES,
                                arrayOf("image/jpeg", "image/png", "image/webp", "video/mp4"))
                            if (multiple) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }, if (multiple) PICK_CAMPAIGN_MEDIA else PICK_ATTACHMENT)
                    }
                }
                "sendWhatsAppAttachment" -> {
                    val uri = call.argument<String>("uri")?.let(Uri::parse)
                    val mimeType = call.argument<String>("mimeType").orEmpty().ifBlank { "application/octet-stream" }
                    val target = call.argument<String>("target").orEmpty().trim()
                    val caption = call.argument<String>("caption").orEmpty().trim()
                    if (uri?.scheme != "content" || target.isBlank()) result.error("INVALID_ATTACHMENT", "Choose a file and enter an exact WhatsApp contact or group", null)
                    else CoroutineScope(Dispatchers.IO).launch {
                        // Owner picked the exact file and target: explicit owner-initiated send,
                        // executed through the universal transaction like every other effect.
                        val outcome = runtime.queue.withExclusiveDeviceAction {
                            runtime.sideEffects.execute(
                                capabilityId = CapabilityIds.SEND_WHATSAPP_ATTACHMENT,
                                idempotencyKey = "attachment:${ContentHashing.hash("$target|$uri|$caption")}",
                                target = target,
                                content = if (caption.isBlank()) "attachment:${uri.lastPathSegment.orEmpty()}" else caption,
                                initiator = Initiator.OWNER_CHAT,
                                inputs = mapOf("target" to target, "content" to caption),
                                act = { runtime.actions.transacted { sendWhatsAppAttachment(target, uri, mimeType, caption) } },
                                verify = { runtime.targetVerifiers.verifyAttachment(target, caption) },
                            )
                        }
                        if (outcome is SideEffectOutcome.Verified) {
                            runtime.memory.recordAction("send_attachment", target, "WhatsApp", "Send attachment", "Sent an attachment${if (caption.isBlank()) "" else " with caption"} to $target.", "Verified in the target chat.", null, true)
                        } else if (outcome is SideEffectOutcome.Failed) {
                            runtime.memory.recordAction("send_attachment", target, "WhatsApp", "Send attachment", outcome.reason, "Not verified; no retry.", null, false)
                        }
                        withContext(Dispatchers.Main) { result.success(outcome.verified) }
                    }
                }
                "postWhatsAppMediaStatus" -> {
                    val uri = call.argument<String>("uri")?.let(Uri::parse)
                    val mimeType = call.argument<String>("mimeType").orEmpty().ifBlank { "image/*" }
                    val caption = call.argument<String>("caption").orEmpty().trim()
                    if (uri?.scheme != "content") result.error("INVALID_ATTACHMENT", "Choose a photo or video first", null)
                    else CoroutineScope(Dispatchers.IO).launch {
                        val outcome = runtime.queue.withExclusiveDeviceAction {
                            runtime.sideEffects.execute(
                                capabilityId = CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,
                                idempotencyKey = "media-status:${ContentHashing.hash("$uri|$mimeType|$caption")}",
                                target = "status",
                                content = if (caption.isBlank()) "media:${uri.lastPathSegment.orEmpty()}" else caption,
                                initiator = Initiator.OWNER_CHAT,
                                inputs = mapOf("mediaUri" to uri.toString(), "mimeType" to mimeType, "caption" to caption),
                                act = { runtime.actions.transacted { postWhatsAppMediaStatus(uri, mimeType, caption) } },
                                verify = { runtime.targetVerifiers.verifyWhatsAppMediaStatus(caption) },
                            )
                        }
                        if (outcome is SideEffectOutcome.Verified) {
                            runtime.memory.recordAction("post_media_status", null, "WhatsApp", "Post media Status", "Posted a WhatsApp media Status${if (caption.isBlank()) "." else " with caption."}", "Verified on the Status surface.", null, true)
                        }
                        withContext(Dispatchers.Main) { result.success(outcome.verified) }
                    }
                }
                "runDepartmentWorkflow" -> {
                    val workflowId = call.argument<String>("workflowId").orEmpty().trim()
                    val workflow = co.sanaa.agent.workflows.WorkflowRegistry.byId(workflowId)
                    if (workflow == null) {
                        result.error("UNKNOWN_WORKFLOW", "No registered department workflow '$workflowId'", null)
                    } else CoroutineScope(Dispatchers.IO).launch {
                        // Owner-initiated execution of a Phase E department workflow through
                        // the production executor (checkpoints, approvals, budget, artifacts).
                        val now = System.currentTimeMillis()
                        val budget = call.argument<Number>("budgetUgx")?.toLong()
                        val target = call.argument<String>("target").orEmpty()
                        val contract = co.sanaa.agent.core.work.WorkContract(
                            id = "wf-${workflow.id}-$now",
                            objective = workflow.name,
                            owner = "owner",
                            deliverables = workflow.requiredReportSections,
                            successCriteria = listOf("All required sections rendered", "Every consequential action verified"),
                            deadlineMs = now + 24 * 60 * 60 * 1_000L,
                            dependencies = emptyList(),
                            allowedSystems = setOf("device") + workflow.consequentialActions,
                            dataClassification = when (workflow.dataClassification) {
                                co.sanaa.agent.core.work.DataClassification.CUSTOMER_DATA -> co.sanaa.agent.core.work.DataClassification.CUSTOMER_DATA
                                else -> co.sanaa.agent.core.work.DataClassification.BUSINESS_INTERNAL
                            },
                            budgetUgx = budget ?: 25_000L,
                            approvalPolicy = co.sanaa.agent.core.work.ApprovalPolicy(requireFreshApprovalFor = workflow.consequentialActions),
                            verificationRules = listOf("Consequential actions verify through target-bound evidence"),
                            escalationConditions = workflow.escalationConditions,
                            followUpObligations = emptyList(),
                            createdAtMs = now,
                        )
                        val outcome = runtime.workflowExecutor.run(
                            workflow, contract,
                            inputs = if (target.isBlank()) emptyMap() else mapOf("target" to target),
                        )
                        val payload = when (outcome) {
                            is co.sanaa.agent.workflows.DepartmentWorkflowExecutor.Outcome.Completed -> mapOf(
                                "state" to "completed", "runId" to outcome.runId,
                                "sections" to outcome.sections.size, "verifiedActions" to outcome.verifiedActions,
                                "artifactRevisionId" to (outcome.artifactRevisionId ?: -1L),
                            )
                            is co.sanaa.agent.workflows.DepartmentWorkflowExecutor.Outcome.ParkedForOwnerDecision -> mapOf(
                                "state" to "awaiting_decision", "runId" to outcome.runId, "question" to outcome.question,
                            )
                            is co.sanaa.agent.workflows.DepartmentWorkflowExecutor.Outcome.RefusedByEnforcement -> mapOf(
                                "state" to "refused", "runId" to outcome.runId, "reason" to outcome.reason,
                            )
                        }
                        runtime.memory.recordAction("run_workflow", target.ifBlank { null }, "Amara",
                            "Run ${workflow.name}", "Workflow ${outcome.javaClass.simpleName}.", payload["state"].toString(), null,
                            payload["state"] == "completed")
                        withContext(Dispatchers.Main) { result.success(payload) }
                    }
                }
                "commercialStatus" -> CoroutineScope(Dispatchers.IO).launch {
                    // Reads the SAME canonical ledger as revenueDashboard and the brief.
                    val now = System.currentTimeMillis()
                    val daily = runtime.commercialPlanner.dailyStatus(now)
                    val weekly = runtime.commercialPlanner.weeklyStatus(now)
                    withContext(Dispatchers.Main) {
                        result.success(mapOf(
                            "dailyMet" to daily.met,
                            "verifiedInquiriesToday" to daily.verifiedInquiries,
                            "funnelAdvancesToday" to daily.funnelAdvances,
                            "weeklySalesContributed" to weekly.salesContributed,
                            "weeklyTargetMet" to weekly.met,
                            "basis" to daily.basis,
                        ))
                    }
                }
                "revenueDashboard" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val scope = co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(applicationContext).orEmpty()
                        runtime.revenueDashboard.build() + mapOf("ownerReviewCases" to
                            runtime.managerConsultations.waitingReferences(scope).take(50).mapNotNull { ref ->
                                runtime.managerConsultations.get(ref)?.let { row -> mapOf(
                                    "reference" to ref, "question" to row.optString("question"),
                                    "conversation" to row.optString("target"), "createdAt" to row.optLong("createdAt"),
                                    "nextStep" to "Review the original WhatsApp conversation; verify the person and next action before replying",
                                ) }
                            })
                    }.fold(
                        onSuccess = { dashboard -> withContext(Dispatchers.Main) { result.success(dashboard) } },
                        onFailure = { withContext(Dispatchers.Main) { result.error("DASHBOARD_FAILED", it.message, null) } },
                    )
                }
                "commercialBrief" -> CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val spec = runtime.commercialPlanner.endOfDayBrief(
                            nowMs = System.currentTimeMillis(),
                            observedFacts = call.argument<List<String>>("observed").orEmpty(),
                            diagnosis = call.argument<List<String>>("diagnosed").orEmpty(),
                            executedOutcomes = call.argument<List<String>>("actions").orEmpty(),
                            costsAndAttribution = call.argument<List<String>>("costs").orEmpty(),
                            lessons = call.argument<List<String>>("lessons").orEmpty(),
                            uncertainties = call.argument<List<String>>("uncertainties").orEmpty(),
                            tomorrowAdjustments = call.argument<List<String>>("tomorrow").orEmpty(),
                        )
                        runtime.artifactStore.commit(
                            artifactId = "commercial-brief-${co.sanaa.agent.core.commerce.DailyCommercialPlanner.startOfUtcDay(System.currentTimeMillis())}",
                            spec = spec, nowMs = System.currentTimeMillis(),
                        )
                    }.fold(
                        onSuccess = { revision -> withContext(Dispatchers.Main) {
                            result.success(mapOf("revisionId" to revision.id, "sha256" to revision.renderedBytesHash))
                        } },
                        onFailure = { withContext(Dispatchers.Main) {
                            result.error("BRIEF_REJECTED", it.message ?: "brief failed the rubric", null)
                        } },
                    )
                }
                // ---- Owner commerce channels: policy, consent, sales, opt-outs, experiments ----
                "commercialPolicyGet" -> CoroutineScope(Dispatchers.IO).launch {
                    val policy = runtime.commercialPolicy()
                    withContext(Dispatchers.Main) {
                        if (policy == null) result.success(null)
                        else result.success(policy.toJson())
                    }
                }
                "commercialPolicySave" -> CoroutineScope(Dispatchers.IO).launch {
                    val json = call.argument<String>("policyJson").orEmpty()
                    val policy = co.sanaa.agent.core.commerce.CommercialPolicy.fromJson(json)
                    if (policy == null) {
                        withContext(Dispatchers.Main) { result.error("INVALID_POLICY", "Policy failed validation; nothing was saved", null) }
                    } else {
                        val saved = runtime.revenueStore.savePolicy(policy, System.currentTimeMillis())
                        withContext(Dispatchers.Main) { result.success(saved) }
                    }
                }
                "grantContactConsent" -> CoroutineScope(Dispatchers.IO).launch {
                    val contactKey = call.argument<String>("contactKey").orEmpty()
                    val scope = call.argument<String>("scope").orEmpty().ifBlank { "outreach" }
                    val evidence = call.argument<String>("evidenceRef").orEmpty()
                    val expiresAt = call.argument<Number>("expiresAtMs")?.toLong()
                    val products = call.argument<List<String>>("products").orEmpty().toSet()
                    val channels = call.argument<List<String>>("channels").orEmpty().toSet()
                    if (contactKey.isBlank() || evidence.isBlank()) {
                        withContext(Dispatchers.Main) { result.error("INVALID_CONSENT", "Consent needs contact identity and durable evidence", null) }
                    } else {
                        val granted = runtime.revenueStore.grantContactConsent(
                            contactKey, "owner_ui", scope, System.currentTimeMillis(),
                            expiresAt, evidence, products, channels,
                        )
                        withContext(Dispatchers.Main) { result.success(granted) }
                    }
                }
                "revokeContactConsent" -> CoroutineScope(Dispatchers.IO).launch {
                    val contactKey = call.argument<String>("contactKey").orEmpty()
                    val reason = call.argument<String>("reason").orEmpty().ifBlank { "owner revocation" }
                    withContext(Dispatchers.Main) {
                        result.success(runtime.revenueStore.revokeContactConsent(contactKey, reason, System.currentTimeMillis()))
                    }
                }
                "consentLedger" -> CoroutineScope(Dispatchers.IO).launch {
                    withContext(Dispatchers.Main) {
                        result.success(runtime.revenueStore.consents().map { c -> mapOf(
                            "id" to c.id, "contact" to c.contactKey, "source" to c.source, "scope" to c.scope,
                            "grantedAt" to c.grantedAtMs, "expiresAt" to c.expiresAtMs, "revokedAt" to c.revokedAtMs,
                            "revokeReason" to c.revokeReason, "evidenceRef" to c.evidenceRef,
                            "products" to c.permittedProducts.sorted(), "channels" to c.permittedChannels.sorted(),
                        ) })
                    }
                }
                "confirmSaleByOwner" -> CoroutineScope(Dispatchers.IO).launch {
                    val r = runtime.revenueIngestion.confirmSaleByOwner(
                        saleRef = call.argument<String>("saleRef").orEmpty(),
                        contactKey = call.argument<String>("contactKey").orEmpty(),
                        productRef = call.argument<String>("productRef").orEmpty(),
                        amountUgx = call.argument<Number>("amountUgx")?.toLong() ?: 0L,
                        atMs = call.argument<Number>("atMs")?.toLong() ?: System.currentTimeMillis(),
                    )
                    withContext(Dispatchers.Main) {
                        when (r) {
                            is co.sanaa.agent.core.commerce.RevenueIngestion.IngestionResult.Recorded -> result.success(r.uniqueKey)
                            is co.sanaa.agent.core.commerce.RevenueIngestion.IngestionResult.Refused -> result.error("SALE_REFUSED", r.reason, null)
                        }
                    }
                }
                "recordCommercialOptOut" -> CoroutineScope(Dispatchers.IO).launch {
                    val contactKey = call.argument<String>("contactKey").orEmpty()
                    val reason = call.argument<String>("reason").orEmpty().ifBlank { "customer opt-out" }
                    withContext(Dispatchers.Main) {
                        result.success(runtime.revenueIngestion.recordOptOut(contactKey, reason, System.currentTimeMillis()))
                    }
                }
                "approveExperiment" -> CoroutineScope(Dispatchers.IO).launch {
                    // Launching an experiment is ALWAYS an explicit owner decision; a
                    // target-miss proposal can never launch itself.
                    val specId = call.argument<String>("experimentId").orEmpty()
                    val proposalJson = call.argument<String>("proposalJson").orEmpty()
                    withContext(Dispatchers.Main) {
                        runCatching {
                            val obj = org.json.JSONObject(proposalJson)
                            val spec = co.sanaa.agent.core.commerce.ExperimentEngine.LaunchSpec(
                                id = specId,
                                hypothesis = obj.getString("hypothesis"),
                                baseline = obj.optString("baseline", "prior concluded experiment"),
                                changeDimension = co.sanaa.agent.core.commerce.ExperimentSpec.ChangeDimension.valueOf(obj.optString("changeDimension", "PRODUCT_SELECTION")),
                                changeDescription = obj.getString("changeDescription"),
                                targetProductRef = obj.getString("targetProductRef"),
                                approvedAudience = obj.getString("approvedAudience"),
                                approvedChannel = obj.getString("approvedChannel"),
                                startAtMs = obj.optLong("startAtMs", System.currentTimeMillis()),
                                endAtMs = obj.getLong("endAtMs"),
                                minimumSampleCount = obj.optInt("minimumSampleCount", 1),
                                budgetUgx = obj.optLong("budgetUgx", 0),
                                communicationCapPerDay = obj.optInt("communicationCapPerDay", 1),
                                successMetric = obj.getString("successMetric"),
                                guardrailMetric = obj.optString("guardrailMetric", "opt-out rate stays under 1%"),
                                stopLossCondition = obj.optString("stopLossCondition", "guardrail >= 0.05"),
                                attributionWindowMs = obj.getLong("attributionWindowMs"),
                            )
                            when (val outcome = runtime.revenueOps.experiments.launch(spec, System.currentTimeMillis(), obj.optString("multivariateDesign").ifBlank { null })) {
                                is co.sanaa.agent.core.commerce.ExperimentEngine.LaunchResult.Running ->
                                    mapOf("state" to "running", "id" to outcome.id)
                                is co.sanaa.agent.core.commerce.ExperimentEngine.LaunchResult.Refused ->
                                    mapOf("state" to "refused", "reason" to outcome.reason)
                            }
                        }.fold(
                            onSuccess = { result.success(it) },
                            onFailure = { result.error("EXPERIMENT_REFUSED", it.message ?: "invalid experiment spec", null) },
                        )
                    }
                }
                "connectorGrantStatus" -> result.success(
                    runtime.connectorGrants.ids().map { runtime.connectorGrants.status(it) },
                )
                "setConnectorEnabled" -> {
                    val id = call.argument<String>("id").orEmpty()
                    val enabled = call.argument<Boolean>("enabled") == true
                    val changed = runCatching {
                        if (enabled) runtime.connectorGrants.reconsent(id) else { runtime.connectorGrants.revoke(id); true }
                    }.getOrDefault(false)
                    result.success(changed)
                }
                "exportLatestArtifact" -> {                    val artifactId = call.argument<String>("artifactId").orEmpty().trim()
                    if (artifactId.isBlank()) result.error("INVALID_ARTIFACT", "Name the artifact to export", null)
                    else runCatching {
                        co.sanaa.agent.core.artifacts.ArtifactDelivery.deliverLatest(applicationContext, runtime.artifactStore, artifactId)
                    }.fold(
                        onSuccess = { delivered ->
                            if (delivered == null) result.error("NO_ARTIFACT", "No revision stored for '$artifactId'", null)
                            else result.success(mapOf("uri" to delivered.first.toString(), "revisionId" to delivered.second.id))
                        },
                        onFailure = { result.error("EXPORT_FAILED", it.message ?: "artifact export failed", null) },
                    )
                }
                "submitTask" -> {
                    val command = call.argument<String>("command").orEmpty().trim()
                    val contactName = call.argument<String>("contactName").orEmpty().trim()
                    val contactPhone = call.argument<String>("contactPhone").orEmpty().trim()
                    val runAt = call.argument<Number>("runAt")?.toLong() ?: System.currentTimeMillis()
                    if (command.isBlank()) {
                        result.error("INVALID_TASK", "Tell Amara what outcome you want", null)
                    } else if (runAt > System.currentTimeMillis() + 30_000) {
                        val data = Data.Builder()
                            .putString(OwnerCommandWorker.COMMAND, command)
                            .putString(OwnerCommandWorker.CONTACT_NAME, contactName)
                            .putString(OwnerCommandWorker.CONTACT_PHONE, contactPhone)
                            .build()
                        val work = OneTimeWorkRequestBuilder<OwnerCommandWorker>()
                            .setInputData(data)
                            .setInitialDelay(runAt - System.currentTimeMillis(), TimeUnit.MILLISECONDS)
                            .build()
                        WorkManager.getInstance(applicationContext).enqueue(work)
                        result.success(mapOf("success" to true, "status" to "scheduled", "message" to "Task scheduled for the selected time."))
                    } else CoroutineScope(Dispatchers.IO).launch {
                        runCatching { CommandExecutor(applicationContext).execute(command, contactName, contactPhone).asMap() }
                            .onSuccess { withContext(Dispatchers.Main) { result.success(it) } }
                            .onFailure { withContext(Dispatchers.Main) { result.error("TASK_FAILED", it.message, null) } }
                    }
                }
                else -> result.notImplemented()
            }
        }
    }

    /** Imports address-book identities with NONE authority; discovery never grants messaging rights. */
    private fun importAndroidContacts(runtime: AgentRuntime): Int {
        if (!permissions.isContactsGranted()) return 0
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val seen = linkedSetOf<String>()
        var imported = 0
        contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameColumn = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numberColumn = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val contactId = if (idColumn >= 0) cursor.getString(idColumn).orEmpty() else ""
                val name = if (nameColumn >= 0) cursor.getString(nameColumn).orEmpty().trim() else ""
                val rawNumber = if (numberColumn >= 0) cursor.getString(numberColumn).orEmpty() else ""
                if (name.isBlank()) continue
                val normalized = co.sanaa.agent.core.Normalizer.normalizeUganda(rawNumber)
                val dedupeKey = normalized ?: "${contactId.lowercase()}|${name.lowercase()}"
                if (!seen.add(dedupeKey)) continue
                runtime.contacts.upsert(
                    co.sanaa.agent.core.DirectoryEntry(
                        id = contactId.takeIf(String::isNotBlank)?.let { "android-contact-$it" }.orEmpty(),
                        displayName = name,
                        normalizedPhone = normalized,
                        aliases = emptySet(),
                        isGroup = false,
                        source = co.sanaa.agent.core.EntrySource.ANDROID_CONTACTS,
                        lastVerifiedAt = System.currentTimeMillis(),
                        ambiguity = co.sanaa.agent.core.Ambiguity.UNIQUE,
                        classification = co.sanaa.agent.core.Classification.UNKNOWN,
                        commercialConsent = co.sanaa.agent.core.CommercialConsent.UNKNOWN,
                        permissions = co.sanaa.agent.core.ContactDirectoryStore.operationsForLevel(ContactPermission.NONE),
                        whatsappSurfaceEvidence = null,
                        revocationEvidence = null,
                    ),
                )
                imported++
            }
        }
        return imported
    }

    /** Reads WhatsApp chat surfaces, classifies known groups, then merges into the same durable directory. */
    private suspend fun importWhatsAppContacts(runtime: AgentRuntime): Int {
        val groups = runtime.actions.discoverWhatsAppGroups().map(String::trim).filter(String::isNotBlank).toSet()
        repairObservedGroupNames(runtime, groups.toList())
        val chats = runtime.actions.discoverWhatsAppChats().map(String::trim).filter(String::isNotBlank).toSet()
        var imported = 0
        (chats - groups).forEach { name ->
            if (upsertWhatsAppIdentity(runtime, name, false)) imported++
        }
        groups.forEach { name ->
            if (upsertWhatsAppIdentity(runtime, name, true)) imported++
        }
        return imported
    }

    /** Inspect enabled group destinations and send held schedules through normal receipt recovery. */
    private suspend fun repairWhatsAppGroups(runtime: AgentRuntime): String {
        if (!runtime.config.ownerAllowsWork()) return "Turn Amara on to check WhatsApp groups."
        if (!runtime.config.whatsAppGroupsEnabled) {
            return "Turn on WhatsApp groups to check their promotion schedules."
        }
        if (!runtime.actions.isAvailable()) return "Restore phone access to check WhatsApp groups."
        val observed = runtime.actions.discoverWhatsAppGroups(15)
        if (!runtime.config.ownerAllowsWork()) return "Amara was paused during the group check."
        val repaired = repairObservedGroupNames(runtime, observed)
        val groups = runtime.contacts.listAll().filter { it.isGroup && runtime.groupSettings.allows(it, "promote") }
        var needsIdentity = 0
        var checked = 0
        var writable = 0
        var readOnly = 0
        var recoveryRequested = 0
        for (saved in groups) {
            if (!runtime.config.ownerAllowsWork() || !runtime.config.whatsAppGroupsEnabled || !runtime.actions.isAvailable()) break
            val entry = runtime.contacts.byId(saved.id) ?: continue
            if (!runtime.groupSettings.allows(entry, "promote")) continue
            if (!co.sanaa.agent.core.OwnerGroupPromotions.eligible(entry, runtime.contacts)) {
                needsIdentity++
                continue
            }
            if (runtime.groupSettings.row(entry)["paused"] == true) {
                // The scheduled recovery checks the original dispatch evidence, exact group, and
                // live catalogue before it can release the hold or advance the next opportunity.
                runtime.groupSettings.requestRecovery(entry)
                recoveryRequested++
                continue
            }
            val opened = runtime.actions.openWhatsAppGroup(entry.id, entry.displayName)
            val read = if (opened) runtime.actions.verifyGroupReadable(entry.id, entry.displayName) else null
            val canPost = read is co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Readable
            val detail = when (read) {
                is co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Readable ->
                    "Exact WhatsApp group and message box checked by Doctor."
                is co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.ReadOnly -> {
                    readOnly++
                    "WhatsApp group has no message box. Check your posting permissions."
                }
                is co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Unreadable -> read.detail
                null -> "Group selection needs attention: ${runtime.actions.lastWhatsAppNavigationFailure.take(180)}"
            }
            runtime.groupSettings.recordCheck(entry, canPost, detail)
            checked++
            if (canPost) writable++
        }
        co.sanaa.agent.core.GroupPromotionHealth.observe(runtime)
        runtime.evaluation.record("doctor_group_repair", fields = org.json.JSONObject()
            .put("names_repaired", repaired).put("promotions_enabled", groups.size)
            .put("groups_checked", checked).put("conversations_found", writable + readOnly)
            .put("writable", writable).put("read_only", readOnly)
            .put("needs_identity_review", needsIdentity).put("recovery_requested", recoveryRequested))
        return "Found $writable of $checked checked groups with a message box. " +
            "$recoveryRequested schedule(s) requested a recovery check. " +
            "$needsIdentity group(s) need identity review. Recovered $repaired complete group name(s)."
    }

    private fun repairObservedGroupNames(runtime: AgentRuntime, observed: List<String>): Int {
        val candidates = co.sanaa.agent.actions.WhatsAppGroupNameRepair.repairCandidates(observed,
            runtime.actions.lastWhatsAppGroupDiscoveryDuplicates, runtime.actions.lastWhatsAppGroupDiscoveryComplete)
        if (candidates.isEmpty()) return 0
        val saved = runtime.contacts.listAll().filter { it.isGroup }
        var repaired = 0
        for (entry in saved) {
            val full = co.sanaa.agent.actions.WhatsAppGroupNameRepair.resolve(entry.displayName,
                saved.map { it.displayName }, candidates) ?: continue
            runtime.contacts.upsert(entry.copy(displayName = full, aliases = entry.aliases + entry.displayName,
                lastVerifiedAt = System.currentTimeMillis(), whatsappSurfaceEvidence = "Complete group name observed on WhatsApp group profile icon"))
            repaired++
        }
        return repaired
    }

    private fun upsertWhatsAppIdentity(runtime: AgentRuntime, name: String, isGroup: Boolean): Boolean {
        val resolution = runtime.contacts.resolve(
            co.sanaa.agent.core.ContactQuery(name = name, isGroup = isGroup),
        )
        if (resolution is co.sanaa.agent.core.Resolution.Ambiguous) return false
        val existing = (resolution as? co.sanaa.agent.core.Resolution.Unique)?.entry
        // An imported list label may be a saved former title. Retain the current confirmed name.
        if (isGroup && existing != null && existing.displayName != name) return false
        runtime.contacts.upsert(
            co.sanaa.agent.core.DirectoryEntry(
                id = existing?.id.orEmpty(),
                displayName = name,
                normalizedPhone = existing?.normalizedPhone,
                aliases = existing?.aliases.orEmpty(),
                isGroup = isGroup,
                source = co.sanaa.agent.core.EntrySource.WHATSAPP,
                lastVerifiedAt = System.currentTimeMillis(),
                ambiguity = co.sanaa.agent.core.Ambiguity.UNIQUE,
                classification = existing?.classification ?: co.sanaa.agent.core.Classification.UNKNOWN,
                commercialConsent = existing?.commercialConsent ?: co.sanaa.agent.core.CommercialConsent.UNKNOWN,
                permissions = existing?.permissions
                    ?: co.sanaa.agent.core.ContactDirectoryStore.operationsForLevel(ContactPermission.NONE),
                whatsappSurfaceEvidence = "observed on WhatsApp chat list",
                revocationEvidence = existing?.revocationEvidence,
            ),
        )
        return true
    }

    private fun contactPayload(runtime: AgentRuntime): List<Map<String, Any>> =
        runtime.contacts.listAll().map { entry ->
            mapOf(
                "name" to entry.displayName,
                "number" to (entry.normalizedPhone ?: ""),
                "isGroup" to entry.isGroup,
                "permission" to entry.legacyLevel().name,
                "id" to entry.id,
                "source" to entry.source.name,
                "classification" to entry.classification.name,
                "ambiguous" to (entry.ambiguity != co.sanaa.agent.core.Ambiguity.UNIQUE),
                "revoked" to (entry.revocationEvidence != null),
            )
        }

    private fun contactWorkStatus(phase: RuntimePhase, label: String, blocker: String? = null) = WorkStatus(
        workerId = CONTACT_WORKER_ID,
        targetApp = "Contacts / WhatsApp",
        taskLabel = label,
        phase = phase,
        stepIndex = 1,
        stepCount = 1,
        retryCount = 0,
        blocker = blocker,
    )

    private fun ensureAgentRunning() {
        co.sanaa.agent.core.AgentServiceRecovery.ensure(applicationContext)
    }

    private fun handleTestCommand(intent: Intent?) {
        if (!BuildConfig.DEBUG) return
        var command = intent?.getStringExtra("test_command") ?: ""
        if (command.isBlank()) {
            val b64 = intent?.getStringExtra("test_command_b64") ?: ""
            if (b64.isNotBlank()) {
                command = runCatching { String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT)) }.getOrDefault("")
            }
        }
        if (command.isBlank()) return
        intent?.removeExtra("test_command")
        intent?.removeExtra("test_command_b64")
        android.util.Log.i("SanaaTest", "Received debug test command")
        CoroutineScope(Dispatchers.IO).launch {
            val result = runCatching { CommandExecutor(applicationContext).execute(command, "", "").asMap() }
            android.util.Log.i("SanaaTest", "Command result: ${result.isSuccess}")
            result.onFailure { android.util.Log.e("SanaaTest", "Command failed: ${it.message}") }
        }
    }

    private fun handleTikTokTest(intent: Intent?) {
        if (intent?.getBooleanExtra("tiktok_test", false) != true) return
        intent.removeExtra("tiktok_test")
        android.util.Log.i("SanaaTest", "Starting TikTok test mode")
        CoroutineScope(Dispatchers.IO).launch {
            // Enable TikTok test mode in config
            config.tikTokTestMode = true
            // Schedule TikTok posting every 10 minutes
            co.sanaa.agent.workers.AgentWorkScheduler.scheduleTikTokTest(applicationContext)
            android.util.Log.i("SanaaTest", "TikTok test mode enabled - posting every 10 minutes")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleTestCommand(intent)
        handleTikTokTest(intent)
    }

    override fun onResume() {
        super.onResume()
        // Foreground notification/watchdog must not wait for long database
        // recovery in the background Flutter/runtime initialization path.
        ensureAgentRunning()
        handleTestCommand(intent)
        handleTikTokTest(intent)
        if (::permissions.isInitialized) {
            MethodChannel(flutterEngine!!.dartExecutor.binaryMessenger, CHANNEL)
                .invokeMethod("permissionsChanged", permissions.statusMap())
        }
        accessibilityPromptHandler.removeCallbacks(accessibilityPromptCheck)
        accessibilityPromptHandler.postDelayed(accessibilityPromptCheck, 2500L)
    }

    override fun onPause() {
        accessibilityPromptHandler.removeCallbacks(accessibilityPromptCheck)
        accessibilityPrompt?.dismiss()
        accessibilityPrompt = null
        super.onPause()
    }

    private fun refreshEmptyUploadPlan(draft: PromoteCampaign): PromoteCampaign {
        val offer = draft.uploadedOffer ?: return draft
        if (draft.status != PromoteStatus.DRAFT) return draft
        val targets = uploadedTargets(draft.shopScope,offer)
        // Destination discovery can finish after the draft is saved. Rebuild the
        // all-eligible plan on every activation attempt so newly discovered groups
        // are included and stale groups cannot consume slots.
        return if (targets.isEmpty()) draft
        else draft.copy(targets=targets,targetAdCount=targets.size)
    }

    private fun uploadedTargets(scope: String, offer: UploadedOffer): List<PromoteTarget> {
        val device = runtime.backend.pairingDeviceId()
        if (device.isBlank() || !runtime.config.ownerAllowsWork()) return emptyList()
        val studio = co.sanaa.agent.core.AdStudioSettings(applicationContext).read(scope).getJSONObject("channels")
        val groups = runtime.contacts.listAll().filter { it.isGroup }
        val destinations = groups.map { co.sanaa.agent.core.work.sources.GroupDestination(it.id,it.displayName) }
        return buildList {
            val handle = runtime.dailyPosting.tikTokHandle()
            if (studio.getJSONObject("tiktok").getBoolean("enabled") && runtime.config.tikTokTestMode &&
                co.sanaa.agent.core.work.TikTokActiveProfilePolicy.valid(handle) &&
                runtime.dailyPosting.storedSettingsAccount("tiktok",handle)?.shop == scope)
                add(PromoteTarget(PromoteDestination.TIKTOK,handle,device,runtime.config.tikTokPostIntervalMinutes.coerceIn(10L,480L)*60_000L))
            val shorts = co.sanaa.agent.core.shorts.ShortsSettings(applicationContext)
            if (shorts.enabled && shorts.audioCleared && offer.shortDigest.isNotBlank() && studio.getJSONObject("youtube").getBoolean("enabled") &&
                co.sanaa.agent.core.shorts.ShortsMediaPolicy.validHandle(shorts.channel) &&
                co.sanaa.agent.core.shorts.YouTubePolicyStore(applicationContext).state() == co.sanaa.agent.core.shorts.YouTubePolicyStore.State.OWNER_REVIEWED)
                add(PromoteTarget(PromoteDestination.YOUTUBE,shorts.channel,device,shorts.intervalMinutes*60_000L))
            val instagram = co.sanaa.agent.core.instagram.InstagramSettings(applicationContext)
            if (instagram.enabled && instagram.mode != "post" && co.sanaa.agent.core.instagram.InstagramSettings.validAccount(instagram.account))
                add(PromoteTarget(PromoteDestination.INSTAGRAM,instagram.account,device))
            if (runtime.config.whatsAppStatusEnabled &&
                studio.getJSONObject("status").getBoolean("enabled"))
                add(PromoteTarget(PromoteDestination.WHATSAPP_STATUS,"status",device,runtime.config.whatsAppStatusIntervalMinutes*60_000L))
            if (runtime.config.whatsAppGroupsEnabled &&
                studio.getJSONObject("groups").getBoolean("enabled")) for (group in groups) {
                val row = runtime.groupSettings.row(group)
                if (group.canSend && row["promotionsReady"] == true && row["paused"] != true &&
                    runtime.groupSettings.allows(group,"promote") && runtime.groupSettings.acceptsUploadedOffer(group,offer.caption) &&
                    co.sanaa.agent.core.OwnerGroupPromotions.eligible(group,runtime.contacts) &&
                    co.sanaa.agent.core.work.sources.GroupDestinationBinding.matches(group.id,group.displayName,destinations) &&
                    runtime.contacts.authorizeOutgoingSend(presentedName=group.displayName,presentedNumber=null,
                        visibleThreadLabel=group.displayName,isGroup=true) is co.sanaa.agent.core.DispatchDecision.Allowed)
                    add(PromoteTarget(PromoteDestination.WHATSAPP_GROUPS, group.id,device,runtime.groupSettings.interval(group)*60_000L))
            }
        }.take(PromoteCampaign.MAX_ADS)
    }

    private fun campaignMatchesShop(campaign: PromoteCampaign, scope: String): Boolean =
        PromoteScopeProof.belongsTo(campaign, scope) { slot ->
            val key = PromoteSchedule.workKey(slot)
            val payload = runtime.workQueue.boundPayload(key) ?: co.sanaa.agent.core.shorts.ShortsQueue(applicationContext).use { it.sourcePayload(key) }
            PromoteScopeProof.matches(campaign, slot, scope, runtime.memory.findSideEffectTransaction(key), payload)
        }

    private fun promoteAdmission(campaign: co.sanaa.agent.core.promote.PromoteCampaign,
        now: Long = System.currentTimeMillis()): co.sanaa.agent.core.promote.PromoteAdmission.Plan {
        val times=mutableMapOf<String,Long>()
        val tikTok=campaign.targets.firstOrNull { it.destination==co.sanaa.agent.core.promote.PromoteDestination.TIKTOK }
        val availability=tikTok?.let { runtime.dailyPosting.promoteTikTokAvailability(it.targetId,now) }
        campaign.targets.forEach { target ->
            times[co.sanaa.agent.core.promote.PromoteAdmission.key(target)]=when(target.destination) {
                co.sanaa.agent.core.promote.PromoteDestination.TIKTOK -> availability?.nextAt ?: now
                co.sanaa.agent.core.promote.PromoteDestination.WHATSAPP_GROUPS -> runtime.contacts.byId(target.targetId)?.let(runtime.groupSettings::due) ?: now
                PromoteDestination.YOUTUBE -> {
                    val settings = co.sanaa.agent.core.shorts.ShortsSettings(applicationContext)
                    co.sanaa.agent.core.shorts.ShortsCadence.nextAt(runtime.memory.allSideEffectTransactions(),target.targetId,
                        settings.intervalMinutes,getSharedPreferences("youtube_shorts",MODE_PRIVATE).getLong("next_at",0))
                }
                PromoteDestination.INSTAGRAM -> runtime.memory.latestVerifiedSideEffectAt(
                    co.sanaa.agent.core.CapabilityIds.POST_INSTAGRAM,target.targetId) + target.minIntervalMillis
                PromoteDestination.WHATSAPP_STATUS -> runtime.memory.latestVerifiedSideEffectAt(
                    co.sanaa.agent.core.CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,"status") + target.minIntervalMillis
            }
        }
        val reserved=runtime.promoteCampaigns.campaigns().filter { it.id!=campaign.id &&
            it.status==co.sanaa.agent.core.promote.PromoteStatus.ACTIVE && it.validationError()==null }.flatMap { other ->
            val claimed=runtime.promoteCampaigns.claimedIndexes(other.id)
            co.sanaa.agent.core.promote.PromoteSchedule.slots(other).filter { it.index !in claimed && it.scheduledAtMillis>=now }
        }
        val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else null
        val plan=co.sanaa.agent.core.promote.PromoteAdmission.plan(campaign,now,times,reserved,
            runtime.promoteCampaigns.claimedIndexes(campaign.id),availability?.dispatchTimes.orEmpty(),availability?.dailyCap,
            availability?.timezone ?: "Africa/Kampala",config.quietHoursStart,config.quietHoursEnd,java.time.ZoneId.systemDefault().id,percent,
            co.sanaa.agent.core.work.BatteryWorkHold(applicationContext).isHeld())
        return when {
            campaign.shopScope.isBlank() -> plan.copy(blocker="Create a new boost for the current shop.")
            tikTok!=null && runtime.memory.hasInFlightPublication(co.sanaa.agent.core.CapabilityIds.POST_TIKTOK,tikTok.targetId) ->
                plan.copy(blocker="An ad is finishing. Wait for its result before starting this boost.")
            tikTok!=null && availability==null -> plan.copy(blocker="Check the selected TikTok account before starting.")
            else -> plan
        }
    }

    override fun onDestroy() {
        ownerAuthorization?.close()
        super.onDestroy()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if(ownerAuthorization?.onActivityResult(requestCode,resultCode)==true)return
        if (requestCode == 8104) {
            val pending = pendingFolderResult ?: return
            pendingFolderResult = null
            val uri = data?.data
            if (resultCode != Activity.RESULT_OK || uri == null) { pending.success(false); return }
            runCatching {
                contentResolver.takePersistableUriPermission(uri, data.flags and
                    (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
                co.sanaa.agent.core.SokoSharedFolder(applicationContext).save(uri)
            }.fold({ pending.success(true) }, { pending.error("folder_access", it.message, null) })
            return
        }
        if (requestCode == PICK_CONTACT) {
            val pending = pendingContactResult ?: return
            pendingContactResult = null
            if (resultCode != Activity.RESULT_OK || data?.data == null) {
                pending.success(null)
                return
            }
            val contactUri = data.data!!
            val cursor = contentResolver.query(contactUri, null, null, null, null)
            var name = ""
            var number = ""
            var contactIdOut = ""
            cursor?.use {
                if (it.moveToFirst()) {
                    val nameIndex = it.getColumnIndex(android.provider.ContactsContract.Contacts.DISPLAY_NAME)
                    if (nameIndex >= 0) name = it.getString(nameIndex) ?: ""
                    val idIndex = it.getColumnIndex(android.provider.ContactsContract.Contacts._ID)
                    if (idIndex >= 0) {
                        val contactId = it.getString(idIndex)
                        contactIdOut = contactId ?: ""
                        val numberCursor = contentResolver.query(
                            android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                            arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER),
                            "${android.provider.ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                            arrayOf(contactId),
                            null,
                        )
                        numberCursor?.use { nc ->
                            if (nc.moveToFirst()) {
                                val numIndex = nc.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER)
                                if (numIndex >= 0) number = nc.getString(numIndex) ?: ""
                            }
                        }
                    }
                }
            }
            pending.success(mapOf("name" to name, "number" to number, "id" to contactIdOut))
            return
        }
        if (requestCode != PICK_ATTACHMENT && requestCode != PICK_CAMPAIGN_MEDIA) return
        val pending = pendingAttachmentResult ?: return
        pendingAttachmentResult = null
        if (resultCode != Activity.RESULT_OK || data == null) {
            pending.success(null)
            return
        }
        runCatching {
            val clip = data.clipData
            val uris = if (clip == null) listOfNotNull(data.data)
                else (0 until clip.itemCount).map { clip.getItemAt(it).uri }.distinct()
            require(uris.size <= 5) { "Choose up to five items." }
            val items = uris.map { uri ->
                runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
                mapOf("uri" to uri.toString(), "name" to (name ?: "Attachment"),
                    "mimeType" to (contentResolver.getType(uri) ?: "application/octet-stream"))
            }
            if (requestCode == PICK_CAMPAIGN_MEDIA) items else items.firstOrNull()
        }.fold(pending::success) { pending.error("PICK_FAILED", it.message, null) }
    }

    companion object {
        const val CHANNEL = "com.sanaa.agent/core"
        private const val PICK_ATTACHMENT = 7401
        private const val PICK_CAMPAIGN_MEDIA = 7403
        private const val PICK_CONTACT = 7402
        private const val CONTACT_WORKER_ID = "contact-directory"
    }
}
