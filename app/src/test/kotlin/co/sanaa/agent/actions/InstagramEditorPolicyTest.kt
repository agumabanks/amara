package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class InstagramEditorPolicyTest {
 @Test fun prefilledCaptionIsRecognizedOnlyInFinalEditor() { assertTrue(InstagramEditorPolicy.captionEditor(listOf("New reel","Share"),"Exact ad","Exact ad"));assertFalse(InstagramEditorPolicy.captionEditor(listOf("Search"),"Exact ad","Exact ad"));assertFalse(InstagramEditorPolicy.captionEditor(listOf("Next"),"Exact ad","Exact ad")) }
 @Test fun exactHintNeedsAnEditableField() { assertTrue(InstagramEditorPolicy.captionEditor(listOf("Write a caption…"),"","Ad"));assertFalse(InstagramEditorPolicy.captionEditor(listOf("Write a caption…"),null,"Ad")) }
 @Test fun multilineCaptionNeedsOneFullElement() { val caption="Offering\nPrice\nContact";assertTrue(InstagramEditorPolicy.exactCaption(listOf(caption),caption));assertFalse(InstagramEditorPolicy.exactCaption(caption.lines(),caption));assertFalse(InstagramEditorPolicy.exactCaption(listOf("Offering"),caption)) }
 @Test fun chooserNeverSharesOrChangesFormat() { assertEquals("Post",InstagramEditorPolicy.next(listOf("Post","Reel"),false));assertEquals("Reel",InstagramEditorPolicy.next(listOf("Post","Reel"),true));assertNull(InstagramEditorPolicy.next(listOf("New reel","Share","Next"),true)) }
}
