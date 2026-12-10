package co.sanaa.agent.core

import android.content.Context
import co.sanaa.agent.modules.GroupRecoveryState
import org.json.JSONObject

/**
 * Append-only reconciliation evidence for group effect receipts.
 *
 * When a group send ends UNCERTAIN, the original side-effect transaction is terminal
 * (never auto-retried). This module provides a durable, append-only reconciliation
 * record that can later prove whether the original effect was delivered — without
 * ever resending the original message.
 *
 * Key invariants:
 * - Original immutable/terminal side-effect evidence is never modified.
 * - Reconciliation records are append-only and refer to the original transaction.
 * - Transaction dedupe is preserved even when reconciliation proof is attached.
 * - Read verification can resolve a proven original delivery and resume future cadence
 *   without sending that original again.
 * - Still unresolved means no resend.
 */
class GroupEffectReconciliation(private val context: Context) {

    companion object { private val appendLock = Any() }

    private val prefs = context.getSharedPreferences("group_effect_reconciliation", Context.MODE_PRIVATE)

    /**
     * A single reconciliation record — append-only, never mutated after creation.
     */
    data class ReconciliationRecord(
        val reconciliationId: String,
        val originalEffectId: String,
        val originalWorkKey: String,
        val groupIdHash: String,
        val shopScopeHash: String,
        val targetPackage: String,
        val captionHash: String,
        val mediaHash: String?,
        val originalAttemptAt: Long,
        val resolvedAt: Long,
        val resolution: Resolution,
        val evidenceType: EvidenceType,
        val evidenceHash: String,
        val detail: String
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("reconciliationId", reconciliationId)
            put("originalEffectId", originalEffectId)
            put("originalWorkKey", originalWorkKey)
            put("groupIdHash", groupIdHash)
            put("shopScopeHash", shopScopeHash)
            put("targetPackage", targetPackage)
            put("captionHash", captionHash)
            put("mediaHash", mediaHash)
            put("originalAttemptAt", originalAttemptAt)
            put("resolvedAt", resolvedAt)
            put("resolution", resolution.name)
            put("evidenceType", evidenceType.name)
            put("evidenceHash", evidenceHash)
            put("detail", detail)
        }

