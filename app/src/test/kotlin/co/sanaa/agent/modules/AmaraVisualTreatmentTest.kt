package co.sanaa.agent.modules
import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class AmaraVisualTreatmentTest {
 private fun listing(title:String)=SokoListing("207",title,"Blue ink.",35000,"Office",1,0,2,
  "https://soko24.co/stamp.jpg",JSONObject().put("slug","stamp"))
 @Test fun mediaChoiceUsesOfferingEvidenceAndDestination() {
  val item=listing("Self-Inking Stamp - ORIGINAL - Blue Ink")
  val basic=AmaraAdSpec.from(item)
  assertEquals("detail-focus",AmaraVisualTreatment.choose(basic,item).direction)
  assertEquals("editorial-cuts",AmaraVisualTreatment.choose(basic.copy(gallery=basic.gallery+"https://soko24.co/stamp2.jpg"),item).direction)
  assertEquals("kinetic",AmaraVisualTreatment.choose(basic.copy(gallery=emptyList()),item).direction)
  assertEquals("kinetic",AmaraVisualTreatment.choose(basic.copy(offeringType="SERVICE"),item).direction)
  assertEquals("kinetic",AmaraVisualTreatment.choose(basic,listing("Bulk SMS Subscription")).direction)
  for(channel in AmaraCreativeDirector.Channel.entries) {
   val ad=AmaraCreativeDirector.forChannel(basic,item,channel,1,motionVersion=AmaraMotionPlan.VERSION)
   if(channel in setOf(AmaraCreativeDirector.Channel.WHATSAPP_GROUP,AmaraCreativeDirector.Channel.X_POST)) {
    assertEquals("photo",ad.format);assertEquals("square",ad.aspect);assertNull(ad.motion)
   } else {
    assertEquals("video",ad.format);assertEquals("detail-focus",ad.motion!!.direction)
    assertEquals(AmaraMotionPlan.VERSION,ad.motion.version)
   }
  }
 }
 @Test fun v4SavedBriefAndCaptionReconstructWithoutTheNewTreatment() {
  val item=listing("Self-Inking Stamp - ORIGINAL - Blue Ink")
  val old=TikTokProductContent.from(item,creativeVariant=0,motionVersion=AmaraMotionPlan.POLISHED_VERSION)!!
  val decoded=AmaraAdSpec.fromJson(old.ad.toJson())
  val replay=TikTokProductContent.from(item,creativeVariant=0,motionVersion=decoded.motion!!.version)!!
  assertEquals(old.fingerprint,replay.fingerprint);assertEquals(old.caption,replay.caption)
  val fresh=TikTokProductContent.from(item,creativeVariant=0,motionVersion=AmaraMotionPlan.VERSION)!!
  assertNotEquals(old.fingerprint,fresh.fingerprint)
  assertEquals(old.caption,fresh.caption)
 }
}
