package co.sanaa.agent.core.shorts

import android.content.Context
import co.sanaa.agent.actions.*
import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.*
import co.sanaa.agent.core.work.WorkStatus
import kotlinx.coroutines.delay

class ShortsPublisher(private val context: Context, private val actions: AccessibilityActions, private val effects: SideEffectRunner) {
    suspend fun execute(item: WorkItem): WorkResult {
        val temporaryMedia=mutableSetOf<java.io.File>()
        var originalMedia:java.io.File?=null
        try {
        val settings=ShortsSettings(context)
        val source=item.payload.optString("source_post_key")
        fun held(reason: String): WorkResult {
            settings.status(reason)
            ShortsQueue(context).use { it.update(source,"HELD",reason) }
            return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.PRECONDITION_GONE,reason,false))
        }
        if(!settings.enabled) return WorkResult(item,WorkStatus.SKIPPED)
        val channel=item.payload.optString("youtube_channel")
        val visibility=settings.visibility
        val madeForKids=settings.madeForKids
        val prepareOnly = item.payload.optBoolean("prepare_only")
        if(channel!=settings.channel || !ShortsMediaPolicy.validHandle(channel) || (!prepareOnly && !settings.audioCleared))
            return held("Channel or soundtrack permission is not ready")
        val runtime=AgentRuntime.get(context)
        val policyState=YouTubePolicyState(context)
        if (policyState.observe(channel,actions) || policyState.blocked(channel)) {
            settings.status("POLICY_STATE_DETECTED: YouTube actions parked for owner review")
            return WorkResult(item,WorkStatus.SKIPPED,
                failure=FailureInfo(FailureClass.POLICY_BLOCKED,"POLICY_STATE_DETECTED",false))
        }
        val transactions=runtime.memory.allSideEffectTransactions()
        if(!prepareOnly) ShortsMediaPolicy.priorDispatch(source,transactions)?.let { prior ->
            val state=if(prior.state==SideEffectState.VERIFIED) "VERIFIED" else "UNCERTAIN"
            ShortsQueue(context).use { it.update(source,state,"Previous upload retained across restart; no replay") }
            settings.status("Previous upload $state; no new upload dispatched")
            return WorkResult(item,WorkStatus.SKIPPED)
        }
        val original=item.payload.optBoolean("catalogue_cycle") && runtime.activityCycle.enabled && item.dedupeKey.startsWith("youtube-original:")
        if(!original && runtime.memory.findSideEffectTransaction(source)?.let { it.capability==CapabilityIds.POST_TIKTOK && it.state==SideEffectState.VERIFIED } != true)
            return held("Source TikTok publication is not verified")
        if(!prepareOnly && ShortsCadence.dailyDispatches(transactions, channel, System.currentTimeMillis(), settings.zone)>=settings.dailyCap) {
            runtime.evaluation.record("youtube_publish_block",item.dedupeKey,org.json.JSONObject().put("reason_code","RATE_CAP"))
            settings.status("RATE_CAP: YouTube daily cap reached")
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"RATE_CAP",false))
        }
        val scope=item.payload.optString("shop_scope")
        val shop=ShopSessionRecovery(read={TerminalShopIdentity.readFresh(context)},
            reopen={TerminalSessionScreenRecovery.reopen(context,actions)},
            settle={delay(1000)}).ensure()
        if(scope.isBlank() || scope!=shop.scope) return held("Shorts source belongs to a different Terminal shop")
        var originalListingId=""
        val originalContent=if(original) {
            val listings=runtime.soko.promotableOfferings().filter { it.raw.optString("shop_scope")==scope }
            val prepared=co.sanaa.agent.modules.AdOfferingPreparation.choose(listings,"",
                select={ candidates -> runtime.growthStore.selectForAudience(candidates,"youtube:$scope") },
                headline={ candidate -> co.sanaa.agent.modules.AdHeadlinePlanner.choose(candidate,runtime.groq,item.dedupeKey) },
                rejected={ candidate -> runtime.learningLoop.recordAction("YOUTUBE_HEADLINE_REJECTED","YOUTUBE",false,candidate.id) },
                mediaReady={ candidate ->
                    try {
                        val title=co.sanaa.agent.modules.AdHeadline.fallback(candidate.title)
                        val content=co.sanaa.agent.modules.TikTokProductContent.from(candidate,runtime.config.publicAdWhatsApp,
                            candidate.raw.optString("shop_name"),title,creativeVariant=item.dedupeKey.hashCode(),youtubeSafeCta=true)
                        content!=null && actions.catalogueAdPhotosReady(content.imageUrl,content.ad)
                    } catch (_: co.sanaa.agent.modules.AdHeadlineUnavailable) { true }
                },
                mediaRejected={ candidate -> runtime.evaluation.record("youtube_photo_candidate_rejected",item.dedupeKey,
                    org.json.JSONObject().put("listing_id",candidate.id).put("dispatch_started",false)) })
                ?: return held("No eligible catalogue offering; no upload dispatched")
            originalListingId=prepared.listing.id
            co.sanaa.agent.modules.TikTokProductContent.from(prepared.listing,runtime.config.publicAdWhatsApp,
                prepared.listing.raw.optString("shop_name"),prepared.headline,creativeVariant=item.dedupeKey.hashCode(),youtubeSafeCta=true)
                ?: return held("Catalogue creative is incomplete; no upload dispatched")
        } else null
        val caption=originalContent?.caption ?: item.payload.optString("caption")
        val title=(originalContent?.ad?.headline ?: item.payload.optJSONObject("ad")?.optString("headline").orEmpty()).take(100)
        if(title.isBlank()) return held("Source ad title is missing")
        val youtubeTitle=YouTubeLinkPolicy.cleanTitle(title)
        val youtubeDescription=YouTubeLinkPolicy.clean(caption,settings.youtubeLinksEnabled)
        if (!YouTubeLinkPolicy.safe(youtubeTitle,youtubeDescription)) {
            runtime.evaluation.record("youtube_publish_block",item.dedupeKey,org.json.JSONObject().put("reason_code","LINK_BLOCKED"))
            settings.status("LINK_BLOCKED: YouTube text failed the link policy")
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"LINK_BLOCKED",false))
        }
        if (caption != youtubeDescription || title != youtubeTitle) runtime.evaluation.record("youtube_publish_block",item.dedupeKey,
            org.json.JSONObject().put("reason_code","LINK_BLOCKED").put("action","removed links from YouTube description"))
        val historyKey="history:${channel.lowercase()}"
        val historyPrefs=context.getSharedPreferences("youtube_policy_guard",Context.MODE_PRIVATE)
        val history=runCatching { org.json.JSONArray(historyPrefs.getString(historyKey,"[]")) }.getOrDefault(org.json.JSONArray())
        if(YouTubeContentGate.duplicate(youtubeTitle,youtubeDescription,history)) {
            runtime.evaluation.record("youtube_publish_block",item.dedupeKey,org.json.JSONObject().put("reason_code","DUPLICATE_CONTENT"))
            settings.status("DUPLICATE_CONTENT: Rewrite or skip this YouTube post")
            return WorkResult(item,WorkStatus.SKIPPED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,"DUPLICATE_CONTENT",false))
        }
        if(originalContent!=null) {
            val payload=org.json.JSONObject(item.payload.toString()).put("caption",caption).put("ad",originalContent.ad.toJson())
                .put("listing_id",originalListingId).put("image_url",originalContent.imageUrl)
            if(!runtime.workQueue.bindShortsPayload(item.dedupeKey,payload)) return held("Could not retain original Short before upload")
            if(ShortsQueue(context).use { it.offer(source,payload,"catalogue_variant") } == ShortsQueue.Admission.FULL) return held("Shorts preparation queue is full; no upload dispatched")
        }
        settings.status(if(original) "Preparing original catalogue video" else "Retrieving verified TikTok video and soundtrack")
        val file=try { if(originalContent!=null) actions.prepareBoundTikTokAd(originalContent.imageUrl,item.dedupeKey,originalContent.ad,mediaStore="youtube-bound-video")
            else TikTokFinishedExport(context,actions).capture(caption,source) }
            catch(e: Exception) { if(e is kotlinx.coroutines.CancellationException) throw e;return held(e.message ?: "TikTok export failed") }
        if(original) originalMedia=file
        val normalizationSource=if(original) java.io.File(java.io.File(context.cacheDir,"agent-creatives").apply { mkdirs() },"youtube-${BoundTikTokMedia.sha256(item.dedupeKey.toByteArray())}.mp4").also { file.copyTo(it,overwrite=true);temporaryMedia.add(it) } else file
        val normalized=try { ShortsAudioNormalizer.normalize(normalizationSource, allowSilentOriginal=original) }
            catch(e: Exception) { if(e is kotlinx.coroutines.CancellationException) throw e;return held(e.message ?: "Audio normalization failed") }
        if(original) temporaryMedia.add(normalized)
        val refreshedShop=ShopSessionRecovery(read={TerminalShopIdentity.readFresh(context)},
            reopen={TerminalSessionScreenRecovery.reopen(context,actions)},
            settle={delay(1000)}).ensure()
        if(refreshedShop.scope!=scope) return held("Terminal shop changed during media preparation")
        if(!OwnerPower(context).isOn()) {
            ShortsQueue(context).use { it.update(source,"HELD","Owner paused Amara before upload dispatch") }
            settings.status("Owner paused Amara; no upload dispatched")
            return WorkResult(item,WorkStatus.SKIPPED,
                failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Owner paused Amara before upload dispatch",false))
        }
        if(!settings.enabled || settings.channel!=channel)
            return held("Amara or YouTube settings changed during preparation")
        val digest=BoundTikTokMedia.sha256(normalized)
        if(original) {
            val payload=org.json.JSONObject(item.payload.toString()).put("caption",caption).put("ad",originalContent!!.ad.toJson()).put("listing_id",originalListingId).put("image_url",originalContent.imageUrl)
            payload.put("bound_media_sha256",BoundTikTokMedia.sha256(file)).put("upload_media_sha256",digest)
            if(!runtime.workQueue.bindShortsPayload(item.dedupeKey,payload)) return held("Could not retain upload media proof")
        }
        val surface=ShortsDeviceSurface(context,actions)
        settings.status("Preparing Short for $channel")
        if(!surface.prepare(normalized,youtubeTitle,youtubeDescription,channel,visibility,madeForKids,allowSilentOriginal=original)) {
            if(policyState.blocked(channel)) return WorkResult(item,WorkStatus.SKIPPED,
                failure=FailureInfo(FailureClass.POLICY_BLOCKED,"POLICY_STATE_DETECTED",false))
            val failedStage=surface.lastStage
            val closed=surface.discardPreparation()
            return held("YouTube $failedStage could not be verified; no upload dispatched" +
                if(closed) "; editor closed" else "; editor needs review")
        }
        if (prepareOnly) {
            if(!surface.discardPreparation()) return held("Details verified, but the preparation editor still needs to be closed; no upload dispatched")
            settings.status("Preparation verified for $channel; no upload dispatched")
            return WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("YouTube prepared original TikTok video and sound; channel and details checked; no upload dispatched"))
        }
        if(item.payload.optString("daily_plan").isNotBlank()) {
            val runtime=AgentRuntime.get(context)
            if(scope != item.payload.optString("posting_shop") || channel != item.payload.optString("posting_account")) return held("YouTube account or shop changed from daily plan")
            runtime.dailyPosting.permit(item)?.let { return held(it) }
        }
        val outcome=effects.execute(capabilityId=CapabilityIds.POST_YOUTUBE_SHORT,
            inputs=mapOf("shop_scope" to scope,"target" to channel,"message" to "$youtubeTitle\n$youtubeDescription\n$digest"),
            workKey=item.dedupeKey,idempotencyKey=item.dedupeKey,target=channel,content="$youtubeTitle\n$youtubeDescription\n$digest",initiator=Initiator.RECURRING_SCHEDULE,
            preflight={ if(!settings.enabled || settings.channel!=channel || !settings.audioCleared ||
                settings.visibility!=visibility || settings.madeForKids!=madeForKids) "YouTube settings changed" else null },
            act={ actions.transacted {
                if (policyState.observe(channel,actions) || policyState.blocked(channel)) false
                else publishScheduledYouTubeShort(channel,youtubeTitle,youtubeDescription) { AgentRuntime.get(context).dailyPosting.permit(item,dispatch=true)==null }
            } },verify={surface.verify(title,channel)})
        if(policyState.blocked(channel)) return WorkResult(item,WorkStatus.SKIPPED,
            failure=FailureInfo(FailureClass.POLICY_BLOCKED,"POLICY_STATE_DETECTED",false))
        if(WorkExecutor.ownerStoppedBeforeDispatch(outcome)) {
            ShortsQueue(context).use { it.update(source,"HELD","Owner paused Amara before upload dispatch") }
            settings.status("Owner paused Amara; no upload dispatched")
            return WorkResult(item,WorkStatus.SKIPPED,
                failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Owner paused Amara before upload dispatch",false))
        }
        val verified=outcome is SideEffectOutcome.Verified ||
            (outcome is SideEffectOutcome.DuplicateBlocked && outcome.existingState == SideEffectState.VERIFIED)
        val possibleDispatch = ShortsCadence.consumes(outcome) && !verified
        if(verified || possibleDispatch) historyPrefs.edit().putString(historyKey,
            YouTubeContentGate.append(history,youtubeTitle,youtubeDescription).toString()).commit()
        val status=if(verified) "VERIFIED" else if(possibleDispatch) "UNCERTAIN" else "HELD"
        if(outcome is SideEffectOutcome.Failed || outcome is SideEffectOutcome.Rejected ||
            (outcome is SideEffectOutcome.DuplicateBlocked && !outcome.existingState.noAutoRetry)) {
            // Proven pre-dispatch failure: the external trigger never dispatched, so the
            // prepared editor holds no upload evidence and can be cleaned up. UNCERTAIN
            // outcomes keep the editor state for owner review instead.
            val closed=surface.discardPreparation()
            ShortsQueue(context).use { it.update(source,status,
                "Shorts upload was not dispatched: $outcome" + if(closed) "; editor closed" else "; editor needs review") }
            settings.status("Shorts upload was not dispatched")
            return WorkResult(item,WorkStatus.ESCALATED,
                failure=FailureInfo(FailureClass.UNKNOWN,"Shorts dispatch: $outcome",false))
        }
        ShortsQueue(context).use { it.update(source,status,outcome.toString()) }
        settings.status("$status: $title")
        // Only a possible or proven external dispatch consumes the interval.
        // The durable receipt also reconstructs the deadline if the process dies
        // before this legacy preference is committed.
        if(verified || possibleDispatch) context.getSharedPreferences("youtube_shorts",Context.MODE_PRIVATE).edit()
            .putLong("next_at",System.currentTimeMillis()+ShortsCadence.variedInterval(transactions,channel,settings.intervalMinutes)*60_000L).commit()
        return WorkResult(item,if(verified) WorkStatus.DONE else WorkStatus.ESCALATED,
            outcomeFacts=if(verified) listOf("Verified Short: $title on $channel") else emptyList(),
            failure=if(verified) null else FailureInfo(FailureClass.UNKNOWN,"Shorts outcome: $outcome",false))
        } finally {
            originalMedia?.let { file ->
                val runtime=AgentRuntime.get(context)
                runCatching { BoundMediaCleanupPolicy(context.filesDir,runtime.memory,runtime.workQueue).releaseUnusedOriginal(item.dedupeKey,file) }.onSuccess { released ->
                    if(released) runtime.evaluation.record("unused_original_media_reclaimed",item.dedupeKey,org.json.JSONObject().put("dispatch_started",false).put("bytes",file.length()))
                }.onFailure { android.util.Log.w("ShortsPublisher","Unused media cleanup held: ${it.javaClass.simpleName}") }
            }
            if(temporaryMedia.isNotEmpty()) {
                val effect=AgentRuntime.get(context).memory.findSideEffectTransaction(item.dedupeKey)
                if(effect==null || effect.state in setOf(SideEffectState.VERIFIED,SideEffectState.FAILED,SideEffectState.CANCELLED,SideEffectState.EXPIRED))
                    temporaryMedia.forEach { it.delete() }
            }
        }

    }
}
