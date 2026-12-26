package co.sanaa.agent.actions

import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.AdStudioService
import co.sanaa.agent.core.shorts.YouTubeLinkPolicy
import co.sanaa.agent.modules.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Exercises the production channel policy and renderer for every selectable design.
 * Optional, hash-verified merchant inputs and review outputs remain outside Git. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdStudioDesignMatrixTest {
    @Test fun everyChannelDesignHasInspectableArtworkAndAnHonestChannelBrief() {
        SanaaFonts.initialize(ApplicationProvider.getApplicationContext())
        val review = System.getenv("STUDIO_MATRIX_REVIEW")?.let { JSONArray(File(it).readText()) }
        if (review != null) {
            for (i in 0 until review.length()) {
                val item = review.getJSONObject(i)
                renderMatrix(item.getString("brief"), System.getenv("STUDIO_MATRIX_OUTPUT")?.let { "$it/${item.getString("id")}" })
            }
        } else renderMatrix(System.getenv("STUDIO_MATRIX_BRIEF"), System.getenv("STUDIO_MATRIX_OUTPUT"))
    }
    private fun renderMatrix(briefPath: String?, outputPath: String?) {
        val brief = briefPath?.let { JSONObject(File(it).readText()) }
        val out = outputPath?.let(::File)?.apply { mkdirs() }
        val assets = brief?.getJSONArray("assets")
        val photos = if (assets == null) listOf(AdStudioPreview.samplePhoto()) else
            (0 until assets.length()).map { n ->
                val asset = assets.getJSONObject(n)
                File(asset.getString("file")).readBytes().also {
                    assertEquals(asset.getString("sha256"), BoundTikTokMedia.sha256(it))
                }
            }
        val urls = if (assets == null) listOf("https://example.test/headphones.jpg") else
            (0 until assets.length()).map { assets.getJSONObject(it).getString("source") }
        val merchant = brief?.optString("merchant") ?: "Sample merchant"
        val raw = JSONObject().put("shop_name", merchant).put("shop_scope", "7:8")
            .put("slug", "review-product").put("gallery_urls", JSONArray(urls))
            .put("offering_type", brief?.optString("offering_type", "PRODUCT") ?: "PRODUCT")
            .put("pricing_type", brief?.optString("pricing_type", "fixed") ?: "fixed")
            .put("unit", brief?.optString("unit")?.removePrefix("per ") ?: "piece")
        val listing = SokoListing("review", brief?.getString("product") ?: "Over-ear studio headphones",
            brief?.optString("description") ?: "Over-ear design with copper details.",
            brief?.getLong("price_ugx") ?: 100000L, brief?.optString("category") ?: "Audio",
            1, 0, null, urls.first(), raw)
        val matrix = JSONArray()
        out?.resolve("template-catalogue.json")?.writeText(AdStudioService.templateChannels().toString(2))
        for (channel in AdStudioPolicy.channels.keys) for (template in AdTemplateRegistry.ids(channel)) {
            val base = AmaraAdSpec.from(listing, brief?.optString("phone") ?: "+256700000000", merchant,
                artworkTemplate = template)
            val directed = AmaraCreativeDirector.forChannel(base, listing, when (channel) {
                "groups" -> AmaraCreativeDirector.Channel.WHATSAPP_GROUP
                "status" -> AmaraCreativeDirector.Channel.STATUS
                else -> AmaraCreativeDirector.Channel.TIKTOK
            }, 0)
            val options = AdStudioPolicy.defaults(channel).put("templates", JSONArray(listOf(template)))
            val prepared = AdStudioPolicy.finishArtwork(
                AdStudioPolicy.apply(directed, listing, channel, "7:8", 1, options, template), channel)
            val ad = if (channel == "youtube") YouTubeLinkPolicy.artwork(prepared) else prepared
            assertEquals(template, ad.template)
            assertEquals("7:8", ad.studio!!.getString("scope"))
            assertEquals(channel, ad.studio!!.getString("channel"))
            assertEquals(listing.title, ad.catalogueTitle)
            assertEquals(channel == "youtube", ad.youtubeLinkFree)
            assertEquals(if (channel == "groups") "square" else "portrait", ad.aspect)
            val frames = AdStudioPreview.frames(ad, photos, detailed = true)
            val expected = when {
                ad.format != "video" -> 1
                ProductAdTemplate.current(ad) != null -> 6
                else -> 3
            }
            assertEquals(expected, frames.size)
            val dir = out?.resolve("$channel/$template")?.apply { mkdirs() }
            frames.forEachIndexed { index, bytes ->
                val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                try {
                    assertEquals(720, image.width)
                    assertEquals(if (channel == "groups") 720 else 1280, image.height)
                } finally { image.recycle() }
                dir?.resolve("frame-$index.jpg")?.writeBytes(bytes)
            }
            dir?.resolve("spec.json")?.writeText(ad.toJson().toString(2))
            if (channel == "tiktok" && dir != null &&
                "${out?.name}/$template" in System.getenv("STUDIO_MATRIX_VIDEOS").orEmpty().split(',')) {
                NativeArtworkReviewVideo.write(ad, photos, dir.resolve("review.mp4"))
            }
            // Status can explicitly select a still from the same design.
            if (channel == "status") {
                val still = AdStudioPolicy.finishArtwork(AdStudioPolicy.apply(directed, listing, channel, "7:8", 1,
                    JSONObject(options.toString()).put("mediaFormat", "photo"), template), channel)
                assertEquals("photo", still.format)
                assertNull(still.motion)
                val stillFrames = AdStudioPreview.frames(still, photos, detailed = true)
                assertEquals(1, stillFrames.size)
                dir?.resolve("status-photo.jpg")?.writeBytes(stillFrames.single())
            }
            matrix.put(JSONObject().put("channel", channel).put("template", template)
                .put("format", ad.format).put("times", JSONArray(AdStudioPreview.times(ad)))
                .put("frameSha256", JSONArray(frames.map(BoundTikTokMedia::sha256))))
        }
        assertEquals(4 * 21, matrix.length())
        out?.resolve("matrix.json")?.writeText(matrix.toString(2))
        photos.forEachIndexed { index, bytes -> out?.resolve("photo-${index + 1}.jpg")?.writeBytes(bytes) }
    }
}
