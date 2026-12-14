package co.sanaa.agent.actions

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** No device identity, network, queue or customer records required. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioCatalogueCoverageTest {
    @Test fun allFamiliesCanPrepareProductsAndServicesForEachPlacement() {
        SanaaFonts.initialize(ApplicationProvider.getApplicationContext())
        val photo = Bitmap.createBitmap(500, 420, Bitmap.Config.ARGB_8888)
        photo.eraseColor(Color.WHITE)
        Canvas(photo).drawOval(24f, 60f, 446f, 365f, Paint().apply { color = Color.BLUE })
        val frame = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        val failures = mutableListOf<String>()
        val names = listOf(
            "Handmade wall clocks",
            "Computer repairs and preventive maintenance for schools and small businesses in Kampala",
            "Logo design",
            "Wedding and introduction photography — full day coverage and edited digital gallery",
            "4-in-1 USB-C charging cable with braided cord and adjustable magnetic clip for phones and tablets",
        )
        for ((i, title) in names.withIndex()) {
            val service = i in 1..3
            val raw = JSONObject().put("slug", "example-$i").put("shop_scope","1:2")
                .put("offering_type", if (service) "SERVICE" else "PRODUCT")
                .put("unit", "pair").put("pricing_type", if (i == 1) "fixed" else "starting")
            val listing = SokoListing(if (service) "service:$i" else "$i", title,
                "Request a choice of colours.\nAvailable by appointment.",
                if (i == 2) 0 else 150000, if (service) "Services" else "Accessories", 1, 0,
                if (service) null else 2, "https://example.test/offer.jpg", raw)
            val price = listOf("150,000/= per pair", "150,000/=", "Ask for a quote", "From 150,000/=", "150,000/= per pair")[i]
            assertEquals(price, AmaraAdSpec.price(listing))
            for (style in ProductAdTemplate.entries) for (channel in AdStudioPolicy.channels.keys) {
                try {
                    val options = AdStudioPolicy.defaults(channel).put("templates", JSONArray().put(style.id))
                        .put("showDescription", i != 4).put("showPhone", false).put("showPrice", i != 4)
                    val destination = when(channel) {
                        "groups" -> AmaraCreativeDirector.Channel.WHATSAPP_GROUP
                        "status" -> AmaraCreativeDirector.Channel.STATUS
                        else -> AmaraCreativeDirector.Channel.TIKTOK
                    }
                    val base = AmaraAdSpec.from(listing, businessName = "Example Studio", artworkTemplate = style.id)
                    val plan = AmaraCreativeDirector.forChannel(base, listing, destination, 0)
                    val applied = AdStudioPolicy.finishArtwork(
                        AdStudioPolicy.apply(plan, listing, channel, "1:2", 1, options, style.id), channel)
                    val ad = if (channel == "youtube") co.sanaa.agent.core.shorts.YouTubeLinkPolicy.artwork(applied) else applied
                    assertEquals(if (i == 4) "" else price, ad.price)
                    assertNull(ad.whatsapp)
                    assertEquals(service, ad.offeringType == "SERVICE")
                    assertEquals(style, ProductAdTemplate.current(ad))
                    val scene = AmaraConversionScene(ad, listOf(photo), channel == "groups")
                    scene.draw(Canvas(frame), if (channel == "groups") 0f else 29.95f)
                } catch (e: Exception) {
                    failures.add("$i/$channel/$style ${e.message} ${e.stackTrace.firstOrNull()}")
                }
            }
        }
        frame.recycle()
        photo.recycle()
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
