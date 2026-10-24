package co.sanaa.agent.modules

import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.WhatsAppChatContext

/** Native observation boundary for preparation. Sending independently verifies
 * its destination through AccessibilityActions and SideEffectRunner. */
interface WhatsAppReplyOriginSurface {
    suspend fun open(identity:String,target:String,incoming:String):Boolean
    fun verified(target:String,incoming:String):Boolean
    suspend fun read(target:String,incoming:String):WhatsAppChatContext?
}
internal class NativeWhatsAppReplyOriginSurface(private val actions:AccessibilityActions):WhatsAppReplyOriginSurface {
    override suspend fun open(identity:String,target:String,incoming:String)=actions.openWhatsAppOrigin(identity,target,incoming)
    override fun verified(target:String,incoming:String)=actions.isVerifiedWhatsAppOrigin(target,incoming)
    override suspend fun read(target:String,incoming:String)=actions.readWhatsAppOriginConversation(target,incoming,maxScrolls=0)
}
