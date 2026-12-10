package co.sanaa.agent.api

import android.content.Context
import android.content.Intent
import android.net.Uri
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.core.SecureConfig
import org.json.JSONObject

/**
 * Interprets the backend's typed fleet-command catalogue on the device.
 *
 * Rules that keep this channel safe:
 *  - Only command names in [SUPPORTED] are ever executed; an unknown command is
 *    reported `unsupported`, never evaluated as a string or shell input.
 *  - Lifecycle commands do NOT create a second pause path. They set the same
 *    SecureConfig flags the owner/legacy channel uses; the work loop already
 *    reads those flags as the single authority (AgentRuntime line ~946).
 *  - `ask_status` is read-only and is the safe pipeline probe.
 */
class FleetCommandExecutor(
    private val context: Context,
    private val config: SecureConfig,
    private val actions: AccessibilityActions,
    private val queueActions: QueueActions = NoopQueueActions,
) {
    /** Queue verbs the admin may trigger. Never includes owner or internal work. */
    interface QueueActions {
        fun snapshot(): Map<String, Any> = emptyMap()
        fun cancelRoutine(): Int = 0
        fun isHealthy(): Boolean = true
    }
    private object NoopQueueActions : QueueActions
    companion object {
        private const val TAG = "AmaraFleetCmd"
        val SUPPORTED = setOf(
            "ask_status", "open_app", "open_url",
            "pause_work", "resume_work", "system_lockout", "system_unlock",
            "queue_snapshot", "clear_work_queue",
        )
    }

    /** Result is the acknowledgement state plus optional terminal report. */
    data class Outcome(val ackState: String, val reasonCode: String? = null, val reportState: String? = null, val detail: JSONObject? = null)

    fun execute(command: String, payload: JSONObject): Outcome = when (command) {
        "ask_status" -> {
            val detail = JSONObject()
                .put("revision", config.remoteCommandRevision)
                .put("work_paused", config.remoteWorkPaused)
                .put("system_lockout", config.systemLockout)
            Outcome("acked", reportState = "done", detail = detail)
        }
        "pause_work" -> {
            config.remoteWorkPaused = true
            android.util.Log.i(TAG, "Fleet pause_work applied")
            Outcome("acked", reportState = "done")
        }
        "resume_work" -> {
            config.remoteWorkPaused = false
            config.systemLockout = false
            config.systemLockoutReason = ""
            android.util.Log.i(TAG, "Fleet resume_work applied")
            Outcome("acked", reportState = "done")
        }
        "system_lockout" -> {
            val reason = payload.optString("reason").take(240)
            config.systemLockout = true
            config.systemLockoutReason = reason
            android.util.Log.i(TAG, "Fleet system_lockout applied")
            Outcome("acked", reportState = "done")
        }
        "system_unlock" -> {
            config.systemLockout = false
            config.systemLockoutReason = ""
            Outcome("acked", reportState = "done")
        }
        "open_app" -> {
            val pkg = payload.optString("package")
            if (pkg.isBlank()) Outcome("acked", reasonCode = "PRECONDITION_GONE", reportState = "failed")
            else if (actions.launchTrustedPackage(pkg)) Outcome("acked", reportState = "done")
            else Outcome("acked", reasonCode = "APP_STATE", reportState = "failed")
        }
        "open_url" -> {
            val raw = payload.optString("url")
            val uri = runCatching { Uri.parse(raw) }.getOrNull()
            if (uri == null || uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) {
                Outcome("acked", reasonCode = "POLICY_BLOCKED", reportState = "failed")
            } else {
                val ok = runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.isSuccess
                if (ok) Outcome("acked", reportState = "done")
                else Outcome("acked", reasonCode = "APP_STATE", reportState = "failed")
            }
        }
        "queue_snapshot" -> {
            val detail = JSONObject()
            queueActions.snapshot().forEach { (k, v) ->
                if (k.length <= 60 && (v is Number || v is String || v is Map<*, *>)) {
                    runCatching { detail.put(k, v) }
                }
            }
            Outcome("acked", reportState = "done", detail = detail)
        }
        "clear_work_queue" -> {
            // Only routine marketing/audit work may be cleared. Owner commands,
            // internal health/config work and customer replies are never touched.
            val removed = runCatching { queueActions.cancelRoutine() }.getOrDefault(0)
            Outcome("acked", reportState = "done", detail = JSONObject().put("removed", removed))
        }
        // Content / audit / console commands are deliberately not executed here.
        // Publishing must go through the publication-claim ledger; audit work through
        // the work queue; console through its own lease. Decline them explicitly.
        "post_tiktok", "repost_fleet_post", "run_shop_audit" ->
            Outcome("acked", reasonCode = "CONTROL_UNAVAILABLE", reportState = "failed")
        else -> Outcome("unsupported", reasonCode = "UNKNOWN")
    }
}
