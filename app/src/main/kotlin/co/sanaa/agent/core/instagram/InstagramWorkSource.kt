package co.sanaa.agent.core.instagram
import android.content.Context
import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.*
import org.json.JSONObject
class InstagramWorkSource(private val context:Context):WorkSource {
    override val domain=Domain.INSTAGRAM
    override suspend fun propose(snapshot:WorldSnapshot):List<WorkItem> {
        val settings=InstagramSettings(context)
        if(!settings.enabled || !snapshot.canSendExternal || snapshot.ownerActive)return emptyList()
        val runtime=AgentRuntime.get(context)
        if(settings.account.isBlank()) return listOf(WorkItem("instagram-detect:${settings.enabledAt}:${System.currentTimeMillis()/900000}",domain,WorkKind.INSTAGRAM_PUBLISH,
            JSONObject().put("detect_account_only",true),200.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=30,
            requires=setOf(Capability.SCREEN),riskTier=RiskTier.LOW))
        val scope=TerminalShopIdentity.observedScopeHint(context) ?: return emptyList()
        val retired=InstagramPreparationRetirement.retire(runtime.workQueue.writableDatabase,settings.account,scope,
            co.sanaa.agent.BuildConfig.VERSION_CODE)
        if(retired>0)runtime.evaluation.record("instagram_preparation_superseded",fields=JSONObject()
            .put("count",retired).put("publication_attempted",false).put("receipts_preserved",true))
        val retryClock=InstagramPreparationRetryClock(context)
        val retryAt=retryClock.channelEligibleAt(settings.account,scope)
        if(System.currentTimeMillis()<retryAt) {
            val deferred=InstagramPreparationRetirement.deferDuringCooldown(runtime.workQueue.writableDatabase,
                settings.account,scope,retryAt)
            if(deferred>0)runtime.evaluation.record("instagram_preparation_cooldown_deferred",fields=JSONObject()
                .put("count",deferred).put("retry_at",retryAt).put("receipts_preserved",true).put("publication_attempted",false))
            settings.status("Instagram preparation is cooling down after a safe navigation failure; other channels continue")
            return emptyList()
        }
        val receipts=runtime.memory.allSideEffectTransactions().associateBy { it.idempotencyKey }
        val known=runtime.workQueue.readableDatabase.rawQuery(
            "SELECT dedupe_key,status FROM work_items WHERE kind='INSTAGRAM_PUBLISH'",null).use { c ->
            buildMap<String,String> { while(c.moveToNext())put(c.getString(0),c.getString(1)) }
        }
        val pending=runtime.workQueue.readableDatabase.rawQuery("SELECT dedupe_key,kind,payload,created_at FROM work_items WHERE status='COMPLETED' AND kind IN ('TIKTOK_POST_PUBLISH','WA_BROADCAST') AND created_at>=? ORDER BY created_at DESC LIMIT 30",arrayOf(settings.enabledAt.toString())).use { c ->
            buildList {
                while(c.moveToNext()) {
                    val source=c.getString(0);val receipt=receipts[source] ?: continue
                    val payload=runCatching { JSONObject(c.getString(2)) }.getOrNull() ?: continue
                    val kind=WorkKind.valueOf(c.getString(1))
                    if(payload.optString("shop_scope")!=scope || !InstagramCrossPostPolicy.publicSource(kind,receipt.capability,payload,receipt.state))continue
                    val baseKey=InstagramCrossPostPolicy.key(settings.account,scope,InstagramCrossPostPolicy.contentIdentity(payload))
                    val key=InstagramPreparationRecoveryPolicy.renewableProposal(baseKey,known,InstagramPreparationRecoveryPolicy.hasPublicationHistory(baseKey,receipts.keys),
                        co.sanaa.agent.BuildConfig.VERSION_CODE,System.currentTimeMillis(),retryClock.eligibleAt(baseKey)) ?: continue
                    val p=JSONObject(payload.toString()).put("instagram_account",settings.account).put("instagram_mode",settings.mode)
                        .put("source_post_key",source).put("source_capability",receipt.capability)
                    add(WorkItem(key,domain,WorkKind.INSTAGRAM_PUBLISH,p,220.0,urgencyHalfLifeHours=2.0,estimatedScreenSeconds=150,
                        requires=setOf(Capability.SCREEN,Capability.NETWORK,Capability.CONSENT_TIER_2),riskTier=RiskTier.MEDIUM))
                }
            }
        }
        if(pending.isEmpty())settings.status("Waiting for a new verified public TikTok post or WhatsApp Status from this shop")
        return pending.take(3)
    }
}
