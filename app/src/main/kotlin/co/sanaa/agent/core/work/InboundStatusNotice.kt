package co.sanaa.agent.core.work

import co.sanaa.agent.modules.WhatsAppNotificationParser

/** A queued system notice is not a customer inquiry or proof of a reply.
 * Recheck only this exact observed trusted-notification form at normal execution;
 * do not sweep review rows, resolve uncertainty or settle conversation coverage. */
internal object InboundStatusNotice {
    fun matches(item: WorkItem): Boolean = item.kind == WorkKind.WA_REPLY_INBOUND &&
        item.payload.optBoolean("inbound") && item.payload.optBoolean("trusted_whatsapp_notification") &&
        !item.payload.optBoolean("is_group") && !item.payload.optBoolean("is_missed_call") &&
        !item.payload.optBoolean("manager_command_candidate") &&
        WhatsAppNotificationParser.isStatusStickerReaction(item.payload.optString("message"))
}
