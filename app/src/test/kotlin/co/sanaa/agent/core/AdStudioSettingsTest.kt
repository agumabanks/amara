package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35])
class AdStudioSettingsTest {
    private fun store():AdStudioSettings {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ad_studio",Context.MODE_PRIVATE).edit().clear().commit()
        return AdStudioSettings(context)
    }
    private fun item()=SokoListing("17","Office chair","Blue fabric.",120000,"Furniture",1,0,2,
        "https://soko24.co/chair.jpg",JSONObject().put("slug","office-chair").put("shop_scope","7:8"))
    @Test fun writesAreAtomicBusinessBoundAndRejectAStaleScreenRevision() {
        val s=store();val original=s.read("7:8");val channels=original.getJSONObject("channels")
        channels.getJSONObject("groups").put("showPrice",false)
        assertEquals(1L,s.save("7:8",0,channels).getLong("revision"))
        assertTrue(s.read("7:9").getJSONObject("channels").getJSONObject("groups").getBoolean("showPrice"))
        assertThrows(IllegalStateException::class.java) {s.save("7:8",0,channels)}
        channels.getJSONObject("status").put("templates",JSONArray())
        assertThrows(IllegalArgumentException::class.java) {s.save("7:8",1,channels)}
        assertEquals(1L,s.read("7:8").getLong("revision"))
    }
    @Test fun rotationUsesOnlyEnabledTemplatesRetainsOriginalKeyAndAvoidsImmediateRepetition() {
        val s=store();val channels=s.read("7:8").getJSONObject("channels")
        channels.getJSONObject("groups").put("templates",JSONArray(listOf("square-calm","square-split")))
        s.save("7:8",0,channels);val ad=AmaraAdSpec.from(item(),businessName="Example Shop")
        val first=s.prepare("7:8","groups","a",item(),ad,"old")
        val second=s.prepare("7:8","groups","b",item(),ad,"old")
        assertNotEquals(first.ad.template,second.ad.template)
        assertEquals(first.ad.template,s.prepare("7:8","groups","a",item(),ad,"old").ad.template)
        assertTrue(first.ad.template in setOf("square-calm","square-split"))
        assertNull(s.staleReason(JSONObject().put("shop_scope","7:8").put("ad",first.ad.toJson())))
        s.save("7:8",1,channels);assertNotNull(s.staleReason(JSONObject().put("shop_scope","7:8").put("ad",first.ad.toJson())))
        assertEquals("7:8",first.ad.studio!!.getString("scope"))
    }
    @Test fun tikTokVerifiedWindowHasPriorityAndSmallPoolsUseLeastRecent() {
        val designs=(0..10).map { "style-$it" }
        assertEquals(listOf(designs.last()),TikTokRotation.choices(designs,designs,designs.reversed()))
        assertEquals(listOf("a"),TikTokRotation.choices(listOf("a","b","c"),listOf("b","c","b","a"),emptyList()))
        assertEquals(listOf("a"),TikTokRotation.choices(listOf("a"),listOf("a"),listOf("a")))
        assertEquals(listOf("b"),TikTokRotation.choices(listOf("a","b"),emptyList(),listOf("a","b")))
        val listing=item().copy(title="Annual Report Design",raw=JSONObject().put("offering_type","SERVICE"))
        val pair=listOf("prism-glass","kinetic-focus")
        assertEquals(pair,ProductDirection.ranked(listing,"tiktok",pair))
    }
    @Test fun tikTokPendingJobsRotateAndRetriesKeepTheirDesign() {
        val s=store()
        val channels=s.read("7:8").getJSONObject("channels")
        val enabled=ProductAdTemplate.entries.map { it.id }
        channels.getJSONObject("tiktok").put("templates",JSONArray(enabled))
        s.save("7:8",0,channels)
        val ad=AmaraAdSpec.from(item(),businessName="Example Shop")
        fun pick(i:Int)=s.prepare("7:8","tiktok","job-$i",item(),ad,"").ad
        val batch=(1..11).map(::pick)
        assertEquals(enabled.toSet(),batch.map { it.template }.toSet())
        assertEquals(batch.first().template,pick(1).template)
        val focus=batch.single { it.template=="kinetic-focus" }
        assertTrue(ProductAdTemplate.focus(focus))
        assertTrue(AdStudioPolicy.artworkMatches(focus.toJson(),""))
        val changed=focus.toJson()
        changed.getJSONObject("studio").remove(ProductAdTemplate.FOCUS_KEY)
        assertFalse(AdStudioPolicy.artworkMatches(changed,""))
        assertEquals(ProductAdTemplate.REVISION,ProductAdTemplate.revision(AmaraAdSpec.fromJson(changed)))
    }
    @Test fun defaultTikTokWorkUsesBoundedRotationWhileOtherLegacyChannelsStayUntouched() {
        val s=store();val ad=AmaraAdSpec.from(item(),businessName="Example Shop")
        val groups=s.prepare("7:8","groups","legacy-group",item(),ad,"Original exact caption")
        assertSame(ad,groups.ad)
        assertEquals("Original exact caption",groups.caption)
        val tiktok=(0..5).map { i -> s.prepare("7:8","tiktok","legacy-tiktok-$i",item(),ad,"old").ad }
        assertEquals(setOf("editorial","showcase","poster","gallery","typography"),tiktok.take(5).map { it.template }.toSet())
        assertEquals(tiktok[0].template,s.prepare("7:8","tiktok","legacy-tiktok-0",item(),ad,"old").ad.template)
        assertTrue(tiktok.zipWithNext().all { (a,b) -> a.template != b.template })
        assertTrue(tiktok.all { it.studio?.optLong("revision",-1L)==0L })
    }

