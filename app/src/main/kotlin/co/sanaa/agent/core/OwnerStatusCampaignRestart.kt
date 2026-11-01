package co.sanaa.agent.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** An explicit fresh campaign is separate from the unknown delivery of old work. */
internal class OwnerStatusCampaignRestart(private val context:Context) {
    private val prefs=context.getSharedPreferences("owner_status_campaign",Context.MODE_PRIVATE)
    fun exclusions(scope:String):Pair<Set<String>,Set<String>> {
        val raw=prefs.getString("scope:$scope",null) ?: return emptySet<String>() to emptySet()
        val row=JSONObject(raw)
        fun values(key:String)=row.getJSONArray(key).let { a -> (0 until a.length()).map {a.getString(it)}.toSet() }
        return values("listings") to values("captions")
    }
    suspend fun start(runtime:AgentRuntime,requestKey:String) {
        require(requestKey.isNotBlank() && runtime.config.ownerAllowsWork() &&
            runtime.config.whatsAppAutomationEnabled && runtime.config.whatsAppStatusEnabled)
        val scope=TerminalShopIdentity.readFresh(context).scope
        val previous=prefs.getString("scope:$scope",null)?.let(::JSONObject)
        // Retrying this exact command cannot retire a newly uncertain publication.
        if(previous?.optString("request_key")==requestKey) {
            OwnerBacklogArchive(context).retire(retirement(previous,runtime.memory.allSideEffectTransactions()),
                previous.getLong("at"),System.currentTimeMillis())
            return
        }
        val effects=runtime.memory.unresolvedSideEffectTransactions(CapabilityIds.POST_WHATSAPP_MEDIA_STATUS)
        check(effects.all {it.state==SideEffectState.UNCERTAIN}) {"A Status publication is still active"}
        val old=exclusions(scope);val listings=old.first.toMutableSet();val captions=old.second.toMutableSet()
        effects.forEach { effect -> runtime.workQueue.boundPayload(effect.idempotencyKey)?.let { payload ->
            payload.optString("listing_id").takeIf(String::isNotBlank)?.let(listings::add)
            payload.optString("message").takeIf(String::isNotBlank)?.let { captions.add(ContentHashing.hash(it)) }
        } }
        val at=System.currentTimeMillis()
        val record=JSONObject().put("request_key",requestKey).put("at",at).put("scope",scope)
            .put("authorization","explicit_owner_fresh_status_v1").put("delivery_verified",false)
            .put("listings",JSONArray(listings.toList())).put("captions",JSONArray(captions.toList()))
            .put("unknown_effects",JSONArray(effects.map(OwnerBacklogArchive::fingerprint)))
        check(prefs.edit().putString("scope:$scope",record.toString()).commit())
        // The original transaction states/evidence and exact-content suppression remain.
        OwnerBacklogArchive(context).retire(effects,at,at)
        runtime.evaluation.record("owner_fresh_status_campaign",fields=JSONObject()
            .put("unknown_receipts_retained",effects.size).put("excluded_listings",listings.size)
            .put("delivery_verified",false).put("send_attempted",false))
    }
    companion object {
        const val COMMAND="Start fresh WhatsApp Status promotions; keep old delivery unknown"
        fun matches(command:String)=command.trim()==COMMAND
        fun retirement(record:JSONObject,effects:List<SideEffectTransaction>):List<SideEffectTransaction> {
            val hashes=record.getJSONArray("unknown_effects").let {a->(0 until a.length()).map {a.getString(it)}.toSet()}
            return effects.filter {it.capability==CapabilityIds.POST_WHATSAPP_MEDIA_STATUS &&
                it.state==SideEffectState.UNCERTAIN && OwnerBacklogArchive.fingerprint(it) in hashes &&
                it.createdAt<record.getLong("at") && it.updatedAt<record.getLong("at")}
        }
    }
}
