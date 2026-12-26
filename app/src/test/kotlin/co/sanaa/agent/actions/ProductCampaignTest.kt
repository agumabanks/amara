package co.sanaa.agent.actions

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProductCampaignTest {
    @Before fun initFonts() = SanaaFonts.initialize(ApplicationProvider.getApplicationContext())

    private fun ad(style: ProductAdTemplate) = AmaraAdSpec(
        "Black Green Swimming Goggles", "UGX 120,000 / pair", "+256700000000", "Example shop",
        template = style.id,
        motion = AmaraMotionPlan("photo-reveal","Swimming goggles","Black and green frame.",
            "Ask for details.","description", placement = "status")
    )

    private fun source(colour: Int) = Bitmap.createBitmap(640, 660, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.WHITE)
        val paint = Paint().apply { color = colour }
        Canvas(this).apply {
            drawOval(44f, 62f, 596f, 594f, paint)
            paint.color = Color.BLACK
            for (i in 0..10) drawRect(118f+i*38,252f,126f+i*38,398f,paint)
        }
    }

    private fun Bitmap.sample(y: Int, h: Int = 40): IntArray =
        IntArray(width*h).also { getPixels(it,0,width,0,y,width,h) }

    @Test fun eightDistinctCampaignsKeepProductsAndPricesOnTheClosingFrame() {
        val photos = listOf(source(Color.RED), source(Color.BLUE))
        val frame = Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        val square = Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888)
        val identities = mutableSetOf<Int>()
        for (style in ProductAdTemplate.entries) {
            val item = AmaraAdSpec.fromJson(ad(style).toJson())
            assertEquals(style,ProductAdTemplate.current(item))
            assertEquals(15,AmaraMotionScene.durationSeconds(item))
            val scene = AmaraMotionScene(item,photos)
            scene.draw(Canvas(frame),3f)
            val hero = frame.sample(605)
            scene.draw(Canvas(frame),6.5f)
            assertFalse(hero.contentEquals(frame.sample(605)))
            scene.draw(Canvas(frame),9f)
            assertTrue(frame.sample(605).count {Color.blue(it)>180 && Color.red(it)<80} > 2000)
            scene.draw(Canvas(frame),12f)
            val amount = frame.sample(937,64)
            assertTrue(amount.distinct().size > 8)
            val empty = frame.sample(1036)
            scene.draw(Canvas(frame),14.96f)
            assertArrayEquals(amount,frame.sample(937,64))
            assertFalse(empty.contentEquals(frame.sample(1036)))
            assertTrue(frame.sample(560).count {Color.red(it)>180 && Color.blue(it)<80} > 2000)
            identities.add(frame.sample(104,208).contentHashCode())
            val poster = item.copy(format="photo", aspect="square", motion=null)
            AmaraConversionScene(poster,photos,true).draw(Canvas(square),0f)
            assertTrue(square.sample(640).distinct().size > 8)
            assertTrue(square.sample(325).count {Color.red(it)>180 && Color.blue(it)<80} > 2000)
        }
        assertEquals(8,identities.size)
        frame.recycle()
        square.recycle()
        photos.forEach { it.recycle() }
    }

    @Test fun shortsAvoidPhoneNumbersAndServicesDoNotInventAngles() {
        val photo = source(Color.RED)
        val frame = Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        for (style in ProductAdTemplate.entries) {
            val item = ad(style).copy(offeringType="SERVICE",headline="Graphic design",
                price="From UGX 50,000", youtubeSafeCta=true)
            fun closing(spec: AmaraAdSpec): IntArray {
                AmaraConversionScene(spec,listOf(photo)).draw(Canvas(frame),14.95f)
                return frame.sample(1027,68)
            }
            assertArrayEquals(closing(item),closing(item.copy(whatsapp=null)))
            assertFalse(closing(item).contentEquals(closing(item.copy(youtubeSafeCta=false))))
        }
        frame.recycle()
        photo.recycle()
    }

    @Test fun duplicatesAndBadPhotosStayOutAndAnUncertainEdgeIsPreserved() {
        val solid = Bitmap.createBitmap(640,660,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val tiny = Bitmap.createScaledBitmap(solid,120,128,true)
        val primary = source(Color.BLUE)
        val scene = ProductPhotography.prepare(listOf(primary,primary,tiny),emptyList(),false)
        assertEquals(1,scene.size)
        assertTrue(scene.single().isolated)
        assertTrue(scene.single().bounds.width() in 545..555)
        primary.setPixel(0,0,Color.BLUE)
        assertFalse(ProductPhotography.prepare(listOf(primary),emptyList(),false).single().isolated)
        assertThrows(IllegalArgumentException::class.java) {
            ProductPhotography.prepare(listOf(tiny,solid),emptyList(),false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AmaraConversionScene(ad(ProductAdTemplate.DEPTH).copy(brand="W".repeat(150)),listOf(primary))
        }
        listOf(primary,solid,tiny).forEach { it.recycle() }
    }

    @Test fun headlinesAreGroundedAndPriceTermsStayIntact() {
        val title = "Pink Pugs + Hugs Big Smiggle Backpack"
        val words = ProductDirection.copy(title,"",true,false)
        assertEquals("Back to school.",words.headline)
        assertEquals("Smiggle Pugs + Hugs Backpack",words.identity)
        assertEquals(title,words.detail)
        assertEquals("From UGX 1,200,000",ProductDirection.price("From 1,200,000/=").amount)
        assertEquals("per pair",ProductDirection.price("UGX 50,000 / pair").unit)
        assertEquals("USD 40",ProductDirection.price("USD 40").amount)
        assertEquals("Ask for a quote",ProductDirection.price("Ask for a quote").amount)
        assertEquals("",ProductDirection.price("").amount)
        assertEquals("Laptop backpack",ProductDirection.copy("Laptop backpack","",true,false).headline)
    }

    @Test fun categoryAndOnlyEligibleChoicesDriveTheRanking() {
        val choices = ProductAdTemplate.entries.map { it.id }
        fun pick(name: String) = ProductDirection.ranked(
            SokoListing("17",name,"",3000L,"",1,0,2,null,JSONObject()),"status",choices
        ).first()
        assertEquals("frosted-gallery",pick("School backpack"))
        assertEquals("midnight-glass",pick("Luxury watch"))
        assertEquals("orbit-glass",pick("Smartphone"))
        assertEquals("bright-catalogue",pick("Restaurant meal"))
        assertEquals("sport-poster",pick("Swimming goggles"))
        val row = SokoListing("17","Gym bag","",3000L,"",1,0,2,null,JSONObject())
        assertEquals("kinetic-focus",ProductDirection.ranked(row,"status",listOf("kinetic-focus","sport-poster"),
            mapOf("kinetic-focus" to 3.0,"sport-poster" to -2.0)).first())
    }

    @Test fun freshRotationsReachAllTheOriginalsAndTheEightNewDesigns() {
        val listing = SokoListing("17","Gym bag","Black straps.",120000L,"Sports",2,0,2,
            "https://example.test/one.jpg",JSONObject().put("gallery_urls",org.json.JSONArray()
                .put("https://example.test/two.jpg")))
        val base = AmaraAdSpec.from(listing)
        for (channel in listOf(AmaraCreativeDirector.Channel.WHATSAPP_GROUP,AmaraCreativeDirector.Channel.TIKTOK)) {
            val ads = (0 until 16).map { AmaraCreativeDirector.forChannel(base,listing,channel,it) }
            assertEquals(ProductAdTemplate.entries.toSet(),ads.mapNotNull(ProductAdTemplate::current).toSet())
            val original = ads.filter { ProductAdTemplate.current(it) == null }
            if (channel == AmaraCreativeDirector.Channel.WHATSAPP_GROUP)
                assertEquals(SquareAdRotation.DESIGNS.toSet(),original.map { it.template }.toSet())
            else assertEquals(setOf("gallery","spotlight","orbit","split"),original.map { it.motion!!.design }.toSet())
            for (ad in ads) {
                assertEquals(base.price,ad.price)
                assertEquals(base.gallery,ad.gallery)
                assertEquals(ad,AmaraAdSpec.fromJson(ad.toJson()))
            }
        }
    }

    @Test fun cuesAreAudibleAndMatchTheTimeline() {
        val notes = ProductAdTemplate.entries.map {
            val pcm = ProductSound.samples(it)
            assertEquals(15 * ProductSound.RATE * 2,pcm.size)
            assertTrue(pcm.any { byte -> byte.toInt() != 0 })
            pcm.contentHashCode()
        }
        assertEquals(8,notes.distinct().size)
    }
}
