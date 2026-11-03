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
    @Test fun campaignReviewUsesTheProductionRendererWithOptionalLocalCataloguePhotography() {
        val path=System.getenv("AMARA_REVIEW_PHOTO")?.let(::File)?.takeIf {it.isFile}
        val photo=path?.readBytes() ?: AdStudioPreview.samplePhoto()
        val out=File("build/reports/ad-studio-campaign-review").apply {mkdirs()}
        val day=java.time.LocalDate.now(AdPromotion.ZONE)
        for(square in listOf(true,false))for(style in listOf("offer-ribbon","offer-spotlight"))for(dark in listOf(false,true)) {
            val ad=AmaraAdSpec("Thermal Mini Printer","UGX 160,000","+256700000000","DESIGN PREVIEW",
                template=if(square)"square-$style" else style,background=if(dark)1 else 0,
                format=if(square)"photo" else "video",aspect=if(square)"square" else "portrait",
                promotion=AdPromotion("sample",200000,160000,day.toString(),day.plusDays(2).toString()),
                availability="Sample terms · not a live offer")
            val frames=AdStudioPreview.frames(ad,listOf(photo))
            frames.forEachIndexed {index,frame ->out.resolve("${if(square)"photo" else "video"}-$style-${if(dark)"dark" else "light"}-$index.jpg").writeBytes(frame)}
            assertEquals(if(square)1 else 3,frames.size)
        }
    }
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
    @Test fun offerTreatmentsRenderPhotosAndMotionAndHiddenPricesChangePixels() {
        val out=File("build/reports/ad-studio-promo-review").apply {mkdirs()}
        val day=java.time.LocalDate.now(AdPromotion.ZONE)
        val promo=AdPromotion("sample",8500,4900,day.toString(),day.plusDays(2).toString())
        val photo=AdStudioPreview.samplePhoto()
        for(square in listOf(true,false))for(style in listOf("offer-ribbon","offer-spotlight"))for(dark in listOf(false,true)) {
            val ad=AmaraAdSpec("Your product / 1 kg","UGX 4,900 / kg","+256700000000","SAMPLE BUSINESS",
                template=if(square)"square-$style" else style,format=if(square)"photo" else "video",aspect=if(square)"square" else "portrait",
                background=if(dark)1 else 0,motion=if(square)null else AmaraMotionPlan("photo-reveal","A closer look.","Catalogue product.","How may we help?","description"),
                promotion=promo,availability="8 available")
            val frames=AdStudioPreview.frames(ad,listOf(photo));assertEquals(if(square)1 else 3,frames.size)
            val hidden=AdStudioPreview.frames(ad.copy(price="",studio=org.json.JSONObject().put("showPrice",false)),listOf(photo))
            assertFalse(frames[0].contentEquals(hidden[0]))
            frames.forEachIndexed {i,bytes ->
                val b=BitmapFactory.decodeByteArray(bytes,0,bytes.size);assertEquals(360,b.width);assertEquals(if(square)360 else 640,b.height);b.recycle()
                out.resolve("${if(square)"photo" else "video"}-$style-${if(dark)"dark" else "light"}-$i.jpg").writeBytes(bytes)
            }
            if(!square)assertFalse(frames[0].contentEquals(frames[1]))
        }
    }
}
