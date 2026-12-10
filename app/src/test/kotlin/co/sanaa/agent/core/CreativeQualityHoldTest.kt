package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.work.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class CreativeQualityHoldTest {
    @Test fun durableReviewHoldBlocksEveryPublishingBoundaryButKeepsCustomerWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("creative_quality_hold",0).edit().clear().commit()
        val hold=CreativeQualityHold(context)
        assertFalse(hold.active)
        hold.holdForReview()
        val restarted=CreativeQualityHold(context)
        assertTrue(restarted.active)
        for (capability in listOf(CapabilityIds.POST_TIKTOK,CapabilityIds.POST_TIKTOK_STORY,
            CapabilityIds.POST_YOUTUBE_SHORT,CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,CapabilityIds.POST_WHATSAPP_STATUS)) {
            assertEquals(CreativeQualityHold.REASON,restarted.blocker(capability))
        }
        for(capability in listOf(CapabilityIds.REPLY_WHATSAPP,CapabilityIds.FOLLOW_UP_WHATSAPP,
            CapabilityIds.TIKTOK_PUBLIC_COMMENT,CapabilityIds.READ_SOKO_ORDERS,CapabilityIds.NOTIFY_OWNER_WHATSAPP)) {
            assertNull(restarted.blocker(capability))
        }
    }
    @Test fun governorDefersAdsWithoutBlockingEnquiriesOrRewritingTheWorkItem() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("creative_quality_hold",0).edit().clear().commit()
        CreativeQualityHold(context).holdForReview()
        fun item(kind: WorkKind, payload: JSONObject = JSONObject()) = WorkItem("original-key",Domain.WHATSAPP,kind,
            payload,baseValueKes=1.0,deadline=9999999999999L,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
        SafetyGovernor(context).use { governor ->
            for(ad in listOf(item(WorkKind.TIKTOK_POST_PUBLISH),item(WorkKind.TIKTOK_STORY_PUBLISH),
                item(WorkKind.YOUTUBE_SHORT_PUBLISH),item(WorkKind.WA_BROADCAST,JSONObject().put("group_target","Naalya E-Trade")),
                item(WorkKind.WA_BROADCAST,JSONObject().put("status_media",true)))) {
                val before=ad.copy(payload=JSONObject(ad.payload.toString()))
                val verdict=governor.isAllowed(ad,0,0)
                assertFalse(verdict.allowed);assertEquals(CreativeQualityHold.REASON,verdict.reason)
                assertEquals(0L,verdict.retryAfterMs)
                assertEquals(before.deadline,ad.deadline);assertEquals(before.dedupeKey,ad.dedupeKey)
                assertEquals(before.payload.toString(),ad.payload.toString())
            }
            for(kind in listOf(WorkKind.WA_REPLY_INBOUND,WorkKind.WA_FOLLOWUP,WorkKind.TIKTOK_COMMENT_REPLY,WorkKind.SOKO_AUDIT)) {
                assertTrue(governor.isAllowed(item(kind),0,0).allowed)
            }
        }
    }
    @Test fun ownerSettingPausesAndResumesOnlyAdsAndPersistsWithoutChangingOtherSettings() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val settings=AmaraSettings(context,useEncryptedPrefs=false)
        val before=settings.getAll().filterKeys { it !in setOf("adPublishingHold","adPublishingHoldReason") }
        assertTrue(settings.set("adPublishingHold",true))
        assertEquals(true,AmaraSettings(context,useEncryptedPrefs=false).getAll()["adPublishingHold"])
        assertNotNull(CreativeQualityHold(context).blocker(CapabilityIds.POST_TIKTOK))
        assertTrue(settings.set("adPublishingHold",false))
        assertEquals(false,AmaraSettings(context,useEncryptedPrefs=false).getAll()["adPublishingHold"])
        assertNull(CreativeQualityHold(context).blocker(CapabilityIds.POST_TIKTOK))
        assertEquals(before,settings.getAll().filterKeys { it !in setOf("adPublishingHold","adPublishingHoldReason") })
    }
    @Test fun heldAdsStillAllowBoundReadOnlyGroupChecksAndKeepTheFinalSendBlocked() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("creative_quality_hold",0).edit().clear().commit()
        CreativeQualityHold(context).holdForReview()
        for(flag in listOf("read_only","recovery_check")) {
            val payload=JSONObject().put("group_id","saved-directory-id").put("group_target","Naalya E-Trade").put(flag,true)
            val item=WorkItem("original-recovery-key",Domain.WHATSAPP,WorkKind.WA_BROADCAST,payload,
                baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1,
                requires=setOf(Capability.SCREEN,Capability.NETWORK),riskTier=RiskTier.LOW)
            val before=payload.toString()
            SafetyGovernor(context).use { assertTrue(it.isAllowed(item,0,0).allowed) }
            assertEquals(before,payload.toString())
            assertEquals("original-recovery-key",item.dedupeKey)
            assertEquals(CreativeQualityHold.REASON,CreativeQualityHold(context).blocker(CapabilityIds.BROADCAST_GROUP_WHATSAPP))
        }
    }
    @Test fun readOnlyFlagsCannotPermitOtherPublicationKindsOrUnboundGroupAds() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("creative_quality_hold",0).edit().clear().commit()
        val hold=CreativeQualityHold(context);hold.holdForReview()
        fun item(kind:WorkKind,payload:JSONObject)=WorkItem("keep",Domain.WHATSAPP,kind,payload,
            baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
        val flagged=JSONObject().put("group_id","id").put("group_target","Exact group").put("read_only",true).put("recovery_check",true)
        for(kind in listOf(WorkKind.TIKTOK_POST_PUBLISH,WorkKind.TIKTOK_STORY_PUBLISH,WorkKind.YOUTUBE_SHORT_PUBLISH))
            assertEquals(CreativeQualityHold.REASON,hold.blocker(item(kind,flagged)))
        for(payload in listOf(JSONObject().put("status_media",true).put("read_only",true),
            JSONObject().put("group_target","Exact group").put("read_only",true),
            JSONObject().put("group_id","id").put("recovery_check",true),
            JSONObject().put("group_id","id").put("group_target","Exact group").put("read_only",false)))
            assertEquals(CreativeQualityHold.REASON,hold.blocker(item(WorkKind.WA_BROADCAST,payload)))
    }
}
