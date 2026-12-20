package co.sanaa.agent.actions

import co.sanaa.agent.actions.TikTokSoundSelection.Bounds
import co.sanaa.agent.actions.TikTokSoundSelection.Frame
import co.sanaa.agent.actions.TikTokSoundSelection.Node
import org.junit.Assert.*
import org.junit.Test

/** Synthetic OPPO closed-keyboard sheet. The header overlaps the first row by 9 px. */
class TikTokPhoneCommentSheetTest {
    private val p = TikTokSoundSelection.PACKAGE
    private val screen = Bounds(0,0,720,1600)
    private fun n(path: String, id: String, bounds: Bounds, text: String = "", type: String = "FrameLayout") =
        Node(path,path.substringBeforeLast('/', ""),p,7,"$p:id/$id","android.widget.$type",text,"",bounds)
    private val editor = n("s/b/w/e","g4y",Bounds(163,1486,412,1553),"Add comment...","EditText")
        .copy(clickable=true, editable=true)
    private val author = n("s/b/l/i/r/a","title",Bounds(136,496,392,532),"Example","Button").copy(clickable=true)
    private val row = Bounds(0,478,720,661)
    private val original = Frame(p,7,screen,listOf(
        n("s","k5d",Bounds(0,379,720,1600)),
        n("s/c","g3s",Bounds(0,379,697,487)),
        n("s/c/x","ddr",Bounds(634,402,697,465),type="ImageView").copy(description="Close",clickable=true),
        n("s/h","y4y",Bounds(0,386,720,478)),
        n("s/h/n","y4x",Bounds(209,386,429,478),"18 comments","TextView"),
        n("s/b","k5d",Bounds(0,478,720,1600)),
        n("s/b/l","vnu",Bounds(0,478,720,1467)),n("s/b/l/i","ogh",row),n("s/b/l/i/r","glc",row),author,
        n("s/b/l/i/r/b","go7",Bounds(136,537,693,589),"Example response","TextView"),
        n("s/b/l/i/r/d","g9m",Bounds(136,594,340,634)),
        n("s/b/l/i/r/d/t","g9j",Bounds(136,597,213,631),"3s ago","TextView"),
        n("s/b/w","g4w",Bounds(0,1468,720,1600)),editor
    ))
    private fun change(id: String, transform: (Node) -> Node) = original.copy(nodes = original.nodes.map {
        if (it.id == "$p:id/$id") transform(it) else it
    })
    private fun focus(frame: Frame) = TikTokCommentEntryChoice.phoneSheet(frame,true)
    private fun locate(frame: Frame) = TikTokRecentComment.author(frame,7,"Example response",true)

    @Test fun onlyAnEmptyBoundSheetCanRequestFocusAndNeverSend() {
        assertEquals(editor,focus(original))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(original,true))
        assertNull(TikTokPhotoCommentComposer.send(original,"Example response"))
        assertNull(TikTokCommentEntryChoice.phoneSheet(original,false))
        assertNull(focus(change("g4y") { it.copy(text="Draft") }))
        assertNull(focus(change("g4y") { it.copy(clickable=false) }))
        assertNull(focus(change("y4x") { it.copy(text="18 shares") }))
        assertNull(focus(change("ddr") { it.copy(description="Share") }))
        assertNull(focus(change("y4y") { it.copy(windowId=8) }))
        assertNull(focus(change("g4w") { it.copy(enabled=false) }))
        for (extra in listOf(editor, n("x","jjo",screen),n("x","elo",screen).copy(enabled=false),
            n("x","x",screen,"Replying to Example"), n("x","x",screen).copy(clickLabel="Send comment")))
            assertNull(focus(original.copy(nodes=original.nodes+extra)))
    }

    @Test fun exposedCreatorAndCaptionCannotDisagreeWithThePostBehindTheSheet() {
        val creator = n("feed/a","title",screen,"Example creator")
        val caption = n("feed/b","desc",screen,"Example original caption")
        fun conflicts(vararg extra: Node) = TikTokRecentComment.conflicts(
            original.copy(nodes=original.nodes+extra),"Example creator","Example original caption")
        assertFalse(conflicts())
        assertFalse(conflicts(creator,caption))
        assertTrue(conflicts(creator.copy(text="Other"),caption))
        assertTrue(conflicts(creator,caption.copy(text="Other caption")))
        assertTrue(conflicts(creator,caption,creator.copy(id="$p:id/user_name",text="Other")))
    }

    @Test fun recentTopLevelRowRequiresTheExactResponseAndAnUnambiguousAuthor() {
        assertEquals(author,locate(original))
        assertNull(locate(change("go7") { it.copy(text="example RESPONSE") }))
        assertNull(locate(change("g9j") { it.copy(text="3m ago") }))
        assertNull(locate(change("g9m") { it.copy(parent="another") }))
        assertNull(locate(change("ogh") { it.copy(id="$p:id/nestedReply") }))
        assertNull(locate(change("title") { it.copy(clickable=false) }))
        assertNull(locate(change("g9j") { it.copy(description="Posting failed. Tap to retry") }))
        assertNull(locate(change("y4x") { it.copy(windowId=9) }))
        assertNull(locate(original.copy(nodes=original.nodes + n("foreign","fcn",row,"Example response"))))
    }
}
