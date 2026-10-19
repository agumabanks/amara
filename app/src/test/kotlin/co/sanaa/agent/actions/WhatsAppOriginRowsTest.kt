package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class WhatsAppOriginRowsTest {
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
 @Test fun quotedTextButtonsAndImageLabelsAreNotIncomingBodies() {
  for(id in listOf("quoted_text","template_button_text","entry","image"))
   assertEquals("",WhatsAppOriginRows.body("com.whatsapp:id/$id","😍","😍"))
  for(label in listOf("Enlarge photo","Photo 😍","Video 2",""))
   assertEquals("",WhatsAppOriginRows.body("com.whatsapp:id/media_container",null,label))
 }
}
