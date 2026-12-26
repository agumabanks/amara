package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class WhatsAppMediaOriginTest {
 @Test fun captionTransportPrefixRequiresMediaInTheSameMessageRow() {
  assertTrue(WhatsAppOriginText.matchesMediaCaption("Please match this design","📷 Please match this design",true))
  assertFalse(WhatsAppOriginText.matchesMediaCaption("Please match this design","📷 Please match this design",false))
  assertFalse(WhatsAppOriginText.matchesMediaCaption("Old design","📷 New design",true))
  assertFalse(WhatsAppOriginText.matchesMediaCaption("Design","📷 ",true))
  assertTrue(WhatsAppOriginText.matchesMediaCaption("📷 Design","📷 Design",false))
 }
 @Test fun collapsedPhotoCaptionNeedsExpansionAndSameRowMediaProof() {
  val prefix = "Desperation pushes away what you want most. Whether it is love, money, or power, learn to be patient"
  val full = "$prefix, confident, and focused on improving yourself."
  val collapsed = "$prefix… Read more"
  assertTrue(WhatsAppOriginText.expandableMediaPrefix(collapsed, "📷 $full", true))
  assertTrue(WhatsAppOriginText.expandableMediaPrefix(collapsed, "📹 $full", true))
  assertFalse(WhatsAppOriginText.expandableMediaPrefix(collapsed, "📷 $full", false))
  assertFalse(WhatsAppOriginText.expandableMediaPrefix(collapsed, "📷 Different message", true))
  assertFalse(WhatsAppOriginText.matchesMediaCaption(collapsed, "📷 $full", true))
  assertTrue(WhatsAppOriginText.matchesMediaCaption(full, "📷 $full", true))
 }
}
