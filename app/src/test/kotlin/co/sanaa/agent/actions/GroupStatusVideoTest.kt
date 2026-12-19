package co.sanaa.agent.actions

import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.*
import co.sanaa.agent.modules.TikTokCommunityBudget
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GroupStatusVideoTest {
    @Test fun galleryAccessIsDistinctFromMissingOrCollidingMedia() {
        assertEquals("GALLERY_API_UNSUPPORTED",GroupStatusGallery.accessBlocker(28,true))
        for(sdk in listOf(29,32,33,35)) {
            assertEquals("GALLERY_VIDEO_PERMISSION_MISSING",GroupStatusGallery.accessBlocker(sdk,false))
            assertNull(GroupStatusGallery.accessBlocker(sdk,true))
        }
    }

    @Test fun preparationRequiresContiguousExactNonDispatchProofBeforeGalleryExport() {
        val keys=listOf("base","base:preparation:1","base:preparation:2","base:preparation:3")
        val failed=SideEffectTransaction("base",CapabilityIds.POST_WHATSAPP_GROUP_STATUS,"group",
            "digest",null,SideEffectState.FAILED,1,2,EXTERNAL_TRIGGER_NEVER_DISPATCHED)
        fun next(vararg rows:SideEffectTransaction)=GroupStatusDistribution.nextPreparation("base","group","digest") { key ->
            rows.singleOrNull { it.idempotencyKey==key }
        }
        for(n in 0..4) {
            val rows=keys.take(n).map { failed.copy(idempotencyKey=it) }
            assertEquals(keys.getOrNull(n),next(*rows.toTypedArray()))
        }
        for(state in SideEffectState.entries.filterNot { it==SideEffectState.FAILED })
            assertNull(next(failed.copy(state=state)))
        assertNull(next(failed.copy(evidence="")))
        assertNull(next(failed.copy(capability=CapabilityIds.POST_TIKTOK)))
        assertNull(next(failed.copy(target="other")))
        assertNull(next(failed.copy(contentHash="other")))
        assertNull(next(failed.copy(idempotencyKey=keys[1])))
        assertNull(next(failed,failed.copy(idempotencyKey=keys[3],state=SideEffectState.UNCERTAIN)))
    }

    @Test fun receiptObservationUsesOnlyRecognizedCodes() {
        val missing=GroupStatusSchedule.reason("UNCERTAIN","Group Status receipt missing (wrong_time). Do not replay.")
        assertEquals("group_status_missing_time",GroupStatusSchedule.reportCode("group_status_missing_$missing"))
        assertNull(GroupStatusSchedule.reportCode("group_status_missing_time extra"))
        assertNull(GroupStatusSchedule.reportCode("group_status_missing_private"))
        assertNull(GroupStatusSchedule.reportCode(null))
    }
    @Test fun cameraAndOriginalInSameMinuteAreSkippedWithoutGuessing() {
        val master=GroupStatusGallery.Companion.GalleryRow("a",15,1797113468000L/60000)
        val camera=master.copy(sokoDigest=null,minute=1797113519000L/60000)
        val next=master.copy(sokoDigest="b",minute=master.minute+1)
        assertEquals(setOf("a"),GroupStatusGallery.collisions(listOf(master,camera,next)))
        assertTrue(GroupStatusGallery.collisions(listOf(master,camera.copy(seconds=16),next)).isEmpty())
        assertEquals(setOf("a","b"),GroupStatusGallery.collisions(listOf(master,next.copy(minute=master.minute))))
    }
    @Test fun alternateOnlyForCompletedUnclaimedCollisionInSameSlotAndScope() {
        val p=JSONObject().put("group_status_video",true).put("shop_scope","1:2").put("group_id","one")
            .put("group_target","Example").put("status_minutes",180).put("video_digest","a")
        fun allowed(done:Boolean=true,claimed:Boolean=false,scope:String="1:2",id:String="one",
            target:String="Example",interval:Int=180,collisions:Set<String> = setOf("a")) =
            GroupStatusDistribution.canReplaceCollision(p,scope,id,target,interval,collisions,done,claimed)
        assertTrue(allowed())
        assertFalse(allowed(done=false))
        assertFalse(allowed(claimed=true))
        assertFalse(allowed(scope="1:3"))
        assertFalse(allowed(id="two"))
        assertFalse(allowed(target="Other"))
        assertFalse(allowed(interval=120))
        assertFalse(allowed(collisions=emptySet()))
        assertEquals("base",GroupStatusDistribution.preparationKey("base",0))
        assertEquals(4,(0..3).map { GroupStatusDistribution.preparationKey("base",it) }.distinct().size)
        assertTrue(runCatching { GroupStatusDistribution.preparationKey("base",4) }.isFailure)
    }

    @Test fun missingReceiptReasonNeverLeaksContentOrChangesOutcome() {
        val raw="blocker=Group Status receipt missing (no_viewer). Do not replay. private"
        assertEquals("viewer",GroupStatusSchedule.reason("UNCERTAIN",raw))
        assertEquals("viewer",GroupStatusSchedule.reason("UNCERTAIN",raw.replace("no_viewer","editor")))
        assertEquals("artwork",GroupStatusSchedule.reason("UNCERTAIN",raw.replace("no_viewer","artwork_unconfirmed")))
        assertEquals("draft",GroupStatusSchedule.reason("UNCERTAIN",raw.replace("no_viewer","draft_not_excluded")))
        assertEquals("",GroupStatusSchedule.reason("VERIFIED",raw))
        assertEquals("",GroupStatusSchedule.reason("UNCERTAIN",raw.replace("no_viewer","private")))
        val entry=GroupStatusSchedule.Entry(100L,"UNCERTAIN","digest","private","viewer")
        val ui=GroupStatusSchedule.Window(listOf(entry),entry).display(180,120L)
        assertFalse(ui.toString().contains("private"))
        assertEquals("viewer",ui["statusMissing"])
        assertEquals(0,ui["statusConfirmed"])
        assertEquals(1,ui["statusUnknown"])
    }

    @Test fun exactVerifiedVideoOnly() {
        val digest="2".repeat(64)
        val row=SideEffectTransaction("key",CapabilityIds.POST_TIKTOK,"@store",
            ContentHashing.hash("Offer\nmedia-sha256:$digest"),null,SideEffectState.VERIFIED,100,200,"")
        val p=JSONObject().put("caption","Offer").put("listing_id","product").put("shop_scope","1:2")
            .put("posting_account","@store").put("ad",JSONObject().put("format","video"))
        assertFalse(GroupStatusVideo.matches(row,p,"1:2","@store",digest))
        p.getJSONObject("ad").put("version",co.sanaa.agent.modules.AmaraAdSpec.VERSION)
        assertTrue(GroupStatusVideo.matches(row,p,"1:2","@store",digest))
        assertFalse(GroupStatusVideo.matches(row,p,"1:3","@store",digest))
        assertFalse(GroupStatusVideo.matches(row,p,"1:2","@other",digest))
        assertFalse(GroupStatusVideo.matches(row,p,"1:2","@store","3".repeat(64)))
        assertFalse(GroupStatusVideo.matches(row.copy(state=SideEffectState.UNCERTAIN),p,"1:2","@store",digest))
        assertFalse(GroupStatusVideo.matches(row.copy(capability=CapabilityIds.POST_TIKTOK_STORY),p,"1:2","@store",digest))
    }

    @Test fun queuedSourceCarriesExactCreativeThroughExecutorGuard() {
        val ad=JSONObject().put("format","video").put("version",co.sanaa.agent.modules.AmaraAdSpec.VERSION)
            .put("studio",JSONObject().put("revision",7))
        val video=GroupStatusVideo("verified",JSONObject().put("ad",ad).put("listing_id","product"),
            java.io.File("unused.mp4"),"2".repeat(64))
        val p=GroupStatusDistribution.payload("1:2","group","Market",video,true)
        val job=WorkItem(GroupStatusDistribution.key("1:2","group",123),Domain.WHATSAPP,WorkKind.WA_BROADCAST,
            JSONObject(p.toString()),baseValueKes=180.0,urgencyHalfLifeHours=8.0,estimatedScreenSeconds=80)
        assertNull(co.sanaa.agent.modules.CreativeRevision.blocker(job))
        assertEquals(ad.toString(),job.payload.getJSONObject("ad").toString())
        assertEquals("product",job.payload.getString("listing_id"))
        val chat=job.copy(payload=JSONObject(p.toString()).put("group_status_video",false))
        assertNotEquals(WorkBlockers.scope(chat),WorkBlockers.scope(job))
        ad.put("version","retired")
        assertNull(co.sanaa.agent.modules.CreativeRevision.blocker(job))
        job.payload.put("ad",ad)
        assertNotNull(co.sanaa.agent.modules.CreativeRevision.blocker(job))
        job.payload.remove("ad")
        assertNotNull(co.sanaa.agent.modules.CreativeRevision.blocker(job))
    }

    @Test fun pickerRejectsDuplicateMinuteAndDuration() {
        val label=GroupStatusGallery.description(15000,1797087509000)
        assertTrue(label.startsWith("Video, 0:15, date "))
        assertTrue(GroupStatusGallery.onlyMatch(listOf(label,"another"),label))
        assertFalse(GroupStatusGallery.onlyMatch(listOf(label,label),label))
        assertFalse(GroupStatusGallery.onlyMatch(emptyList(),label))
    }

    @Test fun audienceMustRemainSingularAndVideoAndCaptionMustMatch() {
        val bounds=TikTokSoundSelection.Bounds(0,0,720,1544)
        fun node(id:String,path:String,text:String="")=TikTokSoundSelection.Node(path,null,"com.whatsapp",1,
            "com.whatsapp:id/$id","android.widget.TextView",text,"",bounds)
        val title=node("recipients_title","0/1/1","Group status (Market )")
        val nodes=listOf(node("media_composer_layout","0"),node("media_recipients","0/1"),title,
            node("duration","0/2","0:15"),node("timeline_view","0/3"),node("video_player","0/4"),
            node("caption","0/5","Ad").copy(editable=true),
            node("send","0/6").copy(className="android.widget.ImageButton",clickable=true,description="Send"))
        val f=TikTokSoundSelection.Frame("com.whatsapp",1,bounds,nodes)
        assertNotNull(GroupStatusComposer.send(f,"Market","0:15","Ad"))
        assertNull(GroupStatusComposer.send(f,"Other","0:15","Ad"))
        assertNull(GroupStatusComposer.send(f,"Market","0:15","Edited"))
        assertNull(GroupStatusComposer.send(f,"Market","0:10","Ad"))
        assertNull(GroupStatusComposer.send(f.copy(nodes=nodes+title),"Market","0:15","Ad"))
        assertNull(GroupStatusComposer.send(f.copy(nodes=nodes+node("other","0/7","My status")),"Market","0:15","Ad"))
    }

    @Test fun groupSlotsAreSeparateAndRespectLongerCadence() {
        assertNotEquals(GroupStatusDistribution.key("1:2","a",10),GroupStatusDistribution.key("1:2","b",10))
        assertFalse(GroupStatusDistribution.due(86000000,1,10))
        assertTrue(GroupStatusDistribution.due(86400001,1,10))
        assertFalse(GroupStatusDistribution.due(86400001,1,2880))
        assertTrue(CapabilityIds.POST_WHATSAPP_GROUP_STATUS in PublicationDeviceGate.publications)
    }

    @Test fun differentCreativesShareFourPreparationAttemptsAcrossClockSlots() {
        val m=60000L
        val now=36*60*m+18*m
        val failures=listOf(0,2,6,9).mapIndexed { i,age ->
            GroupStatusSchedule.Entry(now-age*m,"FAILED","video"+(i%2),"slot"+(i%2))
        }
        val previous=GroupStatusSchedule.Entry(now-200*m,"UNCERTAIN","earlier")
        val firstSlot=GroupStatusSchedule.window(failures)
        assertEquals(now+180*m,firstSlot.next(180))
        assertEquals(0,firstSlot.display(180,now)["statusUnknown"])
        assertEquals(0L,GroupStatusSchedule.window(failures.take(3)).next(180))
        val held=GroupStatusSchedule.window(failures+previous)
        assertEquals(now+180*m,held.next(180))
        assertEquals(listOf(previous),held.attempts)
        assertEquals(1,held.display(180,now)["statusUnknown"])
        assertEquals(0,held.display(180,now)["statusConfirmed"])
        assertEquals(now-20*m,GroupStatusSchedule.window(failures.drop(1)+previous).next(180))
        assertEquals(0L,GroupStatusSchedule.window(failures.take(3)+failures.last().copy(at=now-180*m)).retryAfter(180))
        assertEquals(0L,GroupStatusSchedule.window(listOf(previous.copy(at=now))+failures).retryAfter(180))
        assertEquals(0L,GroupStatusSchedule.window(failures.drop(1)+previous.copy(state="CANCELLED")).retryAfter(180))
    }

    @Test fun groupStatusCapIsRollingAndUnknownAttemptsCount() {
        val h=3600000L
        val now=48*h
        val rows=(0..9).map { GroupStatusSchedule.Entry(now-it*2*h, if(it%2==0)"UNCERTAIN" else "VERIFIED","$it") }
        val schedule=GroupStatusSchedule.Window(rows,rows.first())
        assertEquals(now+6*h,schedule.next(120))
        assertEquals(Long.MAX_VALUE,schedule.next(0))
        assertEquals(Long.MAX_VALUE,schedule.next(61))
        val ui=schedule.display(120,now)
        assertEquals(5,ui["statusConfirmed"])
        assertEquals(5,ui["statusUnknown"])
        assertEquals("UNCERTAIN",ui["statusReceipt"])
        val single=GroupStatusSchedule.Window(rows.take(1),rows.first())
        for (interval in listOf(120,180,300)) {
            assertEquals(now+interval*60000L,single.next(interval))
            assertNotEquals(GroupStatusDistribution.key("1:2","g",now,interval),
                GroupStatusDistribution.key("1:2","g",now+interval*60000L,interval))
        }
    }

    @Test fun slowSearchKeepsDecisionAndDispatchReserveAndStopsRepeatedStalls() {
        val budget=TikTokCommunityBudget(1000)
        assertEquals(80000L,budget.discoveryAllowance(1000,true))
        assertEquals(20000L,budget.discoveryAllowance(91000,true))
        assertEquals(0L,budget.discoveryAllowance(111000,true))
        var item=TikTokCommunityWork.from("post")!!
        repeat(3) { item=TikTokCommunityWork.next(item,"DISCOVERY_STALLED")!! }
        assertNull(TikTokCommunityWork.next(item,"MODEL_DEFERRED"))
        val fresh=TikTokCommunityWork.next(item,"VERIFIED")!!
        assertNotNull(TikTokCommunityWork.next(fresh,"DISCOVERY_STALLED"))
    }
}
