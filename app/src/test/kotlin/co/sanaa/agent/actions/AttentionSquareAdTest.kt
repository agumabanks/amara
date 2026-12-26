package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttentionSquareAdTest {
    @Test fun videoOpensWithTheHumanHookThenReturnsToTheExactOffering() {
        val photo=Bitmap.createBitmap(300,300,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.RED)}
        val motion=AmaraMotionPlan("photo-reveal","Put your name on the work.","UGX 85,000",
            "Confirm availability.","price")
        val ad=AmaraAdSpec("Date Stamp","UGX 85,000","+256700000001","Synthetic Studio",
            format="video",motion=motion,attentionHook=motion.hook)
        fun frame(value:AmaraAdSpec,t:Float)=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888).also {
            AmaraConversionScene(value,listOf(photo)).draw(Canvas(it),t)
        }
        val opening=frame(ad,0f);val plainOpening=frame(ad.copy(attentionHook=""),0f)
        val offer=frame(ad,3f);val plainOffer=frame(ad.copy(attentionHook=""),3f)
        assertFalse(opening.sameAs(plainOpening))
        assertTrue("After the opening, the exact offering and contact remain",offer.sameAs(plainOffer))
        val out=File("build/reports/attention-first-review").apply{mkdirs()}
        out.resolve("portrait-opening.png").outputStream().use {opening.compress(Bitmap.CompressFormat.PNG,100,it)}
        out.resolve("portrait-offer.png").outputStream().use {offer.compress(Bitmap.CompressFormat.PNG,100,it)}
        listOf(opening,plainOpening,offer,plainOffer,photo).forEach(Bitmap::recycle)
    }

    @Test fun attentionFirstCardsRenderAcrossDesignsWithoutLosingTheContactPanel() {
        val source=File("../artifacts/defence-migration-20260909/gallery-0.img").readBytes()
        val out=File("build/reports/attention-first-review").apply {mkdirs()}
        for(design in SquareAdRotation.DESIGNS) for(theme in 0..1) {
            val ad=AmaraAdSpec("Date Stamp","UGX 85,000 / Pc","+256700000001","Synthetic Studio",
                template=design,background=theme,format="photo",aspect="square",attentionHook="Put your name on the work.")
            val encoded=AmaraAdRenderer.render(source,ad)
            val image=BitmapFactory.decodeByteArray(encoded,0,encoded.size)
            val plainBytes=AmaraAdRenderer.render(source,ad.copy(attentionHook=""))
            val plain=BitmapFactory.decodeByteArray(plainBytes,0,plainBytes.size)
            assertEquals(1080,image.width);assertEquals(1080,image.height);assertFalse(image.sameAs(plain))
            val changedBytes=AmaraAdRenderer.render(source,ad.copy(whatsapp="+256700000002"))
            val changed=BitmapFactory.decodeByteArray(changedBytes,0,changedBytes.size)
            val contactDiff=(935 until 995 step 3).sumOf { y -> (105 until 960 step 3).count { x -> image.getPixel(x,y)!=changed.getPixel(x,y) } }
            assertTrue("Enquiry number remains visible in $design/$theme",contactDiff>15)
            out.resolve("$design-$theme.jpg").writeBytes(encoded)
            image.recycle();plain.recycle();changed.recycle()
        }
    }
}
