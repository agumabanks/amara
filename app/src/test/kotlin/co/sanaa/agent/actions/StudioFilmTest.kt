package co.sanaa.agent.actions

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioFilmTest {
    @Before fun initFonts() = SanaaFonts.initialize(ApplicationProvider.getApplicationContext())

    private fun ad(style:ProductAdTemplate, channel:String="status") = AmaraAdSpec(
        "Canvas Backpack","120,000/= per piece","+256700000000","Example Shop",
        template=style.id,format=if(channel=="groups") "photo" else "video",
        aspect=if(channel=="groups") "square" else "portrait",
        studio=JSONObject().put("channel",channel).put(ProductAdTemplate.ART_KEY,ProductAdTemplate.REVISION))

    @Test fun galleryWindowsAreContinuousAt24fpsAndEndOnTheHero() {
        for(count in 1..StudioCatalogue.MAX_SHOTS) {
            val frames=(0 until 720).map { StudioFilm.beat(it/24f,count) }
            val stable=frames.filter { it.mix==1f }.map { it.incoming }
            assertEquals((0 until count).toList(),stable.distinct())
            assertTrue(stable.groupingBy { it }.eachCount().values.all { it>=11 })
            assertTrue(frames.takeLast(105).all { it.incoming==0 && it.mix==1f })
        }
        assertEquals(1,StudioFilm.beat(8f,2).incoming)
        assertEquals(0,StudioFilm.beat(12f,2).incoming)
    }

    private fun source(colour:Int)=Bitmap.createBitmap(480,480,Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.WHITE)
        val paint=Paint().apply { color=colour }
        Canvas(this).apply {
            drawOval(30f,30f,450f,450f,paint)
            paint.color=Color.BLACK
            repeat(10) { drawRect(118f+it*24f,112f,126f+it*24f,184f,paint) }
        }
    }

    // Historical test ID retained for release inventory. Both now appear on frame zero.
    @Test fun everyDesignRevealsPriceThenChatAndHoldsTheFinalFourSeconds() {
        val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        val photos=listOf(Color.RED,Color.GREEN,Color.BLUE,Color.YELLOW,Color.BLACK).map(::source)
        val canvas=Canvas(frame)
        fun strip(y:Int,height:Int)=IntArray(720*height).also { frame.getPixels(it,0,720,0,y,720,height) }
        for(style in ProductAdTemplate.entries) {
            val spec=ad(style)
            assertEquals(30,AmaraMotionScene.durationSeconds(spec))
            assertTrue(AdStudioPreview.times(spec).last()>29f)
            val scene=AmaraMotionScene(spec,photos)
            assertEquals(5,scene.gallerySize)
            for((i,t) in listOf(3f,7f,11f,16f,20f).withIndex()) {
                scene.draw(canvas,t)
                val rect=if(style.originalRelease) OriginalProductScene(spec,photos,style,false).heroRect(i) else null
                val center=if(rect==null) frame.getPixel(360,580) else frame.getPixel(rect.centerX().toInt(),rect.centerY().toInt())
                val colour=photos[i].getPixel(240,240)
                for(shift in listOf(0,8,16))
                    assertEquals("$style view $i at $rect rgb ${center.toUInt().toString(16)}",(colour shr shift and 255)>127,(center shr shift and 255)>127)
            }
            // The complete offer must match the closing frame even at a cut.
            scene.draw(canvas,0f)
            val amount=strip(937,55)
            val contact=strip(1022,60)
            for(t in listOf(1.2f,4.96f,7.1f,13.3f,20.1f,23.3f,24.7f,25.4f,26.1f)) {
                scene.draw(canvas,t)
                assertArrayEquals("$style price at $t",amount,strip(937,55))
                assertArrayEquals("$style contact at $t",contact,strip(1022,60))
            }
            // The hairline specular reflection around a framed photo can travel.
            // Every pixel of the actual product, identity and ordering area must hold.
            fun hero()=IntArray(520*510).also { frame.getPixels(it,0,520,100,345,520,510) }
            val product=hero()
            val heading=strip(0,270)
            val order=strip(920,360)
            scene.draw(canvas,29.96f)
            assertArrayEquals(style.id,product,hero())
            assertArrayEquals(style.id,heading,strip(0,270))
            assertArrayEquals(style.id,order,strip(920,360))
            val track=ProductSound.samples(style,30,scene.gallerySize)
            assertEquals(30*2*ProductSound.RATE,track.size)
            assertTrue(track.copyOfRange(26*2*ProductSound.RATE,27*2*ProductSound.RATE).any { it.toInt()!=0 })
        }
        photos.forEach { it.recycle() }
        frame.recycle()
    }

    @Test fun onlyTheLowerEdgeCanOverlapAndPricesAndPhoneRemainSeparate() {
        val shot=source(Color.RED)
        for(style in ProductAdTemplate.entries) for(channel in listOf("groups","status","tiktok")) {
            for(price in listOf("From 1,200,000/=","Ask for a quote","USD 12,500","999,999,999/= per piece")) {
                val square=channel=="groups"
                val spec=ad(style,channel).copy(price=price,whatsapp="+123456789012345")
                val layout=StudioCampaign(spec,listOf(shot),style,square).layout
                val priceRect=layout.blocks.getValue("price")
                val chat=layout.blocks.getValue("action")
                assertTrue(layout.safe.contains(priceRect) && layout.safe.contains(chat))
                assertFalse(RectF.intersects(priceRect,chat))
                if(price.startsWith("From") && square) assertTrue(priceRect.top<layout.image.bottom)
                layout.blocks.forEach { (key,rect) ->
                    if(RectF.intersects(rect,layout.image)) {
                        assertTrue(key=="price" || key=="action")
                        assertTrue(layout.image.bottom-rect.top<=32)
                    }
                }
            }
        }
        shot.recycle()
    }

    @Test fun fullListingResolvesOnceInOrderAndRejectsStaleOrUnboundedInputs() {
        val urls=(1..24).map { "https://example.test/$it.jpg" }
        val raw=JSONObject().put("gallery_urls",JSONArray(urls.take(3)))
            .put(StudioCatalogue.GALLERY,JSONArray(urls+urls.first()+"invalid"))
        val row=SokoListing("7","Canvas Backpack","Material: Cotton",34000,"",1,0,1,urls.first(),raw)
        val options=AdStudioPolicy.defaults("status").put("templates",JSONArray().put("orbit-glass"))
        val base=AmaraAdSpec.from(row,artworkTemplate="orbit-glass")
        val prepared=AdStudioPolicy.apply(base,row,"status","1:2",1,options,"orbit-glass")
        val spec=AmaraAdSpec.fromJson(prepared.toJson())
        assertEquals(urls,spec.gallery)
        val seen=mutableListOf<String>()
        val photos=StudioGallery.load(urls.first(),spec) { seen.add(it); it.toByteArray() }
        assertEquals(urls,seen)
        assertEquals(urls,photos.map { it.decodeToString() })
        assertThrows(IllegalArgumentException::class.java) {
            StudioGallery.load(urls.last(),spec) { error("Unbound fetch") }
        }
        val metadata=spec.studio!!
        val original=AdStudioPolicy.productSnapshot(row,metadata)
        raw.put(StudioCatalogue.GALLERY,JSONArray(urls.dropLast(1)))
        assertNotEquals(original,AdStudioPolicy.productSnapshot(row,metadata))
        raw.put(StudioCatalogue.GALLERY,JSONArray(urls+"https://example.test/25.jpg"))
        assertThrows(IllegalArgumentException::class.java) { StudioCatalogue.gallery(row) }
    }

    @Test fun specsStayGroundedAndOmitUnverifiedSalesCopyAndConflictingTerms() {
        val row=SokoListing("2","Backpack","<p>(L 11&quot;, W 7.5&quot;, H 17&quot;) SB 10900</p>"+
            "<li>Material: Cotton</li><p>Includes: Free delivery</p><p>Finish: call +256700000000</p>",
            120000,"",1,0,1,null,JSONObject())
        assertEquals(listOf("Length  11″","Width  7.5″","Height  17″","Material  Cotton"),
            StudioCatalogue.details(row,JSONObject()))
        assertTrue(StudioCatalogue.details(row,JSONObject().put("showDescription",false)).isEmpty())
        val service=SokoListing("service:1","School Pack","<p><b>School Pack</b> — ID cards, badges</p>"+
            "<p>Turnaround: 14 days</p>",3000,"",1,0,null,null,JSONObject().put("offering_type","SERVICE")
                .put("delivery_timeframe","1 day"))
        assertEquals(listOf("In the pack  ID cards","In the pack  Badges"),StudioCatalogue.details(service,JSONObject()))
    }

    @Test fun firstFrameUsesActualPriceAndPhoneAndRespectsVisibility() {
        val shot=source(Color.RED)
        val bitmap=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        fun pixels(spec:AmaraAdSpec,top:Int,h:Int):IntArray {
            AmaraMotionScene(spec,listOf(shot)).draw(Canvas(bitmap),0f)
            return IntArray(720*h).also { bitmap.getPixels(it,0,720,0,top,720,h) }
        }
        for(style in ProductAdTemplate.entries) {
            val spec=ad(style)
            val other=spec.copy(price="670,000/= per piece",whatsapp="+256711111111")
            assertFalse(style.id,pixels(spec,920,77).contentEquals(pixels(other,920,77)))
            assertFalse(style.id,pixels(spec,1022,65).contentEquals(pixels(other,1022,65)))
            spec.studio!!.put("showPrice",false).put("showPhone",false)
            assertArrayEquals(style.id,pixels(spec,920,168),pixels(other,920,168))
        }
        bitmap.recycle();shot.recycle()
    }

    @Test fun openingVariantCaptionKeepsItsOwnSpaceOnTallBackpackPhotos() {
        val shot=source(Color.RED)
        for(style in listOf(ProductAdTemplate.SPORT,ProductAdTemplate.DEPTH)) {
            val spec=ad(style).copy(headline="Pink Pugs + Hugs Big Smiggle Backpack")
            val layout=StudioCampaign(spec,listOf(shot),style,false).layout
            for(t in listOf(.8f,1.2f,3.8f,4.69f)) {
                assertTrue("$style at $t",layout.photoBottom(t)+8f < layout.copyY)
            }
            assertTrue(layout.photoBottom(26f) > layout.photoBottom(1.2f))
        }
        shot.recycle()
    }
}
