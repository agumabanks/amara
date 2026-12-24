package co.sanaa.agent.core.instagram
import android.content.Context
import co.sanaa.agent.actions.*
import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.*
import co.sanaa.agent.core.work.WorkStatus
import co.sanaa.agent.modules.AmaraAdSpec
class InstagramPublisher(private val context:Context,private val actions:AccessibilityActions,private val effects:SideEffectRunner) {
    suspend fun execute(item:WorkItem):WorkResult {
        val settings=InstagramSettings(context);val account=item.payload.optString("instagram_account")
        fun held(reason:String):WorkResult { settings.status(reason);return WorkResult(item,WorkStatus.ESCALATED,
            failure=FailureInfo(FailureClass.PRECONDITION_GONE,reason,false)) }
        if(!settings.enabled)return WorkResult(item,WorkStatus.SKIPPED)
        if(item.payload.optBoolean("detect_account_only")) {
            val detected=InstagramDeviceSurface(context,actions).detectAccount()
                ?: return held("Instagram profile could not be identified reliably; open your profile and retry detection. Other channels continue.")
            if(!settings.bindDetected(detected))return held("Could not save the observed Instagram account")
            settings.status("Detected @$detected; waiting for new verified public ads")
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Current Instagram account detected; no publication attempted"))
        }
        if(!InstagramSettings.validAccount(account) || account!=settings.account)return held("Instagram account changed; no publication attempted")
        val runtime=AgentRuntime.get(context);val source=item.payload.optString("source_post_key")
        val boost = item.payload.optString("promote_campaign_id").takeIf(String::isNotBlank)?.let(runtime.promoteCampaigns::campaign)
        val upload = boost?.uploadedOffer
        if (upload != null) {
            val scope = boost.shopScope
            fun ready() = settings.enabled && settings.mode != "post" && settings.account == account &&
                co.sanaa.agent.core.promote.PromoteDispatchPolicy.allows(runtime.promoteCampaigns.campaign(boost.id),item.dedupeKey)
            if (!ready() || scope != runtime.currentShopScope() ||
                runtime.memory.latestVerifiedSideEffectAt(CapabilityIds.POST_INSTAGRAM,account) + 3_600_000L > System.currentTimeMillis() ||
                runtime.memory.unresolvedSideEffectTransactions(CapabilityIds.POST_INSTAGRAM,account).isNotEmpty() ||
                runtime.memory.hasInFlightPublication(CapabilityIds.POST_INSTAGRAM,account))
                return held("Instagram account or previous delivery needs attention")
            val file = runtime.backend.boundPromoteMedia(scope,upload,"instagram_reels",item.dedupeKey,"tiktok-bound-video")
            val surface = InstagramDeviceSurface(context,actions)
            if (!surface.prepare(file,upload.caption,account,true)) return held("Instagram stopped at ${surface.lastStage}")
            val content = "${upload.caption}\nmedia-sha256:${upload.portraitDigest}"
            val outcome = effects.execute(capabilityId=CapabilityIds.POST_INSTAGRAM,workKey=item.dedupeKey,
                idempotencyKey=item.dedupeKey,target=account,content=content,
                inputs=mapOf("shop_scope" to scope,"target" to account,"message" to content),initiator=Initiator.RECURRING_SCHEDULE,
                preflight={ if (ready() && runtime.currentShopScope()==scope) null else "Boost or Instagram account changed" },
                act={ ready() && actions.transacted { publishInstagram(account,upload.caption) } },
                verify={ surface.verify(account,upload.caption) })
            if (WorkExecutor.verifiedEffect(outcome)) return WorkResult(item,WorkStatus.DONE)
            return held("Instagram needs delivery review")
        }
        val receipt=runtime.memory.findSideEffectTransaction(source) ?: return held("Public source receipt is missing")
        if(receipt.state!=SideEffectState.VERIFIED || receipt.capability!=item.payload.optString("source_capability"))return held("Source publication is not verified")
        val sourceRow=runtime.workQueue.readableDatabase.rawQuery("SELECT kind,payload FROM work_items WHERE dedupe_key=? AND status='COMPLETED'",arrayOf(source)).use { c ->
            if(c.moveToFirst()) WorkKind.valueOf(c.getString(0)) to org.json.JSONObject(c.getString(1)) else null }
            ?: return held("Public source job is unavailable; nothing dispatched")
        if(!InstagramCrossPostPolicy.publicSource(sourceRow.first,receipt.capability,sourceRow.second,receipt.state) ||
            listOf("shop_scope","image_url","caption","message","ad").any { sourceRow.second.opt(it)?.toString()!=item.payload.opt(it)?.toString() })
            return held("Instagram artwork no longer matches the verified public source")
        val scope=item.payload.optString("shop_scope")
        val shop=ShopSessionRecovery({TerminalShopIdentity.readFresh(context)},
            {TerminalSessionScreenRecovery.reopen(context,actions)},{kotlinx.coroutines.delay(1000)}).ensure()
        if(shop.scope!=scope)return held("Instagram source belongs to a different shop")
        val caption=item.payload.optString("caption").ifBlank { item.payload.optString("message") }
        val ad=item.payload.optJSONObject("ad")?.let(AmaraAdSpec::fromJson) ?: return held("Public ad artwork is missing")
        if(caption.isBlank())return held("Public ad caption is missing")
        val expectedKey=InstagramCrossPostPolicy.key(account,scope,InstagramCrossPostPolicy.contentIdentity(item.payload))
        val historical=runtime.memory.allSideEffectTransactions().filter {
            it.idempotencyKey==expectedKey || it.idempotencyKey.startsWith("$expectedKey:preparation:")
        }
        val prior=historical.firstOrNull()
        if(!InstagramPreparationRecoveryPolicy.matches(item.dedupeKey,expectedKey,
                co.sanaa.agent.BuildConfig.VERSION_CODE,prior!=null))return held("Instagram content binding changed; nothing dispatched")
        if(prior?.state?.noAutoRetry==true)return held("This Instagram creative already has a delivery record; no duplicate attempted")
        val format=InstagramCrossPostPolicy.format(item.payload.optString("instagram_mode"),ad.format)
        val creative=ad.copy(format=format,motion=if(format=="photo")null else ad.motion)
        val file=actions.prepareBoundTikTokAd(item.payload.optString("image_url"),item.dedupeKey,creative)
        val surface=InstagramDeviceSurface(context,actions)
        if(!surface.prepare(file,caption,account,format=="video")) {
            if(surface.lastStage in setOf("profile_unconfirmed","import_foreground_unavailable","editor_unconfirmed"))
                InstagramPreparationRetryClock(context).failed(expectedKey)
            return held("Instagram preparation stopped at ${surface.lastStage}; no publication dispatched")
        }
        val digest=BoundTikTokMedia.sha256(file)
        val outcome=effects.execute(capabilityId=CapabilityIds.POST_INSTAGRAM,workKey=item.dedupeKey,idempotencyKey=InstagramPreparationRecoveryPolicy.publicationKey(expectedKey),
            target=account,content="$caption\nmedia-sha256:$digest",inputs=mapOf("shop_scope" to scope,"target" to account,"message" to "$caption\nmedia-sha256:$digest"),
            initiator=Initiator.RECURRING_SCHEDULE,preflight={
                if(!settings.enabled || settings.account!=account) "Instagram disabled or account changed"
                else if(ad.studio?.has(co.sanaa.agent.modules.SeasonalDeal.KEY)==true)
                    AdStudioSettings(context).publicationReason(item.payload,runtime.soko)
                else null
            },
            act={actions.transacted { publishInstagram(account,caption) }},verify={surface.verify(account,caption)})
        if(outcome is SideEffectOutcome.Failed && outcome.reason=="external trigger was never dispatched.")
            surface.discardUnpublishedPreparation()
        val verified=outcome is SideEffectOutcome.Verified || (outcome is SideEffectOutcome.DuplicateBlocked && outcome.existingState==SideEffectState.VERIFIED)
        settings.status(if(verified)"Verified Instagram ${if(format=="video")"reel" else "post"} on @$account" else "Instagram result needs review: $outcome")
        return WorkResult(item,if(verified)WorkStatus.DONE else WorkStatus.ESCALATED,
            failure=if(verified)null else FailureInfo(FailureClass.UNKNOWN,"Instagram: $outcome; no automatic replay of an unconfirmed publication",false))
    }
}
