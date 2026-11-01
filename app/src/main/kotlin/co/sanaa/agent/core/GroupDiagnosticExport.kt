package co.sanaa.agent.core

import co.sanaa.agent.modules.GroupRecoveryState
import org.json.JSONArray
import org.json.JSONObject

/**
 * WG-01: Redacted, actionable diagnostic export for WhatsApp group reliability.
 *
 * Produces a DUMP-protected diagnostic JSON with allowlisted metadata only.
 * NEVER exports: names, group text, captions, images, credentials, URLs, or raw UI trees.
 * Does NOT trigger wake/send/toggle or receipt mutation.
 */
class GroupDiagnosticExport {

    /**
     * Per-device readiness state for WG-05.
     */
    enum class ReadinessState {
        UNKNOWN,
        READY,
        ACCESSIBILITY_OFF,
        ACCESSIBILITY_UNBOUND,
        ACCESSIBILITY_CRASHED,
        WHATSAPP_MISSING,
        WHATSAPP_NO_ACCOUNT,
        PERMISSION_REVOKED,
        UNSUPPORTED_PACKAGE,
        AUTOPILOT_OFF,
        FEATURE_OFF,
        GROUP_HOLD
    }

    /**
     * Structured group diagnostic record — allowlisted fields only.
     */
    data class GroupDiagnosticRecord(
        val groupIdHash: String,
        val shopScopeHash: String?,
        val targetPackage: String,
        val whatsappVersion: String,
        val enabled: Boolean,
        val listen: Boolean,
        val reply: Boolean,
        val promote: Boolean,
        val paused: Boolean,
        val reasonCode: String,
        val lastAttempt: Long?,
        val lastSuccess: Long?,
        val nextDue: Long?,
        val nextRecovery: Long?,
        val lastWorkKeyHash: String?,
        val lastEffectIdHash: String?,
        val persistedState: String,
        val dispatchState: String,
        val dispatchProven: Boolean,
        val reconciliationStatus: String,
        val reconciliationCount: Int,
        val candidateCount: Int?,
        val selectorStage: String,
        val accessibilityReady: Boolean,
        val readinessState: String,
        val unresolvedEffectCount: Int? = null,
        val directoryMatchCount: Int? = null,
        val directoryAmbiguity: String? = null,
        val lastCheckPassed: Boolean? = null,
        val lastCheckAt: Long? = null,
        val savedNameTruncated: Boolean? = null,
        val intervalMinutes: Int? = null,
        val requestStatus: String? = null,
        val reservedDestination: Boolean? = null
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("groupIdHash", groupIdHash)
            put("shopScopeHash", shopScopeHash ?: JSONObject.NULL)
            put("targetPackage", targetPackage)
            put("whatsappVersion", whatsappVersion)
            put("enabled", enabled)
            put("listen", listen)
            put("reply", reply)
            put("promote", promote)
            put("paused", paused)
            put("reasonCode", reasonCode)
            put("lastAttempt", lastAttempt ?: JSONObject.NULL)
            put("lastSuccess", lastSuccess ?: JSONObject.NULL)
            put("nextDue", nextDue ?: JSONObject.NULL)
            put("nextRecovery", nextRecovery ?: JSONObject.NULL)
            put("lastWorkKeyHash", lastWorkKeyHash ?: JSONObject.NULL)
            put("lastEffectIdHash", lastEffectIdHash ?: JSONObject.NULL)
            put("persistedState", persistedState)
            put("dispatchState", dispatchState)
            put("dispatchProven", dispatchProven)
            put("reconciliationStatus", reconciliationStatus)
            put("reconciliationCount", reconciliationCount)
            val candidateInfo = JSONObject().put("count", candidateCount ?: JSONObject.NULL).put("selectorStage", selectorStage)
            put("candidateInfo", candidateInfo)
            put("accessibilityReady", accessibilityReady)
            put("readinessState", readinessState)
            put("unresolvedEffectCount", unresolvedEffectCount ?: JSONObject.NULL)
            put("directoryMatchCount", directoryMatchCount ?: JSONObject.NULL)
            put("directoryAmbiguity", directoryAmbiguity ?: JSONObject.NULL)
            put("lastCheckPassed", lastCheckPassed ?: JSONObject.NULL)
            put("lastCheckAt", lastCheckAt ?: JSONObject.NULL)
            put("savedNameTruncated", savedNameTruncated ?: JSONObject.NULL)
            put("intervalMinutes", intervalMinutes ?: JSONObject.NULL)
            put("requestStatus", requestStatus ?: JSONObject.NULL)
            put("reservedDestination", reservedDestination ?: JSONObject.NULL)
        }
    }

    /**
     * Build the complete diagnostic export JSON.
     * Bounded size, async IO, no side effects.
     */
    fun buildExport(
        groups: List<GroupDiagnosticRecord>,
        metadata: ExportMetadata,
        readinessByDevice: Map<String, ReadinessState>
    ): JSONObject {
        return JSONObject().apply {
            put("schemaVersion", 1)
            put("exportedAt", System.currentTimeMillis())
            put("buildInfo", metadata.toJson())
            put("readiness", JSONObject().apply {
                readinessByDevice.forEach { (device, state) ->
                    put(device, state.name)
                }
            })
            put("groupCount", groups.take(MAX_GROUPS).size)
            put("totalGroupCount", groups.size)
            put("truncated", groups.size > MAX_GROUPS)
            put("groups", JSONArray().apply {
                groups.take(MAX_GROUPS).forEach { put(it.toJson()) }
            })
            put("summary", buildSummary(groups))
        }
    }

    private fun buildSummary(groups: List<GroupDiagnosticRecord>): JSONObject {
        val byReason = groups.groupingBy { it.reasonCode }.eachCount()
        val byReadiness = groups.groupingBy { it.readinessState }.eachCount()
        val pausedCount = groups.count { it.paused }
        val withReconciliation = groups.count { it.reconciliationCount > 0 }
        return JSONObject().apply {
            put("totalGroups", groups.size)
            put("pausedGroups", pausedCount)
            put("withReconciliation", withReconciliation)
            put("byReasonCode", JSONObject().apply { byReason.forEach { (k, v) -> put(k, v) } })
            put("byReadiness", JSONObject().apply { byReadiness.forEach { (k, v) -> put(k, v) } })
        }
    }

    /**
     * Export metadata — build info, version, window.
     */
    data class ExportMetadata(
        val packageVersion: String,
        val buildSegment: String,
        val observationStart: Long,
        val observationEnd: Long,
        val deviceModel: String,
        val androidVersion: String
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("packageVersion", packageVersion)
            put("buildSegment", buildSegment)
            put("observationStart", observationStart)
            put("observationEnd", observationEnd)
            put("deviceModel", deviceModel)
            put("androidVersion", androidVersion)
        }
    }

    companion object {
        /** Maximum number of group records in a single export. */
        const val MAX_GROUPS = 500

        /** Maximum age of observation window in ms (7 days). */
        const val MAX_OBSERVATION_AGE_MS = 7L * 24 * 60 * 60 * 1000
    }
}
