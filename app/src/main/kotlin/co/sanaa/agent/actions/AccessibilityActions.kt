package co.sanaa.agent.actions

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.view.Display
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.FileProvider
import co.sanaa.agent.services.AccessibilityAgentService
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.ForegroundObservation
import co.sanaa.agent.core.ForegroundRecoveryPlanner
import co.sanaa.agent.core.HumanPacing
import co.sanaa.agent.core.InteractionKind
import co.sanaa.agent.core.ProtectedScreenClassifier
import co.sanaa.agent.core.ProtectedScreenKind
import co.sanaa.agent.core.RecoveryStep
import co.sanaa.agent.core.RequiresTransaction
import co.sanaa.agent.core.ScreenController
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

data class WhatsAppScreenSnapshot(
    val packageName: String,
    val visibleText: List<String>,
    val signature: String,
) {
    val isWhatsApp: Boolean get() = packageName == "com.whatsapp"
    fun contains(value: String): Boolean {
        if (visibleText.any { it.contains(value, ignoreCase = true) }) return true
        val wanted = value.lowercase().filter(Char::isLetterOrDigit)
        return wanted.length >= 8 && visibleText.any {
            it.lowercase().filter(Char::isLetterOrDigit).contains(wanted)
        }
    }
}

data class WhatsAppChatContext(
    val target: String,
    val visibleLines: List<String>,
    val isGroup: Boolean,
    val deliveryState: String?,
    val alreadyAnswered: Boolean = false,
    val threadEvidence: String? = null,
    val latestMessageText: String = "",
    val latestMessageOutgoing: Boolean? = null,
    val latestMessageComplete: Boolean = false,
) {
    fun asPrompt(): String = visibleLines.takeLast(60).joinToString("\n")
    fun beforeSendEvidence(): String = threadEvidence ?: asPrompt()
}

data class SokoStudioAd(
    val productName: String,
    val priceText: String,
    val productUrl: String,
    val creativeText: String,
)

data class ScreenshotEvidence(
    val supported: Boolean,
    val path: String? = null,
    val failure: String? = null,
)

