package co.sanaa.agent.core

/** Deliberately narrow read-only intent; never parses a customer answer or an action. */
internal object WhatsAppStatusCommand {
    fun matches(command: String): Boolean {
        val text=command.trim().lowercase().replace(Regex("\\s+")," ")
            .removeSuffix(".").removeSuffix("?").trim()
        val query=text.removeSuffix(". read only. do not send or publish anything").trim()
        return Regex("^(?:amara[, ]+)?(?:please )?(?:(?:check|show|tell me) (?:the )?)?(?:whatsapp status|status)(?: please)?(?: [0-9]{3,5})?$")
            .matches(query)
    }

    data class Snapshot(val automation: Boolean, val replies: Boolean, val followups: Boolean,
        val groups: Boolean, val statusPosts: Boolean, val alwaysOn: Boolean, val delaySeconds: Int,
        val accessibility: Boolean, val notifications: Boolean, val ownerWorkOn: Boolean)

    fun render(s: Snapshot): String {
        fun on(value: Boolean)=if(value) "on" else "off"
        return "WhatsApp settings now: automation ${on(s.automation)}; customer replies ${on(s.replies)}; " +
            "follow-ups ${on(s.followups)}; groups ${on(s.groups)}; Status posting ${on(s.statusPosts)}.\n" +
            "Always-on cover ${on(s.alwaysOn)}; reply wait ${s.delaySeconds} seconds.\n" +
            "Amara owner switch ${if(s.ownerWorkOn) "on" else "off"}; " +
            (if(s.ownerWorkOn) "eligible work may run subject to safety gates.\n" else "new work is paused and queued work remains held.\n") +
            "Phone access: accessibility ${if(s.accessibility) "connected" else "disconnected"}; " +
            "notification listener ${if(s.notifications) "connected" else "disconnected"}.\n" +
            "${if(!s.accessibility || !s.notifications) "Phone access needs attention. " else ""}" +
            "These settings and access checks do not prove incoming-message coverage or reply delivery. " +
            "This status check did not send or publish anything."
    }
}