        companion object {
            fun fromJson(obj: JSONObject): ReconciliationRecord = ReconciliationRecord(
                reconciliationId = obj.getString("reconciliationId"),
                originalEffectId = obj.getString("originalEffectId"),
                originalWorkKey = obj.getString("originalWorkKey"),
                groupIdHash = obj.getString("groupIdHash"),
                shopScopeHash = obj.getString("shopScopeHash"),
                targetPackage = obj.getString("targetPackage"),
                captionHash = obj.getString("captionHash"),
                mediaHash = obj.optString("mediaHash").takeIf { it.isNotBlank() },
                originalAttemptAt = obj.getLong("originalAttemptAt"),
                resolvedAt = obj.getLong("resolvedAt"),
                resolution = Resolution.valueOf(obj.getString("resolution")),
                evidenceType = EvidenceType.valueOf(obj.getString("evidenceType")),
                evidenceHash = obj.getString("evidenceHash"),
                detail = obj.optString("detail")
            )
        }
    }

    enum class Resolution {
        /** Read verification confirmed the original delivery. */
        VERIFIED_DELIVERED,
        /** Read verification confirmed the original was NOT delivered. */
        VERIFIED_NOT_DELIVERED,
        /** Insufficient evidence to determine delivery status. */
        INSUFFICIENT_EVIDENCE,
        /** Reconciliation was superseded by a newer record. */
        SUPERSEDED
    }

    enum class EvidenceType {
        /** UI read verification: caption + image + sent/delivered marker in the correct conversation. */
        UI_READ_VERIFICATION,
        /** Owner-confirmed delivery through the app. */
        OWNER_CONFIRMATION,
        /** Accessibility node inspection proving message presence. */
        ACCESSIBILITY_NODE_PROOF,
        /** No evidence available. */
        NONE
    }

    /**
     * Query reconciliation records for a specific original effect.
     * Returns records sorted by resolvedAt descending (newest first).
     */
    fun recordsForEffect(originalEffectId: String): List<ReconciliationRecord> {
        val results = mutableListOf<ReconciliationRecord>()
        for ((_, value) in prefs.all) {
            try {
                val record = ReconciliationRecord.fromJson(JSONObject(value.toString()))
                if (record.originalEffectId == originalEffectId) {
                    results.add(record)
                }
            } catch (_: Exception) { /* skip malformed */ }
        }
        return results.sortedByDescending { it.resolvedAt }
    }

    /**
     * Query reconciliation records for a specific group + shop scope.
     */
    fun recordsForGroup(groupIdHash: String, shopScopeHash: String): List<ReconciliationRecord> {
        val results = mutableListOf<ReconciliationRecord>()
        for ((_, value) in prefs.all) {
            try {
                val record = ReconciliationRecord.fromJson(JSONObject(value.toString()))
                if (record.groupIdHash == groupIdHash && record.shopScopeHash == shopScopeHash) {
                    results.add(record)
                }
            } catch (_: Exception) { /* skip malformed */ }
        }
        return results.sortedByDescending { it.resolvedAt }
    }

    /**
     * Get the effective resolution for a given original effect.
     * Returns the newest non-superseded record, or null if none exists.
     */
    fun effectiveResolution(originalEffectId: String): Resolution? {
        return recordsForEffect(originalEffectId)
            .firstOrNull { it.resolution != Resolution.SUPERSEDED }
            ?.resolution
    }

    /**
     * Check if an original effect has been proven delivered.
     */
    fun isProvenDelivered(originalEffectId: String): Boolean {
        return effectiveResolution(originalEffectId) == Resolution.VERIFIED_DELIVERED
    }

    /** A label or a legacy unscoped record cannot release a production send hold. */
    fun provesDelivered(effect: SideEffectTransaction, groupId: String, shopScope: String, caption: String): Boolean {
        if(effect.capability!=CapabilityIds.BROADCAST_GROUP_WHATSAPP || shopScope.isBlank() || caption.isBlank()) return false
        val record=recordsForEffect(effect.idempotencyKey).firstOrNull{it.resolution!=Resolution.SUPERSEDED} ?: return false
        return boundDeliveryProof(record,effect,groupId,shopScope,caption)
    }
    internal fun boundDeliveryProof(record: ReconciliationRecord, effect: SideEffectTransaction,
        groupId: String, shopScope: String, caption: String): Boolean =
        record.resolution==Resolution.VERIFIED_DELIVERED &&
            effect.state==SideEffectState.UNCERTAIN &&
            record.evidenceType in setOf(EvidenceType.UI_READ_VERIFICATION,EvidenceType.ACCESSIBILITY_NODE_PROOF) &&
            record.originalEffectId==effect.idempotencyKey && record.originalWorkKey==effect.idempotencyKey &&
            record.groupIdHash==ContentHashing.hash(groupId) && record.shopScopeHash==ContentHashing.hash(shopScope) &&
            record.targetPackage=="com.whatsapp" && record.captionHash==ContentHashing.hash(caption) &&
            record.mediaHash?.matches(Regex("[0-9a-f]{64}"))==true &&
            effect.contentHash==ContentHashing.hash("$caption\nphoto-sha256:${record.mediaHash}") &&
            record.originalAttemptAt==effect.createdAt && effect.createdAt>0 && record.resolvedAt>=effect.createdAt &&
            record.evidenceHash.matches(Regex("[0-9a-f]{64}"))

    /**
     * Check if an original effect has been proven NOT delivered.
     */
    fun isProvenNotDelivered(originalEffectId: String): Boolean {
        return effectiveResolution(originalEffectId) == Resolution.VERIFIED_NOT_DELIVERED
    }

    /**
     * Check if an original effect remains unresolved (no proof either way).
     */
    fun isUnresolved(originalEffectId: String): Boolean {
        val resolution = effectiveResolution(originalEffectId)
        return resolution == null || resolution == Resolution.INSUFFICIENT_EVIDENCE
    }

    /**
     * Append a new reconciliation record. Never mutates existing records.
     * Returns the created record.
     */
    fun append(record: ReconciliationRecord): ReconciliationRecord = synchronized(appendLock) {
        require(record.reconciliationId.isNotBlank() && record.originalEffectId.isNotBlank())
        val existing = prefs.getString(record.reconciliationId, null)
        if (existing != null) {
            check(ReconciliationRecord.fromJson(JSONObject(existing)) == record) {
                "Reconciliation IDs are immutable"
            }
        } else {
            check(prefs.edit().putString(record.reconciliationId, record.toJson().toString()).commit())
        }
        record
    }

    /**
     * Create a new reconciliation ID.
     */
    fun newReconciliationId(originalEffectId: String, timestamp: Long): String {
        return "recon:${ContentHashing.hash("$originalEffectId:$timestamp")}"
    }

    /**
     * Get all reconciliation records (for diagnostic export).
     * Capped to the most recent [limit] records.
     */
    fun allRecords(limit: Int = 200): List<ReconciliationRecord> {
        return prefs.all.values.mapNotNull { v ->
            runCatching { ReconciliationRecord.fromJson(JSONObject(v.toString())) }.getOrNull()
        }.sortedByDescending { it.resolvedAt }.take(limit)
    }

    /**
     * Count of unresolved effects (for metrics).
     */
    fun unresolvedCount(): Int {
        return prefs.all.values.mapNotNull { value ->
            runCatching { ReconciliationRecord.fromJson(JSONObject(value.toString())).originalEffectId }.getOrNull()
        }.distinct().count(::isUnresolved)
    }
}
