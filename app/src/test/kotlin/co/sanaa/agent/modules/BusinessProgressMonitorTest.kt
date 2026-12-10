package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.work.WorkKind
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class BusinessProgressMonitorTest {
    private lateinit var context: Context
    private val start = 1_800_000_000_000L
    private val post = WorkKind.TIKTOK_POST_PUBLISH
    private val shop = JSONObject().put("posting_shop", "shop-a").put("posting_account", "@shop")
    private val active = BusinessProgressMonitor.Policy(true, true, "22:00", "06:30")
    @Before fun reset() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("business_progress",0).edit().clear().commit()
        context.getSharedPreferences("business_progress_work_refs",0).edit().clear().commit()
    }
    private fun rows(store: BusinessProgressMonitor, at: Long, p: BusinessProgressMonitor.Policy = active) = store.snapshot(at) { _, _, _, _ -> p }
    @Test fun warnsAtTwoHoursAndEscalatesAtThree() {
        val store = BusinessProgressMonitor(context); store.demand(post, shop, start)
        assertEquals("WORK_DUE", rows(store,start+119*60_000L).single()["status"])
        assertEquals("STALLED", rows(store,start+120*60_000L).single()["status"])
        assertEquals("NEEDS_OWNER", rows(store,start+180*60_000L).single()["status"])
    }
    @Test fun demandAndClockSurviveProcessRestart() {
        BusinessProgressMonitor(context).demand(post,shop,start)
        assertEquals("STALLED", rows(BusinessProgressMonitor(context),start+121*60_000L).single()["status"])
    }
    @Test fun repeatedFailuresOrHealthReadsCannotResetClock() {
        val store=BusinessProgressMonitor(context); store.demand(post,shop,start)
        for (minute in 1..125) { store.demand(post,shop,start+minute*60_000L); rows(store,start+minute*60_000L) }
        assertEquals("STALLED",rows(store,start+126*60_000L).single()["status"])
    }
    @Test fun otherChannelAndOtherShopReceiptsDoNotHideStall() {
        val store=BusinessProgressMonitor(context); store.demand(post,shop,start)
        store.verified(WorkKind.YOUTUBE_SHORT_PUBLISH, shop, start+121*60_000L)
        store.verified(post,JSONObject().put("posting_shop","shop-b"),start+121*60_000L)
        assertEquals(1,rows(store,start+121*60_000L).count { it["status"]=="STALLED" })
    }
    @Test fun canonicalReceiptClearsOnlyItsDemandAndDoesNotClaimIncome() {
        val store=BusinessProgressMonitor(context); store.demand(post,shop,start)
        store.verified(post,shop,start+121*60_000L)
        val row=rows(store,start+130*60_000L).single()
        assertEquals("WAITING_FOR_DUE_WORK",row["status"])
        assertEquals(start+121*60_000L,row["lastVerifiedAt"])
        assertEquals("Not inferred from activity",row["incomeStatus"])
    }
    @Test fun idleInboundAndManagerReportsDoNotCreateBusinessDemand() {
        val store=BusinessProgressMonitor(context)
        store.demand(WorkKind.INTERNAL_HEALTH_CHECK,JSONObject(),start)
        store.demand(WorkKind.WA_REPLY_INBOUND,JSONObject().put("manager_report",true),start)
        assertTrue(rows(store,start+180*60_000L).isEmpty())
    }
    @Test fun disabledModuleTimeIsExcludedAndDemandRetained() {
        val store=BusinessProgressMonitor(context); store.demand(post,shop,start)
        rows(store,start+60*60_000L)
        assertEquals("DISABLED",rows(store,start+61*60_000L,active.copy(enabled=false)).single()["status"])
        assertEquals("WORK_DUE",rows(store,start+10*60*60_000L).single()["status"])
        assertEquals("STALLED",rows(store,start+11*60*60_000L).single()["status"])
    }
    @Test fun quietHoursAcrossProcessDeathDoNotCountAsFailedWork() {
        val zone=ZoneId.systemDefault()
        val from=LocalDate.of(2026,10,11).atTime(21,30).atZone(zone).toInstant().toEpochMilli()
        val to=LocalDate.of(2026,10,12).atTime(7,0).atZone(zone).toInstant().toEpochMilli()
        val p=active.copy(alwaysOn=false)
        BusinessProgressMonitor(context).demand(post,shop,from)
        val row=rows(BusinessProgressMonitor(context),to,p).single()
        assertEquals(60L,row["eligibleMinutesWithoutResult"])
        assertEquals("WORK_DUE",row["status"])
    }
    @Test fun quietWindowAndEmptyWindowMatchScheduler() {
        val from=LocalDate.of(2026,10,11).atTime(23,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val store=BusinessProgressMonitor(context);store.demand(post,shop,from)
        assertEquals("QUIET_HOURS",rows(store,from+180*60_000L,active.copy(alwaysOn=false)).single()["status"])
        assertEquals(180*60_000L,BusinessProgressMonitor.eligibleMillis(from,from+180*60_000L,active.copy(alwaysOn=false,quietStart="00:00",quietEnd="00:00")))
    }
    @Test fun clockRollbackIsVisibleAndCannotInventProgress() {
        val store=BusinessProgressMonitor(context);store.demand(post,shop,start)
        assertEquals("CLOCK_CHANGED",rows(store,start-1000).single()["status"])
        assertEquals(0L,rows(store,start).single()["lastVerifiedAt"])
    }
    @Test fun ownerOffWindowIsExcludedEvenWithoutAHealthCheckDuringThePause() {
        val store=BusinessProgressMonitor(context);store.demand(post,shop,start)
        val row=rows(store,start+10*60*60_000L,active.copy(pauseFrom=start+30*60_000L,pauseUntil=start+9*60*60_000L)).single()
        assertEquals(90L,row["eligibleMinutesWithoutResult"])
        assertEquals("WORK_DUE",row["status"])
    }
    @Test fun communityDiscoveryWithoutAnObligationDoesNotCreateFalseStall() {
        val store=BusinessProgressMonitor(context);store.demand(WorkKind.TIKTOK_COMMENT_REPLY,shop,start)
        assertTrue(rows(store,start+180*60_000L).isEmpty())
    }
    @Test fun preparationOnlyDoesNotCreatePublicationDemand() {
        val store=BusinessProgressMonitor(context)
        store.demand(WorkKind.YOUTUBE_SHORT_PUBLISH,JSONObject().put("prepare_only",true),start)
        assertTrue(rows(store,start+180*60_000L).isEmpty())
    }
    @Test fun oldShopCanBeDisabledWithoutErasingItsEvidence() {
        val store=BusinessProgressMonitor(context);store.demand(post,shop,start)
        val row=store.snapshot(start+180*60_000L) { _, _, boundShop, _ -> active.copy(enabled=boundShop=="shop-b") }.single()
        assertEquals("DISABLED",row["status"])
        assertEquals(start,row["expectedWorkSince"])
        assertEquals(0L,row["lastVerifiedAt"])
    }
    @Test fun canonicalReceiptSettlesProvisionalDemandWhenBindingAddsShopIdentity() {
        val store=BusinessProgressMonitor(context)
        store.demand(WorkKind.WA_BROADCAST,JSONObject().put("group_id","group-a"),start,workKey="exact-work")
        store.verified(WorkKind.WA_BROADCAST,JSONObject().put("group_id","group-a").put("shop_scope","shop-a"),
            start+121*60_000L,workKey="exact-work")
        val rows=rows(store,start+180*60_000L)
        assertFalse(rows.any { it["status"]=="STALLED" || it["status"]=="NEEDS_OWNER" })
        assertEquals(1,rows.count { it["lastVerifiedAt"]==start+121*60_000L })
    }
    @Test fun anotherWorkCannotSettleDemandWhoseIdentityChanged() {
        val store=BusinessProgressMonitor(context)
        store.demand(post,JSONObject(),start,workKey="old-work")
        store.verified(post,shop,start+121*60_000L,workKey="other-work")
        assertEquals(1,rows(store,start+121*60_000L).count { it["status"]=="STALLED" })
    }
    @Test fun readsQueuedAlertsAndUncertainEffectsCannotCountAsBusinessOutput() {
        for (capability in listOf(co.sanaa.agent.core.CapabilityIds.READ_SCREEN,co.sanaa.agent.core.CapabilityIds.NOTIFY_OWNER_WHATSAPP))
            assertFalse(BusinessProgressMonitor.verifiedBusinessReceipt("VERIFIED",capability))
        for (status in listOf("CLAIMED","ACTING","VERIFICATION_PENDING","UNCERTAIN","FAILED","DONE"))
            assertFalse(BusinessProgressMonitor.verifiedBusinessReceipt(status,co.sanaa.agent.core.CapabilityIds.POST_TIKTOK))
        assertTrue(BusinessProgressMonitor.verifiedBusinessReceipt("VERIFIED",co.sanaa.agent.core.CapabilityIds.POST_TIKTOK))
    }
    @Test fun alwaysOnRepliesDoNotTurnGroupQuietHoursIntoAStall() {
        val from=LocalDate.of(2026,10,11).atTime(23,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val store=BusinessProgressMonitor(context)
        store.demand(WorkKind.WA_BROADCAST,JSONObject().put("group_id","group-a"),from)
        store.demand(WorkKind.WA_REPLY_INBOUND,JSONObject(),from)
        val result=store.snapshot(from+3*60*60_000L) { kind, _, _, _ ->
            active.copy(alwaysOn=BusinessProgressMonitor.channelAlwaysOn(kind,true,true))
        }
        assertEquals("QUIET_HOURS",result.single { it["channel"]=="WhatsApp group promotions" }["status"])
        assertEquals("NEEDS_OWNER",result.single { it["channel"]=="WhatsApp customer replies" }["status"])
    }
    @Test fun instagramClockUsesItsOwnAccountAndShopRatherThanCopiedSourceMetadata() {
        val payload=JSONObject().put("posting_account","@source-tiktok").put("posting_shop","source-shop")
            .put("instagram_account","destination-ig").put("shop_scope","current-shop")
        val store=BusinessProgressMonitor(context)
        store.demand(WorkKind.INSTAGRAM_PUBLISH,payload,start,workKey="ig-work")
        val row=store.snapshot(start+121*60_000L) { kind, _, scope, account ->
            active.copy(enabled=kind==WorkKind.INSTAGRAM_PUBLISH && scope=="current-shop" && account=="destination-ig")
        }.single()
        assertEquals("STALLED",row["status"])
        assertEquals("destination-ig",row["destination"])
        store.verified(WorkKind.INSTAGRAM_PUBLISH,payload,start+122*60_000L,workKey="ig-work")
        assertEquals("WAITING_FOR_DUE_WORK",rows(store,start+130*60_000L).single()["status"])
    }
    @Test fun youtubeClockUsesTheConfiguredChannelOfACrossPostedSource() {
        val payload=JSONObject().put("posting_account","@source-tiktok").put("posting_shop","source-shop")
            .put("youtube_channel","@destination-yt").put("shop_scope","current-shop")
        val store=BusinessProgressMonitor(context)
        store.demand(WorkKind.YOUTUBE_SHORT_PUBLISH,payload,start)
        val row=store.snapshot(start+181*60_000L) { _, _, scope, account ->
            active.copy(enabled=scope=="current-shop" && account=="@destination-yt")
        }.single()
        assertEquals("NEEDS_OWNER",row["status"])
        assertEquals("@destination-yt",row["destination"])
        assertEquals(0L,row["lastVerifiedAt"])
    }
    @Test fun exactLegacyCrossPostRowRebindPreservesDemandClockAndHistory() {
        val payload=JSONObject().put("posting_account","@source").put("posting_shop","shop-a")
            .put("instagram_account","own-ig").put("shop_scope","shop-a")
        val old=co.sanaa.agent.core.ContentHashing.hash("Instagram publications|shop-a|@source|")
        val legacy=JSONObject().put("label","Instagram publications").put("kind","INSTAGRAM_PUBLISH")
            .put("account","@source").put("shopScope","shop-a").put("demandAt",start)
            .put("elapsedMs",121*60_000L).put("lastObservedAt",start+121*60_000L)
            .put("lastVerifiedAt",0L).put("enabled",false)
        val prefs=context.getSharedPreferences("business_progress",0)
        prefs.edit().putString(old,legacy.toString()).commit()
        val store=BusinessProgressMonitor(context)
        store.demand(WorkKind.INSTAGRAM_PUBLISH,payload,start+122*60_000L)
        val result=store.snapshot(start+122*60_000L) { _, _, _, account -> active.copy(enabled=account=="own-ig") }
        val rebound=result.single { it["status"]=="STALLED" }
        assertEquals(start,rebound["expectedWorkSince"])
        assertEquals(121L,rebound["eligibleMinutesWithoutResult"])
        val retained=JSONObject(prefs.getString(old,null)!!)
        assertEquals(start,retained.getLong("demandAt"))
        assertEquals(121*60_000L,retained.getLong("elapsedMs"))
        assertEquals("@source",retained.getString("account"))
        assertEquals(0L,retained.getLong("lastVerifiedAt"))
        store.verified(WorkKind.INSTAGRAM_PUBLISH,payload,start+123*60_000L)
        store.demand(WorkKind.INSTAGRAM_PUBLISH,payload,start+125*60_000L)
        val fresh=store.snapshot(start+126*60_000L) { _, _, _, account -> active.copy(enabled=account=="own-ig") }
            .single { it["status"]!="DISABLED" }
        assertEquals("WORK_DUE",fresh["status"])
        assertEquals(start+125*60_000L,fresh["expectedWorkSince"])
    }
    @Test fun legacyMigrationCannotAttributeAnotherShopOrAccountSuccess() {
        val payload=JSONObject().put("posting_account","@source").put("posting_shop","old-shop")
            .put("instagram_account","own-ig").put("shop_scope","current-shop")
        val old=co.sanaa.agent.core.ContentHashing.hash("Instagram publications|old-shop|@source|")
        val legacy=JSONObject().put("label","Instagram publications").put("kind","INSTAGRAM_PUBLISH")
            .put("account","@source").put("shopScope","old-shop").put("demandAt",start)
            .put("elapsedMs",181*60_000L).put("lastObservedAt",start+181*60_000L)
            .put("lastVerifiedAt",start-1000).put("enabled",false)
        context.getSharedPreferences("business_progress",0).edit().putString(old,legacy.toString()).commit()
        val store=BusinessProgressMonitor(context)
        store.demand(WorkKind.INSTAGRAM_PUBLISH,payload,start+182*60_000L)
        val fresh=store.snapshot(start+182*60_000L) { _, _, scope, _ -> active.copy(enabled=scope=="current-shop") }
            .single { it["status"]!="DISABLED" }
        assertEquals("WORK_DUE",fresh["status"])
        assertEquals(0L,fresh["lastVerifiedAt"])
        assertEquals(start+182*60_000L,fresh["expectedWorkSince"])
    }
    @Test fun sameShopLegacyDemandCannotInventVerifiedOutputForDifferentDestination() {
        val payload=JSONObject().put("posting_account","@source").put("posting_shop","shop-a")
            .put("instagram_account","own-ig").put("shop_scope","shop-a")
        val old=co.sanaa.agent.core.ContentHashing.hash("Instagram publications|shop-a|@source|")
        val legacy=JSONObject().put("label","Instagram publications").put("kind","INSTAGRAM_PUBLISH")
            .put("account","@source").put("shopScope","shop-a").put("demandAt",start)
            .put("elapsedMs",121*60_000L).put("lastObservedAt",start+121*60_000L)
            .put("lastVerifiedAt",start-1000).put("enabled",false)
        context.getSharedPreferences("business_progress",0).edit().putString(old,legacy.toString()).commit()
        val store=BusinessProgressMonitor(context);store.demand(WorkKind.INSTAGRAM_PUBLISH,payload,start+122*60_000L)
        val fresh=store.snapshot(start+122*60_000L) { _, _, _, account -> active.copy(enabled=account=="own-ig") }
            .single { it["status"]!="DISABLED" }
        assertEquals("STALLED",fresh["status"])
        assertEquals(0L,fresh["lastVerifiedAt"])
    }
}