    @Test fun defaultsDoNotRewriteExistingArtworkOrCaptionAndPausedChannelDoesNotPrepare() {
        val s=store();val ad=AmaraAdSpec.from(item(),businessName="Example Shop")
        val default=s.prepare("7:8","groups","a",item(),ad,"Original exact caption")
        assertSame(ad,default.ad);assertEquals("Original exact caption",default.caption)
        val channels=s.read("7:8").getJSONObject("channels");channels.getJSONObject("groups").put("enabled",false)
        s.save("7:8",0,channels)
        assertThrows(AdStudioSettings.Paused::class.java) {s.prepare("7:8","groups","b",item(),ad,"original")}
    }
    @Test fun upgradingOldSettingsAddsDeliveryAndPromotionControlsWithoutEnablingNewTemplates() {
        val s=store();val channels=s.read("7:8").getJSONObject("channels")
        val group=channels.getJSONObject("groups");group.put("showPrice",false)
        for(key in listOf("showAvailability","showDelivery","promotions","mediaFormat"))group.remove(key)
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ad_studio",Context.MODE_PRIVATE).edit().putString("settings:7:8",JSONObject().put("revision",3).put("channels",channels).toString()).commit()
        val upgraded=s.read("7:8");val row=upgraded.getJSONObject("channels").getJSONObject("groups")
        assertEquals(3L,upgraded.getLong("revision"));assertFalse(row.getBoolean("showPrice"));assertTrue(row.getBoolean("showDelivery"))
        assertEquals(0,row.getJSONObject("promotions").length())
        assertFalse(row.getJSONArray("templates").toString().contains("offer-"))
        assertFalse(row.getJSONArray("templates").toString().contains("sanaa-"))
        assertEquals(4L,s.save("7:8",3,upgraded.getJSONObject("channels")).getLong("revision"))
    }
    @Test fun newTemplatesAreOptionalAndOnlySavedChoicesRotateWithoutRewritingBoundAds() {
        val s=store();val initial=s.read("7:8")
        assertTrue(AdStudioPolicy.templates("groups").contains("square-calm"))
        assertTrue(AdStudioPolicy.templates("groups").contains("sanaa-annotation"))
        assertFalse(initial.getJSONObject("channels").getJSONObject("groups").getJSONArray("templates").toString().contains("sanaa-"))
        val channels=initial.getJSONObject("channels")
        channels.getJSONObject("groups").put("templates",JSONArray(listOf("square-calm","sanaa-annotation")))
        s.save("7:8",0,channels)
        val ad=AmaraAdSpec.from(item(),businessName="Example Shop")
        val first=s.prepare("7:8","groups","new-a",item(),ad,"caption").ad
        val bound=first.toJson().toString()
        val second=s.prepare("7:8","groups","new-b",item(),ad,"caption").ad
        assertEquals(setOf("square-calm","sanaa-annotation"),setOf(first.template,second.template))
        assertEquals(first.template,s.prepare("7:8","groups","new-a",item(),ad,"caption").ad.template)
        channels.getJSONObject("groups").put("templates",JSONArray(listOf("sanaa-editorial")))
        s.save("7:8",1,channels)
        assertEquals(bound,first.toJson().toString())
        assertEquals("sanaa-editorial",s.prepare("7:8","groups","new-c",item(),ad,"caption").ad.template)
        assertEquals(AdTemplateRegistry.SANAA_REVISION,s.prepare("7:8","groups","new-c",item(),ad,"caption").ad.studio!!.getString("sanaa_art_revision"))
        assertFalse(s.read("7:9").toString().contains("sanaa-"))
    }
    @Test fun productMotionDesignsCanBeEnabledAndDisabledPerChannel() {
        val settings = store()
        val channels = settings.read("7:8").getJSONObject("channels")
        val templateIds = ProductAdTemplate.entries.map { it.id }
        for (channel in AdStudioPolicy.channels.keys) {
            assertTrue(AdStudioPolicy.templates(channel).containsAll(templateIds))
            val selected = channels.getJSONObject(channel).getJSONArray("templates")
            assertTrue(templateIds.none { id -> (0 until selected.length()).any { selected.getString(it) == id } })
        }
        val group = channels.getJSONObject("groups")
        group.put("templates", JSONArray(listOf("square-calm", "frosted-gallery")))
        settings.save("7:8", 0, channels)
        val ad = AmaraCreativeDirector.forChannel(AmaraAdSpec.from(item()), item(), AmaraCreativeDirector.Channel.WHATSAPP_GROUP, 0)
        val bound = listOf("first", "second").map { key -> settings.prepare("7:8", "groups", key, item(), ad, "").ad }
        assertEquals(setOf("square-calm", "frosted-gallery"), bound.map { it.template }.toSet())
        val new = bound.single { it.template == "frosted-gallery" }.toJson()
        val payload = JSONObject().put("shop_scope", "7:8").put("ad", new)
        assertNull(settings.staleReason(payload))
        group.put("templates", JSONArray(listOf("square-calm")))
        settings.save("7:8", 1, channels)
        assertEquals("square-calm", settings.prepare("7:8", "groups", "third", item(), ad, "").ad.template)
        assertNotNull(settings.staleReason(payload))
        assertEquals("frosted-gallery", new.getString("template"))
    }

