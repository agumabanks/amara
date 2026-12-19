package co.sanaa.agent.modules

import android.app.PendingIntent
import android.content.Context
import co.sanaa.agent.actions.WhatsAppSessionGuard
import android.service.notification.StatusBarNotification
import co.sanaa.agent.core.ContentHashing

/** WhatsApp-owned launch tokens, never name-based links or guessed contact IDs. */
object WhatsAppConversationRoutes {
    private const val PACKAGE = "com.whatsapp"
    private const val LIFETIME_MS = 24 * 3_600_000L
    private data class Route(val app: Context, val intent: PendingIntent, val originalAt: Long,
                             val expectedName: String?)

    // The guard's monitor serializes registration and the last launch check with
    // account loss and owner review. Never hold it while querying the listener.
    private val routes = mutableMapOf<String, Route>()
    internal fun clearSession() = synchronized(WhatsAppSessionGuard) { routes.clear() }

    fun identity(shortcut: String?, notificationKey: String, isGroup: Boolean): String =
        "wa-origin:" + java.security.MessageDigest.getInstance("SHA-256").digest("${if(isGroup) "group" else "direct"}|${shortcut?.takeIf { it.isNotBlank() } ?: notificationKey}".toByteArray()).joinToString("") { "%02x".format(it) }

    /** Intake retains its identity when launch permission is withheld. */
    internal fun register(context: Context, sbn: StatusBarNotification, incoming: WhatsAppInbound): String {
        val id = identity(sbn.notification.shortcutId, sbn.key, incoming.isGroup)
        if (sbn.packageName == PACKAGE) {
            remember(context, id, sbn.notification.contentIntent, sbn.postTime,
                incoming.messageTimestamp, incoming.target)
        }
        return id
    }

    /** Accessibility events lack an sbn key. Use only a verified shortcut. */
    internal fun registerOwnedNotification(context: Context, notification: android.app.Notification,
                                            incoming: WhatsAppInbound): String {
        require(!notification.shortcutId.isNullOrBlank())
        val id = identity(notification.shortcutId, "", incoming.isGroup)
        remember(context, id, notification.contentIntent, incoming.messageTimestamp,
            incoming.messageTimestamp, null)
        return id
    }

    private fun remember(context: Context, id: String, intent: PendingIntent?, postedAt: Long,
                         messageAt: Long, expectedName: String?) {
        if (intent == null || intent.creatorPackage != PACKAGE) return
        synchronized(WhatsAppSessionGuard) {
            val now = System.currentTimeMillis()
            routes.entries.removeIf { now - it.value.originalAt !in 0 until LIFETIME_MS }
            // Legacy notifications only have postTime. After an account change,
            // workBlocker requires the original message time independently.
            if (postedAt !in 1..now || messageAt !in 0..now ||
                WhatsAppSessionGuard.workBlocker(context, now, postedAt, messageAt) != null) return
            val original = minOf(postedAt, messageAt.takeIf { it > 0 } ?: postedAt)
            if (now - original >= LIFETIME_MS) return
            val current = routes[id]
            if (current != null && (current.originalAt > original ||
                current.originalAt == original && current.expectedName != null && expectedName == null)) return
            routes[id] = Route(context.applicationContext, intent, original, expectedName)
        }
    }

    private fun current(id: String, now: Long): Route? {
        val route = routes[id] ?: return null
        if (now - route.originalAt !in 0 until LIFETIME_MS || route.intent.creatorPackage != PACKAGE ||
            WhatsAppSessionGuard.workBlocker(route.app, route.originalAt) != null) {
            routes.remove(id)
            return null
        }
        return route
    }

    fun open(id: String): Boolean {
        if (!available(id)) co.sanaa.agent.services.AgentNotificationListenerService.instance?.refreshWhatsAppRoutes()
        return launch(id, null)
    }

    fun openWithIdentity(id: String, expectedName: String, expectedPackage: String): Boolean =
        expectedPackage == PACKAGE && launch(id, expectedName)

    private fun launch(id: String, expectedName: String?): Boolean = synchronized(WhatsAppSessionGuard) {
        val route = current(id, System.currentTimeMillis()) ?: return false
        if (expectedName != null && route.expectedName != expectedName) return false
        try {
            route.intent.send()
            true
        } catch (_: PendingIntent.CanceledException) {
            routes.remove(id)
            false
        }
    }

    fun available(id: String, now: Long = System.currentTimeMillis()): Boolean =
        synchronized(WhatsAppSessionGuard) { current(id, now) != null }

    fun routeIdentityHash(id: String): String? = synchronized(WhatsAppSessionGuard) {
        current(id, System.currentTimeMillis())?.expectedName?.let { ContentHashing.hash("$id:$it:$PACKAGE") }
    }
}
