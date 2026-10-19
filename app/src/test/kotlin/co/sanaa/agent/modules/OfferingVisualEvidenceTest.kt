package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.work.TikTokStoryWork
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OfferingVisualEvidenceTest {
 @Test fun shortHeadlineRetainsTheFullCatalogueVariantForPhotoValidation() {
  val short=AmaraAdSpec.from(row(),headline="Branded Chef Coats")
  val replay=AmaraAdSpec.fromJson(short.toJson())
  assertEquals(title,replay.catalogueTitle)
  assertEquals("Branded Chef Coats",replay.headline)
  assertThrows(IllegalArgumentException::class.java) { CatalogueVisualReview.requireCompatible(replay.copy(format="photo")) }
 }
 private val title="Branded Chef Coats with Logo (Full White, Embroidered)"
 private fun row(name:String=title,image:Boolean=true)=SokoListing("service:154",name,"",65000,"Uniforms",1,0,2,
  if(image)"https://soko24.co/uploads/all/AEDmC3PE1GqEkRRFBvolDwSn4NebTW6wQvY5JlSY.jpg" else null,
  JSONObject().put("slug","branded-chef-coats-with-logo-full-white-embroidered-uganda").put("offering_type","SERVICE").put("whatsapp_number","+256706272481"))
 @Test fun observedChefCoatsUseRelevantCopyAndWordsUntilConflictingPhotoIsCorrected() {
  val r=row();val ad=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(r,historicalReplay=true),r,AmaraCreativeDirector.Channel.TIKTOK,-1477532374,motionVersion=AmaraMotionPlan.VERSION)
  assertEquals("kinetic",ad.motion!!.direction)
  assertEquals("Make your team recognisable.",ad.motion!!.hook)
  assertEquals("Share sizes, quantity and your logo.",ad.motion!!.question)
  assertEquals("Branded Chef Coats",OfferingVisualEvidence.displayTitle(ad.headline))
  assertEquals(title,ad.headline);assertEquals("From UGX 65,000",ad.price)
  assertEquals("+256706272481",ad.whatsapp)
  assertEquals("split",ad.motion!!.design)
  val content=TikTokProductContent.from(r,creativeVariant=-1477532374,motionVersion=AmaraMotionPlan.VERSION)!!
  assertTrue(content.caption.contains(title));assertTrue(content.caption.contains("sizes, quantity"))
  assertFalse(content.caption.contains("A name. A mark."))
 }
 @Test fun abstractDesignMissingEvidenceAndIncidentalGarmentWordsStayWordsOnly() {
  for(name in listOf("Logo Design for Chef Coats","Uniform Design Consultation","Printing Services","Design of branded chef coats","Sanaa SMS Uniform Reminders")) {
   val r=row(name);val a=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(r,historicalReplay=true),r,AmaraCreativeDirector.Channel.STATUS,0,motionVersion=AmaraMotionPlan.VERSION)
   assertEquals("kinetic",a.motion!!.direction);assertEquals(name,OfferingVisualEvidence.displayTitle(name))
  }
  val noPhoto=row(image=false)
  assertEquals("kinetic",OfferingVisualEvidence.choose(AmaraAdSpec.from(noPhoto,historicalReplay=true),noPhoto).direction)
 }
 @Test fun physicalServicesCanUseMultipleExamplesWithoutClaimingDeliveredClientWork() {
  for(name in listOf("Custom T-Shirt Printing","Branded Polo Shirts with Logo","Printed Business Cards","Branded Chef Coats")) {
   val r=row(name);val a=AmaraAdSpec.from(r,historicalReplay=true).copy(gallery=listOf("https://soko24.co/a.jpg","https://soko24.co/b.jpg"))
   assertEquals("editorial-cuts",OfferingVisualEvidence.choose(a,r).direction)
   assertEquals("gallery",AmaraCreativeDirector.forChannel(a,r,AmaraCreativeDirector.Channel.TIKTOK,0,motionVersion=AmaraMotionPlan.VERSION).motion!!.design)
   assertEquals("split",AmaraCreativeDirector.forChannel(a,r,AmaraCreativeDirector.Channel.STATUS,0,motionVersion=AmaraMotionPlan.VERSION).motion!!.design)
  }
 }
 @Test fun reviewedVariantConflictOnlyAppliesToTheExactImageAndWhiteChefCoats() {
  val r=row();val a=AmaraAdSpec.from(r,historicalReplay=true)
  assertTrue(CatalogueVisualReview.conflict(r.title,a.gallery))
  assertFalse(CatalogueVisualReview.conflict("Branded Black Chef Coats",a.gallery))
  assertFalse(CatalogueVisualReview.conflict("White Business Cards",a.gallery))
  val corrected=a.copy(gallery=listOf("https://soko24.co/correct-white-coat.jpg"))
  assertEquals("photo-reveal",OfferingVisualEvidence.choose(corrected,r).direction)
  assertFalse(AmaraCreativeDirector.forChannel(a,r,AmaraCreativeDirector.Channel.TIKTOK,0,motionVersion=AmaraMotionPlan.VERSION).motion!!.selectionReason.isBlank())
 }
 @Test fun knownConflictingImagesAreHeldOnStaticAndPhotoVideoDestinationsWhileWordsAreAllowed() {
  val r=row();val a=AmaraAdSpec.from(r,historicalReplay=true)
  for(channel in listOf(AmaraCreativeDirector.Channel.WHATSAPP_GROUP,AmaraCreativeDirector.Channel.X_POST)) {
   val static=AmaraCreativeDirector.forChannel(a,r,channel,0,motionVersion=AmaraMotionPlan.VERSION)
   assertThrows(IllegalArgumentException::class.java){CatalogueVisualReview.requireCompatible(static)}
  }
  val words=AmaraCreativeDirector.forChannel(a,r,AmaraCreativeDirector.Channel.TIKTOK,0,motionVersion=AmaraMotionPlan.VERSION)
  CatalogueVisualReview.requireCompatible(words)
  assertThrows(IllegalArgumentException::class.java){CatalogueVisualReview.requireCompatible(words.copy(motion=words.motion!!.copy(direction="photo-reveal")))}
  CatalogueVisualReview.requireCompatible(words.copy(motion=words.motion!!.copy(version=AmaraMotionPlan.CAMPAIGN_VERSION)))
  CatalogueVisualReview.requireCompatible(a.copy(headline="Branded Black Chef Coats",format="photo"))
 }
 @Test fun plainGarmentDoesNotInventPersonalisationScope() {
  val r=row("Chef Coats");val a=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(r,historicalReplay=true),r,AmaraCreativeDirector.Channel.TIKTOK,0,motionVersion=AmaraMotionPlan.VERSION)
  assertEquals("Share sizes and quantity.",a.motion!!.question)
  assertTrue(a.motion!!.selectionReason.contains("Catalogue examples"))
 }
 @Test fun capturedV6AdRoundTripsAndRegeneratesWithoutChangingSavedSemantics() {
  val captured=JSONObject(javaClass.getResourceAsStream("/artwork/v6-chef-coats.json")!!.bufferedReader().use{it.readText()})
  val old=AmaraAdSpec.fromJson(captured)
  assertTrue(captured.getJSONObject("motion").similar(old.toJson().getJSONObject("motion")))
  assertEquals(captured.getString("headline"),old.headline)
  val r=row();val replay=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(r,historicalReplay=true),r,AmaraCreativeDirector.Channel.TIKTOK,-1477532374,AmaraMotionPlan.CAMPAIGN_VERSION)
  assertEquals(old,replay)
  assertEquals("kinetic",replay.motion!!.direction);assertEquals("A name. A mark. Your business.",replay.motion!!.hook)
  val oldContent=TikTokProductContent.from(r,creativeVariant=9,motionVersion=AmaraMotionPlan.CAMPAIGN_VERSION)!!
  assertEquals(oldContent,TikTokProductContent.from(r,creativeVariant=9,motionVersion=AmaraAdSpec.fromJson(oldContent.ad.toJson()).motion!!.version))
  assertNotEquals(oldContent.fingerprint,TikTokProductContent.from(r,creativeVariant=9,motionVersion=AmaraMotionPlan.VERSION)!!.fingerprint)
 }
 @Test fun bothV6AndV7StoryPayloadsPreserveSourceIdentityAndSaveTheirOwnPlacement() {
  for(v in AmaraMotionPlan.CAMPAIGN_VERSIONS) {
   val content=TikTokProductContent.from(row(),headline=if(v==AmaraMotionPlan.CONVERSION_VERSION) "Branded Chef Coats" else null,creativeVariant=4,motionVersion=v)!!
   val p=JSONObject().put("caption",content.caption).put("listing_id","service:154").put("creative_variant",4)
    .put("product_fingerprint",content.fingerprint).put("ad",content.ad.toJson())
   val story=TikTokStoryWork.from("feed",p)!!.payload
   assertTrue(p.getJSONObject("ad").similar(story.getJSONObject("ad")))
   assertEquals(content.fingerprint,story.getString("product_fingerprint"))
   assertEquals("story",AmaraAdSpec.fromJson(story.getJSONObject("story_ad")).motion!!.placement)
   assertEquals(v,AmaraAdSpec.fromJson(story.getJSONObject("story_ad")).motion!!.version)
  }
 }
}
