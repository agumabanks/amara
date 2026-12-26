package co.sanaa.agent.core.work
import org.junit.Assert.*
import org.junit.Test
class TikTokActiveProfilePolicyTest {
 @Test fun ownerStopFeatureDisableActivityAndShopChangesPreventAdoption() {
  assertTrue(TikTokActiveProfilePolicy.canObserve(true,true,false,"1:2","1:2"))
  assertFalse(TikTokActiveProfilePolicy.canObserve(false,true,false,"1:2","1:2"))
  assertFalse(TikTokActiveProfilePolicy.canObserve(true,false,false,"1:2","1:2"))
  assertFalse(TikTokActiveProfilePolicy.canObserve(true,true,true,"1:2","1:2"))
  assertFalse(TikTokActiveProfilePolicy.canObserve(true,true,false,"1:3","1:2"))
  assertFalse(TikTokActiveProfilePolicy.canObserve(true,true,false,"",""))
 }
 @Test fun impossibleConfirmationDoesNotRelaunchTikTok() = kotlinx.coroutines.runBlocking {
  for (first in listOf("", "Display name")) {
   assertEquals("", TikTokActiveProfilePolicy.confirm(first, { true }) { error("Invalid first read") })
  }
  var allowed = true
  assertEquals("", TikTokActiveProfilePolicy.confirm("@shop", { allowed.also { allowed = false } }) {
   error("Owner took over")
  })
  assertEquals("", TikTokActiveProfilePolicy.confirm("@shop", { true }) { "@changed" })
  assertEquals("@Shop", TikTokActiveProfilePolicy.confirm("@shop", { true }) { "@Shop" })
 }

 @Test fun changingOrUnreadableProfileCannotChooseDestination() {
  assertTrue(TikTokActiveProfilePolicy.sameProfile("@shop.owner","@Shop.Owner"))
  assertFalse(TikTokActiveProfilePolicy.sameProfile("@shop.owner","@other.owner"))
  assertFalse(TikTokActiveProfilePolicy.sameProfile("",""))
  assertFalse(TikTokActiveProfilePolicy.sameProfile("Display Name","Display Name"))
 }
 @Test fun existingTransactionsContentAndDailySlotsNeverMove() {
  assertTrue(TikTokActiveProfilePolicy.mayBindNewWork(false,false,false))
  for(mask in 1..7)assertFalse(TikTokActiveProfilePolicy.mayBindNewWork(mask and 1!=0,mask and 2!=0,mask and 4!=0))
 }
 @Test fun unknownLegacyProfileDoesNotAllowContentReplay() {
  assertTrue(TikTokActiveProfilePolicy.legacyReceiptBlocks("tiktok","same","same",true))
  assertFalse(TikTokActiveProfilePolicy.legacyReceiptBlocks("@known","same","same",true))
  assertFalse(TikTokActiveProfilePolicy.legacyReceiptBlocks("tiktok","old","new",true))
  assertFalse(TikTokActiveProfilePolicy.legacyReceiptBlocks("tiktok","same","same",false))
 }
 @Test fun storyLegacySuppressionCannotBeLostWhenNewReceiptsUseProfileTargets() {
  assertTrue(TikTokActiveProfilePolicy.legacyReceiptBlocks("tiktok-story","same","same",true,"tiktok-story"))
  assertFalse(TikTokActiveProfilePolicy.legacyReceiptBlocks("@other","same","same",true,"tiktok-story"))
  assertFalse(TikTokActiveProfilePolicy.legacyReceiptBlocks("tiktok-story","old","new",true,"tiktok-story"))
 }

}
