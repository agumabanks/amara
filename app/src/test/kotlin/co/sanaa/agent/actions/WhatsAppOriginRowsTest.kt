package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class WhatsAppOriginRowsTest {
 @org.junit.Test fun unicodeMessageSpacingMatchesWithoutLosingWordsOrNumbers() {
  org.junit.Assert.assertTrue(WhatsAppOriginText.matches("Price\u00a0UGX\u202f65,000", "Price UGX 65,000"))
  org.junit.Assert.assertFalse(WhatsAppOriginText.matches("Price\u00a0UGX 650,000", "Price UGX 65,000"))
  org.junit.Assert.assertFalse(WhatsAppOriginText.matches("Price UGX 65,000 extra", "Price UGX 65,000"))
 }
 @Test fun capturedOppoBodyFieldsExcludeQuotedTextAndControls() {
  val doc=javaClass.getResourceAsStream("/whatsapp/oppo/origin-body-fields.xml")!!.use {
   javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
  }
  val nodes=doc.getElementsByTagName("node")
  val bodies=(0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element }.map {
   WhatsAppOriginRows.body(it.getAttribute("resource-id"),it.getAttribute("text"),it.getAttribute("content-desc"))
  }.filter { it.isNotBlank() }
  assertEquals(listOf("😍","Updated reference details"), bodies)
 }
 @Test fun oppoReactionDescriptionIsRecognizedExactly() {
  val body=WhatsAppOriginRows.body("com.whatsapp:id/media_container",null,"😍")
  assertTrue(WhatsAppOriginText.matches(body,"😍"))
  assertFalse(WhatsAppOriginText.matches(body,"❤️"))
 }
 @Test fun templateBodyRequiresFullCaptionAndSameRowMedia() {
  val body=WhatsAppOriginRows.body("com.whatsapp:id/bottom_message","Updated reference details",null)
  assertTrue(WhatsAppOriginText.matchesMediaCaption(body,"📷 Updated reference details",true))
  assertFalse(WhatsAppOriginText.matchesMediaCaption(body,"📷 Updated reference details",false))
  assertFalse(WhatsAppOriginText.matchesMediaCaption(body,"📷 Updated reference details and more",true))
 }
 @Test fun oppoImageAndAlbumCaptionsRequireTheirOwnMediaMessageRow() {
  for (row in WhatsAppOriginRows.mediaRows) {
   val ancestors=listOf("com.whatsapp:id/text_and_date", "com.whatsapp:id/main_layout", row, "android:id/list")
   assertTrue(WhatsAppOriginRows.captionAllowed(ancestors))
   val body=WhatsAppOriginRows.body("com.whatsapp:id/caption", "Updated reference details", null,
    captionInMediaRow=WhatsAppOriginRows.captionAllowed(ancestors))
   assertTrue(WhatsAppOriginText.matchesMediaCaption(body,"📷 Updated reference details",true))
   assertFalse(WhatsAppOriginText.matchesMediaCaption(body,"📷 Different reference details",true))
  }
  assertFalse(WhatsAppOriginRows.captionAllowed(listOf("com.whatsapp:id/quoted_text", "com.whatsapp:id/conversation_row_image")))
  assertFalse(WhatsAppOriginRows.captionAllowed(listOf("com.whatsapp:id/text_and_date", "android:id/list")))
  assertEquals("",WhatsAppOriginRows.body("com.whatsapp:id/caption","Quoted caption",null))
 }
 @Test fun quotedTextButtonsAndImageLabelsAreNotIncomingBodies() {
  for(id in listOf("quoted_text","template_button_text","entry","image"))
   assertEquals("",WhatsAppOriginRows.body("com.whatsapp:id/$id","😍","😍"))
  for(label in listOf("Enlarge photo","Photo 😍","Video 2",""))
   assertEquals("",WhatsAppOriginRows.body("com.whatsapp:id/media_container",null,label))
 }

 @Test fun onlyTrailingReadMoreSpanMayExpand() {
  val text="Sample… Read more"
  assertTrue(WhatsAppOriginRows.expansionRange(text,8,text.length))
  assertFalse(WhatsAppOriginRows.expansionRange(text,0,text.length))
  assertFalse(WhatsAppOriginRows.expansionRange(text+" here",8,text.length))
  assertFalse(WhatsAppOriginRows.expansionRange("Sample: Read more",8,text.length))
  assertFalse(WhatsAppOriginRows.expansionRange(text,-1,text.length))
 }
}
