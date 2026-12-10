package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.AmaraMotionPlan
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
class AmaraGalleryClosingTest {
    private fun ad() = AmaraAdSpec("Date Stamp", "UGX 85,000 / Pc", "+256706272481", "Sanaa Media",
        background=1, motion=AmaraMotionPlan("editorial-cuts", "Date Stamp", "UGX 85,000 / Pc",
            "Confirm availability.", "price", design="spotlight"))

    @Test fun threePhotosAppearBeforeOfferRecapAndSeparateBrandEnding() {
        val colors=listOf(Color.RED,Color.BLUE,Color.YELLOW)
        val photos=colors.map { color -> Bitmap.createBitmap(300,300,Bitmap.Config.ARGB_8888).apply { eraseColor(color) } }
        val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        val scene=AmaraMotionScene(ad(),photos)
        for ((index,time) in listOf(1f,4f,7f).withIndex()) {
            scene.draw(Canvas(frame),time)
            assertEquals("Gallery photo $index must be visible",colors[index],frame.getPixel(326,500))
        }
        scene.draw(Canvas(frame),11.9f)
        assertEquals("Product recap precedes the brand ending",Color.YELLOW,frame.getPixel(326,500))
        scene.draw(Canvas(frame),14.9f)
        assertNotEquals("Brand ending is a separate final beat",Color.YELLOW,frame.getPixel(326,500))
        assertEquals(15,AmaraMotionScene.durationSeconds(ad()))
        assertEquals(12,AmaraMotionScene.durationSeconds(ad().copy(motion=ad().motion!!.copy(version=AmaraMotionPlan.REFERENCE_VERSION))))
        photos.forEach(Bitmap::recycle);frame.recycle()
    }

    @Test fun galleryFallbackMustMeetTheRequestedPhotoCount() {
        val urls=listOf("first","broken","second","third","fourth")
        val result=TikTokPhotoSelection.decode("first",urls,4,minimum=3) {
            if(it=="broken")error("Invalid photo") else it
        }
        assertEquals(listOf("first","second","third","fourth"),result)
        assertThrows(IllegalStateException::class.java) {
            TikTokPhotoSelection.decode("first",listOf("second","broken"),4,minimum=3) {
                if(it=="broken")error("Invalid photo") else it
            }
        }
    }

    @Test fun renderThreeCataloguePhotosThenClosingPreview() {
        val photos=(0..2).map { BitmapFactory.decodeFile("../artifacts/defence-migration-20260909/gallery-$it.img")!! }
        val out=File("build/reports/gallery-closing-v15").apply { mkdirs() }
        val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        val scene=AmaraMotionScene(ad(),photos)
        for(i in 0 until 360) {
            scene.draw(Canvas(frame),i/24f)
            out.resolve("%03d.png".format(i)).outputStream().use { frame.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        photos.forEach(Bitmap::recycle);frame.recycle()
    }
}
