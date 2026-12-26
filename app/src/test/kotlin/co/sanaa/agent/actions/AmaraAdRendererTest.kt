package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AmaraAdRendererTest {
    @Test fun rendersPortraitWithFullPhotoAndReadableContactPanel() {
        val source = Bitmap.createBitmap(600, 300, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.RED)
        val bytes = ByteArrayOutputStream().also { source.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val rendered = AmaraAdRenderer.render(bytes, AmaraAdSpec("Smart Business Cards", "UGX 120,000", "+256700000001", "Sanaa Media"))
        val output = BitmapFactory.decodeByteArray(rendered, 0, rendered.size)
        assertEquals(1080, output.width); assertEquals(1920, output.height)
        assertTrue(Color.red(output.getPixel(480, 750)) > 220)
        // The destination now uses the brand's dark ink panel, below the phone line.
        val destination = output.getPixel(850, 1490)
        assertTrue(Color.red(destination) < 40 && Color.green(destination) < 50)
        val dir = java.io.File("build/reports/ad-preview").apply { mkdirs() }
        java.io.File(dir, "amara-ad.jpg").writeBytes(rendered)
        source.recycle(); output.recycle()
    }
    @Test fun corruptPhotoFailsInsteadOfSendingGenericArtwork() {
        assertThrows(IllegalArgumentException::class.java) {
            AmaraAdRenderer.render(byteArrayOf(1), AmaraAdSpec("Chair", "Ask for a quote", null, "Sanaa Media"))
        }
    }
    @Test fun groupSquareContainsFullPhotoAndDistinctContactPanel() {
        val source=Bitmap.createBitmap(600,300,Bitmap.Config.ARGB_8888);source.eraseColor(Color.RED)
        val bytes=ByteArrayOutputStream().also { source.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray()
        val ad=AmaraAdSpec("Smart Business Cards","UGX 120,000","+256700000001","Sanaa Media",format="photo",aspect="square")
        val rendered=AmaraAdRenderer.render(bytes,ad)
        val output=BitmapFactory.decodeByteArray(rendered,0,rendered.size)
        assertEquals(1080,output.width);assertEquals(1080,output.height)
        assertTrue(Color.red(output.getPixel(540,425))>220)
        assertTrue(Color.green(output.getPixel(50,150))>220)
        assertTrue(Color.red(output.getPixel(30,1010))>240)
        java.io.File("build/reports/ad-preview").apply { mkdirs() }.resolve("amara-group-square.jpg").writeBytes(rendered)
        source.recycle();output.recycle()
    }
    @Test fun tallPhotoFitsSquareWithoutCroppingAndLongHeadlineFits() {
        val source=Bitmap.createBitmap(300,600,Bitmap.Config.ARGB_8888);source.eraseColor(Color.BLUE)
        val bytes=ByteArrayOutputStream().also { source.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray()
        val ad=AmaraAdSpec("Premium Adjustable Office Chair With Blue Fabric","UGX 120,000",null,"Sanaa Media",format="photo",aspect="square")
        val rendered=AmaraAdRenderer.render(bytes,ad)
        val output=BitmapFactory.decodeByteArray(rendered,0,rendered.size)
        val blueRows=(0 until output.height).filter { y ->
            val pixel=output.getPixel(540,y)
            Color.blue(pixel)>220 && Color.red(pixel)<30 && Color.green(pixel)<30
        }
        val blueColumns=(0 until output.width).filter { x ->
            val pixel=output.getPixel(x,blueRows[blueRows.size/2])
            Color.blue(pixel)>220 && Color.red(pixel)<30 && Color.green(pixel)<30
        }
        assertTrue("The tall product keeps at least 700 visible rows",blueRows.size>=700)
        assertTrue(kotlin.math.abs(blueRows.size.toDouble()/blueColumns.size-2.0)<0.03)
        assertTrue("The enlarged photo stays below the brand and above the ordering panel",blueRows.first()>80 && blueRows.last()<895)
        assertTrue("Copy and photo retain the outer page margin",Color.red(output.getPixel(30,400))>220)
        java.io.File("build/reports/ad-preview").apply { mkdirs() }.resolve("amara-group-square-tall.jpg").writeBytes(rendered)
        source.recycle();output.recycle()
    }
    @Test fun aspectSurvivesSerializationAndIsPartOfCreativeCacheIdentity() {
        val portrait=AmaraAdSpec("Chair","UGX 120,000",null,"Sanaa Media",format="photo")
        val square=portrait.copy(aspect="square")
        assertEquals("square",AmaraAdSpec.fromJson(square.toJson()).aspect)
        assertEquals("portrait",AmaraAdSpec.fromJson(portrait.toJson().apply { remove("aspect") }).aspect)
        assertNotEquals(portrait.toJson().toString(),square.toJson().toString())
        assertThrows(IllegalArgumentException::class.java) { AmaraAdSpec.fromJson(square.toJson().put("aspect","unknown")) }
    }

    @Test fun longHeadlinesKeepReadableTypeWithoutClippingInBothFormats() {
        for (width in listOf(612,984)) {
            val title="Sanaa SACCO Management System - Complete Multi-Branch Loan & Savings Solution"
            val layout=AdTextLayout.headline(title,width,230,58f,42f,Color.WHITE)
            assertTrue(layout.paint.textSize>=42f)
            assertEquals(title,layout.text.toString())
            assertTrue(layout.height<=230)
            for (line in 0 until layout.lineCount) assertTrue(layout.getLineWidth(line)<=width+1)
        }
    }
    @Test fun representativeCatalogueArtworkPreviews() {
        val resource=javaClass.getResourceAsStream("/artwork-original-stamp.jpg") ?: error("Catalogue preview fixture missing")
        val bytes=resource.use { it.readBytes() }
        val out=java.io.File("build/reports/representative-artwork").apply { mkdirs() }
        for (aspect in listOf("square","portrait")) {
            for ((label,title,contact) in listOf(
                Triple("short","Self-Inking Stamp", "+256706272481"),
                Triple("long","Self-Inking Stamp - ORIGINAL - Blue Ink", "+256706272481"),
                Triple("no-contact","Self-Inking Stamp - ORIGINAL - Blue Ink", null))) {
                val ad=AmaraAdSpec(title,"UGX 35,000",contact,"Sanaa Media",format="photo",aspect=aspect)
                val image=AmaraAdRenderer.render(bytes,ad)
                out.resolve("$aspect-$label.jpg").writeBytes(image)
                val bitmap=BitmapFactory.decodeByteArray(image,0,image.size)
                val thumbnail=Bitmap.createScaledBitmap(bitmap,360,if(aspect=="square")360 else 640,true)
                out.resolve("$aspect-$label-chat.jpg").outputStream().use { thumbnail.compress(Bitmap.CompressFormat.JPEG,94,it) }
                thumbnail.recycle();bitmap.recycle()
                if(aspect=="portrait" && label=="short") {
                    for(theme in 0..2) {
                        val variant=AmaraAdRenderer.render(bytes,ad.copy(background=theme,template="poster"))
                        out.resolve("portrait-reference-theme-$theme.jpg").writeBytes(variant)
                    }
                }
            }
        }
    }
    @Test fun serviceArtworkShowsLabelledCatalogueImage() {
        val source=Bitmap.createBitmap(300,300,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val bytes=ByteArrayOutputStream().also { source.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray()
        for(aspect in listOf("square","portrait")) {
            val ad=AmaraAdSpec("Annual Report Design","From UGX 800,000",null,"Sanaa Media",
                format="photo",aspect=aspect,offeringType="SERVICE")
            val rendered=AmaraAdRenderer.render(bytes,ad)
            val output=BitmapFactory.decodeByteArray(rendered,0,rendered.size)
            val red=(0 until output.height step 4).sumOf { y ->
                (0 until output.width step 4).count { x -> val color=output.getPixel(x,y)
                    Color.red(color)>180 && Color.green(color)<80 && Color.blue(color)<80 }
            }
            assertTrue("The catalogue service image should identify the offering",red>100)
            val out=java.io.File("build/reports/representative-artwork").apply { mkdirs() }
            out.resolve("$aspect-service.jpg").writeBytes(rendered)
            val chat=Bitmap.createScaledBitmap(output,360,if(aspect=="square")360 else 640,true)
            out.resolve("$aspect-service-chat.jpg").outputStream().use { chat.compress(Bitmap.CompressFormat.JPEG,94,it) }
            chat.recycle();output.recycle()
        }
        source.recycle()
    }
    @Test fun bothLayoutsRenderAFullLongOfferingNameAtTheirReadabilityFloor() {
        val source=Bitmap.createBitmap(600,300,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val bytes=ByteArrayOutputStream().also { source.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray()
        for(aspect in listOf("square","portrait")) {
            val title="Sanaa SACCO Management System - Complete Multi-Branch Loan & Savings Solution"
            for(kind in listOf("PRODUCT","SERVICE")) {
                val result=AmaraAdRenderer.render(bytes,AmaraAdSpec(title,"Ask for a quote",null,"Sanaa Media",aspect=aspect,offeringType=kind))
                val bitmap=BitmapFactory.decodeByteArray(result,0,result.size)
                assertEquals(1080,bitmap.width);assertEquals(if(aspect=="square")1080 else 1920,bitmap.height);bitmap.recycle()
            }
        }
        source.recycle()
    }
    @Test fun squareProductPhotoStaysLargeWithBrandHeadlineHookAndAmountAfterFormatting() {
        val source=Bitmap.createBitmap(600,300,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val bytes=ByteArrayOutputStream().also { source.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray()
        for (design in co.sanaa.agent.modules.SquareAdRotation.DESIGNS) {
            val ad=AmaraAdSpec("Nike Leather Sneakers","100,000/=","+256700000001","Example Shop",
                template=design,format="photo",aspect="square",attentionHook="Which pair fits your next outfit?")
            val rendered=AmaraAdRenderer.render(bytes,ad)
            val output=BitmapFactory.decodeByteArray(rendered,0,rendered.size)
            var minX=output.width;var maxX=0;var minY=output.height;var maxY=0
            for(y in 0 until output.height step 2) for(x in 0 until output.width step 2) {
                val pixel=output.getPixel(x,y)
                if(Color.red(pixel)>220 && Color.green(pixel)<30 && Color.blue(pixel)<30) {
                    minX=minOf(minX,x);maxX=maxOf(maxX,x);minY=minOf(minY,y);maxY=maxOf(maxY,y)
                }
            }
            assertTrue("Large complete photo in $design",maxX-minX>=490 && maxY-minY>=245)
            assertTrue("Photo retains its aspect in $design",kotlin.math.abs((maxX-minX).toDouble()/(maxY-minY)-2.0)<0.04)
            assertTrue("Photo ends before price/contact in $design",maxY<870)
            output.recycle()
        }
        source.recycle()
    }


    @Test fun amountFirstPriceRendersConsistentlyOnDailySquareAndPortraitAds() {
        val bytes = javaClass.getResourceAsStream("/artwork-original-stamp.jpg")!!.use { it.readBytes() }
        for (aspect in listOf("square", "portrait")) {
            val ad = AmaraAdSpec("Self-Inking Stamp", "UGX 100,000", "+256700000001", "Example Shop", aspect=aspect)
            assertArrayEquals(AmaraAdRenderer.render(bytes, ad), AmaraAdRenderer.render(bytes, ad.copy(price="100000/=")))
        }
        val path = System.getenv("AMARA_OFFER_PREVIEW_SOURCE")
        val output = System.getenv("AMARA_CLIENT_PREVIEW_DIR")
        if (path != null && output != null) {
            val photo = java.io.File(path).readBytes()
            for (aspect in listOf("square", "portrait")) {
                val ad = AmaraAdSpec("Pink Hummel Shoes", "100,000/=", "+256700000001", "EXAMPLE SHOP",
                    aspect=aspect, format="photo", attentionHook="Meet your next pair.")
                java.io.File(output).apply { mkdirs() }.resolve("daily-$aspect.jpg").writeBytes(AmaraAdRenderer.render(photo, ad))
            }
        }
    }
}