    @Test fun expiredPromotionOrWrongBoundProductIsHeldWithoutChangingThePayload() {
        val s=store();val ad=AmaraAdSpec.from(item()).copy(promotion=AdPromotion("17",150000,120000,"2020-01-01","2020-01-02"))
        val payload=JSONObject().put("shop_scope","7:8").put("listing_id","17").put("ad",ad.toJson())
        val original=payload.toString();assertNotNull(s.staleReason(payload));assertEquals(original,payload.toString())
        val day=java.time.LocalDate.now(AdPromotion.ZONE)
        payload.put("ad",ad.copy(promotion=AdPromotion("17",150000,120000,day.toString(),day.plusDays(1).toString())).toJson())
        assertNull(s.staleReason(payload));payload.put("listing_id","18");assertNotNull(s.staleReason(payload))
    }

    @Test fun currentRevisionStillRequiresTheExactEnabledTemplate() {
        val settings = store()
        val channels = settings.read("7:8").getJSONObject("channels")
        channels.getJSONObject("tiktok").put("templates", JSONArray(listOf("poster", "gallery")))
        settings.save("7:8", 0, channels)
        val selected = settings.prepare("7:8", "tiktok", "post", item(), AmaraAdSpec.from(item()), "").ad
        val payload = JSONObject().put("shop_scope", "7:8")
        assertNull(settings.staleReason(payload.put("ad", selected.toJson())))
        val disabled = selected.copy(template = "editorial")
        assertTrue(settings.staleReason(payload.put("ad", disabled.toJson()))!!.contains("template is disabled"))
    }
}
