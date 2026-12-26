package co.sanaa.agent.actions

import org.junit.Assert.*
import kotlinx.coroutines.runBlocking
import co.sanaa.agent.actions.WhatsAppAttachmentPicker.Surface
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class WhatsAppAttachmentPickerTest {
    private val target="Synthetic Community Neighborhood"
    private fun captured(): TikTokSoundSelection.Frame {
        val doc=javaClass.getResourceAsStream("/whatsapp/oppo/selected-group-picker.xml")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
        val rows=doc.getElementsByTagName("node")
        val nodes=(0 until rows.length).map { i ->
            val e=rows.item(i) as Element
            val b=e.getAttribute("bounds").split(',').map(String::toInt)
            TikTokSoundSelection.Node(e.getAttribute("path"),e.getAttribute("parent"),"com.whatsapp",1,
                e.getAttribute("id"),e.getAttribute("class"),e.getAttribute("text"),e.getAttribute("description"),
                TikTokSoundSelection.Bounds(b[0],b[1],b[2],b[3]),
                clickable=e.getAttribute("clickable")=="true",editable=e.getAttribute("editable")=="true")
        }
        return TikTokSoundSelection.Frame("com.whatsapp",1,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    @Test fun aCollapsedImportCanReopenOnlyOnceBeforeRecipientLookup() = runBlocking {
        var opens=0
        var tick=0
        assertTrue(WhatsAppAttachmentPicker.awaitImport({true},
            { if (tick >= 14) Surface.PICKER else Surface.EMPTY_ORIGINAL_CHAT },
            { opens++; true }, { tick++ }))
        assertEquals(1,opens)
        opens=0
        assertFalse(WhatsAppAttachmentPicker.awaitImport({true},{Surface.EMPTY_ORIGINAL_CHAT},{opens++;true},{}))
        assertEquals(1,opens)
    }
    @Test fun aBriefPickerFollowedByTheOriginalEmptyChatIsNotReady() = runBlocking {
        var tick=0
        var reopened=0
        assertTrue(WhatsAppAttachmentPicker.awaitImport({true},
            { if (tick in 7..14) Surface.EMPTY_ORIGINAL_CHAT else Surface.PICKER },
            { reopened++; true }, { tick++ }))
        assertEquals(1,reopened)
        assertTrue(tick >= 22)
    }
    @Test fun noReopenFromUnboundWindowOwnerTakeoverOrExistingPicker() = runBlocking {
        for (state in Surface.values().filterNot { it==Surface.EMPTY_ORIGINAL_CHAT }) {
            val result=WhatsAppAttachmentPicker.awaitImport({true},{state},{error("reopened")},{})
            assertEquals(state==Surface.PICKER,result)
        }
        var allowed=true
        assertFalse(WhatsAppAttachmentPicker.awaitImport({allowed},{Surface.EMPTY_ORIGINAL_CHAT},
            {error("owner takeover")},{allowed=false}))
    }
    @Test fun shortenedPickerRowUsesItsFullAccessibleNameAndSelectedRecipient() {
        val frame=captured()
        assertTrue(frame.nodes.single { it.id.endsWith("/contactpicker_row_name") }.text.endsWith("…"))
        assertNotNull(WhatsAppAttachmentPicker.selected(frame,target))
        assertNull(WhatsAppAttachmentPicker.selected(frame,"Another group"))
    }
    @Test fun truncatedTextAloneAndDifferentSelectedRecipientsNeverAuthorizePickerAdvance() {
        val frame=captured()
        fun change(id:String,text:String?=null,description:String?=null)=frame.copy(nodes=frame.nodes.map {
            if(it.id.endsWith("/$id")) it.copy(text=text ?: it.text,description=description ?: it.description) else it })
        assertNull(WhatsAppAttachmentPicker.selected(change("contactpicker_row_name",description=""),target))
        assertNull(WhatsAppAttachmentPicker.selected(change("recipients",text="$target, Another group"),target))
        assertNull(WhatsAppAttachmentPicker.selected(change("search_src_text",text="Another group"),target))
    }
    @Test fun duplicateExactRowsAndMultipleSelectedRecipientFieldsAreRefused() {
        val frame=captured()
        for(id in listOf("contactpicker_row_name","recipients","send")) {
            val node=frame.nodes.single { it.id.endsWith("/$id") }
            val extra=node.copy(path=node.path+"-duplicate")
            assertNull(id,WhatsAppAttachmentPicker.selected(frame.copy(nodes=frame.nodes+extra),target))
        }
    }
    @Test fun foreignDisabledOffscreenOrUnboundSendCannotBeClicked() {
        val frame=captured();val send=WhatsAppAttachmentPicker.selected(frame,target)!!
        val mutations=listOf(send.copy(enabled=false),send.copy(clickable=false),send.copy(visible=false),
            send.copy(packageName="other.app"),send.copy(windowId=2),
            send.copy(bounds=TikTokSoundSelection.Bounds(594,1700,702,1808)),
            send.copy(parent="other",path="other/0"))
        for(changed in mutations) assertNull(WhatsAppAttachmentPicker.selected(frame.copy(nodes=frame.nodes.map {
            if(it.path==send.path) changed else it }),target))
        assertNull(WhatsAppAttachmentPicker.selected(frame.copy(packageName="other.app"),target))
    }
    @Test fun staleSearchAndMissingSelectedSummaryOrPickerLayoutCannotAdvance() {
        val frame=captured()
        for(id in listOf("recipients","contact_picker_layout","search_src_text"))
            assertNull(id,WhatsAppAttachmentPicker.selected(frame.copy(nodes=frame.nodes.filterNot {it.id.endsWith("/$id")}),target))
    }
}
