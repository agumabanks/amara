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
        var yieldedPreparation=false
        var sharedClaim:SharedPublicationClaim?=null
        try {
        val settings=ShortsSettings(context)
        val source=item.payload.optString("source_post_key").ifBlank { item.dedupeKey }
        val prepareOnly = item.payload.optBoolean("prepare_only")
        fun held(reason: String): WorkResult {
            if (prepareOnly) {
                settings.preparationStatus(reason)
                return WorkResult(item, WorkStatus.SKIPPED, outcomeFacts = listOf(reason))
            }
            settings.status(reason)
            ShortsQueue(context).use { it.update(source,"HELD",reason) }
            return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.PRECONDITION_GONE,reason,false))
        }
        if(!settings.enabled) return WorkResult(item,WorkStatus.SKIPPED)
        val policy = YouTubePolicyGuard(context).observe(actions)
        if (policy != YouTubePolicyStore.State.OWNER_REVIEWED) {
            val reason = if (policy == YouTubePolicyStore.State.DETECTED) "POLICY_STATE_DETECTED" else "POLICY_STATE_UNKNOWN"
            WorkQueue(context).use { it.parkYouTubePolicy(reason) }
            if (prepareOnly) return held("Review YouTube upload eligibility before checking preparation")
            settings.status("$reason: Owner policy review required; parked jobs will not be retried")
            return WorkResult(item,WorkStatus.ESCALATED,failure=FailureInfo(FailureClass.POLICY_BLOCKED,reason,false))
        }

        val channel=item.payload.optString("youtube_channel")
        val visibility=settings.visibility
        val madeForKids=settings.madeForKids
        if(channel!=settings.channel || !ShortsMediaPolicy.validHandle(channel) || (!prepareOnly && !settings.audioCleared))
            return held("Channel or soundtrack permission is not ready")
        val runtime=AgentRuntime.get(context)
        // Legacy uncertainty and active effects retain the channel hold. A V2
        // finished uncertainty remains protected by exact work/media/content on
        // the coordinator; it cannot be retried under a fresh source key.
        if (!prepareOnly && ShortsManagement.hasBlockingReceipt(context, runtime.memory, channel))
            return held("A previous YouTube upload on this channel is unconfirmed. Review that upload before publishing another; no new upload dispatched")
        val transactions=runtime.memory.allSideEffectTransactions()
        if(!prepareOnly) ShortsMediaPolicy.priorDispatch(source,transactions)?.let { prior ->
            val state=if(prior.state==SideEffectState.VERIFIED) "VERIFIED" else "UNCERTAIN"
            ShortsQueue(context).use { it.update(source,state,"Previous upload retained across restart; no replay") }
            settings.status("Previous upload $state; no new upload dispatched")
            return WorkResult(item,WorkStatus.SKIPPED)
        }
        val boost = item.payload.optString("promote_campaign_id").takeIf(String::isNotBlank)?.let(runtime.promoteCampaigns::campaign)
        val upload = boost?.uploadedOffer
        fun boostReady(): Boolean {
            if (boost == null) return true
            val studio = AdStudioSettings(context).read(boost.shopScope)
            return upload != null && upload.shortDigest.isNotBlank() && studio.getLong("revision")==upload.studioRevision &&
                studio.getJSONObject("channels").getJSONObject("youtube").getBoolean("enabled") &&
                co.sanaa.agent.core.promote.PromoteDispatchPolicy.allows(runtime.promoteCampaigns.campaign(boost.id),item.dedupeKey)
        }
        if (!boostReady()) return held("Boost or Shorts treatment changed")
        if (upload != null && ShortsCadence.nextAt(transactions,channel,settings.intervalMinutes,
                context.getSharedPreferences("youtube_shorts",Context.MODE_PRIVATE).getLong("next_at",0)) > System.currentTimeMillis())
            return held("YouTube posting interval is not due")
        val original = item.payload.optBoolean("catalogue_cycle") &&
            item.dedupeKey.startsWith("youtube-original:")
        if(!original && upload == null && runtime.memory.findSideEffectTransaction(source)?.let { it.capability==CapabilityIds.POST_TIKTOK && it.state==SideEffectState.VERIFIED } != true)
            return held("Source TikTok publication is not verified")
        fun rateCapReached():Boolean {
            val blocked=ShortsCadence.rateCapReached(runtime.memory.allSideEffectTransactions(),channel,
                item.dedupeKey,System.currentTimeMillis(),settings.zone,settings.dailyCap)
            if(blocked) {
                settings.status("RATE_CAP: YouTube daily cap reached; no upload dispatched")
                WorkBlockers(context).flag("youtube-rate-cap", "YouTube daily cap", "RATE_CAP: Local account daily cap reached",
                    action="Wait for the next eligible day. Policy holds and uncertain uploads remain protected.",failureClass="POLICY_BLOCKED")
                runtime.evaluation.record("youtube_blocked",item.dedupeKey,org.json.JSONObject()
                    .put("reason_code","RATE_CAP").put("channel",channel).put("cap",settings.dailyCap)
                    .put("dispatch_started",false).put("scope","local_device_receipts"))
            }
            return blocked
        }
        if(!prepareOnly && rateCapReached()) return held("RATE_CAP: YouTube daily cap reached")
        val artworkRevision = YouTubeLinkPolicy.ARTWORK_REVISION
        if (item.payload.has("bound_media_sha256") && item.payload.optString("youtube_artwork_revision") != artworkRevision)
            return held("The saved Short uses older artwork. Prepare a fresh Short before uploading.")
        val scope=item.payload.optString("shop_scope")
        val shop=ShopSessionRecovery(read={TerminalShopIdentity.readFresh(context)},
            reopen={TerminalSessionScreenRecovery.reopen(context,actions)},
            settle={delay(1000)}).ensure()
        if(scope.isBlank() || scope!=shop.scope) return held("Shorts source belongs to a different Terminal shop")
        var originalListingId=""
        if(!original && upload == null) return held("LINK_BLOCKED: Existing video pixels have no link-free media review; export reuse is unavailable")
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
                            candidate.raw.optString("shop_name"),title,creativeVariant=item.dedupeKey.hashCode())
                        content!=null && actions.catalogueAdPhotosReady(content.imageUrl,content.ad)
                    } catch (_: co.sanaa.agent.modules.AdHeadlineUnavailable) { true }
                },
                mediaRejected={ candidate ->
                    runtime.growthStore.recordMediaRejection(item.dedupeKey, "youtube:$scope", candidate)
                    runtime.evaluation.record("youtube_photo_candidate_rejected",item.dedupeKey,
                    org.json.JSONObject().put("listing_id",candidate.id).put("dispatch_started",false)) })
                ?: return held("No eligible catalogue offering; no upload dispatched")
            originalListingId=prepared.listing.id
            val content=co.sanaa.agent.modules.TikTokProductContent.from(prepared.listing,runtime.config.publicAdWhatsApp,
                prepared.listing.raw.optString("shop_name"),prepared.headline,creativeVariant=item.dedupeKey.hashCode())
                ?: return held("Catalogue creative is incomplete; no upload dispatched")
            val studio=try {co.sanaa.agent.core.AdStudioSettings(context).prepareCurrent(scope,"youtube",item.dedupeKey,prepared.listing,content.ad,content.caption,runtime.soko)}
                catch(e:co.sanaa.agent.core.AdStudioSettings.Paused) {return held(e.message.orEmpty())}
            content.copy(ad=studio.ad,caption=studio.caption)
        } else null
        val youtubeAd=originalContent?.ad?.let(YouTubeLinkPolicy::artwork)
        val mediaBindingKey = "${item.dedupeKey}:$artworkRevision"
        val sourceCaption=upload?.caption ?: originalContent?.caption ?: item.payload.optString("caption")
        val caption=YouTubeLinkPolicy.clean(sourceCaption,
            YouTubeLinkPolicy.Surface.DESCRIPTION, settings.linksEnabled)
        val title=YouTubeLinkPolicy.clean(boost?.primaryTitle ?: originalContent?.ad?.headline ?: item.payload.optJSONObject("ad")?.optString("headline").orEmpty(),
            YouTubeLinkPolicy.Surface.TITLE).take(100)
        if(title.isBlank()) return held("Source ad title is missing")
        if(originalContent!=null) {
            val payload=org.json.JSONObject(item.payload.toString()).put("caption",caption).put("ad",youtubeAd!!.toJson())
                .put("listing_id",originalListingId).put("image_url",originalContent.imageUrl)
                .put("youtube_artwork_revision", artworkRevision)
            if(!runtime.workQueue.bindShortsPayload(item.dedupeKey,payload)) return held("Could not retain original Short before upload")
            if(ShortsQueue(context).use { it.offer(source,payload,"catalogue_variant") } == ShortsQueue.Admission.FULL) return held("Shorts preparation queue is full; no upload dispatched")
        }
        settings.status(when { upload != null -> "Preparing your offer for Shorts"; original -> "Preparing original catalogue video"; else -> "Retrieving verified TikTok video and soundtrack" })
        IncomingReplyCheckpoint.yield(item, runtime.workQueue,
            { runtime.memory.findSideEffectTransaction(it) != null })?.let { yieldedPreparation=true;return it }
        val file=try { if(originalContent!=null) actions.prepareBoundTikTokAd(originalContent.imageUrl,mediaBindingKey,youtubeAd!!,mediaStore="youtube-bound-video",ensureActive=
            IncomingReplyCheckpoint.monitor(item,runtime.workQueue) {runtime.memory.findSideEffectTransaction(it)!=null})
            else if (upload != null) runtime.backend.boundPromoteMedia(scope,upload,"youtube_shorts",mediaBindingKey,"youtube-bound-video")
            else TikTokFinishedExport(context,actions).capture(sourceCaption,source) }
            catch(e: Exception) { if(e is kotlinx.coroutines.CancellationException) throw e;return held(e.message ?: "TikTok export failed") }
        if(original) originalMedia=file
        val normalizationSource=if(original || upload != null) java.io.File(java.io.File(context.cacheDir,"agent-creatives").apply { mkdirs() },"youtube-${BoundTikTokMedia.sha256(item.dedupeKey.toByteArray())}.mp4").also { file.copyTo(it,overwrite=true);temporaryMedia.add(it) } else file
        val normalized=try { ShortsAudioNormalizer.normalize(normalizationSource, allowSilentOriginal=original || upload != null) }
            catch(e: Exception) { if(e is kotlinx.coroutines.CancellationException) throw e;return held(e.message ?: "Audio normalization failed") }
        if(original || upload != null) temporaryMedia.add(normalized)
        IncomingReplyCheckpoint.yield(item, runtime.workQueue,
            { runtime.memory.findSideEffectTransaction(it) != null })?.let { yieldedPreparation=true;return it }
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
            val payload=org.json.JSONObject(item.payload.toString()).put("caption",caption).put("ad",youtubeAd!!.toJson()).put("listing_id",originalListingId).put("image_url",originalContent.imageUrl)
                .put("youtube_artwork_revision", artworkRevision)
            payload.put("bound_media_sha256",BoundTikTokMedia.sha256(file)).put("upload_media_sha256",digest)
            if(!runtime.workQueue.bindShortsPayload(item.dedupeKey,payload)) return held("Could not retain upload media proof")
        }
        if(!prepareOnly) {
            val identity=YouTubeIsolationPolicy.identity(scope,upload?.id ?: if(original)originalListingId else item.payload.optString("listing_id"),title,caption)
            val claim=SharedPublicationClaim(runtime.backend,channel,scope,item.dedupeKey,digest,context,identity)
            sharedClaim=claim
            val acquired=try { claim.acquire() } catch(e:Exception) {
                if(e is kotlinx.coroutines.CancellationException)throw e
                false
            }
            if(!acquired)return held(if(claim.denialReason=="RATE_CAP") "RATE_CAP: shared YouTube destination allowance reached; no upload dispatched"
                else "Shared YouTube destination quota, ownership or uncertainty is unverified; no upload dispatched")
        }
        val publicBefore=if(!prepareOnly && visibility=="Public")try {
            PublicYouTubeReader().inventory(channel)
        } catch(e:Exception) { if(e is kotlinx.coroutines.CancellationException)throw e;null } else null
        sharedClaim?.bindPublicBefore(publicBefore,title,caption)
        suspend fun preparationIdentityReady(): Boolean {
            var remainingSeconds = 0L
            return try {
                YouTubePreparationIdentity.ensure(scope,
                    readScope = { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val fresh = TerminalShopIdentity.readFresh(context,YouTubePreparationIdentity.MINIMUM_REMAINING_SECONDS)
                        remainingSeconds = fresh.expiresAt - System.currentTimeMillis()/1000
                        fresh.scope
                    } },
                    reopen = { TerminalSessionScreenRecovery.reopen(context,actions) },
                    settle = { delay(1000) },
                    permitted = { OwnerPower(context).isOn() && !DeviceActivityMonitor.isUserLikelyActive() &&
                        settings.enabled && settings.channel==channel })
                runtime.evaluation.record("youtube_preparation_shop_proof",item.dedupeKey,org.json.JSONObject()
                    .put("ready",true).put("remaining_seconds",remainingSeconds)
                    .put("minimum_remaining_seconds",YouTubePreparationIdentity.MINIMUM_REMAINING_SECONDS)
                    .put("publication_attempted",false))
                true
            } catch(cancelled:kotlinx.coroutines.CancellationException) { throw cancelled }
            catch(error:Exception) {
                runtime.evaluation.record("youtube_preparation_shop_proof",item.dedupeKey,org.json.JSONObject()
                    .put("ready",false).put("failure_kind",error.javaClass.simpleName)
                    .put("publication_attempted",false))
                false
            }
        }
        // Do this after rendering and public-before reads, not before those delays.
        // The final dispatch still independently requires a fresh signed same-shop proof.
        if(!preparationIdentityReady()) return held("Fresh same-shop preparation proof unavailable; no YouTube import or upload dispatched")
        val surface=ShortsDeviceSurface(context,actions)
        settings.status("Preparing Short for $channel")
        var retriedPreparation=false
        var prepared=surface.prepare(normalized,title,caption,channel,visibility,madeForKids,allowSilentOriginal=original || upload != null)
        if(!prepared) {
            val failedStage=surface.lastStage
            val closed=surface.discardPreparation()
            val appVersion=runCatching { context.packageManager.getPackageInfo("com.google.android.youtube",0).versionName.orEmpty() }.getOrDefault("")
            val recovery=YouTubePreparationRecovery(context,appVersion)
            if(closed && appVersion.isNotBlank() && OwnerPower(context).isOn() &&
                !DeviceActivityMonitor.isUserLikelyActive() && settings.enabled && settings.channel==channel &&
                recovery.reserve(channel,scope,failedStage)) {
                runtime.evaluation.record("youtube_preparation_recovery",item.dedupeKey,org.json.JSONObject()
                    .put("stage",failedStage).put("publication_attempted",false).put("attempt",1))
                // Only our proven pre-dispatch editor was closed. Never enter this
                // path after an upload, uncertainty, unknown editor or owner takeover.
                retriedPreparation=true
                if(!preparationIdentityReady()) return held("Fresh same-shop preparation proof unavailable before the bounded retry; no upload dispatched")
                prepared=surface.prepare(normalized,title,caption,channel,visibility,madeForKids,allowSilentOriginal=original || upload != null)
                recovery.complete(channel,scope,failedStage,prepared)
                runtime.evaluation.record("youtube_preparation_recovery_result",item.dedupeKey,org.json.JSONObject()
                    .put("stage",failedStage).put("prepared",prepared).put("publication_attempted",false))
            }
            if(!prepared) {
                val finalStage=surface.lastStage
                val finalClosed=if(retriedPreparation)surface.discardPreparation() else closed
                return held("YouTube $finalStage could not be verified; no upload dispatched" +
                    if(finalClosed) "; editor closed" else "; editor needs review")
            }
        }
        if (prepareOnly) {
            if(!surface.discardPreparation()) return held("Details verified, but the preparation editor still needs to be closed; no upload dispatched")
            val message = "Preparation passed for $channel. No upload was sent."
            settings.preparationStatus(message)
            return WorkResult(item, WorkStatus.SKIPPED, outcomeFacts = listOf(message))
        }
        if(item.payload.optString("daily_plan").isNotBlank()) {
            val runtime=AgentRuntime.get(context)
            if(scope != item.payload.optString("posting_shop") || channel != item.payload.optString("posting_account")) return held("YouTube account or shop changed from daily plan")
            runtime.dailyPosting.permit(item)?.let { return held(it) }
        }
        fun contentReserved():Boolean {
            val accepted=YouTubeContentHistory(context).reserve(channel,item.dedupeKey,title,caption)
            if(!accepted) {
                settings.status("DUPLICATE_CONTENT: title or description is too similar; no upload dispatched")
                WorkBlockers(context).flag("youtube-duplicate-content","YouTube content uniqueness",
                    "DUPLICATE_CONTENT: Near-duplicate title or description blocked",ownerAction=true,
                    action="Prepare distinct content. Never rewrite or repost removed content.",failureClass="POLICY_BLOCKED")
                runtime.evaluation.record("youtube_blocked",item.dedupeKey,org.json.JSONObject()
                    .put("reason_code","DUPLICATE_CONTENT").put("dispatch_started",false))
            }
            return accepted
        }
        if(!contentReserved()) {
            surface.discardPreparation()
            return held("DUPLICATE_CONTENT: Near-duplicate title or description")
        }
        val outcome=effects.execute(capabilityId=CapabilityIds.POST_YOUTUBE_SHORT,
            inputs=mapOf("shop_scope" to scope,"target" to channel,"message" to "$title\n$caption\n$digest"),
            workKey=item.dedupeKey,idempotencyKey=item.dedupeKey,target=channel,content="$title\n$caption\n$digest",initiator=Initiator.RECURRING_SCHEDULE,
            preflight={ if (!boostReady()) "Boost stopped or changed" else co.sanaa.agent.core.AdStudioSettings(context).publicationReason(runtime.workQueue.boundPayload(item.dedupeKey) ?: item.payload,runtime.soko) ?: if(!contentReserved()) "DUPLICATE_CONTENT" else if(rateCapReached()) "RATE_CAP: YouTube daily cap reached" else if(!settings.enabled || settings.channel!=channel || !settings.audioCleared ||
                settings.visibility!=visibility || settings.madeForKids!=madeForKids) "YouTube settings changed" else null },
            act={
                // The server fences both devices before the single local trigger.
                if(sharedClaim?.arm()!=true) false else actions.transacted {
                    publishScheduledYouTubeShort(channel,title,caption) { boostReady() && !rateCapReached() && AgentRuntime.get(context).dailyPosting.permit(item,dispatch=true)==null }
                }
            },verify={
                val native=surface.verify(title,channel)
                if(!native.verified) runCatching {
                    co.sanaa.agent.core.PublicationReportingControl(context).ifEnabled { YouTubeFailureCapture(context).capture(item.dedupeKey,channel,actions.foregroundRoot()) }
                }.onFailure { runtime.evaluation.record("youtube_failure_capture_unavailable",item.dedupeKey,
                    org.json.JSONObject().put("failure_kind",it.javaClass.simpleName).put("publication_verified",false)) }
                if(native.verified || publicBefore==null)native else {
                    val published=try { PublicYouTubeReader().verify(publicBefore,title,caption) }
                        catch(e:Exception) { if(e is kotlinx.coroutines.CancellationException)throw e;null }
                    if(published==null)native else VerificationEvidence(true,0.99,"com.google.android.youtube",
                        "new_public_video_id:${published.id}:exact_channel_and_complete_description",System.currentTimeMillis())
                }
            })
        val receipt=runtime.memory.findSideEffectTransaction(item.dedupeKey)
        val verifiedShared=outcome is SideEffectOutcome.Verified ||
            outcome is SideEffectOutcome.DuplicateBlocked && outcome.existingState==SideEffectState.VERIFIED
        val noDispatch=outcome is SideEffectOutcome.Failed || outcome is SideEffectOutcome.Rejected ||
            receipt==null || receipt.state in setOf(SideEffectState.PROPOSED,SideEffectState.AWAITING_APPROVAL,
                SideEffectState.APPROVED,SideEffectState.CLAIMED,SideEffectState.CANCELLED,SideEffectState.EXPIRED)
        runCatching { sharedClaim?.finish(verifiedShared,noDispatch,outcome.toString()) }
        if(WorkExecutor.ownerStoppedBeforeDispatch(outcome)) {
            ShortsQueue(context).use { it.update(source,"HELD","Owner paused Amara before upload dispatch") }
            settings.status("Owner paused Amara; no upload dispatched")
            return WorkResult(item,WorkStatus.SKIPPED,
                failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Owner paused Amara before upload dispatch",false))
        }
        val verified=outcome is SideEffectOutcome.Verified ||
            (outcome is SideEffectOutcome.DuplicateBlocked && outcome.existingState == SideEffectState.VERIFIED)
        val possibleDispatch = ShortsCadence.consumes(outcome) && !verified
        val status=if(verified) "VERIFIED" else if(possibleDispatch) "UNCERTAIN" else "HELD"
        if(possibleDispatch)YouTubeProofRecoveryWorker.enqueue(context)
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
            .putLong("next_at",System.currentTimeMillis()+settings.intervalMinutes*60_000L).commit()
        return WorkResult(item,if(verified) WorkStatus.DONE else WorkStatus.ESCALATED,
            outcomeFacts=if(verified) listOf("Verified Short: $title on $channel") else emptyList(),
            failure=if(verified) null else FailureInfo(FailureClass.UNKNOWN,"Shorts outcome: $outcome",false))
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { sharedClaim?.abandonPreparation() } }
            }
            originalMedia?.takeUnless { yieldedPreparation }?.let { file ->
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
