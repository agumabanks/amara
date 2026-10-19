package co.sanaa.agent.modules

import co.sanaa.agent.actions.SokoFieldBinding
import org.json.JSONObject

/** Compare-and-swap against the seller's observed field, never the caller's guessed value. */
object SokoEditApprovalGuard {
    fun observed(fields: Map<String, String>, requested: String): String? {
        val canonical = SokoFieldBinding.canonical(requested) ?: return null
        return fields.entries.filter { SokoFieldBinding.canonical(it.key) == canonical }
            .singleOrNull()?.value
    }

    fun blocker(beforeJson: String, field: String, observed: String?, scope: String): String? {
        val before = runCatching { JSONObject(beforeJson) }.getOrNull()
            ?: return "Approval has no readable original field; request a fresh proposal"
        if (before.optString("shop_scope") != scope || scope.isBlank())
            return "Approval is not bound to this verified shop; request a fresh proposal"
        val key = before.keys().asSequence().filter { SokoFieldBinding.canonical(it) != null &&
            SokoFieldBinding.canonical(it) == SokoFieldBinding.canonical(field) }.toList().singleOrNull()
            ?: return "Approval has no exact original field; request a fresh proposal"
        if (before.opt(key) !is String) return "Approval has no observed text value; request a fresh proposal"
        if (observed == null) return "The original field could not be read; nothing was changed"
        if (!SokoFieldBinding.matches(field, before.getString(key), observed))
            return "The seller changed this field after the proposal; request a fresh approval"
        return null
    }
}
