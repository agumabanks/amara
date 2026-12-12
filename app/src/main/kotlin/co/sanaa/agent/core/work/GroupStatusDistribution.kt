package co.sanaa.agent.core.work

import co.sanaa.agent.actions.*
import co.sanaa.agent.core.*
import org.json.JSONObject
import java.io.File

/** A separate slot per permitted group. Never route a group Status to a chat or My Status. */
internal class GroupStatusDistribution(private val runtime:AgentRuntime):WorkSource {
    override val domain=Domain.WHATSAPP
    private val context get()=runtime.applicationContext
    companion object {
        const val DAY=86_400_000L
        fun identity(scope:String,groupId:String)=ContentHashing.hash("$scope:$groupId")
        fun key(scope:String,groupId:String,now:Long)="wa-group-status:v2:${now/DAY}:"+identity(scope,groupId)
        // Preserve the actual reviewed ad, including promotion and studio revision.
        // A source key by itself looks like legacy media to the executor.
        fun payload(scope:String,id:String,target:String,video:GroupStatusVideo,alwaysOn:Boolean):JSONObject =
            JSONObject().put("group_status_video",true).put("group_id",id)
                .put("group_target",target).put("shop_scope",scope)
                .put("source_post_key",video.source).put("video_digest",video.digest)
                .put("listing_id",video.payload.getString("listing_id"))
                .put("ad",JSONObject(video.payload.getJSONObject("ad").toString()))
                .put("owner_always_on",alwaysOn)

        fun due(now:Long,last:Long,intervalMinutes:Int)=last==0L ||
            now-last>=maxOf(DAY,intervalMinutes.coerceIn(10,10080)*60000L)
    }

    private fun permitted(scope:String,entry:DirectoryEntry):Boolean =
        runtime.config.ownerAllowsWork() && runtime.config.whatsAppGroupsEnabled && runtime.config.whatsAppStatusEnabled &&
            DistributionHistory.enabled(context,scope) && !CreativeQualityHold(context).active &&
            // eligible resolves the full current directory, including aliases, and requires this exact id.
            entry.canMonitor && OwnerGroupPromotions.eligible(entry,runtime.contacts) &&
            runtime.groupSettings.allows(entry,"promote") && runtime.groupSettings.row(entry)["paused"]==false &&
            File(context.noBackupFilesDir,"group-status-exclusions").let { exclusions ->
                exclusions.isFile && ContentHashing.hash(entry.displayName) !in exclusions.readLines()
            }

    private fun last(target:String):Long = runtime.memory.readableDatabase.rawQuery(
        "SELECT max(created_at) FROM side_effect_transactions WHERE capability=? AND target=? AND state NOT IN ('FAILED','CANCELLED','EXPIRED')",
        arrayOf(CapabilityIds.POST_WHATSAPP_GROUP_STATUS,target)).use { it.moveToFirst();it.getLong(0) }

    override suspend fun propose(snapshot:WorldSnapshot):List<WorkItem> {
        if(!snapshot.networkAvailable || snapshot.ownerActive || snapshot.quietHours && !runtime.config.whatsAppAlwaysOn ||
            !runtime.config.whatsAppGroupsEnabled || !runtime.config.whatsAppStatusEnabled)return emptyList()
        val scope=TerminalShopIdentity.observedScopeHint(context) ?: return emptyList()
        if(!DistributionHistory.enabled(context,scope))return emptyList()
        val account=runtime.dailyPosting.tikTokHandle().takeIf(String::isNotBlank) ?: return emptyList()
        val now=System.currentTimeMillis()
        val groups=runtime.contacts.listAll().filter { it.isGroup && it.canSend && it.canMonitor &&
            due(now,last(identity(scope,it.id)),runtime.groupSettings.interval(it)) &&
            runtime.workQueue.boundPayload(key(scope,it.id,now))==null && permitted(scope,it) }
        if(groups.isEmpty())return emptyList()
        val sources=runtime.memory.recentTikTokVideos(account,now-DAY).mapNotNull { receipt ->
            runCatching { GroupStatusVideo.read(runtime,receipt,scope,account) }.getOrNull()
        }
        runtime.evaluation.record("whatsapp_group_status_sources",fields=JSONObject()
            .put("eligible_groups",groups.size).put("verified_videos",sources.size).put("send_attempted",false))
        return groups.mapNotNull { entry ->
            val video=sources.firstOrNull { runtime.groupSettings.acceptsUploadedOffer(entry,it.payload.optString("caption")) }
                ?: return@mapNotNull null
            WorkItem(key(scope,entry.id,now),domain,WorkKind.WA_BROADCAST,
                payload(scope,entry.id,entry.displayName,video,runtime.config.whatsAppAlwaysOn),
                baseValueKes=180.0,urgencyHalfLifeHours=8.0,estimatedScreenSeconds=80,
                requires=setOf(Capability.NETWORK,Capability.SCREEN,Capability.CONSENT_TIER_2),
                riskTier=RiskTier.MEDIUM,createdAt=now)
        }
    }

