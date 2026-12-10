package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class WhatsAppStatusPickerTest {
    private fun captured(): TikTokSoundSelection.Frame {
        val doc=javaClass.getResourceAsStream("/whatsapp/oppo/status-picker-filtered.xml")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val window=doc.documentElement.getAttribute("window_id").toInt()
        val rows=doc.getElementsByTagName("node")
        val nodes=(0 until rows.length).map { i ->
            val e=rows.item(i) as Element;val b=e.getAttribute("bounds").split(',').map(String::toInt)
            TikTokSoundSelection.Node(e.getAttribute("path"),e.getAttribute("parent"),e.getAttribute("package"),window,
                e.getAttribute("id"),e.getAttribute("class"),e.getAttribute("text"),e.getAttribute("description"),
                TikTokSoundSelection.Bounds(b[0],b[1],b[2],b[3]),clickable=e.getAttribute("clickable")=="true",
                editable=e.getAttribute("editable")=="true")
        }
        return TikTokSoundSelection.Frame("com.whatsapp",window,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    @Test fun realFilteredPickerOnlyExposesItsRecipientSearchForClearing() {
        val f=captured();assertTrue(WhatsAppStatusPicker.permitted(f))
        val field=WhatsAppStatusPicker.filter(f)!!
        assertEquals("com.whatsapp:id/search_src_text",field.id)
        assertEquals("Example Group",field.text)
        assertFalse(field.id.endsWith("caption"))
    }
    @Test fun draftsMultipleEditorsForeignWindowsAndWrongLayoutCannotClear() {
        val f=captured();val field=WhatsAppStatusPicker.filter(f)!!
        assertFalse(WhatsAppStatusPicker.permitted(f.copy(packageName="other.app")))
        for(change in listOf<(TikTokSoundSelection.Node)->TikTokSoundSelection.Node>(
            {it.copy(id="com.whatsapp:id/caption")},{it.copy(id="com.whatsapp:id/entry")},
            {it.copy(windowId=it.windowId+1)},{it.copy(enabled=false)},
            {it.copy(description="Message")},{it.copy(bounds=it.bounds.copy(top=500,bottom=600))}))
            assertFalse(WhatsAppStatusPicker.permitted(f.copy(nodes=f.nodes.map { if(it.path==field.path) change(it) else it })))
        assertFalse(WhatsAppStatusPicker.permitted(f.copy(nodes=f.nodes+field.copy(path="other"))))
        assertFalse(WhatsAppStatusPicker.permitted(f.copy(nodes=f.nodes.filterNot { it.id.endsWith("contact_picker_layout") })))
    }
    @Test fun noEditorPickerNeedsNoTextMutationAndStillHasToBeTheKnownPicker() {
        val f=captured();val noField=f.copy(nodes=f.nodes.filterNot { it.editable })
        assertTrue(WhatsAppStatusPicker.permitted(noField));assertNull(WhatsAppStatusPicker.filter(noField))
    }
    @Test fun oneAcceptedClearRequiresFreshEmptyReadback() = runBlocking {
        var text="Example Group";var pending=false;var writes=0
        assertTrue(WhatsAppStatusPicker.clear({text},{writes++;pending=true;true},{if(pending) text=""}))
        assertEquals(1,writes)
        var staleWrites=0
        assertFalse(WhatsAppStatusPicker.clear({"Example Group"},{staleWrites++;true},{}))
        assertEquals(1,staleWrites)
    }
    @Test fun unavailableOrAlreadyEmptyFilterNeverWrites() = runBlocking {
        var writes=0
        assertFalse(WhatsAppStatusPicker.clear({null},{writes++;true},{}))
        assertTrue(WhatsAppStatusPicker.clear({""},{writes++;true},{}))
        assertEquals(0,writes)
    }
    @Test fun freshEmptyReadbackMustRemainInTheSameWhatsAppFilter() {
        val f=captured();val field=WhatsAppStatusPicker.filter(f)!!
        val empty=f.copy(nodes=f.nodes.map { if(it.path==field.path) it.copy(text="") else it })
        assertTrue(WhatsAppStatusPicker.sameFilter(f,empty))
        assertFalse(WhatsAppStatusPicker.sameFilter(f,empty.copy(windowId=f.windowId+1)))
        assertFalse(WhatsAppStatusPicker.sameFilter(f,empty.copy(bounds=f.bounds.copy(bottom=1500))))
        assertFalse(WhatsAppStatusPicker.sameFilter(f,empty.copy(nodes=empty.nodes.map {
            if(it.path==field.path) it.copy(path="different") else it })))
    }
}
