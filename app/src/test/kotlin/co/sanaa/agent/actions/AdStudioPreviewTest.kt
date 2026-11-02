package co.sanaa.agent.actions

import android.graphics.BitmapFactory
import co.sanaa.agent.modules.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdStudioPreviewTest {
    @Test fun everySquareDesignRendersARealPreviewAndAHiddenPriceChangesTheRenderedArtwork() {
        val photo=AdStudioPreview.samplePhoto();val out=File("build/reports/ad-studio-review").apply {mkdirs()}
        for(design in SquareAdRotation.DESIGNS) {
            val ad=AmaraAdSpec("Office chair","UGX 120,000",null,"SAMPLE BUSINESS",template=design,format="photo",aspect="square")
            val frame=AdStudioPreview.frames(ad,listOf(photo)).single()
            val hidden=AdStudioPreview.frames(ad.copy(price="",studio=org.json.JSONObject().put("showPrice",false)),listOf(photo)).single()
            val bitmap=BitmapFactory.decodeByteArray(frame,0,frame.size)
            assertEquals(360,bitmap.width);assertEquals(360,bitmap.height);bitmap.recycle()
            assertFalse(frame.contentEquals(hidden))
            val noLink=AdStudioPreview.frames(ad.copy(whatsapp="+256700000000",studio=org.json.JSONObject().put("showLink",false)),listOf(photo)).single()
            val linked=AdStudioPreview.frames(ad.copy(whatsapp="+256700000000"),listOf(photo)).single()
            assertFalse(linked.contentEquals(noLink))
            out.resolve("$design.jpg").writeBytes(frame);out.resolve("$design-no-price.jpg").writeBytes(hidden)
        }
    }
    @Test fun videoPreviewRendersOpeningOfferingAndClosingInsteadOfAPhotoPlaceholder() {
        val motion=AmaraMotionPlan("photo-reveal","Make a strong first impression.","Blue fabric.","How may we help?","description")
        val ad=AmaraAdSpec("Office chair","UGX 120,000",null,"SAMPLE BUSINESS",motion=motion,attentionHook=motion.hook)
        val frames=AdStudioPreview.frames(ad,listOf(AdStudioPreview.samplePhoto()))
        assertEquals(3,frames.size);assertFalse(frames[0].contentEquals(frames[1]))
        frames.forEach {val b=BitmapFactory.decodeByteArray(it,0,it.size);assertEquals(360,b.width);assertEquals(640,b.height);b.recycle()}
    }
}
