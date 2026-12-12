package co.sanaa.agent.modules

import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.WhatsAppChatContext

/** Native observation boundary for preparation. Sending independently verifies
 * its destination through AccessibilityActions and SideEffectRunner. */
interface WhatsAppReplyOriginSurface {
    suspend fun open(identity:String,target:String,incoming:String):Boolean
    fun verified(target:String,incoming:String):Boolean
    suspend fun read(target:String,incoming:String):WhatsAppChatContext?
    suspend fun readForPreparation(target:String,incoming:String):WhatsAppChatContext? = read(target,incoming)
}
internal class NativeWhatsAppReplyOriginSurface(private val actions:AccessibilityActions):WhatsAppReplyOriginSurface {
    override suspend fun open(identity:String,target:String,incoming:String)=actions.openWhatsAppOrigin(identity,target,incoming)
    override fun verified(target:String,incoming:String)=actions.isVerifiedWhatsAppOrigin(target,incoming)
    override suspend fun readForPreparation(target:String,incoming:String) = WhatsAppReplySnapshot.stable(
        read = { read(target,incoming) },
        settle = {
            kotlinx.coroutines.delay(240)
            co.sanaa.agent.services.AccessibilityAgentService.instance?.refreshScreenObservation()
        })
    override suspend fun read(target:String,incoming:String)=actions.readWhatsAppOriginConversation(target,incoming,maxScrolls=0)
}

/** Wait for the routed message list to finish loading before drafting. Never
 * replace a draft's original evidence after preparation or a change of content. */
internal object WhatsAppReplySnapshot {
    suspend fun stable(read:suspend () -> WhatsAppChatContext?, settle:suspend () -> Unit):WhatsAppChatContext? {
        var previous:WhatsAppChatContext? = null
        repeat(5) { attempt ->
            if (attempt > 0) settle()
            val current = read() ?: return null
            if (current.alreadyAnswered) return current
            val prior = previous
            if (prior != null) {
                if (prior.target != current.target || prior.isGroup != current.isGroup) return null
                if (ConversationContextWindow.unchangedBeforeSend(prior.beforeSendEvidence(),current.beforeSendEvidence()))
                    return current
                if (prior.latestMessageComplete && current.latestMessageComplete &&
                    (prior.latestMessageText != current.latestMessageText ||
                        prior.latestMessageOutgoing != current.latestMessageOutgoing)) return null
            }
            previous = current
        }
        return null
    }
}
