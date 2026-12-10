package co.sanaa.agent.core.promote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import androidx.core.content.FileProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfferCopyLayoutTest {
    @Test fun completeHeadlinePriceBrandAndCtaFitAllDesignsAndAlignments() {
        for (aspect in listOf("portrait", "feed", "square", "landscape")) for (design in 0..19) {
            for (alignment in listOf("left", "center", "right")) {
                val recipe = mapOf("title" to "Leather school shoes", "price" to "100000/=", "brand" to "EXAMPLE SHOP",
                    "logo" to "content://example/logo", "cta" to "Ask about sizes", "align" to alignment,
                    "description" to "Leather school shoes. 100000/=. Black finish.")
                val layout = OfferLayout.create(aspect, design%5)
                val copy = OfferCopyLayout(layout, recipe, Color.BLACK)
                val area = layout.copy.let { RectF(it.x.toFloat(), it.y.toFloat(), (it.x+it.w).toFloat(), (it.y+it.h).toFloat()) }
                val label = "$aspect/$design/$alignment"
                assertEquals(label, "Leather school shoes", copy.title!!.text.text.toString())
                assertEquals(label, "EXAMPLE SHOP", copy.brand!!.text.text.toString())
                assertEquals(label, "100,000/=", copy.price)
                assertEquals(label, "Ask about sizes", copy.cta!!.text.text.toString())
                val main = listOf(copy.title.bounds, copy.brand.bounds, copy.logo!!, copy.priceBox!!)
                main.forEach { assertTrue("$label: copy must fit its reserved area: $it / $area", area.contains(it)) }
                assertTrue(label, copy.priceBox.bottom <= area.bottom)
                assertFalse(label, RectF.intersects(copy.title.bounds, copy.priceBox))
                assertFalse(label, RectF.intersects(copy.brand.bounds, copy.title.bounds))
                val footer = layout.footer?.let { RectF(it.x.toFloat(), it.y.toFloat(), (it.x+it.w).toFloat(), (it.y+it.h).toFloat()) } ?: area
                assertTrue(label, footer.contains(copy.cta.bounds))
                if (layout.footer == null) assertFalse(label, RectF.intersects(copy.priceBox, copy.cta.bounds))
                for (block in listOfNotNull(copy.title, copy.brand, copy.cta))
                    for (line in 0 until block.text.lineCount) assertEquals(label, 0, block.text.getEllipsisCount(line))
            }
        }
    }

    @Test fun pricesKeepTheirTermsAndExcessCopyFailsWithEditingGuidance() {
        val layout = OfferLayout.create("square", 4)
        val qualified = OfferCopyLayout(layout, mapOf("title" to "School shoes", "price" to "From UGX 100,000"), Color.BLACK)
        assertEquals("From UGX 100,000", qualified.price)
        assertThrows(IllegalArgumentException::class.java) {
            OfferCopyLayout(layout, mapOf("title" to "Very long offering name ".repeat(12)), Color.BLACK)
        }.also { assertTrue(it.message!!.contains("Shorten the headline")) }
        assertThrows(IllegalArgumentException::class.java) {
            OfferCopyLayout(layout, mapOf("title" to "Shoes", "price" to "UGX 100,000 per pair deposit balance on delivery ".repeat(4)), Color.BLACK)
        }.also { assertTrue(it.message!!.contains("price label")) }
    }

    @Test fun renderPhotoAndMotionLayersWithTheSameCommercialCopy() {
        val context = RuntimeEnvironment.getApplication()
        val authority = "${context.packageName}.files"
        FileProvider().attachInfo(context, context.packageManager.resolveContentProvider(authority,
            android.content.pm.PackageManager.GET_META_DATA)!!)
        val directory = File(context.cacheDir, "agent-creatives").apply { mkdirs() }
        fun source(name: String, environment: String, color: Int): String {
            val file = File(directory, "$name.jpg")
            val path = System.getenv(environment)
            if (path != null) File(path).copyTo(file, overwrite=true) else {
                val bitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(color)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                bitmap.recycle()
            }
            return FileProvider.getUriForFile(context, authority, file).toString()
        }
        val photos = listOf(source("first", "AMARA_OFFER_PREVIEW_SOURCE", Color.BLUE),
            source("second", "AMARA_OFFER_PREVIEW_SECOND", Color.RED))
        val output = System.getenv("AMARA_CLIENT_PREVIEW_DIR")?.let { File(it).apply { mkdirs() } }
        for (aspect in listOf("portrait", "feed", "square", "landscape")) {
            for (arrangement in listOf("single", "collage", "pip")) {
                val recipe = mapOf("sources" to photos, "layoutVersion" to 3, "aspect" to aspect,
                    "design" to 4, "title" to "Pink Hummel shoes", "brand" to "EXAMPLE SHOP",
                    "price" to "100000/=", "cta" to "Ask about sizes", "arrangement" to arrangement,
                    "background" to "solid", "description" to "Glitter finish.",
                    "media" to photos.map { mapOf("uri" to it, "fit" to "contain") })
                val designer = OfferDesigner(context, recipe)
                val rendered = designer.render()
                val bitmap = BitmapFactory.decodeByteArray(rendered, 0, rendered.size)
                val layout = designer.composedLayout
                assertEquals(layout.width*3/2, bitmap.width)
                assertEquals(layout.height*3/2, bitmap.height)
                bitmap.recycle()
                output?.resolve("$aspect-$arrangement.jpg")?.writeBytes(rendered)
                if (aspect == "portrait") {
                    output?.resolve("$arrangement-base.jpg")?.writeBytes(designer.renderMotionBase())
                    output?.resolve("$arrangement-overlay.png")?.writeBytes(designer.renderMotionOverlay())
                    val reversed = photos.reversed()
                    val second = OfferDesigner(context, recipe+mapOf("sources" to reversed,
                        "media" to reversed.map { mapOf("uri" to it, "fit" to "contain") }))
                    output?.resolve("$arrangement-second-base.jpg")?.writeBytes(second.renderMotionBase())
                    output?.resolve("$arrangement-second-overlay.png")?.writeBytes(second.renderMotionOverlay())
                }
            }
        }
    }
}
