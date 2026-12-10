package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class InstagramPublicationCaptionPolicyTest {
    private val caption="Men's Fashion Shoes — UGX 270,000 / pc\n\nTake a closer look.\nWhatsApp: +256706272481\n#soko24 #FashionShoes"
    private fun node(text:String?=null,description:String?=null,visible:Boolean=true,editable:Boolean=false)=
        InstagramPublicationCaptionPolicy.Node(text,description,visible,editable)
    @Test fun completeMultilineContentDescriptionMatchesPublishedReel() {
        assertTrue(InstagramPublicationCaptionPolicy.exact(listOf(node(description=caption)),caption))
        assertTrue(InstagramPublicationCaptionPolicy.exact(listOf(node(text=caption)),caption))
    }
    @Test fun hiddenOrEditableValuesCannotProvePublication() {
        assertFalse(InstagramPublicationCaptionPolicy.exact(listOf(node(description=caption,visible=false)),caption))
        assertFalse(InstagramPublicationCaptionPolicy.exact(listOf(node(text=caption,editable=true)),caption))
    }
    @Test fun fragmentsAndSimilarCreativeNeverBecomeAnExactCaption() {
        assertFalse(InstagramPublicationCaptionPolicy.exact(caption.lines().map { node(text=it) },caption))
        assertFalse(InstagramPublicationCaptionPolicy.exact(listOf(node(description=caption.replace("#FashionShoes","#LeatherFormalShoes"))),caption))
        assertFalse(InstagramPublicationCaptionPolicy.exact(listOf(node(description=caption.take(45)+"…")),caption))
        assertFalse(InstagramPublicationCaptionPolicy.exact(listOf(node(text="")),""))
    }
    @Test fun onlyLineEndingNormalizationIsAccepted() {
        assertTrue(InstagramPublicationCaptionPolicy.exact(listOf(node(description=caption.replace("\n","\r\n"))),caption))
        assertFalse(InstagramPublicationCaptionPolicy.exact(listOf(node(description=caption+" extra")),caption))
    }
}
