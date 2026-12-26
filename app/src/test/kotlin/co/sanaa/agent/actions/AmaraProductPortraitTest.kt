package co.sanaa.agent.actions

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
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
class AmaraProductPortraitTest {
    @Before fun fonts() = SanaaFonts.initialize(ApplicationProvider.getApplicationContext())
    private val styles = AdStudioPolicy.portraitTemplates + listOf("offer-ribbon", "offer-spotlight")
    private fun ad(style: String) = AdStudioPolicy.finishArtwork(AmaraAdSpec("Blue catalogue case", "80,000/= per piece",
        "+256700000001", "Example shop", template = style, catalogueTitle = "Blue catalogue case",
        motion = AmaraMotionPlan("photo-reveal", "Blue catalogue case", "Catalogue item", "Ask about availability", "description")), "tiktok")
    private fun image(w: Int = 600, h: Int = 350, color: Int = Color.BLUE) =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
    private fun frame(ad: AmaraAdSpec, photos: List<Bitmap>, time: Float = 1f) =
        Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).also { AmaraMotionScene(ad, photos).draw(Canvas(it), time) }
    private fun changes(a: Bitmap, b: Bitmap, top: Int, bottom: Int) =
        (top until bottom step 2).sumOf { y -> (44 until 632 step 2).count { x -> a.getPixel(x, y) != b.getPixel(x, y) } }

    @Test fun identityAmountAndContactArePresentAboveTheExpandedCaptionFromFrameZero() {
        val photo = image()
        for (style in styles) for (time in listOf(0f, 4f, 10f)) {
            val spec = ad(style)
            val base = frame(spec, listOf(photo), time)
            val title = frame(spec.copy(catalogueTitle = "Red catalogue pouch"), listOf(photo), time)
            val price = frame(spec.copy(price = "250,000/= per piece"), listOf(photo), time)
            val contact = frame(spec.copy(whatsapp = "+256711222333"), listOf(photo), time)
            assertTrue("$style identity $time", changes(base, title, 145, 340) > 100)
            assertTrue("$style price $time", changes(base, price, 320, 455) > 100)
            assertTrue("$style route $time", changes(base, contact, 420, 530) > 100)
            listOf(base, title, price, contact).forEach(Bitmap::recycle)
        }
        photo.recycle()
    }
    @Test fun completeTallAndWidePhotosStayLargeAndTheCloseReturnsToThePrimary() {
        for ((w, h) in listOf(600 to 350, 350 to 600)) {
            val front = image(w, h); val other = image(w, h, Color.RED)
            for (style in styles) {
                val spec = ad(style)
                val opening = frame(spec, listOf(front, other))
                val middle = frame(spec, listOf(front, other), 4f)
                val close = frame(spec, listOf(front, other), 10f)
                val blue = (510 until 1070 step 2).sumOf { y -> (44 until 632 step 2).count { x -> opening.getPixel(x, y) == Color.BLUE } } * 4
                assertTrue("$style $w × $h hero area: $blue", blue > if (style == "gallery") 58_000 else 110_000)
                assertFalse("A genuine second view appears", opening.sameAs(middle))
                assertTrue("Primary photograph holds through the close", opening.sameAs(close))
                listOf(opening, middle, close).forEach(Bitmap::recycle)
            }
            front.recycle(); other.recycle()
        }
    }
    @Test fun galleryDoesNotInventExtraViewsAndChoicesChangeTheComposition() {
        val photo = image(); val frames = styles.map { frame(ad(it), listOf(photo)) }
        for (i in frames.indices) for (j in i + 1 until frames.size) {
            assertFalse("${styles[i]} and ${styles[j]} must have distinct artwork", frames[i].sameAs(frames[j]))
        }
        val single = frames[styles.indexOf("gallery")]
        val second = image(color = Color.RED)
        val multiple = frame(ad("gallery"), listOf(photo, second))
        assertTrue("A single-photo gallery uses the whole hero stage", changes(single, multiple, 840, 1110) > 1000)
        frames.forEach(Bitmap::recycle); multiple.recycle(); photo.recycle(); second.recycle()
    }
    @Test fun unknownCataloguePhotosRetainAllFourProductCornersInWideAndTallStages() {
        val colors = listOf(Color.RED, Color.GREEN, Color.YELLOW, Color.MAGENTA)
        for ((w, h) in listOf(600 to 350, 350 to 600)) {
            val source = image(w, h)
            val canvas = Canvas(source); val paint = Paint()
            for ((i, origin) in listOf(0f to 0f, w-30f to 0f, 0f to h-30f, w-30f to h-30f).withIndex()) {
                paint.color=colors[i];canvas.drawRect(origin.first,origin.second,origin.first+30f,origin.second+30f,paint)
            }
            for(style in styles) {
                val frame=frame(ad(style),listOf(source))
                val found=mutableSetOf<Int>()
                for(y in 510 until 1140)for(x in 20 until 650) {
                    val pixel=frame.getPixel(x,y)
                    if(pixel in colors)found+=pixel
                }
                assertEquals("$style retains all four source corners",colors.toSet(),found)
                frame.recycle()
            }
            source.recycle()
        }
    }
    @Test fun hiddenPriceAndPhoneAreNotDrawnAndServiceCoversAreNotPresentedAsWork() {
        val options = JSONObject().put(AdStudioPolicy.PORTRAIT_ART, true).put("showPrice", false)
        val source = image()
        val hidden = ad("showcase").copy(studio = options, price = "", whatsapp = null)
        val a = frame(hidden, listOf(source)); val b = frame(hidden.copy(price = "99,999/= per piece"), listOf(source))
        assertTrue(a.sameAs(b))
        val service = ad("typography").copy(offeringType = "SERVICE", headline = "Logo design", catalogueTitle = "Logo design")
        val red = image(color = Color.RED)
        val s1 = frame(service, listOf(source)); val s2 = frame(service, listOf(red))
        assertTrue("A service cover cannot be passed off as portfolio evidence", s1.sameAs(s2))
        val pens = service.copy(template="editorial",catalogueTitle="Branded Pens",headline="Branded Pens")
        val p1 = frame(pens,listOf(source)); val p2 = frame(pens,listOf(red))
        assertFalse("Custom physical goods keep their identifying photographs",p1.sameAs(p2))
        listOf(source, red, a, b, s1, s2, p1, p2).forEach(Bitmap::recycle)
    }
    @Test fun curatedCropsRequireTheCurrentBriefAndAnExactReviewedSourceIdentity() {
        val url = "https://example.test/kit-${SanaaPhotoEvidence.DOCTOR_FRONT}.jpg"
        val current = ad("showcase").copy(catalogueTitle = "Blue doctors kit", gallery = listOf(url))
        assertEquals(SanaaPhotoEvidence.DOCTOR_FRONT, SanaaPhotoEvidence.sourceHash(current, url))
        assertNull(SanaaPhotoEvidence.sourceHash(current.copy(studio = null), url))
        assertNull(SanaaPhotoEvidence.sourceHash(current, "https://example.test/kit.jpg"))
        assertNull(SanaaPhotoEvidence.sourceHash(current.copy(catalogueTitle = "Swimming goggles"), url))
    }

    @Test fun redesignedPortraitsPutThePhotoCloserToTheOfferWithoutMovingBuyingCopy() {
        val source = image()
        val alternate = image(color = Color.RED)
        for (style in AdTemplateRegistry.heroPortraits) {
            val current = ad(style)
            val savedMetadata = JSONObject(current.studio.toString()).apply {
                remove(AdStudioPolicy.PORTRAIT_ART_REVISION)
            }
            val saved = current.copy(studio = savedMetadata)
            val opening = frame(current, listOf(source, alternate), 0f)
            val settled = frame(current, listOf(source, alternate))
            val alternateView = frame(current, listOf(source, alternate), 4f)
            val close = frame(current, listOf(source, alternate), 10f)
            val historical = frame(saved, listOf(source, alternate))
            fun heroTop(bitmap: Bitmap) =
                (490 until 1150).first { y -> bitmap.getPixel(270, y) == Color.BLUE }

            assertTrue("$style brings the photo closer to the offer",
                heroTop(settled) <= heroTop(historical) - if (style == "gallery") 15 else 50)
            assertEquals("$style keeps buying copy still at the start", 0, changes(opening, settled, 90, 490))
            assertEquals("$style keeps buying copy still across photo changes", 0, changes(settled, alternateView, 90, 490))
            assertEquals("$style shows the second photo in the hero", Color.RED,
                alternateView.getPixel(270, heroTop(settled) + 60))
            assertTrue("$style returns to the cover for the close", settled.sameAs(close))
            listOf(opening, settled, alternateView, close, historical).forEach(Bitmap::recycle)
        }
        source.recycle()
        alternate.recycle()
    }

    @Test fun serviceEnquiryEntersGentlyWhileIdentityPriceAndRouteAreAlreadyReadable() {
        val source=image()
        for(style in styles) {
            val spec=ad(style).copy(offeringType="SERVICE",catalogueTitle="Professional Logo Design Services")
            val opening=frame(spec,listOf(source),0f);val settled=frame(spec,listOf(source),1f)
            assertEquals("Essential copy stays still from the first frame",0,changes(opening,settled,90,520))
            assertTrue("The enquiry receives a restrained entrance",changes(opening,settled,540,1090)>100)
            listOf(opening,settled).forEach(Bitmap::recycle)
        }
        source.recycle()
    }
    @Test fun feedPhotosStayLeftOfTheMeasuredActionRailAndStatusUsesItsExtraWidth() {
        val source=image()
        for(style in styles+AdTemplateRegistry.sanaa.map {it.id}) {
            fun spec(channel:String):AmaraAdSpec {
                val base=ad(style)
                return base.copy(studio=JSONObject(base.studio?.toString() ?: "{}")
                    .put("channel",channel).put("sanaa_art_revision",AdTemplateRegistry.SANAA_REVISION))
            }
            for(time in listOf(0f,4f,10f)) {
                val feed=frame(spec("tiktok"),listOf(source),time)
                assertFalse("$style $time product stays clear of feed actions",(506 until 1240).any {y ->
                    (600 until 720).any {x ->feed.getPixel(x,y)==Color.BLUE}})
                feed.recycle()
            }
            val feed=frame(spec("tiktok"),listOf(source))
            val status=frame(spec("status"),listOf(source))
            fun area(b:Bitmap)=(510 until 1140 step 2).sumOf {y ->(0 until 720 step 2).count {x ->b.getPixel(x,y)==Color.BLUE}}
            assertTrue("Status uses the width available without a feed rail",area(status)>area(feed)*1.2)
            source.let {listOf(feed,status).forEach(Bitmap::recycle)}
        }
        source.recycle()
    }
    @Test fun currentSanaaPortraitsKeepBuyingCopyAboveTheCaptionAndHoldALargeWholePhoto() {
        val source = image(350, 600)
        for (style in AdTemplateRegistry.sanaa.map { it.id }) {
            val spec = ad(style).copy(studio = JSONObject().put("sanaa_art_revision", AdTemplateRegistry.SANAA_REVISION))
            val base = frame(spec, listOf(source))
            val changedPrice = frame(spec.copy(price = "250,000/= per piece"), listOf(source))
            val changedContact = frame(spec.copy(whatsapp = "+256711222333"), listOf(source))
            val close = frame(spec, listOf(source), 7f)
            val historical = frame(spec.copy(studio = null), listOf(source))
            assertTrue(changes(base, changedPrice, 390, 480) > 100)
            assertTrue(changes(base, changedContact, 490, 540) > 100)
            val area = (570 until 1060 step 2).sumOf { y -> (38 until 626 step 2).count { x -> base.getPixel(x, y) == Color.BLUE } } * 4
            assertTrue("$style keeps a large complete tall product", area > 110_000)
            assertTrue(base.sameAs(close))
            assertFalse("Earlier prepared briefs retain their original composition", base.sameAs(historical))
            listOf(base, changedPrice, changedContact, close, historical).forEach(Bitmap::recycle)
        }
        source.recycle()
    }
}
