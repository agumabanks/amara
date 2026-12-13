package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class TikTokCommentEntryChoiceTest {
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
