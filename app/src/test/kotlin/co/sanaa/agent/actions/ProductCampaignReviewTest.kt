package co.sanaa.agent.actions

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Local catalogue fixture only. No account, phone, publication queue or network required. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProductCampaignReviewTest {
    @Test fun renderLocalReview() {
        val root = System.getenv("SOKO_STUDIO_INPUT")?.let(::File) ?: return
        val out = File(requireNotNull(System.getenv("SOKO_STUDIO_OUT"))).apply { mkdirs() }
        val items = JSONArray(root.resolve("products.json").readText())
        SanaaFonts.initialize(ApplicationProvider.getApplicationContext())
        for ((i, style) in ProductAdTemplate.entries.withIndex()) {
            val row = items.getJSONObject(listOf(0,1,2,3,1,2,3,0)[i])
            val paths = row.getJSONArray("photos")
            val photos = (0 until paths.length()).map { root.resolve(paths.getString(it)).readBytes() }
            val urls = photos.map { "https://example.test/offer-"+BoundTikTokMedia.sha256(it)+".jpg" }
            val raw = JSONObject().put("gallery_urls",JSONArray(urls)).put("shop_name",row.getString("brand"))
                .put("whatsapp_number",row.getString("phone")).put("unit",row.getString("unit").removePrefix("per "))
            val listing = SokoListing(row.getString("id"),row.getString("catalogue_title"),row.getString("description"),
                row.getString("amount").removeSuffix("/=").replace(",","").toLong(),"",urls.size,0,null,urls.first(),raw)
            val base = AmaraAdSpec.from(listing,artworkTemplate=style.id)
            val plan = AmaraCreativeDirector.forChannel(base,listing,AmaraCreativeDirector.Channel.STATUS,0)
            val ad = AdStudioPolicy.apply(plan,listing,"status","1:2",1,
                AdStudioPolicy.defaults("status").put("templates",JSONArray().put(style.id)),style.id)
            val source = photos.map { BitmapFactory.decodeByteArray(it,0,it.size)!! }
            fun export(spec: AmaraAdSpec, suffix: String, times: List<Float>) {
                val square = spec.aspect=="square"
                val frame = Bitmap.createBitmap(720,if(square)720 else 1280,Bitmap.Config.ARGB_8888)
                val scene = AmaraConversionScene(spec,source,square)
                times.forEachIndexed { index,t ->
                    scene.draw(Canvas(frame),t)
                    out.resolve(style.id+suffix+(if(times.size>1) index.toString() else "")+".jpg")
                        .outputStream().use { check(frame.compress(Bitmap.CompressFormat.JPEG,96,it)) }
                }
                frame.recycle()
            }
            export(ad.copy(format="photo",motion=null), "", listOf(0f))
            export(ad.copy(format="photo",motion=null,aspect="square"), "-square",listOf(0f))
            export(ad, "-frame", listOf(0f,3f,6.4f,9f,11.9f,14.95f))
            export(co.sanaa.agent.core.shorts.YouTubeLinkPolicy.artwork(ad.copy(motion=ad.motion!!.copy(placement="tiktok"))),
                "-shorts",listOf(14.95f))
            source.forEach(Bitmap::recycle)
            val films = System.getenv("SOKO_STUDIO_FILMS")
            if (films=="1" || films?.split(',')?.contains(style.id)==true)
                NativeArtworkReviewVideo.write(ad,photos,out.resolve(style.id+".mp4"))
        }
    }
}
