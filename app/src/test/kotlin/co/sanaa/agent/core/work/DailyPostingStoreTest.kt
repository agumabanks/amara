package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class DailyPostingStoreTest {
    @Test fun legacyEightMinutePlanKeepsTimesButCannotDispatchBeforeTenMinutes() {
        val q=queue();var prior=emptyList<Long>()
        val s=DailyPostingStore(context,q,midnight,legacyDispatchTimes={ _, _ -> prior })
        s.setMode("tiktok","daily");s.save(account,DailyPostingConfig(minGapMinutes=8))
        val plan=s.ensurePlan(account,midnight);val original=slots(q,plan);val at=original.first()
        val current=item(s.claim(account,at)!!)
        prior=listOf(at-9*60_000L)
        assertEquals("Minimum account post gap not reached",s.permit(current,true,at))
        assertNull(s.permit(current,true,at+60_000L))
        assertEquals(original,slots(q,plan));assertEquals(8,s.config(account).minGapMinutes)
        q.close()
    }
    @Test fun shortsAdmissionUsesExactSelectedChannelAndDoesNotMutateItsTimetable() {
        val q=queue();val s=DailyPostingStore(context,q,midnight)
        val yt=PostingAccount("youtube","@soko24-co","319:37")
        val settings=co.sanaa.agent.core.shorts.ShortsSettings(context)
        settings.set("youtubeChannel",yt.handle);s.setMode("youtube","daily")
        s.save(yt,DailyPostingConfig.defaults("youtube"));val plan=s.ensurePlan(yt,midnight)
        val original=slots(q,plan);val now=original.first()-120000L
        assertTrue(s.postImminent(yt,now))
        settings.set("youtubeChannel","@another-shop")
        assertFalse(s.postImminent(yt,now))
        assertEquals(original,slots(q,plan));assertEquals(original.size,remaining(q,plan))
        q.close()
    }
    @Test fun communityAdmissionYieldsBeforeAnOriginalSlotWithoutChangingThePlan() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        s.save(account,DailyPostingConfig.defaults("tiktok"));val plan=s.ensurePlan(account,midnight)
        val original=slots(q,plan);val first=original.first()
        assertTrue(s.postImminent(account,first-120_000L))
        assertFalse(s.postImminent(account,first-240_000L))
        assertFalse(s.postImminent(account.copy(shop="708:128"),first-120_000L))
        assertEquals(original,slots(q,plan));assertEquals(original.size,remaining(q,plan))
        q.close()
    }
    @Test fun pausedFixedOrStartupMissedPlansCannotReserveTimeThroughTheHint() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        s.save(account,DailyPostingConfig.defaults("tiktok"));val plan=s.ensurePlan(account,midnight)
        val first=slots(q,plan).first()
        val restarted=DailyPostingStore(context,q,first+1)
        assertFalse(restarted.postImminent(account,first+2,0))
        q.writableDatabase.execSQL("UPDATE posting_plans SET paused=1 WHERE plan_key=?",arrayOf(plan))
        assertFalse(s.postImminent(account,first-120_000L))
        q.writableDatabase.execSQL("UPDATE posting_plans SET paused=0 WHERE plan_key=?",arrayOf(plan))
        s.setMode("tiktok","fixed");assertFalse(s.postImminent(account,first-120_000L))
        q.close()
    }
    @Test fun probationSurvivesRestartReplansUnusedSlotsAndPreservesSettledHistory() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        s.save(account,DailyPostingConfig.defaults("tiktok"));val plan=s.ensurePlan(account,midnight)
        val original=slots(q,plan);val now=midnight+12*3_600_000L
        // Known pre-send failures, as recorded by the older installed build.
        q.writableDatabase.execSQL("UPDATE posting_slots SET state='FAILED',settled=1,outcome=? WHERE slot_key IN (SELECT slot_key FROM posting_slots WHERE plan_key=? ORDER BY at LIMIT 3)",arrayOf("TikTok account or shop does not match today's plan; no post dispatched",plan))
        q.writableDatabase.execSQL("UPDATE posting_slots SET state='PAUSED' WHERE plan_key=? AND state='PLANNED'",arrayOf(plan))
        q.writableDatabase.execSQL("UPDATE posting_plans SET paused=1,failures=3 WHERE plan_key=?",arrayOf(plan))
        assertEquals(1,s.recoveryTasks(now) { true }.size)
        assertEquals(0,s.recoveryObserved(plan,account.handle,account.shop,true,now+1000))
        assertEquals(0,s.recoveryObserved(plan,account.handle,account.shop,true,now+2000)) // same observation cannot count twice
        val restarted=DailyPostingStore(context,q,now+2000)
        assertTrue(restarted.recoveryTasks(now+299999) { true }.isEmpty())
        assertEquals(1,restarted.recoveryTasks(now+300000) { true }.size)
        val restored=restarted.recoveryObserved(plan,account.handle,account.shop,true,now+301000)
        assertTrue(restored>0);assertEquals(restored,remaining(q,plan));assertEquals(original.size,slots(q,plan).size)
        assertEquals(original.take(3),slots(q,plan).take(3))
        q.readableDatabase.rawQuery("SELECT at FROM posting_slots WHERE plan_key=? AND state='PLANNED' ORDER BY at",arrayOf(plan)).use { cur ->
            var previous=now+301000
            while(cur.moveToNext()) { val at=cur.getLong(0);assertTrue(at-previous>=600_000L);previous=at }
        }
        assertTrue(restarted.recoveryTasks(now+600000) { true }.isEmpty());assertNull(restarted.claim(account,now+301000))
        q.close()
    }
    @Test fun exhaustedBackoffPlanRequiresTwoFreshChecksAndReplansFutureTimes() {
        val q=queue(); val s=DailyPostingStore(context,q,midnight)
        s.setMode("tiktok","daily");s.save(account,DailyPostingConfig.defaults("tiktok"))
        val plan=s.ensurePlan(account,midnight);val original=slots(q,plan);val now=midnight+12*3_600_000L
        q.writableDatabase.execSQL("UPDATE posting_slots SET state='FAILED',settled=1,outcome=? WHERE slot_key IN (SELECT slot_key FROM posting_slots WHERE plan_key=? ORDER BY at LIMIT 2)",
            arrayOf("TikTok own-profile identity remained unreadable after bounded recovery; no post dispatched",plan))
        q.writableDatabase.execSQL("UPDATE posting_slots SET state='BACKOFF' WHERE plan_key=? AND state='PLANNED'",arrayOf(plan))
        assertEquals(1,s.recoveryTasks(now) { true }.size)
        assertEquals(0,s.recoveryObserved(plan,account.handle,account.shop,true,now+1000))
        assertEquals(1,s.recoveryTasks(now+300000) { true }.size)
        val restored=s.recoveryObserved(plan,account.handle,account.shop,true,now+301000)
        assertTrue(restored>0);assertEquals(original.size,slots(q,plan).size);assertEquals(restored,remaining(q,plan))
        assertTrue(s.recoveryTasks(now+600000) { true }.isEmpty());q.close()
    }
    @Test fun oldUnresolvedPreparationBlocksRecoveryEvenWhenItsSlotIsInThePast() {
        for(state in listOf("CLAIMED","DISPATCHED","UNCERTAIN")) {
            val q=queue();val s=DailyPostingStore(context,q,midnight)
            s.setMode("tiktok","daily");s.save(account,DailyPostingConfig.defaults("tiktok"))
            val plan=s.ensurePlan(account,midnight);val original=slots(q,plan)
            q.writableDatabase.execSQL("UPDATE posting_slots SET state='BACKOFF' WHERE plan_key=?",arrayOf(plan))
            q.writableDatabase.execSQL("UPDATE posting_slots SET state='FAILED',settled=1,outcome=? WHERE slot_key=(SELECT slot_key FROM posting_slots WHERE plan_key=? ORDER BY at LIMIT 1)",
                arrayOf("TikTok own-profile identity remained unreadable after bounded recovery; no post dispatched",plan))
            q.writableDatabase.execSQL("UPDATE posting_slots SET state=?,settled=0 WHERE slot_key=(SELECT slot_key FROM posting_slots WHERE plan_key=? ORDER BY at LIMIT 1 OFFSET 1)",arrayOf(state,plan))
            val now=midnight+16*3_600_000L
            assertTrue(s.recoveryTasks(now) { true }.isEmpty())
            q.writableDatabase.execSQL("UPDATE posting_plans SET paused=1 WHERE plan_key=?",arrayOf(plan))
            assertTrue(s.recoveryTasks(now) { true }.isEmpty())
            assertEquals(original,slots(q,plan));q.close()
        }
    }
    @Test fun resourceFailuresAndUncertainBackoffNeverTriggerIdentityRecovery() {
        for(reason in listOf("TikTok media evidence store full; review retained publications", "Uncertain after restart")) {
            val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
            s.save(account,DailyPostingConfig.defaults("tiktok"));val plan=s.ensurePlan(account,midnight)
            q.writableDatabase.execSQL("UPDATE posting_slots SET state='BACKOFF' WHERE plan_key=?",arrayOf(plan))
            q.writableDatabase.execSQL("UPDATE posting_slots SET state='FAILED',settled=1,outcome=? WHERE slot_key=(SELECT slot_key FROM posting_slots WHERE plan_key=? ORDER BY at LIMIT 1)",arrayOf(reason,plan))
            assertTrue(s.recoveryTasks(midnight+12*3_600_000L) { true }.isEmpty());q.close()
        }
    }
    @Test fun platformWarningsUnknownSendsAndWrongShopNeverAutoResume() {
        for(reason in listOf("captcha warning", "Uncertain after restart", "Signed-in TikTok account differs from today's plan; no post dispatched")) {
            val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
            s.save(account,DailyPostingConfig.defaults("tiktok"));val plan=s.ensurePlan(account,midnight)
            q.writableDatabase.execSQL("UPDATE posting_slots SET state='FAILED',settled=1,outcome=? WHERE plan_key=?",arrayOf(reason,plan))
            q.writableDatabase.execSQL("UPDATE posting_plans SET paused=1,failures=3 WHERE plan_key=?",arrayOf(plan))
            assertTrue(s.recoveryTasks(midnight+12*3_600_000L) { true }.isEmpty())
            assertEquals(0,s.recoveryObserved(plan,account.handle,"708:128",true,midnight+12*3_600_000L))
            q.close()
        }
    }
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val account=PostingAccount("tiktok","@soko24","319:37")
    private val midnight=LocalDate.of(2026,10,1).atStartOfDay(ZoneId.of("Africa/Kampala")).toInstant().toEpochMilli()
    private fun queue(): WorkQueue {
        context.deleteDatabase("amara_work_queue.db")
        context.getSharedPreferences("posting_schedule",Context.MODE_PRIVATE).edit().clear().putString("tiktok_handle",account.handle).commit()
        return WorkQueue(context)
    }
    private fun slots(q: WorkQueue, plan: String)=q.readableDatabase.rawQuery("SELECT at FROM posting_slots WHERE plan_key=? ORDER BY at",arrayOf(plan)).use { c -> buildList { while(c.moveToNext())add(c.getLong(0)) } }
    private fun item(slot: PostingSlot)=WorkItem(slot.id,Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,slot.bind(JSONObject().put("listing_id","p-1")),100.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=60)
    private fun remaining(q: WorkQueue,plan: String)=q.readableDatabase.rawQuery("SELECT COUNT(*) FROM posting_slots WHERE plan_key=? AND state='PLANNED'",arrayOf(plan)).use { it.moveToFirst();it.getInt(0) }

    @Test fun expiredIdentityCanProposeOnlyOwnerBoundDailyAccountWithoutAuthorizingDispatch() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        val unavailable={ throw IllegalStateException("Terminal needs reopening") }
        assertNull(s.proposalAccount("tiktok",account.handle,unavailable))
        s.save(account,DailyPostingConfig.defaults("tiktok"))
        assertEquals(account,s.proposalAccount("tiktok",account.handle,unavailable))
        assertNull(s.proposalAccount("tiktok","@another",unavailable))
        assertNull(s.proposalAccount("youtube",account.handle,unavailable))
        val unclaimed=WorkItem("not-admitted",Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,JSONObject(),100.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=60)
        assertNotNull(s.permit(unclaimed,true,midnight))
        s.setMode("tiktok","fixed")
        assertNull(s.proposalAccount("tiktok",account.handle,unavailable))
        q.close()
    }

    @Test fun freshShopWinsOverSavedProposalAndCannotReuseOldShopPlan() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        s.save(account,DailyPostingConfig.defaults("tiktok"));val plan=s.ensurePlan(account,midnight)
        val changed=s.proposalAccount("tiktok",account.handle) { "708:128" }!!
        assertEquals("708:128",changed.shop)
        assertNull(s.claim(changed,slots(q,plan).first()))
        q.close()
    }

    @Test fun proposalDoesNotSwallowCancellationOrAcceptCorruptBinding() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        s.save(account,DailyPostingConfig.defaults("tiktok"))
        try { s.proposalAccount("tiktok",account.handle) { throw kotlinx.coroutines.CancellationException("stop") };fail("Cancellation swallowed") }
        catch(_: kotlinx.coroutines.CancellationException) { }
        context.getSharedPreferences("posting_schedule",Context.MODE_PRIVATE).edit().putString("shop:tiktok","platform-wide").commit()
        assertNull(s.proposalAccount("tiktok",account.handle) { throw IllegalStateException("expired") })
        q.close()
    }

    @Test fun initializedPlanDoesNotReenterQueueHelperMonitorInsideTransactions() {
        val q=queue();val s=DailyPostingStore(context,q,midnight)
        val key=s.ensurePlan(account,midnight)
        val held=java.util.concurrent.CountDownLatch(1)
        val release=java.util.concurrent.CountDownLatch(1)
        val pool=java.util.concurrent.Executors.newFixedThreadPool(2)
        try {
            pool.submit { synchronized(q) { held.countDown();release.await(5,java.util.concurrent.TimeUnit.SECONDS) } }
            assertTrue(held.await(2,java.util.concurrent.TimeUnit.SECONDS))
            val check=pool.submit<String> { s.ensurePlan(account,midnight+1000) }
            assertEquals(key,check.get(2,java.util.concurrent.TimeUnit.SECONDS))
        } finally {
            release.countDown();pool.shutdownNow();pool.awaitTermination(3,java.util.concurrent.TimeUnit.SECONDS);q.close()
        }
    }

    @Test fun intervalWorkCannotDispatchAfterOwnerSwitchesToDailyMode() {
        val q=queue();val s=DailyPostingStore(context,q,midnight)
        val legacy=WorkItem("legacy-post",Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,JSONObject(),100.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=60)
        assertNull(s.permit(legacy,dispatch=true,now=midnight))
        s.setMode("tiktok","daily")
        assertNotNull(s.permit(legacy,dispatch=true,now=midnight))
        s.setMode("tiktok","fixed")
        assertNull(s.permit(legacy,dispatch=true,now=midnight))
        q.close()
    }

    @Test fun killRestartKeepsPlanSkipsPastAndNeverDuplicatesOrBursts() {
        var q=queue();val s=DailyPostingStore(context,q,midnight)
        s.setMode("tiktok","daily")
        val key=s.ensurePlan(account,midnight);val saved=slots(q,key)
        val first=s.claim(account,saved.first())!!
        assertNull(s.claim(account,saved.first()))
        q.close()
        val restartAt=saved[10]+30_000
        q=WorkQueue(context);val restarted=DailyPostingStore(context,q,restartAt)
        assertEquals(key,restarted.ensurePlan(account,restartAt))
        assertEquals(saved,slots(q,key))
        assertNull(restarted.claim(account,restartAt))
        val next=restarted.claim(account,saved[11])!!
        assertNotEquals(first.id,next.id)
        assertNull(restarted.claim(account,saved[11]))
        q.close()
    }
    @Test fun backoffHalvesRemainingIsIdempotentAndThirdFailurePausesDay() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        val key=s.ensurePlan(account,midnight);val ats=slots(q,key)
        var at=ats.first()
        repeat(3) { n ->
            val slot=s.claim(account,at)!!
            val before=remaining(q,key)
            val notification=s.outcome(item(slot),WorkStatus.FAILED,"Simulated captcha",at+1000)
            assertEquals(if(n==2)0 else before/2,remaining(q,key))
            println("BACKOFF simulated_captcha failure=${n+1} remaining_before=$before remaining_after=${remaining(q,key)} paused=${notification!=null}")
            if(n==2) assertNotNull(notification) else assertNull(notification)
            assertNull(s.outcome(item(slot),WorkStatus.FAILED,"duplicate callback",at+2000))
            at=q.readableDatabase.rawQuery("SELECT MIN(at) FROM posting_slots WHERE plan_key=? AND state='PLANNED'",arrayOf(key)).use { it.moveToFirst();if(it.isNull(0))ats.last()+1000 else it.getLong(0) }
        }
        assertNull(s.claim(account,at))
        assertTrue(s.operationalBlockers(midnight+12*3_600_000).any { it.contains("paused for the rest of today") })
        assertFalse(s.operationalBlockers(midnight+86_400_000).any { it.contains("paused for the rest of today") })
        s.setMode("tiktok","fixed")
        assertFalse(s.operationalBlockers(midnight+12*3_600_000).any { it.contains("paused for the rest of today") })
        s.setMode("tiktok","daily")
        val summary=s.summary(account).getJSONArray("days").getJSONObject(0)
        assertTrue(summary.getBoolean("paused"));assertEquals(0,summary.getInt("actual_verified"))
        assertEquals(1,s.pendingPauseNotifications().size)
        s.acknowledgePauseNotification(key)
        assertTrue(s.pendingPauseNotifications().isEmpty())
        q.readableDatabase.rawQuery("SELECT COUNT(*) FROM posting_events WHERE event='daily_posting_backoff'",null).use { it.moveToFirst();assertEquals(3,it.getInt(0)) }
        assertNotEquals(key,s.ensurePlan(account,midnight+86_400_000))
        q.close()
    }
    @Test fun configEditsNeverRegenerateAndShopSwitchCannotDoubleAccountAllowance() {
        val q=queue();val s=DailyPostingStore(context,q,midnight)
        val key=s.ensurePlan(account,midnight);val original=slots(q,key)
        s.save(account,DailyPostingConfig(1,1,1))
        assertEquals(original,slots(q,s.ensurePlan(account,midnight+1)))
        assertNotEquals(key,s.ensurePlan(account.copy(handle="@sanaamedia"),midnight))
        assertEquals(key,s.ensurePlan(account.copy(shop="708:128"),midnight))
        assertNull(s.claim(account.copy(shop="708:128"),slots(q,key).first()))
        assertEquals(1,slots(q,s.ensurePlan(account,midnight+86_400_000)).size)
        assertEquals("fixed",s.mode("tiktok"))
        q.close()
    }
    @Test fun dispatchGatesActualGapAndDuplicateAndQuietAndActualCount() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        val key=s.ensurePlan(account,midnight);val at=slots(q,key).first()
        val item=item(s.claim(account,at)!!)
        assertNull(s.permit(item,dispatch=true,now=at))
        assertNotNull(s.permit(item,dispatch=true,now=at+1))
        s.outcome(item,WorkStatus.DONE,"Verified",at+1000,"https://tiktok.example/post/1")
        assertEquals(1,s.summary(account).getJSONArray("days").getJSONObject(0).getInt("actual_verified"))
        assertNotNull(s.permit(item,now=midnight+23*3_600_000))
        q.close()
    }
    @Test fun migrationPreservesExistingQueueRows() {
        context.deleteDatabase("amara_work_queue.db")
        val old=context.openOrCreateDatabase("amara_work_queue.db",Context.MODE_PRIVATE,null)
        old.execSQL("CREATE TABLE sentinel(value TEXT)");old.execSQL("INSERT INTO sentinel VALUES('keep-me')");old.version=1;old.close()
        val q=WorkQueue(context)
        q.readableDatabase.rawQuery("SELECT value FROM sentinel",null).use { it.moveToFirst();assertEquals("keep-me",it.getString(0)) }
        q.readableDatabase.rawQuery("SELECT COUNT(*) FROM posting_plans",null).use { it.moveToFirst();assertEquals(0,it.getInt(0)) }
        q.close()
    }
    @Test fun abandonedDispatchBacksOffOnRestartWithoutReplayingIt() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        val key=s.ensurePlan(account,midnight);val ats=slots(q,key)
        val slot=s.claim(account,ats.first())!!
        assertNull(s.permit(item(slot),true,ats.first()))
        val before=remaining(q,key)
        val restart=DailyPostingStore(context,q,ats.first()+30_000)
        assertNull(restart.claim(account,ats.first()+30_000))
        assertEquals(before/2,remaining(q,key))
        q.readableDatabase.rawQuery("SELECT state FROM posting_slots WHERE slot_key=?",arrayOf(slot.id)).use { it.moveToFirst();assertEquals("UNCERTAIN",it.getString(0)) }
        assertNotNull(restart.permit(item(slot),true,ats.first()+40_000))
        q.close()
    }
    @Test fun sourceFailuresPersistAndAppearToDoctorUntilRecovery() {
        var q=queue();q.sourceFailed("WHATSAPP:GroupSource",IllegalStateException("Private details not logged"));q.close()
        q=WorkQueue(context)
        assertTrue(q.sourceHealthBlockers().any { it.contains("WHATSAPP:GroupSource") && !it.contains("Private details") })
        q.sourceRecovered("WHATSAPP:GroupSource")
        assertFalse(q.sourceHealthBlockers().any { it.contains("WHATSAPP:GroupSource") })
        q.close()
    }
    @Test fun actualDispatchLimitsCountAcrossAccountCasingAndLateSlots() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        val key=s.ensurePlan(account,midnight);val ats=slots(q,key)
        val first=s.claim(account,ats[0])!!
        val late=ats[1]-60_000
        // Pick two slots close enough to model a delayed first upload.
        q.writableDatabase.execSQL("UPDATE posting_slots SET dispatched_at=?,state='VERIFIED',settled=1 WHERE slot_key=?",arrayOf(late,first.id))
        val next=s.claim(account.copy(handle="@SOKO24"),ats[1])!!
        assertNotNull(s.permit(item(next),true,ats[1]))
        q.close()
    }
    @Test fun cutoverHonorsPreviousIntervalGapAndHourlyCap() {
        val q=queue();var prior=emptyList<Long>()
        val s=DailyPostingStore(context,q,midnight,legacyDispatchTimes={ _, _ -> prior });s.setMode("tiktok","daily")
        val key=s.ensurePlan(account,midnight);val at=slots(q,key).first()
        val item=item(s.claim(account,at)!!)
        prior=listOf(at-60_000)
        assertEquals("Minimum account post gap not reached",s.permit(item,true,at))
        // The hour can be saturated without a recent gap violation.
        val hour=Instant.ofEpochMilli(at).atZone(ZoneId.of("Africa/Kampala")).withMinute(0).withSecond(0).withNano(0).toInstant().toEpochMilli()
        val later=hour+55*60_000
        q.writableDatabase.execSQL("UPDATE posting_slots SET at=? WHERE slot_key=?",arrayOf(later,item.payload.getString("daily_slot")))
        prior=(0 until 5).map { hour+it*8*60_000 }
        assertEquals("Hourly account cap reached",s.permit(item,true,later))
        q.close()
    }
    @Test fun ownerAccountSwitchHoldsAlreadyQueuedOldAccountWork() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        val key=s.ensurePlan(account,midnight);val at=slots(q,key).first()
        val stale=item(s.claim(account,at)!!)
        s.setTikTokHandle("@sanaamedia")
        assertEquals("Owner selected a different account; stale opportunity held",s.permit(stale,true,at))
        q.close()
    }
    @Test fun shortActualGapWaitKeepsOnlyTheOriginalUnclaimedWindow() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        val key=s.ensurePlan(account,midnight);val ats=slots(q,key)
        val first=s.claim(account,ats[0])!!;val nextAt=ats[1]
        val safeAt=nextAt+45_000L;val gap=s.config(account).minGapMinutes*60_000L
        q.writableDatabase.execSQL("UPDATE posting_slots SET dispatched_at=?,state='VERIFIED',settled=1 WHERE slot_key=?",arrayOf<Any>(safeAt-gap,first.id))
        assertNull(s.claim(account,nextAt));assertNull(s.claim(account,nextAt+30_000L))
        assertEquals("PLANNED",q.readableDatabase.rawQuery("SELECT state FROM posting_slots WHERE at=? AND plan_key=?",arrayOf(nextAt.toString(),key)).use { it.moveToFirst();it.getString(0) })
        val next=s.claim(account,safeAt)!!;assertEquals(nextAt,next.at)
        assertNull(s.permit(item(next),true,safeAt));assertEquals(ats,slots(q,key));q.close()
    }
    @Test fun shortGapWaitDoesNotReopenASettledSkippedSlot() {
        val q=queue();var prior=emptyList<Long>()
        val s=DailyPostingStore(context,q,midnight,legacyDispatchTimes={ _, _ -> prior });s.setMode("tiktok","daily")
        val key=s.ensurePlan(account,midnight);val at=slots(q,key).first();val gap=s.config(account).minGapMinutes*60_000L
        prior=listOf(at-gap+40_000L);assertNull(s.claim(account,at))
        q.writableDatabase.execSQL("UPDATE posting_slots SET state='SKIPPED',settled=1,outcome='Owner-closed original opportunity' WHERE plan_key=? AND at=?",arrayOf<Any>(key,at))
        assertNull(s.claim(account,at+40_000L))
        assertEquals("SKIPPED",q.readableDatabase.rawQuery("SELECT state FROM posting_slots WHERE plan_key=? AND at=?",arrayOf(key,at.toString())).use { it.moveToFirst();it.getString(0) })
        q.close()
    }

    @Test fun localProposalHintCannotRebindOrReplayAnOriginalMissedSlot() {
        val q=queue();val s=DailyPostingStore(context,q,midnight);s.setMode("tiktok","daily")
        s.save(account,DailyPostingConfig.defaults("tiktok"));val plan=s.ensurePlan(account,midnight)
        val original=slots(q,plan);val due=original.first()
        assertEquals(account,s.boundProposalAccount("tiktok",account.handle))
        assertNull(s.boundProposalAccount("tiktok","@another"))
        assertNull(s.claim(account,due+60_001L))
        assertNull(s.claim(account,due+60_002L))
        assertEquals(original,slots(q,plan))
        q.readableDatabase.rawQuery("SELECT state FROM posting_slots WHERE plan_key=? AND at=?",arrayOf(plan,due.toString())).use {
            assertTrue(it.moveToFirst());assertEquals("MISSED",it.getString(0))
        }
        q.close()
    }

    @Test fun intervalModeHonorsPriorDailyDispatchGapCapAndExactAccountWithoutMovingTimes() {
        val q=queue();val s=DailyPostingStore(context,q,midnight)
        s.save(account,DailyPostingConfig.defaults("tiktok"));s.setTikTokHandle(account.handle)
        s.intervalPolicy={30L to 1};s.setMode("tiktok","daily")
        val plan=s.ensurePlan(account,midnight);val original=slots(q,plan);val at=original.first()
        val prior=item(s.claim(account,at)!!);assertNull(s.permit(prior,true,at))
        s.setMode("tiktok","fixed")
        val next=WorkItem("fixed-next",Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,
            JSONObject().put("posting_account",account.handle).put("posting_shop",account.shop),100.0,
            urgencyHalfLifeHours=1.0,estimatedScreenSeconds=60)
        assertEquals("Minimum account post interval not reached",s.permit(next,true,at+60000))
        assertEquals("Interval daily dispatch cap reached, including earlier planned posts",s.permit(next,true,at+1800000))
        s.intervalPolicy={30L to 48};assertNull(s.permit(next,true,at+1800000))
        next.payload.put("posting_account","@different");assertNotNull(s.permit(next,true,at+1800000))
        assertEquals(original,slots(q,plan));q.close()
    }
    @Test fun fixedDispatchHistoryExcludesItsOwnReservationButRetainsPreviousEffects() {
        val q=queue();val s=DailyPostingStore(context,q,midnight)
        s.save(account,DailyPostingConfig.defaults("tiktok"));s.setTikTokHandle(account.handle);s.intervalPolicy={30L to 48}
        context.deleteDatabase(co.sanaa.agent.core.AmaraMemory.DATABASE_NAME)
        co.sanaa.agent.core.AmaraMemory(context).use { memory ->
            val now=midnight+12*3600000L
            val own=co.sanaa.agent.core.SideEffectTransaction("fixed-current",co.sanaa.agent.core.CapabilityIds.POST_TIKTOK,
                "tiktok","hash",null,co.sanaa.agent.core.SideEffectState.ACTING,now,now,"")
            assertTrue(memory.upsertSideEffectTransaction(own))
            s.intervalDispatchTimes={_,_,key -> memory.legacyPostingDispatchTimes(own.capability,excludingKey=key)}
            val current=WorkItem(own.idempotencyKey,Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,JSONObject(),100.0,
                urgencyHalfLifeHours=1.0,estimatedScreenSeconds=60)
            assertNull(s.permit(current,true,now))
            val previous=own.copy(idempotencyKey="previous",state=co.sanaa.agent.core.SideEffectState.VERIFIED,createdAt=now-60000,updatedAt=now-60000)
            assertTrue(memory.upsertSideEffectTransaction(previous))
            assertEquals("Minimum account post interval not reached",s.permit(current,true,now))
            assertEquals(own,memory.findSideEffectTransaction(own.idempotencyKey))
        };q.close()
    }

    @Test fun intervalShopFollowDoesNotRebindOldAdsOrForgetAccountDispatches() {
        val q=queue();val prior=listOf(midnight+3_600_000L)
        val s=DailyPostingStore(context,q,midnight)
        s.intervalDispatchTimes={ _,_,_ -> prior };s.intervalPolicy={19L to 1}
        s.setTikTokHandle(account.handle);s.setMode("tiktok","fixed");s.save(account,DailyPostingConfig.defaults("tiktok"))
        val old=WorkItem("old-ad",Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,JSONObject().put("posting_account",account.handle).put("posting_shop",account.shop),1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
        val followed=s.followObservedShop("tiktok",account.handle,"708:128")!!
        assertEquals(account.handle,followed.handle);assertEquals("708:128",followed.shop)
        assertEquals(account.shop,old.payload.getString("posting_shop"))
        assertEquals("Interval posting account or shop changed",s.permit(old,true,midnight+2*3_600_000L))
        val fresh=old.copy(dedupeKey="fresh-ad",payload=JSONObject(old.payload.toString()).put("posting_shop",followed.shop))
        assertEquals("Interval daily dispatch cap reached, including earlier planned posts",s.permit(fresh,true,midnight+2*3_600_000L))
        s.setMode("tiktok","daily")
        assertEquals(followed,s.followObservedShop("tiktok",account.handle,"319:37"))
        q.close()
    }


    @Test fun generalShopDrivesBothChannelsWithoutRegeneratingAnExistingPlan() {
        queue().use { q ->
            val store=DailyPostingStore(context,q,midnight)
            val identity=context.getSharedPreferences("terminal_shop_identity",0)
            for (saved in listOf(account,PostingAccount("youtube","@owner","319:37"))) {
                identity.edit().putString("scope",saved.shop).commit()
                store.save(saved,DailyPostingConfig.defaults(saved.platform))
                store.setMode(saved.platform,"daily")
                val plan=store.ensurePlan(saved,midnight)
                val before=slots(q,plan)
                identity.edit().putString("scope","708:128").commit()
                val current=store.boundProposalAccount(saved.platform,saved.handle)!!
                assertEquals(saved.copy(shop="708:128"),current)
                assertNull(store.claim(current,before.first()))
                assertEquals(before,slots(q,plan))
                assertEquals(before.size,remaining(q,plan))
                assertEquals(saved.key,current.key)
                store.setMode(saved.platform,"fixed")
                assertEquals(current,store.storedSettingsAccount(saved.platform,saved.handle))
                assertNull(store.storedSettingsAccount(saved.platform,"@wrong"))
                identity.edit().putString("scope",saved.shop).commit()
                assertEquals(saved,store.storedSettingsAccount(saved.platform,saved.handle))
            }
        }
    }
}
