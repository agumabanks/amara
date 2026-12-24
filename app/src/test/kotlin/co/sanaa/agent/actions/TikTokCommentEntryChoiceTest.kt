package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class TikTokCommentEntryChoiceTest {
    @Test fun nativePhoneOverlayRequiresTheEmptySheetAndAnExplicitSendLabel() {
        val pkg=TikTokSoundSelection.PACKAGE
        val screen=TikTokSoundSelection.Bounds(0,0,720,1544)
        fun n(path:String,id:String,top:Int,bottom:Int)=TikTokSoundSelection.Node(path,path.substringBeforeLast('/',""),
            pkg,5,"$pkg:id/$id","android.widget.FrameLayout","","",screen.copy(top=top,bottom=bottom))
        val input=n("p/w/e","g4y",773,891).copy(className="android.widget.EditText",clickable=true,editable=true,text="Add comment...")
        val copy=input.copy(path="s/w/e",parent="s/w",bounds=screen.copy(top=1486),clickable=false)
        val button=n("p/f/b","elo",938,1010).copy(className="android.widget.Button",clickable=true,enabled=false,
            bounds=TikTokSoundSelection.Bounds(576,938,693,1010))
        val controls=listOf(n("s","k5d",379,1544),n("s/w","g4w",1468,1544),copy,n("s/c","g3s",379,487),
            n("s/c/x","ddr",402,465).copy(className="android.widget.ImageView",description="Close",clickable=true),
            n("p","jjo",664,1028),n("p/w","g4w",755,938),n("p/f","y4b",938,1019),
            n("p/f/a","nh2",938,1019).copy(description="Stickers"),
            n("p/f/m","n_s",938,1019).copy(description="Mention someone"),
            n("p/f/v","o1s",938,1019).copy(description="Microphone"))
        fun frame(nodes:List<TikTokSoundSelection.Node>)=TikTokSoundSelection.Frame(pkg,5,screen,nodes)
        val closedKeyboard=frame(controls.filter { it.path.startsWith("s/") || it.path=="s" }.map {
            if(it.path=="s/c/x")it.copy(bounds=it.bounds.copy(left=634,right=697)) else it })
        assertEquals("Close",TikTokCommentSheetReturn.close(closedKeyboard,true)?.description)
        assertNull(TikTokCommentSheetReturn.close(closedKeyboard,false))
        assertNull(TikTokCommentSheetReturn.close(closedKeyboard.copy(nodes=closedKeyboard.nodes+input),true))
        val before=frame(controls+input+button)
        val send=button.copy(enabled=true,description="Send")
        val typed=controls+input.copy(text="Response")
        fun bind(after:List<TikTokSoundSelection.Node>)=TikTokPhotoCommentComposer.boundSend(before,frame(after),"Response")
        assertTrue(TikTokPhotoCommentComposer.canLeaveEmpty(before,true))
        assertEquals(send,bind(typed+send))
        assertNull(bind(typed+send.copy(description="")))
        assertNull(bind(typed+send.copy(description="Share")))
        assertNull(bind(typed+send.copy(path="p/f/other")))
        assertNull(bind(typed-copy+copy.copy(text="Draft")+send))
        assertNull(bind(typed-copy+send))
        assertNull(bind(typed+send+send))
        assertNull(bind(typed+send.copy(windowId=8)))
        val count=n("s/h/y","y4x",386,478).copy(className="android.widget.TextView",text="18 comments")
        val single=controls-copy-controls.single { it.path=="s/w" }+count
        val opened=frame(single+input+button)
        val ready=single+input.copy(text="Response")+send
        fun verify(nodes:List<TikTokSoundSelection.Node>)=TikTokPhotoCommentComposer.boundSend(opened,frame(nodes),"Response")
        assertTrue(TikTokPhotoCommentComposer.canLeaveEmpty(opened,true))
        assertEquals(send,verify(ready))
        assertNull(verify(ready-count))
        assertNull(verify(ready-count+count.copy(text="19 comments")))
        assertNull(verify(ready+copy))
        assertNull(verify(ready-send+send.copy(description="Share")))
        assertNull(verify(ready+input.copy(path="other")))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(frame(single+input),true))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(frame(single-count+input+button),true))
    }

    @Test fun currentPhoneFeedRequiresTheExactCommentAction() {
        val id=TikTokSoundSelection.PACKAGE+":id/g_d"
        fun matches(label:String)=TikTokCommentEntryChoice.observedCommentButton(id,"android.widget.Button",label)
        assertTrue(matches("Read or add comments. 14 comments"))
        assertFalse(matches("14 comments"))
        assertFalse(matches("Reply to comment"))
        assertFalse(matches("Share video"))
        assertFalse(matches(""))
        assertEquals(TikTokCommentEntryChoice.Choice.NONE,TikTokCommentEntryChoice.choose(2,1))
    }

    @Test fun visibleSheetCountAcceptsOnlyANativeCountLabel() {
        assertTrue(TikTokCommentEntryChoice.visibleCommentCount("\u2068134 comments\u2069"))
        assertTrue(TikTokCommentEntryChoice.visibleCommentCount("1.4K comments"))
        assertTrue(TikTokCommentEntryChoice.visibleCommentCount("1 comment"))
        assertFalse(TikTokCommentEntryChoice.visibleCommentCount("134 comments on another post"))
        assertFalse(TikTokCommentEntryChoice.visibleCommentCount("Read or add comments. 134 comments"))
    }
    @Test fun observedButtonRequiresExactSemanticLabelAndIdentity() {
        val id = "${TikTokSoundSelection.PACKAGE}:id/eq2"
        assertTrue(TikTokCommentEntryChoice.observedCommentButton(id, "android.widget.Button", "Read or add comments. 1,315 comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(id, "android.widget.Button", "Share. 1,315 comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton("other:id/eq2", "android.widget.Button", "Read or add comments. 1,315 comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(id, "android.widget.TextView", "Read or add comments. 1,315 comments"))
    }
    @Test fun specificCommentAndInlinePromptDoNotCreateFalseAmbiguity() {
        assertEquals(TikTokCommentEntryChoice.Choice.SPECIFIC,TikTokCommentEntryChoice.choose(1,1))
    }
    @Test fun novemberVideoCommentButtonKeepsExactRoleAndLabelChecks() {
        val id="${TikTokSoundSelection.PACKAGE}:id/eqn"
        assertTrue(TikTokCommentEntryChoice.observedCommentButton(id,"android.widget.Button","Read or add comments. 22 comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(id,"android.widget.Button","Share. 22 comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(id,"android.widget.ImageView","Read or add comments. 22 comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton("other:id/eqn","android.widget.Button","Read or add comments. 22 comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton("${TikTokSoundSelection.PACKAGE}:id/unknown","android.widget.Button","Read or add comments. 22 comments"))
        assertTrue("eqn" in TikTokCommentEntryChoice.OBSERVED_BUTTON_IDS)
    }
    @Test fun tabletPublicCommentRequiresTheSpecificButtonAndFreshSemanticLabel() {
        val id = TikTokSoundSelection.PACKAGE+":id/exn"
        val label = "Read or add comments. 1 comment"
        val button="android.widget.Button"
        assertTrue(TikTokCommentEntryChoice.observedCommentButton(id,button,label))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(id,button,"Reply to comment"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(id,button,"Add comment..."))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(id,button,"Share video"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(id,"android.widget.EditText",label))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton("other:id/exn",button,label))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(TikTokSoundSelection.PACKAGE+":id/es8",button,label))
        assertEquals(TikTokCommentEntryChoice.Choice.NONE,TikTokCommentEntryChoice.choose(2,0))
    }

    @Test fun current4804CommentButtonKeepsExactRoleAndLabelChecks() {
        val id = "${TikTokSoundSelection.PACKAGE}:id/ex0"
        assertTrue(TikTokCommentEntryChoice.observedCommentButton(id, "android.widget.Button", "Read or add comments. 674 comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(id, "android.widget.Button", "Like video. 674 likes"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton(id, "android.widget.ImageView", "Read or add comments. 674 comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton("other:id/ex0", "android.widget.Button", "Read or add comments. 674 comments"))
    }

    @Test fun observedButtonAcceptsSingularCompactAndUncountedCommentLabels() {
        val id = "${TikTokSoundSelection.PACKAGE}:id/eqn"
        for (label in listOf("Read or add comments. 1 comment", "Read or add comments. 1.2K comments",
            "Read or add comments. 1 234 comments.", "Read or add comments. No comments", "Read or add comments.")) {
            assertTrue(label, TikTokCommentEntryChoice.observedCommentButton(id, "android.widget.Button", label))
        }
        for (label in listOf("Comments", "Read or add comments. Share", "Read or add comments. 8 likes")) {
            assertFalse(label, TikTokCommentEntryChoice.observedCommentButton(id, "android.widget.Button", label))
        }
    }

    @Test fun multipleSpecificControlsNeverChooseByPosition() {
        assertEquals(TikTokCommentEntryChoice.Choice.NONE,TikTokCommentEntryChoice.choose(2,1))
    }
    @Test fun genericUpvoteAreaIsNotACommentControl() {
        assertFalse(TikTokCommentEntryChoice.inlineCommentLabel(listOf("Upvote","Like","12")))
        assertEquals(TikTokCommentEntryChoice.Choice.NONE,TikTokCommentEntryChoice.choose(0,0))
    }
    @Test fun uniqueExplicitInlinePromptCanOpenTheCommentSheet() {
        assertTrue(TikTokCommentEntryChoice.inlineCommentLabel(listOf("Add comment…")))
        assertEquals(TikTokCommentEntryChoice.Choice.INLINE,TikTokCommentEntryChoice.choose(0,1))
    }
    @Test fun duplicateInlinePromptsRemainHeld() {
        assertEquals(TikTokCommentEntryChoice.Choice.NONE,TikTokCommentEntryChoice.choose(0,2))
    }

    @Test fun tabletCommentFocusRequiresOneEmptySheetEditor() {
        val p=TikTokSoundSelection.PACKAGE
        val box=TikTokSoundSelection.Bounds(0,0,800,1280)
        fun n(id:String,path:String,top:Int,bottom:Int,text:String="")=TikTokSoundSelection.Node(
            path,path.substringBeforeLast('/'),p,2,"$p:id/$id","android.widget.TextView",text,"",box.copy(top=top,bottom=bottom))
        val editor=n("es8","0/1/2/0",980,1080,"Add comment...").copy(className="android.widget.EditText",
            editable=true,clickable=true)
        val header=n("title","0/1/0",300,400,"31 comments")
        val f=TikTokSoundSelection.Frame(p,2,box,listOf(n("sheet","0/1",300,1110),header,
            n("es6","0/1/2",980,1080),editor))
        fun choice(a:TikTokSoundSelection.Frame)=TikTokCommentEntryChoice.tabletSheet(a,true)
        assertEquals(editor,choice(f))
        assertNull(TikTokCommentEntryChoice.tabletSheet(f,false))
        assertNull(choice(f.copy(nodes=f.nodes-header)))
        assertNull(choice(f.copy(nodes=f.nodes+editor.copy(path="0/1/2/1"))))
        assertNull(choice(f.copy(packageName="foreign")))
        for(other in listOf(editor.copy(text="draft"),editor.copy(clickable=false),editor.copy(enabled=false),
            editor.copy(windowId=3),editor.copy(id="$p:id/input")))
            assertNull(choice(f.copy(nodes=f.nodes-editor+other)))
    }
}