class AccessibilityActions(private val context: Context, private val memory: AmaraMemory? = null) :
    WorkflowDeviceSurface {
    fun isAvailable() = AccessibilityAgentService.isBound() && !co.sanaa.agent.core.owner.OwnerActionChallenge.authenticationPending()

    fun isScreenshotSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        AccessibilityAgentService.instance?.serviceInfo?.capabilities?.and(
            android.accessibilityservice.AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT,
        ) != 0

    suspend fun captureScreenshot(label: String): ScreenshotEvidence {
        val observationStarted=android.os.SystemClock.elapsedRealtime()
        if(ownerCredentialSurface()) return ScreenshotEvidence(false,failure="OWNER_AUTHENTICATION_PROTECTED")
        val service = AccessibilityAgentService.instance
            ?: return ScreenshotEvidence(false, failure = "Accessibility is not connected.")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return ScreenshotEvidence(false, failure = "Android ${Build.VERSION.RELEASE} does not expose Accessibility screenshot capture; owner-assisted MediaProjection is required.")
        }
        if (!isScreenshotSupported()) return ScreenshotEvidence(false, failure = "The connected Accessibility service does not have screenshot capability.")
        return captureScreenshotR(service, label, observationStarted)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    private suspend fun captureScreenshotR(service: AccessibilityService, label: String, observationStarted:Long): ScreenshotEvidence =
        suspendCancellableCoroutine { continuation ->
            service.takeScreenshot(Display.DEFAULT_DISPLAY, context.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    if(ownerCredentialSurface() || co.sanaa.agent.core.owner.OwnerActionChallenge.observationCrossedAuthentication(observationStarted)) {
                        result.hardwareBuffer.close()
                        if(continuation.isActive)continuation.resume(ScreenshotEvidence(false,failure="OWNER_AUTHENTICATION_PROTECTED"))
                        return
                    }
                    val bitmap = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                        ?.copy(Bitmap.Config.ARGB_8888, false)
                    result.hardwareBuffer.close()
                    if (bitmap == null) {
                        continuation.resume(ScreenshotEvidence(true, failure = "Android returned an unreadable screenshot buffer."))
                        return
                    }
                    val safeLabel = label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(50).ifBlank { "screen" }
                    val directory = File(context.filesDir, "evidence/screenshots").apply { mkdirs() }
                    val file = File(directory, "${System.currentTimeMillis()}_$safeLabel.png")
                    val saved = runCatching { file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }.getOrDefault(false)
                    bitmap.recycle()
                    continuation.resume(
                        if (saved) ScreenshotEvidence(true, file.absolutePath)
                        else ScreenshotEvidence(true, failure = "The screenshot could not be stored in the private evidence directory."),
                    )
                }

                override fun onFailure(errorCode: Int) {
                    continuation.resume(ScreenshotEvidence(true, failure = "Android screenshot capture failed with code $errorCode."))
                }
            })
        }

    fun openWhatsAppChat(phone: String, message: String): Boolean {
        if (WhatsAppSessionGuard.held(context)) return false
        if (!isAvailable()) return false
        val normalized = phone.filter(Char::isDigit).let { if (it.startsWith("0")) "256${it.drop(1)}" else it }
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$normalized?text=${Uri.encode(message)}")).apply {
                setPackage("com.whatsapp"); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        }.getOrDefault(false)
    }

    @RequiresTransaction(reason = "owner-directed WhatsApp send")
    private suspend fun sendToWhatsAppPhone(phone: String, message: String): Boolean {
        if (!openWhatsAppTarget(phone)) return failed("open exact owner WhatsApp chat")
        return sendInCurrentChatGuarded(message) { isExactWhatsAppConversation(phone) }
    }

    /** Finance's paired Cards worker owns the single-use claim. Keep the raw
     * payload outside the general transaction ledger and its persistent content. */
    @RequiresTransaction(reason = "Cards-authorized Finance OTP delivery")
    private suspend fun sendFinanceOtp(phone: String, message: String, canDispatch: () -> Boolean): Boolean {
        if (!canDispatch() || !openWhatsAppTarget(phone)) return false
        // Existing OTP bubbles are ordinary chat content. The exact phone proof
        // plus WhatsApp's unique editable chat composer scopes the credential.
        return sendInCurrentChatGuarded(message) { canDispatch() && isExactWhatsAppConversation(phone) }
    }

    fun typeAndSendInCurrentChat(message: String): Boolean {
        val service = AccessibilityAgentService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false
        // This legacy helper serves TikTok search only; WhatsApp sends require the guarded transaction primitive.
        if (root.packageName?.toString() != "com.zhiliaoapp.musically") return false
        val input = findFirst(root) { it.className == "android.widget.EditText" && it.isEditable } ?: return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message) }
        if (!input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        val send = findFirst(root) { node ->
            val label = "${node.contentDescription} ${node.text}".lowercase()
            node.isClickable && ("send" in label || "send message" in label)
        } ?: return false
        return send.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    @RequiresTransaction(reason = "in-chat send dispatch")
    private suspend fun sendInCurrentChat(message: String): Boolean = sendInCurrentChatGuarded(message) { true }

    internal var lastTextSendPreState: ChatPreState? = null
        private set

    private suspend fun sendInCurrentChatGuarded(message: String, canDispatch: () -> Boolean): Boolean {
        if (WhatsAppSessionGuard.held(context)) return false
        val service = AccessibilityAgentService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false
        if (root.packageName?.toString() != "com.whatsapp") return false
        val initialHeader = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact_name")
            .singleOrNull { it.isVisibleToUser }?.text?.toString().orEmpty()
        val initialWindow = root.windowId
        if (initialHeader.isBlank()) return false
        fun sameConversation(live: AccessibilityNodeInfo?): Boolean = live != null &&
            live.packageName?.toString() == "com.whatsapp" && live.windowId == initialWindow &&
            live.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact_name")
                .singleOrNull { it.isVisibleToUser }?.text?.toString() == initialHeader
        val input = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
            .singleOrNull { it.isVisibleToUser && it.isEditable } ?: return false
        // An owner draft is not ours to replace, even if it matches our proposed answer.
        if (!WhatsAppComposerDraft.isEmpty(input.text?.toString().orEmpty(), input.isShowingHintText,
                input.hintText?.toString().orEmpty(),
                root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/voice_note_btn").any { it.isVisibleToUser },
                root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send").any { it.isVisibleToUser })) return false
        if (!canDispatch() || !co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message) }
        if (!input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        pause(InteractionKind.TYPE_SETTLE)
        val refreshed = service.rootInActiveWindow ?: return false
        if (!sameConversation(refreshed)) return false
        val composed = refreshed.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
            .singleOrNull { it.isVisibleToUser && it.isEditable } ?: return false
        if (co.sanaa.agent.core.ContentHashing.normalize(composed.text?.toString().orEmpty()) !=
            co.sanaa.agent.core.ContentHashing.normalize(message)) return false
        // WhatsApp replaces the voice-note control asynchronously after text entry.
        var send: AccessibilityNodeInfo? = null
        for (attempt in 0 until 12) {
            val live=service.rootInActiveWindow
            if(!sameConversation(live)) return false
            val entry=live!!.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
                .singleOrNull { it.isVisibleToUser && it.isEditable } ?: return false
            if(co.sanaa.agent.core.ContentHashing.normalize(entry.text?.toString().orEmpty()) !=
                co.sanaa.agent.core.ContentHashing.normalize(message)) return false
            send=live.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send")
                .singleOrNull { it.isVisibleToUser && it.isEnabled && it.isClickable }
            if(send != null) break
            delay(150)
        }
        val trigger=send ?: return false
        val beforeSend = snapshot().signature
        val oldMessage = observeMessageNodes(message)
        lastTextSendPreState = ChatPreState(oldMessage.inReadOnlyBubble, oldMessage.deliveryState)
        if (!canDispatch() || !co.sanaa.agent.core.OwnerPower(context).isOn() ||
            !sameConversation(service.rootInActiveWindow)) return false
        if (WhatsAppSessionGuard.held(context)) return false
        if (!trigger.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            throw IllegalStateException("WhatsApp send trigger returned no acknowledgement; dispatch is uncertain")
        waitForScreenChange(beforeSend, 2_500)
        // The trigger was accepted. Only the target-bound verifier can decide
        // delivery; a slow bubble must never be recorded as "never dispatched".
        return true
    }

    internal fun foregroundRoot():AccessibilityNodeInfo? {
        if(co.sanaa.agent.core.owner.OwnerActionChallenge.authenticationPending())return null
        val service=AccessibilityAgentService.instance ?: return null
        val active=service.rootInActiveWindow
        val windows=service.windows
        val selected=ForegroundWindowPolicy.select(active?.windowId,windows.map { window ->
            ForegroundWindowPolicy.Window(window.id,when(window.type) {
                android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION -> ForegroundWindowPolicy.Kind.APPLICATION
                android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM -> ForegroundWindowPolicy.Kind.SYSTEM
                android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD -> ForegroundWindowPolicy.Kind.INPUT_METHOD
                android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> ForegroundWindowPolicy.Kind.OVERLAY
                else -> ForegroundWindowPolicy.Kind.OTHER
            },window.isFocused,window.isActive)
        }) ?: return null
        return if(selected==active?.windowId) active else windows.singleOrNull { it.id==selected }?.root

    }
    override fun isExactWhatsAppTarget(target: String): Boolean = isExactWhatsAppConversation(target)

    /** Presence/navigation checks need the foreground identity, not every child
     * node in a large catalogue or conversation. System-window selection and
     * protected owner authentication remain authoritative in foregroundRoot. */
    internal fun foregroundPackageName():String {
        val started=android.os.SystemClock.elapsedRealtime()
        // Keep the existing credential-label fallback on known credential apps;
        // ordinary catalogues/chats need no complete text traversal for presence.
        if(ownerCredentialSurface())return ""
        val observed=foregroundRoot()?.packageName?.toString().orEmpty()
        return if(co.sanaa.agent.core.owner.OwnerActionChallenge.observationCrossedAuthentication(started)) "" else observed
    }

    override fun snapshot(): WhatsAppScreenSnapshot {
        val observationStarted=android.os.SystemClock.elapsedRealtime()
        if(ownerCredentialSurface())return WhatsAppScreenSnapshot("",listOf("Owner authentication is protected"),"owner-authentication-protected")
        val root=foregroundRoot()
        val lines=if(root==null)emptyList() else collectVisibleLabels(root).distinct()
        val packageName=root?.packageName?.toString().orEmpty()
        if(co.sanaa.agent.core.owner.OwnerActionChallenge.observationCrossedAuthentication(observationStarted))
            return WhatsAppScreenSnapshot("",listOf("Owner authentication is protected"),"owner-authentication-protected")
        return WhatsAppScreenSnapshot(packageName,lines,"$packageName|${lines.joinToString("|")}".take(8_000))
    }

    internal fun localTextDiagnostic(stage:String,elapsedMs:Long=0,windowMatched:Boolean=false,lineCount:Int=0) {
        runCatching { co.sanaa.agent.core.EvaluationJournal(context).record("local_text_read",fields=org.json.JSONObject()
            .put("stage",stage).put("elapsed_ms",elapsedMs).put("window_matched",windowMatched).put("line_count",lineCount)) }
    }

    fun readAllVisibleText(): List<String> = snapshot().visibleText

    suspend fun waitForScreenChange(previousSignature: String, timeoutMs: Long = 5_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            delay(150)
            if (snapshot().signature != previousSignature) return true
        }
        return false
    }

    suspend fun waitUntilContains(text: String, timeoutMs: Long = 5_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (snapshot().contains(text)) return true
            delay(200)
        }
        return false
    }

    fun scrollDown(): Boolean = scroll(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    fun scrollUp(): Boolean = scroll(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)

    fun tapByPosition(x: Int, y: Int): Boolean {
        if(!youtubeMutationAllowed(positional=true)) return false
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val service = AccessibilityAgentService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false
        val bounds = android.graphics.Rect().also(root::getBoundsInScreen)
        if (!co.sanaa.agent.core.DeviceSurfaceBounds.contains(bounds.left,bounds.top,bounds.right,bounds.bottom,x,y)) return false
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        return service.dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 80)).build(), null, null)
    }

    /** Completion is not navigation proof: the caller must verify the new post identity. */
    suspend fun swipeUpForPostNavigation(expectedPackage: String, durationMs: Long = 450L): Boolean {
        if(!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val service = AccessibilityAgentService.instance ?: return false
        val before = snapshot()
        if (before.packageName != expectedPackage) return false
        val root = service.rootInActiveWindow ?: return false
        if(root.packageName?.toString()!=expectedPackage) return false
        val bounds = Rect().also(root::getBoundsInScreen)
        val metrics=android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.getRealMetrics(metrics)
        val coordinates=FeedSwipeGeometry.plan(bounds.left,bounds.top,bounds.right,bounds.bottom,metrics.widthPixels,metrics.heightPixels)
            ?: return false
        val path = Path().apply {
            moveTo(coordinates.x,coordinates.startY)
            lineTo(coordinates.x,coordinates.endY)
        }
        var accepted=false
        val completed = kotlinx.coroutines.withTimeoutOrNull(3_000L) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
        if(!co.sanaa.agent.core.OwnerPower(context).isOn() || snapshot().packageName!=expectedPackage) return@withContext false
        suspendCancellableCoroutine<Boolean> { continuation ->
            accepted = service.dispatchGesture(
                GestureDescription.Builder().addStroke(
                    GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(100L,1_000L)),
                ).build(),
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (continuation.isActive) continuation.resume(true)
                    }
                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                },
                android.os.Handler(android.os.Looper.getMainLooper()),
            )
            if (!accepted && continuation.isActive) continuation.resume(false)
        }
        }
        } == true
        Log.i("SanaaAgentSocial","Feed gesture accepted=$accepted completed=$completed root=${bounds.flattenToString()} screen=${metrics.widthPixels}x${metrics.heightPixels}")
        return completed && snapshot().packageName==expectedPackage
    }

    fun packageNameForApp(name: String): String? = when (name.trim().lowercase()) {
        "whatsapp" -> "com.whatsapp"
        "tiktok" -> "com.zhiliaoapp.musically"
        "instagram" -> "com.instagram.android"
        "jiji", "jiji ug", "jiji.ug" -> "com.olx.ssa.ug"
        "jumia", "jumia ug", "jumia.ug" -> "com.jumia.android"
        "soko", "soko terminal", "soko seller terminal" -> SOKO_PACKAGE
        "soko buyer", "soko buyer app", "soko24", "soko24 buyer" -> SOKO_BUYER_PACKAGE
        else -> context.packageManager.getInstalledApplications(0)
            .firstOrNull { context.packageManager.getApplicationLabel(it).toString().equals(name, true) }
            ?.packageName
    }

    fun isAppInstalled(name: String): Boolean = packageNameForApp(name)?.let {
        context.packageManager.getLaunchIntentForPackage(it) != null
    } == true

    /** Search only the public Jiji surface. Never submit an arbitrary app's editor. */
    internal fun submitJijiSearch(query: String): Boolean {
        if(query.isBlank() || query.length>120) return false
        val root=AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        if(root.packageName?.toString()!="com.olx.ssa.ug") return false
        val input=findFirst(root) { it.isVisibleToUser && it.isEditable && it.className=="android.widget.EditText" } ?: return false
        if(!input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,query)
        })) return false
        if(input.text?.toString()?.trim()!=query.trim()) return false
        return android.os.Build.VERSION.SDK_INT>=30 && input.actionList.any {
            it.id==AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id
        } && input.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    fun openAppByName(name: String): Boolean = packageNameForApp(name)?.let(::launchPackage) == true

    suspend fun waitForForegroundPackage(packageName: String, timeoutMs: Long = 8_000): WhatsAppScreenSnapshot? {
        val deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs
        AccessibilityAgentService.instance?.refreshScreenObservation()
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            val candidate = snapshot()
            if (candidate.packageName == packageName && candidate.visibleText.isNotEmpty()) {
                pause(InteractionKind.APP_LOAD)
                val settled=snapshot()
                // Settling can change app/window; never report an unrelated screen
                // as readiness simply because the requested package appeared earlier.
                if(settled.packageName==packageName && settled.visibleText.isNotEmpty()) return settled
            }
            delay(200)
        }
        return null
    }

    suspend fun prepareSokoStudioAd(pin: String): SokoStudioAd? {
        return prepareSokoStudioAds(pin).firstOrNull()
    }

    /** Reads the visible Soko POS catalogue across scrolls without opening or editing a listing. */
    suspend fun crawlSokoInventory(pin: String, maxScrolls: Int = 30): SokoInventoryScan {
        if (!openSokoTerminal()) return SokoInventoryScan(emptyList(), 0, false, 0, "Soko Terminal could not be launched.")
        if (waitForForegroundPackage(SOKO_PACKAGE) == null) {
            return SokoInventoryScan(emptyList(), 0, false, 0, "Soko Terminal never became the foreground app.")
        }
        if (!recoverSokoHome(pin)) return SokoInventoryScan(emptyList(), 0, false, 0, sokoAccessFailure())

        val items = linkedMapOf<String, SokoInventoryItem>()
        val seenSignatures = mutableSetOf<String>()
        var duplicateCount = 0
        var screensRead = 0
        var reachedEnd = false
        val scrollLimit = maxScrolls.coerceIn(1, 30)
        var index = 0
        while (index <= scrollLimit) {
            val screen = snapshot()
            if (screen.packageName != SOKO_PACKAGE) {
                return SokoInventoryScan(items.values.toList(), screensRead, false, duplicateCount, "Another app interrupted the Soko scan.")
            }
            if (seenSignatures.add(screen.signature)) screensRead++
            val parsed = SokoInventoryParser.parse(screen.visibleText)
            for (item in parsed) {
                val key = item.name.lowercase().filter(Char::isLetterOrDigit)
                if (items.putIfAbsent(key, item) != null) duplicateCount++
            }
            if (index >= scrollLimit) break
            val before = screen.signature
            val accepted = scrollDown()
            if (!accepted) {
                reachedEnd = true
                break
            }
            pause(InteractionKind.SCROLL_SETTLE)
            val after = snapshot()
            if (after.signature == before || after.signature in seenSignatures) {
                reachedEnd = true
                break
            }
            index++
        }

        for (item in items.values) {
            memory?.recordProductSeen(
                "Soko Terminal screen",
                item.name,
                item.priceUgx,
                "${item.stockState}. Observed during a ${screensRead}-screen read-only inventory scan.",
                if (item.weakReasons.isEmpty()) 1.0 else 0.5,
            )
        }
        return SokoInventoryScan(items.values.toList(), screensRead, reachedEnd, duplicateCount)
    }

    suspend fun readSokoNeedsActionBookings(pin: String): SokoBookingsScan {
        if (!openSokoTerminal()) return SokoBookingsScan(emptyList(), "Soko Terminal could not be launched.")
        if (waitForForegroundPackage(SOKO_PACKAGE) == null || !recoverSokoHome(pin)) {
            return SokoBookingsScan(emptyList(), sokoAccessFailure())
        }
        if (!clickAndLearn(SOKO_PACKAGE, "open_alerts", "Alerts")) {
            return SokoBookingsScan(emptyList(), "The Terminal Alerts inbox could not be opened.")
        }
        if (!waitUntilContains("Needs action", 6_000) || !clickAndLearn(SOKO_PACKAGE, "filter_bookings", "Bookings")) {
            return SokoBookingsScan(emptyList(), "The Bookings filter could not be opened.")
        }
        // The filter changes immediately but its network-backed cards arrive
        // afterward. Give the list one human-paced settle window before reading.
        pause(InteractionKind.NETWORK_CONTENT)
        val found = linkedMapOf<String, SokoBooking>()
        val signatures = mutableSetOf<String>()
        var screenCount = 0
        while (screenCount < 9) {
            val screen = snapshot()
            if (!signatures.add(screen.signature)) break
            for (booking in SokoBookingParser.parse(screen.visibleText)) {
                val key = "${booking.service}|${booking.customer}".lowercase()
                found.putIfAbsent(key, booking)
            }
            val before = screen.signature
            if (!scrollDown()) break
            delay(500)
            if (snapshot().signature == before) break
            screenCount++
        }
        return SokoBookingsScan(found.values.toList())
    }

    suspend fun auditSokoServices(pin: String, maxScrolls: Int = 50): SokoServicesScan {
        if (!openSokoTerminal()) return SokoServicesScan(emptyList(), null, 0, false, "Soko Terminal could not be launched.")
        if (waitForForegroundPackage(SOKO_PACKAGE) == null || !recoverSokoHome(pin)) {
            return SokoServicesScan(emptyList(), null, 0, false, sokoAccessFailure())
        }
        val home = snapshot()
        val menu = TerminalReadNavigation.servicesMenuLabel(home.packageName, home.visibleText)
        val menuOpened = if (menu == "Me") clickUniqueExactLabel(menu) else clickAndLearn(SOKO_PACKAGE, "open_more", menu)
        if (menuOpened && menu == "Me") pause(InteractionKind.TAP_SETTLE)
        if (!menuOpened || !scrollUntil("Services", 10) || snapshot().packageName != SOKO_PACKAGE ||
            !clickAndLearn(SOKO_PACKAGE, "open_services", "Services") || !waitUntilContains("services", 8_000)) {
            return SokoServicesScan(emptyList(), null, 0, false, "The Terminal Services manager could not be opened.")
        }
        val listings = linkedMapOf<String, SokoServiceListing>()
        val signatures = mutableSetOf<String>()
        var advertisedTotal: Int? = null
        var reachedEnd = false
        val limit = maxScrolls.coerceIn(1, 60)
        var index = 0
        while (index <= limit) {
            val screen = snapshot()
            if (screen.packageName != SOKO_PACKAGE) {
                return SokoServicesScan(listings.values.toList(), advertisedTotal, signatures.size, false, "Another app interrupted the service audit.")
            }
            signatures.add(screen.signature)
            advertisedTotal = advertisedTotal ?: screen.visibleText.firstNotNullOfOrNull { label ->
                Regex("(?i)^(\\d+) services$").find(label.trim())?.groupValues?.get(1)?.toIntOrNull()
            }
            for (item in SokoServiceParser.parse(screen.visibleText)) {
                listings.putIfAbsent(item.name.lowercase().filter(Char::isLetterOrDigit), item)
            }
            if (index >= limit) break
            val before = screen.signature
            if (!scrollDown()) { reachedEnd = true; break }
            pause(InteractionKind.SCROLL_SETTLE)
            val after = snapshot()
            if (after.signature == before || after.signature in signatures) { reachedEnd = true; break }
            index++
        }
        return SokoServicesScan(listings.values.toList(), advertisedTotal, signatures.size, reachedEnd)
    }

    suspend fun readSokoNeedsActionAlerts(pin: String): SokoAlertsScan {
        if (!openSokoTerminal()) return SokoAlertsScan(emptyList(), "Soko Terminal could not be launched.")
        if (waitForForegroundPackage(SOKO_PACKAGE) == null || !recoverSokoHome(pin)) {
            return SokoAlertsScan(emptyList(), sokoAccessFailure())
        }
        if (!clickAndLearn(SOKO_PACKAGE, "open_alerts", "Alerts") || !waitUntilContains("Needs action", 6_000)) {
            return SokoAlertsScan(emptyList(), "The Terminal Alerts inbox could not be opened.")
        }
        pause(InteractionKind.NETWORK_CONTENT)
        val found = linkedMapOf<String, SokoAlert>()
        val signatures = mutableSetOf<String>()
        repeat(10) {
            val screen = snapshot()
            if (!signatures.add(screen.signature)) return@repeat
            for (alert in SokoAlertParser.parse(screen.visibleText)) {
                found.putIfAbsent("${alert.type}|${alert.subject}|${alert.detail}".lowercase(), alert)
            }
            val before = screen.signature
            if (!scrollDown()) return@repeat
            delay(500)
            if (snapshot().signature == before) return@repeat
        }
        return SokoAlertsScan(found.values.toList())
    }

    suspend fun auditSokoBuyerServices(maxScrolls: Int = 50): SokoBuyerServicesScan {
        if (!launchPackage(SOKO_BUYER_PACKAGE)) return SokoBuyerServicesScan(emptyList(), null, 0, false, "Soko Buyer could not be launched.")
        if (waitForForegroundPackage(SOKO_BUYER_PACKAGE) == null) {
            return SokoBuyerServicesScan(emptyList(), null, 0, false, "Soko Buyer never became the foreground app.")
        }
        if (!snapshot().contains("results")) {
            if (!snapshot().contains("Services") || !clickAndLearn(SOKO_BUYER_PACKAGE, "open_services", "Services") ||
                !waitUntilContains("results", 8_000)) {
                return SokoBuyerServicesScan(emptyList(), null, 0, false, "The Buyer Services screen could not be opened.")
            }
        }
        pause(InteractionKind.NETWORK_CONTENT)
        val services = linkedMapOf<String, SokoBuyerService>()
        val signatures = mutableSetOf<String>()
        var advertisedTotal: Int? = null
        var reachedEnd = false
        var index = 0
        val limit = maxScrolls.coerceIn(1, 60)
        while (index <= limit) {
            val screen = snapshot()
            if (screen.packageName != SOKO_BUYER_PACKAGE) {
                return SokoBuyerServicesScan(services.values.toList(), advertisedTotal, signatures.size, false, "Another app interrupted the Buyer audit.")
            }
            signatures.add(screen.signature)
            advertisedTotal = advertisedTotal ?: screen.visibleText.firstNotNullOfOrNull {
                Regex("(?i)^(\\d+) results$").find(it.trim())?.groupValues?.get(1)?.toIntOrNull()
            }
            for (service in SokoBuyerServiceParser.parse(screen.visibleText)) {
                services.putIfAbsent("${service.seller}|${service.name}".lowercase().filter(Char::isLetterOrDigit), service)
            }
            if (index >= limit) break
            val before = screen.signature
            if (!scrollDown()) { reachedEnd = true; break }
            pause(InteractionKind.SCROLL_SETTLE)
            val after = snapshot()
            if (after.signature == before || after.signature in signatures) { reachedEnd = true; break }
            index++
        }
        return SokoBuyerServicesScan(services.values.toList(), advertisedTotal, signatures.size, reachedEnd)
    }

    suspend fun prepareSokoStudioAds(pin: String): List<SokoStudioAd> {
        if (!openSokoTerminal()) { Log.w(TAG, "Soko Studio: launch failed"); return emptyList() }
        pause(InteractionKind.APP_LOAD)
        if (!recoverSokoHome(pin)) { Log.w(TAG, "Soko Studio: home recovery failed; screen=${snapshot().visibleText.take(8)}"); return emptyList() }
        Log.i(TAG, "Soko Studio: recovered POS home")
        if (!clickAndLearn(SOKO_PACKAGE, "open_more", "More")) { Log.w(TAG, "Soko Studio: More transition failed"); return emptyList() }
        delay(500)
        if (!scrollUntil("Soko Studio", 5)) { Log.w(TAG, "Soko Studio: Studio was not found while scrolling"); return emptyList() }
        if (!clickAndLearn(SOKO_PACKAGE, "open_studio", "Soko Studio")) { Log.w(TAG, "Soko Studio: Studio transition failed"); return emptyList() }
        if (!waitUntilContains("SOKO STUDIO", 8_000)) { Log.w(TAG, "Soko Studio: title verification failed"); return emptyList() }
        return parseStudioAds().also { Log.i(TAG, "Soko Studio: parsed ${it.size} ads=$it") }
    }

    suspend fun sharePreparedSokoAdToWhatsApp(target: String): Boolean {
        if (WhatsAppSessionGuard.held(context)) return false
        if (!snapshot().contains("SOKO STUDIO")) return false
        if (!clickAndLearn(SOKO_PACKAGE, "open_ad_share", "Share now")) return false
        if (!waitUntilContains("Ready to Share", 10_000)) { Log.w(TAG, "Soko Studio: Ready to Share timed out"); return false }
        if (!clickAndLearn(SOKO_PACKAGE, "export_whatsapp", "Send on WhatsApp")) return false
        delay(1_300)
        if (!clickAndLearn("android", "choose_whatsapp", "WhatsApp")) return false
        delay(1_200)
        if (!setFirstEditable(target)) {
            clickExactLabel("Search") || clickLabel("Search")
            delay(300)
            if (!setFirstEditable(target)) return false
        }
        delay(700)
        if (!clickSearchResult(target)) return false
        delay(500)
        if (!clickLabel("Send", "Next")) return false
        delay(1_200)
        val screen = snapshot()
        return screen.isWhatsApp && screen.contains(target) && (screen.contains("Enlarge photo") || deliveryState(screen.visibleText) != null)
    }

    fun currentWindowContains(text: String): Boolean {
        return snapshot().contains(text)
    }

    /**
     * Node-role facts for one outgoing message: where does the normalized content live?
     * Editability and node class decide draft-vs-bubble — text alone cannot (Phase A3 fix).
     */
    override fun observeMessageNodes(content: String): MessageNodeFacts {
        val service = AccessibilityAgentService.instance ?: return MessageNodeFacts(false, false, null)
        val root = service.rootInActiveWindow ?: return MessageNodeFacts(false, false, null)
        if (root.packageName?.toString() != "com.whatsapp" || content.isBlank()) return MessageNodeFacts(false,false,null)
        val wanted=co.sanaa.agent.core.ContentHashing.normalize(content)
        val draft=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry").any {
            it.isVisibleToUser && co.sanaa.agent.core.ContentHashing.normalize(it.text?.toString().orEmpty()) == wanted }
        val rows=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_text_row").filter { it.isVisibleToUser }
        var bubble=false; var marker:String?=null
        for(row in rows) {
            val exact=row.findAccessibilityNodeInfosByViewId("com.whatsapp:id/message_text").any {
                it.isVisibleToUser && !it.isEditable && co.sanaa.agent.core.ContentHashing.normalize(it.text?.toString().orEmpty()) == wanted }
            if(!exact) continue
            bubble=true
            val statuses=row.findAccessibilityNodeInfosByViewId("com.whatsapp:id/status").filter { it.isVisibleToUser }
            val found=deliveryState(statuses.flatMap(::collectVisibleLabels))
            if(found != null) marker=found
        }
        return MessageNodeFacts(bubble,draft && !bubble,marker)
    }

    private fun walkNodes(node: AccessibilityNodeInfo?, depth: Int = 0, visit: (AccessibilityNodeInfo) -> Unit) {
        if (node == null || depth > 40) return
        visit(node)
        for (index in 0 until node.childCount) {
            try {
                walkNodes(node.getChild(index), depth + 1, visit)
            } catch (_: Exception) {
                // A node can disappear mid-traversal; skip it rather than fail observation.
            }
        }
    }

    fun openSokoTerminal(): Boolean = launchPackage("com.soko24.soko_seller_terminal") || launchPackage("co.soko24.terminal") || launchPackage("com.soko24.seller")
    fun openTikTok(): Boolean = launchPackage("com.zhiliaoapp.musically")

    @RequiresTransaction(reason = "public Status publish")
    private suspend fun postWhatsAppTextStatus(message: String): Boolean {
        if (!launchPackage("com.whatsapp")) return false
        pause(InteractionKind.APP_LOAD)
        if (!ensureWhatsAppHome()) return false
        if (!clickExactLabel("Updates")) return false
        delay(1_200)
        mediaStatusSentAt = 0L
        if (!clickExactLabel("New text status")) return false
        delay(1_000)
        fun rootForStatus(): AccessibilityNodeInfo? {
            val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return null
            if (root.packageName?.toString() != "com.whatsapp" ||
                root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/status_composer_layout").none { it.isVisibleToUser } ||
                root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact_name").any { it.isVisibleToUser }) return null
            return root
        }
        val initial = rootForStatus() ?: return false
        val field = initial.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
            .singleOrNull { it.isVisibleToUser && it.isEditable } ?: return false
        if (!field.isShowingHintText && !field.text.isNullOrBlank()) return false
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message)
            })) return false
        delay(400)
        val live = rootForStatus() ?: return false
        if (live.windowId != initial.windowId || !co.sanaa.agent.core.OwnerPower(context).isOn() ||
            co.sanaa.agent.core.PublicationDeviceGate(context).blocker() != null) return false
        if (live.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
            .singleOrNull { it.isVisibleToUser && it.isEditable }?.text?.toString() != message) return false
        val recipients = live.findAccessibilityNodeInfosByViewId("com.whatsapp:id/recipients_scroller")
            .singleOrNull { it.isVisibleToUser } ?: return false
        if (recipients.contentDescription?.toString() != "1 selected recipient" ||
            collectVisibleLabels(recipients).none { Regex("Status(?: \\(\\d+ excluded\\))?").matches(it.trim()) }) return false
        val send = live.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send")
            .singleOrNull { it.isVisibleToUser && it.isClickable && it.isEnabled && it.contentDescription?.toString() == "Send" } ?: return false
        if (WhatsAppSessionGuard.held(context)) return false
        if (!send.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            throw IllegalStateException("Status send was not acknowledged; do not repeat")
        mediaStatusSentAt = System.currentTimeMillis()
        return true
    }

    internal var extraStatusAudience=false
        private set
    private var mediaStatusSentAt = 0L

    @RequiresTransaction(reason = "public media Status publish")
    private suspend fun postWhatsAppMediaStatus(uri: Uri, mimeType: String, caption: String = "", canSend: () -> Boolean = { true }): Boolean {
        if (WhatsAppSessionGuard.held(context)) return false
        extraStatusAudience=false
        mediaStatusSentAt = 0L
        if (!isAvailable()) return false
        val started = runCatching {
            context.startActivity(Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
                clipData = android.content.ClipData.newRawUri("Ad", uri)
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            true
        }.getOrDefault(false)
        if (!started) return false
        if (waitForForegroundPackage("com.whatsapp", 10_000) == null) return false
        fun pickerFrame(): TikTokSoundSelection.Frame? {
            AccessibilityAgentService.instance?.refreshScreenObservation()
            return foregroundRoot()?.takeIf { it.refresh() }?.let(::tikTokSoundFrame)
        }
        fun pickerAllowed() = !WhatsAppSessionGuard.held(context) && co.sanaa.agent.core.OwnerPower(context).isOn() &&
            co.sanaa.agent.core.PublicationDeviceGate(context).blocker()==null
        val initial = WhatsAppStatusPicker.awaitPicker(::pickerFrame, ::pickerAllowed) { delay(250) }
            ?: return statusPreparationFailed("picker_root_missing",caption)
        run {
            if (!WhatsAppStatusPicker.permitted(initial)) return statusPreparationFailed("picker_not_bound",caption)
            if (WhatsAppStatusPicker.audienceConflict(initial)) {
                extraStatusAudience = true
                return statusPreparationFailed("additional_status_audience_unverified", caption)
            }
            val filter = WhatsAppStatusPicker.filter(initial)
            if (filter != null) {
                fun boundField(): AccessibilityNodeInfo? {
                    if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return null
                    val root=whatsAppStatusRoot() ?: return null
                    val live=tikTokSoundFrame(root) ?: return null
                    val field=WhatsAppStatusPicker.filter(live) ?: return null
                    if (!WhatsAppStatusPicker.sameFilter(initial,live))
                        return null
                    return root.findAccessibilityNodeInfosByViewId(field.id).singleOrNull { it.refresh() && it.isVisibleToUser &&
                        it.windowId == initial.windowId && it.isEditable && it.isEnabled }
                }
                val cleared=WhatsAppStatusPicker.clear(
                    read={ boundField()?.let { if (it.isShowingHintText) "" else it.text?.toString().orEmpty() } },
                    write={
                        val field=boundField()
                        field != null && field.text?.toString().orEmpty() == filter.text &&
                            field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                            })
                    }, settle={ delay(250) })
                co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_status_picker_filter",
                    fields=org.json.JSONObject().put("empty_readback",cleared).put("publication_confirmed",false))
                if (!cleared) return false
            }
            // Select only the unique Status recipient after the filter is proven empty.
            val selected = WhatsAppStatusPicker.ensureSelected(
                read = {
                    pickerFrame().also { observed ->
                        if (observed?.windowId == initial.windowId && WhatsAppStatusPicker.audienceConflict(observed))
                            extraStatusAudience = true
                    }
                }, allowed = ::pickerAllowed, window = initial.windowId,
                choose = { clickSearchResult("My status") }, settle = { delay(250) })
            if (!selected) {
                return statusPreparationFailed(if(extraStatusAudience) "additional_status_audience_unverified"
                    else "status_selection_unconfirmed", caption)
            }
        }
        delay(500)
        val result=WhatsAppMediaStatusFlow.publish(
            preview = {
                AccessibilityAgentService.instance?.refreshScreenObservation()
                val frame = foregroundRoot()?.takeIf { it.refresh() }?.let(::tikTokSoundFrame)
                WhatsAppMediaStatusFlow.preview(frame, co.sanaa.agent.core.OwnerPower(context).isOn())
            },
            advance = {
                val root=whatsAppStatusRoot()
                val frame=root?.let(::tikTokSoundFrame)
                if (frame?.windowId == initial.windowId && WhatsAppStatusPicker.audienceConflict(frame))
                    extraStatusAudience = true
                val selected=frame?.let(WhatsAppStatusPicker::selected)
                var send:AccessibilityNodeInfo?=root
                if(selected!=null)for(index in selected.path.split('/').drop(1))send=send?.getChild(index.toInt())
                val accepted=!extraStatusAudience && selected!=null && frame.windowId==initial.windowId && pickerAllowed() &&
                    send?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true
                if (accepted) co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_status_picker_advanced",
                    fields = org.json.JSONObject().put("publication_confirmed", false))
                accepted
            },
            sendFinal = {
                fun permitted() = !WhatsAppSessionGuard.held(context) && canSend() && co.sanaa.agent.core.OwnerPower(context).isOn() && co.sanaa.agent.core.PublicationDeviceGate(context).blocker()==null
                val ready=awaitWhatsAppFinalComposer(permitted=::permitted)
                val root=ready?.surface
                val frame=ready?.frame
                val composer=ready?.composer
                if (root == null || frame == null || composer == null) statusPreparationFailed("composer_not_bound",caption) else {
                    var field: AccessibilityNodeInfo? = root
                    for (index in composer.field.path.split('/').drop(1)) field = field?.getChild(index.toInt())
                    val wrote = WhatsAppPickerSearch.matches(composer.field.text, caption) ||
                        field?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, caption)
                        }) == true
                    delay(350)
                    val currentBinding=if(wrote)awaitWhatsAppFinalComposer(permitted=::permitted) else null
                    val currentRoot=currentBinding?.surface
                    val current=currentBinding?.frame
                    val bound=currentBinding?.composer
                    if (!wrote || co.sanaa.agent.core.PublicationDeviceGate(context).blocker() != null || !co.sanaa.agent.core.OwnerPower(context).isOn() || current == null || bound == null ||
                        current.windowId != frame.windowId || current.bounds != frame.bounds ||
                        !WhatsAppPickerSearch.matches(bound.field.text, caption)) statusPreparationFailed("caption_or_window_changed",caption) else {
                        var send: AccessibilityNodeInfo? = currentRoot
                        for (index in bound.send.path.split('/').drop(1)) send = send?.getChild(index.toInt())
                        val finalButton = send?.takeIf {
                            it.refresh() && it.isVisibleToUser && it.isEnabled && it.isClickable &&
                                it.viewIdResourceName == "com.whatsapp:id/send" && it.contentDescription?.toString() == "Send"
                        } ?: return@publish statusPreparationFailed("final_send_control_unavailable",caption)
                        if(!permitted())return@publish statusPreparationFailed("permission_changed",caption)
                        mediaStatusSentAt = System.currentTimeMillis()
                        val accepted = finalButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_status_final_send",
                            fields = org.json.JSONObject().put("acknowledged", accepted).put("publication_confirmed", false))
                        true // A tap without acknowledgment still needs receipt verification.
                    }
                }
            },
            settle = { delay(250) },
            previewProvesNoDispatch = true,
        )
        if(mediaStatusSentAt<=0)statusPreparationFailed("final_send_not_acknowledged",caption)
        return result
    }

    private fun whatsAppStatusRoot():AccessibilityNodeInfo? {
        if (WhatsAppSessionGuard.held(context)) return null
        AccessibilityAgentService.instance?.refreshScreenObservation()
        return foregroundRoot()?.takeIf {it.packageName?.toString()=="com.whatsapp" && it.refresh()}
    }
    private suspend fun awaitWhatsAppFinalComposer(target:String?=null,permitted:()->Boolean):WhatsAppFinalComposerAwait.Bound<AccessibilityNodeInfo>? =
        WhatsAppFinalComposerAwait.read(capture={
            AccessibilityAgentService.instance?.refreshScreenObservation()
            foregroundRoot()?.takeIf {it.refresh()}?.let {root ->tikTokSoundFrame(root)?.let {root to it}}
        },permitted=permitted,target=target,settle={delay(150)})

    internal fun ownWhatsAppStatusViewerVisible():Boolean {
        val frame=whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: return false
        val nodes=frame.nodes.filter(frame::usable)
        return nodes.none {it.editable || it.clickable && it.description=="Send"} &&
            nodes.any {it.id=="com.whatsapp:id/status_container"} &&
            nodes.count {it.id=="com.whatsapp:id/name" && it.text=="My status"}==1
    }

    /** Open the selected group's native status composer for the owner. */
    internal suspend fun openWhatsAppGroupStatus(groupId: String, target: String, allowed: () -> Boolean, ownerRequested:Boolean=true,
        unavailable:()->Unit={}): Boolean {
        val owner = co.sanaa.agent.core.OwnerPower(context)
        fun permitted() = !WhatsAppSessionGuard.held(context) && owner.isOn() && allowed()
        fun observed(stage: String): Boolean {
            co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_handoff",
                fields = org.json.JSONObject().put("stage", stage))
            return stage == "picker_open"
        }
        if (!permitted() || !openWhatsAppGroup(groupId, target, ownerRequested = ownerRequested))
            return observed("conversation_unavailable")
        val chat = whatsAppStatusRoot() ?: return observed("conversation_unavailable")
        val header = chat.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact")
            .singleOrNull { it.isVisibleToUser && it.isEnabled && it.isClickable } ?: return observed("header_unavailable")
        if (!permitted() || !header.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return observed("header_unavailable")
        val control = WhatsAppGroupInfoAwait.StatusControl(target)
        val missing = WhatsAppGroupInfoAwait.MissingStatus(target)
        var stage = "group_title_unavailable"
        var attempts = 0
        repeat(40) {
            if (!permitted()) return observed("permission_changed")
            if(it>0 && it%5==0) AccessibilityAgentService.instance?.refreshScreenObservation()
            val info = whatsAppStatusRoot()
            val title = info?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/group_title")
                .orEmpty().filter { it.isVisibleToUser }
            if (title.any { it.windowId!=info?.windowId || it.packageName?.toString()!="com.whatsapp" })
                return observed("group_title_foreign_window")
            val fullName = WhatsAppGroupInfoAwait.uniqueFullName(title.mapNotNull {
                WhatsAppGroupInfoAwait.titleValue(it.text?.toString(), it.contentDescription?.toString())
            })
            val details = info?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/group_details_card_subtitle")
                .orEmpty().any { it.isVisibleToUser && it.windowId==info?.windowId &&
                    WhatsAppGroupInfoAwait.isGroupDetails(it.text?.toString().orEmpty().ifBlank {
                        it.contentDescription?.toString().orEmpty() }) }
            // Read a fresh root on every pass. Refreshing individual virtual tiles can lose the
            // node even though the same enabled Status control is visible in the new tree.
            val statusNodes = info?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/action_add_group_status").orEmpty()
            if (it>=36 && attempts==0) {
                val subgroup=info!=null && statusNodes.isEmpty() &&
                    listOf("group_details_actions","action_search_chat","parent_group_image","participants_card").all { id ->
                        info.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id").any { node ->
                            node.isVisibleToUser && node.windowId==info.windowId }
                    }
                missing.observe(info?.windowId ?: -1,fullName,statusNodes.isNotEmpty(),subgroup)
            }
            val buttons = statusNodes.filter { it.windowId == info?.windowId && it.isVisibleToUser && it.isEnabled && it.isClickable }
                // Android can return the same virtual node repeatedly during layout.
                // Node equality preserves distinct source IDs even for overlapping controls.
                .distinct()
            val tile = buttons.singleOrNull()
            val location = tile?.let { Rect().also(it::getBoundsInScreen) }
            val valid = tile?.contentDescription?.toString() == "Status" &&
                tile.packageName?.toString() == "com.whatsapp" && location?.isEmpty == false
            stage = control.observe(info?.windowId ?: -1, fullName, details,
                if (buttons.size == 1 && !valid) 0 else buttons.size, location?.flattenToString().orEmpty())
            // Diagnostics only. A present but unusable tile never qualifies
            // as a permanently missing subgroup control or authorizes a tap.
            if (stage == "status_control_unavailable" && statusNodes.isNotEmpty()) {
                val visible = statusNodes.distinct().filter { it.windowId==info?.windowId &&
                    it.packageName?.toString()=="com.whatsapp" && it.isVisibleToUser }
                stage = when {
                    visible.isEmpty() -> "status_control_not_visible"
                    visible.size > 1 -> "status_control_ambiguous"
                    !visible.single().isEnabled -> "status_control_disabled"
                    !visible.single().isClickable -> "status_control_not_clickable"
                    else -> "status_control_unbound"
                }
            }
            if (stage == "group_title_changed") return observed(stage)
            if (stage == "ready" && info != null) {
                if (!permitted()) return observed("permission_changed")
                attempts++
                if (clickPolicyChecked(info, buttons.single())) {
                    repeat(20) {
                        if (!permitted()) return observed("permission_changed")
                        val picker = whatsAppStatusRoot()?.let(::tikTokSoundFrame)
                        if (picker != null && picker.nodes.any { picker.usable(it) && it.text.trim() == "Add group status" })
                            return observed("picker_open")
                        delay(250)
                    }
                    return observed("picker_unavailable")
                }
                if (attempts >= 2) return observed("status_control_click_rejected")
            }
            delay(250)
        }
        if (attempts==0 && missing.stable() && permitted()) {
            unavailable()
            return observed("subgroup_status_unavailable")
        }
        return observed(stage)
    }
    /** The rotating banner can emit scroll events continuously. Leave our own picker
     * within a fixed budget even if the song list never settles. */
    private suspend fun addGroupMusic(target:String,duration:String,seed:Int,allowed:()->Boolean):Boolean {
        fun log(stage:String)=co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_music",
            fields=org.json.JSONObject().put("stage",stage))
        fun frame()=whatsAppStatusRoot()?.let(::tikTokSoundFrame)
        fun click(node:TikTokSoundSelection.Node,onIssue:()->Unit={},
            resolve:(TikTokSoundSelection.Frame)->TikTokSoundSelection.Node?):Boolean {
            if(!allowed())return false
            val root=whatsAppStatusRoot() ?: return false
            val live=tikTokSoundFrame(root) ?: return false
            if(resolve(live)!=node || root.windowId!=node.windowId)return false
            var found:AccessibilityNodeInfo?=root
            for(index in node.path.split('/').drop(1))found=found?.getChild(index.toInt())
            val current=found ?: return false
            return current.refresh() && current.windowId==node.windowId && current.isVisibleToUser &&
                current.isEnabled && current.isClickable && current.viewIdResourceName==node.id &&
                current.contentDescription?.toString().orEmpty()==node.description &&
                allowed() && run { onIssue();current.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
        }
        fun start(f:TikTokSoundSelection.Frame)=if(GroupStatusComposer.send(f,target,duration)!=null)
            WhatsAppStatusMusic.open(f) else null
        val initial=frame() ?: return false
        val open=start(initial) ?: return false
        if(!click(open,resolve=::start))return false
        log("opened")
        var pick:WhatsAppStatusMusic.Pick?=null
        var confirmed=false
        var lastDone:TikTokSoundSelection.Node?=null
        var staleReads=0
        val end=android.os.SystemClock.elapsedRealtime()+24000L
        try {
            while(allowed() && android.os.SystemClock.elapsedRealtime()<end) {
                delay(400)
                val f=frame() ?: continue
                val selected=pick
                if(confirmed) {
                    if(GroupStatusComposer.send(f,target,duration)!=null) {
                        log("returned_to_group_preview")
                        return true
                    }
                } else if(selected==null) {
                    val candidate=WhatsAppStatusMusic.pick(f,seed) ?: continue
                    if(click(candidate.button) { WhatsAppStatusMusic.pick(it,seed)?.takeIf { it==candidate }?.button }) {
                        pick=candidate
                        log("track_selected")
                    }
                } else {
                    val done=WhatsAppStatusMusic.done(f,selected)
                    val stable=WhatsAppStatusMusic.stableDone(lastDone,done)
                    lastDone=done
                    if(stable==null)continue
                    // The native editor can replace its tree while loading the
                    // preview. Re-read only before an action has been issued.
                    var issued=false
                    val accepted=click(stable,{ issued=true }) { WhatsAppStatusMusic.done(it,selected) }
                    if(!accepted) {
                        if(issued || !allowed() || ++staleReads>=4) {
                            log(if(issued)"done_rejected" else "done_unavailable")
                            return false
                        }
                        log("done_tree_changed")
                        lastDone=null
                        continue
                    }
                    confirmed=true
                    log("done_accepted")
                }
            }
            return false
        } finally {
            // Only exit the native music surfaces opened here. Never dismiss a
            // discard prompt, leave a changed recipient or touch an owner draft.
            for(i in 0..1) {
                if(!allowed())break
                val f=frame() ?: break
                if(!WhatsAppStatusMusic.browser(f) && f.nodes.none { f.usable(it) &&
                    it.id=="com.whatsapp:id/music_editor_dialog_container" })break
                if(!globalBack())break
                delay(500)
            }
        }
    }

    @RequiresTransaction(reason = "publish the verified video to one exact group Status audience")
    private suspend fun publishGroupVideo(id:String,target:String,uri:Uri,digest:String,duration:String,
        description:String,caption:String,permitted:()->Boolean,unavailable:()->Unit):Boolean {
        val gallery=GroupStatusGallery(context)
        val clip=GroupStatusGallery.Clip(uri,digest,duration,description)
        fun allowed() = !WhatsAppSessionGuard.held(context) && co.sanaa.agent.core.OwnerPower(context).isOn() &&
            !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() && permitted()
        fun log(stage:String) {
            co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_video",
                fields=org.json.JSONObject().put("stage",stage))
        }
        if(!allowed() || !openWhatsAppGroupStatus(id,target,::allowed,ownerRequested=false,unavailable=unavailable))return false
        fun tile(root:AccessibilityNodeInfo):AccessibilityNodeInfo? {
            if (root.findAccessibilityNodeInfosByText("Add group status").count {
                    it.isVisibleToUser && it.text?.toString()=="Add group status" }!=1)return null
            return root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/media_item_view")
                .distinct().singleOrNull { it.isVisibleToUser && GroupStatusGallery.labelMatches(description,it.contentDescription?.toString().orEmpty()) }
                ?.takeIf { it.isEnabled && it.isClickable && it.windowId==root.windowId }
        }
        groupVideoAttempt=0L
        if(caption.isBlank() || caption.length>700)return false
        var selected=false
        var pages=0
        var albumTried=false
        var pickerWindow:Int?=null
        suspend fun navigate(root:AccessibilityNodeInfo,album:Boolean):Boolean {
            val frame=tikTokSoundFrame(root) ?: return false
            val control=GroupStatusPicker.navigation(frame,description,album) ?: return false
            delay(180)
            val fresh=whatsAppStatusRoot() ?: return false
            val live=tikTokSoundFrame(fresh) ?: return false
            if(live.windowId!=frame.windowId || live.bounds!=frame.bounds || tile(fresh)!=null ||
                GroupStatusPicker.navigation(live,description,album)!=control)return false
            val node=fresh.findAccessibilityNodeInfosByViewId(control.id).distinct()
                .singleOrNull { it.isVisibleToUser } ?: return false
            val b=control.bounds
            if(!node.refresh() || !node.isEnabled || !node.isVisibleToUser || node.windowId!=frame.windowId ||
                Rect().also(node::getBoundsInScreen)!=Rect(b.left,b.top,b.right,b.bottom) || !allowed())return false
            if(!album)return node.isScrollable && node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            if(!node.isClickable || !node.performAction(AccessibilityNodeInfo.ACTION_CLICK))return false
            delay(500)
            val popup=whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: return false
            val videos=GroupStatusPicker.videos(popup) ?: return false
            delay(200)
            val again=whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: return false
            if(popup.windowId!=again.windowId || popup.bounds!=again.bounds ||
                GroupStatusPicker.videos(again)!=videos || !allowed())return false
            val box=videos.bounds
            return tapByPosition((box.left+box.right)/2,(box.top+box.bottom)/2)
        }
        for(i in 0 until 40) {
            if(!allowed())return false
            delay(300)
            val root=whatsAppStatusRoot() ?: continue
            if(pickerWindow==null)pickerWindow=root.windowId
            if(pickerWindow!=root.windowId)continue
            val before=tile(root)
            if(before==null) {
                if(i in setOf(8,21,33)) {
                    val entries=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/media_item_view")
                        .distinct().filter { it.isVisibleToUser }
                    co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_picker",
                        fields=org.json.JSONObject().put("tiles",entries.size)
                            .put("videos",entries.count { it.contentDescription?.toString()?.startsWith("Video,")==true })
                            .put("matches",entries.count { GroupStatusGallery.labelMatches(description,it.contentDescription?.toString().orEmpty()) })
                            .put("send_attempted",false))
                }
                if(i==8 && !albumTried) {
                    albumTried=true
                    if(navigate(root,true))log("videos_album_requested")
                } else if(i in setOf(15,21,27,33) && pages<4) {
                    pages++
                    if(navigate(root,false))log("gallery_page_requested")
                }
                continue
            }
            if(!gallery.current(clip))return false
            val live=whatsAppStatusRoot() ?: return false
            val current=tile(live) ?: continue
            if(root.windowId!=live.windowId || before!=current || !allowed())return false
            if(!current.refresh() || !GroupStatusGallery.labelMatches(description,current.contentDescription?.toString().orEmpty()) ||
                !current.performAction(AccessibilityNodeInfo.ACTION_CLICK))return false
            selected=true
            break
        }
        if(!selected) { log("verified_tile_missing");return false }
        log("verified_tile_selected")
        var previous:TikTokSoundSelection.Node?=null
        var stagedWindow:Int?=null
        var musicApplied=false
        for(i in 0 until 24) {
            delay(300)
            if(!allowed())return false
            val root=whatsAppStatusRoot() ?: continue
            val frame=tikTokSoundFrame(root) ?: continue
            if(stagedWindow==null) {
                if(GroupStatusComposer.send(frame,target,duration)==null)continue
                if(!musicApplied) {
                    if(!addGroupMusic(target,duration,digest.hashCode(),::allowed)) {
                        log("music_not_bound")
                        return false
                    }
                    musicApplied=true
                    continue
                }
                log("single_group_preview")
                val field=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/caption").distinct()
                    .singleOrNull { it.isVisibleToUser && it.isEditable && it.isEnabled } ?: continue
                if (!field.refresh() || field.windowId!=frame.windowId || !allowed())return false
                if (!field.text.isNullOrEmpty() && !(android.os.Build.VERSION.SDK_INT>=26 && field.isShowingHintText)) {
                    log("caption_not_empty")
                    return false
                }
                if(!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,caption)
                })) { log("caption_input_rejected");return false }
                log("caption_staged")
                stagedWindow=frame.windowId
                continue
            }
            if(frame.windowId!=stagedWindow)return false
            val proof=GroupStatusComposer.send(frame,target,duration,caption)
            if(proof==null || proof!=previous) { previous=proof;continue }
            if(!gallery.current(clip) || !allowed())return false
            val live=whatsAppStatusRoot() ?: return false
            val fresh=tikTokSoundFrame(live) ?: return false
            if(GroupStatusComposer.send(fresh,target,duration,caption)!=proof)return false
            val field=live.findAccessibilityNodeInfosByViewId("com.whatsapp:id/caption").distinct()
                .singleOrNull { it.isVisibleToUser } ?: return false
            if(field.text?.toString()!=caption || (android.os.Build.VERSION.SDK_INT>=26 && field.isShowingHintText))return false
            val button=live.findAccessibilityNodeInfosByViewId(proof.id).distinct()
                .singleOrNull { it.isVisibleToUser } ?: return false
            if(!button.refresh() || !button.isClickable || !button.isEnabled || button.windowId!=proof.windowId ||
                button.contentDescription?.toString()!="Send" || !allowed())return false
            log("single_group_audience_bound")
            // Once Android has received a click request its acknowledgement cannot prove non-delivery.
            groupVideoAttempt=System.currentTimeMillis()
            val accepted=button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            log(if(accepted)"send_accepted" else "send_result_unknown")
            return true
        }
        log("audience_or_video_unavailable")
        return false
    }

    private var groupVideoAttempt=0L
    internal suspend fun verifyGroupVideo(target:String,caption:String,ad:co.sanaa.agent.modules.AmaraAdSpec):co.sanaa.agent.core.VerificationEvidence {
        var opened=false
        var viewerTaps=0
        var lastTap=0L
        var ownerChecked=false
        var returnedAt=0L
        var returnRequested=false
        var listRequested=false
        var phoneReturned=false
        val scan=WhatsAppStatusProof.ChatScan()
        var lastScroll=0L
        var artworkReads=0
        var ageObserved=false
        val reader=LocalScreenText(this)
        var bestMissing="no_viewer"
        var expanded=false
        var reason="no_viewer"
        // Keep only first observations of fixed stages. No group or caption text.
        val seen=mutableSetOf<String>()
        fun observe(stage:String) {
            if(seen.add(stage)) co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_observation",
                fields=org.json.JSONObject().put("stage",stage).put("viewer_opened",opened)
                    .put("elapsed_ms",System.currentTimeMillis()-groupVideoAttempt).put("send_attempted",false))
        }
        val refreshViewer=extraObservation("group_viewer")
        var refreshedAt=0L
        val deadline=android.os.SystemClock.elapsedRealtime()+45000L
        fun allowed()=!WhatsAppSessionGuard.held(context) && android.os.SystemClock.elapsedRealtime()<deadline &&
            co.sanaa.agent.core.OwnerPower(context).isOn() &&
            !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() &&
            co.sanaa.agent.core.PublicationDeviceGate(context).blocker()==null
        fun noDraft(root:AccessibilityNodeInfo):Boolean {
            fun visible(id:String)=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id")
                .distinct().filter { it.isVisibleToUser && it.windowId==root.windowId }
            val entries=visible("entry")
            if(entries.isEmpty())return true
            val entry=entries.singleOrNull() ?: return false
            if(!entry.refresh() || entry.windowId!=root.windowId || !entry.isEditable || !entry.isEnabled)return false
            return WhatsAppStatusProof.emptyChat(entry.text?.toString().orEmpty(),
                android.os.Build.VERSION.SDK_INT>=26 && entry.isShowingHintText,
                visible("voice_note_btn").size,visible("send").isNotEmpty())
        }
        while(android.os.SystemClock.elapsedRealtime()<deadline && allowed()) {
            delay(700)
            if(!allowed())break
            val elapsedNow=android.os.SystemClock.elapsedRealtime()
            // The chat and the viewer can share a stale Android tree. Renew
            // observations while waiting for the owner, timestamp and video.
            if (returnedAt>0L || (viewerTaps>0 || ownerChecked) &&
                (refreshViewer || elapsedNow-refreshedAt>=1500L)) {
                AccessibilityAgentService.instance?.refreshScreenObservation()
                refreshedAt=elapsedNow
            }
            val root=whatsAppStatusRoot()
            if(root==null) { observe("window_unavailable"); continue }
            val frame=tikTokSoundFrame(root) ?: continue
            reason=WhatsAppStatusProof.proof(frame,caption,groupVideoAttempt,System.currentTimeMillis(),target,opened)
            if(reason!="published")observe(reason)
            if(!ageObserved && reason in setOf("wrong_time","needs_video_artwork","published")) {
                ageObserved=true
                val date=frame.visible("com.whatsapp:id/date").singleOrNull()?.text.orEmpty().trim().removeSuffix("•").trim()
                val seconds=WhatsAppStatusProof.videoAge(date)
                co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_age",
                    fields=org.json.JSONObject().put("stage",reason).put("viewer_opened",opened)
                        .put("age_seconds",seconds ?: -1L).put("elapsed_ms",System.currentTimeMillis()-groupVideoAttempt)
                        .put("send_attempted",false))
            }
            if(reason=="needs_video_artwork" && artworkReads<6 && allowed()) {
                bestMissing="artwork_unconfirmed"
                val scene=WhatsAppStatusProof.artworkScene(frame) ?: continue
                artworkReads++
                val lines=kotlinx.coroutines.withTimeoutOrNull(deadline-android.os.SystemClock.elapsedRealtime()) {
                    reader.read("com.whatsapp")
                } ?: break
                val after=whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: continue
                if(!allowed() || after.windowId!=frame.windowId || after.bounds!=frame.bounds ||
                    WhatsAppStatusProof.proof(after,caption,groupVideoAttempt,System.currentTimeMillis(),target,opened)!=reason ||
                    WhatsAppStatusProof.artworkScene(after)!=scene)continue
                val artwork=lines.filter { line -> line.bounds.let {
                    scene.area.contains(TikTokSoundSelection.Bounds(it.left,it.top,it.right,it.bottom))
                } }.sortedBy { it.bounds.top }.map { it.text }
                if(TikTokOwnStorySurface.matchesArtwork(artwork,ad.headline,ad.price,ad.brand)) {
                    co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_receipt",
                        fields=org.json.JSONObject().put("stage","published").put("viewer_opened",opened)
                            .put("proof","fresh_own_group_video_artwork_with_music"))
                    return co.sanaa.agent.core.VerificationEvidence(true,0.95,"com.whatsapp",
                        "fresh_own_group_video_artwork_with_music",System.currentTimeMillis())
                }
            }
            if(bestMissing!="artwork_unconfirmed" && reason in setOf("audience_missing","different_audience","caption_missing","caption_mismatch",
                "wrong_time","date_missing","upload_incomplete"))bestMissing=reason
            if(reason=="published") {
                if(!allowed()) { reason="verification_interrupted"; break }
                co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_receipt",
                    fields=org.json.JSONObject().put("stage","published").put("viewer_opened",opened))
                return co.sanaa.agent.core.VerificationEvidence(true,0.95,"com.whatsapp","published",System.currentTimeMillis())
            }
            if(reason=="caption_mismatch" && !expanded && allowed()) {
                expanded=expandOwnStatusCaption(caption,groupVideoAttempt,target,opened,::allowed)
                continue
            }
            val viewerVisible=frame.visible("com.whatsapp:id/status_container").isNotEmpty()
            val recheck=WhatsAppStatusProof.canInspectAgain(viewerTaps,elapsedNow-lastTap,
                System.currentTimeMillis()-groupVideoAttempt,reason,viewerVisible)
            if((viewerTaps==0 || recheck) && reason in setOf("no_viewer","editor") && !viewerVisible) {
                if(!noDraft(root)) {
                    if(bestMissing=="no_viewer")bestMissing="draft_not_excluded"
                    continue
                }
                val control=WhatsAppStatusProof.viewerAction(frame,target)
                if(recheck && control==null)continue
                if(control==null) {
                    val age=System.currentTimeMillis()-groupVideoAttempt
                    val info=WhatsAppStatusProof.info(frame,target)
                    if(!returnRequested && info && age in 5000L..18000L) {
                        val fresh=whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: continue
                        if(frame.windowId!=fresh.windowId || frame.bounds!=fresh.bounds || !WhatsAppStatusProof.info(fresh,target) ||
                            WhatsAppStatusProof.viewerAction(fresh,target)!=null || !allowed())continue
                        returnRequested=true
                        if(globalBack())returnedAt=android.os.SystemClock.elapsedRealtime()
                        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_chat_check",
                            fields=org.json.JSONObject().put("back_accepted",returnedAt!=0L).put("send_attempted",false))
                        continue
                    }
                    if(returnedAt==0L && !returnRequested && age in 3500L..22000L &&
                        WhatsAppStatusProof.directChat(frame,target)) {
                        val live=whatsAppStatusRoot() ?: continue
                        val next=tikTokSoundFrame(live) ?: continue
                        if(frame.windowId!=next.windowId || frame.bounds!=next.bounds ||
                            !noDraft(live) || !WhatsAppStatusProof.directChat(next,target) ||
                            !isExactWhatsAppConversation(target) || !allowed())continue
                        returnedAt=android.os.SystemClock.elapsedRealtime()
                        observe("direct_chat_return")
                        continue
                    }
                    val elapsed=android.os.SystemClock.elapsedRealtime()
                    if(returnedAt>0L && scan.available && age in 7000L..30000L) {
                        val pane=WhatsAppStatusProof.chatsPane(frame,target)
                        if(pane!=null) {
                            observe("chats_pane")
                            // Stay on the exact pane while it settles. Opening Updates
                            // between scrolls would abandon the group lookup.
                            if(!scan.settled(elapsed-returnedAt,elapsed-lastScroll))continue
                            val live=whatsAppStatusRoot() ?: continue
                            val next=tikTokSoundFrame(live) ?: continue
                            if(frame.windowId!=next.windowId || frame.bounds!=next.bounds ||
                                !noDraft(live) || WhatsAppStatusProof.chatsPane(next,target)!=pane ||
                                WhatsAppStatusProof.viewerAction(next,target)!=null)continue
                            val b=pane.bounds
                            val box=Rect(b.left,b.top,b.right,b.bottom)
                            val list=live.findAccessibilityNodeInfosByViewId(pane.id).distinct()
                                .singleOrNull { it.isVisibleToUser && it.windowId==pane.windowId &&
                                    Rect().also(it::getBoundsInScreen)==box } ?: continue
                            if(!list.refresh() || !list.isScrollable || !list.isEnabled ||
                                list.viewIdResourceName!=pane.id || Rect().also(list::getBoundsInScreen)!=box ||
                                !allowed())continue
                            lastScroll=elapsed
                            val backward=scan.backward
                            val moved=list.performAction(if(backward) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                                else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                            scan.moved(moved)
                            co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_list_check",
                                fields=org.json.JSONObject().put("scroll_accepted",moved).put("backward",backward).put("send_attempted",false))
                            continue
                        }
                    }
                    val chat=returnedAt>0L && android.os.SystemClock.elapsedRealtime()-returnedAt>=2500L &&
                        groupHeader(root).trimEnd()==target.trimEnd() && isExactWhatsAppConversation(target)
                    if(chat && !listRequested && age in 8000L..22000L &&
                        WhatsAppStatusProof.canReturnToChats(frame,target)) {
                        val live=whatsAppStatusRoot() ?: continue
                        val fresh=tikTokSoundFrame(live) ?: continue
                        if(frame.windowId!=fresh.windowId || frame.bounds!=fresh.bounds || !noDraft(live) ||
                            !WhatsAppStatusProof.canReturnToChats(fresh,target) || !allowed())continue
                        listRequested=true
                        phoneReturned=globalBack()
                        observe(if(phoneReturned)"phone_back_accepted" else "phone_back_unavailable")
                        continue
                    }
                    // Owner Updates remains a last resort. It must still prove the group audience.
                    if(!ownerChecked && returnedAt>0L && age in 8000L..34000L && allowed()) {
                        val tab=if(phoneReturned) WhatsAppStatusNavigation.phoneUpdatesTab(frame)
                            else WhatsAppStatusNavigation.idleUpdatesTab(frame)
                        if(tab==null)continue
                        ownerChecked=true
                        observe(if(phoneReturned)"phone_updates" else "split_updates")
                        openOwnWhatsAppStatus(groupVideoAttempt,tab,::allowed)
                    }
                    continue
                }
                val fresh=whatsAppStatusRoot() ?: continue
                val check=tikTokSoundFrame(fresh) ?: continue
                if(frame.windowId!=check.windowId || frame.bounds!=check.bounds || !noDraft(fresh) ||
                    WhatsAppStatusProof.viewerAction(check,target)!=control)continue
                val node=fresh.findAccessibilityNodeInfosByViewId(control.id).distinct()
                    .singleOrNull { it.isVisibleToUser && it.windowId==control.windowId &&
                        it.contentDescription?.toString()==control.description } ?: continue
                if(!node.refresh() || Rect().also(node::getBoundsInScreen)!=
                    Rect(control.bounds.left,control.bounds.top,control.bounds.right,control.bounds.bottom) || !node.isEnabled || !node.isClickable || node.viewIdResourceName!=control.id ||
                    node.contentDescription?.toString()!=control.description || !allowed())continue
                viewerTaps++
                lastTap=android.os.SystemClock.elapsedRealtime()
                opened=node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                observe(if(opened)"viewer_action_accepted" else "viewer_action_rejected")
            }
        }
        if(bestMissing!="no_viewer")reason=bestMissing
        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_receipt",
            fields=org.json.JSONObject().put("stage",reason).put("viewer_opened",opened).put("artwork_reads",artworkReads))
        return co.sanaa.agent.core.VerificationEvidence.impossible("Group Status receipt missing ($reason). Do not replay.","com.whatsapp")
    }

    /** Owner handoff only. The group audience appears only after entering the draft. */
    internal suspend fun draftGroupStatus(target: String, message: String, permitted: () -> Boolean): Boolean {
        fun live() = if (permitted() && co.sanaa.agent.core.OwnerPower(context).isOn()) whatsAppStatusRoot() else null
        fun AccessibilityNodeInfo.visible(id: String) = findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id")
            .filter { it.windowId == windowId && it.isVisibleToUser }
        fun editor(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (root.visible("status_composer_layout").size != 1 || root.visible("conversation_contact_name").isNotEmpty() ||
                root.visible("recipients_scroller").isNotEmpty()) return null
            return root.visible("entry").singleOrNull()?.takeIf { it.isEditable && it.isEnabled && it.isFocused }
        }
        if (message.isBlank() || message.length > 700) return false
        val picker = live() ?: return false
        val controls = picker.findAccessibilityNodeInfosByText("Text")
            .filter { it.windowId == picker.windowId && it.isVisibleToUser && it.isEnabled &&
                it.isClickable && it.contentDescription?.toString() == "Text" }
        if (picker.findAccessibilityNodeInfosByText("Add group status").count {
                it.isVisibleToUser && it.text?.toString() == "Add group status" } != 1 ||
            !permitted() || !clickPolicyChecked(picker, controls.singleOrNull() ?: return false)) return false
        repeat(24) {
            delay(250)
            val root = live() ?: return@repeat
            val field = editor(root) ?: return@repeat
            if (!field.isShowingHintText && !field.text.isNullOrEmpty()) return false
            fun replace(value: String, entry: AccessibilityNodeInfo) = entry.performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                })
            if (!permitted() || !replace(message, field)) return false
            // The audience and Send button mount after text entry. Require two
            // stable reads of this same window and never edit a changed draft.
            var bound = false
            var previous: Rect? = null
            for (attempt in 0 until 10) {
                delay(300)
                val fresh = live()?.takeIf { it.windowId == root.windowId } ?: return false
                val current = editor(fresh) ?: return false
                if (current.text?.toString() != message) {
                    if (current.isShowingHintText && previous == null) continue
                    return false
                }
                val titles = fresh.visible("recipients_title").map { it.text.toString() }
                if (titles.isNotEmpty() && !WhatsAppGroupInfoAwait.exactStatusAudience(target, titles)) break
                val recipients = fresh.visible("media_recipients").singleOrNull()
                val send = fresh.visible("send").singleOrNull()?.takeIf { it.isEnabled && it.isClickable &&
                    it.contentDescription?.toString() == "Send" }
                val bounds = send?.let { Rect().also(it::getBoundsInScreen) }
                if (titles.size == 1 && recipients?.visible("recipients_title")?.size == 1 &&
                    bounds != null && !bounds.isEmpty) {
                    if (previous == bounds) { bound = true; break }
                    previous = bounds
                } else previous = null
            }
            if (!bound) {
                val current = live()?.takeIf { it.windowId == root.windowId }?.let(::editor)
                if (current != null && permitted() && current.refresh() && current.text?.toString() == message)
                    replace("", current)
            }
            co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_status_draft",
                fields = org.json.JSONObject().put("audience_verified", bound).put("send_attempted", false))
            return bound
        }
        return false
    }

    private fun statusPreparationFailed(stage:String,expected:String):Boolean {
        val frame=foregroundRoot()?.let(::tikTokSoundFrame)
        val nodes=frame?.nodes.orEmpty()
        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_status_preparation_blocked",fields=org.json.JSONObject()
            .put("stage",stage).put("package",frame?.packageName.orEmpty()).put("window",frame?.windowId ?: -1)
            .put("caption_editor_count",nodes.count {it.id=="com.whatsapp:id/caption" && it.editable})
            .put("editable_count",nodes.count {it.editable}).put("recipient_chips",nodes.count {it.id=="com.whatsapp:id/recipient_chips"})
            .put("exact_caption_visible",nodes.any {it.id=="com.whatsapp:id/caption" && WhatsAppPickerSearch.matches(it.text,expected)})
            .put("composer_bound",frame?.let(WhatsAppMediaStatusFlow::composer)!=null)
            .put("picker_bound",frame?.let(WhatsAppStatusPicker::permitted)==true)
            .put("final_send_attempted",mediaStatusSentAt>0).put("publication_confirmed",false))
        return false
    }

    /** Navigate only to the owner's published Status; never opens the add-Status composer. */
    internal suspend fun openOwnWhatsAppStatus(attemptAt:Long=mediaStatusSentAt,
        expectedTab:TikTokSoundSelection.Node?=null, permitted:()->Boolean={true}): Boolean {
        fun allowed()=permitted() && co.sanaa.agent.core.OwnerPower(context).isOn() &&
            !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()
        fun blocked(stage:String):Boolean {
            val f=whatsAppStatusRoot()?.let(::tikTokSoundFrame)
            val nodes=f?.nodes.orEmpty()
            co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_status_receipt_navigation",fields=org.json.JSONObject()
                .put("stage",stage).put("window_available",f!=null)
                .put("own_tile",f?.let(WhatsAppStatusNavigation::publishedLabel)!=null)
                .put("own_viewer",WhatsAppStatusNavigation.ownViewer(f))
                .put("updates_tab",f?.let(WhatsAppStatusNavigation::updatesTabVisible)==true)
                .put("date_rows",nodes.count {it.id=="com.whatsapp:id/date_time"})
                .put("editable_count",nodes.count {it.visible && it.editable})
                .put("send_attempted",attemptAt>0).put("publication_confirmed",false))
            return false
        }
        if (attemptAt <= 0 || !allowed()) return blocked("owner_or_send_gate")
        if (foregroundPackageName() != "com.whatsapp") return blocked("foreground_unavailable")
        // Verification must leave an unfinished photo preview or discard prompt intact.
        val root = whatsAppStatusRoot() ?: return blocked("root_missing")
        val frame = tikTokSoundFrame(root) ?: return blocked("frame_missing")
        if(WhatsAppStatusNavigation.ownViewer(frame))return true
        val entries = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, entries) { it.isVisibleToUser && it.isEditable && it.viewIdResourceName == "com.whatsapp:id/entry" }
        val inputs = entries.map { WhatsAppMediaStatusFlow.ConversationInput(it.text?.toString().orEmpty(),
            android.os.Build.VERSION.SDK_INT >= 26 && it.isShowingHintText) }
        fun resolveTab(view:TikTokSoundSelection.Frame)=WhatsAppStatusNavigation.idleUpdatesTab(view)
            ?: expectedTab?.let { WhatsAppStatusNavigation.phoneUpdatesTab(view) }
        val tab=resolveTab(frame)
        // Group verification never falls through to generic Home recovery or a label-only click.
        if(expectedTab!=null && (tab!=expectedTab || WhatsAppStatusNavigation.publishedLabel(frame)!=null))
            return blocked("updates_changed")
        if(tab!=null && WhatsAppStatusNavigation.publishedLabel(frame)==null) {
            val live=whatsAppStatusRoot() ?: return false
            val check=tikTokSoundFrame(live) ?: return false
            if(frame.windowId!=check.windowId || frame.bounds!=check.bounds ||
                resolveTab(check)!=tab)return blocked("updates_changed")
            val box=Rect(tab.bounds.left,tab.bounds.top,tab.bounds.right,tab.bounds.bottom)
            // The navigation container has no resource ID on TPS. Resolve
            // the twice-observed path and recheck the label before clicking.
            var button=live
            for(index in tab.path.split('/').drop(1))
                button=button.getChild(index.toInt()) ?: return blocked("updates_target_missing")
            if(!button.refresh() || !button.isVisibleToUser || button.windowId!=tab.windowId ||
                button.packageName?.toString()!="com.whatsapp" || button.viewIdResourceName.orEmpty()!=tab.id ||
                button.className?.toString()!=tab.className ||
                button.findAccessibilityNodeInfosByText("Updates").count { it.isVisibleToUser && it.text?.toString()=="Updates" &&
                    it.viewIdResourceName=="com.whatsapp:id/navigation_bar_item_small_label_view" }!=1 ||
                !button.isClickable || !button.isEnabled || button.isSelected ||
                Rect().also(button::getBoundsInScreen)!=box || !allowed() ||
                !button.performAction(AccessibilityNodeInfo.ACTION_CLICK))return blocked("updates_not_opened")
            for(i in 0 until 10) {
                delay(250)
                if(!allowed())return false
                AccessibilityAgentService.instance?.refreshScreenObservation()
                val next=whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: continue
                if(WhatsAppStatusNavigation.publishedLabel(next)!=null)break
            }
        } else if (WhatsAppMediaStatusFlow.draftOrDiscardVisible(frame, inputs) &&
            WhatsAppStatusNavigation.splitPublishedLabel(frame) == null) return blocked("draft_preserved")
        else if (WhatsAppStatusNavigation.publishedLabel(frame) == null) {
            if (!ensureWhatsAppHome()) return blocked("home_unavailable")
            var current = whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: return false
            if (WhatsAppStatusNavigation.canReopenChats(current)) {
                // Observed HomeActivity can lose its bottom navigation. Reopen it
                // once only from the exact empty Chats surface; no draft or text is touched.
                if (!globalBack()) return false
                delay(400)
                if (!launchPackage("com.whatsapp") || waitForForegroundPackage("com.whatsapp") == null) return false
                for (attempt in 0 until 20) {
                    current = whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: return false
                    if (WhatsAppStatusNavigation.publishedLabel(current) != null || WhatsAppStatusNavigation.updatesTabVisible(current)) break
                    delay(250)
                }
            }
            if (WhatsAppStatusNavigation.publishedLabel(current) == null) {
                if (!clickExactLabel("Updates")) return blocked("updates_unavailable")
                delay(700)
            }
        }
        val liveRoot = whatsAppStatusRoot() ?: return false
        val live = tikTokSoundFrame(liveRoot) ?: return false
        val label = WhatsAppStatusNavigation.publishedLabel(live) ?: return blocked("owner_tile_unavailable")
        val checked=whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: return false
        if(checked.windowId!=live.windowId || checked.bounds!=live.bounds ||
            WhatsAppStatusNavigation.publishedLabel(checked)!=label || !allowed()) return false
        // The lower label is disjoint from New status, unlike the tile centre.
        if (!tapByPosition(label.bounds.left + (label.bounds.right - label.bounds.left) / 2,
            label.bounds.top + (label.bounds.bottom - label.bounds.top) / 2)) return false
        // The tile opens the owner's status list. Only a unique item timestamped
        // to this final Send may be opened; older statuses and overflow controls stay untouched.
        for (attempt in 0 until 20) {
            delay(250)
            if(!allowed())return false
            val status = whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: return false
            if(WhatsAppStatusNavigation.ownViewer(status))return true
            val date = WhatsAppStatusNavigation.recentEntry(status, attemptAt, System.currentTimeMillis()) ?: continue
            val fresh=whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: return false
            if(fresh.windowId!=status.windowId || fresh.bounds!=status.bounds ||
                WhatsAppStatusNavigation.recentEntry(fresh,attemptAt,System.currentTimeMillis())!=date ||
                !allowed()) return false
            return tapByPosition(date.bounds.left + (date.bounds.right - date.bounds.left) / 2,
                date.bounds.top + (date.bounds.bottom - date.bounds.top) / 2)
        }
        return blocked("fresh_owner_entry_unavailable")
    }

    /** Expand only the matching caption's Read more span, never an adjacent URL/control. */
    internal suspend fun expandOwnStatusCaption(caption: String,attempt:Long=mediaStatusSentAt,
        group:String?=null,fromGroupViewer:Boolean=false,permitted:()->Boolean={true}): Boolean {
        val root=whatsAppStatusRoot() ?: return false
        val frame=tikTokSoundFrame(root) ?: return false
        val candidate=WhatsAppStatusCaption.candidate(frame,caption,attempt,System.currentTimeMillis(),group,fromGroupViewer) ?: return false
        val node=root.findAccessibilityNodeInfosByViewId(candidate.id).singleOrNull { it.isVisibleToUser && it.text?.toString()==candidate.text } ?: return false
        fun stillBound():Boolean {
            if(!permitted() || !co.sanaa.agent.core.OwnerPower(context).isOn() ||
                co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive())return false
            val fresh=whatsAppStatusRoot()?.let(::tikTokSoundFrame) ?: return false
            return fresh.windowId==frame.windowId && fresh.bounds==frame.bounds &&
                WhatsAppStatusCaption.candidate(fresh,caption,attempt,System.currentTimeMillis(),group,fromGroupViewer)==candidate
        }
        if(!stillBound())return false
        val text=node.text as? android.text.Spanned
        val span=text?.getSpans(0,text.length,android.text.style.ClickableSpan::class.java)?.singleOrNull {
            text.subSequence(text.getSpanStart(it),text.getSpanEnd(it)).toString().trim().equals("Read more",true)
        }
        if(span!=null) { span.onClick(android.view.View(context)); delay(250); return true }
        if(android.os.Build.VERSION.SDK_INT<26) return false
        val start=candidate.text.lastIndexOf("Read more",ignoreCase=true)
        val request=Bundle().apply {
            putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,start)
            putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,9)
        }
        if(!node.refreshWithExtraData(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY,request)) return false
        val bounds=Rect().also(node::getBoundsInScreen)
        val box=node.extras.getParcelableArray(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY)
            ?.filterIsInstance<android.graphics.RectF>()?.firstOrNull { !it.isEmpty && bounds.contains(it.centerX().toInt(),it.centerY().toInt()) } ?: return false
        if(!stillBound())return false
        val expanded=tapByPosition(box.centerX().toInt(),box.centerY().toInt())
        if(expanded) delay(250)
        return expanded
    }

    /** Read-only proof gate: preview/recipient chooser text is never a published Status. */
    internal fun observeOwnMediaStatus(caption: String): co.sanaa.agent.core.VerificationEvidence {
        val root = whatsAppStatusRoot()
            ?: return co.sanaa.agent.core.VerificationEvidence.impossible("WhatsApp Status surface is unavailable")
        val frame=tikTokSoundFrame(root) ?: return co.sanaa.agent.core.VerificationEvidence.impossible("Status viewer unavailable")
        val proof=WhatsAppStatusProof.proof(frame,caption,mediaStatusSentAt,System.currentTimeMillis())
        return if(proof=="published")co.sanaa.agent.core.VerificationEvidence(true,0.95,"com.whatsapp","published",System.currentTimeMillis())
            else co.sanaa.agent.core.VerificationEvidence.impossible("My Status evidence missing ($proof). Do not replay.","com.whatsapp")
    }

    @RequiresTransaction(reason = "group broadcast send")
    private suspend fun sendToWhatsAppGroup(group: String, message: String): Boolean {
        return sendToWhatsAppContact(group, message)
    }

    @RequiresTransaction(reason = "customer-visible WhatsApp send")
    private suspend fun sendToWhatsAppContact(contact: String, message: String): Boolean {
        if (!openWhatsAppTarget(contact)) return failed("open verified target $contact")
        // Protected-screen fail-closed gate: OTP/biometric/CAPTCHA/login surfaces are
        // never typed into — the send refuses and the owner must act on the phone.
        ProtectedScreenClassifier.classify(snapshot().visibleText)?.let { screen ->
            return failed("protected screen (${screen.kind.name.lowercase()}) requires owner handoff: ${screen.ownerAction}")
        }
        if (!sendInCurrentChatGuarded(message) { isExactWhatsAppConversation(contact) }) return failed("type or send message")
        Log.i(TAG, "WhatsApp send trigger accepted; awaiting target-bound delivery verification")
        return true
    }

    internal fun contextForSalesPilot(): Context = context.applicationContext

    private var whatsAppOriginSession: WhatsAppOriginSession? = null

    /** A matching full thread is still required by the caller and by transaction preflight. */
    internal fun retainsWhatsAppOrigin(identity: String, label: String, inbound: String): Boolean {
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        return root.packageName?.toString() == "com.whatsapp" &&
            whatsAppOriginSession?.matches(identity,label,inbound,root.windowId,
                android.os.SystemClock.elapsedRealtime()) == true &&
            co.sanaa.agent.core.OwnerPower(context).isOn() &&
            !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() &&
            isVerifiedWhatsAppOrigin(label,inbound,expandCollapsed=false)
    }

    internal suspend fun openWhatsAppOrigin(identity: String, label: String, inbound: String): Boolean {
        if (WhatsAppSessionGuard.held(context)) return false
        whatsAppOriginSession = null
        lastWhatsAppNavigationFailure = ""
        // Equal labels and inbound text cannot identify a notification origin.
        // Launch this event's WhatsApp-owned route before accepting the visible UI.
        if(!co.sanaa.agent.modules.WhatsAppOriginRouteRecovery.open(identity,
                attempt={ co.sanaa.agent.modules.WhatsAppConversationRoutes.open(it) },
                listenerBound={ co.sanaa.agent.services.AgentNotificationListenerService.instance!=null },
                requestRebind={ try { android.service.notification.NotificationListenerService.requestRebind(
                    android.content.ComponentName(context,co.sanaa.agent.services.AgentNotificationListenerService::class.java)) }
                    catch(_: SecurityException) { /* Revoked permission is an owner-only setting; never grant it here. */ } },
                settle={ delay(250) })) {
            lastWhatsAppNavigationFailure = co.sanaa.agent.modules.WhatsAppOriginRouteRecovery.UNAVAILABLE
            return false
        }
        lastWhatsAppNavigationFailure = ""
        // ColorOS may keep Amara/Terminal's old nodes after the WhatsApp-owned
        // PendingIntent opened a new window. Refresh observation, never identity.
        AccessibilityAgentService.instance?.refreshScreenObservation()
        val readWindow = WhatsAppOriginRecovery.ReadWindow()
        var expandedAfterRoute=false
        repeat(60) { attempt ->
            if(isVerifiedWhatsAppOrigin(label,inbound,expandCollapsed=!expandedAfterRoute)) {
                val root = AccessibilityAgentService.instance?.rootInActiveWindow
                if (root?.packageName?.toString() == "com.whatsapp") {
                    whatsAppOriginSession = WhatsAppOriginSession(identity,label,inbound,root.windowId,
                        android.os.SystemClock.elapsedRealtime())
                    return true
                }
            }
            if (lastWhatsAppNavigationFailure.startsWith("Full incoming WhatsApp message remains collapsed"))
                expandedAfterRoute=true
            if(attempt in setOf(10,20,30)) {
                AccessibilityAgentService.instance?.refreshScreenObservation()
                AccessibilityAgentService.instance?.rootInActiveWindow?.refresh()
            }
            // A notification can reopen the exact chat at an older scroll position.
            // Read at most three viewports, and still require exact full
            // inbound text before proceeding. Never scroll a different conversation.
            val slot = if (expandedAfterRoute) null else readWindow.slot(attempt) { isExactWhatsAppConversation(label) }
            if(slot != null) {
                // A notification can reopen a much older position. Use only the
                // exact, freshly rechecked WhatsApp jump control; the next loop
                // still has to prove the original incoming row and thread.
                val movedToLatest=WhatsAppOriginRecovery.seek(slot,expandedAfterRoute,
                    permitted={co.sanaa.agent.core.OwnerPower(context).isOn() &&
                        !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()},
                    exact={isExactWhatsAppConversation(label)},
                    jump={jumpToLatestWhatsAppOrigin(label)},scroll={
                        val root=AccessibilityAgentService.instance?.rootInActiveWindow
                        val panels=root?.takeIf { it.packageName?.toString()=="com.whatsapp" }
                            ?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/message_text")
                            ?.filter { it.isVisibleToUser }?.mapNotNull { row ->
                                var parent=row.parent
                                while(parent!=null && !parent.isScrollable) parent=parent.parent
                                parent
                            }?.distinct().orEmpty()
                        // Use only the unique list in this freshly proven routed chat.
                        val exactList=root?.takeIf { it.packageName?.toString()=="com.whatsapp" }
                            ?.findAccessibilityNodeInfosByViewId("android:id/list")
                            ?.filter { it.isVisibleToUser && it.isScrollable }?.singleOrNull()
                        (panels.singleOrNull() ?: exactList)
                            ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)==true
                })
                co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_origin_latest_read",identity,
                    org.json.JSONObject().put("scroll_acknowledged",movedToLatest).put("read_attempt",attempt)
                        .put("dispatch_attempted",false))
            }
            delay(200)
        }
        if (lastWhatsAppNavigationFailure.isBlank())
            lastWhatsAppNavigationFailure = "WhatsApp opened but the exact conversation and incoming message were not visible together"
        // Distinguish header drift from an off-screen/collapsed incoming row in the
        // next unattended audit. Export counts only, never customer names or text.
        val observedRoot = AccessibilityAgentService.instance?.rootInActiveWindow
        val exactHeader = isExactWhatsAppConversation(label)
        val visibleRows = if (observedRoot?.packageName?.toString() == "com.whatsapp")
            WhatsAppOriginRows.ids.flatMap { observedRoot.findAccessibilityNodeInfosByViewId(it) }
                .filter { it.isVisibleToUser } else emptyList()
        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_origin_navigation_failed", identity,
            fields = org.json.JSONObject()
                .put("package", observedRoot?.packageName?.toString().orEmpty())
                .put("exact_header", exactHeader).put("visible_message_rows", visibleRows.size)
                .put("matching_message_rows", visibleRows.count {
                    WhatsAppOriginText.matchesMediaCaption(originBody(it), inbound, isMediaRow(it)) })
                .put("collapsed_matching_rows", visibleRows.count {
                    WhatsAppOriginText.expandableMediaPrefix(originBody(it), inbound, isMediaRow(it)) })
                .put("route_opened", true).put("dispatch_attempted", false))
        return false
    }

    private fun jumpToLatestWhatsAppOrigin(label:String):Boolean {
        val service=AccessibilityAgentService.instance ?: return false
        fun eligible(root:AccessibilityNodeInfo):List<AccessibilityNodeInfo> =
            root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/scroll_bottom").filter { it.isVisibleToUser }
        fun safe(root:AccessibilityNodeInfo,nodes:List<AccessibilityNodeInfo>):Boolean =
            root.packageName?.toString()=="com.whatsapp" && WhatsAppJumpLatestPolicy.allowed(
                isExactWhatsAppConversation(label),co.sanaa.agent.core.OwnerPower(context).isOn(),
                co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive(),nodes.map { node ->
                    WhatsAppJumpLatestPolicy.Control(node.viewIdResourceName.orEmpty(),node.packageName?.toString().orEmpty(),
                        node.contentDescription?.toString().orEmpty(),node.isVisibleToUser,node.isEnabled,node.isClickable)
                })
        val initial=service.rootInActiveWindow ?: return false
        val first=eligible(initial);if(!safe(initial,first)) return false
        val bounds=Rect().also(first.single()::getBoundsInScreen)
        val live=service.rootInActiveWindow ?: return false
        val current=eligible(live);if(initial.windowId!=live.windowId || !safe(live,current)) return false
        if(Rect().also(current.single()::getBoundsInScreen)!=bounds) return false
        return current.single().performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun mediaCaptionRow(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.viewIdResourceName != "com.whatsapp:id/caption") return null
        var parent = node.parent
        val ancestors = mutableListOf<AccessibilityNodeInfo>()
        while (parent != null && ancestors.size < 5) {
            val ancestor = parent ?: break
            ancestors.add(ancestor)
            if (ancestor.viewIdResourceName == "android:id/list") break
            parent = ancestor.parent
        }
        if (!WhatsAppOriginRows.captionAllowed(ancestors.map { it.viewIdResourceName })) return null
        return ancestors.firstOrNull { it.viewIdResourceName.orEmpty() in WhatsAppOriginRows.mediaRows }
    }

    private fun captionInMediaRow(node: AccessibilityNodeInfo): Boolean = mediaCaptionRow(node) != null

    private fun templateMessageRow(node:AccessibilityNodeInfo):AccessibilityNodeInfo? {
        if(node.viewIdResourceName!="com.whatsapp:id/bottom_message")return null
        val ancestors=generateSequence(node.parent) { it.parent }.take(5).toList()
        if(!WhatsAppOriginRows.templateBody(ancestors.map { it.viewIdResourceName }))return null
        return ancestors[2].takeIf { it.isVisibleToUser && it.windowId==node.windowId }
    }

    private fun originBody(node: AccessibilityNodeInfo): String {
        if(node.viewIdResourceName=="com.whatsapp:id/bottom_message" && templateMessageRow(node)==null)return ""
        return WhatsAppOriginRows.body(node.viewIdResourceName, node.text?.toString(),
            node.contentDescription?.toString(),captionInMediaRow(node))
    }

    private fun isMediaRow(node: AccessibilityNodeInfo): Boolean {
        if (captionInMediaRow(node)) return true
        var container = node.parent
        repeat(5) {
            val row = container ?: return false
            if (row.viewIdResourceName == "android:id/list") return false
            if (listOf("com.whatsapp:id/image", "com.whatsapp:id/thumbnail", "com.whatsapp:id/video")
                    .any { id -> row.findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser } }) return true
            if (row.viewIdResourceName == "com.whatsapp:id/conversation_text_row") return false
            container = row.parent
        }
        return false
    }

    internal fun isVerifiedWhatsAppOrigin(label: String, inbound: String, expandCollapsed: Boolean = true): Boolean {
        if(!isExactWhatsAppConversation(label) || inbound.isBlank()) return false
        val root=AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        val rows=WhatsAppOriginRows.ids.flatMap { root.findAccessibilityNodeInfosByViewId(it) }
            .filter { it.isVisibleToUser }
        if (rows.any { message ->
            WhatsAppOriginText.matchesMediaCaption(originBody(message), inbound, isMediaRow(message))
        }) return true
        if (!expandCollapsed) return false
        // Only a unique matching collapsed row may be expanded. The next fresh
        // observation must contain the entire message before a send is allowed.
        val collapsed=rows.filter { WhatsAppOriginText.expandableMediaPrefix(originBody(it), inbound, isMediaRow(it)) }
        if (collapsed.isNotEmpty()) {
            lastWhatsAppNavigationFailure = "Full incoming WhatsApp message remains collapsed; no reply sent"
            val message=collapsed.distinct().singleOrNull() ?: return false
            if(!message.refresh() || message.packageName?.toString()!="com.whatsapp" ||
                message.windowId!=root.windowId || !message.isVisibleToUser || !message.isEnabled ||
                !WhatsAppOriginText.expandableMediaPrefix(originBody(message),inbound,isMediaRow(message)) ||
                !isExactWhatsAppConversation(label) || !co.sanaa.agent.core.OwnerPower(context).isOn() ||
                co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive())return false
            val body=message.text as? android.text.Spanned
            val spans=body?.getSpans(0,body.length,android.text.style.ClickableSpan::class.java).orEmpty()
            val more=spans.singleOrNull { span ->
                body!=null && span !is android.text.style.URLSpan &&
                    WhatsAppOriginRows.expansionRange(body.toString(),body.getSpanStart(span),body.getSpanEnd(span))
            }
            val method=when {
                more!=null -> {
                    // Android binds the clickable span to its originating accessibility row.
                    // Expanding text is never delivery or identity proof. The caller reads again.
                    more.onClick(android.view.View(context))
                    "inline"
                }
                message.actionList.any { it.id==AccessibilityNodeInfo.ACTION_EXPAND } &&
                    message.performAction(AccessibilityNodeInfo.ACTION_EXPAND) -> "expand"
                spans.isEmpty() && message.isClickable && message.performAction(AccessibilityNodeInfo.ACTION_CLICK) -> "row"
                else -> "no_exact_control"
            }
            co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_origin_expansion",
                fields=org.json.JSONObject().put("method",method).put("dispatch_attempted",false))
        }
        return false
    }

    internal fun isManagerCandidate(manager: String, sender: String, senderPhone: String): Boolean {
        val wanted = WhatsAppTargetMatching.phone(manager) ?: return false
        if (WhatsAppTargetMatching.phone(senderPhone) == wanted || WhatsAppTargetMatching.phone(sender) == wanted) return true
        return context.getSharedPreferences("verified_whatsapp_phones", android.content.Context.MODE_PRIVATE)
            .getString(wanted,null)?.let { it == sender } == true
    }

    private data class PhoneChatProof(val phone: String, val title: String, val windowId: Int, val expiresAt: Long)
    private var phoneChatProof: PhoneChatProof? = null
    private var groupChatProof: WhatsAppGroupHeaderProof? = null

    /** Read WhatsApp's contact information; a display name never establishes phone identity. */
    internal suspend fun verifyWhatsAppPhone(phone: String): Boolean {
        phoneChatProof = null
        val wanted = WhatsAppTargetMatching.phone(phone) ?: return false
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        if (root.packageName?.toString() != "com.whatsapp") return false
        val header = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact_name")
            .singleOrNull { it.isVisibleToUser } ?: return false
        val title = header.text?.toString().orEmpty()
        // An unsaved contact exposes its full phone number directly in the chat header.
        if (WhatsAppTargetMatching.phone(title) == wanted && isExactWhatsAppConversation(phone)) return true
        if (!clickViewId("com.whatsapp:id/conversation_contact_name")) return false
        var verified = false
        for (attempt in 0 until 20) {
            delay(250)
            val info = AccessibilityAgentService.instance?.rootInActiveWindow ?: continue
            if (info.packageName?.toString() != "com.whatsapp") break
            verified = WhatsAppPhoneInfo.phoneFieldIds
                .flatMap { info.findAccessibilityNodeInfosByViewId(it) }
                .any { it.isVisibleToUser && WhatsAppTargetMatching.phone(it.text?.toString().orEmpty()) == wanted }
            if (verified) break
            if (attempt in setOf(7, 13) && listOf("com.whatsapp:id/contact_title", "com.whatsapp:id/business_title")
                    .any { info.findAccessibilityNodeInfosByViewId(it).isNotEmpty() }) scrollDown()
        }
        globalBack()
        delay(500)
        if (!verified) { lastWhatsAppNavigationFailure = "WhatsApp contact information did not expose the exact configured phone number"; return false }
        val chat = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        if (chat.packageName?.toString() != "com.whatsapp" ||
            chat.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact_name").none { it.isVisibleToUser && it.text?.toString() == title }) return false
        phoneChatProof = PhoneChatProof(wanted,title,chat.windowId,android.os.SystemClock.elapsedRealtime()+30_000)
        context.getSharedPreferences("verified_whatsapp_phones", android.content.Context.MODE_PRIVATE)
            .edit().putString(wanted,title).apply()
        return isExactWhatsAppConversation(phone)
    }

    /**
     * WG-03: Open a specific group with full identity binding.
     * Carries group ID/package/expected identity through navigation.
     */
    suspend fun openWhatsAppGroup(groupId: String, target: String): Boolean =
        openWhatsAppGroup(groupId, target, ownerRequested = false)

    internal suspend fun openWhatsAppGroup(groupId: String, target: String, ownerRequested: Boolean): Boolean {
        if (WhatsAppSessionGuard.held(context)) return false
        if (groupId.isBlank() || target.isBlank() || !co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        return WhatsAppGroupNavigation.open(
            groupIdHash = co.sanaa.agent.core.ContentHashing.hash(groupId),
            targetPackage = "com.whatsapp",
            expectedName = target,
            exact = { ensureExactWhatsAppConversation(target, requireComposer = false) },
            route = { co.sanaa.agent.modules.WhatsAppConversationRoutes.open(groupId) },
            settle = { delay(250) },
            search = {
                WhatsAppGroupNavigation.recoverSearchSurface(
                    lookup = {
                        // Reload after a failed lookup so the alternate route gets priority.
                        val memory = WhatsAppGroupSearchMemory(context, groupId, target)
                        lastWhatsAppNavigationFailure = ""
                        openWhatsAppTarget(target, searchChats = true, ownerRequested = ownerRequested, memory = memory)
                            .also { verified ->
                                if (verified || searchAllowed(ownerRequested)) memory.finish(verified)
                            }
                    },
                    failure = { lastWhatsAppNavigationFailure },
                    permitted = { searchAllowed(ownerRequested) },
                    settle = { delay(1200); AccessibilityAgentService.instance?.refreshScreenObservation() },
                    exact = { ensureExactWhatsAppConversation(target, requireComposer = false) },
                )
            }
        ) is co.sanaa.agent.actions.WhatsAppNavigationOutcome.NavigationResult.Success
    }

    /**
     * WG-03: Read-only verification of a group conversation.
     * Does NOT imply posting permission — admin-only/read-only groups can be inspected.
     */
    suspend fun verifyGroupReadable(groupId: String, target: String): co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification {
        if (groupId.isBlank() || target.isBlank()) {
            return co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Unreadable(
                co.sanaa.agent.actions.WhatsAppNavigationOutcome.FailureCode.TARGET_MISMATCH,
                "Invalid group identity"
            )
        }
        val root = AccessibilityAgentService.instance?.rootInActiveWindow
            ?: return co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Unreadable(
                co.sanaa.agent.actions.WhatsAppNavigationOutcome.FailureCode.NO_FOREGROUND,
                "No foreground window available"
            )
        if (root.packageName?.toString() != "com.whatsapp") {
            return co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Unreadable(
                co.sanaa.agent.actions.WhatsAppNavigationOutcome.FailureCode.NO_FOREGROUND,
                "WhatsApp is not in foreground"
            )
        }
        if (!ensureExactWhatsAppConversation(target, requireComposer = false)) {
            return co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Unreadable(
                co.sanaa.agent.actions.WhatsAppNavigationOutcome.FailureCode.TARGET_MISMATCH,
                "Title does not match expected group name"
            )
        }
        val checkedRoot = AccessibilityAgentService.instance?.rootInActiveWindow
        val hasComposer = checkedRoot?.packageName?.toString() == "com.whatsapp" &&
            checkedRoot.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
                .any { it.isVisibleToUser && it.isEditable }
        return if (hasComposer) {
            co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Readable(target, hasComposer = true)
        } else {
            co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.ReadOnly(target)
        }
    }

    /**
     * WG-03: Send authorization check — requires fresh permission + exact target.
     * This is the writable/send-authorized check, separate from read verification.
     */
    suspend fun authorizeGroupSend(
        groupId: String,
        target: String,
        checkDirectory: suspend () -> Boolean,
        checkOwnerPermission: suspend () -> Boolean
    ): co.sanaa.agent.actions.WhatsAppNavigationOutcome.SendAuthorization {
        return co.sanaa.agent.actions.WhatsAppGroupNavigation.authorizeSend(
            targetPackage = "com.whatsapp",
            expectedName = target,
            checkDirectory = checkDirectory,
            checkOwnerPermission = checkOwnerPermission,
            checkExactTarget = { isExactWhatsAppConversation(target) }
        )
    }

    override suspend fun openWhatsAppTarget(contact: String): Boolean = openWhatsAppTarget(contact, searchChats = false)

    private suspend fun openWhatsAppTarget(contact: String, searchChats: Boolean, ownerRequested: Boolean = false,
        memory: WhatsAppGroupSearchMemory? = null): Boolean {
        if (WhatsAppSessionGuard.held(context)) return false
        lastWhatsAppNavigationFailure = ""
        if (contact.isBlank()) return false
        if (WhatsAppTargetMatching.phone(contact) != null) {
            phoneChatProof = null
            if (!openWhatsAppChat(contact, "")) return false
            delay(900)
            repeat(30) {
                val root = AccessibilityAgentService.instance?.rootInActiveWindow
                if (root?.packageName?.toString() == "com.whatsapp" &&
                    root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry").any { it.isVisibleToUser && it.isEditable })
                    return verifyWhatsAppPhone(contact)
                delay(250)
            }
            lastWhatsAppNavigationFailure = "WhatsApp did not open the configured phone conversation"
            return false
        }
        phoneChatProof = null
        // Reading and sending commonly happen in the same chat. Do not relaunch
        // WhatsApp and lose its current conversation before testing this fast path.
        if (ensureExactWhatsAppConversation(contact)) return true
        if (!launchPackage("com.whatsapp")) return false
        if (waitForForegroundPackage("com.whatsapp") == null) return failed("wait for WhatsApp foreground")
        if (ensureExactWhatsAppConversation(contact)) return true
        if (!openWhatsAppSearch(searchChats,ownerRequested,memory)) return failed("open Search")
        // ACTION_SET_TEXT may succeed before the old node reflects the new value.
        // Read a fresh tree before deciding that the search input is unavailable.
        val searchQuery = WhatsAppTargetMatching.searchQuery(contact)
        if (!fillWhatsAppSearch(searchQuery, ownerRequested)) return failed("enter contact")
        val searchKeyboard = AccessibilityAgentService.instance?.windows.orEmpty().any {
            it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD &&
                !Rect().also(it::getBoundsInScreen).isEmpty
        }
        if (searchKeyboard) {
            if (!searchAllowed(ownerRequested) || !globalBack())
                return failed("close observed search keyboard")
            delay(300)
            // Closing the keyboard can momentarily remove the accessibility root.
            // Observe the existing query again without another text write.
            if (!WhatsAppPickerSearch.awaitQuery(searchQuery,
                    permitted = { co.sanaa.agent.core.OwnerPower(context).isOn() &&
                        (ownerRequested || !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()) },
                    read = {
                        val current = foregroundRoot()
                        if (current == null || current.packageName?.toString() != "com.whatsapp" || !current.refresh()) null
                        else listOf("com.whatsapp:id/search_input", "com.whatsapp:id/search_view_edit_text",
                            "com.whatsapp:id/search_bar_input","com.whatsapp:id/search_src_text","android:id/search_src_text")
                            .flatMap(current::findAccessibilityNodeInfosByViewId)
                            .singleOrNull { it.isVisibleToUser && it.windowId == current.windowId && it.isEnabled && it.isEditable }
                            ?.text?.toString()
                    },
                    settle = { delay(250); AccessibilityAgentService.instance?.refreshScreenObservation() }))
                return failed("revalidate search after keyboard")
        }
        val queries=if(searchChats)WhatsAppTargetMatching.searchQueries(contact) else listOf(searchQuery)
        val opened=WhatsAppExactSearch.open(queries,
            foreground={ searchAllowed(ownerRequested) },
            // The first query was already written and revalidated above.
            // A transient tree refresh must never write it a third time.
            enter={ it == searchQuery || fillWhatsAppSearch(it, ownerRequested) },
            exact={query -> ensureExactWhatsAppConversation(contact) || clickSearchResult(contact,query, requireBoundQuery = true)},
            confirm={ ensureExactWhatsAppConversation(contact).also { verified ->
                co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_search_selection_confirmed",
                    fields=org.json.JSONObject().put("target_hash",co.sanaa.agent.core.ContentHashing.hash(contact))
                        .put("conversation_verified",verified).put("owner_requested",ownerRequested)
                        .put("publication_attempted",false))
            }},
            settle={delay(250)})
        if (!opened) return failed("open exact contact result")
        repeat(12) {
            if (ensureExactWhatsAppConversation(contact)) return true
            delay(250)
        }
        return failed("verify target and conversation composer")
    }

    internal fun isExactWhatsAppConversation(contact: String): Boolean =
        isExactWhatsAppConversation(contact, requireComposer = true)

    internal fun isExactWhatsAppConversation(contact: String, requireComposer: Boolean): Boolean {
        if (WhatsAppSessionGuard.held(context)) return false
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        if (root.packageName?.toString() != "com.whatsapp") return false
        val composer = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
            .any { it.isVisibleToUser && it.isEditable }
        val title = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact_name")
            .any { it.isVisibleToUser && WhatsAppTargetMatching.matches(it.text?.toString().orEmpty(), contact) }
        val proof = phoneChatProof
        val boundPhone = proof != null && proof.phone == WhatsAppTargetMatching.phone(contact) &&
            proof.windowId == root.windowId && proof.expiresAt > android.os.SystemClock.elapsedRealtime() &&
            root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact_name")
                .any { it.isVisibleToUser && it.text?.toString() == proof.title }
        val boundGroup = groupChatProof?.matches(contact, root.packageName?.toString().orEmpty(),
            root.windowId, groupHeader(root), groupStatus(root), android.os.SystemClock.elapsedRealtime()) == true
        return (!requireComposer || composer) && (title || boundPhone || boundGroup)
    }

    private fun groupHeader(root: AccessibilityNodeInfo): String =
        root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact_name")
            .singleOrNull { it.isVisibleToUser }?.text?.toString().orEmpty()

    private fun groupStatus(root: AccessibilityNodeInfo): String {
        val statuses = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact_status")
            .filter { it.isVisibleToUser }
        if (statuses.isNotEmpty()) return statuses.singleOrNull()?.text?.toString().orEmpty()
        fun nodes(id: String) = root.findAccessibilityNodeInfosByViewId(id).filter { it.isVisibleToUser }
        fun box(node: AccessibilityNodeInfo): WhatsAppGroupHeaderStructure.Box {
            val b = Rect().also(node::getBoundsInScreen)
            return WhatsAppGroupHeaderStructure.Box(node.windowId, b.left, b.top, b.right, b.bottom)
        }
        val holders = nodes("com.whatsapp:id/conversation_contact_status_holder")
        return WhatsAppGroupHeaderStructure.marker(root.packageName?.toString().orEmpty(), root.windowId, box(root),
            nodes("com.whatsapp:id/conversation_contact").filter { it.isClickable && it.isEnabled }.map(::box),
            nodes("com.whatsapp:id/conversation_contact_name").map(::box), holders.map(::box),
            nodes("com.whatsapp:id/entry").any { it.isEditable && it.isEnabled },
            holders.flatMap { collectVisibleLabels(it) }) ?: ""
    }

    /** A shortened toolbar label is only a locator. The group-info title proves the full name. */
    private suspend fun ensureExactWhatsAppConversation(target: String, requireComposer: Boolean = true): Boolean {
        if (WhatsAppSessionGuard.held(context)) return false
        if (isExactWhatsAppConversation(target, requireComposer)) return true
        groupChatProof = null
        val before = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        val title = groupHeader(before)
        val status = groupStatus(before)
        if (before.packageName?.toString() != "com.whatsapp" ||
            !WhatsAppGroupHeaderProof.canInspect(title, target) || status.isBlank() ||
            !co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val header = before.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact")
            .singleOrNull { it.isVisibleToUser && it.isClickable && it.isEnabled } ?: return false
        val bounds = Rect().also(header::getBoundsInScreen)
        val window = Rect().also(before::getBoundsInScreen)
        if (bounds.isEmpty || !window.contains(bounds)) return false
        if (!header.performAction(AccessibilityNodeInfo.ACTION_CLICK) && !tapByPosition(bounds.centerX(), bounds.centerY())) return false
        val observed = WhatsAppGroupInfoAwait.await(read = {
            val info = AccessibilityAgentService.instance?.rootInActiveWindow
            if (info?.packageName?.toString() != "com.whatsapp") WhatsAppGroupInfoAwait.Info(null, false)
            else WhatsAppGroupInfoAwait.Info(
                WhatsAppGroupInfoAwait.uniqueFullName(info.findAccessibilityNodeInfosByViewId("com.whatsapp:id/group_title")
                    .filter { it.isVisibleToUser }.mapNotNull { WhatsAppGroupInfoAwait.titleValue(it.text?.toString(), it.contentDescription?.toString()) }),
                info.findAccessibilityNodeInfosByViewId("com.whatsapp:id/group_details_card_subtitle")
                    .any { it.isVisibleToUser && WhatsAppGroupInfoAwait.isGroupDetails(it.text?.toString().orEmpty()) })
        }, settle = { delay(250) })
        val nativeTitles = AccessibilityAgentService.instance?.rootInActiveWindow
            ?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/group_title").orEmpty()
        val fullName = observed.fullName
        val groupInfo = observed.groupDetails
        co.sanaa.agent.core.EvaluationJournal(context).record("group_header_identity_check", fields = org.json.JSONObject()
            .put("full_title_seen", fullName != null).put("group_details_seen", groupInfo)
            .put("title_nodes", nativeTitles.size).put("visible_title_nodes", nativeTitles.count { it.isVisibleToUser })
            .put("nonempty_title_nodes", nativeTitles.count { !it.text.isNullOrBlank() })
            .put("described_title_nodes", nativeTitles.count { !it.contentDescription.isNullOrBlank() })
            .put("full_title_matches", fullName?.let { WhatsAppTargetMatching.matches(it, target) } == true))
        // Return only from the observed group-info surface, never press Back in an unknown app.
        if (fullName == null) return false
        if (!globalBack()) return false
        var after: AccessibilityNodeInfo? = null
        repeat(20) {
            if (after == null) {
                val returned = AccessibilityAgentService.instance?.rootInActiveWindow
                if (returned?.packageName?.toString() == "com.whatsapp" && groupHeader(returned) == title)
                    after = returned
                else delay(250)
            }
        }
        val returned = after ?: return false
        groupChatProof = WhatsAppGroupHeaderProof.bind(target, fullName!!, groupInfo,
            before.windowId, title, status, returned.packageName?.toString().orEmpty(), returned.windowId,
            groupHeader(returned), groupStatus(returned), android.os.SystemClock.elapsedRealtime())
        co.sanaa.agent.core.EvaluationJournal(context).record("group_header_identity_return", fields = org.json.JSONObject()
            .put("same_window", before.windowId == returned.windowId).put("same_status", status == groupStatus(returned))
            .put("proof_bound", groupChatProof != null))
        return isExactWhatsAppConversation(target, requireComposer)
    }

    suspend fun readWhatsAppConversation(
        target: String,
        maxScrolls: Int = 3,
        inboundMessage: String? = null,
    ): WhatsAppChatContext? {
        if (!openWhatsAppTarget(target)) return null
        return readCurrentWhatsAppConversation(target, maxScrolls, inboundMessage)
    }

    /** Read a notification-routed chat without reopening it through name/phone search. */
    internal suspend fun readWhatsAppOriginConversation(
        target: String,
        inboundMessage: String,
        maxScrolls: Int = 0,
    ): WhatsAppChatContext? {
        if (!isVerifiedWhatsAppOrigin(target, inboundMessage)) return null
        return readCurrentWhatsAppConversation(target, maxScrolls, inboundMessage)
    }

    /** A permitted recovery may read the current chat even if an old incoming
     * moved off screen. It cannot mint the proof used by an original reply. */
    internal suspend fun inspectWhatsAppOriginConversation(identity:String,label:String):WhatsAppChatContext? {
        whatsAppOriginSession=null
        fun allowed()=!WhatsAppSessionGuard.held(context) && co.sanaa.agent.core.OwnerPower(context).isOn() &&
            !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() &&
            co.sanaa.agent.core.PublicationDeviceGate(context).blocker()==null
        return WhatsAppRoutedInspection.read(identity,label,::allowed,
            open={co.sanaa.agent.modules.WhatsAppOriginRouteRecovery.open(identity,
                attempt={co.sanaa.agent.modules.WhatsAppConversationRoutes.open(it)},
                listenerBound={co.sanaa.agent.services.AgentNotificationListenerService.instance!=null},
                requestRebind={},settle={delay(250)})},
            frame={
                AccessibilityAgentService.instance?.refreshScreenObservation()
                foregroundRoot()?.takeIf {it.refresh()}?.let {root ->
                    val editors=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry").filter {it.isVisibleToUser && it.isEditable}
                    val titles=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_contact_name").filter {it.isVisibleToUser}
                    val list=WhatsAppConversationPane.list(root)
                    val atLatest=list!=null && list.actionList.none {it.id==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD} &&
                        root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/scroll_bottom").none {it.isVisibleToUser}
                    WhatsAppRoutedInspection.Frame(root.windowId,root.packageName?.toString().orEmpty(),
                        titles.size==1 && WhatsAppTargetMatching.matches(titles.single().text?.toString().orEmpty(),label) && editors.size==1,
                        editors.any { !WhatsAppStatusProof.emptyChat(it.text?.toString().orEmpty(),it.isShowingHintText,
                            root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/voice_note_btn").count { n -> n.isVisibleToUser },
                            root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send").any { n -> n.isVisibleToUser }) },atLatest)
                }
            },observe={readCurrentWhatsAppConversation(label,0,null)},settle={delay(200)},
            toLatest={jumpToLatestWhatsAppOrigin(label)})
    }

    private suspend fun readCurrentWhatsAppConversation(
        target: String,
        maxScrolls: Int,
        inboundMessage: String?,
    ): WhatsAppChatContext {
        // Notification delivery and screen work are asynchronous. If the owner (or
        // another Amara run) has already answered this exact inbound message, mark
        // the work complete instead of creating a second, stale reply.
        val alreadyAnswered = inboundMessage?.takeIf(String::isNotBlank)?.let { incoming ->
            AccessibilityAgentService.instance?.rootInActiveWindow?.let { root ->
                hasOutgoingReplyAfter(root, incoming)
            }
        } ?: false
        val pages = mutableListOf<List<String>>()
        repeat(maxScrolls.coerceIn(0, 8) + 1) { pass ->
            val page=foregroundRoot()
            // The left pane contains other customers' previews. Never pass it to a reply.
            pages += WhatsAppConversationPane.list(page)?.let(::collectVisibleLabels).orEmpty()
            if (pass < maxScrolls) {
                if (!scrollUp()) return@repeat
                delay(450)
            }
        }
        val all = pages.asReversed().flatten().distinct()
        val lines = all.filterNot(::isWhatsAppChrome)
        val root=foregroundRoot()
        val status=root?.let(::groupStatus).orEmpty().lowercase()
        val group = status.contains("participants") || status.contains("group info") ||
            all.any { it.equals("Group info",true) || it.contains("participants",true) }
        val thread = WhatsAppThreadEvidence.read(root)
        val rows=WhatsAppConversationPane.list(root)?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_text_row").orEmpty()
            .filter { it.isVisibleToUser }.sortedBy { Rect().also(it::getBoundsInScreen).top }
        val last=rows.lastOrNull { row -> row.findAccessibilityNodeInfosByViewId("com.whatsapp:id/message_text").any { it.isVisibleToUser && !it.text.isNullOrBlank() } }
        val lastText=last?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/message_text")?.filter { it.isVisibleToUser }?.singleOrNull()?.text?.toString().orEmpty()
        val outgoing=last?.let { row ->
            val statuses=row.findAccessibilityNodeInfosByViewId("com.whatsapp:id/status").filter {it.isVisibleToUser}
            when {
                statuses.isEmpty() -> false
                deliveryState(statuses.flatMap(::collectVisibleLabels)) in setOf("sent","delivered","read") -> true
                else -> null // Pending/failed outgoing cannot be mistaken for a new incoming.
            }
        }
        val complete=last!=null && lastText.isNotBlank() && !collectVisibleLabels(last).any {it.equals("Read more",true)}
        return WhatsAppChatContext(target, lines, group, deliveryState(all), alreadyAnswered, thread,lastText,outgoing,complete)
    }

    private fun hasOutgoingReplyAfter(root: AccessibilityNodeInfo, incoming: String): Boolean {
        val wanted = normalizeWhatsAppMessage(incoming)
        if (wanted.isBlank()) return false
        val rows = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_text_row")
            .filter { it.isVisibleToUser }
            .sortedBy { row -> Rect().also(row::getBoundsInScreen).top }
        val incomingIndex = rows.indexOfLast { row ->
            row.findAccessibilityNodeInfosByViewId("com.whatsapp:id/message_text").any { node ->
                val observed = normalizeWhatsAppMessage(node.text?.toString().orEmpty())
                observed == wanted || (wanted.length >= 16 && observed.contains(wanted))
            }
        }
        val textBottom=rows.getOrNull(incomingIndex)?.let { Rect().also(it::getBoundsInScreen).bottom }
        // OPPO image and album captions live outside conversation_text_row. A
        // prior owner reply after that exact media row must also suppress Amara.
        val mediaBottom=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/caption")
            .filter { it.isVisibleToUser &&
                WhatsAppOriginText.matchesMediaCaption(originBody(it), incoming, captionInMediaRow(it)) }
            .mapNotNull(::mediaCaptionRow)
            .map { Rect().also(it::getBoundsInScreen).bottom }
            .maxOrNull()
        val templateBottom=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/bottom_message")
            .filter { it.isVisibleToUser && WhatsAppOriginText.matchesMediaCaption(originBody(it),incoming,isMediaRow(it)) }
            .mapNotNull(::templateMessageRow)
            .map { Rect().also(it::getBoundsInScreen).bottom }.maxOrNull()
        val incomingBottom=listOfNotNull(textBottom,mediaBottom,templateBottom).maxOrNull() ?: return false
        // Owner replies can be photos/voice notes, not only conversation_text_row.
        // A later WhatsApp delivery marker in the message list suppresses our send.
        return WhatsAppConversationPane.list(root)
            ?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/status").orEmpty().any {status ->
                val bounds=Rect().also(status::getBoundsInScreen)
                status.isVisibleToUser && bounds.top>=incomingBottom &&
                    deliveryState(collectVisibleLabels(status)) in setOf("sent","delivered","read")
            }
    }

    private fun normalizeWhatsAppMessage(value: String): String = value
        .lowercase()
        .filter(Char::isLetterOrDigit)

    suspend fun readWhatsAppGroupParticipants(group: String, maxScrolls: Int = 8): List<String> {
        if (!openWhatsAppTarget(group)) return emptyList()
        if (!clickViewId("com.whatsapp:id/conversation_contact") && !clickExactLabel(group, "Group info")) return emptyList()
        delay(600)
        val all = linkedSetOf<String>()
        repeat(maxScrolls.coerceIn(1, 12)) {
            all += snapshot().visibleText
            if (!scrollDown()) return@repeat
            delay(350)
        }
        return all.filterNot(::isWhatsAppChrome).filterNot { it == group }.distinct()
    }

    var lastWhatsAppGroupDiscoveryComplete: Boolean = false
        private set
    var lastWhatsAppGroupDiscoveryDuplicates: Set<String> = emptySet()
        private set
    var lastWhatsAppGroupDiscoveryKnownNames: List<String> = emptyList()
        private set

    suspend fun discoverWhatsAppChats(maxScrolls: Int = 8, groupsOnly: Boolean = false, knownGroupNames: Collection<String> = emptyList()): List<String> {
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val limit = maxScrolls.coerceIn(1, if (groupsOnly) WhatsAppKnownGroupNames.MANAGEMENT_PAGES else 15)
        var pagesRead = 0
        if(groupsOnly) {
            lastWhatsAppGroupDiscoveryComplete=false
            lastWhatsAppGroupDiscoveryDuplicates=emptySet()
            lastWhatsAppGroupDiscoveryKnownNames=emptyList()
        }
        if (!launchPackage("com.whatsapp")) return emptyList()
        delay(1_200)
        dismissCommonWhatsAppObstruction()
        if (!ensureWhatsAppHome()) return emptyList()
        clickExactLabel("Chats")
        delay(400)
        val filterId = "com.whatsapp:id/conversations_filter_debug_view_id_groups"
        fun filterState(root: AccessibilityNodeInfo?): Boolean? {
            if (root?.packageName?.toString() != "com.whatsapp") return false
            val chips = root.findAccessibilityNodeInfosByViewId(filterId).filter { it.isVisibleToUser }.distinct()
            if (chips.isEmpty()) return null
            val chip = chips.singleOrNull() ?: return false
            return WhatsAppKnownGroupNames.selected(chip.contentDescription?.toString().orEmpty(), chip.isSelected || chip.isChecked)
        }
        fun groupsSelected() = filterState(foregroundRoot()) == true
        // Scroll the chat rows, not a filter chip strip or another scrollable overlay.
        fun chatList(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if(root?.packageName?.toString()!="com.whatsapp") return null
            val hosts = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversation_list_view_host")
                .filter { it.isVisibleToUser }.distinct()
            val scope = if (hosts.isEmpty()) root else hosts.singleOrNull() ?: return null
            val row = scope.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversations_row_contact_name")
                .firstOrNull { it.isVisibleToUser } ?: scope.findAccessibilityNodeInfosByViewId("com.whatsapp:id/contact_photo")
                .firstOrNull { it.isVisibleToUser } ?: return null
            return generateSequence(row) { it.parent }.take(12).firstOrNull {
                it.isScrollable || it.className?.toString() in setOf("android.widget.ListView", "androidx.recyclerview.widget.RecyclerView")
            }
        }
        // A previous scan may leave the filter strip off screen. Reveal it before selecting a filter.
        suspend fun returnToTop(): Boolean {
            repeat(maxOf(20, limit + 5)) {
                if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
                val list = chatList(foregroundRoot()) ?: return false
                if (!list.isScrollable || list.actionList.none { it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD })
                    return true
                if (!list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return false
                delay(180)
            }
            return false
        }
        val initialTop = returnToTop()
        if (groupsOnly) {
            if (!groupsSelected() && (clickViewId(filterId) || clickExactLabel("Groups filter"))) delay(450)
        } else {
            if (clickViewId("com.whatsapp:id/conversations_filter_debug_view_id_all") || clickExactLabel("All filter"))
                delay(350)
        }
        val topReached = if (groupsOnly) returnToTop() else initialTop
        val firstRoot = foregroundRoot()
        val groupFilterAvailable = groupsOnly && filterState(firstRoot) == true
        val firstList = if (groupFilterAvailable) chatList(firstRoot) else null
        val pages = WhatsAppKnownGroupNames.FilteredPages(groupFilterAvailable && topReached)
        fun sameList(list: AccessibilityNodeInfo?) = firstList != null && list != null &&
            firstList == list && firstList.windowId == list.windowId &&
            list.viewIdResourceName == "android:id/list" && list.className?.toString() == "androidx.recyclerview.widget.RecyclerView"
        var reachedEnd = false
        var sawHiddenFilter = false
        val all = linkedSetOf<String>()
        val duplicates = linkedSetOf<String>()
        val knownNamesSeen = linkedSetOf<String>()
        for (page in 0 until limit) {
            if (!co.sanaa.agent.core.OwnerPower(context).isOn()) break
            dismissCommonWhatsAppObstruction()
            val root = AccessibilityAgentService.instance?.rootInActiveWindow
            if (root?.packageName?.toString() != "com.whatsapp") break
            val photoDescriptions = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/contact_photo")
                .filter { it.isVisibleToUser }
                .map { it.contentDescription?.toString().orEmpty() }
            val groupNames = photoDescriptions.mapNotNull(WhatsAppTargetMatching::fullGroupName)
            // Repeated rows on ONE visible page prove a name collision. Seeing the
            // same group again after scrolling does not prove a second group.
            if (groupsOnly) {
                val list = chatList(root)
                val state = filterState(root)
                if (state == null) sawHiddenFilter = true
                val rows = if (groupFilterAvailable && state != false && list != null) {
                    list.findAccessibilityNodeInfosByViewId("com.whatsapp:id/contact_row_container")
                        .filter { it.isVisibleToUser && it.windowId == list.windowId }.distinct().mapNotNull { row ->
                            fun field(id: String) = row.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id")
                                .singleOrNull { it.isVisibleToUser }
                            val label = field("conversations_row_contact_name")?.text?.toString() ?: return@mapNotNull null
                            val avatar = field("contact_photo")?.contentDescription?.toString() ?: return@mapNotNull null
                            label to avatar
                        }
                } else emptyList()
                pages.page(sameList(list), state, rows)
                val filtered = WhatsAppKnownGroupNames.reviewRows(groupFilterAvailable && state == true, rows)
                knownNamesSeen.addAll(filtered)
                duplicates.addAll(WhatsAppGroupNameRepair.collisionsOnPage(groupNames))
                duplicates.addAll(WhatsAppGroupNameRepair.collisionsOnPage(filtered))
                lastWhatsAppGroupDiscoveryDuplicates=duplicates.toSet()
                // Tablet avatars say only "name picture". They can locate an already
                // saved name, but cannot establish a new group or repair its identity.
                knownNamesSeen.addAll(WhatsAppKnownGroupNames.visible(photoDescriptions, knownGroupNames))
                lastWhatsAppGroupDiscoveryKnownNames=knownNamesSeen.toList()
            }
            // An unavailable Groups filter must not turn personal chats into groups.
            val found = if (groupsOnly) groupNames.toSet() else (
                root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversations_row_contact_name")
                    .filter { it.isVisibleToUser }.mapNotNull { it.text?.toString()?.trim() }
                    .filter { it.isNotBlank() && it != "WhatsApp" && !WhatsAppTargetMatching.isTruncated(it) } + groupNames
                ).toSet()
            all.addAll(found)
            pagesRead = page + 1
            val list=chatList(root) ?: break
            val canScroll=list.isScrollable && list.actionList.any { it.id==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD }
            if (!canScroll) {
                reachedEnd = true
                break
            }
            if (groupsOnly && !WhatsAppKnownGroupNames.canAdvance(pagesRead, limit,
                    android.os.SystemClock.elapsedRealtime() - startedAt)) break
            // A failed advertised scroll is incomplete discovery, not proof of the end.
            if(!list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) break
            delay(300)
        }
        if (groupsOnly && groupFilterAvailable && topReached && co.sanaa.agent.core.OwnerPower(context).isOn()) {
            val returned = !sawHiddenFilter || returnToTop()
            val finalRoot = foregroundRoot()
            val laterPages = pages.confirmed(sameList(chatList(finalRoot)), returned && filterState(finalRoot) == true)
            for (page in laterPages.orEmpty()) {
                knownNamesSeen.addAll(page)
                duplicates.addAll(WhatsAppGroupNameRepair.collisionsOnPage(page))
            }
            lastWhatsAppGroupDiscoveryKnownNames = knownNamesSeen.toList()
            lastWhatsAppGroupDiscoveryDuplicates = duplicates.toSet()
            lastWhatsAppGroupDiscoveryComplete = reachedEnd && laterPages != null &&
                knownNamesSeen.all { known -> all.any { WhatsAppTargetMatching.matches(it, known) } }
            co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_group_scan",
                fields = org.json.JSONObject().put("end_seen", reachedEnd).put("filter_rechecked", laterPages != null)
                    .put("pages_read", pagesRead).put("review_names", knownNamesSeen.size)
                    .put("later_page_rows", laterPages.orEmpty().sumOf { it.size })
                    .put("explicit_groups", all.size).put("complete", lastWhatsAppGroupDiscoveryComplete))
        }
        android.util.Log.i("SanaaA11y", "Discovered ${all.size} WhatsApp ${if (groupsOnly) "groups" else "chats"}")
        return all.toList()
    }

    suspend fun discoverWhatsAppGroups(maxScrolls: Int = 8, knownGroupNames: Collection<String> = emptyList()): List<String> =
        discoverWhatsAppChats(maxScrolls, groupsOnly = true, knownGroupNames = knownGroupNames)

    override fun messageDeliveryState(message: String): String? = observeMessageNodes(message).deliveryState

    var lastWhatsAppPhotoBlocker: String? = null
        private set

    @RequiresTransaction(reason = "attachment dispatch")
    private suspend fun sendWhatsAppAttachment(target: String, uri: Uri, mimeType: String, caption: String = "", canSend: () -> Boolean = { true }): Boolean {
        if (WhatsAppSessionGuard.held(context)) return false
        lastWhatsAppPhotoBlocker = null
        val ownerPower=co.sanaa.agent.core.OwnerPower(context)
        suspend fun stopped(stage: String): Boolean {
            lastWhatsAppPhotoBlocker = stage
            co.sanaa.agent.core.EvaluationJournal(context).record("group_photo_blocked", fields = org.json.JSONObject().put("stage",stage))
            Log.w(TAG, "WhatsApp photo preparation stopped at $stage")
            captureScreenshot("whatsapp_photo_$stage")
            return false
        }
        if (!isAvailable()) return stopped("accessibility")
        fun allowedToImport() = !WhatsAppSessionGuard.held(context) && ownerPower.isOn() && !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() &&
            co.sanaa.agent.core.PublicationDeviceGate(context).blocker() == null
        fun visibly(root:AccessibilityNodeInfo, id:String) =
            root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id").filter { it.isVisibleToUser && it.windowId==root.windowId }
        fun emptyTarget(root:AccessibilityNodeInfo):Boolean {
            if (root.packageName?.toString()!="com.whatsapp" || root.windowId < 0 ||
                listOf("send","media_composer_layout","recipients","contact_picker_layout","search_input").any {
                    visibly(root,it).isNotEmpty() }) return false
            val title=visibly(root,"conversation_contact_name").singleOrNull() ?: return false
            val input=visibly(root,"entry").singleOrNull() ?: return false
            return WhatsAppTargetMatching.matches(title.text?.toString().orEmpty(),target) &&
                input.isEditable && input.isEnabled && WhatsAppComposerDraft.isEmpty(
                    input.text?.toString().orEmpty(), input.isShowingHintText,input.hintText?.toString().orEmpty(),
                    visibly(root,"voice_note_btn").isNotEmpty(), false)
        }
        val original = foregroundRoot()?.let(::emptyTarget) == true
        groupChatProof = null
        fun launchPicker() = runCatching {
            context.startActivity(Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
                clipData = android.content.ClipData.newRawUri("Ad", uri)
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            true
        }.getOrDefault(false)
        if (!allowedToImport() || !canSend() || !launchPicker()) return stopped("launch")
        if (waitForForegroundPackage("com.whatsapp", 10_000) == null) return stopped("foreground")
        val mounted=WhatsAppAttachmentPicker.awaitImport(
            allowed=::allowedToImport,
            observe={
                val root = foregroundRoot()
                when {
                    root == null -> WhatsAppAttachmentPicker.Surface.SETTLING
                    root.packageName?.toString()!="com.whatsapp" -> WhatsAppAttachmentPicker.Surface.STOP
                    visibly(root,"contact_picker_layout").size==1 && visibly(root,"entry").isEmpty() ->
                        WhatsAppAttachmentPicker.Surface.PICKER
                    original && emptyTarget(root) -> WhatsAppAttachmentPicker.Surface.EMPTY_ORIGINAL_CHAT
                    else -> WhatsAppAttachmentPicker.Surface.SETTLING
                }
            },
            reopen={
                val accepted = canSend() && allowedToImport() && foregroundRoot()?.let(::emptyTarget)==true && launchPicker()
                co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_picker_reopen",
                    fields=org.json.JSONObject().put("accepted",accepted).put("recipient_selected",false)
                        .put("send_attempted",false))
                accepted
            }, settle={delay(250)})
        if (!mounted) return stopped("picker_import_unavailable")
        fun pickerSearchField(): AccessibilityNodeInfo? {
            val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return null
            if (root.packageName?.toString() != "com.whatsapp") return null
            if (!allowedToImport() || visibly(root,"entry").isNotEmpty()) return null
            val picker = visibly(root,"contact_picker_layout").singleOrNull() ?: return null
            return visibly(picker,"search_src_text").singleOrNull { it.isEditable && it.isEnabled }
        }
        var selected = false
        for (query in WhatsAppTargetMatching.searchQueries(target)) {
            val searchReady = WhatsAppPickerSearch.enter(query,
                read = { pickerSearchField()?.let { it.text?.toString().orEmpty() } },
                write = { text -> pickerSearchField()?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,
                    Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }) == true },
                open = { allowedToImport() && foregroundRoot()?.let { root ->
                    root.packageName?.toString()=="com.whatsapp" && visibly(root,"contact_picker_layout").size==1 &&
                        visibly(root,"entry").isEmpty()
                } == true && clickExactLabel("Search") },
                settle = { delay(250) })
            if (!searchReady) return stopped("picker_search")
            // The captured OPPO picker kept its keyboard up after a name gesture.
            // Dismiss only an observed input-method window; Back without that proof
            // could leave the picker. Revalidate the app and grant before selecting.
            val keyboardVisible = AccessibilityAgentService.instance?.windows.orEmpty().any {
                it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD &&
                    !Rect().also(it::getBoundsInScreen).isEmpty
            }
            if (keyboardVisible) {
                if (!ownerPower.isOn() || !(canSend() && co.sanaa.agent.core.PublicationDeviceGate(context).blocker() == null) || snapshot().packageName != "com.whatsapp") return stopped("permission_revoked")
                if (!globalBack()) return stopped("picker_keyboard")
                delay(300)
                if (snapshot().packageName != "com.whatsapp" || pickerSearchField() == null) return stopped("picker_search_changed")
            }
            selected = WhatsAppRecipientWait.select(
                permitted = { ownerPower.isOn() && (canSend() && co.sanaa.agent.core.PublicationDeviceGate(context).blocker() == null) && snapshot().packageName == "com.whatsapp" },
                choose = { clickSearchResult(target, query, requireBoundQuery = true) }, settle = { delay(250) },
                attempts = 30, timeBudgetMs = 7_500L)
            if (selected) break
            if (!ownerPower.isOn() || !(canSend() && co.sanaa.agent.core.PublicationDeviceGate(context).blocker() == null) || snapshot().packageName != "com.whatsapp") return stopped("permission_revoked")
        }
        if (!selected) {
            if(!ownerPower.isOn() || !(canSend() && co.sanaa.agent.core.PublicationDeviceGate(context).blocker() == null)) return stopped("permission_revoked")
            val root = AccessibilityAgentService.instance?.rootInActiveWindow
            val noResults = root?.packageName?.toString()=="com.whatsapp" && findFirst(root) {
                it.isVisibleToUser && it.text?.toString()?.startsWith("No results found",true)==true
            } != null
            val exactRows=root?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/contactpicker_row_name")
                ?.count { it.isVisibleToUser && WhatsAppTargetMatching.matches(it.text?.toString().orEmpty(),target) } ?: 0
            co.sanaa.agent.core.EvaluationJournal(context).record("group_picker_readiness",fields=org.json.JSONObject()
                .put("exact_name_rows",exactRows).put("explicit_no_results",noResults))
            return stopped(when {
                noResults -> "recipient_unavailable"
                exactRows>1 -> "recipient_not_unique"
                else -> "recipient_not_loaded"
            })
        }
        delay(400)
        fun permitted() = !WhatsAppSessionGuard.held(context) && ownerPower.isOn() && canSend() &&
            co.sanaa.agent.core.PublicationDeviceGate(context).blocker() == null
        val dispatched = WhatsAppMediaStatusFlow.publish(
            preview = {
                AccessibilityAgentService.instance?.refreshScreenObservation()
                val frame = foregroundRoot()?.takeIf { it.refresh() }?.let(::tikTokSoundFrame)
                WhatsAppMediaStatusFlow.recipientPreview(frame,target,permitted())
            },
            advance = { if (!permitted()) false else {
                val root = whatsAppStatusRoot()
                val frame = root?.let(::tikTokSoundFrame)
                val bound = frame?.let { WhatsAppAttachmentPicker.selected(it, target) }
                if (root == null || bound == null) false else {
                    var button: AccessibilityNodeInfo? = root
                    for (index in bound.path.split('/').drop(1)) button = button?.getChild(index.toInt())
                    if (button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) != true)
                        throw IllegalStateException("Attachment picker transition was not acknowledged; do not repeat")
                    true
                }
            } },
            sendFinal = {
                val ready=awaitWhatsAppFinalComposer(target,::permitted)
                val root=ready?.surface
                val frame=ready?.frame
                val composer=ready?.composer
                if (root == null || frame == null || composer == null || !permitted()) false else {
                    var field: AccessibilityNodeInfo? = root
                    for (index in composer.field.path.split('/').drop(1)) field = field?.getChild(index.toInt())
                    val wrote = composer.field.text == caption || field?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,
                        Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, caption) }) == true
                    delay(350)
                    val currentBinding=if(wrote)awaitWhatsAppFinalComposer(target,::permitted) else null
                    val currentRoot=currentBinding?.surface
                    val current=currentBinding?.frame
                    val bound=currentBinding?.composer
                    if (!wrote || !permitted() || current == null || bound == null ||
                        current.windowId != frame.windowId || current.bounds != frame.bounds || bound.field.text != caption) false else {
                        var send: AccessibilityNodeInfo? = currentRoot
                        for (index in bound.send.path.split('/').drop(1)) send = send?.getChild(index.toInt())
                        if (send?.performAction(AccessibilityNodeInfo.ACTION_CLICK) != true)
                            throw IllegalStateException("Attachment final send was not acknowledged; do not repeat")
                        true
                    }
                }
            },
            settle = { delay(250) },
        )
        if (!dispatched) {
            val frame = whatsAppStatusRoot()?.let(::tikTokSoundFrame)
            co.sanaa.agent.core.EvaluationJournal(context).record("group_photo_composer_unverified", fields = org.json.JSONObject()
                .put("whatsapp_foreground", frame?.packageName == "com.whatsapp")
                .put("recipient_chips", frame?.nodes?.count { it.visible && it.id == "com.whatsapp:id/recipient_chips" } ?: 0)
                .put("media_layout", frame?.nodes?.count { it.visible && it.id == "com.whatsapp:id/media_composer_layout" } ?: 0)
                .put("editable_captions", frame?.nodes?.count { it.visible && it.editable && it.id == "com.whatsapp:id/caption" } ?: 0)
                .put("send_controls", frame?.nodes?.count { it.visible && it.id == "com.whatsapp:id/send" } ?: 0))
            return stopped("recipient_composer_unverified")
        }
        return true
    }

    internal fun extraObservation(code:String):Boolean=runCatching {
        val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
        if(!runtime.config.telemetryOptIn || !runtime.config.configSyncEnabled)return false
        val scope=co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope
        runtime.fleetConversationLearning.extraObservation(scope,runtime.config.backendUrl,code)
    }.getOrDefault(false)

    internal fun readGroupReceipt(target:String,caption:String,start:Long,end:Long):WhatsAppGroupReceipt.Proof? {
        val root=foregroundRoot() ?: return null
        val frame=tikTokSoundFrame(root) ?: return null
        return WhatsAppGroupReceipt.read(frame,target,caption,start,end,System.currentTimeMillis(),
            java.time.ZoneId.systemDefault(),groupChatProof,android.os.SystemClock.elapsedRealtime())
    }

    suspend fun verifyCaptionedPhoto(target: String, caption: String, video: Boolean = false,
        priorAttempt:LongRange?=null): co.sanaa.agent.core.VerificationEvidence {
        // Give the just-sent preview time to return to its exact chat. Relaunching immediately
        // loses the newest outgoing row in busy groups before its delivery marker settles.
        val extraReads=extraObservation("group_receipt")
        for (attempt in 0 until (if(extraReads) 28 else 16)) {
            if(attempt%4==3)AccessibilityAgentService.instance?.refreshScreenObservation()
            // The message composer can disappear while WhatsApp settles an outgoing photo.
            // Read-only verification needs the exact chat, not a send-ready composer.
            if (isExactWhatsAppConversation(target, requireComposer = false)) break
            delay(250)
        }
        if (!isExactWhatsAppConversation(target, requireComposer = false) && !openWhatsAppTarget(target))
            return co.sanaa.agent.core.VerificationEvidence.impossible("Exact photo destination unavailable")
        val wanted = co.sanaa.agent.core.ContentHashing.normalize(caption)
        if (wanted.isBlank()) return co.sanaa.agent.core.VerificationEvidence.impossible("Empty photo caption")
        var photoSeen = false
        var completeCaptionSeen = false
        var delivery: String? = null
        var matchingRowVisible = false
        var markerReveals = 0
        var markerKind = ""
        var markerVisible = false
        var markerBelowViewport = false
        var returnChecked=false
        val started=android.os.SystemClock.elapsedRealtime()
        val budget=WhatsAppReceiptBudget(existing=priorAttempt!=null)
        var previous:WhatsAppGroupReceipt.Proof?=null
        repeat(WhatsAppPhotoReceiptWindow.ATTEMPTS) { attempt ->
            val elapsed=android.os.SystemClock.elapsedRealtime()-started
            if(priorAttempt!=null && elapsed>48_000L)
                return co.sanaa.agent.core.VerificationEvidence.impossible("No complete historical group receipt")
            val hadRow=matchingRowVisible
            matchingRowVisible = false
            // Refresh only the observation; a stale imported-preview tree can
            // outlive the return to this chat on the captured Android 11 device.
            if (attempt % (if(extraReads) 2 else 3) == 0) AccessibilityAgentService.instance?.refreshScreenObservation()
            // A long group header proof expires after 30 seconds; renew that
            // read-only identity proof instead of accepting an unbound conversation.
            if(!co.sanaa.agent.core.OwnerPower(context).isOn() ||
                co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive())
                return co.sanaa.agent.core.VerificationEvidence.impossible("Owner control changed during receipt check")
            if (!isExactWhatsAppConversation(target, requireComposer = false) &&
                budget.renew(elapsed) && !ensureExactWhatsAppConversation(target, requireComposer = false) && !returnChecked &&
                attempt >= 8 && co.sanaa.agent.core.OwnerPower(context).isOn() &&
                !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()) {
                // A receipt search may return to Chats. Reopen once from a clean
                // directory only, never from a composer, dialog, or another chat.
                val live=foregroundRoot()
                if(live!=null && live.packageName?.toString()=="com.whatsapp" &&
                    live.findAccessibilityNodeInfosByViewId(WhatsAppConversationPane.HOST).count { it.isVisibleToUser }==1 &&
                    findFirst(live) { it.isVisibleToUser && (it.isEditable || it.className?.toString()?.endsWith("Dialog")==true ||
                        it.viewIdResourceName in setOf("com.whatsapp:id/send","com.whatsapp:id/media_composer_layout",
                            "com.whatsapp:id/conversation_contact_name","com.whatsapp:id/status_container")) }==null) {
                    returnChecked=true
                    val returned=openWhatsAppTarget(target,searchChats=true)
                    co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_receipt_reopen",
                        fields=org.json.JSONObject().put("exact_conversation",returned).put("resend_attempted",false))
                }
            }
            val bound=isExactWhatsAppConversation(target,requireComposer=false)
            val searchAttempted = budget.locate(elapsed,attempt,hadRow,bound)
            if(searchAttempted) {
                val located=locatePhotoCaptionInChat(target, caption)
                co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_receipt_locator",
                    fields=org.json.JSONObject().put("existing",priorAttempt!=null).put("located",located)
                        .put("elapsed_ms",elapsed).put("resend_attempted",false))
            }
            val root = AccessibilityAgentService.instance?.rootInActiveWindow
            if (root?.packageName?.toString() == "com.whatsapp" &&
                isExactWhatsAppConversation(target, requireComposer = false)) {
                val captions = WhatsAppConversationPane.list(root)?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/caption")
                    .orEmpty().filter { it.isVisibleToUser && !it.isEditable && it.windowId==root.windowId }
                for (node in captions) {
                    val observed = co.sanaa.agent.core.ContentHashing.normalize(node.text?.toString().orEmpty())
                    val truncated = observed.replace(Regex("(?:\\.\\.\\.|…)\\s*Read more\\s*$", RegexOption.IGNORE_CASE), "").trim()
                    val complete = observed == wanted
                    if (!complete && !(truncated != observed && truncated.length >= 80 && wanted.startsWith(truncated))) continue
                    var row = node.parent
                    while (row != null && row.viewIdResourceName != "com.whatsapp:id/main_layout") {
                        if (row.className?.toString() == "android.widget.ListView") { row = null; break }
                        row = row.parent
                    }
                    val container = row ?: continue
                    matchingRowVisible = true
                    completeCaptionSeen = complete
                    val media = findFirst(container) { it.viewIdResourceName in setOf(
                        "com.whatsapp:id/image", "com.whatsapp:id/thumb", "com.whatsapp:id/media_grid") &&
                        it.contentDescription?.toString().orEmpty().contains("photo", true) }
                    val photoRow = container.parent?.viewIdResourceName == "com.whatsapp:id/conversation_row_image"
                    val wrappedImageRow = container.parent?.parent?.viewIdResourceName == "com.whatsapp:id/conversation_row_image" &&
                        container.findAccessibilityNodeInfosByViewId("com.whatsapp:id/image").isNotEmpty()
                    photoSeen = if (video) {
                        val videoRow = "com.whatsapp:id/conversation_row_video"
                        container.parent?.viewIdResourceName == videoRow || container.parent?.parent?.viewIdResourceName == videoRow
                    } else media != null || photoRow || wrappedImageRow
                    val markers = container.findAccessibilityNodeInfosByViewId("com.whatsapp:id/status").distinct()
                    val status = markers.singleOrNull()?.takeIf { it.isVisibleToUser && it.windowId==root.windowId }
                        ?.contentDescription?.toString()?.lowercase()
                    delivery = if (status == "seen") "read" else status?.takeIf { it in setOf("sent", "delivered", "read") }
                    if (photoSeen && completeCaptionSeen && delivery != null &&
                        isExactWhatsAppConversation(target,false) && foregroundRoot()?.windowId==root.windowId) {
                        if(priorAttempt==null)
                            return co.sanaa.agent.core.VerificationEvidence(true, 0.9, "com.whatsapp", delivery!!, System.currentTimeMillis())
                        val receipt=readGroupReceipt(target,caption,priorAttempt.first,priorAttempt.last)
                        if(receipt!=null && previous==receipt)
                            return co.sanaa.agent.core.VerificationEvidence(true,0.95,"com.whatsapp",receipt.status,System.currentTimeMillis())
                        previous=receipt
                    }
                    // Expanding a long caption can push its tick below the list's
                    // clipped viewport. Preserving that row forever cannot reveal
                    // the tick. Move only this exact, complete photo row forward;
                    // the next observation must independently prove all three facts.
                    if (complete && photoSeen && delivery == null) {
                        if (!video && markerReveals == 0 && attempt >= 3 && revealClippedReceipt(target,caption)) {
                            markerReveals++
                            break
                        }
                        val marker=markers.singleOrNull()
                        val list=WhatsAppConversationPane.list(root)?.takeIf { it.isEnabled && it.isScrollable }
                        fun bounds(n:AccessibilityNodeInfo)=Rect().also(n::getBoundsInScreen).let {
                            WhatsAppPhotoReceiptViewport.Bounds(it.left,it.top,it.right,it.bottom) }
                        markerKind=marker?.contentDescription?.toString()?.lowercase(java.util.Locale.ROOT)
                            ?.takeIf { it in setOf("sent","delivered","read","seen","pending","sending","failed","retry") }.orEmpty()
                        markerVisible=marker?.isVisibleToUser==true
                        markerBelowViewport=marker!=null && list!=null &&
                            WhatsAppPhotoReceiptViewport.below(bounds(list),bounds(container),bounds(marker))
                        if(marker!=null && list!=null && WhatsAppPhotoReceiptViewport.reveal(
                                co.sanaa.agent.core.OwnerPower(context).isOn(),co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive(),
                                isExactWhatsAppConversation(target,requireComposer=false),true,photoSeen,
                                captions.count { co.sanaa.agent.core.ContentHashing.normalize(it.text?.toString().orEmpty())==wanted },
                                markerReveals,container.windowId==root.windowId && marker.windowId==root.windowId && list.windowId==root.windowId,
                                list.viewIdResourceName.orEmpty(),list.isScrollable,bounds(list),bounds(container),bounds(marker),markerKind,markerVisible)) {
                            markerReveals++
                            val accepted=list.refresh() && co.sanaa.agent.core.OwnerPower(context).isOn() &&
                                !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() &&
                                isExactWhatsAppConversation(target,requireComposer=false) &&
                                list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                            co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_photo_marker_reveal", fields=org.json.JSONObject()
                                .put("target_hash",co.sanaa.agent.core.ContentHashing.hash(target))
                                .put("caption_hash",co.sanaa.agent.core.ContentHashing.hash(caption))
                                .put("attempt",markerReveals).put("scroll_accepted",accepted).put("resend_attempted",false))
                            break
                        }
                    }
                    if (!complete) {
                        val expand = findFirst(container) { it.isVisibleToUser && it.contentDescription?.toString().equals("Read more", true) }
                        if (expand != null) {
                            val bounds = Rect().also(expand::getBoundsInScreen)
                            if (!bounds.isEmpty) { tapByPosition(bounds.centerX(), bounds.centerY()); delay(300) }
                        } else {
                            // WhatsApp also exposes Read more as an accessibility clickable span,
                            // without a separate node. Activate only that span, never the adjacent URL.
                            val text = node.text as? android.text.Spanned
                            val span = text?.getSpans(0, text.length, android.text.style.ClickableSpan::class.java)
                                ?.singleOrNull { text.subSequence(text.getSpanStart(it), text.getSpanEnd(it)).toString().trim().equals("Read more", true) }
                            if (span != null) {
                                span.onClick(android.view.View(context))
                                delay(300)
                            } else {
                                val start = node.text?.toString()?.lastIndexOf("Read more", ignoreCase = true) ?: -1
                                if (start >= 0) {
                                    val request = Bundle().apply {
                                        putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, start)
                                        putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, 9)
                                    }
                                    if (node.refreshWithExtraData(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, request)) {
                                        val boxes = node.extras.getParcelableArray(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY)
                                            ?.filterIsInstance<android.graphics.RectF>().orEmpty().filter { !it.isEmpty }
                                        val bounds = Rect().also(node::getBoundsInScreen)
                                        boxes.firstOrNull { bounds.contains(it.centerX().toInt(), it.centerY().toInt()) }?.let {
                                            tapByPosition(it.centerX().toInt(), it.centerY().toInt()); delay(300)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // A long caption and its image/status may not fit in one viewport.
                // Accumulate only observations matched to this exact caption row.
                // Preserve the newly outgoing row while its marker settles and re-read
                // any caption expanded above before moving the viewport. History search
                // starts only after these immediate, read-only confirmation attempts.
                if (budget.seekLatest(elapsed,matchingRowVisible || hadRow || completeCaptionSeen)) {
                    val list=WhatsAppConversationPane.list(root)
                    if(list!=null && list.refresh() && list.isScrollable && list.isEnabled && list.windowId==root.windowId &&
                        co.sanaa.agent.core.OwnerPower(context).isOn() && !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() &&
                        isExactWhatsAppConversation(target,false))list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                }
                if (budget.historyScroll(attempt, matchingRowVisible, searchAttempted)) {
                    val list=WhatsAppConversationPane.list(root)
                    if(list!=null && list.isScrollable && co.sanaa.agent.core.OwnerPower(context).isOn() &&
                        !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() &&
                        isExactWhatsAppConversation(target,false))list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                }
            }
            delay(WhatsAppPhotoReceiptWindow.POLL_MS)
        }
        val observed = AccessibilityAgentService.instance?.rootInActiveWindow
        val captions = observed?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/caption").orEmpty()
        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_photo_verification_unproven", fields = org.json.JSONObject()
            .put("observed_package", observed?.packageName?.toString().orEmpty())
            .put("target_hash", co.sanaa.agent.core.ContentHashing.hash(target))
            .put("caption_hash", co.sanaa.agent.core.ContentHashing.hash(caption))
            .put("exact_conversation", isExactWhatsAppConversation(target, requireComposer = false))
            .put("composer_visible", observed?.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
                ?.any { it.isVisibleToUser && it.isEditable } == true)
            .put("visible_caption_count", captions.count { it.isVisibleToUser })
            .put("matching_caption_count", captions.count {
                it.isVisibleToUser && co.sanaa.agent.core.ContentHashing.normalize(it.text?.toString().orEmpty()) == wanted })
            .put("photo_seen", photoSeen).put("complete_caption_seen", completeCaptionSeen)
            .put("marker_kind",markerKind).put("marker_visible",markerVisible)
            .put("marker_below_viewport",markerBelowViewport).put("marker_reveals",markerReveals)
            .put("delivery_marker", delivery.orEmpty()).put("resend_attempted", false))
        return co.sanaa.agent.core.VerificationEvidence.impossible("Photo, complete caption and delivery marker were not proven in the same outgoing row")
    }

    internal suspend fun locatePhotoCaptionInChat(target: String, caption: String): Boolean {
        val query = caption.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.split(Regex("\\s+"))?.take(3)?.joinToString(" ")?.take(48) ?: return false
        fun permitted() = co.sanaa.agent.core.OwnerPower(context).isOn() &&
            !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()
        if (query.length < 12 || !permitted() || !isExactWhatsAppConversation(target, requireComposer = false)) return false
        val chatWindow = foregroundRoot()?.windowId ?: return false
        // Search can fail while WhatsApp mounts the overflow popup. Leave only
        // the exact group menu we just opened, then read the chat again.
        fun popup(): AccessibilityNodeInfo? {
            val root = foregroundRoot()?.takeIf { it.packageName?.toString() == "com.whatsapp" &&
                it.windowId != chatWindow } ?: return null
            val titles = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/title")
                .filter { it.isVisibleToUser && it.windowId == root.windowId }.distinct()
            if (!WhatsAppGroupReceipt.groupMenu(titles.map { it.text.toString() },
                    findFirst(root) { it.isVisibleToUser && it.isEditable } != null)) return null
            return titles.singleOrNull { it.text.toString() == "Search" }?.parent?.parent?.parent
                ?.takeIf { it.windowId == root.windowId && it.className?.toString() == "android.widget.Button" &&
                    it.isVisibleToUser && it.isClickable && it.isEnabled }
        }
        suspend fun leavePopup() {
            val first = popup() ?: return
            delay(180)
            if (permitted() && first == popup() && globalBack()) {
                delay(400)
                co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_receipt_menu_return",
                    fields = org.json.JSONObject().put("exact_conversation", isExactWhatsAppConversation(target, false))
                        .put("resend_attempted", false))
            }
        }
        fun tapControl(label: String): Boolean {
            val current = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
            if (current.packageName?.toString() != "com.whatsapp") return false
            val control = findFirst(current) { it.isVisibleToUser &&
                (it.text?.toString() == label || it.contentDescription?.toString() == label) } ?: return false
            val bounds = Rect().also(control::getBoundsInScreen)
            val window = Rect().also(current::getBoundsInScreen)
            return !bounds.isEmpty && window.contains(bounds) && tapByPosition(bounds.centerX(), bounds.centerY())
        }
        // The tablet can show two overflow menus. Only open a unique control
        // over the selected conversation, never the directory menu.
        val current=foregroundRoot() ?: return false
        val split=current.findAccessibilityNodeInfosByViewId(WhatsAppConversationPane.HOST).any { it.isVisibleToUser }
        if(split) {
            val pane=WhatsAppConversationPane.list(current) ?: return false
            val area=Rect().also(pane::getBoundsInScreen)
            val menu=current.findAccessibilityNodeInfosByViewId("com.whatsapp:id/menuitem_overflow").distinct().singleOrNull {
                val b=Rect().also(it::getBoundsInScreen)
                it.windowId==chatWindow && it.isVisibleToUser && it.isClickable && it.isEnabled &&
                    it.contentDescription?.toString()=="More options" && !b.isEmpty &&
                    b.left>=area.left && b.right<=area.right && b.bottom<=area.top
            } ?: return false
            if(!permitted() || !isExactWhatsAppConversation(target,false) ||
                !menu.performAction(AccessibilityNodeInfo.ACTION_CLICK))return false
        } else if (!permitted() || !tapControl("More options")) return false
        delay(600)
        var menu = popup()
        // The tablet sometimes exposes the popup only after a window refresh.
        for (retry in 0 until 3) {
            if (menu != null || !permitted()) break
            delay(250)
            AccessibilityAgentService.instance?.refreshScreenObservation()
            menu = popup()
        }
        if (!permitted()) return false
        val opened = if (menu == null) !split && tapControl("Search")
            else menu == popup() && menu.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_receipt_menu",
            fields=org.json.JSONObject().put("menu_bound",menu!=null).put("split_pane",split)
                .put("opened",opened).put("resend_attempted",false))
        if (!opened) {
            delay(400)
            leavePopup()
            return false
        }
        var search: AccessibilityNodeInfo? = null
        for (attempt in 0 until 12) {
            delay(250)
            val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
            if (root.packageName?.toString() != "com.whatsapp") return false
            search = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/search_view_edit_text")
                .singleOrNull { it.isVisibleToUser && it.isEditable }
            if (search != null) break
        }
        if (search == null) {
            leavePopup()
            return false
        }
        val editor = search
        if (!permitted() || editor.text?.isNotEmpty() == true && !editor.isShowingHintText) return false
        val arguments = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query) }
        if (!editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) return false
        delay(1500)
        // Hide the keyboard before navigating: its arrival otherwise consumes the first result tap.
        if (!permitted() || foregroundRoot()?.windowId != editor.windowId || !editor.refresh() ||
            !WhatsAppPickerSearch.matches(editor.text?.toString(),query))return false
        if(AccessibilityAgentService.instance?.windows.orEmpty().any {
                it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD &&
                    !Rect().also(it::getBoundsInScreen).isEmpty }) {
            globalBack()
            delay(600)
        }
        fun navigate(id:String, title:String):Boolean {
            if (!permitted()) return false
            val live = foregroundRoot() ?: return false
            if (live.packageName?.toString() != "com.whatsapp" || live.windowId != chatWindow) return false
            val toolbar = live.findAccessibilityNodeInfosByViewId("com.whatsapp:id/search_view_toolbar")
                .singleOrNull { it.isVisibleToUser && it.windowId == chatWindow } ?: return false
            val field = toolbar.findAccessibilityNodeInfosByViewId("com.whatsapp:id/search_view_edit_text")
                .singleOrNull { it.isVisibleToUser && it.isEditable && it.windowId == chatWindow } ?: return false
            if (!WhatsAppPickerSearch.matches(field.text?.toString(),query)) return false
            val control = toolbar.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id")
                .singleOrNull { it.isVisibleToUser && it.isEnabled && it.isClickable &&
                    it.windowId == chatWindow && it.contentDescription?.toString() == title } ?: return false
            return permitted() && control.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        val earlier = navigate("action_search_up","Earlier")
        delay(1200)
        val later = navigate("action_search_down","Later")
        delay(1200)
        // A system Back can just dismiss the keyboard. Leave the observed
        // in-chat search through its own Back button, bound to our query.
        fun exitButton() = foregroundRoot()?.let(::tikTokSoundFrame)?.let {
            WhatsAppReceiptNavigation.back(it, chatWindow, query)
        }
        val exit = exitButton()
        if (exit != null) {
            delay(180)
            val live = foregroundRoot() ?: return false
            if (tikTokSoundFrame(live)?.let { WhatsAppReceiptNavigation.back(it,chatWindow,query) } != exit)
                return false
            val button = live.findAccessibilityNodeInfosByViewId(exit.id).singleOrNull {
                it.refresh() && it.windowId == chatWindow && it.isVisibleToUser && it.isClickable && it.isEnabled &&
                    it.contentDescription?.toString() == "Back" && Rect().also(it::getBoundsInScreen) ==
                    Rect(exit.bounds.left,exit.bounds.top,exit.bounds.right,exit.bounds.bottom)
            } ?: return false
            if (!permitted() || !button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return false
            delay(550)
        } else {
            // Retain the previous exit for other layouts only while our query is present.
            for (attempt in 0..1) {
                val live = foregroundRoot() ?: return false
                if (live.packageName?.toString() != "com.whatsapp" || live.windowId != chatWindow) return false
                val field = live.findAccessibilityNodeInfosByViewId("com.whatsapp:id/search_view_edit_text")
                    .singleOrNull { it.isVisibleToUser && it.isEditable } ?: break
                if (!WhatsAppPickerSearch.matches(field.text?.toString(), query) || !permitted() || !globalBack()) return false
                delay(450)
            }
        }
        val exact = permitted() && ensureExactWhatsAppConversation(target, requireComposer = false)
        if (exact) revealClippedReceipt(target,caption)
        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_receipt_search_return",
            fields=org.json.JSONObject().put("toolbar",exit!=null).put("exact_conversation",exact)
                .put("resend_attempted",false))
        return (earlier || later) && exact
    }

    internal suspend fun revealClippedReceipt(target:String, caption:String):Boolean {
        fun permitted() = co.sanaa.agent.core.OwnerPower(context).isOn() &&
            !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() &&
            isExactWhatsAppConversation(target, requireComposer=false)
        if (!permitted()) return false
        fun clipped(root:AccessibilityNodeInfo) = tikTokSoundFrame(root)?.let {
            WhatsAppReceiptNavigation.clippedList(it,target,caption,groupChatProof,android.os.SystemClock.elapsedRealtime())
        }
        val first = foregroundRoot()?.let(::clipped) ?: return false
        delay(180)
        val current = foregroundRoot() ?: return false
        if (clipped(current) != first) return false
        val list = WhatsAppConversationPane.list(current)?.takeIf {
            it.refresh() && it.isVisibleToUser && it.isEnabled && it.isScrollable && it.windowId == first.windowId
        } ?: return false
        val rect = Rect().also(list::getBoundsInScreen)
        if (rect != Rect(first.bounds.left,first.bounds.top,first.bounds.right,first.bounds.bottom) || !permitted()) return false
        val path = Path().apply {
            moveTo(rect.exactCenterX(),rect.top + rect.height() * .78f)
            lineTo(rect.exactCenterX(),rect.top + rect.height() * .57f)
        }
        val accepted = AccessibilityAgentService.instance?.dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path,0,650)).build(),null,null) == true
        if (accepted) delay(950)
        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_receipt_scroll",
            fields=org.json.JSONObject().put("accepted",accepted).put("resend_attempted",false))
        return accepted
    }

    private fun recoverWhatsAppSearchControl(role: WhatsAppSearchControl.Role): Boolean {
        fun selected(): Pair<AccessibilityNodeInfo,WhatsAppSearchControl.Control>? {
            val root=foregroundRoot() ?: return null
            val window=Rect().also(root::getBoundsInScreen)
            val id=if(role==WhatsAppSearchControl.Role.NEW_CHAT) "com.whatsapp:id/fab" else "com.whatsapp:id/menuitem_search"
            val controls=root.findAccessibilityNodeInfosByViewId(id).map { node ->
                val b=Rect().also(node::getBoundsInScreen)
                node to WhatsAppSearchControl.Control(node.viewIdResourceName.orEmpty(),node.contentDescription?.toString().orEmpty(),
                    node.packageName?.toString().orEmpty(),node.windowId,WhatsAppSearchControl.Bounds(b.left,b.top,b.right,b.bottom),
                    node.isVisibleToUser,node.isEnabled,node.isClickable)
            }
            val target=WhatsAppSearchControl.target(root.packageName?.toString().orEmpty(),root.windowId,
                WhatsAppSearchControl.Bounds(window.left,window.top,window.right,window.bottom),
                root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry").any { it.isVisibleToUser },role,controls.map { it.second }) ?: return null
            return controls.singleOrNull { it.second==target }
        }
        if(!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val captured=selected() ?: return false
        if(!captured.first.refresh() || selected()?.second!=captured.second || !co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val b=captured.second.bounds
        val accepted=tapByPosition((b.left+b.right)/2,(b.top+b.bottom)/2)
        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_search_navigation_recovery",fields=org.json.JSONObject()
            .put("role",role.name).put("gesture_accepted",accepted).put("publication_attempted",false))
        return accepted
    }

    private fun searchAllowed(ownerRequested: Boolean) = !WhatsAppSessionGuard.held(context) && snapshot().packageName == "com.whatsapp" &&
        co.sanaa.agent.core.OwnerPower(context).isOn() &&
        (ownerRequested || !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive())

    private suspend fun openWhatsAppSearch(searchChats: Boolean, ownerRequested: Boolean,
        memory: WhatsAppGroupSearchMemory?): Boolean {
        if (!searchAllowed(ownerRequested)) return false
        groupChatProof = null
        if (!searchChats && whatsappPickerReady()) return openWhatsAppPickerSearch { searchAllowed(ownerRequested) }
        if (!ensureWhatsAppHome(ownerRequested)) return false
        if (!searchChats) return openWhatsAppPickerSearch { searchAllowed(ownerRequested) }
        suspend fun attempt(picker: Boolean): Boolean {
            if (!searchAllowed(ownerRequested)) return false
            memory?.attemptedPicker = picker
            if (picker) return openWhatsAppPickerSearch { searchAllowed(ownerRequested) }
            return WhatsAppSearchTransition.open(
                ready = { whatsappSearchSurfaceReady() },
                foreground = { searchAllowed(ownerRequested) },
                click = {
                    clickViewId("com.whatsapp:id/menuitem_search") ||
                        clickViewId("com.whatsapp:id/search_bar_inner_layout") || clickExactLabel("Search")
                },
                settle = { delay(250) },
                recover = {
                    if (restoreWhatsAppHomeSearch(ownerRequested)) {
                        // This is a newly exposed, observed read-only search control.
                        // Never treat a list scroll or click acknowledgement as an editor.
                        whatsappSearchSurfaceReady() || clickRestoredWhatsAppHomeSearch(ownerRequested)
                    } else recoverWhatsAppSearchControl(WhatsAppSearchControl.Role.SEARCH)
                }
            )
        }
        val pickerFirst = memory?.pickerFirst == true
        return WhatsAppSearchTransition.withFallback(
            primary = { attempt(pickerFirst) },
            foreground = { searchAllowed(ownerRequested) },
            fallback = { ensureWhatsAppHome(ownerRequested) && attempt(!pickerFirst) }
        )
    }

    private fun hasWhatsAppChatsHome(root: AccessibilityNodeInfo): Boolean {
        if (root.packageName?.toString() != "com.whatsapp" || root.windowId < 0) return false
        fun visible(id: String) = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id").filter {
            it.isVisibleToUser && it.windowId == root.windowId && it.packageName?.toString() == "com.whatsapp"
        }
        fun newChat(id: String) = visible(id).count { it.isEnabled && it.contentDescription?.toString() == "New chat" }
        val rail = newChat("side_rail_fab")
        return WhatsAppSearchControl.chatsHome(newChat("fab"), rail,
            rail == 1 && visible("nav_rail").size == 1,
            rail == 1 && visible("conversation_list_view_host").size == 1)
    }

    private suspend fun restoreWhatsAppHomeSearch(ownerRequested:Boolean):Boolean {
        fun home(root:AccessibilityNodeInfo):Boolean {
            if(root.packageName?.toString()!="com.whatsapp" || root.windowId<0)return false
            if(listOf("entry","send","contact_picker_layout").any { id ->
                root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id").any {it.isVisibleToUser}
            })return false
            return hasWhatsAppChatsHome(root)
        }
        fun searchVisible(root:AccessibilityNodeInfo)=listOf("menuitem_search","search_bar_inner_layout").any { id ->
            root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id").any {
                it.isVisibleToUser && it.isEnabled && it.windowId==root.windowId
            }
        }
        fun selected():Pair<AccessibilityNodeInfo,WhatsAppHomeSearchRestoration.ChatList>? {
            val root=foregroundRoot() ?: return null
            if(!root.refresh())return null
            val b=Rect().also(root::getBoundsInScreen)
            fun visible(id:String)=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id").any {it.isVisibleToUser}
            val fab=hasWhatsAppChatsHome(root)
            val surface=WhatsAppHomeSearchRestoration.Surface(root.packageName?.toString().orEmpty(),root.windowId,
                WhatsAppSearchControl.Bounds(b.left,b.top,b.right,b.bottom),fab,visible("entry"),visible("send"),visible("contact_picker_layout"))
            val lists=root.findAccessibilityNodeInfosByViewId("android:id/list").map { node ->
                val bounds=Rect().also(node::getBoundsInScreen)
                node to WhatsAppHomeSearchRestoration.ChatList(node.viewIdResourceName.orEmpty(),node.className?.toString().orEmpty(),
                    node.windowId,WhatsAppSearchControl.Bounds(bounds.left,bounds.top,bounds.right,bounds.bottom),
                    node.isVisibleToUser,node.isEnabled,node.isScrollable,
                    node.findAccessibilityNodeInfosByViewId("com.whatsapp:id/contact_photo").any {it.isVisibleToUser && it.windowId==root.windowId})
            }
            val target=WhatsAppHomeSearchRestoration.target(surface,lists.map{it.second}) ?: return null
            return lists.singleOrNull {it.second==target}
        }
        val first=foregroundRoot() ?: return false
        if(!home(first) || searchVisible(first) || whatsappSearchSurfaceReady())return false
        var scrolls=0
        var restored=false
        try {
            // The captured OPPO required sixteen backwards list scrolls. A fixed
            // ceiling prevents navigation from turning into an unbounded scan.
            repeat(20) {
                if(!WhatsAppHomeSearchRestoration.ownerMayRestore(co.sanaa.agent.core.OwnerPower(context).isOn(),
                        co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive(),ownerRequested))return false
                val root=foregroundRoot() ?: return false
                if(!home(root))return false
                if(searchVisible(root)) {restored=scrolls>0;return restored}
                val captured=selected() ?: return false
                if(!captured.first.refresh() || selected()?.second!=captured.second ||
                    !WhatsAppHomeSearchRestoration.ownerMayRestore(co.sanaa.agent.core.OwnerPower(context).isOn(),
                        co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive(),ownerRequested))return false
                if(!captured.first.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD))return false
                scrolls++
                delay(300)
            }
            val root=foregroundRoot() ?: return false
            restored=home(root) && searchVisible(root)
            return restored
        } finally {
            if(scrolls>0)co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_home_search_restored",fields=org.json.JSONObject()
                .put("list_scrolls",scrolls).put("search_observed",restored).put("publication_attempted",false))
        }
    }

    private fun clickRestoredWhatsAppHomeSearch(ownerRequested:Boolean):Boolean {
        val root=foregroundRoot() ?: return false
        if(!root.refresh() || root.packageName?.toString()!="com.whatsapp" ||
            !WhatsAppHomeSearchRestoration.ownerMayRestore(co.sanaa.agent.core.OwnerPower(context).isOn(),
                co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive(),ownerRequested))return false
        if(listOf("entry","send","contact_picker_layout").any { id ->
            root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id").any {it.isVisibleToUser}
        })return false
        if(!hasWhatsAppChatsHome(root))return false
        return clickViewId("com.whatsapp:id/menuitem_search") || clickViewId("com.whatsapp:id/search_bar_inner_layout")
    }

    private fun whatsappPickerReady(): Boolean {
        val root = foregroundRoot() ?: return false
        if (root.packageName?.toString() != "com.whatsapp" || !root.refresh()) return false
        fun hasControl(id: String) = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id").any {
            it.isVisibleToUser && it.isEnabled && it.windowId == root.windowId
        }
        fun visibleControl(id: String) = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id").any {
            it.isVisibleToUser && it.windowId == root.windowId
        }
        val selectorTitle = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/toolbar").any { toolbar ->
            toolbar.isVisibleToUser && toolbar.windowId==root.windowId && collectVisibleLabels(toolbar).any {
                it.trim() in setOf("Select contact","Select contacts")
            }
        }
        // The Search button mounts before the contact rows on the captured OPPO.
        // Waiting for New group can time out on an otherwise usable selector.
        return WhatsAppContactPickerReadiness.ready(WhatsAppContactPickerReadiness.Surface(
            root.packageName?.toString().orEmpty(),root.windowId,hasControl("menuitem_search"),
            hasControl("menuitem_new_group_row"),hasControl("contact_picker_layout"),selectorTitle,
            visibleControl("entry"),visibleControl("send")))
    }

    private suspend fun openWhatsAppPickerSearch(allowed: () -> Boolean = { snapshot().packageName == "com.whatsapp" }): Boolean {
        if(whatsappSearchSurfaceReady()) return true
        val opened=WhatsAppSearchTransition.open(
            ready={ whatsappSearchSurfaceReady() || whatsappPickerReady() },
            foreground=allowed,
            click={ clickExactLabel("New chat") },settle={ delay(250) },
            recover={ recoverWhatsAppSearchControl(WhatsAppSearchControl.Role.NEW_CHAT) })
        if(!opened) return false
        return WhatsAppSearchTransition.open(
            ready={ whatsappSearchSurfaceReady() },foreground=allowed,
            click={ clickViewId("com.whatsapp:id/menuitem_search") || clickExactLabel("Search") },settle={ delay(250) },
            recover={ recoverWhatsAppSearchControl(WhatsAppSearchControl.Role.SEARCH) })
    }

    private fun hasWhatsAppSendOnSearch(root: AccessibilityNodeInfo): Boolean {
        val buttons = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send").filter { it.isVisibleToUser }
        if (buttons.isEmpty()) return false
        val button = buttons.singleOrNull() ?: return true
        if (!button.refresh() || button.windowId != root.windowId ||
            button.text?.toString() !in setOf("Ask","ASK")) return true
        return !WhatsAppSearchToolbar.isSearchAsk(tikTokSoundFrame(root))
    }

    private fun whatsappSearchSurfaceReady(): Boolean {
        val root = foregroundRoot() ?: return false
        if (!root.refresh()) return false
        val editorIds = setOf(
            "com.whatsapp:id/search_input",
            "com.whatsapp:id/search_view_edit_text",
            "com.whatsapp:id/search_bar_input",
            "com.whatsapp:id/search_src_text",
            "android:id/search_src_text",
        )
        val editors = editorIds.flatMap { id -> root.findAccessibilityNodeInfosByViewId(id) }
            .map { node -> WhatsAppSearchSurface.Editor(
                viewId = node.viewIdResourceName.orEmpty(), windowId = node.windowId,
                visible = node.isVisibleToUser, enabled = node.isEnabled, editable = node.isEditable,
            ) }
        val composerVisible = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
            .any { it.isVisibleToUser }
        return WhatsAppSearchSurface.ready(root.packageName?.toString().orEmpty(), root.windowId,
            composerVisible, editors, sendVisible = hasWhatsAppSendOnSearch(root))
    }

    internal suspend fun enterSearchText(
        platform: String, query: String, read: () -> String?, write: () -> Boolean,
        refocusAndWrite: () -> Boolean, matches: (String, String) -> Boolean = VerifiedTextEntry::same,
        observed: (VerifiedTextEntry.Outcome) -> Unit = {},
    ): Boolean {
        val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
        val packageName = if (platform == "whatsapp") "com.whatsapp" else TikTokSoundSelection.PACKAGE
        val version = runCatching { context.packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
        val scope = if (runtime.config.telemetryOptIn && runtime.config.configSyncEnabled)
            runCatching { runtime.currentShopScope() }.getOrNull() else null
        val fastRecovery = scope != null && version != null && runtime.fleetConversationLearning
            .suggestsRefocus(scope, runtime.config.backendUrl, platform, version)
        var refocused = false
        val outcome = VerifiedTextEntry.enter(query, { read() != null }, read, write, {
            refocused = true
            refocusAndWrite()
        }, { delay(250) }, matches, recoveryAfter = if (fastRecovery) 2 else 4)
        observed(outcome)
        if (scope != null && version != null) runCatching {
            val code = if (outcome == VerifiedTextEntry.Outcome.VERIFIED && refocused) "refocused"
                else outcome.name.lowercase(java.util.Locale.ROOT)
            if (runtime.backend.eventOutbox.enqueueSearchObservation(scope, platform, version, code))
                runtime.requestEventSync()
        }
        return outcome == VerifiedTextEntry.Outcome.VERIFIED
    }

    private suspend fun fillWhatsAppSearch(query: String, ownerRequested: Boolean): Boolean {
        var rejected = ""
        var geometryChanged = false
        var rejectedFacts = org.json.JSONObject()
        fun observation(outcome: String) {
            co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_search_text_entry", fields=org.json.JSONObject()
                .put("outcome",outcome).put("rejected",rejected).put("geometry_changed",geometryChanged)
                .put("binding",rejectedFacts)
                .put("publication_attempted",false))
        }
        fun select(root: AccessibilityNodeInfo, id: String? = null): AccessibilityNodeInfo? {
            val fields=mutableListOf<AccessibilityNodeInfo>();collectEditable(root,fields)
            fun bounds(node:AccessibilityNodeInfo)=Rect().also(node::getBoundsInScreen).let {
                WhatsAppSearchControl.Bounds(it.left,it.top,it.right,it.bottom) }
            val candidates=fields.map { node -> node to WhatsAppSearchFieldBinding.Field(
                node.viewIdResourceName.orEmpty(),node.packageName?.toString().orEmpty(),node.windowId,
                bounds(node),node.isVisibleToUser,node.isEnabled,node.isEditable) }
            val viewport=bounds(root)
            val composer=root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry").any { it.isVisibleToUser }
            val send=hasWhatsAppSendOnSearch(root)
            val target=WhatsAppSearchFieldBinding.target(root.packageName?.toString().orEmpty(),root.windowId,viewport,composer,send,
                candidates.map { it.second },id)
            if(target==null) {
                rejected="search_role_or_geometry"
                val active=candidates.map { it.second }.filter { it.visible && it.enabled && it.editable }
                rejectedFacts=org.json.JSONObject().put("active_editors",active.size).put("composer",composer).put("send",send)
                    .put("same_window",active.all { it.window==root.windowId })
                    .put("same_role",id==null || active.all { it.id==id })
                    .put("contained",active.all { viewport.contains(it.bounds) })
                    .put("whatsapp_package",root.packageName?.toString()=="com.whatsapp" && active.all { it.packageName=="com.whatsapp" })
            }
            return candidates.singleOrNull { it.second==target }?.first
        }
        val first=foregroundRoot()
        if(first==null || !first.refresh()) {rejected="initial_root";observation("field_unavailable");return false}
        val captured=select(first)
        if(captured==null) {observation("field_unavailable");return false}
        val window=first.windowId;val id=captured.viewIdResourceName.orEmpty()
        val initialBounds=Rect().also(captured::getBoundsInScreen)
        fun field(): AccessibilityNodeInfo? {
            if(!searchAllowed(ownerRequested)) {rejected="search_unavailable";return null}
            val root=foregroundRoot()
            if(root==null || root.windowId!=window || !root.refresh()) {rejected="root_or_window_changed";return null}
            return select(root,id)?.also { geometryChanged=geometryChanged || Rect().also(it::getBoundsInScreen)!=initialBounds }
        }
        fun set(): Boolean=field()?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,query) })==true
        return enterSearchText("whatsapp", query, { field()?.let { it.text?.toString().orEmpty() } }, ::set,
            { field()?.performAction(AccessibilityNodeInfo.ACTION_FOCUS); set() },
            matches = { a, b -> WhatsAppPickerSearch.matches(a, b) },
            observed = { observation(it.name.lowercase(java.util.Locale.ROOT)) })
    }

    private suspend fun ensureWhatsAppHome(ownerRequested: Boolean = false): Boolean {
        val service = AccessibilityAgentService.instance ?: return false
        repeat(16) {
            if (WhatsAppSessionGuard.held(context) || !co.sanaa.agent.core.OwnerPower(context).isOn() ||
                (!ownerRequested && co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive())) return false
            val observed = service.rootInActiveWindow
            if (observed != null && WhatsAppSessionGuard.blockedOnScreen(context, observed)) return false
            dismissCommonWhatsAppObstruction()
            val root = service.rootInActiveWindow
            if (root?.packageName?.toString() != "com.whatsapp") {
                launchPackage("com.whatsapp")
            } else {
                val home = hasWhatsAppChatsHome(root)
                // Chats can remain mounted under a stale search or recipient overlay.
                // Return to the real home before trying the other lookup route.
                if (home && listOf("entry", "send", "result_list", "contact_picker_layout").none { role ->
                    root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$role").any { it.isVisibleToUser }
                } && !whatsappSearchSurfaceReady()) return true
                // Never back through registration, an unidentified loading page, or another app.
                val knownSurface = listOf("entry", "conversation_contact_name", "contact_picker_layout",
                    "group_title", "status_container", "result_list", "search_input", "search_view_edit_text",
                    "search_bar_input", "search_src_text", "menuitem_search", "fab").any { id ->
                    root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/$id").any { it.isVisibleToUser && it.windowId == root.windowId }
                }
                if (knownSurface && searchAllowed(ownerRequested) && service.rootInActiveWindow?.windowId == root.windowId)
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            }
            delay(400)
        }
        return false
    }

    internal suspend fun recoverSokoHome(pin: String): Boolean = recoverSokoHome { pin }

    internal suspend fun recoverSokoHome(pinProvider: () -> String): Boolean {
        val service = AccessibilityAgentService.instance ?: return false
        var submittedPin = false
        var workspaceRetried = false
        var taskRestarted = false
        var lastRecoveryState = ""
        repeat(40) {
            if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
            val screen = snapshot()
            val recoveryState=TerminalRecoveryObservation.classify(screen.packageName,screen.visibleText)
            if(recoveryState!=lastRecoveryState) {
                lastRecoveryState=recoveryState
                co.sanaa.agent.core.EvaluationJournal(context).record("terminal_home_recovery_observation",
                    fields=org.json.JSONObject().put("screen_class",recoveryState)
                        .put("workspace_retry_attempted",workspaceRetried).put("staff_submit_attempted",submittedPin)
                        .put("screen_hash",co.sanaa.agent.core.ContentHashing.hash(screen.signature))
                        .put("app_version",runCatching { context.packageManager.getPackageInfo(SOKO_PACKAGE,0).versionName }.getOrNull().orEmpty())
                        .put("publication_attempted",false).put("raw_text_retained",false))
            }
            // An account prompt always belongs to the owner. Never navigate
            // through it, retry a workspace or unlock a staff PIN on its behalf.
            if (recoveryState == "account_authentication") return false
            if (screen.packageName != SOKO_PACKAGE) {
                if (!openSokoTerminal()) return false
                delay(700)
                return@repeat
            }
            if (recoveryState == "unclassified_retry" || (workspaceRetried && recoveryState == "workspace_load_retry_available")) {
                if (TerminalWorkspaceRetry.protectsSession(screen.visibleText)) return false
                val now = System.currentTimeMillis()
                val recovery = context.getSharedPreferences("terminal_task_recovery", Context.MODE_PRIVATE)
                if (taskRestarted || now - recovery.getLong("last_restart", 0L) in 0 until 300_000L) return false
                // Start a fresh Terminal activity without pressing an ambiguous retry button.
                if (!recovery.edit().putLong("last_restart", now).commit()) return false
                val accepted = launchPackage(SOKO_PACKAGE, Intent.FLAG_ACTIVITY_CLEAR_TASK)
                co.sanaa.agent.core.EvaluationJournal(context).record("terminal_task_restart",
                    fields=org.json.JSONObject().put("screen_class", recoveryState).put("launch_accepted", accepted))
                if (!accepted) return false
                taskRestarted = true
                delay(1500)
                service.refreshScreenObservation()
                return@repeat
            }
            if (TerminalWorkspaceRetry.eligible(screen.packageName, screen.visibleText, workspaceRetried)) {
                workspaceRetried = true
                if (!clickExactLabel("Try again")) return false
                // The tap is not success. Re-observe through the same bounded home/login checks.
                delay(1_500)
                service.refreshScreenObservation()
                return@repeat
            }
            if (workspaceRetried && screen.visibleText.any { it.trim().equals("Try again", true) }) {
                delay(600)
                service.refreshScreenObservation()
                return@repeat
            }
            // Unknown retry surfaces are evidence, not authorization to click or
            // dismiss a possibly transactional/account error.
            if (screen.contains("Staff Login")) {
                // Remaining on login is not evidence of a bad credential. Never
                // turn a slow response or selector mismatch into repeated guesses.
                if (submittedPin) {
                    // One credential attempt only. Network-backed login may still
                    // be settling after the first screen observation.
                    delay(600)
                    service.refreshScreenObservation()
                    return@repeat
                }
                // Terminal may display the staff lock after its loading frame.
                // Release the saved credential only when this live lock is seen.
                val pin=pinProvider()
                if (pin.isBlank()) return false
                var entered = false
                repeat(4) {
                    if (!entered) {
                        entered = setSokoStaffPin(pin)
                        if (!entered) delay(250)
                    }
                }
                if (!entered) return false
                submittedPin = true
                // Flutter may acknowledge the tap before network-backed login changes
                // the screen. Submit once and use the bounded settling loop; do not
                // equate a four-second unchanged screen with a rejected credential.
                val accepted=clickExactLabel("Sign in") || clickLabel("Sign in")
                Log.i(TAG,"Terminal staff sign-in submitted=$accepted; awaiting verified home")
                if (!accepted) return false
                delay(1_500)
                return@repeat
            }
            // This is the account-authentication screen, not the remembered
            // staff-PIN lock. Never invent a phone number or trigger an OTP.
            if (screen.contains("Enter your phone number") ||
                (screen.contains("We’ll check if you already have an account") && screen.contains("Continue"))) return false
            if (screen.contains("Point of Sale")) return true
            // Terminal can reopen on a previously visited management screen.
            // Use the observed bottom tab to recover the Point of Sale.
            if (TerminalReadNavigation.canReturnToSell(screen.packageName,screen.visibleText)) {
                if (!clickUniqueExactLabel("Sell")) return false
                delay(700)
                return@repeat
            }
            if (screen.contains("SELLER TERMINAL") || screen.contains("Soko24")) {
                delay(600)
                return@repeat
            }
            if(!youtubeMutationAllowed("global_navigation")) return false
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            delay(500)
        }
        return snapshot().contains("Point of Sale")
    }

    private fun sokoAccessFailure(): String {
        val screen = snapshot()
        return when {
            screen.contains("Enter your phone number") ->
                "Soko Terminal is signed out at the account phone-number screen. I need the owner to sign in or explicitly provide the account phone and approve any OTP step; the saved staff PIN cannot unlock this screen."
            screen.contains("Staff Login") ->
                "Soko Terminal remains at Staff Login; sign-in could not be verified. This does not establish that the saved PIN is incorrect. Owner sign-in or a supervised login-screen check is required."
            !isAvailable() ->
                "Phone Accessibility is not enabled or bound, so I cannot inspect Soko Terminal."
            else -> "The Soko Point of Sale screen could not be recovered."
        }
    }

    internal suspend fun scrollUntil(label: String, maxScrolls: Int): Boolean {
        repeat(maxScrolls.coerceIn(1, 10) + 1) { attempt ->
            if (snapshot().contains(label)) return true
            if (attempt < maxScrolls) {
                val moved = scrollDown()
                memory?.recordSelectorOutcome(snapshot().packageName, "scroll_to_$label", "scroll_forward", moved, if (moved) "Scroll accepted" else "No scrollable node")
                if (!moved) return false
                delay(450)
            }
        }
        return false
    }

    internal suspend fun clickAndLearn(appPackage: String, actionName: String, vararg labels: String): Boolean {
        val ordered = labels.distinct().sortedByDescending { memory?.selectorScore(appPackage, actionName, "label:$it") ?: 0 }
        for (label in ordered) {
            val before = snapshot().signature
            val accepted = clickExactLabel(label) || clickLabel(label)
            val changed = accepted && waitForScreenChange(before, 4_000)
            Log.i(TAG, "Adaptive action=$actionName selector=label:$label accepted=$accepted changed=$changed package=${snapshot().packageName}")
            memory?.recordSelectorOutcome(appPackage, actionName, "label:$label", changed, if (changed) "Screen changed" else "Click was not verified")
            if (changed) {
                pause(InteractionKind.TAP_SETTLE)
                return true
            }
        }
        return false
    }

    private fun parseStudioAds(): List<SokoStudioAd> {
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return emptyList()
        val images = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, images) { node ->
            node.className == "android.widget.ImageView" && node.contentDescription?.toString()?.contains("SHOP NOW", true) == true
        }
        return images.mapNotNull { node ->
            val raw = node.contentDescription?.toString()?.trim().orEmpty()
            if (raw.isBlank()) return@mapNotNull null
            val lines = raw.lines().map(String::trim).filter(String::isNotBlank)
            val offerIndex = lines.indexOfFirst { it.contains("offer", true) }
            val product = lines.getOrNull(offerIndex + 1)
                ?: lines.firstOrNull { !it.contains("sale", true) && !it.contains("offer", true) }
                ?: return@mapNotNull null
            val price = lines.firstOrNull { it.contains("/=") || it.matches(Regex(".*\\d[\\d, ]+.*")) }.orEmpty()
            val url = lines.firstOrNull { it.contains("soko24.co", true) }.orEmpty()
            SokoStudioAd(product, price, url, raw)
        }.distinctBy { "${it.productName}|${it.productUrl}" }
    }

    private suspend fun dismissCommonWhatsAppObstruction(): Boolean {
        val screen = snapshot()
        val informational = screen.contains("Set up your secret code") ||
            screen.contains("WhatsApp keeps stopping") || screen.contains("Update WhatsApp")
        if (!informational) return false
        val dismissed = clickLabel("OK", "Not now", "Later")
        if (dismissed) delay(350)
        return dismissed
    }

    private fun clickSearchResult(label: String, query: String = WhatsAppTargetMatching.searchQuery(label),
                                  requireBoundQuery: Boolean = false): Boolean {
        groupChatProof = null
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        // Android's literal substring search misses phone numbers formatted with spaces.
        // Compare all visible labels using the same full-identity matcher as the header.
        if (!WhatsAppSearchScope.selectionAllowed(root.packageName?.toString().orEmpty(),
                root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry").any { it.isVisibleToUser },
                hasWhatsAppSendOnSearch(root))) return false
        val windowBounds = Rect().also(root::getBoundsInScreen)
        fun contained(node: AccessibilityNodeInfo): Boolean = Rect().also(node::getBoundsInScreen).let {
            !it.isEmpty && windowBounds.contains(it)
        }
        val resultPanels = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/result_list")
            .filter { it.isVisibleToUser }
        // Global chat search leaves its underlying home list in the accessibility tree.
        // Scope to the overlay only after fresh query/window proof; malformed overlays
        // must not fall back to the background list. Recipient pickers have no overlay.
        val searchRoot = if (resultPanels.isNotEmpty()) {
            val editors = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/search_input")
                .filter { it.isVisibleToUser }
            val scopeProven=WhatsAppSearchScope.accepts(root.packageName.toString(), root.windowId,
                    query,
                    resultPanels.map { WhatsAppSearchScope.Panel(it.windowId, it.isVisibleToUser, contained(it)) },
                    editors.map { WhatsAppSearchScope.Editor(it.windowId, it.isVisibleToUser, it.isEnabled,
                        it.isEditable, contained(it), it.text?.toString()) },
                    root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry").any { it.isVisibleToUser })
            if(!scopeProven) {
                co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_search_scope_unproven",
                    fields=org.json.JSONObject().put("target_hash",co.sanaa.agent.core.ContentHashing.hash(label))
                        .put("panels",resultPanels.size).put("editors",editors.size)
                        .put("panel_window_matches",resultPanels.all { it.windowId==root.windowId })
                        .put("panel_contained",resultPanels.all(::contained))
                        .put("editor_window_matches",editors.all { it.windowId==root.windowId })
                        .put("editor_contained",editors.all(::contained))
                        .put("editor_enabled",editors.all { it.isEnabled })
                        .put("editor_editable",editors.all { it.isEditable })
                        .put("query_matches",editors.all { WhatsAppPickerSearch.matches(it.text?.toString(),query) })
                        .put("publication_attempted",false))
                return false
            }
            resultPanels.single()
        } else if (requireBoundQuery) {
            // Search can briefly expose the Chats list before mounting results.
            // Only a picker with this exact live query may select outside a panel.
            val layout = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/contact_picker_layout")
                .singleOrNull { it.isVisibleToUser && it.windowId == root.windowId } ?: return false
            val field = layout.findAccessibilityNodeInfosByViewId("com.whatsapp:id/search_src_text")
                .singleOrNull { it.isVisibleToUser && it.isEnabled && it.isEditable && it.windowId == root.windowId }
                ?: return false
            if (!WhatsAppPickerSearch.matches(field.text?.toString(), query)) return false
            layout
        } else root
        val matches = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(searchRoot, matches) { it.isVisibleToUser && it.className != "android.widget.EditText" &&
            (WhatsAppTargetMatching.matches(it.text?.toString().orEmpty(), label) ||
                WhatsAppTargetMatching.matches(it.contentDescription?.toString().orEmpty(), label)) }
        val nameIds=setOf("com.whatsapp:id/contactpicker_row_name","com.whatsapp:id/conversations_row_contact_name")
        val identified=matches.filter { it.viewIdResourceName in nameIds }.ifEmpty {
            // Chat search ellipsizes long names but exposes the complete group name on its icon.
            searchRoot.findAccessibilityNodeInfosByViewId("com.whatsapp:id/contact_photo")
                .filter { it.isVisibleToUser && it.windowId==root.windowId }
                .mapNotNull { icon ->
                    val description=icon.contentDescription?.toString().orEmpty()
                    if(!WhatsAppTargetMatching.searchThumbnailMatches(description,label)) {
                        if(resultPanels.size!=1 || !icon.isEnabled ||
                            icon.parent?.viewIdResourceName!="com.whatsapp:id/contact_selector")return@mapNotNull null
                        val container=icon.parent?.parent ?: return@mapNotNull null
                        if(container.viewIdResourceName!="com.whatsapp:id/contact_row_container" ||
                            !container.isVisibleToUser || container.windowId!=root.windowId ||
                            !container.isEnabled || !contained(container))return@mapNotNull null
                        val title=container.findAccessibilityNodeInfosByViewId("com.whatsapp:id/conversations_row_contact_name")
                            .singleOrNull { it.isVisibleToUser && it.windowId==root.windowId } ?: return@mapNotNull null
                        val box=Rect().also(container::getBoundsInScreen)
                        return@mapNotNull title.takeIf { it.isEnabled && box.contains(Rect().also(it::getBoundsInScreen)) &&
                            box.contains(Rect().also(icon::getBoundsInScreen)) &&
                            WhatsAppTargetMatching.seenStatusRow(description,it.text?.toString().orEmpty(),label) }
                    }
                    var row = icon.parent
                    var found: AccessibilityNodeInfo? = null
                    repeat(6) {
                        if (found == null && row != null && row != searchRoot) {
                            found = nameIds.flatMap { row?.findAccessibilityNodeInfosByViewId(it).orEmpty() }
                                .singleOrNull { it.isVisibleToUser }
                            row = row?.parent
                        }
                    }
                    found
                }
        }
        co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_search_locator",
            fields=org.json.JSONObject().put("target_hash",co.sanaa.agent.core.ContentHashing.hash(label))
                .put("exact_labels",matches.size).put("identified_names",identified.size)
                .put("publication_attempted",false))
        if(identified.isNotEmpty()) {
            // Tap the exact visible name, not a broad ancestor that can consume a click without selecting a row.
            val name=identified.singleOrNull() ?: return false
            val bounds=Rect().also(name::getBoundsInScreen)
            val window=Rect().also(root::getBoundsInScreen)
            if(bounds.isEmpty || !window.contains(bounds)) return false
            if (name.viewIdResourceName == "com.whatsapp:id/contactpicker_row_name") {
                // Only the immediate list item containing one exact picker name is
                // a semantic selection control. Never click a broad list ancestor.
                var item: AccessibilityNodeInfo? = name
                repeat(6) {
                    val candidate = item
                    if (candidate?.parent?.viewIdResourceName == "android:id/list") {
                        val names = candidate.findAccessibilityNodeInfosByViewId("com.whatsapp:id/contactpicker_row_name")
                            .filter { it.isVisibleToUser }
                        val itemBounds = Rect().also(candidate::getBoundsInScreen)
                        if (names.size == 1 && WhatsAppTargetMatching.matches(names[0].text?.toString().orEmpty(), label) &&
                            candidate.windowId == root.windowId && candidate.isVisibleToUser && candidate.isEnabled &&
                            candidate.isClickable && window.contains(itemBounds) && itemBounds.contains(bounds) &&
                            candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                    }
                    item = candidate?.parent
                }
            }
            return tapByPosition(bounds.centerX(),bounds.centerY()).also { accepted ->
                co.sanaa.agent.core.EvaluationJournal(context).record("whatsapp_search_name_tap",
                    fields=org.json.JSONObject().put("target_hash",co.sanaa.agent.core.ContentHashing.hash(label))
                        .put("identified_count",identified.size).put("gesture_accepted",accepted)
                        .put("owner_on",co.sanaa.agent.core.OwnerPower(context).isOn())
                        .put("owner_auth_pending",co.sanaa.agent.core.owner.OwnerActionChallenge.authenticationPending())
                        .put("publication_attempted",false))
            }
        }
        val rows = matches.mapNotNull { node ->
            var clickable: AccessibilityNodeInfo? = node
            while (clickable != null && !clickable.isClickable) clickable = clickable.parent
            clickable
        }.distinct()
        // Multiple labels on one clickable row are one result; separate rows remain ambiguous.
        if (rows.size > 1) return false
        if (rows.singleOrNull()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        // Current WhatsApp's media picker exposes non-clickable RadioButton rows.
        // Tap only a unique exact-name picker label, within the foreground window.
        if (root.packageName?.toString() != "com.whatsapp") return false
        val pickerName = matches.filter { it.viewIdResourceName in setOf(
            "com.whatsapp:id/contactpicker_row_name", "com.whatsapp:id/conversations_row_contact_name") }.singleOrNull() ?: return false
        val bounds = Rect().also(pickerName::getBoundsInScreen)
        val window = Rect().also(root::getBoundsInScreen)
        if (bounds.isEmpty || !window.contains(bounds)) return false
        return tapByPosition(bounds.centerX(), bounds.centerY())
    }

    @RequiresTransaction(reason = "direct listing write")
    private suspend fun updateSokoListing(currentTitle: String, newTitle: String, newDescription: String): Boolean {
        if (!openSokoTerminal()) return false
        delay(1_500)
        if (!clickLabel(currentTitle)) return false
        delay(900)
        if (!clickLabel("Edit", "Edit listing")) return false
        delay(700)
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        val fields = mutableListOf<AccessibilityNodeInfo>()
        collectEditable(root, fields)
        if (fields.size < 2) return false
        fun set(node: AccessibilityNodeInfo, value: String) = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) })
        if (!set(fields[0], newTitle) || !set(fields[1], newDescription)) return false
        return clickLabel("Save", "Update")
    }

    data class SokoEditForm(
        val productName: String,
        val sellingPrice: String,
        val stockQty: String,
        val description: String,
        val rawFields: Map<String, String>,
    )

    override suspend fun openSokoEditForm(productName: String): Boolean {
        if (!openSokoTerminal()) return false
        if (waitForForegroundPackage(SOKO_PACKAGE) == null) return false
        if (!recoverSokoHome("")) return false
        if (!clickAndLearn(SOKO_PACKAGE, "open_more", "More")) return false
        if (!scrollUntil("Products", 8)) return false
        if (!clickAndLearn(SOKO_PACKAGE, "open_products_catalog", "Products")) return false
        pause(InteractionKind.APP_LOAD)
        if (!clickUniqueExactLabel(productName)) return false
        delay(800)
        val hasActions = clickExactLabel("Product actions")
        if (!hasActions) return false
        delay(700)
        if (!clickExactLabel("Preview")) return false
        pause(InteractionKind.APP_LOAD)
        if (!clickExactLabel("Edit")) return false
        pause(InteractionKind.APP_LOAD)
        return snapshot().contains("Edit Product")
    }

    private fun visibleSokoField(label:String): AccessibilityNodeInfo? {
        val root=AccessibilityAgentService.instance?.rootInActiveWindow ?: return null
        if(root.packageName?.toString()!=SOKO_PACKAGE) return null
        val nodes=mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root,nodes) { it.isVisibleToUser }
        val index=SokoFieldBinding.select(nodes.map { node ->
            SokoFieldBinding.Node(node.text?.toString().orEmpty(),buildList {
                if(!node.isEditable) add(node.text?.toString().orEmpty())
                add(node.contentDescription?.toString().orEmpty())
                if(android.os.Build.VERSION.SDK_INT>=26) add(node.hintText?.toString().orEmpty())
                add(node.labeledBy?.text?.toString().orEmpty())
            },node.isEditable)
        },label) ?: return null
        return nodes[index]
    }

    suspend fun readSokoEditForm(): SokoEditForm {
        val fields=linkedMapOf<String,String>()
        repeat(8) {
            if(snapshot().packageName!=SOKO_PACKAGE) return SokoEditForm("","","","",emptyMap())
            for(label in listOf("Product Name","Selling Price","Stock Qty","Product Description"))
                visibleSokoField(label)?.let { fields[label]=it.text?.toString().orEmpty() }
            if(fields.size==4 || !scrollDown()) return SokoEditForm(fields["Product Name"].orEmpty(),fields["Selling Price"].orEmpty(),
                fields["Stock Qty"].orEmpty(),fields["Product Description"].orEmpty(),fields)
            delay(300)
        }
        return SokoEditForm(fields["Product Name"].orEmpty(),fields["Selling Price"].orEmpty(),
            fields["Stock Qty"].orEmpty(),fields["Product Description"].orEmpty(),fields)
    }

    override suspend fun setSokoEditField(field:String,value:String):Boolean {
        val label=SokoFieldBinding.canonical(field) ?: return false
        repeat(8) {
            val node=visibleSokoField(label)
            if(node!=null) return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)
            })
            if(snapshot().packageName!=SOKO_PACKAGE || !scrollDown()) return false
            delay(300)
        }
        return false
    }

    suspend fun setEditFieldByOrder(fieldIndex: Int, value: String): Boolean {
        if(!youtubeMutationAllowed("set_text")) return false
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        val fields = mutableListOf<AccessibilityNodeInfo>()
        collectEditable(root, fields)
        val target = fields.getOrNull(fieldIndex) ?: return false
        return YouTubeTextEntryGuard(context).write(root.packageName?.toString().orEmpty(), value) {
            target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) })
        }
    }

    suspend fun scrollToEditField(label: String, maxScrolls: Int = 5): Boolean {
        repeat(maxScrolls.coerceAtLeast(1)) {
            val screen = snapshot()
            if (screen.visibleText.any { it.contains(label, true) }) return true
            if (!scrollDown()) return false
            delay(400)
        }
        return snapshot().visibleText.any { it.contains(label, true) }
    }

    @RequiresTransaction(reason = "Soko listing save")
    private suspend fun saveEditForm(): Boolean {
        if (!scrollToEditField("Update Product", 8)) return false
        return clickExactLabel("Update Product")
    }

    override suspend fun setFirstEditableField(value: String): Boolean = setFirstEditable(value)
    override suspend fun saveSokoEditForm(): Boolean = transacted { saveEditForm() }

    override fun verifyEditFormFields(expected: Map<String, String>): Boolean {
        val form = runBlocking { readSokoEditForm() }
        return expected.all { (label,value) ->
            val observed=when(SokoFieldBinding.canonical(label)) {
                "Product Name" -> form.productName
                "Selling Price" -> form.sellingPrice
                "Stock Qty" -> form.stockQty
                "Product Description" -> form.description
                else -> return@all false
            }
            SokoFieldBinding.matches(label,value,observed)
        }
    }

    internal fun normalizedPhotoBytes(imageUrl: String, timeoutSeconds: Long = 45L, expectedSha256: String? = null): ByteArray =
        normalizedPhotoBytes(imageUrl,timeoutSeconds,expectedSha256,false)

    internal fun normalizedPhotoBytes(imageUrl: String, timeoutSeconds: Long, expectedSha256: String?, studio: Boolean): ByteArray {
        val response = OkHttpClient.Builder().callTimeout(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)
            .build().newCall(Request.Builder().url(imageUrl).build()).execute()
        return response.use { download ->
            if (download.code == 404) {
                // Negative evidence is only consulted before choosing a fresh offering.
                // A bound job always checks its own exact media again.
                CatalogueMediaAvailability(context).record(TikTokPhotoSelection.missingKey(imageUrl),false)
            }
            if (!download.isSuccessful) throw CataloguePhotoHttpError(download.code)
            val body = checkNotNull(download.body)
            check(body.contentLength() <= 15L * 1024 * 1024) { "TikTok image too large" }
            check(!body.source().request(15L * 1024 * 1024 + 1)) { "TikTok image too large" }
            val encoded = body.bytes()
            require(expectedSha256 == null || BoundTikTokMedia.sha256(encoded) == expectedSha256) {
                "Catalogue photo changed; review its detail annotation before preparing this design"
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(encoded, 0, encoded.size, bounds)
            var sample = TikTokImageSizing.sampleSize(bounds.outWidth, bounds.outHeight)
            if (studio) {
                // Three angles plus the output must fit on a handset. Retain at
                // least 1440 pixels on the long side when downsampling a large photo.
                while (maxOf(bounds.outWidth,bounds.outHeight)/sample>=2880) sample*=2
            }
            val decoded = checkNotNull(BitmapFactory.decodeByteArray(encoded, 0, encoded.size,
                BitmapFactory.Options().apply { inSampleSize = sample })) { "TikTok image decode failed" }
            var bitmap=decoded
            try {
                val orientation=StudioPhotoSignals.orientation(encoded)
                StudioPhotoSignals.observe(imageUrl,decoded,orientation)
                if(studio) bitmap=StudioPhotoSignals.upright(decoded,orientation)
                // Never flatten a transparent catalogue PNG against JPEG black.
                if (studio && sample==1 && bitmap===decoded) return@use encoded
                java.io.ByteArrayOutputStream().use { output ->
                    val format=if(studio && bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    check(bitmap.compress(format, 92, output))
                    output.toByteArray()
                }
            } finally {
                if(bitmap!==decoded) bitmap.recycle()
                decoded.recycle()
            }
        }
    }

    /** Read seller, title and price from the same observed Jiji card. Adjacent
     * cards and generic text order cannot certify an independent seller. */
    internal fun visibleJijiCards(): List<Map<String,String>> {
        val root=AccessibilityAgentService.instance?.rootInActiveWindow ?: return emptyList()
        if(root.packageName?.toString()!="com.olx.ssa.ug")return emptyList()
        val prefix="com.olx.ssa.ug:id/"
        return root.findAccessibilityNodeInfosByViewId(prefix+"tvAdvertPrice").filter { it.isVisibleToUser }.mapNotNull { price ->
            var parent=price.parent
            var bound:Map<String,String>?=null
            repeat(7) {
                val row=parent ?: return@repeat
                val titles=row.findAccessibilityNodeInfosByViewId(prefix+"tvAdvertTitle").filter { it.isVisibleToUser }
                val prices=row.findAccessibilityNodeInfosByViewId(prefix+"tvAdvertPrice").filter { it.isVisibleToUser }
                if(titles.size>1 || prices.size>1) { parent=null;return@repeat }
                if(titles.size==1 && prices.size==1) {
                    fun exact(id:String)=row.findAccessibilityNodeInfosByViewId(prefix+id).filter { it.isVisibleToUser }.singleOrNull()?.text?.toString().orEmpty()
                    bound=mapOf("title" to titles.single().text?.toString().orEmpty(),"price" to prices.single().text?.toString().orEmpty(),
                        "seller" to exact("tvUserName"),"location" to exact("tvAdvertAttributes"))
                }
                parent=row.parent
            }
            bound
        }.distinctBy { listOf(it["title"],it["seller"],it["price"]) }
    }

    fun visibleJumiaOffers(): List<co.sanaa.agent.core.market.JumiaOfferParser.Offer> {
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return emptyList()
        if (root.packageName?.toString() != "com.jumia.android") return emptyList()
        val prices = root.findAccessibilityNodeInfosByViewId("com.jumia.android:id/catalog_carousel_product_price")
        return prices.filter { it.isVisibleToUser }.mapNotNull { price ->
            var card = price.parent
            var offer: co.sanaa.agent.core.market.JumiaOfferParser.Offer? = null
            for (level in 0 until 5) {
                val container = card ?: break
                val names = container.findAccessibilityNodeInfosByViewId("com.jumia.android:id/catalog_carousel_product_name")
                    .filter { it.isVisibleToUser }
                val amounts = container.findAccessibilityNodeInfosByViewId("com.jumia.android:id/catalog_carousel_product_price")
                    .filter { it.isVisibleToUser }
                if (names.size == 1 && amounts.size == 1) {
                    offer = co.sanaa.agent.core.market.JumiaOfferParser.card(listOf(
                        names.single().text?.toString().orEmpty(), amounts.single().text?.toString().orEmpty()))
                    break
                }
                if (names.size > 1 || amounts.size > 1) break
                card = container.parent
            }
            offer
        }.distinctBy { it.title }
    }

    suspend fun scrollPublicMarketPage(expectedPackage: String): Boolean {
        if (expectedPackage !in setOf("com.jumia.android", "com.olx.ssa.ug")) return false
        val service = AccessibilityAgentService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false
        if (root.packageName?.toString() != expectedPackage) return false
        val vertical = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, vertical) { node ->
            val rect = Rect().also(node::getBoundsInScreen)
            node.isVisibleToUser && node.isScrollable && rect.height() > rect.width()
        }
        if (vertical.maxByOrNull { Rect().also(it::getBoundsInScreen).height() }
                ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true) { delay(900); return true }
        // Canvas storefronts expose no scrollable Accessibility node. Swipe only
        // the verified public market surface, clear of bottom tabs and top search.
        val bounds = Rect().also(root::getBoundsInScreen)
        if (bounds.width() <= 0 || bounds.height() <= 0) return false
        val x = bounds.exactCenterX()
        val path = android.graphics.Path().apply {
            moveTo(x, bounds.top + bounds.height() * 0.76f)
            lineTo(x, bounds.top + bounds.height() * 0.30f)
        }
        val accepted = service.dispatchGesture(android.accessibilityservice.GestureDescription.Builder()
            .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 500)).build(), null, null)
        if (accepted) delay(1000)
        return accepted
    }

    private fun photoFailure(plan: CataloguePhotoPlan, url: String, stage: String, code: Int, key: String) =
        photoFailure(plan.urls, url, stage, code, key, plan.fingerprint, plan.fixed)

    internal fun photoFailure(urls: List<String>, url: String, stage: String, code: Int, key: String,
                              layout: String? = null, fixed: Boolean = true) {
        co.sanaa.agent.core.EvaluationJournal(context).record("catalogue_photo_failure", key,
            org.json.JSONObject().put("stage",stage).put("http_status",code)
                .put("layout_hash",layout).put("slot",urls.indexOf(url)+1)
                .put("slot_count",urls.size).put("fixed",fixed)
                .put("asset_hash",BoundTikTokMedia.sha256(url.toByteArray())))
    }

    /** The candidate can use flexible photos. After Studio selects a layout,
     * recheck the actual fixed slots before binding a fresh publication. */
    suspend fun catalogueAdPhotosReady(imageUrl: String, ad: co.sanaa.agent.modules.AmaraAdSpec,
        checks: CataloguePhotoChecks = CataloguePhotoChecks(), finalKey: String? = null,
        observationKey: String = finalKey.orEmpty()): Boolean =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val plan = CataloguePhotoPlan(imageUrl, ad)
            if (!plan.aligned) return@withContext false
            val availability = CatalogueMediaAvailability(context)
            plan.missing { availability.remembered(it) }?.let {
                photoFailure(plan,it,"held_missing",404,observationKey)
                return@withContext false
            }
            // Only a preliminary candidate can rely on a previous probe.
            if (finalKey == null) availability.remembered(plan.fingerprint)?.let { return@withContext it }
            val ready=try {
                co.sanaa.agent.modules.CatalogueVisualReview.requireCompatible(ad)
                val minimum = if (ad.format != "photo" && ad.motion?.version == co.sanaa.agent.modules.AmaraMotionPlan.CONVERSION_VERSION)
                    minOf(3, plan.urls.size) else 1
                if (minimum < 1) return@withContext false
                val photoJob=kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
                val probe:(String)->Unit = { url ->
                    photoJob?.let { if (!it.isActive) throw kotlinx.coroutines.CancellationException("Photo candidate check cancelled") }
                    if (!plan.fixed && availability.remembered(TikTokPhotoSelection.missingKey(url)) == false) {
                        photoFailure(plan,url,"held_missing",404,observationKey)
                        throw CataloguePhotoHttpError(404) // flexible candidates may try another angle
                    }
                    val expected = co.sanaa.agent.modules.SanaaPhotoEvidence.sourceHash(ad,url)
                    val contextHash = if (plan.full) StudioView.key(url) else null
                    checks.probe(url, expected != null || contextHash != null || ad.stampWording.isNotBlank()) {
                        val bytes = try {
                            normalizedPhotoBytes(url,5L,expected,co.sanaa.agent.modules.ProductAdTemplate.studio(ad))
                        } catch (e: CataloguePhotoHttpError) {
                            photoFailure(plan,url,if (finalKey == null) "candidate" else "pre_bind",e.code,observationKey)
                            throw e
                        }
                        photoJob?.let { if (!it.isActive) throw kotlinx.coroutines.CancellationException("Photo candidate check cancelled") }
                        require(contextHash == null || BoundTikTokMedia.sha256(bytes) == contextHash)
                        require(ad.stampWording.isBlank() || LocalStampPhotoText.matches(bytes, ad.stampWording))
                    }
                }
                if(plan.fixed) plan.required.forEach(probe)
                else TikTokPhotoSelection.decode(imageUrl,ad.gallery,minimum,minimum,probe)
                true
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException || e is InterruptedException) throw e
                false
            }
            if (finalKey == null) availability.record(plan.fingerprint,ready)
            co.sanaa.agent.core.EvaluationJournal(context).record("catalogue_media_candidate_read",observationKey,
                org.json.JSONObject().put("fingerprint",plan.fingerprint).put("ready",ready)
                .put("photo_count",plan.urls.size).put("final_layout",finalKey != null)
                .put("publication_attempted",false))
            ready
        }

    fun prepareBoundTikTokAd(imageUrl: String, bindingKey: String, ad: co.sanaa.agent.modules.AmaraAdSpec, mediaStore: String? = null, ensureActive: () -> Unit = {}): File {
        ensureActive()
        if(co.sanaa.agent.modules.ProductAdTemplate.current(ad) != null || co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(ad.template) ||
            ad.studio?.optBoolean(co.sanaa.agent.modules.AdStudioPolicy.PORTRAIT_ART) == true) SanaaFonts.initialize(context)
        val plan = CataloguePhotoPlan(imageUrl,ad)
        require(plan.aligned) {
            "The annotated primary photo changed; review this creative before preparation"
        }
        co.sanaa.agent.modules.CatalogueVisualReview.requireCompatible(ad)
        val video=ad.format!="photo"
        val extension=if(video) "mp4" else "jpg"
        require(mediaStore == null || (video && mediaStore == "youtube-bound-video") || mediaStore == "whatsapp-bound-media")
        val directory=File(context.filesDir,mediaStore ?: if(video) "tiktok-bound-video" else "tiktok-bound-media")
        val file=BoundTikTokMedia.prepare(directory,bindingKey,extension=extension,maxBytes=40*1024*1024,reclaimSpace={ store, needed ->
            val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
            val freed=BoundMediaCleanupPolicy(context.filesDir,runtime.memory,runtime.workQueue).autoReclaimSpace(store,needed)
            co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_media_auto_reclaim",fields=org.json.JSONObject()
                .put("store",store.name).put("needed_bytes",needed).put("freed_bytes",freed))
            freed
        }) {
            ensureActive()
            val decodePhoto: (String) -> ByteArray = { url ->
                ensureActive()
                try {
                    normalizedPhotoBytes(url,45L,co.sanaa.agent.modules.SanaaPhotoEvidence.sourceHash(ad, url),
                        co.sanaa.agent.modules.ProductAdTemplate.studio(ad))
                } catch (e: CataloguePhotoHttpError) {
                    photoFailure(plan,url,"render",e.code,bindingKey)
                    throw e
                }.also { bytes ->
                    ensureActive()
                    if(ad.stampWording.isNotBlank()) {
                        val matches=LocalStampPhotoText.matches(bytes,ad.stampWording)
                        if(!matches) {
                            co.sanaa.agent.core.EvaluationJournal(context).record("ad_photo_wording_held",bindingKey,
                                org.json.JSONObject().put("reason","Named stamp wording was not uniquely verified in this photo")
                                    .put("photo_sha256",BoundTikTokMedia.sha256(bytes)).put("dispatch_started",false))
                            throw IllegalArgumentException("Named stamp wording does not match this catalogue photo; no ad dispatch")
                        }
                    }
                    ensureActive()
                }
            }
            AmaraCreativeLibrary.prepare(File(context.filesDir,"amara-creative-library"),imageUrl,ad,
                reclaimPublicationSpace = { needed ->
                    val runtime = co.sanaa.agent.core.AgentRuntime.get(context)
                    val freed = BoundMediaCleanupPolicy(context.filesDir,runtime.memory,runtime.workQueue)
                        .autoReclaimSpace(directory,needed)
                    co.sanaa.agent.core.EvaluationJournal(context).record("creative_media_auto_reclaim",fields=org.json.JSONObject()
                        .put("store",directory.name).put("needed_bytes",needed).put("freed_bytes",freed))
                    freed
                }) {
                val currentPortrait = ad.studio?.optBoolean(co.sanaa.agent.modules.AdStudioPolicy.PORTRAIT_ART) == true
                val productArtwork = co.sanaa.agent.modules.ProductAdTemplate.forArtwork(ad) != null
                if (plan.fixed) {
                    // Detail coordinates require the exact primary image. Do not silently substitute another angle.
                    val photos = if(plan.full) StudioGallery.load(imageUrl,ad,decodePhoto)
                        else plan.required.map(decodePhoto)
                    if (!video) AmaraAdRenderer.render(photos, ad)
                    else {
                        val temp=File.createTempFile("sanaa-motion-", ".mp4", context.cacheDir)
                        try { AmaraVideoEncoder.render(temp, ad, photos, ensureActive); temp.readBytes() } finally { temp.delete() }
                    }
                }
                else if(!video) AmaraAdRenderer.render(TikTokPhotoSelection.decode(imageUrl,ad.gallery,
                    if(currentPortrait || productArtwork)3 else 1,decoder=decodePhoto),ad)
                else {
                    val available=(listOf(imageUrl)+ad.gallery).filter(String::isNotBlank).distinct().size
                    val minimum=if(!productArtwork && ad.motion?.version==co.sanaa.agent.modules.AmaraMotionPlan.CONVERSION_VERSION) minOf(3,available) else 1
                    val photos=TikTokPhotoSelection.decode(imageUrl,ad.gallery,if(currentPortrait || productArtwork)3 else 4,minimum=minimum,decoder=decodePhoto)
                    val temp=File.createTempFile("amara-motion-",".mp4",context.cacheDir)
                    try { AmaraVideoEncoder.render(temp,ad,photos,ensureActive);temp.readBytes() } finally { temp.delete() }
                }
            }.readBytes()
        }
        // Validate sharing before the transaction can enter its dispatch phase.
        ensureActive()
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        runCatching {
            val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
            val payload=runtime.workQueue.boundPayload(bindingKey)
            val scope=payload?.optString("shop_scope").orEmpty()
            if(scope.isNotBlank() && payload?.optJSONObject("ad")!=null)
                co.sanaa.agent.core.AdStudioLibrary(context).record(scope,bindingKey,file,ad,
                    payload.optString("caption").ifBlank {payload.optString("message")})
        }
        return file
    }

    fun prepareBoundWhatsAppPhoto(imageUrl: String, bindingKey: String, ad: co.sanaa.agent.modules.AmaraAdSpec? = null, ensureActive:()->Unit={}): Pair<Uri, String> {
        ensureActive()
        // Check before a cached static file can be reused, as well as on first render.
        ad?.let { co.sanaa.agent.modules.CatalogueVisualReview.requireCompatible(it.copy(format="photo")) }
        val file = if(ad!=null) prepareBoundTikTokAd(imageUrl,bindingKey,ad.copy(format="photo"),mediaStore="whatsapp-bound-media",ensureActive=ensureActive)
        else BoundTikTokMedia.prepare(File(context.filesDir, "whatsapp-bound-media"), bindingKey, reclaimSpace={ store,needed ->
            val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
            BoundMediaCleanupPolicy(context.filesDir,runtime.memory,runtime.workQueue).autoReclaimSpace(store,needed)
        }) { normalizedPhotoBytes(imageUrl) }
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file) to BoundTikTokMedia.sha256(file.readBytes())
    }

    fun prepareBoundWhatsAppStatusMedia(imageUrl: String, bindingKey: String, ad: co.sanaa.agent.modules.AmaraAdSpec, ensureActive:()->Unit={}): Pair<Uri, String> {
        ensureActive()
        // Existing bound photo receipts retain their bytes and MIME type across upgrades.
        if (ad.format == "photo") return prepareBoundWhatsAppPhoto(imageUrl, bindingKey, ad,ensureActive)
        val file = prepareBoundTikTokAd(imageUrl, bindingKey, ad,mediaStore="whatsapp-bound-media",ensureActive=ensureActive)
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file) to BoundTikTokMedia.sha256(file.readBytes())
    }

    @Volatile private var lastSoundFrameFailure = ""
    internal fun tikTokSoundFrame(root: AccessibilityNodeInfo): TikTokSoundSelection.Frame? = runCatching {
        fun bounds(node: AccessibilityNodeInfo): TikTokSoundSelection.Bounds {
            val rect = Rect().also(node::getBoundsInScreen)
            return TikTokSoundSelection.Bounds(rect.left, rect.top, rect.right, rect.bottom)
        }
        val nodes = mutableListOf<TikTokSoundSelection.Node>()
        fun visit(node: AccessibilityNodeInfo, path: String, parent: String?, depth: Int) {
            check(depth <= 40 && nodes.size < 2000) { "TREE_LIMIT" }
            nodes += TikTokSoundSelection.Node(path, parent, node.packageName?.toString().orEmpty(), node.windowId,
                node.viewIdResourceName.orEmpty(), node.className?.toString().orEmpty(),
                node.text?.toString().orEmpty(), node.contentDescription?.toString().orEmpty(), bounds(node),
                node.isVisibleToUser, node.isEnabled, node.isClickable, node.isCheckable, node.isChecked,
                node.isSelected, node.isEditable, tikTokButtonClickLabel(node))
            for (index in 0 until node.childCount) {
                val child = checkNotNull(node.getChild(index)) { "CHILD_UNAVAILABLE" }
                visit(child, "$path/$index", path, depth + 1)
            }
        }
        visit(root, "0", null, 0)
        lastSoundFrameFailure = ""
        TikTokSoundSelection.Frame(root.packageName?.toString().orEmpty(), root.windowId, bounds(root), nodes)
    }.onFailure { lastSoundFrameFailure = when(it.message) {
        "TREE_LIMIT" -> "TREE_LIMIT"
        "CHILD_UNAVAILABLE" -> "CHILD_UNAVAILABLE"
        else -> "TREE_READ_FAILED"
    } }.getOrNull()

    private fun observeTikTokSound(): TikTokSoundSelection.Frame? =
        AccessibilityAgentService.instance?.rootInActiveWindow?.let(::tikTokSoundFrame)

    /** Read-only diagnostics for shell observation exports; never opens or posts. */
    internal fun tikTokSoundDiagnostics(): org.json.JSONObject {
        val frame = observeTikTokSound()
        val sound = frame?.let(TikTokSoundSelection::composerSound)
        return org.json.JSONObject().put("package", frame?.packageName.orEmpty())
            .put("window_id", frame?.windowId ?: -1)
            .put("read_failure", if (frame == null) lastSoundFrameFailure else "")
            .put("editor_detected", sound != null)
            .put("attached_sound_confirmed", frame != null && sound != null &&
                TikTokSoundSelection.composerConfirmed(frame, sound.text.trim()))
            .put("picker_rows", frame?.let(TikTokSoundSelection::rows)?.size ?: 0)
    }

    private fun clickTikTokSoundNode(frame: TikTokSoundSelection.Frame, node: TikTokSoundSelection.Node,
                                     confirm: (TikTokSoundSelection.Frame) -> Boolean = { true }): Boolean {
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        val live = tikTokSoundFrame(root) ?: return false
        if (!frame.sameWindow(live) || live.nodes.singleOrNull { it.path == node.path } != node ||
            !live.usable(node) || !confirm(live)) return false
        var target = root
        for (index in node.path.split('/').drop(1)) target = target.getChild(index.toInt()) ?: return false
        if (node.clickable) return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (!node.checkable) return false
        val bounds = node.bounds
        return tapByPosition(bounds.left + (bounds.right - bounds.left) / 2,
            bounds.top + (bounds.bottom - bounds.top) / 2)
    }

    private suspend fun ensureTikTokSound(): String? {
        var selectedTitle: String? = null
        val attempted = linkedSetOf<String>()
        val capturedMismatch = mutableSetOf<Int>()
        repeat(3) {
            val selected = TikTokSoundSelection.select(
                observe = ::observeTikTokSound,
                openPicker = { frame ->
                    val sound = TikTokSoundSelection.composerSound(frame)
                    val control = sound?.let(frame::action)
                    control != null && clickTikTokSoundNode(frame, control)
                },
                tapRow = { frame, row ->
                    val live = observeTikTokSound()
                    val current = live?.let { TikTokSoundSelection.matchingRow(it, row) }
                    live != null && frame.sameWindow(live) && current != null && !current.highlighted &&
                        clickTikTokSoundNode(live, current.control)
                },
                dismiss = { frame, row ->
                    val live = observeTikTokSound()
                    val current = live?.let { TikTokSoundSelection.matchingRow(it, row) }
                    val point = live?.let(TikTokSoundSelection::outsidePoint)
                    // TikTok can close the picker itself between the decision and
                    // this fresh observation. Let the caller verify the composer;
                    // do not report a dismissal failure after the track attached.
                    live != null && (TikTokSoundSelection.composerSound(live) != null ||
                        (frame.sameWindow(live) && current != null && point != null &&
                            tapByPosition(point.first, point.second)))
                },
                pause = { delay(300) },
                allowed = { co.sanaa.agent.core.OwnerPower(context).isOn() &&
                    !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() },
                excludedTitles = attempted,
                report = { state, title ->
                    if (state == "SELECTED") selectedTitle = title
                    if (state == "TRACK_TAPPED" && title != null) {
                        attempted += TikTokSoundSelection.normalizedTitle(title)
                    }
                    co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_sound_stage", fields = org.json.JSONObject()
                        .put("state", state).put("track", title?.take(160)).put("attempt", attempted.size)
                        .put("evidence", "track_controls_and_composer")
                        .put("frame_failure", lastSoundFrameFailure)
                        .put("service_connected", AccessibilityAgentService.instance != null))
                    if(state=="COMPOSER_SOUND_MISMATCH" && capturedMismatch.add(attempted.size)) {
                        val observed=observeTikTokSound()
                        if(observed!=null && TikTokSoundSelection.composerSound(observed)!=null)
                            co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_sound_mismatch_frame",
                                fields=TikTokSoundEvidence.capture(observed,title.orEmpty()))
                    }
                    if (state == "SELECTED") co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_sound_selected",
                        fields = org.json.JSONObject().put("track", title?.take(160)).put("selection_verified", true)
                            .put("evidence", "attached_track_and_composer"))
                },
            )
            if (selected) return selectedTitle
            val frame = observeTikTokSound()
            if (frame?.packageName != TikTokSoundSelection.PACKAGE ||
                TikTokSoundSelection.composerSound(frame) == null) return null
        }
        return null
    }

    @RequiresTransaction(reason = "public TikTok publish or draft creation")
    private suspend fun postTikTok(imageUrl: String, caption: String, publish: Boolean = false, mediaBindingKey: String = "", story: Boolean = false, canDispatch: () -> Boolean = { true }): Boolean {
        suspend fun freshShopScope(minimumRemainingSeconds:Long=30L):String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { co.sanaa.agent.core.TerminalShopIdentity.readFresh(context,minimumRemainingSeconds).scope }.onFailure {
                co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_shop_verification_failed",
                    fields=org.json.JSONObject().put("error_class",it.javaClass.simpleName)
                        .put("reason",it.message.orEmpty().take(180)).put("publication_attempted",false))
            }.getOrNull()
        }
        // A failed demand refresh must enter bounded screen recovery too.
        // Previously this early return bypassed the recovery immediately below it.
        val expectedShop=co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(context)
            ?: return tikTokPreparationFailed("terminal_shop_unverified")
        val preparedScope = try {
            co.sanaa.agent.core.ShopSessionRecovery(
                read = { checkNotNull(freshShopScope(150L)) { "Fresh shop proof required before TikTok import" } },
                reopen = {
                    co.sanaa.agent.core.OwnerPower(context).isOn() &&
                        co.sanaa.agent.core.DeviceAvailabilityGuard.checkOrWake(context).available &&
                        co.sanaa.agent.core.TerminalSessionScreenRecovery.reopen(context,this)
                },
                settle = { delay(1000) },
                awaitRenewal = { co.sanaa.agent.core.TerminalShopIdentity.awaitPreparationRenewal(context, expectedShop)?.scope },
            ).ensure()
        } catch(cancelled:kotlinx.coroutines.CancellationException) { throw cancelled }
        catch(_:Exception) { return tikTokPreparationFailed("terminal_shop_refresh_unavailable") }
        if(preparedScope!=expectedShop)return tikTokPreparationFailed("terminal_shop_changed_or_expired")
        val shopScope=preparedScope
        suspend fun shopStillMatches() = freshShopScope() == shopScope
        lastTikTokPreparationFailure = ""
        if (!isAvailable() || imageUrl.isBlank()) return tikTokPreparationFailed("prepare_step_3")
        if (mediaBindingKey.isBlank()) return tikTokPreparationFailed("prepare_step_4")
        val videoDirectory = File(context.filesDir, "tiktok-bound-video")
        val hasVideo = File(videoDirectory, BoundTikTokMedia.sha256(mediaBindingKey.toByteArray()) + ".binding").exists()
        val image = if (hasVideo) BoundTikTokMedia.prepare(videoDirectory, mediaBindingKey, extension = "mp4", maxBytes = 40 * 1024 * 1024) {
            error("Bound ad video missing; review required")
        } else BoundTikTokMedia.prepare(File(context.filesDir, "tiktok-bound-media"), mediaBindingKey) { normalizedPhotoBytes(imageUrl) }
        val mimeType = if (hasVideo) "video/mp4" else "image/jpeg"
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", image)
        context.grantUriPermission(
            "com.zhiliaoapp.musically",
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        val intent = TikTokShareIntent.create(uri, mimeType, caption)
        if(!isAvailable())return tikTokPreparationFailed("owner_authentication_pending")
        val launchFromPackage = snapshot().packageName
        if (runCatching { context.startActivity(intent); true }.getOrDefault(false).not()) return tikTokPreparationFailed("prepare_step_36")
        if (!TikTokImportWait.await(
                observePackage = { snapshot().packageName },
                allowed = { co.sanaa.agent.core.OwnerPower(context).isOn() && isAvailable() },
                // Accessibility can retain the launcher app's last window for a few
                // frames after Android has accepted TikTok's share intent. Release43
                // observed Terminal once and rejected the import immediately even
                // though TikTok appeared moments later. Tolerate only that exact
                // launch-origin package, for six seconds; any other app still fails.
                transientPackage = launchFromPackage,
            )) return tikTokPreparationFailed("share_foreground")
        // Wait for asynchronous share import, then navigate each observed stage once.
        var chosePhoto = false
        var advances = 0
        var selectedSound: String? = null
        var composerReady = false
        val importStarted = android.os.SystemClock.elapsedRealtime()
        val composerDeadline = importStarted + 180_000L
        while (android.os.SystemClock.elapsedRealtime() < composerDeadline) {
            val screen = snapshot()
            // TikTok briefly removes its active accessibility window while importing
            // shared video. Stay within the bounded import wait until it reappears.
            if (screen.packageName.isBlank()) { delay(500); continue }
            if (TikTokImportWait.settlingOrigin(launchFromPackage,screen.packageName,
                    android.os.SystemClock.elapsedRealtime()-importStarted,chosePhoto || advances>0 || selectedSound != null) &&
                co.sanaa.agent.core.OwnerPower(context).isOn() && isAvailable() &&
                !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()) {
                delay(500)
                continue
            }
            if (screen.packageName != "com.zhiliaoapp.musically") return tikTokPreparationFailed("composer_foreground")
            if (screen.visibleText.any { it.trim() == "Post" } && hasEditableField()) {
                if(selectedSound == null) return tikTokPreparationFailed("sound_editor_skipped_unverified")
                composerReady = true
                break
            }
            if (!chosePhoto && screen.contains("Share on TikTok")) {
                if (clickExactLabel(if (hasVideo) "Video" else "Photo")) chosePhoto = true
            } else if (advances < 3 && screen.visibleText.any { it.trim() == "Next" }) {
                if (advances == 0 && selectedSound == null) {
                    selectedSound = ensureTikTokSound()
                    if (selectedSound == null) return tikTokPreparationFailed("sound_selection_unconfirmed")
                }
                if (story) {
                    val sound = selectedSound ?: return tikTokPreparationFailed("sound_selection_unconfirmed")
                    val editor = foregroundRoot()?.let(::tikTokSoundFrame)
                        ?: return tikTokPreparationFailed("story_control_missing")
                    if (TikTokPublishControl.bind(editor, caption, sound) == null)
                        return tikTokPreparationFailed("story_editor_not_bound")
                    captureScreenshot("tiktok_story_composer_${image.nameWithoutExtension.take(12)}")
                    if (!shopStillMatches()) return tikTokPreparationFailed("terminal_shop_changed_or_expired")
                    if (android.os.SystemClock.elapsedRealtime() >= composerDeadline)
                        return tikTokPreparationFailed("story_preparation_deadline")
                    co.sanaa.agent.core.PublicationDeviceGate(context).blocker()?.let { return tikTokPreparationFailed(it) }
                    if (!canDispatch()) return tikTokPreparationFailed("daily_schedule_dispatch_blocked")
                    return publishFromTikTokEditor(editor, caption, sound, composerDeadline)
                }
                if (clickExactLabel("Next")) { advances++; delay(1500) }
            }
            delay(500)
        }
        if (story) return tikTokPreparationFailed("story_editor_not_available")
        if (!composerReady) {
            val evidence = captureScreenshot("tiktok_import_timeout")
            Log.w(TAG, "TikTok import timeout: advances=$advances shareTypeSelected=$chosePhoto evidence=${evidence.path ?: "unavailable"}")
            return tikTokPreparationFailed("composer_timeout")
        }
        var editor: TikTokSoundSelection.Frame? = null
        if (caption.isNotBlank()) {
            val root = foregroundRoot() ?: return tikTokPreparationFailed("prepare_step_53")
            if (root.packageName?.toString() != "com.zhiliaoapp.musically") return tikTokPreparationFailed("prepare_step_54")
            val fields = mutableListOf<AccessibilityNodeInfo>()
            collectEditable(root, fields)
            val input = fields.filter { field ->
                field.isVisibleToUser && TikTokComposerChecks.isCaptionField(
                    field.text?.toString().orEmpty(),
                    if (Build.VERSION.SDK_INT >= 26) field.hintText?.toString().orEmpty() else "",
                    field.contentDescription?.toString().orEmpty(), caption)
            }.singleOrNull() ?: return tikTokPreparationFailed("description_field_missing_or_ambiguous")
            val hint = if (Build.VERSION.SDK_INT >= 26) input.hintText?.toString().orEmpty() else ""
            if (!TikTokComposerChecks.isCaptionField(input.text?.toString().orEmpty(), hint,
                    input.contentDescription?.toString().orEmpty(), caption)) return tikTokPreparationFailed("prepare_step_60")
            if (!co.sanaa.agent.core.OwnerPower(context).isOn() ||
                co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() ||
                !input.refresh() || input.windowId != root.windowId || !input.isVisibleToUser ||
                !input.isEnabled || !input.isEditable || !TikTokPublishControl.maySetCaption(
                    input.text?.toString().orEmpty(), hint, Build.VERSION.SDK_INT >= 26 && input.isShowingHintText, caption))
                return tikTokPreparationFailed("caption_draft_or_owner_active")
            if (input.text?.toString() != caption && !input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, caption)
            })) return tikTokPreparationFailed("prepare_step_63")
            // Never publish an orphaned product photo: the caption must be visibly
            // present on TikTok's editor before the consequential Post tap.
            // Some keyboards expose the old hint for more than one observation.
            // Read only. Never replace text a second time while waiting for the update.
            for (attempt in 1..4) {
                delay(500)
                if (!co.sanaa.agent.core.OwnerPower(context).isOn() ||
                    co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive())
                    return tikTokPreparationFailed("caption_owner_active")
                val current = foregroundRoot() ?: return tikTokPreparationFailed("caption_window_missing")
                if (current.windowId != root.windowId || current.packageName?.toString() != TikTokSoundSelection.PACKAGE)
                    return tikTokPreparationFailed("caption_window_changed")
                val frame = tikTokSoundFrame(current) ?: continue
                if (TikTokPublishControl.bind(frame, caption, null) != null) {
                    editor = frame
                    break
                }
                if (PostingAccountWarning.reason(frame.nodes.filter { it.visible }.flatMap { listOf(it.text,it.description) }) != null)
                    return tikTokPreparationFailed("caption_account_warning")
            }
            if (editor == null) return tikTokPreparationFailed("caption_not_bound")
        }
        // Local evidence for reconciliation, NOT an assertion that media pixels
        // match. No screenshot is uploaded to a model or backend here.
        val evidence = captureScreenshot("tiktok_composer_${image.nameWithoutExtension.take(12)}")
        Log.i(TAG, "TikTok prepared media_sha256=${image.nameWithoutExtension}; composer_evidence=${evidence.path ?: "unavailable"}")
        if (snapshot().packageName != "com.zhiliaoapp.musically") return tikTokPreparationFailed("prepare_step_75")
        if (!shopStillMatches()) return tikTokPreparationFailed("terminal_shop_changed_or_expired")
        if (android.os.SystemClock.elapsedRealtime() >= composerDeadline)
            return tikTokPreparationFailed("publication_preparation_deadline")
        return if (publish) {
            PostingAccountWarning.reason(snapshot().visibleText)?.let { return tikTokPreparationFailed(it) }
            co.sanaa.agent.core.PublicationDeviceGate(context).blocker()?.let { return tikTokPreparationFailed(it) }
            if(!canDispatch()) return tikTokPreparationFailed("daily_schedule_dispatch_blocked")
            publishFromTikTokEditor(editor ?: return tikTokPreparationFailed("caption_not_bound"),
                caption, null, composerDeadline)
        } else clickLabel("Drafts", "Save draft")
    }


    private fun publishFromTikTokEditor(before: TikTokSoundSelection.Frame, caption: String,
                                        storySound: String?, deadline: Long): Boolean {
        val root = foregroundRoot() ?: return tikTokPreparationFailed("publication_window_missing")
        val live = tikTokSoundFrame(root) ?: return tikTokPreparationFailed("publication_tree_missing")
        val control = TikTokPublishControl.recheck(before, live, caption, storySound)
            ?: return tikTokPreparationFailed("publication_editor_changed")
        var target = root
        for (index in control.path.split('/').drop(1)) {
            target = target.getChild(index.toInt()) ?: return tikTokPreparationFailed("publication_control_missing")
        }
        if (!target.refresh() || target.windowId != live.windowId || !target.isEnabled ||
            !target.isVisibleToUser || !target.isClickable || target.packageName?.toString() != live.packageName ||
            target.viewIdResourceName.orEmpty() != control.id ||
            target.text?.toString().orEmpty() != control.text ||
            target.contentDescription?.toString().orEmpty() != control.description ||
            !isAvailable() || !youtubeMutationAllowed("selected_control") ||
            !co.sanaa.agent.core.OwnerPower(context).isOn() ||
            co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() ||
            foregroundRoot()?.windowId != live.windowId || android.os.SystemClock.elapsedRealtime() >= deadline)
            return tikTokPreparationFailed("publication_interrupted")
        if (storySound != null) storyDispatchAt = System.currentTimeMillis()
        return TikTokPublishControl.dispatch { clickPolicyChecked(root, target) }
    }

    internal fun openExistingOwnStory(before: TikTokSoundSelection.Frame, account: String): Boolean {
        val target = TikTokOwnStorySurface.inspectRing(before, account)
        if (!target.ready) return false
        val fresh = observeTikTokSound() ?: return false
        if (!before.sameWindow(fresh) || TikTokOwnStorySurface.inspectRing(fresh, account) != target ||
            foregroundRoot()?.windowId != fresh.windowId ||
            !co.sanaa.agent.core.OwnerPower(context).isOn() ||
            co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()) return false
        if (target.status == "image") return clickTikTokSoundNode(fresh, target.image ?: return false) { live ->
            TikTokOwnStorySurface.inspectRing(live,account) == target &&
                co.sanaa.agent.core.OwnerPower(context).isOn() &&
                !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()
        }
        val point = target.point ?: return false
        return tapByPosition(point.first, point.second)
    }

    @Volatile private var storyDispatchAt = 0L
    suspend fun verifyTikTokStory(caption: String = "", account: String = "",
                                  headline: String = "", price: String = "", brand: String = ""): co.sanaa.agent.core.VerificationEvidence {
        val started = storyDispatchAt
        if (started <= 0 || caption.isBlank()) return co.sanaa.agent.core.VerificationEvidence.impossible("No bound Story dispatch to verify")
        var missingProof="profile"
        var ringStatus="not_read"
        var ringReads=0
        val delayedRing=extraObservation("story_ring")
        val result = kotlinx.coroutines.withTimeoutOrNull(90_000L) {
            fun ownerAllowsReading() = co.sanaa.agent.core.OwnerPower(context).isOn() &&
                !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive()
            if (!ownerAllowsReading()) return@withTimeoutOrNull null
            val initial = observeTikTokSound()
            if (initial != null && TikTokOwnStorySurface.isOwnViewer(initial)) {
                val live = observeTikTokSound() ?: return@withTimeoutOrNull null
                if (!TikTokOwnStorySurface.sameArtworkObservation(initial,live) ||
                    foregroundRoot()?.windowId != live.windowId || !ownerAllowsReading() || !globalBack())
                    return@withTimeoutOrNull null
                delay(500)
            }
            val profile = TikTokSocialSurface(this@AccessibilityActions).profile(allowDraftRecovery=false)
                ?: return@withTimeoutOrNull null
            missingProof="account"
            val observedAccount = profile.optString("handle")
            if (!observedAccount.equals(account,true)) return@withTimeoutOrNull null
            val accountAt = System.currentTimeMillis()
            // TikTok can attach the Story ring after the account header is ready.
            // Wait for the exact account and ring together in a fresh profile tree.
            missingProof="ring"
            val target = kotlinx.coroutines.withTimeoutOrNull(if(delayedRing) 16000L else 8000L) ring@{
                repeat(if(delayedRing) 32 else 16) {
                    if (!ownerAllowsReading()) return@ring null
                    val frame = observeTikTokSound()
                    if (frame != null && frame.packageName != TikTokSoundSelection.PACKAGE) return@ring null
                    val read = TikTokOwnStorySurface.inspectRing(frame, account)
                    ringReads++
                    ringStatus = read.status
                    if (read.status == "unsafe_surface") return@ring null
                    if (read.ready && frame != null) return@ring frame
                    delay(450)
                    AccessibilityAgentService.instance?.refreshScreenObservation()
                }
                null
            } ?: return@withTimeoutOrNull null
            if (!ownerAllowsReading() || System.currentTimeMillis()-started !in 0L..120_000L ||
                !openExistingOwnStory(target, account)) {
                ringStatus = "changed_or_rejected"
                return@withTimeoutOrNull null
            }
            missingProof="viewer"
            val ocr = LocalScreenText(this@AccessibilityActions)
            var advances = 0
            var reopened=false
            var sawFresh=false
            var viewerOpened = false
            var reads = 0
            var missing = 0
            repeat(80) {
                val now = System.currentTimeMillis()
                if (!ownerAllowsReading() || now - accountAt !in 0..60_000 || now - started !in 0..120_000)
                    return@withTimeoutOrNull null
                val frame = observeTikTokSound()
                if (frame != null && frame.packageName != TikTokSoundSelection.PACKAGE) return@withTimeoutOrNull null
                if (!TikTokOwnStorySurface.isOwnViewer(frame)) {
                    if(missing>=1 && frame!=null && TikTokOwnStorySurface.canRecheckRing(frame,account,
                            viewerOpened,sawFresh,reopened,advances,now-accountAt,now-started)) {
                        reopened=true
                        // A fast replay of the cached ring just revisits the old slides.
                        // Allow the upload to settle while the original identity remains fresh.
                        delay(if (delayedRing) TikTokOwnStorySurface.delayedRecheck(now-accountAt,now-started)
                            else TikTokOwnStorySurface.recheckDelay(now-accountAt,now-started))
                        AccessibilityAgentService.instance?.refreshScreenObservation()
                        if(!ownerAllowsReading() || System.currentTimeMillis()-accountAt !in 0L..60_000L ||
                            System.currentTimeMillis()-started !in 0L..120_000L ||
                            !openExistingOwnStory(frame,account))return@withTimeoutOrNull null
                        co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_own_story_ring_recheck",
                            fields=org.json.JSONObject().put("publication_attempted",false))
                        viewerOpened=false
                        missing=0
                        reads=0
                        delay(500)
                        return@repeat
                    }
                    if (++missing >= (if (viewerOpened) 4 else 12)) return@withTimeoutOrNull null
                    if (TikTokOwnStorySurface.refreshMissingViewer(missing,viewerOpened) && ownerAllowsReading())
                        AccessibilityAgentService.instance?.refreshScreenObservation()
                    delay(350)
                    return@repeat
                }
                viewerOpened = true
                missing = 0
                val candidate = TikTokOwnStorySurface.freshSlide(frame, started, now)
                if(candidate)sawFresh=true
                missingProof=if(sawFresh) "artwork" else "time"
                val text = if (candidate) ocr.read(TikTokSoundSelection.PACKAGE).map { it.text } else emptyList()
                val after = observeTikTokSound()
                if (!ownerAllowsReading()) return@withTimeoutOrNull null
                if (after == null || !TikTokOwnStorySurface.sameArtworkObservation(frame!!, after)) {
                    reads = 0
                    delay(250)
                    return@repeat
                }
                if (candidate && TikTokOwnStorySurface.matches(after,text,headline,price,brand,account,observedAccount,
                        accountAt,started,System.currentTimeMillis()))
                    return@withTimeoutOrNull co.sanaa.agent.core.VerificationEvidence(true,0.95,after.packageName,
                        "matching_artwork_on_fresh_own_account_story",System.currentTimeMillis())
                // Spend the account proof window on the newest artwork. Older
                // items need only two stable viewer observations, not four OCRs.
                if (candidate && ++reads < 3) { delay(400); return@repeat }
                reads = 0
                if (advances >= 24) return@withTimeoutOrNull null
                val point = TikTokOwnStorySurface.nextPoint(after)
                val live = observeTikTokSound()
                if (point != null && live != null && TikTokOwnStorySurface.sameArtworkObservation(after, live) &&
                    TikTokOwnStorySurface.nextPoint(live) == point && foregroundRoot()?.windowId == live.windowId &&
                    ownerAllowsReading() && System.currentTimeMillis()-started in 0..120_000 &&
                    System.currentTimeMillis()-accountAt in 0..60_000) {
                    val accepted = tapByPosition(point.first, point.second)
                    advances++
                    co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_own_story_read_next",
                        fields=org.json.JSONObject().put("read_attempt",advances).put("recent_slide",candidate)
                            .put("age_check",TikTokOwnStorySurface.slideAge(frame,started,now))
                            .put("elapsed_ms",now-started).put("ring_reopened",reopened)
                            .put("artwork_read",text.isNotEmpty())
                            .put("tap_accepted",accepted).put("publication_attempted",false))
                    if (!accepted) return@withTimeoutOrNull null
                }
                delay(650)
            }
            null
        }
        if (result != null) return result
        co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_story_receipt_missing",
            fields=org.json.JSONObject().put("stage",missingProof).put("extra_reads",delayedRing)
                .put("ring_status",ringStatus).put("ring_reads",ringReads))
        if(co.sanaa.agent.core.OwnerPower(context).isOn() &&
            !co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() &&
            observeTikTokSound()?.packageName==TikTokSoundSelection.PACKAGE) captureScreenshot("tiktok_story_unconfirmed")
        return co.sanaa.agent.core.VerificationEvidence.impossible("Story receipt missing ($missingProof). Story tapped but fresh matching artwork on the selected account’s own Story was not observed; review without reposting")
    }

    @Volatile var lastTikTokPreparationFailure: String = ""
        private set

    private fun tikTokPreparationFailed(stage: String): Boolean {
        lastTikTokPreparationFailure = stage
        co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_preparation_blocked",
            fields = org.json.JSONObject().put("stage", stage).put("package", snapshot().packageName)
                .put("service_connected", AccessibilityAgentService.instance != null)
                .put("surface", tikTokSoundDiagnostics()))
        Log.w(TAG, "TikTok preparation stopped at $stage; package=${snapshot().packageName}")
        return false
    }

    /** Opens the newest post from the signed-in TikTok profile without relying on
     * screen coordinates. Used only for target-bound post verification. */
    internal fun observeTikTokPublishedCaption(caption: String): co.sanaa.agent.core.VerificationEvidence {
        val frame = observeTikTokSound()
        val r=foregroundRoot()
        val emptyComment=r?.let { root -> TikTokCommentSheetReturn.EDITOR_IDS.flatMap {
            root.findAccessibilityNodeInfosByViewId(it) }.filter { it.isVisibleToUser }.singleOrNull()?.let {
                it.windowId==frame?.windowId && it.isEditable && it.isShowingHintText && it.hintText?.toString()=="Add comment..."
            } }==true
        val published = TikTokPublicationChecks.matches(frame, caption,emptyComment)
        return if (published) co.sanaa.agent.core.VerificationEvidence(true, 0.95,
            TikTokSoundSelection.PACKAGE, "published_caption_on_own_profile_post", System.currentTimeMillis())
        else co.sanaa.agent.core.VerificationEvidence.impossible("Exact published caption is not visible outside an editor on the own-profile post")
    }

    internal suspend fun openVerifiedTikTokSource(caption: String, account: String = ""): Boolean {
        var candidate = -1
        return findTikTokPublishedPost(
            openPost = { index -> candidate = index; openLatestTikTokPost(index, account) },
            matchesCurrent = {
                val matched = observeTikTokPublishedCaption(caption).verified
                co.sanaa.agent.core.EvaluationJournal(context).record("tiktok_publication_candidate",
                    fields = org.json.JSONObject().put("grid_index", candidate).put("exact_caption_matched", matched)
                        .put("publication_attempted", false))
                matched
            },
            navigationAllowed = { co.sanaa.agent.core.OwnerPower(context).isOn() &&
                snapshot().packageName == TikTokSoundSelection.PACKAGE },
        )
    }

    /** Rebind the legacy footer before treating an apparent placeholder as empty. */
    internal fun confirmedTikTokExpandedPhoto(): TikTokSoundSelection.Frame? {
        val root=foregroundRoot() ?: return null
        if(root.packageName?.toString()!=TikTokSoundSelection.PACKAGE || root.windowId<0)return null
        val frame=tikTokSoundFrame(root) ?: return null
        if(!TikTokProfileReturn.canLeaveExpandedPhoto(frame))return null
        val expected=frame.nodes.singleOrNull { it.visible && it.editable } ?: return null
        if(!frame.usable(expected) || expected.id!="${frame.packageName}:id/sk0" ||
            expected.className!="android.widget.EditText")return null
        val node=root.findAccessibilityNodeInfosByViewId(expected.id).singleOrNull { it.isVisibleToUser } ?: return null
        if(!node.refresh() || !node.isEnabled || !node.isVisibleToUser || !node.isEditable || node.isFocused ||
            node.windowId!=frame.windowId || node.packageName?.toString()!=frame.packageName ||
            node.viewIdResourceName!=expected.id || node.text?.toString().orEmpty()!=expected.text ||
            !TikTokCommentHint.shown(node.isShowingHintText,node.hintText?.toString(),node.text?.toString()))return null
        val b=expected.bounds
        if(Rect().also(node::getBoundsInScreen)!=Rect(b.left,b.top,b.right,b.bottom))return null
        return frame
    }

    suspend fun openLatestTikTokPost(tileIndex: Int = 0, expectedAccount: String = ""): Boolean {
        if (!isAvailable() || !co.sanaa.agent.core.OwnerPower(context).isOn() ||
            snapshot().packageName != TikTokSoundSelection.PACKAGE) return false
        // Retain the earlier narrowly observed legacy expanded-photo return.
        // Newer comments readers are closed by the shared profile navigator below.
        repeat(2) {
            val expanded=confirmedTikTokExpandedPhoto()
            if (expanded!=null) {
                if (confirmedTikTokExpandedPhoto()!=expanded ||
                    !co.sanaa.agent.core.OwnerPower(context).isOn() ||
                    co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive() || !globalBack()) return false
                delay(400)
            }
        }
        // Reuse the retained account/header, share-sheet, comments-reader and
        // recycled-node navigation fixes. Verification must never save a draft.
        val profile = TikTokSocialSurface(this).profile(allowDraftRecovery = false) ?: return false
        if (!TikTokPublicationSearch.accountMatches(profile.optString("handle"), expectedAccount)) return false
        // Profile thumbnails can load later than the navigation animation. Poll
        // the known grid node rather than guessing coordinates or publishing again.
        repeat(20) {
            delay(400)
            val visiblePackage = snapshot().packageName
            if (visiblePackage.isBlank()) return@repeat
            if (visiblePackage != "com.zhiliaoapp.musically") return false
            val root = foregroundRoot() ?: return@repeat
            val tiles = mutableListOf<AccessibilityNodeInfo>()
            collectNodes(root, tiles) { node ->
                node.isVisibleToUser && node.isClickable &&
                    (node.parent?.className?.toString() == "android.widget.GridView" ||
                        node.viewIdResourceName in setOf("com.zhiliaoapp.musically:id/eyc", "com.zhiliaoapp.musically:id/exx", "com.zhiliaoapp.musically:id/f0t")) &&
                    node.findAccessibilityNodeInfosByViewId("com.zhiliaoapp.musically:id/tv_play_count").isNotEmpty() &&
                    node.findAccessibilityNodeInfosByViewId("com.zhiliaoapp.musically:id/tv_draft").isEmpty()
            }
            val recentTiles=tiles.filterNot { tile ->
                val contents=mutableListOf<AccessibilityNodeInfo>()
                collectNodes(tile,contents) {it.isVisibleToUser}
                TikTokPublicationSearch.pinned(contents.flatMap {listOf(it.text?.toString().orEmpty(),it.contentDescription?.toString().orEmpty())})
            }
            val newest = recentTiles.sortedWith(compareBy<AccessibilityNodeInfo> { Rect().also(it::getBoundsInScreen).top }
                .thenBy { Rect().also(it::getBoundsInScreen).left }).getOrNull(tileIndex) ?: return@repeat
            if (!newest.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return false
            delay(1_200)
            // Captions are collapsed in the post view; expand only its description.
            if (snapshot().packageName != "com.zhiliaoapp.musically") return false
            clickViewId("com.zhiliaoapp.musically:id/desc")
            delay(500)
            return snapshot().packageName == "com.zhiliaoapp.musically"
        }
        return false
    }

    private fun clickPolicyChecked(root: AccessibilityNodeInfo, target: AccessibilityNodeInfo): Boolean =
        YouTubeControlClickGuard.click(root.packageName?.toString().orEmpty(), root.windowId, target,
            stillAllowed = {
                val current = foregroundRoot()
                current != null && current.packageName == root.packageName && current.windowId == root.windowId &&
                    co.sanaa.agent.core.OwnerPower(context).isOn() && youtubeMutationAllowed("selected_control")
            }, action = { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) })

    fun clickLabel(vararg labels: String): Boolean {
        if(labels.any { !youtubeMutationAllowed(it) }) return false
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val root = foregroundRoot() ?: return false
        labels.forEach { label ->
            root.findAccessibilityNodeInfosByText(label).firstOrNull()?.let { node ->
                var clickable: AccessibilityNodeInfo? = node
                while (clickable != null && !clickable.isClickable) clickable = clickable.parent
                if (clickable?.let { clickPolicyChecked(root, it) } == true) return true
            }
            findFirst(root) { it.isClickable && it.contentDescription?.toString()?.contains(label, true) == true }
                ?.let { if (clickPolicyChecked(root, it)) return true }
        }
        return false
    }

    /** Never interact with a YouTube notice or unidentified positional control. */
    private fun ownerCredentialSurface():Boolean {
        if(co.sanaa.agent.core.owner.OwnerActionChallenge.authenticationPending())return true
        val root=AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        val pkg=root.packageName?.toString().orEmpty()
        val knownCredentialPackages=context.getSharedPreferences("owner_authorization_codes",Context.MODE_PRIVATE)
            .getStringSet("credential_packages",emptySet()).orEmpty()
        if(pkg !in setOf("com.android.settings","com.android.systemui",context.packageName) && pkg !in knownCredentialPackages)return false
        if(pkg=="com.android.systemui" && (context.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager)?.isDeviceLocked==true)return true
        val labels=mutableListOf<String>()
        walkNodes(root) { node ->
            if(node.isVisibleToUser && !node.isPassword && !node.isEditable) {
                node.text?.toString()?.let(labels::add)
                node.contentDescription?.toString()?.let(labels::add)
            }
        }
        return co.sanaa.agent.core.owner.OwnerActionChallenge.protectedLabels(if(pkg in knownCredentialPackages) "com.android.settings" else pkg,labels)
    }

    private fun youtubeMutationAllowed(label: String = "", positional: Boolean = false): Boolean {
        if(ownerCredentialSurface())return false
        val currentPackage=foregroundRoot()?.packageName?.toString().orEmpty()
        if(currentPackage == "com.whatsapp" && WhatsAppSessionGuard.held(context))return false
        if(currentPackage !in co.sanaa.agent.core.shorts.YouTubePolicyGuard.PACKAGES) return true
        val screen = snapshot()
        if(screen.packageName != currentPackage) return false
        val store = co.sanaa.agent.core.shorts.YouTubePolicyStore(context)
        val text = screen.visibleText.joinToString("\n")
        if(co.sanaa.agent.core.shorts.YouTubePolicyGuard.detected(text)) {
            store.latch(text)
            co.sanaa.agent.core.work.WorkQueue(context).use { it.parkYouTubePolicy("POLICY_STATE_DETECTED") }
            co.sanaa.agent.core.shorts.ShortsQueue(context).use { it.parkPolicy() }
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching { co.sanaa.agent.core.shorts.YouTubePolicyGuard(context).observe(this@AccessibilityActions) }
            }
        }
        return co.sanaa.agent.core.shorts.YouTubePolicyGuard.canMutate(screen.packageName,store.state(),label,positional)
    }

    fun clickExactLabel(vararg labels: String): Boolean {
        if(labels.any { !youtubeMutationAllowed(it) }) return false
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val root = foregroundRoot() ?: return false
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes) { it.isVisibleToUser }
        for (label in labels) {
            val wanted = label.trim()
            val node = nodes.firstOrNull {
                val text = it.text?.toString()?.trim().orEmpty()
                val description = it.contentDescription?.toString()?.trim().orEmpty()
                text.equals(wanted, true) || description.equals(wanted, true) || description.startsWith("$wanted,", true) || description.startsWith("$wanted\n", true)
            } ?: continue
            var clickable: AccessibilityNodeInfo? = node
            while (clickable != null && !clickable.isClickable) clickable = clickable.parent
            if (clickable?.let { clickPolicyChecked(root, it) } == true) return true
        }
        return false
    }

    /** Listing names must be exact and unique; a prefix or duplicate must never pick a different product. */
    private fun clickUniqueExactLabel(label: String): Boolean {
        if(!youtubeMutationAllowed(label)) return false
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val root = foregroundRoot() ?: return false
        if (root.packageName?.toString() != SOKO_PACKAGE) return false
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes) { it.isVisibleToUser }
        val candidates = nodes.filter {
            it.text?.toString()?.trim().equals(label.trim(), true) ||
                it.contentDescription?.toString()?.trim().equals(label.trim(), true)
        }.mapNotNull { node ->
            var clickable: AccessibilityNodeInfo? = node
            while (clickable != null && !clickable.isClickable) clickable = clickable.parent
            clickable?.takeIf { it.isEnabled && it.isVisibleToUser }
        }.distinct()
        return candidates.singleOrNull()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    /** Read navigation must scroll a clipped category row fully into view first. */
    fun clickFullyVisibleLabel(label: String): Boolean {
        if(!youtubeMutationAllowed(label)) return false
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        val window = Rect().also(root::getBoundsInScreen)
        val node = findFirst(root) { it.isVisibleToUser && it.text?.toString()?.trim().equals(label, true) } ?: return false
        val bounds = Rect().also(node::getBoundsInScreen)
        if (bounds.height() < 24 || bounds.bottom >= window.bottom - 40 || bounds.top < window.top) return false
        return clickExactLabel(label)
    }

    fun clickViewId(viewId: String): Boolean {
        if(!youtubeMutationAllowed(viewId)) return false
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val root = foregroundRoot() ?: return false
        val node = root.findAccessibilityNodeInfosByViewId(viewId).firstOrNull() ?: return false
        var clickable: AccessibilityNodeInfo? = node
        while (clickable != null && !clickable.isClickable) clickable = clickable.parent
        return clickable?.let { clickPolicyChecked(root, it) } == true
    }

    @RequiresTransaction(reason = "writes into whatever field is focused on screen")
    private suspend fun setSokoStaffPin(pin:String):Boolean {
        val root=foregroundRoot() ?: return false
        val fields=mutableListOf<AccessibilityNodeInfo>();collectEditable(root,fields)
        val input=fields.filter { it.isVisibleToUser && it.isEnabled && it.windowId==root.windowId }.singleOrNull()
        if(!SokoStaffPinSurfacePolicy.allowed(root.packageName?.toString().orEmpty(),collectVisibleLabels(root),input!=null) ||
            !co.sanaa.agent.core.OwnerPower(context).isOn() || pin.isBlank())return false
        // Focus the role-bound Flutter field before editing. An accepted SET_TEXT
        // alone does not prove its controller has received the value.
        input!!.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        input.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        delay(250)
        val bundle=Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,pin) }
        if(!input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,bundle))return false
        repeat(5) {
            delay(200)
            val current=foregroundRoot() ?: return false
            val candidates=mutableListOf<AccessibilityNodeInfo>();collectEditable(current,candidates)
            val field=candidates.filter { it.isVisibleToUser && it.isEnabled && it.windowId==current.windowId }.singleOrNull()
            if(!SokoStaffPinSurfacePolicy.allowed(current.packageName?.toString().orEmpty(),collectVisibleLabels(current),field!=null))return false
            if(SokoStaffPinEntryEvidence.matches(field?.text?.toString().orEmpty(),pin))return true
        }
        Log.i(TAG,"Terminal staff PIN field did not confirm the prepared value; no sign-in submitted")
        return false
    }

    private fun setFirstEditable(text: String): Boolean {
        if(!youtubeMutationAllowed("set_text")) return false
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        val input = findFirst(root) { it.className == "android.widget.EditText" && it.isEditable } ?: return false
        return YouTubeTextEntryGuard(context).write(root.packageName?.toString().orEmpty(), text) {
            val value = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            if (input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, value) &&
                input.text?.toString() == text) return@write true
            input.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            input.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (!input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, value)) return@write false
            input.text?.toString() == text
        }
    }

    fun hasEditableField(): Boolean {
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        return findFirst(root) { it.className == "android.widget.EditText" && it.isEditable } != null
    }

    private fun scroll(action: Int): Boolean {
        if(!youtubeMutationAllowed("scroll")) return false
        val root = AccessibilityAgentService.instance?.rootInActiveWindow ?: return false
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, candidates) { it.isScrollable }
        return candidates.asReversed().any { it.performAction(action) }
    }

    private fun launchPackage(packageName: String, extraFlags: Int = 0): Boolean = runCatching {
        if(packageName == "com.whatsapp" && WhatsAppSessionGuard.held(context)) return false
        if(ownerCredentialSurface())return false
        if(packageName in co.sanaa.agent.core.shorts.YouTubePolicyGuard.PACKAGES &&
            co.sanaa.agent.core.shorts.YouTubePolicyStore(context).state()!=co.sanaa.agent.core.shorts.YouTubePolicyStore.State.OWNER_REVIEWED)return false
        groupChatProof = null
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        (AccessibilityAgentService.instance ?: context).startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or extraFlags)); true
    }.onFailure { Log.e(TAG, "Could not launch $packageName", it) }.getOrDefault(false)

    private fun failed(step: String): Boolean {
        lastWhatsAppNavigationFailure = when {
            WhatsAppSessionGuard.held(context) -> WhatsAppSessionGuard.REASON
            step.startsWith("open exact contact") -> "search_result: no single exact contact result"
            step.startsWith("verify target") -> "conversation_header: target/composer could not be verified"
            step == "open Search" -> "search_surface: search control unavailable after bounded recovery"
            step == "enter contact" || step == "revalidate search after keyboard" -> "search_input: editable search field unavailable"
            else -> "navigation: " + co.sanaa.agent.core.Redactor.redact(step).take(160)
        }
        Log.w(TAG, "WhatsApp contact send failed at: $step")
        return false
    }

    @Volatile var lastWhatsAppNavigationFailure: String = ""
        get() = if (WhatsAppSessionGuard.held(context)) WhatsAppSessionGuard.REASON else field
        private set

    internal suspend fun pause(kind: InteractionKind) = delay(HumanPacing.delayMillis(kind))

    private fun findFirst(root: AccessibilityNodeInfo, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (predicate(root)) return root
        for (index in 0 until root.childCount) root.getChild(index)?.let { findFirst(it, predicate)?.let { match -> return match } }
        return null
    }

    private fun collectEditable(root: AccessibilityNodeInfo, output: MutableList<AccessibilityNodeInfo>) {
        if (root.className == "android.widget.EditText" && root.isEditable) output += root
        for (index in 0 until root.childCount) root.getChild(index)?.let { collectEditable(it, output) }
    }

    private fun collectVisibleLabels(root: AccessibilityNodeInfo): List<String> {
        val output = mutableListOf<Pair<Int, String>>()
        fun walk(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser) {
                val bounds = Rect().also(node::getBoundsInScreen)
                listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
                    .map { raw -> raw.lines().map { it.replace(Regex("[ \\t]+"), " ").trim() }.filter(String::isNotBlank).joinToString("\n") }
                    .filter { it.isNotBlank() }
                    .forEach { output += bounds.top to it }
            }
            for (index in 0 until node.childCount) node.getChild(index)?.let(::walk)
        }
        walk(root)
        return output.sortedBy { it.first }.map { it.second }
    }

    private fun collectNodes(root: AccessibilityNodeInfo, output: MutableList<AccessibilityNodeInfo>, predicate: (AccessibilityNodeInfo) -> Boolean) {
        if (predicate(root)) output += root
        for (index in 0 until root.childCount) root.getChild(index)?.let { collectNodes(it, output, predicate) }
    }

    private fun deliveryState(lines: Collection<String>): String? {
        val joined = lines.joinToString(" ").lowercase()
        return when {
            "read" in joined -> "read"
            "delivered" in joined -> "delivered"
            "sent" in joined -> "sent"
            "pending" in joined -> "pending"
            "failed" in joined -> "failed"
            else -> null
        }
    }

    private fun isWhatsAppChrome(line: String): Boolean {
        val value = line.trim().lowercase()
        return value in setOf("video call", "voice call", "more options", "emoji", "attach", "camera", "send", "message") ||
            value.startsWith("type a message") || value.startsWith("search")
    }

    // ================== FOREGROUND RECOVERY PRIMITIVES (Agent 2) ==================
    // Observation and navigation-only recovery. These helpers NEVER type text into
    // credential surfaces, NEVER dismiss anything carrying account/security/payment
    // semantics, and NEVER force-stop an app — leaving a blocking app means BACK/HOME.
    // launchTargetPackage/recoverToTarget start an app (externally visible) and are
    // therefore transaction-gated; pure reads need no annotation.

    /** Read-only observation of whatever currently owns the foreground window. */
    fun classifyForeground(): ForegroundObservation {
        val service = AccessibilityAgentService.instance
        val root = runCatching { service?.rootInActiveWindow }.getOrNull()
        val pkg = root?.packageName?.toString()?.takeIf { it.isNotBlank() }
        val activityName = root?.className?.toString()?.takeIf { it.isNotBlank() }
        if (runCatching { ScreenController.isSecurelyLocked(context) }.getOrDefault(false)) {
            // A secure keyguard is an owner surface: no detail beyond the fact itself.
            return ForegroundObservation(
                packageName = pkg,
                activityName = activityName,
                isLauncher = false,
                obstructingDialogDetected = false,
                protectedScreenKind = PROTECTED_SECURE_KEYGUARD,
            )
        }
        val labels = runCatching { snapshot().visibleText }.getOrDefault(emptyList())
        return ForegroundObservation(
            packageName = pkg,
            activityName = activityName,
            isLauncher = runCatching { pkg != null && isDefaultLauncher(pkg) }.getOrDefault(false),
            obstructingDialogDetected =
                runCatching { looksLikeObstructingDialog(service, root?.className?.toString()) }.getOrDefault(false),
            protectedScreenKind = ProtectedScreenClassifier.classify(labels)?.let(::protectedKindName),
        )
    }

    private fun protectedKindName(screen: co.sanaa.agent.core.ProtectedScreen): String? = when (screen.kind) {
        ProtectedScreenKind.OTP -> "otp"
        ProtectedScreenKind.CAPTCHA -> "captcha"
        ProtectedScreenKind.BIOMETRIC -> "biometric"
        ProtectedScreenKind.ACCOUNT_LOGIN -> "account_security"
        // Android permission prompts expose a vetted safe dismissal ("Allow" /
        // "While using the app"); they are not owner-handoff surfaces.
        ProtectedScreenKind.ANDROID_PERMISSION, ProtectedScreenKind.UNKNOWN -> null
    }

    /**
     * Semantic-only dismissal candidate: a clickable node labeled OK/Got it/Dismiss/
     * Close/Allow/"While using the app" (case-insensitive). Returns null whenever the
     * surrounding window carries account/security/payment semantics — those surfaces
     * belong to the owner, never to automation.
     */
    fun findDismissibleSafeDialogNode(): AccessibilityNodeInfo? {
        val root = runCatching { AccessibilityAgentService.instance?.rootInActiveWindow }.getOrNull() ?: return null
        if (windowCarriesSensitiveSemantics(root)) return null
        var match: AccessibilityNodeInfo? = null
        walkNodes(root) { node ->
            if (match != null) return@walkNodes
            val labels = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
                .map(::normalizeLabel)
            if (node.isClickable && labels.any { it in SAFE_DISMISS_LABELS }) match = node
        }
        return match
    }

    fun globalBack(): Boolean {
        groupChatProof = null
        return performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    fun globalHome(): Boolean = performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)

    @RequiresTransaction(reason = "foregrounds a target app (externally visible launch)")
    fun launchTargetPackage(packageName: String): Boolean {
        if(ownerCredentialSurface())return false
        if(packageName in co.sanaa.agent.core.shorts.YouTubePolicyGuard.PACKAGES &&
            co.sanaa.agent.core.shorts.YouTubePolicyStore(context).state() != co.sanaa.agent.core.shorts.YouTubePolicyStore.State.OWNER_REVIEWED) return false
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (intent == null) {
            Log.w(TAG, "launchTargetPackage: no launcher intent for $packageName")
            return false
        }
        return runCatching {
            (AccessibilityAgentService.instance ?: context).startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.onFailure { Log.e(TAG, "Could not launch $packageName", it) }.getOrDefault(false)
    }

    /** Read-only confirmation that the expected package owns the foreground window. */
    fun confirmScreenState(expectedPackage: String): Boolean =
        classifyForeground().packageName == expectedPackage

    /**
     * Returns the foreground to [targetPackage] by executing [ForegroundRecoveryPlanner]
     * steps with bounded navigation only: one safe dialog dismissal, at most
     * [maxBackActions] BACK presses, HOME, then a launcher-intent launch confirmed by up
     * to ~8s of foreground polling. Protected screens route to HANDOFF_OWNER and refuse
     * without any interaction — the owner must act on the phone.
     */
    @RequiresTransaction(reason = "recovery launches the allowlisted target app")
    suspend fun recoverToTarget(targetPackage: String, maxBackActions: Int = 2): Boolean {
        if (!isAvailable()) {
            Log.w(TAG, "recoverToTarget: accessibility is not connected")
            return false
        }
        val initial = classifyForeground()
        val experience = co.sanaa.agent.core.RecoveryExperience(context)
        val recoveryScope = "$targetPackage:${initial.packageName}"
        fun observed(verified: Boolean): Boolean {
            runCatching { experience.record(recoveryScope, "bounded_navigation", verified) }
            return verified
        }
        // Prior success is evidence, not permission: always rebuild the safe plan
        // against today's foreground and protected-surface classification.
        if (experience.provenStrategy(recoveryScope) == "bounded_navigation") {
            co.sanaa.agent.core.EvaluationJournal(context).record("known_recovery_reconsidered")
        }
        val plan = ForegroundRecoveryPlanner.planRecoverySteps(
            obs = initial.copy(targetInForeground = initial.packageName == targetPackage),
            maxBackActions = maxBackActions,
        )
        Log.i(TAG, "recoverToTarget target=$targetPackage plan=$plan")
        for (step in plan) {
            when (step) {
                RecoveryStep.DONE -> return observed(true)
                RecoveryStep.HANDOFF_OWNER -> {
                    Log.w(TAG, "recoverToTarget: owner handoff required; no interaction attempted on this surface")
                    return false
                }
                RecoveryStep.DISMISS_SAFE_DIALOG -> {
                    dismissSafeDialogByNode(findDismissibleSafeDialogNode())
                    pause(InteractionKind.APP_LOAD)
                }
                RecoveryStep.GLOBAL_BACK -> { globalBack(); pause(InteractionKind.APP_LOAD) }
                RecoveryStep.GLOBAL_HOME -> { globalHome(); pause(InteractionKind.APP_LOAD) }
                RecoveryStep.LAUNCH_TARGET -> return observed(launchAndConfirm(targetPackage))
            }
            if (classifyForeground().packageName == targetPackage) return observed(true)
        }
        return observed(classifyForeground().packageName == targetPackage)
    }

    private suspend fun launchAndConfirm(targetPackage: String): Boolean {
        if (!launchTargetPackage(targetPackage)) return false
        val settled = waitForForegroundPackage(targetPackage, FOREGROUND_CONFIRM_TIMEOUT_MS)
        return settled != null && settled.packageName == targetPackage
    }

    /** Taps an already-vetted dismissible node; no-op unless clickable. */
    private fun dismissSafeDialogByNode(node: AccessibilityNodeInfo?): Boolean {
        if(!youtubeMutationAllowed("dismiss")) return false
        if (node == null || !node.isClickable) return false
        return runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
    }

    private fun performGlobalAction(action: Int): Boolean {
        if(!youtubeMutationAllowed("global_navigation")) return false
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) return false
        val service = AccessibilityAgentService.instance ?: return false
        return runCatching { service.performGlobalAction(action) }.getOrDefault(false)
    }

    private fun isDefaultLauncher(packageName: String): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            ?: return false
        return resolved.activityInfo.packageName == packageName
    }

    private fun looksLikeObstructingDialog(service: android.accessibilityservice.AccessibilityService?, rootClassName: String?): Boolean {
        if (rootClassName?.contains("dialog", ignoreCase = true) == true) return true
        val focusedAppWindows = service?.windows.orEmpty().count {
            it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused
        }
        return focusedAppWindows > 1
    }

    private fun windowCarriesSensitiveSemantics(root: AccessibilityNodeInfo): Boolean =
        collectVisibleLabels(root).any { line ->
            val value = line.lowercase()
            SENSITIVE_DIALOG_TERMS.any { term -> value.contains(term) }
        }

    private fun normalizeLabel(value: String): String =
        value.trim().lowercase().replace(Regex("\\s+"), " ")



    /**
     * STRUCTURAL side-effect boundary: every device-writing primitive above is private;
     * the ONLY way production code may invoke them is inside [transacted], i.e. within a
     * universal transaction's act lambda. Wrapper/alias/callable-reference attempts from
     * arbitrary code fail to compile because these members are not on the public surface.
     */
    interface TransactionScope {
        suspend fun sendFinanceOtp(phone: String, message: String, canDispatch: () -> Boolean): Boolean = false
        suspend fun sendToWhatsAppPhone(phone: String, message: String): Boolean
        suspend fun sendToWhatsAppContact(contact: String, message: String): Boolean
        suspend fun sendToWhatsAppGroup(group: String, message: String): Boolean
        suspend fun sendWhatsAppAttachment(target: String, uri: Uri, mimeType: String, caption: String, canSend: () -> Boolean = { true }): Boolean
        suspend fun sendInCurrentChat(message: String, expectedTarget: String): Boolean = false
        suspend fun sendInCurrentChat(message: String): Boolean
        suspend fun postWhatsAppTextStatus(message: String): Boolean
        suspend fun postWhatsAppMediaStatus(uri: Uri, mimeType: String, caption: String): Boolean
        suspend fun publishGroupVideo(id:String,target:String,uri:Uri,digest:String,duration:String,
            description:String,caption:String,permitted:()->Boolean,unavailable:()->Unit):Boolean=false
        suspend fun postScheduledWhatsAppStatus(uri: Uri, mimeType: String, caption: String, canSend: () -> Boolean): Boolean = false
        suspend fun publishInstagram(account:String,caption:String):Boolean
        suspend fun publishYouTubeShort(channel: String, title: String, description: String): Boolean
        suspend fun postTikTokStory(imageUrl: String, caption: String, mediaBindingKey: String): Boolean
        suspend fun postTikTok(imageUrl: String, caption: String, publish: Boolean, mediaBindingKey: String = ""): Boolean
        suspend fun postScheduledTikTok(imageUrl: String, caption: String, mediaBindingKey: String, canDispatch: () -> Boolean): Boolean = false
        suspend fun publishScheduledYouTubeShort(channel: String, title: String, description: String, canDispatch: () -> Boolean): Boolean = false
        suspend fun updateSokoListing(currentTitle: String, newTitle: String, newDescription: String): Boolean
        suspend fun saveEditForm(): Boolean
        fun setFirstEditable(text: String): Boolean
    }

    /** Runs [block] with the private transaction primitives as receiver. */
    override suspend fun <T> transacted(block: suspend TransactionScope.() -> T): T = block(TransactionScopeImpl())

    private inner class TransactionScopeImpl : TransactionScope {
        override suspend fun sendFinanceOtp(phone: String, message: String, canDispatch: () -> Boolean): Boolean =
            this@AccessibilityActions.sendFinanceOtp(phone, message, canDispatch)
        override suspend fun publishInstagram(account:String,caption:String):Boolean = InstagramDeviceSurface.dispatchPrepared(account,caption)
        override suspend fun sendToWhatsAppPhone(phone: String, message: String): Boolean =
            this@AccessibilityActions.sendToWhatsAppPhone(phone, message)
        override suspend fun sendToWhatsAppContact(contact: String, message: String): Boolean =
            this@AccessibilityActions.sendToWhatsAppContact(contact, message)
        override suspend fun sendToWhatsAppGroup(group: String, message: String): Boolean =
            this@AccessibilityActions.sendToWhatsAppGroup(group, message)
        override suspend fun sendWhatsAppAttachment(target: String, uri: Uri, mimeType: String, caption: String, canSend: () -> Boolean): Boolean =
            this@AccessibilityActions.sendWhatsAppAttachment(target, uri, mimeType, caption, canSend)
        override suspend fun sendInCurrentChat(message: String, expectedTarget: String): Boolean =
            this@AccessibilityActions.sendInCurrentChatGuarded(message) { isExactWhatsAppConversation(expectedTarget) }
        override suspend fun sendInCurrentChat(message: String): Boolean =
            this@AccessibilityActions.sendInCurrentChat(message)
        override suspend fun postWhatsAppTextStatus(message: String): Boolean =
            this@AccessibilityActions.postWhatsAppTextStatus(message)
        override suspend fun publishGroupVideo(id:String,target:String,uri:Uri,digest:String,duration:String,
            description:String,caption:String,permitted:()->Boolean,unavailable:()->Unit):Boolean =
            this@AccessibilityActions.publishGroupVideo(id,target,uri,digest,duration,description,caption,permitted,unavailable)
        override suspend fun postScheduledWhatsAppStatus(uri: Uri, mimeType: String, caption: String, canSend: () -> Boolean): Boolean =
            this@AccessibilityActions.postWhatsAppMediaStatus(uri,mimeType,caption,canSend)
        override suspend fun postWhatsAppMediaStatus(uri: Uri, mimeType: String, caption: String): Boolean =
            this@AccessibilityActions.postWhatsAppMediaStatus(uri, mimeType, caption)
        override suspend fun publishYouTubeShort(channel: String, title: String, description: String): Boolean =
            this@AccessibilityActions.publishYouTubeShort(channel,title,description)
        override suspend fun postTikTokStory(imageUrl: String, caption: String, mediaBindingKey: String): Boolean =
            this@AccessibilityActions.postTikTok(imageUrl, caption, true, mediaBindingKey, story = true)
        override suspend fun postTikTok(imageUrl: String, caption: String, publish: Boolean, mediaBindingKey: String): Boolean =
            this@AccessibilityActions.postTikTok(imageUrl, caption, publish, mediaBindingKey)
        override suspend fun postScheduledTikTok(imageUrl: String, caption: String, mediaBindingKey: String, canDispatch: () -> Boolean): Boolean =
            this@AccessibilityActions.postTikTok(imageUrl,caption,true,mediaBindingKey,canDispatch=canDispatch)
        override suspend fun publishScheduledYouTubeShort(channel: String, title: String, description: String, canDispatch: () -> Boolean): Boolean =
            ShortsDeviceSurface(context,this@AccessibilityActions).dispatch(channel,title,description,canDispatch)
        override suspend fun updateSokoListing(currentTitle: String, newTitle: String, newDescription: String): Boolean =
            this@AccessibilityActions.updateSokoListing(currentTitle, newTitle, newDescription)
        override suspend fun saveEditForm(): Boolean = this@AccessibilityActions.saveEditForm()
        override fun setFirstEditable(text: String): Boolean = this@AccessibilityActions.setFirstEditable(text)
    }

    @RequiresTransaction(reason = "public YouTube Short publication")
    private suspend fun publishYouTubeShort(channel: String, title: String, description: String): Boolean =
        ShortsDeviceSurface(context,this).dispatch(channel,title,description)

    companion object {
        private const val TAG = "SanaaAgentActions"
        private const val SOKO_PACKAGE = "com.soko24.soko_seller_terminal"
        private const val SOKO_BUYER_PACKAGE = "com.sanaa.soko24u.buyer"
        private const val PROTECTED_SECURE_KEYGUARD = "secure_keyguard"
        private const val FOREGROUND_CONFIRM_TIMEOUT_MS = 8_000L

        /** Labels considered safe to tap for dismissing a dialog. Anything else is not touched. */
        private val SAFE_DISMISS_LABELS = setOf("ok", "okay", "got it", "dismiss", "close", "allow", "while using the app")

        /** Surfaces containing these semantics are never dismissed by automation. */
        private val SENSITIVE_DIALOG_TERMS = listOf(
            "password", "passcode", "pin", "otp", "one-time", "verification code",
            "captcha", "sign in", "log in", "login", "bank", "payment", "card number",
            "security", "account", "fingerprint", "face unlock", "verify your identity",
        )
    }
}
