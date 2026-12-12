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
        val accessibility: Boolean, val notifications: Boolean, val ownerWorkOn: Boolean,
        val inspectionHeld: Boolean = false, val supervisorRunning: Boolean = true)

    fun render(s: Snapshot): String {
        fun on(value: Boolean)=if(value) "on" else "off"
        val workState = when {
            !s.ownerWorkOn -> "new work is paused and queued work remains held."
            s.inspectionHeld -> "a temporary inspection hold is active; new work is paused and queued work remains held."
            !s.supervisorRunning -> "the work supervisor is not running; automatic work is not confirmed."
            !s.accessibility || !s.notifications -> "automatic WhatsApp work needs phone access; check the connections below."
            else -> "eligible work may run subject to safety gates."
        }
        return "WhatsApp settings now: chat automation ${on(s.automation)}; customer replies ${on(s.replies)}; " +
            "follow-ups ${on(s.followups)}; groups ${on(s.groups)}; Status posting ${on(s.statusPosts)}.\n" +
            (if (!s.automation) "Replies and follow-ups are paused. Status and group ads use their own switches.\n" else "") +
            "Always-on cover ${on(s.alwaysOn)}; reply wait ${s.delaySeconds} seconds.\n" +
            "Amara owner switch ${if(s.ownerWorkOn) "on" else "off"}; " +
            workState + "\n" +
            "Phone access: accessibility ${if(s.accessibility) "connected" else "disconnected"}; " +
            "notification listener ${if(s.notifications) "connected" else "disconnected"}.\n" +
            "${if(!s.accessibility || !s.notifications) "Phone access needs attention. " else ""}" +
            "These settings and access checks do not prove incoming-message coverage or reply delivery. " +
            "This status check did not send or publish anything."
    }
}
