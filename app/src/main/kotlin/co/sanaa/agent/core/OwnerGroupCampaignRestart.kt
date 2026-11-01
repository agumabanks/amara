package co.sanaa.agent.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Owner accepts unknown historical delivery and authorizes new ads, never a replay or delivery claim. */
class OwnerGroupCampaignRestart(private val context: Context) {
    private val prefs = context.getSharedPreferences("owner_group_campaign_restarts", Context.MODE_PRIVATE)
    data class Restart(val groupId: String, val scope: String, val at: Long,
        val retiredEffects: Set<String>, val excludedListings: Set<String>, val excludedCaptions: Set<String>, val requestKey: String = "")

    fun latest(groupId: String): Restart? = prefs.getString("latest:$groupId", null)?.let { id ->
        prefs.getString(id, null)?.let { raw -> runCatching {
            val json = JSONObject(raw)
            require(json.optString("authorization") == "explicit_owner_restart_v1")
            fun strings(key: String) = json.getJSONArray(key).let { values ->
                (0 until values.length()).map { values.getString(it) }.toSet()
            }
            Restart(json.getString("group_id"), json.getString("scope"), json.getLong("at"),
                strings("effects"), strings("listings"), strings("captions"), json.optString("request_key"))
        }.getOrNull() }
    }

    @Synchronized fun authorize(groupId: String, scope: String, effects: List<SideEffectTransaction>,
        excludedListings: Set<String>, excludedCaptions: Set<String>, at: Long = System.currentTimeMillis(), requestKey: String = ""): Restart {
        require(groupId.isNotBlank() && scope.isNotBlank())
        require(effects.all { it.capability == CapabilityIds.BROADCAST_GROUP_WHATSAPP && it.state == SideEffectState.UNCERTAIN })
        // Historical exclusions constrain future work even when their record
        // cannot establish owner authorization. Payload retention may have removed
        // the old queue rows, so reconstructing only from the ledger is insufficient.
        val preserved = preservedExclusions(groupId, scope)
        val restart = Restart(groupId, scope, at, effects.map(::fingerprint).toSet(),
            excludedListings + preserved.first, excludedCaptions + preserved.second, requestKey)
        val id = "restart:${ContentHashing.hash("$groupId:$scope:$at") }"
        val json = JSONObject().put("group_id", groupId).put("scope", scope).put("at", at)
            .put("request_key", requestKey).put("effects", JSONArray(restart.retiredEffects.toList())).put("listings", JSONArray(restart.excludedListings.toList()))
            .put("captions", JSONArray(restart.excludedCaptions.toList())).put("delivery_verified", false).put("authorization", "explicit_owner_restart_v1")
        check(prefs.edit().putString(id, json.toString()).putString("latest:$groupId", id).commit())
        return restart
    }

    /** Constraints are safe to retain; they never retire effects or permit a send. */
    private fun preservedExclusions(groupId: String, scope: String): Pair<Set<String>, Set<String>> {
        val listings = mutableSetOf<String>()
        val captions = mutableSetOf<String>()
        prefs.all.filterKeys { it.startsWith("restart:") }.values.forEach { raw ->
            val row = (raw as? String)?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?: return@forEach
            if (row.optString("group_id") != groupId || row.optString("scope") != scope) return@forEach
            fun collect(key: String, into: MutableSet<String>) {
                val values = row.optJSONArray(key) ?: return
                for (i in 0 until values.length()) values.optString(i).takeIf(String::isNotBlank)?.let(into::add)
            }
            collect("listings", listings)
            collect("captions", captions)
        }
        return listings to captions
    }

