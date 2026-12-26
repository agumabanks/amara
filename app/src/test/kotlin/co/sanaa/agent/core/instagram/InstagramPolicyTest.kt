package co.sanaa.agent.core.instagram
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class InstagramPolicyTest {
    @Test fun publicationNeedsExactAccountAndAccountChangeRequiresReenable() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("instagram_publishing",0).edit().clear().commit()
        val s=InstagramSettings(c);assertFalse(s.enabled);assertTrue(s.set("instagramEnabled",true));assertTrue(s.account.isBlank())
        assertTrue(s.set("instagramAccount","@soko24.co"));assertTrue(s.set("instagramEnabled",true));assertTrue(s.enabled)
        assertTrue(s.set("instagramAccount","other.shop"));assertFalse(s.enabled)
        assertFalse(s.set("instagramAccount","bad user"));assertFalse(s.set("instagramMode","story"))
    }
    @Test fun privateReplyAndGroupContentCannotBeCrossPostedOrAnUncertainSourceReused() {
        val p=JSONObject().put("shop_scope","328:41").put("image_url","https://example.com/ad.jpg").put("ad",JSONObject())
        assertTrue(InstagramCrossPostPolicy.publicSource(WorkKind.TIKTOK_POST_PUBLISH,CapabilityIds.POST_TIKTOK,p,SideEffectState.VERIFIED))
        assertFalse(InstagramCrossPostPolicy.publicSource(WorkKind.WA_REPLY_INBOUND,CapabilityIds.REPLY_WHATSAPP,p,SideEffectState.VERIFIED))
        assertFalse(InstagramCrossPostPolicy.publicSource(WorkKind.WA_BROADCAST,CapabilityIds.BROADCAST_GROUP_WHATSAPP,p,SideEffectState.VERIFIED))
        p.put("status_media",true)
        assertTrue(InstagramCrossPostPolicy.publicSource(WorkKind.WA_BROADCAST,CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,p,SideEffectState.VERIFIED))
        assertFalse(InstagramCrossPostPolicy.publicSource(WorkKind.TIKTOK_POST_PUBLISH,CapabilityIds.POST_TIKTOK,p,SideEffectState.UNCERTAIN))
        assertEquals("photo",InstagramCrossPostPolicy.format("post","video"));assertEquals("video",InstagramCrossPostPolicy.format("reel","photo"))
    }
    @Test fun samePublicArtworkAcrossTikTokAndStatusUsesOneInstagramKey() {
        val tiktok=JSONObject().put("image_url","https://example.com/ad.jpg").put("caption","Office chair UGX90,000").put("ad",JSONObject().put("headline","Office Chair"))
        val status=JSONObject(tiktok.toString()).put("message",tiktok.getString("caption")).put("status_media",true)
        assertEquals(InstagramCrossPostPolicy.contentIdentity(tiktok),InstagramCrossPostPolicy.contentIdentity(status))
        assertNotEquals(InstagramCrossPostPolicy.key("first","328:41","content"),InstagramCrossPostPolicy.key("second","328:41","content"))
    }

    @Test fun delayedPublicSourceUsesVerifiedPublicationTimeRatherThanQueueCreation() {
        assertTrue(InstagramCrossPostPolicy.newVerifiedSource(SideEffectState.VERIFIED,CapabilityIds.POST_TIKTOK,2000,1500))
        assertFalse(InstagramCrossPostPolicy.newVerifiedSource(SideEffectState.VERIFIED,CapabilityIds.POST_TIKTOK,1000,1500))
        assertFalse(InstagramCrossPostPolicy.newVerifiedSource(SideEffectState.UNCERTAIN,CapabilityIds.POST_TIKTOK,2000,1500))
        assertFalse(InstagramCrossPostPolicy.newVerifiedSource(SideEffectState.VERIFIED,CapabilityIds.BROADCAST_GROUP_WHATSAPP,2000,1500))
    }

}
