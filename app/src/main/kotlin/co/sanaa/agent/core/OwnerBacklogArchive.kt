package co.sanaa.agent.core

import android.content.Context
import org.json.JSONObject

/** Owner retirement is separate from delivery state. Original ledger rows are immutable. */
class OwnerBacklogArchive(context: Context) {
    private val prefs = context.getSharedPreferences("owner_backlog_archive", Context.MODE_PRIVATE)
    @Synchronized fun retire(effects: List<SideEffectTransaction>, cutoff: Long, at: Long): Int {
        val eligible = effects.filter { eligible(it, cutoff) && !contains(it) }
        val editor = prefs.edit()
        eligible.forEach { effect ->
            editor.putString(fingerprint(effect), JSONObject().put("at", at)
                .put("authorization", "explicit_owner_retirement_v1").put("disposition", "no_longer_needed").put("delivery_verified", false).toString())
        }
        check(editor.commit())
        return eligible.size
    }
    internal fun retireObserved(effects: List<SideEffectTransaction>, now:Long) {
        require(effects.all(co.sanaa.agent.core.work.DistributionHistory::eligible))
        val editor=prefs.edit()
        effects.filter { eligible(it,now) && !contains(it) }.forEach {
            editor.putString(fingerprint(it),JSONObject().put("at",now).put("authorization","bounded_history_v1")
                .put("disposition","separate_future_work").put("delivery_verified",false).toString())
        }
        check(editor.commit())
    }
    fun contains(effect: SideEffectTransaction): Boolean =
        effect.state == SideEffectState.UNCERTAIN && runCatching {
            JSONObject(prefs.getString(fingerprint(effect), null) ?: return@runCatching false)
                .optString("authorization") in setOf("explicit_owner_retirement_v1","bounded_history_v1")
        }.getOrDefault(false)
    /** Legacy retirement still blocks identical content; it cannot grant new dispatch. */
    fun recorded(effect: SideEffectTransaction): Boolean =
        effect.state == SideEffectState.UNCERTAIN && prefs.contains(fingerprint(effect))
    companion object {
        fun eligible(effect: SideEffectTransaction, cutoff: Long): Boolean =
            effect.state == SideEffectState.UNCERTAIN && effect.createdAt < cutoff && effect.updatedAt < cutoff
        fun fingerprint(effect: SideEffectTransaction): String = ContentHashing.hash(
            "${effect.idempotencyKey}:${effect.capability}:${effect.target}:${effect.contentHash}:${effect.approvalId}:${effect.createdAt}:${effect.updatedAt}:${effect.evidence}")
        fun duplicates(effect: SideEffectTransaction, capability: String, target: String, contentHash: String): Boolean =
            effect.capability == capability && effect.target == target && effect.contentHash == contentHash
    }
}
