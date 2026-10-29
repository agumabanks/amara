package co.sanaa.agent.modules

import android.app.PendingIntent
import android.service.notification.StatusBarNotification
import co.sanaa.agent.core.ContentHashing

/** WhatsApp-owned launch tokens, never name-based links or guessed contact IDs. */
object WhatsAppConversationRoutes {
    private data class Route(val intent: PendingIntent, val expiresAt: Long, val expectedName: String?, val targetPackage: String?)
    private val routes = java.util.concurrent.ConcurrentHashMap<String, Route>()
    fun identity(shortcut: String?, notificationKey: String, isGroup: Boolean): String =
        "wa-origin:" + java.security.MessageDigest.getInstance("SHA-256").digest("${if(isGroup) "group" else "direct"}|${shortcut?.takeIf { it.isNotBlank() } ?: notificationKey}".toByteArray()).joinToString("") { "%02x".format(it) }

    /**
     * WG-03: Register a route with expected identity for later verification.
     */
    fun register(sbn: StatusBarNotification, isGroup: Boolean, expectedName: String? = null, targetPackage: String? = null): String {
        val id=identity(sbn.notification.shortcutId,sbn.key,isGroup)
        val intent=sbn.notification.contentIntent
        val now=System.currentTimeMillis()
        routes.entries.removeIf { it.value.expiresAt < now }
        if (intent != null && intent.creatorPackage == "com.whatsapp" && sbn.packageName == "com.whatsapp" &&
            (targetPackage == null || targetPackage == "com.whatsapp"))
            routes[id] = Route(intent, now + 24 * 3_600_000L, expectedName, "com.whatsapp")
        return id
    }

    /** Accessibility events lack an sbn key: require the same WhatsApp shortcut
     * used by listener identity, never invent an alternate event identity. */
    internal fun registerOwnedNotification(notification: android.app.Notification, isGroup: Boolean): String {
        require(!notification.shortcutId.isNullOrBlank())
        val intent=requireNotNull(notification.contentIntent)
        require(intent.creatorPackage == "com.whatsapp")
        val id=identity(notification.shortcutId,"",isGroup)
        val now=System.currentTimeMillis()
        routes.entries.removeIf { it.value.expiresAt < now }
        routes[id]=Route(intent,now + 24 * 3_600_000L,null,"com.whatsapp")
        return id
    }

    /**
     * WG-03: Open a route with identity verification.
     * Returns the route ID if successful, null if the route is invalid or expired.
     */
    fun open(id: String): Boolean {
        if(routes[id]?.expiresAt?.let { it > System.currentTimeMillis() } != true)
            co.sanaa.agent.services.AgentNotificationListenerService.instance?.refreshWhatsAppRoutes()
        val route=routes[id] ?: return false
        if(route.expiresAt<System.currentTimeMillis()) { routes.remove(id);return false }
        return try { route.intent.send();true } catch (_: PendingIntent.CanceledException) { routes.remove(id);false }
    }

    /**
     * WG-03: Open a route with full identity binding.
     * Verifies that the route matches the expected group/package before opening.
     */
    fun openWithIdentity(id: String, expectedName: String, expectedPackage: String): Boolean {
        val route = routes[id] ?: return false
        if (route.expiresAt < System.currentTimeMillis()) { routes.remove(id); return false }
        // Verify identity match
        if (route.expectedName != expectedName) return false
        if (route.targetPackage != expectedPackage || route.intent.creatorPackage != expectedPackage) return false
        return try { route.intent.send(); true } catch (_: PendingIntent.CanceledException) { routes.remove(id); false }
    }

    /**
     * WG-03: Get route identity hash for verification.
     */
    fun available(id: String, now: Long = System.currentTimeMillis()): Boolean =
        routes[id]?.let { it.expiresAt > now && it.intent.creatorPackage == "com.whatsapp" && it.targetPackage == "com.whatsapp" } == true

    fun routeIdentityHash(id: String): String? {
        return routes[id]?.takeIf { it.expectedName != null && it.targetPackage != null }
            ?.let { ContentHashing.hash("$id:${it.expectedName}:${it.targetPackage}") }
    }
}
