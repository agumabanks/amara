package co.sanaa.agent.actions

import co.sanaa.agent.actions.TikTokSoundSelection.Bounds
import co.sanaa.agent.actions.TikTokSoundSelection.Frame
import co.sanaa.agent.actions.TikTokSoundSelection.Node
import org.junit.Assert.*
import org.junit.Test

class TabletReaderTest {
    private val p=TikTokSoundSelection.PACKAGE
    private val screen=Bounds(0,0,800,1280)
    private fun n(path:String,id:String,b:Bounds,t:String="",desc:String="",type:String="FrameLayout",click:Boolean=false)=
        Node(path,path.substringBeforeLast('/',""),p,7,"$p:id/$id","android.widget.$type",t,desc,b,clickable=click,editable=id=="es8")
    private val panel=Bounds(0,439,800,1216)
    private val header=Bounds(0,493,800,552)
    private val close=n("0/h/a/r/c","c27",Bounds(757,509,784,536),desc="Close",type="ImageView",click=true)
    private val editor=n("0/f/e","es8",Bounds(96,1147,618,1188),"Add comment...",type="EditText")
    private val sheet=listOf(
        n("0","ofq",panel),n("0/h","euu",header),n("0/h/a","eut",header),n("0/h/a/w","wty",header),
        n("0/h/a/w/n","wtx",Bounds(300,493,451,552),"23 comments",type="TextView"),
        n("0/h/a/r","er3",header),close,n("0/f","es6",Bounds(0,1136,800,1216)),editor)
    private fun frame(nodes:List<Node>)=Frame(p,7,screen,nodes)
    @Test fun bareCommentsIsOnlyAcceptedOnTheCompleteEmptyTabletReader() {
        val bare=sheet.map { when(it.id) {
            "$p:id/wtx" -> it.copy(text="Comments")
            editor.id -> it.copy(clickable=true)
            else -> it
        } }
        assertFalse(TikTokCommentEntryChoice.visibleCommentCount("Comments"))
        assertEquals(close,TikTokCommentSheetReturn.close(frame(bare),true))
        assertEquals(editor.path,TikTokCommentEntryChoice.tabletSheet(frame(bare),true)?.path)
        for (invalid in listOf(bare-close,bare+close,
            bare.map { if(it.id==editor.id) it.copy(text="My draft") else it },
            bare.map { if(it.id=="$p:id/wtx") it.copy(clickable=true) else it },
            bare.map { if(it==close) it.copy(windowId=8) else it })) {
            assertNull(TikTokCommentSheetReturn.close(frame(invalid),true))
            assertNull(TikTokCommentEntryChoice.tabletSheet(frame(invalid),true))
        }
        assertNull(TikTokCommentEntryChoice.tabletSheet(frame(bare),false))
    }

