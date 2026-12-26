package co.sanaa.agent.core.work

import co.sanaa.agent.actions.*
import co.sanaa.agent.core.*
import org.json.JSONObject
import java.io.File

/** A separate slot per permitted group. Never route a group Status to a chat or My Status. */
internal class GroupStatusDistribution(private val runtime:AgentRuntime):WorkSource {
    override val domain=Domain.WHATSAPP
    private val context get()=runtime.applicationContext
    private val publicationHolds = PublicationHoldJournal { key, fields ->
        runtime.evaluation.record("publication_held_before_queue",key,fields)
    }
    companion object {
        const val DAY=86_400_000L
        fun identity(scope:String,groupId:String)=ContentHashing.hash("$scope:$groupId")
        fun key(scope:String,groupId:String,now:Long,minutes:Int=180):String {
            require(minutes in co.sanaa.agent.modules.WhatsAppGroupSettings.STATUS_MINUTES && minutes>0)
            return "wa-group-status:v3:$minutes:${now/(minutes*60000L)}:"+identity(scope,groupId)
        }
        fun preparationKey(base:String,round:Int):String {
            require(round in 0..3)
            return if(round==0)base else "$base:gallery:$round"
        }
        /** A missing receipt inside an existing chain is not proof that the next
         * preparation is free. Check all four keys, including past a gap. */
        fun nextPreparation(base:String,destination:String,contentHash:String,
                            find:(String)->SideEffectTransaction?):String? {
            var next:String?=null
            for(round in 0..3) {
                val key=if(round==0)base else "$base:preparation:$round"
                val previous=find(key)
                if(previous==null) {
                    if(next==null)next=key
                } else if(next!=null || previous.idempotencyKey!=key ||
                    previous.state!=SideEffectState.FAILED || previous.evidence!=EXTERNAL_TRIGGER_NEVER_DISPATCHED ||
                    previous.capability!=CapabilityIds.POST_WHATSAPP_GROUP_STATUS || previous.target!=destination ||
                    previous.contentHash!=contentHash) return null
            }
            return next
        }

        fun canReplaceCollision(prior:JSONObject,scope:String,id:String,target:String,minutes:Int,
            collisions:Set<String>,completed:Boolean,claimed:Boolean):Boolean =
            completed && !claimed && prior.optBoolean("group_status_video") &&
                prior.optString("shop_scope")==scope && prior.optString("group_id")==id &&
                prior.optString("group_target")==target && prior.optInt("status_minutes")==minutes &&
                prior.optString("video_digest") in collisions

        // Preserve the actual reviewed ad, including promotion and studio revision.
        // A source key by itself looks like legacy media to the executor.
        fun payload(scope:String,id:String,target:String,video:GroupStatusVideo,alwaysOn:Boolean):JSONObject =
            JSONObject().put("group_status_video",true).put("group_id",id)
                .put("group_target",target).put("shop_scope",scope)
                .put("studio_source",video.source).put("video_digest",video.digest)
                .put("listing_id",video.payload.getString("listing_id"))
                .put("ad",JSONObject(video.payload.getJSONObject("ad").toString()))
                .put("owner_always_on",alwaysOn)

        fun due(now:Long,last:Long,intervalMinutes:Int):Boolean {
            if(intervalMinutes==0)return false
            val minutes=if(intervalMinutes in co.sanaa.agent.modules.WhatsAppGroupSettings.STATUS_MINUTES)
                intervalMinutes else maxOf(1440,intervalMinutes)
            return last==0L || now-last>=minutes*60000L
        }
    }

    fun receiptRows():(DirectoryEntry)->Map<String,Any> {
        val scope=TerminalShopIdentity.observedScopeHint(context).orEmpty()
        val enrolled=GroupStatusEnrollment.enabled(context,scope)
        val exclusions=File(context.noBackupFilesDir,"group-status-exclusions")
        val excluded=runCatching { exclusions.readLines().toSet() }.getOrNull()
        val folder=SokoSharedFolder(context).hasSokoTree()
        val now=System.currentTimeMillis()
        return { entry ->
            val assigned=enrolled && excluded!=null && ContentHashing.hash(entry.displayName) !in excluded
            val details=if(enrolled && entry.canSend) {
                val ledger=GroupStatusSchedule.read(runtime.memory,identity(scope,entry.id))
                val ref=ledger.latest?.let { runtime.backend.eventOutbox.groupStatusReference(scope,it.key) }.orEmpty()
                ledger.display(runtime.groupSettings.statusInterval(entry),now)+mapOf("statusReference" to ref)
            } else emptyMap()
            details+mapOf("statusAssigned" to assigned,"statusFolderReady" to folder,
                "statusEnabled" to (runtime.config.whatsAppGroupsEnabled && runtime.config.whatsAppStatusEnabled))
        }
    }

