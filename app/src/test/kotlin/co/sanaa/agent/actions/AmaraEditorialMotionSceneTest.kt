package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AmaraEditorialMotionSceneTest {
    @Test fun allCutsRenderLongCopyAndKeepFeedControlsClear() {
        val photo=Bitmap.createBitmap(320,480,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.RED)}
        val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        for(service in listOf(false,true)) {
            val ad=AmaraAdSpec("Exhibition Booth Backdrop Printing", "From UGX 400,000", "+256706272481", "Sanaa Media",
                offeringType=if(service) "SERVICE" else "PRODUCT", motion=AmaraMotionPlan("kinetic",
                    "Before the conversation, they see your booth.","Share the booth size, venue and date.",
                    "Share the booth size, venue and date.","description",version=AmaraMotionPlan.EDITORIAL_VERSION))
            val scene=AmaraMotionScene(ad,listOf(photo))
            for(t in listOf(0f,.8f,2.39f,2.4f,3.6f,5.2f,6.8f,8f,9.2f,10f,11.9f)) {
                scene.draw(Canvas(frame),t)
                val background=frame.getPixel(719,1279)
                for(y in 1140 until 1280) for(x in 610 until 720) assertEquals(background,frame.getPixel(x,y))
            }
        }
        photo.recycle();frame.recycle()
    }
    @Test fun realCataloguePrivatePreviewFrames() {
        val input=File("../artifacts/readiness-motion173")
        if(!input.exists()) return
        for(name in listOf("product","service")) {
            val ad=AmaraAdSpec.fromJson(JSONObject(File(input,"$name-brief.json").readText()))
            require(ad.motion!!.version==AmaraMotionPlan.EDITORIAL_VERSION)
            val photo=requireNotNull(BitmapFactory.decodeFile(File(input,"$name-photo.jpg").path))
            val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888);val scene=AmaraMotionScene(ad,listOf(photo))
            val out=File("build/reports/motion173/$name").apply{mkdirs()}
            for((i,t) in listOf(0f,.8f,2.2f,3.6f,6.8f,9.2f,10.8f).withIndex()) {
                scene.draw(Canvas(frame),t)
                File(out,"frame-$i.png").outputStream().use {frame.compress(Bitmap.CompressFormat.PNG,100,it)}
            }
            photo.recycle();frame.recycle()
        }
    }
    @Test fun openingIsReadableMovingAndServiceCannotUseTheInputPhoto() {
        val photo=Bitmap.createBitmap(400,300,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.RED)}
        fun frame(service: Boolean,t: Float): Bitmap {
            val ad=AmaraAdSpec(if(service) "Logo Design" else "Self-inking Stamp","UGX 35,000",null,"Sanaa Media",
                offeringType=if(service) "SERVICE" else "PRODUCT",motion=AmaraMotionPlan("photo-reveal",
                    "Take a closer look.","Blue ink.","Confirm availability.","description",version=AmaraMotionPlan.EDITORIAL_VERSION))
            return Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888).also{AmaraMotionScene(ad,listOf(photo)).draw(Canvas(it),t)}
        }
        for(service in listOf(false,true)) {
            val first=frame(service,0f);val later=frame(service,.8f)
            val ink=(180 until 420 step 2).sumOf{y -> (48 until 606 step 2).count{x -> first.getPixel(x,y)==Color.rgb(20,22,24)}}
            assertTrue("Opening hook has substantial readable ink",ink>500)
            val changed=(0 until 1280 step 4).sumOf{y -> (0 until 720 step 4).count{x -> first.getPixel(x,y)!=later.getPixel(x,y)}}
            assertTrue("Motion begins inside the first second",changed>150)
            first.recycle();later.recycle()
        }
        for(t in listOf(0f,2.8f,5.8f,8.5f,10.5f)) {
            val shot=frame(true,t)
            assertFalse((0 until 1280 step 4).any{y -> (0 until 720 step 4).any{x -> shot.getPixel(x,y)==Color.RED}})
            shot.recycle()
        }
        photo.recycle()
    }
}
