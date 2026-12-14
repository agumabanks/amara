package co.sanaa.agent.actions

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import co.sanaa.agent.core.shorts.YouTubeLinkPolicy
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.AmaraMotionPlan
import co.sanaa.agent.modules.ProductAdTemplate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProductAdSceneTest {
    // v6 bound ads must continue replaying the old closing frame and photo order.
    private val historical = listOf(ProductAdTemplate.BRIGHT, ProductAdTemplate.FROSTED, ProductAdTemplate.SPORT,
        ProductAdTemplate.MIDNIGHT, ProductAdTemplate.PRISM, ProductAdTemplate.ORBIT)
    private fun ad(template: ProductAdTemplate) = AmaraAdSpec(
        "Pink Pugs + Hugs Backpack", "56,000/=", "+256700000000", "Example shop", template = template.id,
        motion = AmaraMotionPlan("photo-reveal", "Pink Pugs + Hugs Backpack", "Padded shoulder straps.", "Ask for details.", "description"),
    )

    private fun bitmap(color: Int? = null) = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).apply {
        color?.let(::eraseColor)
    }

    @Test fun productionUsesRealAnglesAndTheExistingCloser() {
        val photos = listOf(Color.RED, Color.BLUE, Color.MAGENTA).map { color ->
            Bitmap.createBitmap(420, 660, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        }
        val frame = bitmap()
        val closer = bitmap()
        SokoSignatureMotion.draw(Canvas(closer), 1.5f)
        for (template in historical) {
            val spec = ad(template)
            val scene = AmaraMotionScene(spec, photos)
            assertEquals(15, AmaraMotionScene.durationSeconds(spec))
            val (x, y) = if (template == ProductAdTemplate.SPORT) 320 to 765 else 320 to 622
            listOf(.9f to Color.RED, 3.65f to Color.BLUE, 6.85f to Color.MAGENTA, 10.1f to Color.RED).forEach { (t, color) ->
                scene.draw(Canvas(frame), t)
                assertEquals("${template.id} at $t", color, frame.getPixel(x, y))
                var height = 0
                for (row in 240 until 1090) if (frame.getPixel(x, row) == color) height++
                assertTrue("${template.id} should give the hero most of the photo area", height > 360)
            }
            scene.draw(Canvas(frame), 13.5f)
            assertTrue("${template.id} must use the existing Soko animation", frame.sameAs(closer))
        }
        (photos + frame + closer).forEach(Bitmap::recycle)
    }

    @Test fun transitionsKeepTheHeadlineAndPriceClearAndRespectPhoneVisibility() {
        val photos = listOf(Color.RED, Color.BLUE, Color.MAGENTA).map { color ->
            Bitmap.createBitmap(420, 660, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        }
        val cover = bitmap()
        val frame = bitmap()
        // The animated light behind the type can change, so compare the solid ink only.
        fun ink(image: Bitmap, top: Int, width: Int, height: Int): IntArray =
            IntArray(width * height).also { image.getPixels(it, 0, width, 54, top, width, height) }
        for (template in historical) {
            val foreground = Color.parseColor(when (template) {
                ProductAdTemplate.BRIGHT -> "#102756"
                ProductAdTemplate.FROSTED -> "#301d46"
                ProductAdTemplate.SPORT -> "#efffdd"
                ProductAdTemplate.MIDNIGHT -> "#f4f8ff"
                ProductAdTemplate.PRISM -> "#201735"
                ProductAdTemplate.ORBIT -> "#f5fbff"
                else -> error("No v6 fixture")
            })
            fun sameText(): Boolean {
                val a = ink(cover, 158, 554, 170)
                val b = ink(frame, 158, 554, 170)
                assertTrue(a.count { it == foreground } > 1000)
                return a.indices.all { a[it] != foreground || b[it] == foreground }
            }
            val spec = ad(template)
            val scene = AmaraMotionScene(spec, photos)
            scene.draw(Canvas(cover), 1f)
            for (time in listOf(2.91f, 5.89f, 8.24f, 9.55f)) {
                scene.draw(Canvas(frame), time)
                assertTrue("Header at $time in $template", sameText())
                val y = if (template == ProductAdTemplate.SPORT) 400 else 1040
                assertEquals(cover.getPixel(96, y), frame.getPixel(96, y))
            }
            scene.draw(Canvas(frame), 8.7f)
            assertEquals(Color.RED, frame.getPixel(22, 712))
            scene.draw(Canvas(frame), 11f)
            assertFalse(sameText())
            val hidden = spec.copy(studio = org.json.JSONObject().put("showPhone", false))
            AmaraMotionScene(hidden, photos).draw(Canvas(frame), 11f)
            assertTrue(sameText())
        }
        (photos + cover + frame).forEach(Bitmap::recycle)
    }

    @Test fun serviceEnquiriesAndExtremePhotoDimensionsWorkAcrossFormats() {
        val tall = Bitmap.createBitmap(120, 1440, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val wide = Bitmap.createBitmap(1440, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val product = bitmap()
        val service = bitmap()
        for (template in historical) {
            val item = ad(template).copy(headline = "Wedding photography and event coverage for families and businesses",
                price = "From UGX 1,250,000 per session")
            val enquiry = item.copy(offeringType = "SERVICE")
            for (image in listOf(tall, wide)) {
                ProductAdScene(item, listOf(image), template, false).draw(Canvas(product), 10.8f)
                ProductAdScene(enquiry, listOf(image), template, false).draw(Canvas(service), 10.8f)
                assertFalse(product.sameAs(service))
                ProductAdScene(enquiry, listOf(image), template, false).draw(Canvas(service), 4f)
                assertTrue((600..830).any { service.getPixel(331, it) == image.getPixel(0, 0) })
            }
            val brief = enquiry.copy(price = "", whatsapp = null,
                motion = enquiry.motion!!.copy(direction = "kinetic", detail = "Choose your session length."))
            for (square in listOf(true, false)) {
                product.eraseColor(Color.TRANSPARENT)
                service.eraseColor(Color.TRANSPARENT)
                val scene = ProductAdScene(brief, listOf(tall), template, square)
                scene.draw(Canvas(product), 0f)
                scene.draw(Canvas(service), 4f)
                assertEquals(square, product.sameAs(service))
            }
        }
        listOf(tall, wide, product, service).forEach(Bitmap::recycle)
    }

    @Test fun serviceCoverEdgesRemainVisibleDuringDetailShots() {
        val logo = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
            val brush = android.graphics.Paint().apply { color = Color.BLUE }
            Canvas(this).drawRect(0f, 45f, 480f, 70f, brush)
            Canvas(this).drawRect(0f, 570f, 480f, 595f, brush)
        }
        val screen = bitmap()
        for (template in historical) {
            val item = ad(template).copy(offeringType = "SERVICE", headline = "Logo design")
            val scene = ProductAdScene(item, listOf(logo), template, false)
            for (time in listOf(.18f, 4f, 8.7f, 11f)) {
                scene.draw(Canvas(screen), time)
                val stripes = (340..1090).filter { screen.getPixel(331, it) == Color.BLUE }
                assertTrue("$template at $time", stripes.isNotEmpty() && stripes.last() - stripes.first() > 350)
            }
        }
        screen.recycle()
        logo.recycle()
    }

    @Test fun squareGlassUsesTheTallColumnOrWideStageWithoutShrinkingTheProduct() {
        val poster = Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888)
        val tall = Bitmap.createBitmap(400, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val wide = Bitmap.createBitmap(600, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        for (template in listOf(ProductAdTemplate.PRISM, ProductAdTemplate.ORBIT)) {
            val item = ad(template).copy(aspect = "square", format = "photo", motion = null)
            ProductAdScene(item, listOf(tall), template, true).draw(Canvas(poster), 0f)
            assertTrue((0 until 720).count { poster.getPixel(480, it) == Color.RED } >= 450)
            ProductAdScene(item, listOf(wide), template, true).draw(Canvas(poster), 0f)
            assertTrue((0 until 720).count { poster.getPixel(it, 400) == Color.BLUE } >= 630)
        }
        listOf(tall, wide, poster).forEach(Bitmap::recycle)
    }

    @Test fun eachLandscapeAngleUsesTheScreenWidthWithBothEdgesInView() {
        val poster = bitmap()
        val portrait = Bitmap.createBitmap(320, 500, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val landscape = Bitmap.createBitmap(610, 310, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
            val brush = android.graphics.Paint().apply { color = Color.GREEN }
            Canvas(this).drawRect(0f, 0f, 12f, 310f, brush)
            Canvas(this).drawRect(598f, 0f, 610f, 310f, brush)
        }
        for (template in historical) {
            val item = ad(template).copy(headline = "Wide product")
            val scene = ProductAdScene(item, listOf(landscape, portrait, landscape), template, false)
            val row = if (template == ProductAdTemplate.SPORT) 792 else 650
            for (time in listOf(0f, .18f, 6.7f, 10.7f)) {
                scene.draw(Canvas(poster), time)
                val stripes = (0..719).filter { poster.getPixel(it, row) == Color.GREEN }
                assertTrue("$template at $time", stripes.isNotEmpty() && stripes.last() - stripes.first() > 595)
            }
            scene.draw(Canvas(poster), 4f)
            assertEquals(Color.RED, poster.getPixel(320, row))
        }
        listOf(landscape, portrait, poster).forEach(Bitmap::recycle)
    }

    @Test fun singleImageReframesAndShortsKeepsTheSearchActionInTheCloser() {
        val image = Bitmap.createBitmap(430, 660, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val first = bitmap()
        val later = bitmap()
        val linked = ad(ProductAdTemplate.MIDNIGHT)
        val scene = AmaraMotionScene(linked, listOf(image))
        scene.draw(Canvas(first), 1.1f)
        scene.draw(Canvas(later), 3.2f)
        assertFalse(first.sameAs(later))
        assertEquals(Color.RED, later.getPixel(320, 620))
        assertEquals(first.getPixel(290, 1012), later.getPixel(290, 1012))
        scene.draw(Canvas(first), 13.5f)
        AmaraMotionScene(YouTubeLinkPolicy.artwork(linked), listOf(image)).draw(Canvas(later), 13.5f)
        assertEquals(first.getPixel(326, 530), later.getPixel(326, 530))
        assertFalse(first.sameAs(later))
        for (template in historical) {
            val square = ad(template).copy(aspect = "square", format = "photo", motion = null)
            val poster = AmaraAdRenderer.render(AdStudioPreview.samplePhoto(), square)
            val decoded = BitmapFactory.decodeByteArray(poster, 0, poster.size)
            assertEquals(1080, decoded.width)
            assertEquals(1080, decoded.height)
            decoded.recycle()
        }
        listOf(image, first, later).forEach(Bitmap::recycle)
    }
}
