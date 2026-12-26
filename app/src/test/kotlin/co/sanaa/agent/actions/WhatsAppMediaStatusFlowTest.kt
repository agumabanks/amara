package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class WhatsAppMediaStatusFlowTest {
    @Test fun provenStatusPreviewWithoutFinalTapDoesNotCreateAnUncertainSend() = runBlocking {
        var advanced = false
        assertFalse(WhatsAppMediaStatusFlow.publish(
            preview = { if (advanced) WhatsAppMediaStatusFlow.Preview.READY else WhatsAppMediaStatusFlow.Preview.WAITING },
            advance = { advanced = true; true },
            sendFinal = { false },
            settle = {},
            previewProvesNoDispatch = true,
        ))
        assertTrue(advanced)
    }

    @Test fun groupMissingRootWaitsAndOnlyTheExactMountedRecipientCanSend() = runBlocking {
        var reads=0;var sends=0
        val bound=captured().let {f ->f.copy(nodes=f.nodes.map {if(it.text.startsWith("Status ("))it.copy(text="Example Group") else it})}
        assertTrue(WhatsAppMediaStatusFlow.publish(
            {WhatsAppMediaStatusFlow.recipientPreview(if(reads<4)null else bound,"Example Group",true)},
            {fail("No picker click without picker proof");false},{sends++;true},{reads++}))
        assertEquals(4,reads);assertEquals(1,sends)
        assertEquals(WhatsAppMediaStatusFlow.Preview.BLOCKED,WhatsAppMediaStatusFlow.recipientPreview(bound,"Other Group",true))
        assertEquals(WhatsAppMediaStatusFlow.Preview.BLOCKED,WhatsAppMediaStatusFlow.recipientPreview(null,"Example Group",false))
        assertEquals(WhatsAppMediaStatusFlow.Preview.BLOCKED,WhatsAppMediaStatusFlow.recipientPreview(bound.copy(packageName="other.app"),"Example Group",true))
    }
    @Test fun groupPreviewCanMountInStagesButCannotSendToAnotherAudience() = runBlocking {
        val frame=captured().let { f -> f.copy(nodes=f.nodes.map {
            if(it.text.startsWith("Status (")) it.copy(text="Group A") else it }) }
        val pending=frame.copy(nodes=frame.nodes.filterNot { it.id.endsWith("/send") })
        assertEquals(WhatsAppMediaStatusFlow.Preview.SETTLING,WhatsAppMediaStatusFlow.recipientPreview(pending,"Group A",true))
        assertEquals(WhatsAppMediaStatusFlow.Preview.BLOCKED,WhatsAppMediaStatusFlow.recipientPreview(pending,"Group B",true))
        var reads=0
        var sends=0
        assertTrue(WhatsAppMediaStatusFlow.publish({
            WhatsAppMediaStatusFlow.recipientPreview(if(reads<3)pending else frame,"Group A",true)
        },{fail();false},{sends++;true},{reads++}))
        assertEquals(1,sends)
        assertEquals(3,reads)
    }

    @Test fun groupMissingRootCannotAdvanceOrSendAndTimesOutBoundedly() = runBlocking {
        var reads=0
        assertFalse(WhatsAppMediaStatusFlow.publish({WhatsAppMediaStatusFlow.recipientPreview(null,"Example Group",true)},
            {fail("No picker");false},{fail("No send");false},{reads++}))
        assertEquals(40,reads)
    }
    @Test fun missingWindowBetweenPickerAndPreviewWaitsThenSendsOnce() = runBlocking {
        var samples = 0; var advances = 0; var sends = 0
        val ready = captured()
        assertTrue(WhatsAppMediaStatusFlow.publish(
            { if (samples == 0) WhatsAppMediaStatusFlow.Preview.WAITING else
                WhatsAppMediaStatusFlow.preview(if (samples < 5) null else ready, true) },
            { advances++; true }, { sends++; true }, { samples++ }))
        assertEquals(1, advances); assertEquals(1, sends); assertEquals(5, samples)
    }

    @Test fun absentWindowCannotSendAndForeignWindowOrOwnerStopEndsWaiting() = runBlocking {
        var waits = 0
        assertFalse(WhatsAppMediaStatusFlow.publish({ WhatsAppMediaStatusFlow.preview(null, true) },
            { fail("No unbound picker tap"); false }, { fail("No unbound send"); false }, { waits++ }))
        assertEquals(40, waits)
        assertEquals(WhatsAppMediaStatusFlow.Preview.BLOCKED, WhatsAppMediaStatusFlow.preview(null, false))
        assertEquals(WhatsAppMediaStatusFlow.Preview.BLOCKED,
            WhatsAppMediaStatusFlow.preview(captured().copy(packageName = "another.app"), true))
        val wrongRecipient = captured().let { frame -> frame.copy(nodes = frame.nodes.map {
            if (it.text.startsWith("Status (")) it.copy(text = "Private recipient") else it
        }) }
        assertEquals(WhatsAppMediaStatusFlow.Preview.BLOCKED, WhatsAppMediaStatusFlow.preview(wrongRecipient, true))
    }
    private fun captured(): TikTokSoundSelection.Frame {
        val doc = javaClass.getResourceAsStream("/whatsapp/oppo/status-media-preview.xml")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val window = doc.documentElement.getAttribute("window_id").toInt()
        val rows = doc.getElementsByTagName("node")
        val nodes = (0 until rows.length).map { i ->
            val e = rows.item(i) as Element
            val b = e.getAttribute("bounds").split(',').map(String::toInt)
            TikTokSoundSelection.Node(e.getAttribute("path"), e.getAttribute("parent"),
                e.getAttribute("package"), window, e.getAttribute("id"), e.getAttribute("class"),
                e.getAttribute("text"), e.getAttribute("description"),
                TikTokSoundSelection.Bounds(b[0], b[1], b[2], b[3]),
                clickable = e.getAttribute("clickable") == "true", editable = e.getAttribute("editable") == "true")
        }
        return TikTokSoundSelection.Frame("com.whatsapp", window, TikTokSoundSelection.Bounds(0, 0, 720, 1600), nodes)
    }

    @Test fun partiallyMountedStatusCannotSendUntilTheAudienceAndSendControlAreReady() = runBlocking {
        val ready=captured()
        val mounting=ready.copy(nodes=ready.nodes.filterNot { it.id=="com.whatsapp:id/send" })
        val empty=mounting.copy(nodes=mounting.nodes.filterNot { it.text.startsWith("Status (") })
        val other=mounting.copy(nodes=mounting.nodes.map { if(it.text.startsWith("Status (")) it.copy(text="Other") else it })
        assertEquals(WhatsAppMediaStatusFlow.Preview.BLOCKED,WhatsAppMediaStatusFlow.preview(other,true))
        val frames=listOf(empty,mounting,ready)
        var reads=0; var sends=0
        assertTrue(WhatsAppMediaStatusFlow.publish({WhatsAppMediaStatusFlow.preview(frames[reads++],true)},
            {error("No picker action")},{sends++;true},{}))
        assertEquals(3,reads)
        assertEquals(1,sends)
    }

    @Test fun attachmentPreviewRequiresExactlyTheBoundRecipient() {
        val f = captured().let { frame -> frame.copy(nodes = frame.nodes.map {
            if (it.text.startsWith("Status (")) it.copy(text = "Alice") else it
        }) }
        assertNotNull(WhatsAppMediaStatusFlow.recipientComposer(f, "Alice"))
        assertNull(WhatsAppMediaStatusFlow.recipientComposer(f, "Bob"))
        assertNull(WhatsAppMediaStatusFlow.composer(f))
        val chip = f.nodes.single { it.text == "Alice" }
        assertNull(WhatsAppMediaStatusFlow.recipientComposer(f.copy(nodes = f.nodes + chip.copy(path = "other", text = "Bob")), "Alice"))
    }

    @Test fun failedPreparationAfterPickerAckNeverClaimsNoDispatch() = runBlocking {
        var reads = 0
        assertTrue(WhatsAppMediaStatusFlow.publish(
            { if (reads++ == 0) WhatsAppMediaStatusFlow.Preview.WAITING else WhatsAppMediaStatusFlow.Preview.READY },
            { true }, { false }, {}))
    }

    @Test fun recipientTransitionWaitsWithoutTouchingAnUnboundSendControl() = runBlocking {
        var waits = 0; var advances = 0; var sends = 0
        val result = WhatsAppMediaStatusFlow.publish(
            { if (waits < 4) WhatsAppMediaStatusFlow.Preview.SETTLING else WhatsAppMediaStatusFlow.Preview.READY },
            { advances++; true }, { sends++; true }, { waits++ })
        assertTrue(result); assertEquals(4, waits); assertEquals(0, advances); assertEquals(1, sends)
    }

    @Test fun neverMountedPreviewTimesOutWithNoDispatchAndNoTap() = runBlocking {
        var waits = 0
        assertFalse(WhatsAppMediaStatusFlow.publish({ WhatsAppMediaStatusFlow.Preview.SETTLING },
            { fail("No unbound picker tap"); false }, { fail("No unbound send"); false }, { waits++ }))
        assertEquals(40, waits)
    }

    @Test fun permissionLossDuringTransitionStopsWithoutSend() = runBlocking {
        var reads = 0; var waits = 0
        assertFalse(WhatsAppMediaStatusFlow.publish(
            { if (reads++ == 0) WhatsAppMediaStatusFlow.Preview.SETTLING else WhatsAppMediaStatusFlow.Preview.BLOCKED },
            { fail("No picker tap"); false }, { fail("No send"); false }, { waits++ }))
        assertEquals(1, waits)
    }

    @Test fun actualPreviewHasSeparateFinalSend() {
        val f = captured(); val c = WhatsAppMediaStatusFlow.composer(f)
        assertNotNull(c); assertEquals("com.whatsapp:id/send", c!!.send.id)
        assertTrue(c.field.text.startsWith("Wood Handle Stamps"))
        assertTrue(WhatsAppMediaStatusFlow.draftOrDiscardVisible(f))
    }

    @Test fun verificationPreservesDiscardPromptAndTypedConversationDraft() {
        val f = captured(); val n = f.nodes.single { it.editable }
        assertTrue(WhatsAppMediaStatusFlow.draftOrDiscardVisible(f.copy(nodes = listOf(n.copy(id = "", editable = false, text = "Discard photo?")))))
        val conversation = f.copy(nodes = listOf(n.copy(id = "com.whatsapp:id/entry", text = "unsent customer reply")))
        assertTrue(WhatsAppMediaStatusFlow.draftOrDiscardVisible(conversation,
            listOf(WhatsAppMediaStatusFlow.ConversationInput("unsent customer reply", false))))
        assertFalse(WhatsAppMediaStatusFlow.draftOrDiscardVisible(conversation,
            listOf(WhatsAppMediaStatusFlow.ConversationInput("", false))))
    }

    @Test fun androidMessageHintIsNotConfusedWithATypedMessageDraft() {
        val f = captured().copy(nodes = emptyList())
        assertFalse(WhatsAppMediaStatusFlow.draftOrDiscardVisible(f,
            listOf(WhatsAppMediaStatusFlow.ConversationInput("Message", true))))
        assertTrue(WhatsAppMediaStatusFlow.draftOrDiscardVisible(f,
            listOf(WhatsAppMediaStatusFlow.ConversationInput("Message", false))))
    }

    @Test fun conversationCaptionOrAnotherRecipientIsNotAStatusComposer() {
        val f = captured()
        for (changed in listOf(
            f.copy(nodes = f.nodes.map { if (it.editable) it.copy(editable = false, className = "android.widget.TextView") else it }),
            f.copy(nodes = f.nodes.map { if (it.text.startsWith("Status (")) it.copy(text = "Another recipient") else it }),
            f.copy(nodes = f.nodes.filterNot { it.id == "com.whatsapp:id/media_composer_layout" }),
            f.copy(packageName = "other.app"))) assertNull(WhatsAppMediaStatusFlow.composer(changed))
    }

    @Test fun additionalRecipientsOrInputsAndForeignNodesCannotSend() {
        val f = captured(); val c = WhatsAppMediaStatusFlow.composer(f)!!
        val recipient = f.nodes.single { it.text.startsWith("Status (") }
        assertNull(WhatsAppMediaStatusFlow.composer(f.copy(nodes = f.nodes + recipient.copy(path = "second-recipient", text = "Other"))))
        assertNull(WhatsAppMediaStatusFlow.composer(f.copy(nodes = f.nodes + c.field.copy(path = "second-editor"))))
        for (change in listOf<(TikTokSoundSelection.Node) -> TikTokSoundSelection.Node>(
            { it.copy(windowId = it.windowId + 1) }, { it.copy(packageName = "other.app") },
            { it.copy(visible = false) }, { it.copy(enabled = false) }, { it.copy(clickable = false) }))
            assertNull(WhatsAppMediaStatusFlow.composer(f.copy(nodes = f.nodes.map { if (it.id == c.send.id) change(it) else it })))
    }

    @Test fun sendInAnotherLayoutOrAboveCaptionCannotPass() {
        val f = captured(); val c = WhatsAppMediaStatusFlow.composer(f)!!
        for (send in listOf(c.send.copy(parent = "other", path = "outside"),
            c.send.copy(bounds = TikTokSoundSelection.Bounds(594, 900, 702, 1008))))
            assertNull(WhatsAppMediaStatusFlow.composer(f.copy(nodes = f.nodes.map { if (it.id == c.send.id) send else it })))
    }

    @Test fun pickerSendThenDelayedPreviewNeedsOneFinalSend() = runBlocking {
        var waits = 0; var advances = 0; var sends = 0
        val result = WhatsAppMediaStatusFlow.publish(
            { if (waits >= 3) WhatsAppMediaStatusFlow.Preview.READY else WhatsAppMediaStatusFlow.Preview.WAITING },
            { advances++; true }, { sends++; true }, { waits++ })
        assertTrue(result); assertEquals(1, advances); assertEquals(1, sends); assertEquals(3, waits)
    }

    @Test fun unresolvedAcceptedPickerActionStaysPotentiallyDispatchedWithoutAnotherSend() = runBlocking {
        var advances = 0; var sends = 0; var waits = 0
        assertTrue(WhatsAppMediaStatusFlow.publish({ WhatsAppMediaStatusFlow.Preview.WAITING },
            { advances++; true }, { sends++; true }, { waits++ }))
        assertEquals(1, advances); assertEquals(0, sends); assertEquals(40, waits)
    }

    @Test fun interruptedAfterPickerAckDoesNotSendOrClaimNoEffect() = runBlocking {
        var reads = 0; var sends = 0
        assertTrue(WhatsAppMediaStatusFlow.publish(
            { if (reads++ == 0) WhatsAppMediaStatusFlow.Preview.WAITING else WhatsAppMediaStatusFlow.Preview.BLOCKED },
            { true }, { sends++; true }, {}))
        assertEquals(0, sends)
    }

    @Test fun blockedInitiallyNeverTouchesPickerOrFinalSend() = runBlocking {
        assertFalse(WhatsAppMediaStatusFlow.publish({ WhatsAppMediaStatusFlow.Preview.BLOCKED },
            { fail("No picker action"); false }, { fail("No final action"); false }, { fail("No wait") }))
    }

    @Test fun rejectedFinalSendIsNotRepeated() = runBlocking {
        var sends = 0
        assertFalse(WhatsAppMediaStatusFlow.publish({ WhatsAppMediaStatusFlow.Preview.READY },
            { fail("Already in preview"); false }, { sends++; false }, {}))
        assertEquals(1, sends)
    }

    @Test fun absentPickerControlsHaveBoundedWaitWithoutFinalSend() = runBlocking {
        var waits = 0
        assertFalse(WhatsAppMediaStatusFlow.publish({ WhatsAppMediaStatusFlow.Preview.WAITING },
            { false }, { fail("No preview"); false }, { waits++ }))
        assertEquals(40, waits)
    }
}
