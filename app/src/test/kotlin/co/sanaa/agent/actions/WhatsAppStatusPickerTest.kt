package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class WhatsAppStatusPickerTest {
    private fun selectedStatus():TikTokSoundSelection.Frame {
        val f=captured();val layout=f.nodes.single {it.id.endsWith("/contact_picker_layout")}
        val nodes=f.nodes.filterNot {it.id.endsWith("/contactpicker_row_name") || it.id.endsWith("/recipients") || it.id.endsWith("/send")}
            .map {if(it.editable)it.copy(text="") else it}
        fun node(suffix:String,text:String,b: TikTokSoundSelection.Bounds,clickable:Boolean=false,desc:String="")=
            TikTokSoundSelection.Node(layout.path+"/"+suffix,layout.path,"com.whatsapp",f.windowId,"com.whatsapp:id/$suffix",
                "android.widget.TextView",text,desc,b,clickable=clickable)
        return f.copy(nodes=nodes+listOf(
            node("contactpicker_row_name","My status",TikTokSoundSelection.Bounds(100,240,400,290)),
            node("recipients","My status",TikTokSoundSelection.Bounds(30,900,550,960)),
            node("send","",TikTokSoundSelection.Bounds(590,890,700,990),true,"Send")))
    }
    @Test fun latePickerWaitsWithoutRelaunchAndNeverCrossesApps() = runBlocking {
        val frame=selectedStatus()
        var waits=0
        assertEquals(frame,WhatsAppStatusPicker.awaitPicker({ if(waits<4) null else frame },{true}) { waits++ })
        assertEquals(4,waits)
        assertNull(WhatsAppStatusPicker.awaitPicker({frame.copy(packageName="foreign")},{true}) { fail() })
        assertNull(WhatsAppStatusPicker.awaitPicker({fail();null},{false}) { fail() })
        waits=0
        assertNull(WhatsAppStatusPicker.awaitPicker({null},{true}) { waits++ })
        assertEquals(16,waits)
    }

    @Test fun incompletePickerWaitsWithoutTogglingOrSwitchingWindows() = runBlocking {
        val ready=selectedStatus()
        val loading=ready.copy(nodes=ready.nodes.filterNot { it.id.endsWith("/send") })
        var waits=0
        assertTrue(WhatsAppStatusPicker.ensureSelected({ when(waits) { 0->loading;1->null;else->ready } },
            { fail();false },{ waits++ }))
        assertFalse(WhatsAppStatusPicker.ensureSelected({ready},{fail();false},{fail()},window=ready.windowId+1))
        assertFalse(WhatsAppStatusPicker.ensureSelected({ready},{fail();false},{fail()},allowed={false}))
        val other=loading.copy(nodes=loading.nodes.map { if(it.id.endsWith("/recipients")) it.copy(text="Other") else it })
        assertFalse(WhatsAppStatusPicker.ensureSelected({other},{fail();false},{fail()}))
    }

    @Test fun additionalAudienceIsNotToggledOrAccepted() = runBlocking {
        val base = selectedStatus()
        val frame = base.copy(nodes = base.nodes.map {
            if (it.id.endsWith("/recipients")) it.copy(text = "Status (4 excluded) +      ") else it
        })
        assertTrue(WhatsAppStatusPicker.extraAudience(frame))
        assertNull(WhatsAppStatusPicker.selected(frame))
        assertFalse(WhatsAppStatusPicker.ensureSelected({ frame }, { fail("unexpected tap"); true }, {}))
    }

    @Test fun conflictingSummaryBlocksBeforeSelectionEvenWhenDisabled() = runBlocking {
        val frame = selectedStatus()
        val summary = frame.nodes.single { it.id.endsWith("/recipients") }
        val mixed = frame.copy(nodes = frame.nodes + summary.copy(path = "other", enabled = false, text = "Another chat"))
        assertTrue(WhatsAppStatusPicker.audienceConflict(mixed))
        assertNull(WhatsAppStatusPicker.selected(mixed))
        assertFalse(WhatsAppStatusPicker.ensureSelected({ mixed }, { fail(); false }, { fail() }))
        assertFalse(WhatsAppStatusPicker.audienceConflict(captured("status-selected-privacy.xml")))
    }

    @Test fun selectedStatusIsReusedWithoutTogglingItOff() = runBlocking {
        assertTrue(WhatsAppStatusPicker.ensureSelected({ selectedStatus() },
            { fail("Already selected recipient must not be toggled"); false }, {}))
    }
    @Test fun delayedSelectionIsReadBackAfterOneTap() = runBlocking {
        val selected = selectedStatus()
        val unselected = selected.copy(nodes = selected.nodes.filterNot { it.id.endsWith("/recipients") })
        var samples = 0
        var taps = 0
        assertTrue(WhatsAppStatusPicker.ensureSelected(
            { if (samples < 4) unselected else selected }, { taps++; true }, { samples++ }))
        assertEquals(1, taps)
        assertEquals(4, samples)
    }
    @Test fun acknowledgedTapWithoutSelectionProofTimesOutWithoutAnotherToggle() = runBlocking {
        val selected = selectedStatus()
        val unselected = selected.copy(nodes = selected.nodes.filterNot { it.id.endsWith("/recipients") })
        var taps = 0
        var waits = 0
        assertFalse(WhatsAppStatusPicker.ensureSelected({ unselected }, { taps++; true }, { waits++ }))
        assertEquals(1, taps)
        assertEquals(30, waits)
        assertFalse(WhatsAppStatusPicker.ensureSelected({ null },
            { fail("No recipient action without a picker"); false }, {}))
    }

    @Test fun selectedStatusNeedsAnExactSingleRecipientSummaryAndBoundSend() {
        val f=selectedStatus();assertNotNull(WhatsAppStatusPicker.selected(f))
        for(id in listOf("recipients","contactpicker_row_name","send"))assertNull(WhatsAppStatusPicker.selected(
            f.copy(nodes=f.nodes.filterNot {it.id.endsWith("/$id")})))
    }
    @Test fun mixedRecipientsSearchFiltersAndDuplicateSendControlsCannotAdvanceStatus() {
        val f=selectedStatus()
        assertNull(WhatsAppStatusPicker.selected(f.copy(nodes=f.nodes.map {if(it.id.endsWith("/recipients"))it.copy(text="My status, Other chat") else it})))
        assertNull(WhatsAppStatusPicker.selected(f.copy(nodes=f.nodes.map {if(it.editable)it.copy(text="Group") else it})))
        val send=f.nodes.single {it.id.endsWith("/send")}
        assertNull(WhatsAppStatusPicker.selected(f.copy(nodes=f.nodes+send.copy(path=send.path+"-duplicate"))))
        assertNull(WhatsAppStatusPicker.selected(f.copy(nodes=f.nodes.map {if(it.path==send.path)it.copy(packageName="other.app") else it})))
    }
    @Test fun capturedPrivacyExclusionsRemainOneStatusRecipient() {
        val f=captured("status-selected-privacy.xml")
        assertTrue(WhatsAppStatusPicker.permitted(f))
        assertNotNull(WhatsAppStatusPicker.selected(f))
        for(label in listOf("Status (25 excluded), Other chat","Status, Other chat","Status (all contacts)","Status (25 excluded) Other chat"))
            assertNull(WhatsAppStatusPicker.selected(f.copy(nodes=f.nodes.map {
                if(it.id.endsWith("/recipients")) it.copy(text=label) else it})))
        val recipients=f.nodes.single {it.id.endsWith("/recipients")}
        assertNull(WhatsAppStatusPicker.selected(f.copy(nodes=f.nodes+recipients.copy(path=recipients.path+"/duplicate"))))
    }
    private fun captured(name:String="status-picker-filtered.xml"): TikTokSoundSelection.Frame {
        val doc=javaClass.getResourceAsStream("/whatsapp/oppo/$name")!!.use {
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
