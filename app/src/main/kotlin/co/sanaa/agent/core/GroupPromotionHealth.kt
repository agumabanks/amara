package co.sanaa.agent.core

import co.sanaa.agent.core.work.WorkBlockers

/** Check saved schedules even when a group never reaches the work queue. */
object GroupPromotionHealth {
    internal fun isOverdue(due: Long, intervalMinutes: Int, now: Long): Boolean {
        val graceMinutes = (intervalMinutes / 2).coerceIn(5, 15)
        return due > 0 && now - due >= graceMinutes * 60_000L
    }

    fun observe(runtime: AgentRuntime, now: Long = System.currentTimeMillis()) {
        var needsIdentity = 0
        var review = 0
        var held = 0
        var overdue = 0
        if (runtime.config.whatsAppGroupsEnabled) {
            val canRun = runtime.config.ownerAllowsWork() && !CreativeQualityHold(runtime.applicationContext).active
            for (entry in runtime.contacts.listAll().filter { it.isGroup }) {
                val row = runtime.groupSettings.row(entry)
                if (row["promote"] != true) continue
                when {
                    !OwnerGroupPromotions.eligible(entry, runtime.contacts) -> needsIdentity++
                    row["paused"] == true -> {
                        held++
                        if (row["needsRecoveryReview"] == true) review++
                    }
                    canRun && isOverdue(runtime.groupSettings.due(entry), runtime.groupSettings.interval(entry), now) -> overdue++
                }
            }
        }
        val blockers = WorkBlockers(runtime.applicationContext)
        val key = "whatsapp:group-promotion-schedules"
        if (needsIdentity == 0 && held == 0 && overdue == 0) {
            blockers.clear(key, "Saved enabled group schedules have no current identity, hold or overdue alert")
            return
        }
        val reasons = buildList {
            if (needsIdentity > 0) add("$needsIdentity need group identity review")
            if (held > 0) add("$held have ads on hold")
            if (review > 0) add("$review need review after four failed rounds")
            if (overdue > 0) add("$overdue are past their saved posting time")
        }
        blockers.flag(key, "WhatsApp group ads", reasons.joinToString(". ") + ".",
            ownerAction = needsIdentity > 0 || held > 0,
            action = "Open Settings → WhatsApp → WhatsApp groups. Check Needs attention and each overdue group's last confirmed delivery.",
            now = now, repeatAlert = false)
    }
}
