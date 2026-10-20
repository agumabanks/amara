package co.sanaa.agent.modules

import android.app.Notification
import android.os.Bundle

data class WhatsAppInbound(
    val sender: String,
    val message: String,
    val conversation: String,
    val isGroup: Boolean,
    val isMissedCall: Boolean = false,
    val messageTimestamp: Long = 0L,
    val conversationIdentity: String = "",
    val senderPhone: String = "",
) {
    val target: String get() = WhatsAppNotificationParser.cleanConversationTitle(if (isGroup) conversation else sender)
    val signature: String get() = "$conversationIdentity|$sender|$conversation|$message|$isMissedCall|$messageTimestamp"
}

object WhatsAppNotificationParser {
    internal fun cleanConversationTitle(value: String): String = value
        .replace(Regex("\\s+\\(\\d+ messages?\\)$", RegexOption.IGNORE_CASE), "").trim()

    fun parse(notification: Notification): WhatsAppInbound? {
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        return parse(notification.extras ?: Bundle.EMPTY)
    }

    @Suppress("DEPRECATION")
    fun parseAll(notification: Notification): List<WhatsAppInbound> {
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return emptyList()
        val extras = notification.extras ?: Bundle.EMPTY
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES).orEmpty().filterIsInstance<Bundle>()
        if (messages.isEmpty()) return listOfNotNull(parse(extras))
        return messages.mapNotNull { message ->
            val single = Bundle(extras)
            single.putParcelableArray(Notification.EXTRA_MESSAGES, arrayOf(message))
            parse(single)
        }.distinctBy { it.signature }.sortedBy { it.messageTimestamp }
    }

    /** Account for rejected entries even when another entry in the same snapshot parses. */
    @Suppress("DEPRECATION")
    fun discardedReasons(notification: Notification): List<String> {
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return listOf("grouped_notification_snapshot")
        val extras = notification.extras ?: Bundle.EMPTY
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES).orEmpty().filterIsInstance<Bundle>()
        val candidates = if (messages.isEmpty()) listOf(extras) else messages.map { message ->
            Bundle(extras).apply { putParcelableArray(Notification.EXTRA_MESSAGES, arrayOf(message)) }
        }
        return candidates.mapNotNull { candidate ->
            if (parse(candidate) != null) return@mapNotNull null
            val message = candidate.getParcelableArray(Notification.EXTRA_MESSAGES)?.lastOrNull() as? Bundle
            val sender = (if (android.os.Build.VERSION.SDK_INT >= 28)
                (message?.getParcelable("sender_person") as? android.app.Person)?.name?.toString().orEmpty() else "")
                .ifBlank { message?.getCharSequence("sender")?.toString().orEmpty() }
            val text = message?.getCharSequence("text")?.toString().orEmpty()
                .ifBlank { candidate.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty() }
            when {
                message != null && sender.isBlank() -> "owner_message_echo"
                isNonConversationalEvent(text) || text.startsWith("Sending message", true) ||
                    text.startsWith("Sending file", true) -> "non_customer_notification"
                else -> "no_readable_incoming_message"
            }
        }
    }

    @Suppress("DEPRECATION")
    internal fun parse(extras: Bundle): WhatsAppInbound? {
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val latestMessage = extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.lastOrNull() as? Bundle
        // A snapshot's fallback text can belong to another message. Never attach
        // those words to a structured incoming whose own body is absent.
        val text = if (latestMessage != null) latestMessage.getCharSequence("text")?.toString()?.trim().orEmpty()
            else extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val messageSender = (if (android.os.Build.VERSION.SDK_INT >= 28) {
            (latestMessage?.getParcelable("sender_person") as? android.app.Person)?.name?.toString()?.trim().orEmpty()
        } else "").ifBlank { latestMessage?.getCharSequence("sender")?.toString()?.trim().orEmpty() }
        // MessagingStyle uses a null sender for the phone owner's own messages.
        // Only legacy notifications without structured messages may fall back to the title.
        if (latestMessage != null && messageSender.isBlank()) return null
        val sender = messageSender.ifBlank { title.substringBefore(" @ ").substringBefore(":").trim() }
        val inferredGroup = if (extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION))
            extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) else conversationTitle.isNotBlank() || title.contains(" @ ")
        val conversation = conversationTitle.ifBlank { title.substringAfter(" @ ", title).trim() }.ifBlank { sender }
        val missedCall = isMissedCallEvent(text) || (text.isBlank() && isMissedCallEvent(title))
        if (sender.isBlank() || (text.isBlank() && !missedCall)) return null
        if (sender.equals("WhatsApp", true) || text.startsWith("Sending message", true) ||
            text.startsWith("Sending file", true)) return null
        if (!missedCall && isNonConversationalEvent(text)) return null
        return WhatsAppInbound(cleanConversationTitle(sender), text, cleanConversationTitle(conversation), inferredGroup, missedCall, latestMessage?.getLong("time", 0L) ?: 0L, senderPhone = if (android.os.Build.VERSION.SDK_INT >= 28)
            (latestMessage?.getParcelable("sender_person") as? android.app.Person)?.uri?.takeIf { it.startsWith("tel:") }?.removePrefix("tel:").orEmpty() else "")
    }

    /** WhatsApp also emits status engagement, reaction, and media-placeholder
     * notifications. They contain no customer words Amara can answer safely. */
    internal fun isNonConversationalEvent(text: String): Boolean {
        val clean = text.trim().lowercase()
        return clean.matches(Regex("^(?:liked|reacted .+) (?:your status|to .+)$")) ||
            isStatusStickerReaction(text)
    }

    /** Exact WhatsApp system wording observed opening Status playback, not chat.
     * Never discard arbitrary customer words or an emoji-only chat message. */
    internal fun isStatusStickerReaction(text: String): Boolean {
        val match = Regex("^Reacted to your status using your (.+) sticker$", RegexOption.IGNORE_CASE)
            .matchEntire(text.trim()) ?: return false
        val reaction = match.groupValues[1].trim()
        fun pictograph(cp: Int) = cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF
        val points = reaction.codePoints().toArray()
        return points.any(::pictograph) && points.all { cp ->
            pictograph(cp) || cp == 0x200D || cp in 0xFE0E..0xFE0F || Character.isWhitespace(cp)
        }
    }

    internal fun isUnreadableMedia(text:String):Boolean = text.trim().matches(
        Regex("^(?:[📷🎤📹]\\s*)?(?:sent (?:a photo|[0-9]+ photos?|[0-9]+ videos?)|voice message|audio|video|photo|sticker|gif)(?:\\s*\\([^)]*\\))?$",RegexOption.IGNORE_CASE))

    internal fun isMissedCallEvent(text: String): Boolean = text.trim().matches(
        Regex("^(?:[0-9]+\\s+)?missed (?:(?:voice|video) )?calls?$", RegexOption.IGNORE_CASE))

    fun parseAccessibility(raw: String): WhatsAppInbound? {
        val clean = raw.trim()
        if (clean.isBlank()) return null
        val separator = clean.indexOf(':')
        val sender = if (separator > 0) clean.substring(0, separator).trim() else "Unknown"
        val message = if (separator > 0) clean.substring(separator + 1).trim() else clean
        return WhatsAppInbound(sender, message, sender, false, isMissedCallEvent(message))
    }
}
