package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppStatusProofTest {
    private val bounds=TikTokSoundSelection.Bounds(0,0,720,1544)
    private fun node(id:String,path:String,text:String="",description:String="",click:Boolean=false)=
        TikTokSoundSelection.Node(path,path.substringBeforeLast('/',"").ifEmpty { null },"com.whatsapp",1,
            "com.whatsapp:id/$id",if(click)"android.widget.Button" else "android.widget.TextView",text,description,bounds,clickable=click)
    private fun frame(vararg nodes:TikTokSoundSelection.Node)=TikTokSoundSelection.Frame("com.whatsapp",1,bounds,nodes.toList())

    @Test fun groupEvidenceCannotBorrowAViewCountFromAnotherSlide() {
        val viewer=frame(node("playback_pager","0"),node("root_view","0/1"),node("status_container","0/1/1"),
            node("name","0/1/2","You"),node("date","0/1/3","Just now"),
            node("caption","0/1/1/1","Fresh offer"),node("views_pill","0/1/1/2"))
        fun read(f:TikTokSoundSelection.Frame)=WhatsAppStatusProof.proof(f,"Fresh offer",1000,1500,"Market",true)
        assertEquals("published",read(viewer))
        val other=viewer.copy(nodes=viewer.nodes.dropLast(1)+node("views_pill","0/2/1/2"))
        assertEquals("owner_missing",read(other))
        val wrongAudience=viewer.copy(nodes=viewer.nodes+node("group_title","0/1/4","Other"))
        assertEquals("different_audience",read(wrongAudience))
    }

    private fun personalSlide() = frame(node("playback_pager","0"),node("root_view","0/1"),
        node("status_container","0/1/1"),node("name","0/1/2","My status"),
        node("date","0/1/3","Just now"),node("caption","0/1/1/1","Fresh offer"),
        node("views_pill","0/1/1/2"))

    private fun readAfterGroupTap(f:TikTokSoundSelection.Frame) =
        WhatsAppStatusProof.proof(f,"Fresh offer",1000,1500,"Market",true)

    @Test fun aGroupTapCannotTurnAPersonalSlideIntoAGroupReceipt() {
        val f=personalSlide()
        assertEquals("published",WhatsAppStatusProof.proof(f,"Fresh offer",1000,1500))
        assertEquals("audience_missing",readAfterGroupTap(f))
        val audience=node("recipients_title","0/1/4","Group status (Market )")
        assertEquals("published",readAfterGroupTap(f.copy(nodes=f.nodes+audience)))
    }

    @Test fun aDisabledOrClippedUploadWarningStillBlocksVerification() {
        val f=personalSlide()
        val audience=node("recipients_title","0/1/4","Group status (Market )")
        val viewer=f.copy(nodes=f.nodes+audience)
        val warning=node("progress","0/1/5","Sending…").copy(enabled=false)
        fun status(marker:TikTokSoundSelection.Node)=readAfterGroupTap(viewer.copy(nodes=viewer.nodes+marker))
        assertEquals("upload_incomplete",status(warning))
        assertEquals("upload_incomplete",status(warning.copy(text="",description="Failed to send")))
        assertEquals("upload_incomplete",status(warning.copy(enabled=true,bounds=bounds.copy(left=-1))))
        assertEquals("published",status(warning.copy(visible=false)))
        assertEquals("published",status(warning.copy(windowId=2)))
    }

    @Test fun disabledAudienceCannotSupplyProofOrHideConflictingDestination() {
        val f=personalSlide()
        val audience=node("recipients_title","0/1/4","Group status (Market )")
        val other=node("group_title","0/1/5","Other").copy(enabled=false)
        assertEquals("different_audience",readAfterGroupTap(f.copy(nodes=f.nodes+audience+other)))
        assertEquals("different_audience",readAfterGroupTap(f.copy(nodes=f.nodes+audience.copy(enabled=false))))
        val self=f.nodes.map { if(it.id.endsWith("/name")) it.copy(text="You") else it }
        assertEquals("different_audience",readAfterGroupTap(f.copy(nodes=self+other)))
    }

    @Test fun splitChatsWaitsForSettlingAndStopsAtSixMovesOrTheEnd() {
        val scan=WhatsAppStatusProof.ChatScan()
        assertFalse(scan.settled(1700,2000))
        assertFalse(scan.settled(2500,1200))
        assertTrue(scan.settled(2500,1500))
        repeat(2) { assertTrue(scan.backward); scan.moved(true) }
        repeat(4) { assertFalse(scan.backward); assertTrue(scan.available); scan.moved(true) }
        assertFalse(scan.available)
        val short=WhatsAppStatusProof.ChatScan()
        short.moved(false)
        assertFalse(short.backward)
        short.moved(false)
        assertFalse(short.available)
    }

    @Test fun artworkCannotBorrowAHeaderOrBelongToARecycledViewer() {
        val video=node("status_playback_video","0/1").copy(bounds=bounds.copy(left=40,right=680))
        val date=node("date","0/2","5s").copy(bounds=bounds.copy(bottom=93))
        val f=frame(video,date,node("name","0/3","Market").copy(bounds=bounds.copy(bottom=65)),
            node("views_pill","0/4").copy(bounds=bounds.copy(top=1390)),
            node("group_status_poster_bottom_bar","0/5").copy(bounds=bounds.copy(top=1370)),
            node("status_container","0"),node("status_music_wave","0/6"))
        val scene=WhatsAppStatusProof.artworkScene(f)!!
        assertEquals(bounds.copy(left=40,right=680,top=93,bottom=1370),scene.area)
        assertEquals(scene,WhatsAppStatusProof.artworkScene(f.copy(nodes=f.nodes.reversed())))
        assertNotEquals(scene,WhatsAppStatusProof.artworkScene(f.copy(nodes=f.nodes-date+date.copy(text="8s"))))
        assertNotEquals(scene,WhatsAppStatusProof.artworkScene(f.copy(nodes=f.nodes-video+video.copy(path="0/7"))))
        assertNull(WhatsAppStatusProof.artworkScene(f.copy(nodes=f.nodes+video)))
        assertNull(WhatsAppStatusProof.artworkScene(f.copy(nodes=f.nodes-video)))
        assertNull(WhatsAppStatusProof.artworkScene(f.copy(nodes=f.nodes-date+date.copy(bounds=bounds))))
    }

    @Test fun expandingGroupCaptionRequiresFreshOwnerAndExactAudience() {
        val expected="Synthetic order for printed cards and tags"
        val f=frame(node("playback_pager","0"),node("root_view","0/1"),node("status_container","0/1/1"),
            node("name","0/1/2","My status"),node("date","0/1/3","Just now"),
            node("caption","0/1/1/1","Synthetic order for printed… Read more"),
            node("recipients_title","0/1/4","Group status (Market )"))
        fun read(view:TikTokSoundSelection.Frame=f,group:String="Market",now:Long=12000)=
            WhatsAppStatusCaption.candidate(view,expected,1000,now,group,true)
        assertNotNull(read())
        assertNull(read(group="Other"))
        assertNull(read(now=200000))
        assertNull(read(f.copy(nodes=f.nodes+node("pending","0/1/8","Sending…"))))
        assertNull(read(f.copy(nodes=f.nodes.map { if(it.id.endsWith("/name"))it.copy(text="Other") else it })))
        assertNull(read(f.copy(nodes=f.nodes.map { if(it.id.endsWith("/caption"))it.copy(path="0/3") else it })))
        assertEquals("caption_mismatch",WhatsAppStatusProof.proof(f,expected,1000,12000,"Market",true))
    }

    @Test fun observedTabletDateOrderBindsOnlyExactClip() {
        val expected="Video, 0:15, date 12 December 2026 23:07"
        assertTrue(GroupStatusGallery.labelMatches(expected,expected))
        assertTrue(GroupStatusGallery.labelMatches(expected,"Video, 0:15, date December 12, 2026 23:07"))
        assertFalse(GroupStatusGallery.labelMatches(expected,"Video, 0:15, date December 12, 2026 23:08"))
        assertFalse(GroupStatusGallery.labelMatches(expected,"Video, 0:16, date December 12, 2026 23:07"))
        assertFalse(GroupStatusGallery.labelMatches(expected,"Video, date 12 December 2026 23:07"))
    }

    @Test fun onlyMatchingFreshViewerHasProof() {
        val f=frame(node("playback_pager","0"),node("root_view","0/1"),node("status_container","0/1/1"),
            node("name","0/1/2","My status"),node("date","0/1/3","Just now"),
            node("caption","0/1/1/1","Fresh offer"),node("views_pill","0/1/1/2"))
        fun result(a:TikTokSoundSelection.Frame,group:String?=null)=WhatsAppStatusProof.proof(a,"Fresh offer",1000,1500,group)
        assertEquals("published",result(f))
        assertEquals("audience_missing",result(f,"Market"))
        val g=f.copy(nodes=f.nodes+node("recipients_title","0/1/4","Group status (Market )"))
        assertEquals("published",result(g,"Market"))
        assertEquals("different_audience",result(g,"Other"))
        assertEquals("different_audience",result(g))
        assertEquals("wrong_time",WhatsAppStatusProof.proof(g,"Fresh offer",1000,200000,"Market"))
        assertEquals("caption_mismatch",WhatsAppStatusProof.proof(g,"Fresh",1000,1500,"Market"))
        assertEquals("editor",result(g.copy(nodes=g.nodes+node("send","0/1/5")),"Market"))
        assertEquals("upload_incomplete",result(g.copy(nodes=g.nodes+node("pending","0/1/5","Sending…")),"Market"))
        assertEquals("caption_mismatch",result(g.copy(nodes=g.nodes.map { if(it.id.endsWith("caption"))it.copy(path="0/5/1") else it }),"Market"))
    }

    @Test fun onlyViewerCanBeOpenedFromExactGroupInfo() {
        val a=node("action_view_group_status","0/3","","View group status",true)
        val f=frame(node("group_title","0/1","Market"),node("group_details_card_subtitle","0/2","Group · 9 members"),a)
        assertEquals(a,WhatsAppStatusProof.viewerAction(f,"Market"))
        val described=f.copy(nodes=f.nodes.map { if(it.path=="0/2")it.copy(text="",description=it.text) else it })
        assertEquals(a,WhatsAppStatusProof.viewerAction(described,"Market"))
        assertNull(WhatsAppStatusProof.viewerAction(described.copy(nodes=described.nodes+
            node("group_details_card_subtitle","0/4","Contact")),"Market"))
        assertNull(WhatsAppStatusProof.viewerAction(f,"Market 2"))
        assertNull(WhatsAppStatusProof.viewerAction(f.copy(nodes=f.nodes-a+a.copy(id="com.whatsapp:id/action_add_group_status")),"Market"))
    }

    @Test fun tabletStatusCheckDistinguishesLiteralHintFromDraft() {
        assertTrue(WhatsAppStatusProof.emptyChat("Message",false,1,false))
        assertTrue(WhatsAppStatusProof.emptyChat("Message",true,0,false))
        assertTrue(WhatsAppStatusProof.emptyChat("",false,0,false))
        assertFalse(WhatsAppStatusProof.emptyChat("Message",false,0,false))
        assertFalse(WhatsAppStatusProof.emptyChat("Message",false,2,false))
        assertFalse(WhatsAppStatusProof.emptyChat("Message",false,1,true))
        assertFalse(WhatsAppStatusProof.emptyChat("Owner draft",false,1,false))
    }

    @Test fun nativeTrackConfirmationWaitsForStableControl() {
        val done=node("music_editor_dialog_done","0/2","Done","",true)
        assertNull(WhatsAppStatusMusic.stableDone(null,done))
        assertNull(WhatsAppStatusMusic.stableDone(done,null))
        assertNull(WhatsAppStatusMusic.stableDone(done,done.copy(windowId=2)))
        assertNull(WhatsAppStatusMusic.stableDone(done,done.copy(path="0/3")))
        assertNull(WhatsAppStatusMusic.stableDone(done,done.copy(bounds=bounds.copy(left=2))))
        assertEquals(done,WhatsAppStatusMusic.stableDone(done,done.copy()))
    }

    @Test fun musicBindsDirectTrackAndEditorWithoutUsingBannerOrStar() {
        val button=node("music_item_select","0/2/1/4","","Choose",true)
        val f=frame(node("music_search_view","0/1"),node("music_browse_recycler","0/2"),
            node("music_browse_track_parent","0/2/1","","Lake by Band",true),
            node("music_title","0/2/1/1","Lake"),node("music_subtitle","0/2/1/2","Band"),
            node("music_duration","0/2/1/3","2:33"),button,node("music_star_button","0/2/1/5","","Save",true))
        val picked=WhatsAppStatusMusic.pick(f,1)!!
        assertEquals(button,picked.button)
        assertNull(WhatsAppStatusMusic.pick(f.copy(nodes=f.nodes-button),1))
        val done=node("music_editor_dialog_done","0/2","Done","",true)
        val editor=frame(node("music_editor_dialog_container","0"),node("music_artwork","0/1","","Lake by Band"),done)
        assertEquals(done,WhatsAppStatusMusic.done(editor,picked))
        assertNull(WhatsAppStatusMusic.done(editor,picked.copy(title="Other")))
        assertNull(WhatsAppStatusMusic.done(editor.copy(nodes=editor.nodes+node("send","0/3")),picked))
    }

    @Test fun explicitGroupViewerOnChatHeaderMustBelongToExactChat() {
        val viewer=node("conversation_contact_photo","0/2","","View group status",true)
        val f=frame(node("conversation_contact","0"),node("conversation_contact_name","0/0","Market"),
            node("conversation_contact_status","0/1","Group"),viewer)
        fun candidate(a:TikTokSoundSelection.Frame)=WhatsAppStatusProof.viewerAction(a,"Market")
        assertEquals(viewer,candidate(f))
        val chat=f.copy(nodes=f.nodes-viewer+node("entry","1","Message").copy(editable=true))
        assertTrue(WhatsAppStatusProof.canReturnToChats(chat,"Market"))
        assertFalse(WhatsAppStatusProof.canReturnToChats(chat,"Market 2"))
        assertFalse(WhatsAppStatusProof.canReturnToChats(chat.copy(nodes=chat.nodes+node("send","2")),"Market"))
        assertNull(WhatsAppStatusProof.viewerAction(f,"Another Market"))
        assertNull(candidate(f.copy(nodes=f.nodes+node("entry","1","My draft").copy(editable=true))))
        assertNull(candidate(f.copy(nodes=f.nodes+viewer.copy(path="0/3"))))
        for(other in listOf(viewer.copy(description="View status"),viewer.copy(description="Add group status"),
            viewer.copy(path="1/2"),viewer.copy(windowId=2),viewer.copy(enabled=false)))
            assertNull(candidate(f.copy(nodes=f.nodes-viewer+other)))
    }

    @Test fun groupInfoReturnProtectsOtherDestinationsDialogsAndDrafts() {
        val f=frame(node("group_title","0/1","Market"),node("group_details_card_subtitle","0/2","Group · 9 members"),
            node("action_add_group_status","0/3","","Status",true))
        assertTrue(WhatsAppStatusProof.info(f,"Market"))
        assertFalse(WhatsAppStatusProof.info(f,"Market 2"))
        assertFalse(WhatsAppStatusProof.info(f.copy(nodes=f.nodes+node("entry","1").copy(editable=true)),"Market"))
        assertFalse(WhatsAppStatusProof.info(f.copy(nodes=f.nodes+node("button","1").copy(id="android:id/button1")),"Market"))
        assertNull(WhatsAppStatusProof.viewerAction(f,"Market"))
    }

    @Test fun tabletReceiptCanOnlyScrollTheSeparateChatsPane() {
        val left=bounds.copy(right=300)
        val right=bounds.copy(left=300)
        val pane=node("list","0/0").copy(id="android:id/list",bounds=left)
        val host=node("conversation_list_view_host","0").copy(bounds=left)
        val header=node("conversation_contact","1").copy(bounds=right)
        val title=node("conversation_contact_name","1/1","Market day…").copy(bounds=right)
        val messages=pane.copy(path="2/0",parent="2",bounds=right)
        val f=frame(host,pane,node("contact_row_container","0/0/0").copy(bounds=left),header,title,messages)
        fun candidate(a:TikTokSoundSelection.Frame)=WhatsAppStatusProof.chatsPane(a,"Market day traders")
        assertEquals(pane,candidate(f))
        assertNull(candidate(f.copy(nodes=f.nodes-pane)))
        assertNull(candidate(f.copy(nodes=f.nodes+node("entry","2/1","draft").copy(editable=true))))
        assertNull(candidate(f.copy(nodes=f.nodes-title+title.copy(text="Other group"))))
        assertNull(candidate(f.copy(nodes=f.nodes+node("conversations_row_contact_name","0/0/0/0","Market day…"))))
        assertNull(candidate(f.copy(nodes=f.nodes-header+header.copy(bounds=bounds))))
    }

    @Test fun automaticChatReturnRequiresExactHeaderAndEmptyEditor() {
        val title=node("conversation_contact_name","0/0","Market")
        val entry=node("entry","1","Message").copy(editable=true,className="android.widget.EditText")
        val chat=frame(node("conversation_contact","0"),title,entry)
        fun check(f:TikTokSoundSelection.Frame)=WhatsAppStatusProof.directChat(f,"Market")
        assertTrue(check(chat))
        assertFalse(check(chat.copy(nodes=chat.nodes-title+title.copy(text="Mark…"))))
        assertFalse(check(chat.copy(nodes=chat.nodes-entry+entry.copy(text="draft"))))
        assertFalse(check(chat.copy(nodes=chat.nodes+node("send","2"))))
        assertFalse(check(chat.copy(nodes=chat.nodes+node("result_list","2"))))
        assertFalse(check(chat.copy(nodes=chat.nodes+entry)))
        assertFalse(check(chat.copy(nodes=chat.nodes+node("status_container","3"))))
    }

    @Test fun exactChatsRowCanOpenOnlyItsOwnStatus() {
        val photo=node("contact_photo","0/0/0/1/0","","Market's status. 1 new update",true)
        val f=frame(node("conversation_list_view_host","0"),node("list","0/0").copy(id="android:id/list"),
            node("contact_row_container","0/0/0"),node("conversations_row_contact_name","0/0/0/0","Market"),
            node("contact_selector","0/0/0/1"),photo,node("entry","1","Message").copy(editable=true))
        fun choice(a:TikTokSoundSelection.Frame)=WhatsAppStatusProof.viewerAction(a,"Market")
        assertEquals(photo,choice(f))
        assertEquals(photo.copy(description="Market  's status. 1 new update"),
            choice(f.copy(nodes=f.nodes-photo+photo.copy(description="Market  's status. 1 new update"))))
        assertNull(choice(f.copy(nodes=f.nodes-photo+photo.copy(description=" Market's status. 1 new update"))))
        assertNull(WhatsAppStatusProof.viewerAction(f,"Market 2"))
        assertNull(choice(f.copy(nodes=f.nodes+node("conversations_row_contact_name","0/0/1/0","Market"))))
        assertNull(choice(f.copy(nodes=f.nodes+node("send","1/1"))))
        assertNull(choice(f.copy(nodes=f.nodes+node("entry","2","draft").copy(editable=true))))
        for(other in listOf(photo.copy(description="Market picture"),photo.copy(description="Market 2's status. 1 new update"),
            photo.copy(path="0/0/1/1/0"),photo.copy(windowId=2),photo.copy(enabled=false)))
            assertNull(choice(f.copy(nodes=f.nodes-photo+other)))
    }

    @Test fun tabletGroupPosterRequiresOwnFreshVideoAndSeparateArtworkProof() {
        val f=frame(node("playback_pager","0"),node("root_view","0/1"),node("status_container","0/1/1"),
            node("name","0/1/2","Market"),node("date","0/1/3","5s •"),node("status_music_wave","0/1/4"),
            node("wds_profile_picture","0/1/5"),node("wds_dual_profile_photo","0/1/5/1","","Market"),
            node("wds_dual_profile_photo","0/1/5/2","","You"),node("status_playback_video","0/1/1/1"),
            node("group_status_poster_bottom_bar","0/1/1/2"),node("views_pill","0/1/1/2/0"))
        fun result(a:TikTokSoundSelection.Frame)=WhatsAppStatusProof.proof(a,"offer",1000,6000,"Market",true)
        assertEquals("needs_video_artwork",result(f))
        val blank=node("caption","0/1/8")
        assertEquals("needs_video_artwork",result(f.copy(nodes=f.nodes+blank)))
        assertEquals("caption_mismatch",result(f.copy(nodes=f.nodes+blank.copy(description="different ad"))))
        assertEquals("caption_missing",result(f.copy(nodes=f.nodes+blank+blank.copy(path="0/1/9"))))
        val described=f.copy(nodes=f.nodes.map { if(it.id.endsWith("/date"))it.copy(text="",description="5s •") else it })
        assertEquals("needs_video_artwork",result(described))
        assertEquals("wrong_time",result(described.copy(nodes=described.nodes.map {
            if(it.id.endsWith("/date"))it.copy(text="1h") else it
        })))
        for(label in listOf("Now •","\u061cJust   now ·","\u200eJust now ·\u200f","5 seconds ago •","5\u202fsec •","\u200e5s\u200f •")) {
            val variant=f.copy(nodes=f.nodes.map { if(it.id.endsWith("/date"))it.copy(text=label) else it })
            assertEquals("needs_video_artwork",result(variant))
            assertEquals("owner_missing",WhatsAppStatusProof.proof(variant,"offer",1000,6000,"Other",true))
        }
        for(label in listOf("60s","5s extra","5 mins","5"))assertNull(WhatsAppStatusProof.videoAge(label))
        // Five seconds old after an upload delay remains only a candidate, never proof alone.
        assertEquals("needs_video_artwork",WhatsAppStatusProof.proof(f,"offer",1000,31000,"Market",true))
        assertEquals("wrong_time",WhatsAppStatusProof.proof(f,"offer",1000,32000,"Market",true))
        assertEquals("wrong_time",WhatsAppStatusProof.proof(f,"offer",6100,6000,"Market",true))
        val stale=f.copy(nodes=f.nodes.map { if(it.id.endsWith("/date")) it.copy(text="40s •") else it })
        assertEquals("wrong_time",WhatsAppStatusProof.proof(stale,"offer",1000,31000,"Market",true))
        assertEquals("owner_missing",WhatsAppStatusProof.proof(f,"offer",1000,6000,"Market",false))
        assertEquals("owner_missing",WhatsAppStatusProof.proof(f,"offer",1000,6000,"Market 2",true))
        for(id in listOf("views_pill","status_music_wave","group_status_poster_bottom_bar","status_playback_video"))
            assertEquals("owner_missing",result(f.copy(nodes=f.nodes.filterNot { it.id.endsWith("/"+id) })))
        for(label in listOf("2h •","20s •","unknown"))
            assertEquals("wrong_time",result(f.copy(nodes=f.nodes.map { if(it.id.endsWith("/date"))it.copy(text=label) else it })))
        assertEquals("owner_missing",result(f.copy(nodes=f.nodes.map { if(it.description=="You")it.copy(description="Other") else it })))
        assertEquals("upload_incomplete",result(f.copy(nodes=f.nodes+node("pending","0/1/8","Sending…"))))
        assertEquals("caption_mismatch",result(f.copy(nodes=f.nodes+node("caption","0/1/8","Another ad"))))
        val lines=listOf("Gold basket","45000","Amara")
        assertTrue(TikTokOwnStorySurface.matchesArtwork(lines,"Gold basket","45000","Amara"))
        assertFalse(TikTokOwnStorySurface.matchesArtwork(lines,"Gold basket","4500","Amara"))
        assertFalse(TikTokOwnStorySurface.matchesArtwork(lines,"Gold basket","45000",""))
    }

    @Test fun viewerCanBeRecheckedOnceOnlyAfterItReturnsToChat() {
        assertTrue(WhatsAppStatusProof.canInspectAgain(1,3500,12000,"no_viewer",false))
        assertTrue(WhatsAppStatusProof.canInspectAgain(1,4000,22000,"editor",false))
        for(stage in listOf("published","wrong_time","different_audience","upload_incomplete","owner_missing"))
            assertFalse(WhatsAppStatusProof.canInspectAgain(1,4000,15000,stage,false))
        assertFalse(WhatsAppStatusProof.canInspectAgain(1,4000,15000,"editor",true))
        assertFalse(WhatsAppStatusProof.canInspectAgain(2,4000,15000,"no_viewer",false))
        assertFalse(WhatsAppStatusProof.canInspectAgain(1,3000,15000,"no_viewer",false))
        assertFalse(WhatsAppStatusProof.canInspectAgain(1,4000,36000,"no_viewer",false))
    }
}