    suspend fun publish(item:WorkItem,runner:SideEffectRunner,actions:AccessibilityActions):WorkResult {
        val p=item.payload
        val id=p.optString("group_id")
        val target=p.optString("group_target")
        val scope=p.optString("shop_scope")
        val account=runtime.dailyPosting.tikTokHandle()
        val source=p.optString("source_post_key")
        val destination=identity(scope,id)
        fun held(reason:String,retry:Boolean=false)=WorkResult(item,if(retry) WorkStatus.FAILED else WorkStatus.SKIPPED,
            noExternalAction=true,failure=FailureInfo(if(retry)FailureClass.APP_STATE else FailureClass.POLICY_BLOCKED,
                reason,retry,if(retry)120000L else null))
        val now=System.currentTimeMillis()
        val entry=runtime.contacts.byId(id) ?: return held("Group Status destination unavailable")
        if(id.isBlank() || entry.displayName!=target || key(scope,id,item.createdAt)!=item.dedupeKey ||
            now-item.createdAt !in 0L..DAY || !permitted(scope,entry) ||
            !due(now,last(destination),runtime.groupSettings.interval(entry)))return held("Group Status permission or cadence changed")
        if(runtime.currentShopScope()!=scope || account.isBlank())return held("Group Status account changed")
        val receipt=runtime.memory.findSideEffectTransaction(source)?.takeIf { now-it.updatedAt in 0L..DAY }
            ?: return held("No recent TikTok feed receipt")
        val video=GroupStatusVideo.read(runtime,receipt,scope,account)?.takeIf { it.digest==p.optString("video_digest") }
            ?: return held("TikTok video is unavailable or has changed")
        if (p.optString("listing_id")!=video.payload.optString("listing_id") ||
            p.optJSONObject("ad")?.toString()!=video.payload.getJSONObject("ad").toString())
            return held("Source creative changed after scheduling")
        val caption=video.payload.getString("caption")
        val listing=runtime.soko.promotableOfferings().singleOrNull {
            it.id==video.payload.optString("listing_id") && it.raw.optString("shop_scope")==scope }
            ?: return held("Group Status listing no longer available")
        if(!runtime.groupSettings.acceptsOffer(entry,listing) || !runtime.groupSettings.acceptsUploadedOffer(entry,caption))
            return held("Group topics changed")
        val content="video-sha256:${video.digest}"
        val duplicate=runtime.memory.readableDatabase.rawQuery(
            "SELECT 1 FROM side_effect_transactions WHERE capability=? AND target=? AND content_hash=? AND state NOT IN ('FAILED','CANCELLED','EXPIRED') LIMIT 1",
            arrayOf(CapabilityIds.POST_WHATSAPP_GROUP_STATUS,destination,ContentHashing.hash(content))).use { it.moveToFirst() }
        if(duplicate)return held("Group Status already attempted for this video")
        val clip=GroupStatusGallery(context).stage(video) ?: return held("Gallery cannot uniquely identify the saved TikTok ad",true)
        fun allowed()=runtime.contacts.byId(id)?.let { live ->
            live.displayName==target && permitted(scope,live) && runtime.groupSettings.acceptsOffer(live,listing) &&
                runtime.groupSettings.acceptsUploadedOffer(live,caption) && runtime.dailyPosting.tikTokHandle()==account &&
                runtime.config.remoteWorkPaused==false && !runtime.config.systemLockout &&
                !DeviceActivityMonitor.isUserLikelyActive() && !runtime.workLoop.inspectionPauseActive() &&
                runCatching { runtime.currentShopScope()==scope }.getOrDefault(false) &&
                AdStudioSettings(context).staleReason(video.payload)==null
        }==true
        // A fresh preparation is permitted only with explicit non-dispatch proof.
        var effectKey=item.dedupeKey
        for(round in 1..4) {
            val previous=runtime.memory.findSideEffectTransaction(effectKey) ?: break
            if(previous.state!=SideEffectState.FAILED || previous.evidence!=EXTERNAL_TRIGGER_NEVER_DISPATCHED ||
                previous.capability!=CapabilityIds.POST_WHATSAPP_GROUP_STATUS || previous.target!=destination ||
                previous.contentHash!=ContentHashing.hash(content) || round>=4)
                return held("Prior Group Status attempt retained without replay")
            effectKey=item.dedupeKey+":preparation:$round"
        }
        val outcome=runner.execute(capabilityId=CapabilityIds.POST_WHATSAPP_GROUP_STATUS,
            workKey=item.dedupeKey,idempotencyKey=effectKey,target=destination,content=content,
            inputs=mapOf("shop_scope" to scope,"mediaUri" to clip.uri.toString(),"mimeType" to "video/mp4","caption" to caption),
            initiator=Initiator.RECURRING_SCHEDULE,
            preflight={ AdStudioSettings(context).publicationReason(video.payload,runtime.soko) ?:
                if(allowed())null else "Group Status destination or shop changed" },
            act={ actions.transacted {
                publishGroupVideo(id,target,clip.uri,clip.digest,clip.duration,clip.description,caption,::allowed)
            } },
            verify={ actions.verifyGroupVideo(target,caption) })
        return when(WorkExecutor.publicationStatus(outcome)) {
            WorkStatus.DONE -> WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Group Status publication verified"))
            WorkStatus.ESCALATED -> WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,
                "Group Status delivery unknown. The same video cannot replay.",false))
            else -> {
                runtime.evaluation.record("whatsapp_group_status_preparation",fields=JSONObject()
                    .put("stage",outcome.javaClass.simpleName).put("send_attempted",false))
                held("Group Status preparation stopped before Send",outcome is SideEffectOutcome.Failed)
            }
        }
    }
}