    @Test fun onlySheetCloseIsEligibleWithTwoIdenticalIds() {
        val back=close.copy(path="1/b",parent="1",description="",bounds=Bounds(5,32,74,101))
        assertEquals(close,TikTokCommentSheetReturn.close(frame(sheet+back),true))
        for(part in sheet) {
            assertNull(TikTokCommentSheetReturn.close(frame(sheet-part+back),true))
            assertNull(TikTokCommentSheetReturn.close(frame(sheet-part+part.copy(windowId=8)),true))
        }
    }
    @Test fun draftDialogForeignControlAndMissingHintBlockDismissal() {
        assertNull(TikTokCommentSheetReturn.close(frame(sheet),false))
        for(other in listOf(editor.copy(text="My draft"),editor.copy(text=""),editor.copy(parent="other")))
            assertNull(TikTokCommentSheetReturn.close(frame(sheet-editor+other),true))
        for(extra in listOf(close,editor,n("d","dialog",screen,type="Dialog"),n("c","i8a",screen),
                n("q","send",screen,desc="Send")))
            assertNull(TikTokCommentSheetReturn.close(frame(sheet+extra),true))
    }
    @Test fun receiptRequiresOneRecentRowInTheBoundReader() {
        val author=n("0/r/a","title",Bounds(75,563,124,586),"Name",type="Button",click=true)
        val time=n("0/r/t","ewt",Bounds(75,620,118,652),"3s ago")
        val response=n("0/r/b","fcn",Bounds(75,589,784,619),"Response")
        val rows=sheet+listOf(n("0/r","f_p",Bounds(0,552,800,659)),author,time,response)
        fun locate(nodes:List<Node>)=TikTokRecentComment.author(frame(nodes),7,"Response",true)
        assertEquals(author,locate(rows))
        assertNull(locate(rows+response))
        assertNull(locate(rows-time+time.copy(text="1h ago")))
        assertNull(locate(rows-close))
    }
    @Test fun tabletComposerRequiresEmptyHintThenExactTextAndLabelledSend() {
        val footer=Bounds(8,702,784,750)
        val field=editor.copy(path="2/e/f",parent="2/e",bounds=Bounds(96,603,765,674),clickable=true)
        val controls=listOf(n("2","i8a",Bounds(0,533,800,755)),n("2/e","es6",Bounds(0,592,800,702)),
            n("2/g","wtb",footer),n("2/g/1","m61",footer,desc="Stickers"),
            n("2/g/2","lyo",footer,desc="Mention someone"),n("2/g/3","mpr",footer,desc="Microphone"))
        val before=frame(controls+field)
        assertTrue(TikTokPhotoCommentComposer.canLeaveEmpty(before,true))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(before,false))
        val send=n("2/g/s","native",Bounds(699,702,750,750),desc="Send",type="Button",click=true)
        val typed=controls+field.copy(text="Response")
        fun bind(nodes:List<Node>)=TikTokPhotoCommentComposer.boundSend(before,frame(nodes),"Response")
        assertEquals(send,bind(typed+send))
        val replaced=typed.filterNot { it.id.endsWith("/mpr") } + send
        assertEquals(send,bind(replaced))
        assertNull(TikTokPhotoCommentComposer.send(frame(replaced),"Response"))
        assertNull(bind(replaced-send))
        assertNull(bind(replaced+send))
        assertNull(bind(replaced.filterNot { it.id.endsWith("/m61") }))
        assertNull(bind(replaced.map { if(it.editable)it.copy(text="Other") else it }))
        assertNull(TikTokPhotoCommentComposer.boundSend(before,frame(replaced).copy(windowId=9),"Response"))
        assertNull(bind(typed+send.copy(description="")))
        val textButton=send.copy(id="$p:id/d9s",bounds=Bounds(715,702,784,745),description="",text="Send")
        assertNull(bind(typed+textButton.copy(text="")))
        val action=textButton.copy(text="",clickLabel="Send comment")
        assertEquals(action,bind(typed+action))
        assertNull(bind(typed+action.copy(description="Share")))
        assertNull(bind(typed+action.copy(clickLabel="Send message")))
        assertNull(bind(typed+action.copy(clickLabel="Post")))
        assertNull(bind(typed+textButton.copy(clickLabel="Share")))
        assertNull(bind(typed+action+send))
        assertNull(bind(typed+action.copy(parent="0")))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(frame(controls+field+action),true))
        val explicit=textButton.copy(text="",description="Post comment")
        assertEquals(explicit,bind(typed+explicit))
        assertNull(bind(typed+textButton.copy(description="Share")))
        assertNull(bind(typed+textButton.copy(enabled=false)))
        assertNull(bind(typed+textButton+send))
        assertNull(bind(typed+textButton.copy(windowId=8)))
        assertNull(bind(typed+textButton.copy(clickable=false)))
        assertEquals(textButton,bind(typed+textButton))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(frame(controls+field+textButton),true))
        assertNull(bind(typed+send+send))
        assertNull(bind(typed+send.copy(parent="0")))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(frame(typed),true))
    }
    @Test fun delayedStoryRefreshRetainsOriginalEvidenceBudget() {
        assertEquals(10000L,TikTokOwnStorySurface.recheckDelay(9000,20000))
        assertEquals(3000L,TikTokOwnStorySurface.recheckDelay(32000,42000))
        assertEquals(1000L,TikTokOwnStorySurface.recheckDelay(49000,80000))
    }

    @Test fun retainedTabletTextIsHeldForReviewWithoutClosingTheReader() {
        val draft=frame(sheet-editor+editor.copy(text="Unsent response"))
        assertTrue(TikTokCommentSheetReturn.retainedDraft(draft,false))
        assertNull(TikTokCommentSheetReturn.close(draft,false))
        assertFalse(TikTokCommentSheetReturn.retainedDraft(frame(sheet),true))
        assertFalse(TikTokCommentSheetReturn.retainedDraft(frame(sheet),false))
        assertFalse(TikTokCommentSheetReturn.retainedDraft(draft.copy(windowId=9),false))
        val message=TikTokDraftResume.COMMENT_MESSAGE
        val observation=co.sanaa.agent.modules.TikTokCommunityObservation
        assertEquals(co.sanaa.agent.core.work.WorkStatus.ESCALATED,observation.status("",message))
        assertFalse(observation.failure("",message)!!.recoverable)
    }
}
