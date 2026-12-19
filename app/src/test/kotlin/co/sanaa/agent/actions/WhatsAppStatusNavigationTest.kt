package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class WhatsAppStatusNavigationTest {
    private fun frame(name: String): TikTokSoundSelection.Frame {
        val doc = javaClass.getResourceAsStream("/whatsapp/oppo/$name")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val window = doc.documentElement.getAttribute("window_id").toInt()
        val rows = doc.getElementsByTagName("node")
        val nodes = (0 until rows.length).map { index ->
            val e = rows.item(index) as Element
            val b = e.getAttribute("bounds").split(',').map(String::toInt)
            TikTokSoundSelection.Node(e.getAttribute("path"), e.getAttribute("parent"), e.getAttribute("package"),
                window, e.getAttribute("id"), e.getAttribute("class"), e.getAttribute("text"), e.getAttribute("description"),
                TikTokSoundSelection.Bounds(b[0], b[1], b[2], b[3]),
                clickable = e.getAttribute("clickable") == "true", editable = e.getAttribute("editable") == "true")
        }
        return TikTokSoundSelection.Frame("com.whatsapp", window, TikTokSoundSelection.Bounds(0, 0, 720, 1600), nodes)
    }

    @Test fun afterReturningFromAGroupThePhoneNeedsAnIdleAndUniqueBottomTab() {
        val chat=frame("chats-without-tabs.xml")
        val box=TikTokSoundSelection.Bounds(0,1420,720,1600)
        val bar=chat.nodes.first().copy(path="0/5",parent="0",id="com.whatsapp:id/bottom_nav",bounds=box)
        val tab=bar.copy(path="0/5/1",parent=bar.path,id="",clickable=true,bounds=box.copy(left=180,right=360))
        val label=tab.copy(path="0/5/1/0",parent=tab.path,clickable=false,text="Updates",
            id="com.whatsapp:id/navigation_bar_item_small_label_view")
        val phone=chat.copy(nodes=chat.nodes+bar+tab+label)
        fun candidate(f:TikTokSoundSelection.Frame)=WhatsAppStatusNavigation.phoneUpdatesTab(f)
        assertNull(WhatsAppStatusNavigation.idleUpdatesTab(phone))
        assertEquals(tab,candidate(phone))
        assertNull(candidate(chat))
        assertNull(candidate(phone.copy(packageName="com.whatsapp.w4b")))
        assertNull(candidate(phone.copy(nodes=phone.nodes-bar)))
        assertNull(candidate(phone.copy(nodes=phone.nodes.filterNot { it.description=="New chat" })))
        for (invalid in listOf(tab.copy(selected=true),tab.copy(windowId=55),tab.copy(enabled=false),
            tab.copy(bounds=box),tab.copy(clickable=false)))
            assertNull(candidate(phone.copy(nodes=phone.nodes-tab+invalid)))
        for (overlay in listOf(label.copy(path="other"),bar.copy(id="com.whatsapp:id/result_list"),
            bar.copy(id="com.whatsapp:id/status_container"),bar.copy(className="android.app.Dialog",id=""),
            bar.copy(id="",editable=true),bar.copy(id="",text="Discard video?"),bar.copy(id="",description="Send")))
            assertNull(candidate(phone.copy(nodes=phone.nodes+overlay)))
    }

    @Test fun onlyObservedEmptyChatsWithoutTabsCanReopen() {
        val f = frame("chats-without-tabs.xml")
        assertTrue(WhatsAppStatusNavigation.canReopenChats(f))
        val n = f.nodes.single { it.id == "com.whatsapp:id/fab" }
        assertFalse(WhatsAppStatusNavigation.canReopenChats(f.copy(nodes = f.nodes + n.copy(path = "tab",
            id = "com.whatsapp:id/navigation_bar_item_large_label_view", text = "Updates"))))
        assertFalse(WhatsAppStatusNavigation.canReopenChats(frame("own-status-tile.xml")))
    }
    @Test fun smallUnselectedUpdatesLabelIsPresentNavigationAndMustNotReopenWhatsApp() {
        val f=frame("chats-without-tabs.xml");val n=f.nodes.single {it.id=="com.whatsapp:id/fab"}
        val current=f.copy(nodes=f.nodes+n.copy(path="updates",id="com.whatsapp:id/navigation_bar_item_small_label_view",text="Updates",description="",clickable=false))
        assertTrue(WhatsAppStatusNavigation.updatesTabVisible(current))
        assertFalse(WhatsAppStatusNavigation.canReopenChats(current))
        assertFalse(WhatsAppStatusNavigation.updatesTabVisible(current.copy(packageName="other.app")))
    }

    @Test fun draftsForeignWindowsMissingHeaderAndUnavailableHomeRemainHeld() {
        val f = frame("chats-without-tabs.xml"); val n = f.nodes.single { it.id == "com.whatsapp:id/fab" }
        assertFalse(WhatsAppStatusNavigation.canReopenChats(f.copy(packageName = "other.app")))
        assertFalse(WhatsAppStatusNavigation.canReopenChats(f.copy(nodes = f.nodes + n.copy(path = "draft", editable = true))))
        assertFalse(WhatsAppStatusNavigation.canReopenChats(f.copy(nodes = f.nodes.filterNot { it.description == "WhatsApp" })))
        for (change in listOf<(TikTokSoundSelection.Node) -> TikTokSoundSelection.Node>(
            { it.copy(enabled = false) }, { it.copy(windowId = it.windowId + 1) }, { it.copy(description = "Add status") }))
            assertFalse(WhatsAppStatusNavigation.canReopenChats(f.copy(nodes = f.nodes.map { if (it.id == n.id) change(it) else it })))
    }

    @Test fun horizontalOwnStatusRowRequiresItsDateAndPhoto() {
        val frame = frame("own-status-horizontal-row.xml")
        assertEquals("My status", WhatsAppStatusNavigation.publishedLabel(frame)?.text)
        for (id in listOf("date_time", "contact_photo")) {
            val incomplete = frame.copy(nodes = frame.nodes.filterNot { it.id == "com.whatsapp:id/$id" })
            assertNull(WhatsAppStatusNavigation.publishedLabel(incomplete))
        }
    }

    @Test fun publishedLabelAvoidsTheSeparateNewStatusChild() {
        val f = frame("own-status-tile.xml"); val label = WhatsAppStatusNavigation.publishedLabel(f)!!
        val add = f.nodes.single { it.id == "com.whatsapp:id/profile_picture_container" }
        assertTrue(label.bounds.top >= add.bounds.bottom)
        assertEquals("My status", label.text)
        assertEquals("com.whatsapp:id/contact_name", label.id)
    }
    @Test fun nestedPublishedLabelRemainsBoundToTheOwnTileAndAvoidsAddStatus() {
        val f=frame("own-status-tile.xml");val label=WhatsAppStatusNavigation.publishedLabel(f)!!
        val row=f.nodes.single {it.description=="My statuses"}
        val wrapper=label.copy(path=row.path+"/wrapper",parent=row.path,id="",text="",bounds=label.bounds)
        val nested=f.copy(nodes=f.nodes.map {if(it.path==label.path)it.copy(path=wrapper.path+"/label",parent=wrapper.path) else it}+wrapper)
        assertEquals("My status",WhatsAppStatusNavigation.publishedLabel(nested)!!.text)
    }
    @Test fun directOwnerViewerIsNavigationOnlyAndNeverConfusedWithAnEditorOrAnotherPerson() {
        val base=frame("own-status-list.xml");val n=base.nodes.first()
        val viewer=base.copy(nodes=listOf(n.copy(path="container",id="com.whatsapp:id/status_container",text=""),
            n.copy(path="name",id="com.whatsapp:id/name",text="My status"),n.copy(path="date",id="com.whatsapp:id/date",text="Just now")))
        assertTrue(WhatsAppStatusNavigation.ownViewer(viewer))
        assertFalse(WhatsAppStatusNavigation.ownViewer(null))
        assertFalse(WhatsAppStatusNavigation.ownViewer(viewer.copy(packageName="another.app")))
        assertFalse(WhatsAppStatusNavigation.ownViewer(viewer.copy(nodes=viewer.nodes.map {if(it.path=="name")it.copy(text="Another person") else it})))
        assertFalse(WhatsAppStatusNavigation.ownViewer(viewer.copy(nodes=viewer.nodes+n.copy(path="draft",editable=true))))
        assertFalse(WhatsAppStatusNavigation.ownViewer(viewer.copy(nodes=viewer.nodes+n.copy(path="send",description="Send",clickable=true))))
        assertFalse(WhatsAppStatusNavigation.ownViewer(viewer.copy(nodes=viewer.nodes.filterNot {it.path=="date"})))
    }

    @Test fun splitUpdatesOpensOnlyTheOwnerLabelBesideAnEmptyConversation() {
        val base = frame("own-status-horizontal-row.xml")
        val prefix = "com.whatsapp:id/"
        val root = base.nodes.first()
        val left = base.bounds
        val right = TikTokSoundSelection.Bounds(720, 100, 1200, 1600)
        fun node(path: String, id: String, bounds: TikTokSoundSelection.Bounds) = root.copy(
            path = path, parent = path.substringBeforeLast('/', "").ifEmpty { null },
            id = prefix + id, text = "", description = "", bounds = bounds, clickable = false)
        val ownerRow = base.nodes.map { it.copy(path = "left/updates/" + it.path,
            parent = it.parent?.let { parent -> "left/updates/$parent" } ?: "left/updates") }
        val editor = node("right/footer/entry", "entry", right).copy(
            className = "android.widget.EditText", text = "Message", editable = true)
        val mic = node("right/footer/voice", "voice_note_btn", right).copy(clickable = true)
        val layout = base.copy(bounds = TikTokSoundSelection.Bounds(0, 0, 1200, 1600), nodes = ownerRow + listOf(
            node("left", "conversation_list_view_host", left), node("left/updates", "updates_list", left),
            node("right", "conversation_layout", right), node("right/footer", "footer", right), editor, mic))
        assertEquals("My status", WhatsAppStatusNavigation.publishedLabel(layout)?.text)
        val tab=node("bar/updates","navigation_bar_item_small_label_view",left).copy(text="Updates",clickable=true)
        val idle=layout.copy(nodes=layout.nodes-ownerRow.toSet()+tab)
        assertEquals(tab,WhatsAppStatusNavigation.idleUpdatesTab(idle))
        val action=node("right/footer/action","conversation_entry_action_button",right)
        val holder=node("right/footer/action/holder","send_container",right)
        val passive=node("right/footer/action/holder/voice","voice_note_btn",right).copy(className="android.widget.ImageButton")
        val bar=node("bar","bottom_nav",left)
        val button=node("bar/tab","",left.copy(right=160)).copy(id="",className="android.widget.FrameLayout",clickable=true)
        val label=tab.copy(path="bar/tab/label",parent=button.path,clickable=false,bounds=button.bounds)
        val tablet=idle.copy(nodes=idle.nodes-tab-mic+action+holder+passive+bar+button+label)
        assertEquals(button,WhatsAppStatusNavigation.idleUpdatesTab(tablet))
        assertEquals("My status",WhatsAppStatusNavigation.publishedLabel(layout.copy(nodes=layout.nodes-mic+action+holder+passive))?.text)
        for(missing in listOf(holder,action,bar,passive,label))
            assertNull(WhatsAppStatusNavigation.idleUpdatesTab(tablet.copy(nodes=tablet.nodes-missing)))
        assertNull(WhatsAppStatusNavigation.idleUpdatesTab(tablet.copy(nodes=tablet.nodes-editor+editor.copy(text="draft"))))
        assertNull(WhatsAppStatusNavigation.idleUpdatesTab(tablet.copy(nodes=tablet.nodes+mic.copy(id=prefix+"send"))))
        for(bad in listOf(editor.copy(text="Unsaved"),editor.copy(bounds=left),editor.copy(windowId=99)))
            assertNull(WhatsAppStatusNavigation.idleUpdatesTab(idle.copy(nodes=idle.nodes-editor+bad)))
        for(bad in listOf(mic.copy(id=prefix+"send"),editor.copy(path="second"),tab.copy(path="duplicate")))
            assertNull(WhatsAppStatusNavigation.idleUpdatesTab(idle.copy(nodes=idle.nodes+bad)))
        assertNull(WhatsAppStatusNavigation.idleUpdatesTab(idle.copy(nodes=idle.nodes-mic)))
        for (replacement in listOf(editor.copy(text = "Unsaved draft"), editor.copy(bounds = left),
            editor.copy(path = "left/updates/entry"), editor.copy(windowId = editor.windowId + 1))) {
            assertNull(WhatsAppStatusNavigation.publishedLabel(layout.copy(nodes = layout.nodes - editor + replacement)))
        }
        for (extra in listOf(mic.copy(id = prefix + "send"), editor.copy(path = "second"),
            mic.copy(id = prefix + "media_composer_layout"))) {
            assertNull(WhatsAppStatusNavigation.publishedLabel(layout.copy(nodes = layout.nodes + extra)))
        }
        assertNull(WhatsAppStatusNavigation.publishedLabel(layout.copy(nodes = layout.nodes - mic)))
    }

    @Test fun missingPublishedPreviewOrOwnRowCannotOpenAddStatusInstead() {
        val f = frame("own-status-tile.xml")
        for (id in listOf("com.whatsapp:id/status_preview", "com.whatsapp:id/contact_name"))
            assertNull(WhatsAppStatusNavigation.publishedLabel(f.copy(nodes = f.nodes.filterNot { it.id == id })))
        assertNull(WhatsAppStatusNavigation.publishedLabel(f.copy(nodes = f.nodes.map {
            if (it.description == "My statuses") it.copy(description = "Add status") else it })))
        assertNull(WhatsAppStatusNavigation.publishedLabel(f.copy(packageName = "other.app")))
    }

    @Test fun overlappingAddControlBlocksTheGesture() {
        val f = frame("own-status-tile.xml"); val label = WhatsAppStatusNavigation.publishedLabel(f)!!
        assertNull(WhatsAppStatusNavigation.publishedLabel(f.copy(nodes = f.nodes.map {
            if (it.description == "New status") it.copy(bounds = label.bounds) else it })))
    }

    @Test fun ambiguousForeignLabelsAndAnyEditorPreventNavigation() {
        val f = frame("own-status-tile.xml"); val label = WhatsAppStatusNavigation.publishedLabel(f)!!
        assertNull(WhatsAppStatusNavigation.publishedLabel(f.copy(nodes = f.nodes + label.copy(path = "duplicate"))))
        assertNull(WhatsAppStatusNavigation.publishedLabel(f.copy(nodes = f.nodes.map {
            if (it.path == label.path) it.copy(windowId = it.windowId + 1) else it })))
        assertNull(WhatsAppStatusNavigation.publishedLabel(f.copy(nodes = f.nodes + label.copy(path = "draft", editable = true))))
    }
    private val zone = java.util.TimeZone.getTimeZone("Africa/Kampala")
    private val sent = java.time.Instant.parse("2026-10-04T02:08:00Z").toEpochMilli()
    private fun recent(label: String = "Today, 05:08") = frame("own-status-list.xml").let { f ->
        f.copy(nodes = f.nodes.map { if (it.id == "com.whatsapp:id/date_time") it.copy(text = label) else it })
    }
    @Test fun capturedYesterdayEntryNeverProvesThisSend() {
        assertNull(WhatsAppStatusNavigation.recentEntry(frame("own-status-list.xml"), sent, sent + 20_000, zone))
    }
    @Test fun uniqueFreshOwnRowCanBeOpenedAtItsDateAwayFromOverflow() {
        for (label in listOf("Today, 05:08", "Just now", "1 minute ago", "1 minute ago • My contacts except…")) {
            val date = WhatsAppStatusNavigation.recentEntry(recent(label), sent, sent + 70_000, zone)!!
            assertEquals("com.whatsapp:id/date_time", date.id)
            assertTrue(date.bounds.right < 612)
        }
    }
    @Test fun wrongTimeExpiredAttemptAndFutureAttemptStayHeld() {
        for (label in listOf("Today, 05:07", "Yesterday, 05:08", "Today, 02:08", "5 minutes ago", "5 minutes ago • My contacts except…", "Yesterday • Just now"))
            assertNull(WhatsAppStatusNavigation.recentEntry(recent(label), sent, sent + 70_000, zone))
        assertNull(WhatsAppStatusNavigation.recentEntry(recent(), sent, sent + 120_001, zone))
        assertNull(WhatsAppStatusNavigation.recentEntry(recent(), sent, sent - 1, zone))
        assertNull(WhatsAppStatusNavigation.recentEntry(recent("1 minute ago"), sent, sent + 10_000, zone))
    }
    @Test fun uploadCrossingMinuteBoundaryCanOpenOnlyItsNewBoundedOwnerRow() {
        val ack=java.time.Instant.parse("2026-11-03T10:13:30.495Z").toEpochMilli()
        assertNotNull(WhatsAppStatusNavigation.recentEntry(recent("Today, 13:14"),ack,ack+50_000,zone))
        for(label in listOf("Today, 13:12","Today, 13:15","Today, 10:51","Yesterday, 13:14"))
            assertNull(WhatsAppStatusNavigation.recentEntry(recent(label),ack,ack+50_000,zone))
        assertNull(WhatsAppStatusNavigation.recentEntry(recent("Today, 13:14"),ack,ack+120_001,zone))
    }
    @Test fun midnightUploadDoesNotRelabelYesterdayOrAcceptAFutureMinute() {
        val ack=java.time.Instant.parse("2026-11-03T20:59:50Z").toEpochMilli()
        assertTrue(MediaStatusFreshness.matches(listOf("Today, 00:00"),ack,ack+30_000,zone))
        assertFalse(MediaStatusFreshness.matches(listOf("Today, 23:59"),ack,ack+30_000,zone))
        assertFalse(MediaStatusFreshness.matches(listOf("Today, 00:01"),ack,ack+30_000,zone))
    }
    @Test fun allOwnRowEvidenceMustShareTheSameAvailableWindow() {
        val f = recent()
        for (id in listOf("com.whatsapp:id/toolbar", "android:id/list", "com.whatsapp:id/contact_photo", "com.whatsapp:id/views_count")) {
            assertNull(WhatsAppStatusNavigation.recentEntry(f.copy(nodes = f.nodes.filterNot { it.id == id }), sent, sent + 20_000, zone))
            assertNull(WhatsAppStatusNavigation.recentEntry(f.copy(nodes = f.nodes.map {
                if (it.id == id) it.copy(windowId = it.windowId + 1) else it }), sent, sent + 20_000, zone))
        }
        val row = f.nodes.single { it.clickable && it.parent == f.nodes.single { n -> n.id == "android:id/list" }.path }
        assertNull(WhatsAppStatusNavigation.recentEntry(f.copy(nodes = f.nodes.map {
            if (it.path == row.path) it.copy(enabled = false) else it }), sent, sent + 20_000, zone))
        assertNull(WhatsAppStatusNavigation.recentEntry(f.copy(packageName = "other.app"), sent, sent + 20_000, zone))
    }
    @Test fun duplicateFreshRowsEditorsAndOverflowCollisionStayHeld() {
        val f = recent(); val list = f.nodes.single { it.id == "android:id/list" }
        val row = f.nodes.single { it.clickable && it.parent == list.path }
        val copy = f.nodes.filter { it.path == row.path || it.path.startsWith(row.path + "/") }.map {
            it.copy(path = it.path.replace(row.path, row.path + "duplicate"),
                parent = if (it.parent == list.path) list.path else it.parent?.replace(row.path, row.path + "duplicate")) }
        assertNull(WhatsAppStatusNavigation.recentEntry(f.copy(nodes = f.nodes + copy), sent, sent + 20_000, zone))
        val date = f.nodes.single { it.id == "com.whatsapp:id/date_time" }
        assertNull(WhatsAppStatusNavigation.recentEntry(f.copy(nodes = f.nodes + date.copy(path = "draft", editable = true)), sent, sent + 20_000, zone))
        assertNull(WhatsAppStatusNavigation.recentEntry(f.copy(nodes = f.nodes.map {
            if (it.description == "More options") it.copy(bounds = date.bounds) else it }), sent, sent + 20_000, zone))
    }

    @Test fun ownerEntrySupportsMorningWithNarrowSpaceButCannotBorrowEvening() {
        assertNotNull(WhatsAppStatusNavigation.recentEntry(recent("Today, 5:08\u202fAM"),sent,sent+20000L,zone))
        assertNull(WhatsAppStatusNavigation.recentEntry(recent("Today, 5:08 PM"),sent,sent+20000L,zone))
    }
}