    private fun permitted(scope:String,entry:DirectoryEntry):Boolean =
        runtime.config.ownerAllowsWork() && runtime.config.whatsAppGroupsEnabled && runtime.config.whatsAppStatusEnabled &&
            GroupStatusEnrollment.enabled(context,scope) && !CreativeQualityHold(context).active &&
            // eligible resolves the full current directory, including aliases, and requires this exact id.
            runtime.groupSettings.statusInterval(entry)>0 && entry.canMonitor && OwnerGroupPromotions.eligible(entry,runtime.contacts) &&
            runtime.groupSettings.allows(entry,"promote") && runtime.groupSettings.row(entry)["paused"]==false &&
            File(context.noBackupFilesDir,"group-status-exclusions").let { exclusions ->
                exclusions.isFile && ContentHashing.hash(entry.displayName) !in exclusions.readLines()
            }

    private fun sources(scope:String,now:Long) = AdStudioLibrary(context).originals(scope,now-DAY)
        .filter { it.optLong("at")<=now }.mapNotNull { row ->
            runCatching { GroupStatusVideo.original(runtime,row,scope) }.getOrNull()
        }.distinctBy { it.digest }

    /** An interval can span two wall-clock buckets. Do not start a parallel
     * retry chain for a second creative while the earlier job is still valid. */
    private fun previousActive(scope:String,id:String,minutes:Int,now:Long):Boolean {
        val interval=minutes*60_000L
        val base=key(scope,id,now-interval,minutes)
        val keys=(0..3).map { preparationKey(base,it) }
        return runtime.workQueue.readableDatabase.rawQuery(
            "SELECT 1 FROM work_items WHERE dedupe_key IN (?,?,?,?) AND kind='WA_BROADCAST' "+
                "AND domain='WHATSAPP' AND status IN ('PENDING','IN_FLIGHT') AND created_at>? LIMIT 1",
            (keys+(now-interval).toString()).toTypedArray()).use { it.moveToFirst() }
    }

    /** Keep every original queue record. Only move to another creative after
     * a completed preparation with a proven gallery collision and no claim. */
    private fun slot(scope:String,entry:DirectoryEntry,minutes:Int,now:Long,collisions:Set<String>):Int? {
        if(previousActive(scope,entry.id,minutes,now))return null
        val base=key(scope,entry.id,now,minutes)
        for(round in 0..3) {
            val k=preparationKey(base,round)
            val prior=runtime.workQueue.boundPayload(k) ?: return round
            if(prior.optString("video_digest") !in collisions)return null
            val completed=runtime.workQueue.readableDatabase.rawQuery(
                "SELECT 1 FROM work_items WHERE dedupe_key=? AND domain='WHATSAPP' AND kind='WA_BROADCAST' AND status='COMPLETED'",
                arrayOf(k)).use { it.moveToFirst() }
            if(!canReplaceCollision(prior,scope,entry.id,entry.displayName,minutes,collisions,completed,
                    runtime.memory.findSideEffectTransaction(k)!=null))return null
        }
        return null
    }

