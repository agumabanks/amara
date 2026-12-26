package co.sanaa.agent.core.work

import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.Redactor

/** A coverage scan observes a new request; it cannot rename an old dispatch to
 * bypass a queue tombstone or uncertainty hold. Reporting proofs are irrelevant. */
internal object WhatsAppCoverageRecovery {
    data class Origin(val identity:String,val label:String,val message:String)
    /** The stored payload only identifies the route to verify; it is not proof
     * that the chat opened or permission to enroll an unknown contact. */
    fun origin(payload:org.json.JSONObject?,scope:String,identity:String,
        contact:co.sanaa.agent.core.DirectoryEntry?):Origin? {
        if(payload==null || scope.isBlank() || identity.isBlank() || contact==null ||
            contact.id!=identity || contact.isGroup || !contact.canMonitor || !contact.canReply ||
            contact.ambiguity!=co.sanaa.agent.core.Ambiguity.UNIQUE ||
            payload.optString("shop_scope")!=scope || payload.optString("conversation_identity")!=identity ||
            !payload.optBoolean("inbound") || payload.optBoolean("is_group") ||
            payload.optBoolean("manager_report") || payload.optBoolean("manager_command_candidate") ||
            !(payload.optBoolean("trusted_whatsapp_notification") || payload.optBoolean("verified_origin_screen")))return null
        val label=co.sanaa.agent.modules.WhatsAppNotificationParser.cleanConversationTitle(payload.optString("sender"))
        val message=payload.optString("message")
        if(label.isBlank() || message.isBlank())return null
        return Origin(identity,label,message)
    }
    fun sourceUnresolved(memory:AmaraMemory,target:String,eventKey:String):Boolean {
        val prefix="human-reply:$target:$eventKey:"
        val legacy=Redactor.redact(prefix)
        return memory.readableDatabase.rawQuery(
            "SELECT 1 FROM side_effect_transactions WHERE capability=? " +
                "AND state IN ('CLAIMED','ACTING','VERIFICATION_PENDING','UNCERTAIN') " +
                "AND (substr(idempotency_key,1,length(?))=? OR substr(idempotency_key,1,length(?))=?) LIMIT 1",
            arrayOf(CapabilityIds.REPLY_WHATSAPP,prefix,prefix,legacy,legacy)
        ).use {it.moveToFirst()}
    }
    fun blocker(original:String,latest:String,unresolved:Boolean):String? = when {
        unresolved -> "An earlier reply is unresolved; coverage cannot replay it"
        original.isBlank() -> "Original inquiry context is unavailable; coverage cannot infer a new request"
        latest.filter(Char::isLetterOrDigit).lowercase()==original.filter(Char::isLetterOrDigit).lowercase() ->
            "The original incoming is still visible; its existing work or owner review remains authoritative"
        else -> null
    }
}
