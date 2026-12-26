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
    @org.junit.Before fun fonts() { SanaaFonts.initialize(androidx.test.core.app.ApplicationProvider.getApplicationContext()) }
    @Test fun galleryExamplesShowDistinctSquareAndVerticalCampaigns() {
        val out=File("build/reports/ad-studio-gallery").apply {mkdirs()}
        for(channel in AdStudioPolicy.channels.keys) {
            val images=AdStudioPolicy.templates(channel).map { template ->
                val sample=AdStudioPreview.sample(channel,template)
                val bitmap=BitmapFactory.decodeByteArray(sample,0,sample.size)
                assertEquals(360,bitmap.width)
                assertEquals(if(channel=="groups")360 else 640,bitmap.height)
                bitmap.recycle()
                File(out,"$template.jpg").writeBytes(sample)
                System.getenv("STUDIO_GALLERY_REVIEW_OUTPUT")?.let { path ->
                    File(path,"$channel/$template.jpg").apply {parentFile.mkdirs();writeBytes(sample)}
                }
                sample.contentHashCode()
            }
            assertEquals(images.size,images.distinct().size)
        }
        for(template in AdTemplateRegistry.ids("tiktok")) assertFalse("Shorts samples use the link-free enquiry route",
            AdStudioPreview.sample("tiktok",template).contentEquals(AdStudioPreview.sample("youtube",template)))
    }
    @Test fun campaignProductRemainsLargeUncroppedAndUncoveredAcrossPhotoAndVideoFrames() {
        val source=android.graphics.Bitmap.createBitmap(400,600,android.graphics.Bitmap.Config.ARGB_8888).apply {eraseColor(android.graphics.Color.BLUE)}
        val bytes=java.io.ByteArrayOutputStream().use {s ->source.compress(android.graphics.Bitmap.CompressFormat.PNG,100,s);s.toByteArray()};source.recycle()
        val day=java.time.LocalDate.now(AdPromotion.ZONE)
        for(square in listOf(true,false))for(style in listOf("offer-ribbon","offer-spotlight")) {
            val ad=AmaraAdSpec("Thermal Mini Printer","UGX 160,000",null,"Sample shop",template=style,
                aspect=if(square)"square" else "portrait",format=if(square)"photo" else "video",
                promotion=AdPromotion("sample",200000,160000,day.toString(),day.plusDays(1).toString()))
            val stage=AmaraPromotionScene(ad,listOf(android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size)),square).productStage()
            assertTrue(stage.height()>=if(square)340f else 530f)
            for(frame in AdStudioPreview.frames(ad,listOf(bytes))) {
                val b=BitmapFactory.decodeByteArray(frame,0,frame.size)
                var l=b.width;var r=-1;var t=b.height;var bottom=-1
                for(y in 0 until b.height)for(x in 0 until b.width) {
                    val c=b.getPixel(x,y)
                    if(android.graphics.Color.blue(c)>220 && android.graphics.Color.red(c)<35 && android.graphics.Color.green(c)<35) {
                        l=minOf(l,x);r=maxOf(r,x);t=minOf(t,y);bottom=maxOf(bottom,y)
                    }
                }
                assertTrue("Product should dominate its stage",bottom-t>=if(square)150 else 245)
                assertEquals("Product proportions must remain intact",400.0/600,(r-l).toDouble()/(bottom-t),.035)
                assertTrue(t>=stage.top/2 && bottom<stage.bottom/2+1)
                b.recycle()
            }
        }
    }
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
    @Test fun editorialCardKeepsTheOfferOnOneLineAndGalleryUsesTheDetailBeat() {
        val source = System.getenv("AMARA_REVIEW_PHOTO")?.let(::File)?.readBytes()
            ?: AdStudioPreview.samplePhoto()
        val title = "Delivery Note Books"
        val hook = AttentionAdCopy.hook(title)
        val ad = AmaraAdSpec(title, "From UGX 80,000", "+256700000000", "Sample studio",
            template="square-editorial", format="photo", aspect="square", attentionHook=hook)
        val frame = AdStudioPreview.frames(ad,listOf(source)).single()
        val bitmap = BitmapFactory.decodeByteArray(frame,0,frame.size)
        // At chat size the title is above the product and spans the old column boundary.
        val titleInk = (32 until 71).any { y -> (164 until 290).any { x ->
            android.graphics.Color.red(bitmap.getPixel(x,y)) < 100
        } }
        assertTrue("Product name uses the full-width heading",titleInk)
        bitmap.recycle()
        val video = ad.copy(template="gallery", format="video", aspect="portrait",
            motion=AmaraMotionPlan("editorial-cuts",hook,"Keep track of goods delivered.",
                "Ask about your order.","description",design="gallery"))
        val frames = AdStudioPreview.frames(video,listOf(source))
        val changed = AdStudioPreview.frames(video.copy(motion=video.motion!!.copy(detail="Delivery records.")),listOf(source))
        assertTrue(frames.first().contentEquals(changed.first()))
        assertFalse(frames[1].contentEquals(changed[1]))
        assertTrue(frames.last().contentEquals(changed.last()))
        val out = File("build/reports/ad-studio-review").apply { mkdirs() }
        val detail=AdStudioPreview.frames(ad,listOf(source),detailed=true).single()
        val enlarged=BitmapFactory.decodeByteArray(detail,0,detail.size)
        assertEquals(720,enlarged.width)
        enlarged.recycle()
        out.resolve("delivery-note-photo.jpg").writeBytes(detail)
        frames.forEachIndexed { i, bytes -> out.resolve("delivery-note-video-$i.jpg").writeBytes(bytes) }
    }


    @Test fun calmPrinterPhotoSharesThePaperAndUsesTheFullRightColumn() {
        val photo = System.getenv("AMARA_PRINTER_PHOTO")?.let(::File)?.readBytes()
            ?: AdStudioPreview.samplePhoto()
        val ad = AmaraAdSpec("Thermal Mini Printer","UGX 160,000 / pc","+256700000000",
            "Sample Studio",template="square-calm",format="photo",aspect="square",
            attentionHook="What will you make yours?")
        val bytes = AdStudioPreview.frames(ad,listOf(photo),detailed=true).single()
        val image = BitmapFactory.decodeByteArray(bytes,0,bytes.size)
        val paper = image.getPixel(5,250)
        assertTrue(android.graphics.Color.red(paper)>=248 && android.graphics.Color.blue(paper)>=248)
        val occupiedRows = (150 until 565).count { y ->
            (265 until 670 step 3).any { x -> android.graphics.Color.red(image.getPixel(x,y))<150 }
        }
        assertTrue("Product has at least 300 visible rows",occupiedRows>300)
        image.recycle()
        File("build/reports/ad-studio-review/printer-calm.jpg").apply {
            parentFile!!.mkdirs()
            writeBytes(bytes)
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
