package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.work.TikTokStoryWork
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AmaraDesignSelectionTest {
 private fun item(service:Boolean=false)=SokoListing("207",if(service)"Logo Design" else "Self-Inking Stamp - ORIGINAL - Blue Ink",
  "Blue ink.",35000,"Office",1,0,2,"https://soko24.co/stamp.jpg",
  JSONObject().put("slug","stamp").put("offering_type",if(service)"SERVICE" else "PRODUCT"))
 @Test fun fiveDistinctDesignsHaveEvidenceAndDestinationRulesAndDurableIdentity() {
  val all=mutableSetOf<String>()
  for(service in listOf(false,true)) {
   val row=item(service);val basic=AmaraAdSpec.from(row).let{if(service)it else it.copy(gallery=it.gallery+"https://soko24.co/second.jpg")}
   for(channel in AmaraCreativeDirector.Channel.entries) for(variant in 0..11) {
    val ad=AmaraCreativeDirector.forChannel(basic,row,channel,variant,motionVersion=AmaraMotionPlan.VERSION)
    assertEquals(basic.price,ad.price);assertEquals(basic.gallery,ad.gallery)
    if(channel in setOf(AmaraCreativeDirector.Channel.WHATSAPP_GROUP,AmaraCreativeDirector.Channel.X_POST)) {
     assertEquals("photo",ad.format);assertEquals("square",ad.aspect);assertNull(ad.motion);continue
    }
    val plan=ad.motion!!;all+=plan.design
    assertEquals(ad,AmaraAdSpec.fromJson(ad.toJson()))
    assertEquals(ad,AmaraCreativeDirector.forChannel(basic,row,channel,variant,motionVersion=AmaraMotionPlan.VERSION))
    assertTrue(plan.selectionReason.isNotBlank())
    if(service){assertEquals("kinetic",plan.direction);assertNotEquals("gallery",plan.design)}
    if(channel in setOf(AmaraCreativeDirector.Channel.STATUS,AmaraCreativeDirector.Channel.TIKTOK_STORY))assertNotEquals("gallery",plan.design)
   }
  }
  assertEquals(AmaraDesignSelection.DESIGNS,all)
 }
 @Test fun v5ReplayIsUnchangedAndFreshCampaignIsASeparateFingerprint() {
  val row=item();val old=TikTokProductContent.from(row,creativeVariant=1,motionVersion=AmaraMotionPlan.BRANDED_VERSION)!!
  assertEquals(old.ad,AmaraAdSpec.fromJson(old.ad.toJson()))
  assertFalse(old.ad.toJson().getJSONObject("motion").has("design"))
  val replay=TikTokProductContent.from(row,creativeVariant=1,motionVersion=AmaraAdSpec.fromJson(old.ad.toJson()).motion!!.version)!!
  assertEquals(old,replay)
  val fresh=TikTokProductContent.from(row,creativeVariant=1,motionVersion=AmaraMotionPlan.VERSION)!!
  assertEquals(old.caption,fresh.caption);assertNotEquals(old.fingerprint,fresh.fingerprint)
 }
 @Test fun storyAdmissionBindsASeparatePlacementWithoutChangingSourceFacts() {
  val row=item();val content=TikTokProductContent.from(row,creativeVariant=3,motionVersion=AmaraMotionPlan.VERSION)!!
  val payload=JSONObject().put("caption",content.caption).put("listing_id",row.id).put("creative_variant",3)
   .put("product_fingerprint",content.fingerprint).put("ad",content.ad.toJson())
  val work=TikTokStoryWork.from("feed-source",payload)!!
  assertEquals(content.fingerprint,work.payload.getString("product_fingerprint"))
  assertEquals(content.ad.toJson().toString(),work.payload.getJSONObject("ad").toString())
  val story=AmaraAdSpec.fromJson(work.payload.getJSONObject("story_ad"))
  assertEquals("story",story.motion!!.placement)
  assertEquals(content.ad.gallery,story.gallery);assertEquals(content.ad.price,story.price)
  assertEquals(AmaraDesignSelection.forStory(content.ad,3),story)
  val old=content.ad.copy(motion=content.ad.motion!!.copy(version=AmaraMotionPlan.BRANDED_VERSION))
  assertFalse(TikTokStoryWork.from("old",JSONObject(payload.toString()).put("ad",old.toJson()))!!.payload.has("story_ad"))
 }
 @Test fun malformedDesignOrPlacementCannotDispatchAsAnAcceptedCreative() {
  val content=TikTokProductContent.from(item(),creativeVariant=0,motionVersion=AmaraMotionPlan.VERSION)!!
  for(key in listOf("design","placement")) assertThrows(IllegalArgumentException::class.java) {
   AmaraAdSpec.fromJson(content.ad.toJson().also{it.getJSONObject("motion").put(key,"unknown")})
  }
 }
}
