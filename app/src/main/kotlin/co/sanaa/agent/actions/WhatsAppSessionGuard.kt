package co.sanaa.agent.actions

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.owner.OwnerActionChallenge
import co.sanaa.agent.notifications.NotificationReporter
import co.sanaa.agent.modules.WhatsAppConversationRoutes

/**
 * Negative access evidence for the regular WhatsApp package only. Nothing here
 * proves a recipient or grants permission to send. Never inspect registration
 * input, account numbers, message text or credentials.
 */
internal object WhatsAppSessionGuard {
    private const val PACKAGE = WhatsAppSessionEvidence.PACKAGE
    const val REASON = "whatsapp_session_required: Check the intended account in regular WhatsApp, open Chats, then confirm in Amara Settings under WhatsApp Autopilot."
    private const val STORE = "whatsapp_session_review"
    private const val INCIDENT = "incident"
    private const val REVIEWED = "reviewed_at"
    private const val NOTIFICATION = 730021
    private const val RECENT_HOME_MS = 300_000L
    private data class Home(val episode: String, val at: Long)
    // A restart, rebind or another registration window invalidates this observation.
    private var home: Home? = null
    @Volatile private var lastProbe = -1L
    private fun prefs(context: Context) = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)

    @Synchronized fun held(context: Context) = prefs(context).contains(INCIDENT)
    @Synchronized internal fun lastReviewedAt(context: Context): Long = prefs(context).getLong(REVIEWED, 0L)

    // Android may re-deliver an old active notification after listener reconnect.
    // Re-admission time cannot prove the original message belongs to this session.
    @Synchronized fun workBlocker(context: Context, createdAt: Long,
                                  observedAt: Long = createdAt, messageAt: Long = createdAt): String? {
        val state = prefs(context)
        return when {
            held(context) -> REASON
            state.contains(REVIEWED) && minOf(createdAt, observedAt, messageAt) <= state.getLong(REVIEWED, 0L) ->
                "whatsapp_prior_session: Earlier WhatsApp work stays held after account review."
            else -> null
        }
    }

    @Synchronized fun invalidateHome() { home = null; lastProbe = -1L }

    /** Called only for WhatsApp state/content events. A root must belong to this window. */
    fun observe(context: Context, event: AccessibilityEvent, active: () -> AccessibilityNodeInfo?) {
        if (event.packageName?.toString() != PACKAGE || event.windowId < 0) return
        val stateChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!stateChange && event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return
        val activity = event.className?.toString()
        val known = stateChange && activity in WhatsAppSessionEvidence.registration
        val now = SystemClock.elapsedRealtime()
        if (!known) {
            if (!held(context)) return
            if (!stateChange && now - lastProbe in 0L until 1_000L) return
            lastProbe = now
        }
        val root = active() ?: return
        if (root.packageName?.toString() != PACKAGE || root.windowId != event.windowId) return
        if (known && WhatsAppSessionEvidence.registrationWindow(event.packageName?.toString(), activity, event.windowId, root.packageName?.toString(), root.windowId)) {
            latch(context)
        } else if (held(context) && root.refresh() && root.windowId == event.windowId &&
            root.packageName?.toString() == PACKAGE) {
            when {
                WhatsAppSessionEvidence.registrationControls { visible(root, it) } -> latch(context)
                WhatsAppSessionEvidence.chatsHome { visible(root, it) } -> sawHome(context, now)
            }
        }
    }

    private fun visible(root: AccessibilityNodeInfo, id: String) =
        root.findAccessibilityNodeInfosByViewId("$PACKAGE:id/$id").any {
            it.isVisibleToUser && it.windowId == root.windowId && it.packageName?.toString() == PACKAGE
        }

    /** Cold bind may miss the original state event. Check only registration-specific roles. */
    fun blockedOnScreen(context: Context, root: AccessibilityNodeInfo): Boolean {
        if (root.packageName?.toString() != PACKAGE) return false
        if (root.windowId >= 0 && WhatsAppSessionEvidence.registrationControls { visible(root, it) }) latch(context)
        return held(context)
    }

    @Synchronized internal fun latch(context: Context): Boolean {
        val state = prefs(context)
        val first = !state.contains(INCIDENT)
        if (!first && home == null) return false
        invalidateHome()
        WhatsAppConversationRoutes.clearSession()
        // Invalidate any outstanding challenge on renewed loss of access.
        state.edit().putString(INCIDENT, java.util.UUID.randomUUID().toString()).apply()
        if (first) runCatching {
            NotificationReporter(context).report("WhatsApp needs an account check",
                REASON.substringAfter(": "), NotificationReporter.Priority.ACTION_NEEDED, NOTIFICATION)
        }
        return first
    }

    @Synchronized internal fun sawHome(context: Context, now: Long) {
        val episode = prefs(context).getString(INCIDENT, null) ?: return
        home = Home(episode,now)
    }

    @Synchronized internal fun reviewRequest(context: Context, shop: String, now: Long = SystemClock.elapsedRealtime()): OwnerActionChallenge.Request {
        val seen = checkNotNull(home)
        check(shop.isNotBlank() && now - seen.at in 0..RECENT_HOME_MS && seen.episode == prefs(context).getString(INCIDENT,null))
        return OwnerActionChallenge.Request(OwnerActionChallenge.Purpose.REVIEW_WHATSAPP_SESSION, shop, 1,
            ContentHashing.hash("$PACKAGE|$shop|${seen.episode}|${seen.at}"))
    }

    /** The owner verifies the intended number in WhatsApp. A home screen alone never unlocks work. */
    @Synchronized internal fun recordReview(context: Context, shop: String, request: OwnerActionChallenge.Request,
                                             now: Long = SystemClock.elapsedRealtime()) {
        check(reviewRequest(context, shop, now) == request)
        WhatsAppConversationRoutes.clearSession()
        val state = prefs(context)
        if (!state.edit().remove(INCIDENT).putLong(REVIEWED, System.currentTimeMillis()).commit()) {
            // SharedPreferences can change in-memory state before reporting a disk failure.
            state.edit().putString(INCIDENT, java.util.UUID.randomUUID().toString()).apply()
            invalidateHome()
            error("WHATSAPP_REVIEW_NOT_SAVED")
        }
        invalidateHome()
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION) }
    }
}
