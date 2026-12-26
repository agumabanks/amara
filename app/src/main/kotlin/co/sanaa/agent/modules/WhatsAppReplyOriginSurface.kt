package co.sanaa.agent.modules

import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.WhatsAppChatContext

/** Native observation boundary for preparation. Sending independently verifies
 * its destination through AccessibilityActions and SideEffectRunner. */
interface WhatsAppReplyOriginSurface {
    val preparationHold:String? get()=null
    suspend fun open(identity:String,target:String,incoming:String):Boolean
    fun verified(target:String,incoming:String):Boolean
    suspend fun read(target:String,incoming:String):WhatsAppChatContext?
    suspend fun readForPreparation(target:String,incoming:String):WhatsAppChatContext? = read(target,incoming)
}
internal class NativeWhatsAppReplyOriginSurface(private val actions:AccessibilityActions):WhatsAppReplyOriginSurface {
    override suspend fun open(identity:String,target:String,incoming:String)=actions.openWhatsAppOrigin(identity,target,incoming)
    override fun verified(target:String,incoming:String)=actions.isVerifiedWhatsAppOrigin(target,incoming)
    override var preparationHold:String?=null
        private set
    override suspend fun readForPreparation(target:String,incoming:String):WhatsAppChatContext? {
        preparationHold=null
        val service=co.sanaa.agent.services.AccessibilityAgentService.instance ?: return null
        val window=service.rootInActiveWindow?.windowId?.takeIf { it>=0 } ?: return null
        return WhatsAppReplySnapshot.stable(
            read = {
                if(service.rootInActiveWindow?.windowId!=window ||
                    co.sanaa.agent.core.DeviceActivityMonitor.isUserLikelyActive())null
                else read(target,incoming)?.takeIf { service.rootInActiveWindow?.windowId==window }
            },
            settle = {
                // Invalidate stale accessibility nodes before waiting for a fresh tree.
                service.refreshScreenObservation()
                kotlinx.coroutines.delay(240)
            },
            hold = { preparationHold=it })
    }
    override suspend fun read(target:String,incoming:String)=actions.readWhatsAppOriginConversation(target,incoming,maxScrolls=0)
}

/** Wait for the routed message list to finish loading before drafting. Never
 * replace a draft's original evidence after preparation or a change of content. */
internal object WhatsAppReplySnapshot {
    suspend fun stable(read:suspend () -> WhatsAppChatContext?, settle:suspend () -> Unit,
        hold:(String)->Unit = {}):WhatsAppChatContext? {
        var previous:WhatsAppChatContext? = null
        repeat(5) { attempt ->
            if (attempt > 0) settle()
            val current = read() ?: run { hold("origin_no_longer_visible"); return null }
            if (current.alreadyAnswered) return current
            val prior = previous
            if (prior != null) {
                if (prior.target != current.target || prior.isGroup != current.isGroup) {
                    hold("origin_target_changed");return null
                }
                if (prior.latestMessageComplete && current.latestMessageComplete &&
                    (prior.latestMessageText != current.latestMessageText ||
                        prior.latestMessageOutgoing != current.latestMessageOutgoing)) {
                    hold("origin_message_changed");return null
                }
                if (ConversationContextWindow.unchangedBeforeSend(prior.beforeSendEvidence(),current.beforeSendEvidence()))
                    return current
            }
            previous = current
        }
        hold(if(previous?.beforeSendEvidence().isNullOrBlank()) "origin_thread_empty" else "origin_thread_unstable")
        return null
    }
}