    /** Called under the device-action lock, only after the owner's explicit acknowledgment. */
    suspend fun start(runtime: AgentRuntime, groupId: String, requestKey: String = ""): Restart {
        val entry = requireNotNull(runtime.contacts.byId(groupId))
        require(entry.isGroup && entry.canSend && entry.ambiguity == Ambiguity.UNIQUE &&
            !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(entry.displayName))
        require(runtime.config.whatsAppAutomationEnabled && runtime.config.whatsAppGroupsEnabled &&
            runtime.config.ownerAllowsWork() && runtime.groupSettings.allows(entry, "promote"))
        check(runtime.actions.openWhatsAppGroup(entry.id, entry.displayName)) { "Exact group conversation could not be verified" }
        val scope = TerminalShopIdentity.readFresh(context).scope
        latest(groupId)?.takeIf { requestKey.isNotBlank() && it.requestKey == requestKey && it.scope == scope }
            ?.let { return it }
        check(runtime.actions.verifyGroupReadable(entry.id, entry.displayName) is
            co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Readable) { "Group does not permit posting" }
        val targets = entry.aliases + entry.displayName
        val effects = runtime.memory.allSideEffectTransactions().filter {
            it.capability == CapabilityIds.BROADCAST_GROUP_WHATSAPP && it.target in targets &&
                it.state in setOf(SideEffectState.CLAIMED, SideEffectState.ACTING, SideEffectState.VERIFICATION_PENDING, SideEffectState.UNCERTAIN)
        }
        check(effects.all { it.state == SideEffectState.UNCERTAIN }) { "A send is still active; wait before starting a fresh campaign" }
        val listings = mutableSetOf<String>()
        val captions = mutableSetOf<String>()
        val oldKeys = effects.map { it.idempotencyKey } + runtime.groupSettings.row(entry)["lastWorkKey"].toString().takeIf(String::isNotBlank).let { listOfNotNull(it) }
        for (oldKey in oldKeys.distinct()) runtime.workQueue.readableDatabase.rawQuery(
            "SELECT payload FROM work_items WHERE dedupe_key=?", arrayOf(oldKey)
        ).use { rows -> if (rows.moveToFirst()) {
            val payload = JSONObject(rows.getString(0))
            payload.optString("listing_id").takeIf(String::isNotBlank)?.let(listings::add)
            payload.optString("message").takeIf(String::isNotBlank)?.let { captions.add(ContentHashing.hash(it)) }
        } }
        for (item in runtime.workQueue.allPending().filter {
            it.kind == co.sanaa.agent.core.work.WorkKind.WA_BROADCAST && it.payload.optString("group_target") in targets
        }) check(runtime.workQueue.archivePending(item.dedupeKey)) { "Old group work could not be retired" }
        val restart = authorize(groupId, scope, effects, listings, captions, requestKey = requestKey)
        runtime.groupSettings.update(runtime.contacts, groupId, "resume", true)
        runtime.groupSettings.recordCheck(entry, true, "Owner started fresh ads; ${effects.size} old receipts stay unknown and cannot replay.")
        runtime.evaluation.record("owner_group_campaign_restart", ContentHashing.hash(groupId), JSONObject()
            .put("unknown_receipts_preserved", effects.size).put("old_listings_excluded", listings.size)
            .put("delivery_verified", false).put("shop_scope", scope))
        return restart
    }

    companion object {
        /** A historical archive cannot release a hold created by newer unfinished work. */
        fun canResumeArchivedHold(lastWorkKey: String, effects: List<SideEffectTransaction>,
            archived: (SideEffectTransaction) -> Boolean): Boolean {
            val held = effects.singleOrNull { it.idempotencyKey == lastWorkKey } ?: return false
            if (held.capability != CapabilityIds.BROADCAST_GROUP_WHATSAPP || !archived(held)) return false
            return effects.none { it.state in setOf(SideEffectState.CLAIMED, SideEffectState.ACTING,
                SideEffectState.VERIFICATION_PENDING) || (it.state == SideEffectState.UNCERTAIN && !archived(it)) }
        }
        fun fingerprint(effect: SideEffectTransaction): String = ContentHashing.hash(
            "${effect.idempotencyKey}:${effect.target}:${effect.contentHash}:${effect.createdAt}")
        fun permits(restart: Restart?, groupId: String, scope: String, workCreatedAt: Long, effect: SideEffectTransaction): Boolean =
            restart != null && restart.groupId == groupId && restart.scope == scope && workCreatedAt >= restart.at &&
                effect.createdAt < restart.at && effect.state == SideEffectState.UNCERTAIN &&
                effect.capability == CapabilityIds.BROADCAST_GROUP_WHATSAPP && fingerprint(effect) in restart.retiredEffects
    }
}
