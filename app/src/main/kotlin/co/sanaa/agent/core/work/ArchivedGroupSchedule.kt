package co.sanaa.agent.core.work

import android.content.Context
import co.sanaa.agent.core.*

/**
 * A nightly observation of retired receipts predating a later verified delivery.
 * This is not a campaign restart. Only a new scheduled slot can use the observation.
 * A changed receipt set, group, signed shop or pending dispatch invalidates it.
 */
internal class ArchivedGroupSchedule(context: Context) {
    private val prefs = context.getSharedPreferences("archived_group_schedule", Context.MODE_PRIVATE)
    private val archive = OwnerBacklogArchive(context)

    private fun signature(id: String, target: String, scope: String, effects: List<SideEffectTransaction>): String? {
        if (id.isBlank() || target.isBlank() || scope.isBlank() || effects.isEmpty()) return null
        if (effects.any { it.target != target || it.capability != CapabilityIds.BROADCAST_GROUP_WHATSAPP ||
                it.state != SideEffectState.UNCERTAIN || !archive.contains(it) }) return null
        val hashes = effects.map(OwnerBacklogArchive::fingerprint).sorted()
        return ContentHashing.hash("$scope:$id:$target:" + hashes.joinToString(":"))
    }

    fun remember(id: String, target: String, scope: String, effects: List<SideEffectTransaction>, now: Long): Boolean {
        val key = signature(id, target, scope, effects) ?: return false
        if (prefs.contains(key) || effects.any { it.updatedAt >= now }) return false
        check(prefs.edit().putLong(key, now).commit())
        return true
    }

    fun historical(id: String, target: String, scope: String, effects: List<SideEffectTransaction>,
        workKey: String, createdAt: Long): Boolean {
        val parts = workKey.split(':')
        if (parts.size != 3 || parts[0] !in setOf("wa-group-recovery", "wa-group-period") ||
            parts[1].toLongOrNull() == null || parts[2] != ContentHashing.hash("$id:$target")) return false
        val key = signature(id, target, scope, effects) ?: return false
        val at = prefs.getLong(key, 0)
        return at > 0 && createdAt >= at && effects.none { it.idempotencyKey == workKey }
    }
}
