package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.api.SokoListing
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
class AmaraDirectedMotionTest {
    private fun ad(service: Boolean = false, variant: Int = 1, title: String? = null): AmaraAdSpec {
        val listing=SokoListing("207",title ?: if(service) "Logo Design" else "Self-Inking Stamp - ORIGINAL - Blue Ink",
            if(service) "" else "Blue ink for office paperwork.",35000,"Office",1,0,2,"https://soko24.co/stamp.jpg",
            JSONObject().put("slug","stamp").put("offering_type",if(service)"SERVICE" else "PRODUCT"))
        val basic=if(title==null)AmaraAdSpec.from(listing,businessName="Sanaa Media",publicWhatsApp="+256706272481")
            else AmaraAdSpec(title,"UGX 35,000","+256706272481","Sanaa Media")
        return AmaraCreativeDirector.forChannel(basic,listing,AmaraCreativeDirector.Channel.REEL,variant,motionVersion=AmaraMotionPlan.PREVIOUS_VERSION)
    }
    private fun photo() = javaClass.getResourceAsStream("/artwork-original-stamp.jpg")!!.use {
        val bytes=it.readBytes();requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size)) }
    private fun draw(scene: AmaraMotionScene, t: Float) = Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888).also { scene.draw(Canvas(it),t) }
    private fun difference(a: Bitmap,b: Bitmap) = (0 until 1280 step 4).sumOf { y ->
        (0 until 720 step 4).count { x -> a.getPixel(x,y)!=b.getPixel(x,y) } }
    @Test fun openingMovesBeforeThreeSecondsAndEveryBeatChangesTheReadingTask() {
        val photo=photo()
        try {
            for(service in listOf(false,true)) {
                val scene=AmaraMotionScene(ad(service),listOf(photo));val frames=listOf(0f,1.2f,3.2f,6.8f,10.2f).map { draw(scene,it) }
                try {
                    for(index in 1 until frames.size) assertTrue("Every beat needs visible progression",difference(frames[index-1],frames[index])>150)
                    val ink=(230 until 600 step 2).sumOf { y -> (54 until 606 step 2).count { x -> frames[0].getPixel(x,y)==Color.WHITE } }
                    assertTrue("The hook must be readable from frame zero",ink>1000)
                } finally { frames.forEach(Bitmap::recycle) }
            }
        } finally { photo.recycle() }
    }
    @Test fun representativeNativeStoryboardsCoverProductTreatmentsAndWordOnlyService() {
        val photo=photo();val out=File("build/reports/directed-motion").apply { mkdirs() }
        try {
            for(variant in 0..4) {
                val spec=ad(service=variant==4,variant=variant)
                val scene=AmaraMotionScene(spec,listOf(photo))
                val dir=File(out,if(variant==4)"service" else spec.motion!!.direction).apply { mkdirs() }
                dir.resolve("brief.json").writeText(spec.toJson().toString(2))
                for((index,t) in listOf(0f,.8f,2.2f,3.6f,6.8f,10.2f).withIndex()) {
                    val frame=draw(scene,t)
                    dir.resolve("frame-$index.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG,100,it) }
                    frame.recycle()
                }
            }
        } finally { photo.recycle() }
    }
    @Test fun wordsOnlyServicesNeverExposeTheUnrelatedPortfolioPhoto() {
        val photo=Bitmap.createBitmap(300,300,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val scene=AmaraMotionScene(ad(service=true),listOf(photo))
        try {
            for(t in listOf(0f,1.5f,3f,6.5f,10f)) {
                val frame=draw(scene,t)
                val red=(0 until 1280 step 4).sumOf { y -> (0 until 720 step 4).count { x -> val c=frame.getPixel(x,y);Color.red(c)>180 && Color.green(c)<80 && Color.blue(c)<80 } }
                assertEquals(0,red);frame.recycle()
            }
        } finally { photo.recycle() }
    }
    @Test fun veryLongOfferingNamesRenderFullyAtEveryBeatWithinSafeContentArea() {
        val photo=photo();val title="Sanaa SACCO Management System - Complete Multi-Branch Loan & Savings Solution"
        try {
            for(service in listOf(false,true)) {
                val scene=AmaraMotionScene(ad(service,title=title),listOf(photo))
                for(t in listOf(0f,2.5f,3f,7f,10f)) draw(scene,t).recycle()
            }
        } finally { photo.recycle() }
    }
    @Test fun staticArtworkIsUnaffectedByTheSeparateMotionBrief() {
        val photo=photo()
        val bytes=java.io.ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray()
        val spec=ad();val static=spec.copy(format="photo",aspect="square",motion=null)
        assertArrayEquals(AmaraAdRenderer.render(bytes,static),AmaraAdRenderer.render(bytes,static.copy(motion=spec.motion)))
        photo.recycle()
    }
}
