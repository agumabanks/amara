package co.sanaa.agent.modules

import co.sanaa.agent.core.*

/** A notification identity is not a display name and must never become a search query. */
object WhatsAppFollowUpIdentity {
    internal data class Route(val target:String,val origin:co.sanaa.agent.core.work.WhatsAppCoverageRecovery.Origin?=null)
    internal fun route(directory:ContactDirectory,chatKey:String,scope:String,payload:org.json.JSONObject?):Route? {
        if(scope.isBlank() || !chatKey.startsWith("$scope:"))return null
        target(directory,chatKey)?.let {return Route(it)}
        val identity=chatKey.removePrefix("$scope:")
        val contact=directory.byId(identity) ?: return null
        if(!contact.canSend || contact.revocationEvidence!=null ||
            contact.commercialConsent!=CommercialConsent.GRANTED || !contact.isRevenueEligible())return null
        val origin=co.sanaa.agent.core.work.WhatsAppCoverageRecovery.origin(payload,scope,identity,contact) ?: return null
        // Retained names never establish a route. Only a WhatsApp-owned launch
        // token and this unique existing identity can open the live thread.
        val resolved=(directory.resolve(ContactQuery(name=origin.label,isGroup=false)) as? Resolution.Unique)?.entry
        return Route(origin.label,origin).takeIf { resolved?.id==identity }
    }
    fun target(directory: ContactDirectory, chatKey: String): String? {
        val identity=chatKey.replaceFirst(Regex("^[1-9][0-9]*:[1-9][0-9]*:"),"")
        if (!identity.startsWith("wa-origin:")) {
            val phone=Normalizer.normalizeUganda(identity) ?: return null
            val entry=(directory.resolve(ContactQuery(phone=phone,isGroup=false)) as? Resolution.Unique)?.entry ?: return null
            return phone.takeIf { !entry.isGroup && entry.canMonitor && entry.revocationEvidence==null }
        }
        val entry = directory.byId(identity) ?: return null
        if (entry.isGroup || !entry.canMonitor || entry.revocationEvidence != null) return null
        val phone = entry.normalizedPhone ?: return null
        val resolved = directory.resolve(ContactQuery(phone = phone, isGroup = false)) as? Resolution.Unique ?: return null
        return phone.takeIf { resolved.entry.id == entry.id }
    }
}
