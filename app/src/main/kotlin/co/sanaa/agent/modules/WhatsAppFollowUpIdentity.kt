package co.sanaa.agent.modules

import co.sanaa.agent.core.*

/** A notification identity is not a display name and must never become a search query. */
object WhatsAppFollowUpIdentity {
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
