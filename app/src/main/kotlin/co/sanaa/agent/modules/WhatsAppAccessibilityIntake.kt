package co.sanaa.agent.modules

import android.app.Notification

/** Only a structured, fresh WhatsApp-owned event can share notification intake. */
internal object WhatsAppAccessibilityIntake {
    fun eligible(packageName: String, creator: String?, shortcut: String?, messageAt: Long, now: Long): Boolean =
        packageName == "com.whatsapp" && creator == "com.whatsapp" && !shortcut.isNullOrBlank() &&
            messageAt > 0 && now - messageAt in 0..3_600_000L

    fun read(context: android.content.Context, notification: Notification, now: Long): List<WhatsAppInbound> {
        val creator=notification.contentIntent?.creatorPackage
        val shortcut=notification.shortcutId
        val parsed=WhatsAppNotificationParser.parseAll(notification).filter {
            eligible("com.whatsapp",creator,shortcut,it.messageTimestamp,now)
        }
        if(parsed.isEmpty()) return emptyList()
        return parsed.map { incoming -> incoming.copy(conversationIdentity=
            WhatsAppConversationRoutes.registerOwnedNotification(context,notification,incoming)) }
    }
}
