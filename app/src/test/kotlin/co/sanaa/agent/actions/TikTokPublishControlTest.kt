package co.sanaa.agent.actions

import co.sanaa.agent.actions.TikTokSoundSelection.Bounds
import co.sanaa.agent.actions.TikTokSoundSelection.Frame
import co.sanaa.agent.actions.TikTokSoundSelection.Node
import org.junit.Assert.*
import org.junit.Test

class TikTokPublishControlTest {
    private val pkg = TikTokSoundSelection.PACKAGE
    private val caption = "Custom business cards"
    private val editor = Node("0/0","0",pkg,7,"caption","android.widget.EditText",
        caption,"",Bounds(20,30,300,120),editable=true)
    private val post = Node("0/1","0",pkg,7,"publish","android.widget.Button",
        "Post","",Bounds(340,700,600,780),clickable=true)
    private val before = Frame(pkg,7,Bounds(0,0,720,1280),listOf(editor,post))

    @Test fun anOldHintFlagCannotOverwriteSomeoneElsesCaption() {
        assertTrue(TikTokPublishControl.maySetCaption("", "Description", false, caption))
        assertTrue(TikTokPublishControl.maySetCaption("Description", "Description", true, caption))
        assertTrue(TikTokPublishControl.maySetCaption(caption, "", false, caption))
        assertFalse(TikTokPublishControl.maySetCaption("Description", "Description", false, caption))
        assertFalse(TikTokPublishControl.maySetCaption("My draft", "Description", true, caption))
        assertFalse(TikTokPublishControl.maySetCaption("Search", "Search", true, caption))
    }

    @Test fun onlyTheSameWindowCaptionAndExactControlCanPublish() {
        assertEquals(post, TikTokPublishControl.recheck(before, before, caption, null))
        for (frame in listOf(before.copy(windowId=8), before.copy(packageName="other"),
            before.copy(nodes=listOf(editor.copy(text="Someone else's draft"),post)),
            before.copy(nodes=listOf(editor.copy(path="0/5"),post)),
            before.copy(nodes=listOf(editor,post.copy(text="Post, later"))),
            before.copy(nodes=listOf(editor,post.copy(enabled=false))),
            before.copy(nodes=listOf(editor,post,post.copy(path="0/3"))),
            before.copy(nodes=listOf(editor,post,post.copy(path="0/4",text="Account warning",enabled=false))))) {
            assertNull(TikTokPublishControl.recheck(before, frame, caption, null))
        }
    }

    @Test fun aMissingAcknowledgementLeavesOneUncertainAttempt() {
        var calls = 0
        assertThrows(IllegalStateException::class.java) {
            TikTokPublishControl.dispatch { calls++; false }
        }
        assertEquals(1,calls)
    }
}