    override suspend fun propose(snapshot:WorldSnapshot):List<WorkItem> {
        if(!snapshot.networkAvailable || snapshot.ownerActive || snapshot.quietHours && !runtime.config.whatsAppAlwaysOn ||
            !runtime.config.whatsAppGroupsEnabled || !runtime.config.whatsAppStatusEnabled)return emptyList()
        if(!runtime.config.ownerAllowsWork() || CreativeQualityHold(context).active ||
            !SokoSharedFolder(context).hasSokoTree())return emptyList()
        val scope=GroupStatusEnrollment.resolve(context, runtime::currentShopScope) ?: return emptyList()
        val now=System.currentTimeMillis()
        val groups=runtime.contacts.listAll().filter { it.isGroup && it.canSend && it.canMonitor }.mapNotNull { entry ->
            val minutes=runtime.groupSettings.statusInterval(entry)
            if(minutes==0)return@mapNotNull null
            val history=GroupStatusSchedule.read(runtime.memory,identity(scope,entry.id))
            if(now<history.next(minutes) || !permitted(scope,entry))return@mapNotNull null
            Triple(entry,minutes,history)
        }
        if(groups.isEmpty())return emptyList()
        val gallery=GroupStatusGallery(context)
        gallery.accessBlocker()?.let { reason ->
            // No gallery-wide uniqueness check is possible. Record only a due,
            // unoccupied slot, leaving it available if the owner restores access.
            for((entry,minutes,_) in groups) {
                val round=slot(scope,entry,minutes,now,emptySet()) ?: continue
                val base=key(scope,entry.id,now,minutes)
                runCatching { publicationHolds.record(preparationKey(base,round),
                    PublicationObservation.missingOriginal(scope,entry.id,base).put("reason",reason),now) }
            }
            return emptyList()
        }
        val collisions=gallery.collisions()
        val available=groups.mapNotNull { group ->
            slot(scope,group.first,group.second,now,collisions)?.let { round -> group to round }
        }
        if(available.isEmpty())return emptyList()
        val sources=sources(scope,now).filterNot { it.digest in collisions }
        runtime.evaluation.record("whatsapp_group_status_sources",fields=JSONObject()
            .put("eligible_groups",available.size).put("collisions",collisions.size).put("studio_originals",sources.size).put("send_attempted",false))
        return available.mapNotNull { (group,round) ->
            val (entry,minutes,history)=group
            val used=history.attempts.map { it.hash }.toSet()
            val video=sources.firstOrNull { ContentHashing.hash("video-sha256:"+it.digest) !in used &&
                runtime.groupSettings.acceptsUploadedOffer(entry,it.payload.optString("caption")) }
            val base=key(scope,entry.id,now,minutes)
            if(video==null) {
                runCatching { publicationHolds.record(preparationKey(base,round),
                    PublicationObservation.missingOriginal(scope,entry.id,base),now) }
                return@mapNotNull null
            }
            WorkItem(preparationKey(base,round),domain,WorkKind.WA_BROADCAST,
                payload(scope,entry.id,entry.displayName,video,runtime.config.whatsAppAlwaysOn).put("status_minutes",minutes).put("gallery_round",round),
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
        val source=p.optString("studio_source")
        val destination=identity(scope,id)
        fun held(reason:String,retry:Boolean=false)=WorkResult(item,if(retry) WorkStatus.FAILED else WorkStatus.SKIPPED,
            noExternalAction=true,failure=FailureInfo(if(retry)FailureClass.APP_STATE else FailureClass.POLICY_BLOCKED,
                reason,retry,if(retry)120000L else null))
        val now=System.currentTimeMillis()
        val entry=runtime.contacts.byId(id) ?: return held("Group Status destination unavailable")
        val minutes=runtime.groupSettings.statusInterval(entry)
        val round=p.optInt("gallery_round",0)
        if(round !in 0..3 || id.isBlank() || entry.displayName!=target || minutes<=0 || p.optInt("status_minutes")!=minutes ||
            preparationKey(key(scope,id,item.createdAt,minutes),round)!=item.dedupeKey || now-item.createdAt !in 0L until minutes*60000L ||
            !permitted(scope,entry) || now<GroupStatusSchedule.read(runtime.memory,destination).next(minutes))
            return held("Group Status permission or cadence changed")
        if(previousActive(scope,id,minutes,item.createdAt))
            return held("An earlier Group Status is already queued for this group")
        if(runtime.currentShopScope()!=scope || !SokoSharedFolder(context).hasSokoTree())
            return held("Group Status shop or Soko folder changed")
        val gallery=GroupStatusGallery(context)
        fun galleryHold(code:String)=held(when(code) {
            "GALLERY_API_UNSUPPORTED" -> "Group Status requires an Android gallery with full video indexing."
            else -> "Group Status cannot check video uniqueness. Review video access in Android settings."
        })
        gallery.accessBlocker()?.let { return galleryHold(it) }
        val expectedDigest=p.optString("video_digest")
        val content="video-sha256:$expectedDigest"
        fun availableKey()=nextPreparation(item.dedupeKey,destination,ContentHashing.hash(content),
            runtime.memory::findSideEffectTransaction)
        val effectKey=availableKey() ?: return held("Prior Group Status attempt retained without replay")
        val video=sources(scope,now).singleOrNull { it.source==source && it.digest==expectedDigest }
            ?: return held("Original Soko video is unavailable or has changed")
        if (p.optString("listing_id")!=video.payload.optString("listing_id") ||
            p.optJSONObject("ad")?.toString()!=video.payload.getJSONObject("ad").toString())
            return held("Source creative changed after scheduling")
        val caption=video.payload.getString("caption")
        val ad=co.sanaa.agent.modules.AmaraAdSpec.fromJson(video.payload.getJSONObject("ad"))
        val listing=runtime.soko.promotableOfferings().singleOrNull {
            it.id==video.payload.optString("listing_id") && it.raw.optString("shop_scope")==scope }
            ?: return held("Group Status listing no longer available")
        if(!runtime.groupSettings.acceptsOffer(entry,listing) || !runtime.groupSettings.acceptsUploadedOffer(entry,caption))
            return held("Group topics changed")
        val duplicate=runtime.memory.readableDatabase.rawQuery(
            "SELECT 1 FROM side_effect_transactions WHERE capability=? AND target=? AND content_hash=? AND state NOT IN ('FAILED','CANCELLED','EXPIRED') LIMIT 1",
            arrayOf(CapabilityIds.POST_WHATSAPP_GROUP_STATUS,destination,ContentHashing.hash(content))).use { it.moveToFirst() }
        if(duplicate)return held("Group Status already attempted for this video")
        fun allowed()=runtime.contacts.byId(id)?.let { live ->
            WhatsAppSessionGuard.workBlocker(context,item.createdAt)==null &&
                live.displayName==target && permitted(scope,live) && runtime.groupSettings.acceptsOffer(live,listing) &&
                runtime.groupSettings.acceptsUploadedOffer(live,caption) && runtime.groupSettings.statusInterval(live)==minutes &&
                SokoSharedFolder(context).hasSokoTree() &&
                runtime.config.remoteWorkPaused==false && !runtime.config.systemLockout &&
                !DeviceActivityMonitor.isUserLikelyActive() && !runtime.workLoop.inspectionPauseActive() &&
                runCatching { runtime.currentShopScope()==scope }.getOrDefault(false) &&
                AdStudioSettings(context).staleReason(video.payload)==null
        }==true
        if(!allowed())return held("Group Status permissions or destination changed before gallery preparation")
        val clip=gallery.stage(video) ?: run {
            gallery.accessBlocker()?.let { return galleryHold(it) }
            if(video.digest in gallery.collisions() && runtime.memory.findSideEffectTransaction(item.dedupeKey)==null) {
                runtime.evaluation.record("whatsapp_group_status_collision",fields=JSONObject()
                    .put("gallery_round",round).put("send_attempted",false))
                return held("Soko original shares a gallery label. Select another eligible ad before Send.")
            }
            return held("Gallery cannot uniquely identify the original Soko ad",true)
        }
        // A media scan may settle after another worker has acquired the claim.
        if(availableKey()!=effectKey)return held("Prior Group Status attempt retained without replay")
        var statusUnavailable=false
        val outcome=runner.execute(capabilityId=CapabilityIds.POST_WHATSAPP_GROUP_STATUS,
            workKey=item.dedupeKey,idempotencyKey=effectKey,target=destination,content=content,
            inputs=mapOf("shop_scope" to scope,"mediaUri" to clip.uri.toString(),"mimeType" to "video/mp4","caption" to caption),
            initiator=Initiator.RECURRING_SCHEDULE,
            preflight={ AdStudioSettings(context).publicationReason(video.payload,runtime.soko) ?:
                if(allowed())null else "Group Status destination or shop changed" },
            act={ actions.transacted {
                publishGroupVideo(id,target,clip.uri,clip.digest,clip.duration,clip.description,caption,::allowed) { statusUnavailable=true }
            } },
            verify={ actions.verifyGroupVideo(target,caption,ad) })
        return when(WorkExecutor.publicationStatus(outcome)) {
            WorkStatus.DONE -> WorkResult(item,WorkStatus.DONE,outcomeFacts=listOf("Group Status publication verified"))
            WorkStatus.ESCALATED -> {
                val missing = (outcome as? SideEffectOutcome.Uncertain)?.let {
                    GroupStatusSchedule.reason("UNCERTAIN",it.reason).takeIf(String::isNotBlank)
                }
                WorkResult(item,WorkStatus.ESCALATED,outcomeFacts=listOfNotNull(missing?.let { "group_status_missing_$it" }),
                    failure=FailureInfo(FailureClass.POLICY_BLOCKED,
                        "Group Status delivery unknown. The same video cannot replay.",false))
            }
            else -> {
                runtime.evaluation.record("whatsapp_group_status_preparation",fields=JSONObject()
                    .put("stage",outcome.javaClass.simpleName).put("send_attempted",false))
                if(statusUnavailable && outcome is SideEffectOutcome.Failed)
                    return held("WhatsApp showed no Add group status control for this subgroup. No send attempted. Check again next scheduled slot.")
                if(outcome is SideEffectOutcome.Failed && GroupStatusSchedule.read(runtime.memory,destination)
                        .retryAfter(minutes)>System.currentTimeMillis())
                    WorkResult(item,WorkStatus.ESCALATED,noExternalAction=true,
                        failure=FailureInfo(FailureClass.APP_STATE,
                            "Four Group Status preparations failed before Send. Next check after the group interval.",false))
                else held("Group Status preparation stopped before Send",outcome is SideEffectOutcome.Failed)
            }
        }
    }
}
