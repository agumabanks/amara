package co.sanaa.agent.core.shorts

import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class ShortsQueueTest {
    @Test fun policyNoticeParksEveryRunnableShortWithoutMarkingItFailedOrRequeueable() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("shorts_queue.db")
        try { ShortsQueue(context).use { q ->
            q.offer("one",JSONObject().put("shop_scope","1:2").put("caption","Content one"))
            q.offer("two",JSONObject().put("shop_scope","1:2").put("caption","Content two"))
            assertEquals(2,q.parkAll("POLICY_STATE_DETECTED"))
            assertNull(q.next())
            assertEquals("2 blocked_policy",q.summary())
            q.update("one","PENDING","must stay parked")
            assertNull(q.next())
        } } finally { context.deleteDatabase("shorts_queue.db") }
    }

    @Test fun mainWorkQueueRetainsYoutubeJobsAsBlockedPolicy() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("amara_work_queue.db")
        try { co.sanaa.agent.core.work.WorkQueue(context).use { queue ->
            fun item(key:String,kind:co.sanaa.agent.core.work.WorkKind)=co.sanaa.agent.core.work.WorkItem(
                key,co.sanaa.agent.core.work.Domain.YOUTUBE,kind,
                JSONObject().put("youtube_channel","@soko24").put("shop_scope","1:2"),
                1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=30)
            queue.offer(item("youtube-one",co.sanaa.agent.core.work.WorkKind.YOUTUBE_SHORT_PUBLISH))
            queue.offer(item("youtube-two",co.sanaa.agent.core.work.WorkKind.YOUTUBE_SHORT_PUBLISH))
            queue.offer(item("tiktok-one",co.sanaa.agent.core.work.WorkKind.TIKTOK_POST_PUBLISH))
            assertEquals(2,queue.parkPendingYouTubePolicy())
            assertEquals(1,queue.pendingCount())
            assertEquals(2,(queue.dashboard()["counts"] as Map<*,*>)["BLOCKED_POLICY"])
        } } finally { context.deleteDatabase("amara_work_queue.db") }
    }

    @Test fun lifetimeEvidenceDoesNotStarveNewReviewedExportsAndActiveCapacityIsExplicit() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("shorts_queue.db")
        try { ShortsQueue(context).use { q ->
            fun payload(version:String=co.sanaa.agent.modules.AmaraAdSpec.VERSION)=JSONObject()
                .put("shop_scope","1:2").put("caption","Exact ad")
                .put("ad",JSONObject().put("version",version))
            for(i in 0 until 500) {
                assertEquals(ShortsQueue.Admission.ADDED,q.offer("history-$i",payload("amara-creative-v7")))
                if(i % 3 == 0) q.update("history-$i","UNCERTAIN","Retained dispatch evidence")
                if(i % 3 == 1) q.update("history-$i","VERIFIED","Retained receipt")
            }
            val historical=q.sourcePayload("history-0")!!.toString()
            for(i in 0 until 500) assertEquals(ShortsQueue.Admission.ADDED,q.offer("active-$i",payload()))
            assertEquals(ShortsQueue.Admission.FULL,q.offer("overflow",payload()))
            assertNull(q.sourcePayload("overflow"))
            assertEquals(ShortsQueue.Admission.ALREADY_RETAINED,q.offer("history-0",payload()))
            assertEquals(historical,q.sourcePayload("history-0")!!.toString())
            q.update("history-0","PENDING","Must never replay")
            assertEquals("active-499",q.nextForShop("1:2",co.sanaa.agent.modules.AmaraAdSpec.VERSION,true)!!.first)
            q.update("active-0","VERIFIED","Completed")
            assertEquals(ShortsQueue.Admission.ADDED,q.offer("newest",payload()))
            assertEquals(1001,q.retainedSources().size)
        } } finally { context.deleteDatabase("shorts_queue.db") }
    }
    @Test fun recoveryOnlyRequeuesProvenPreparationFailuresWithEligibleMediaInCurrentShop() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("shorts_queue.db")
        val reason = "YouTube details_channel could not be verified; no upload dispatched; editor closed"
        try {
            ShortsQueue(context).use { q ->
                for (source in listOf("ready", "missing-media", "ledger-dispatched", "verified", "uncertain", "source-missing", "other-shop", "pending", "editor-open")) {
                    q.offer(source, JSONObject().put("shop_scope", if (source == "other-shop") "2:3" else "1:2").put("caption", "Exact ad"))
                    q.update(source, when (source) {
                        "verified" -> "VERIFIED"
                        "uncertain" -> "UNCERTAIN"
                        "pending" -> "PENDING"
                        else -> "HELD"
                    }, when (source) {
                        "source-missing" -> "The verified queued ad was not found among the recent own-profile posts; review the source before export"
                        "editor-open" -> "YouTube details_channel could not be verified; no upload dispatched; editor needs review"
                        else -> reason
                    })
                }
                assertEquals(1, q.recoverPrepared("1:2", "123") { it !in setOf("missing-media", "ledger-dispatched") })
                assertEquals("123", q.sourcePayload("ready")!!.getString("shorts_recovery_token"))
                assertFalse(q.sourcePayload("uncertain")!!.has("shorts_recovery_token"))
                assertFalse(q.sourcePayload("verified")!!.has("shorts_recovery_token"))
                assertFalse(q.sourcePayload("other-shop")!!.has("shorts_recovery_token"))
                assertEquals(0, q.recoverPrepared("1:2", "124") { it !in setOf("missing-media", "ledger-dispatched") })
                assertEquals("5 held · 2 pending · 1 uncertain · 1 verified", q.summary())
            }
        } finally { context.deleteDatabase("shorts_queue.db") }
    }
    @Test fun pendingLegacySourcesUseFifoAndCatalogueRowsStayHeld() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("shorts_queue.db")
        val payload=JSONObject().put("shop_scope","1:2").put("caption","Exact ad")
        try {
            ShortsQueue(context).use { q ->
                q.offer("first",payload)
                q.offer("second",payload)
                q.offer("future",payload,"catalogue_variant")
                assertEquals("first",q.next()!!.first)
                q.update("first","HELD","Review")
                assertEquals("second",q.next()!!.first)
                q.update("second","VERIFIED","Receipt")
                assertNull(q.next())
                assertEquals(listOf("second","first"),q.retainedSources().map { it.first })
            }
        } finally { context.deleteDatabase("shorts_queue.db") }
    }

    @Test fun recentExportSelectionKeepsOldRowsAndNeverReplaysUncertainSources() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("shorts_queue.db")
        try { ShortsQueue(context).use { q ->
            fun payload(version:String=co.sanaa.agent.modules.AmaraAdSpec.VERSION,scope:String="1:2")=
                JSONObject().put("shop_scope",scope).put("caption","Exact ad").put("ad",JSONObject().put("version",version))
            q.offer("old",payload());q.offer("recent",payload());q.offer("unknown",payload());q.update("unknown","UNCERTAIN","Upload may have happened")
            q.offer("retired",payload("retired"));q.offer("other",payload(scope="2:3"))
            assertEquals("recent",q.nextForShop("1:2",co.sanaa.agent.modules.AmaraAdSpec.VERSION,true)!!.first)
            q.update("recent","VERIFIED","Verified receipt")
            assertEquals("old",q.nextForShop("1:2",co.sanaa.agent.modules.AmaraAdSpec.VERSION,true)!!.first)
            assertNotNull(q.sourcePayload("unknown"));assertNotNull(q.sourcePayload("retired"))
        } } finally { context.deleteDatabase("shorts_queue.db") }
    }

    @Test fun shopSwitchSelectsOnlyCurrentShopWithoutDeletingOtherShopsQueue() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("shorts_queue.db")
        try {
            ShortsQueue(context).use { q ->
                q.offer("shop-a-first",JSONObject().put("shop_scope","254:24").put("caption","A"))
                q.offer("shop-b-first",JSONObject().put("shop_scope","708:128").put("caption","B"))
                q.offer("shop-a-second",JSONObject().put("shop_scope","254:24").put("caption","A2"))
                assertEquals("shop-b-first",q.nextForShop("708:128")!!.first)
                assertEquals("shop-a-first",q.nextForShop("254:24")!!.first)
                q.update("shop-b-first","UNCERTAIN","Upload may have happened")
                assertNull(q.nextForShop("708:128"))
                assertEquals("shop-a-first",q.nextForShop("254:24")!!.first)
                q.update("shop-a-first","VERIFIED","Receipt")
                assertEquals("shop-a-second",q.nextForShop("254:24")!!.first)
                assertNull(q.nextForShop(""))
                assertNull(q.nextForShop("unverified"))
            }
        } finally { context.deleteDatabase("shorts_queue.db") }
    }

    @Test fun additiveMigrationKeepsLegacyVersionPayloadAndUncertainHold() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("shorts_queue.db")
        val payload=JSONObject().put("shop_scope","1:2").put("caption","Old caption")
        val legacy=context.openOrCreateDatabase("shorts_queue.db",android.content.Context.MODE_PRIVATE,null)
        legacy.execSQL("CREATE TABLE shorts (source TEXT PRIMARY KEY,payload TEXT NOT NULL,state TEXT NOT NULL,at INTEGER NOT NULL,detail TEXT NOT NULL)")
        legacy.execSQL("INSERT INTO shorts(source,payload,state,at,detail) VALUES(?,?,?,?,?)",
            arrayOf<Any>("old-pending",payload.toString(),"PENDING",1L,"Waiting for export"))
        legacy.execSQL("INSERT INTO shorts(source,payload,state,at,detail) VALUES(?,?,?,?,?)",
            arrayOf<Any>("old-uncertain",payload.toString(),"UNCERTAIN",2L,"Upload tapped"))
        legacy.version=1
        legacy.close()
        try {
            ShortsQueue(context).use { q ->
                assertEquals(1,q.readableDatabase.version)
                assertEquals("old-pending",q.next()!!.first)
                assertEquals("Old caption",q.sourcePayload("old-uncertain")!!.getString("caption"))
                q.update("old-uncertain","PENDING","Unsafe replay")
                assertEquals("old-pending",q.next()!!.first)
                q.readableDatabase.rawQuery("SELECT source_kind FROM shorts WHERE source='old-pending'",null).use {
                    assertTrue(it.moveToFirst())
                    assertEquals("tiktok_export",it.getString(0))
                }
            }
        } finally { context.deleteDatabase("shorts_queue.db") }
    }
    @Test fun sourceIsDurableDeduplicatedAndUncertainIsNotEligible() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val payload=JSONObject().put("shop_scope","1:2").put("caption","Exact ad")
        ShortsQueue(context).use { q -> q.offer("post",payload);q.offer("post",payload);assertEquals("post",q.next()!!.first) }
        ShortsQueue(context).use { q ->
            assertEquals("Exact ad",q.next()!!.second.getString("caption"))
            q.update("post","UNCERTAIN","Upload tapped")
            q.offer("post",payload)
            q.update("post","PENDING","Attempted replay")
            q.update("post","HELD","Later preparation failed")
            assertNull(q.next());assertEquals("1 uncertain",q.summary())
            assertEquals("Exact ad",q.sourcePayload("post")!!.getString("caption"))
        }
    }
    @Test fun defaultsAreOffAndControlsPersistWithBounds() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val s=ShortsSettings(context)
        assertFalse(s.enabled);assertFalse(s.audioCleared)
        assertFalse(s.youtubeLinksEnabled)
        assertEquals("Public",s.visibility);assertFalse(s.madeForKids)
        assertFalse(s.set("youtubeVisibility","Everyone"))
        assertTrue(s.set("youtubeVisibility","Private"))
        assertTrue(s.set("youtubeMadeForKids",true))
        assertFalse(s.set("youtubeChannel","not a handle"))
        assertTrue(s.set("youtubeChannel","@sanaa"))
        assertFalse(s.set("youtubeTimezone", "Not/AZone"))
        assertTrue(s.set("youtubeTimezone", "Africa/Kampala"))
        s.set("youtubeDailyCap",999);s.set("youtubeIntervalMinutes",0)
        val restored=ShortsSettings(context)
        assertEquals("Private",restored.visibility);assertTrue(restored.madeForKids)
        assertEquals("@sanaa",restored.channel);assertEquals(144,restored.dailyCap);assertEquals(10,restored.intervalMinutes)
        assertEquals("Africa/Kampala", restored.zone.id)
    }
    @Test fun retiredExportsCannotStarveCurrentArtworkOrReopenDispatchHolds() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("shorts_queue.db")
        val version = co.sanaa.agent.modules.AmaraAdSpec.VERSION
        fun payload(scope: String, revision: String?) = JSONObject()
            .put("shop_scope", scope).put("caption", "Retained exact caption")
            .apply { if (revision != null) put("ad", JSONObject().put("version", revision)) }
        try {
            ShortsQueue(context).use { q ->
                q.offer("retired-first", payload("1:2", "amara-creative-v7"))
                q.offer("missing-revision", payload("1:2", null))
                q.offer("other-shop", payload("2:3", version))
                q.offer("unknown-upload", payload("1:2", version))
                q.update("unknown-upload", "UNCERTAIN", "Upload may have happened")
                q.offer("already-uploaded", payload("1:2", version))
                q.update("already-uploaded", "VERIFIED", "Upload verified")
                q.offer("current-first", payload("1:2", version))
                q.offer("current-second", payload("1:2", version))
                val original = q.sourcePayload("retired-first")!!.toString()
                assertEquals("current-first", q.nextForShop("1:2", version)!!.first)
                q.update("current-first", "HELD", "Preparation needs review")
                assertEquals("current-second", q.nextForShop("1:2", version)!!.first)
                q.update("current-second", "VERIFIED", "Upload verified")
                assertNull(q.nextForShop("1:2", version))
                assertEquals("retired-first", q.nextForShop("1:2")!!.first)
                assertEquals(original, q.sourcePayload("retired-first")!!.toString())
                assertEquals("other-shop", q.nextForShop("2:3", version)!!.first)
                assertEquals("1 held · 3 pending · 1 uncertain · 2 verified", q.summary())
            }
        } finally { context.deleteDatabase("shorts_queue.db") }
    }

}
