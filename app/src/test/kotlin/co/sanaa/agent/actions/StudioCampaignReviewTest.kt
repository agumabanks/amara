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

/** Opt-in local review. Use the same input and production renderers for every design. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioCampaignReviewTest {
    @Test fun compareDesigns() {
        val root = System.getenv("STUDIO_INPUT")?.let(::File) ?: return
        val out = File(requireNotNull(System.getenv("STUDIO_OUT"))).apply { mkdirs() }
        val items = JSONArray(root.resolve("products.json").readText())
        SanaaFonts.initialize(ApplicationProvider.getApplicationContext())
        val designs = System.getenv("DESIGNS")?.split(',')
        val ids = System.getenv("ITEMS")?.split(',')
        val films = System.getenv("FILMS")?.split(',').orEmpty()
        for (i in 0 until items.length()) {
            val row = items.getJSONObject(i)
            val id = row.getString("id")
            if (ids!=null && id !in ids) continue
            val paths = row.getJSONArray("photos")
            val photos = (0 until paths.length()).map { root.resolve(paths.getString(it)).readBytes() }
            val urls = photos.mapIndexed { index, bytes ->
                row.optJSONArray("urls")?.getString(index) ?: "https://example.test/offer-"+BoundTikTokMedia.sha256(bytes)+".jpg"
            }
            val originals=urls.zip(photos).toMap()
            val raw = JSONObject().put("gallery_urls",JSONArray(urls)).put("shop_name",row.getString("brand"))
                .put("whatsapp_number",row.getString("phone")).put("unit",row.getString("unit").removePrefix("per "))
                .put("offering_type",if(row.optBoolean("service")) "SERVICE" else "PRODUCT")
                .put("summary",row.optString("summary")).put("delivery_timeframe",row.optString("time"))
                .put(StudioCatalogue.GALLERY,JSONArray(urls))
            val listing = SokoListing(id,row.getString("catalogue_title"),row.getString("description"),
                row.getString("amount").removeSuffix("/=").replace(",","").toLong(),"",urls.size,0,null,urls.first(),raw)
            for (style in ProductAdTemplate.entries) {
                val grid=System.getenv("TIKTOK_GRID")?.split(',')?.getOrNull(i)==style.id
                if (!grid && designs!=null && style.id !in designs) continue
                val prefix = "$id-${style.id}"
                val base = AmaraAdSpec.from(listing,artworkTemplate=style.id)
                fun ad(channel: String): AmaraAdSpec {
                    val placement = when (channel) {
                        "groups" -> AmaraCreativeDirector.Channel.WHATSAPP_GROUP
                        "status" -> AmaraCreativeDirector.Channel.STATUS
                        else -> AmaraCreativeDirector.Channel.TIKTOK
                    }
                    val plan = AmaraCreativeDirector.forChannel(base,listing,placement,0)
                    val options = AdStudioPolicy.defaults(channel).put("templates",JSONArray().put(style.id))
                    return AdStudioPolicy.finishArtwork(AdStudioPolicy.apply(plan,listing,channel,"1:2",1,options,style.id),channel)
                }
                val poster=ad("groups")
                val selected=StudioGallery.load(urls.first(),poster,originals::getValue)
                if(grid && designs!=null && style.id !in designs) {
                    out.resolve("$prefix-tiktok.jpg").writeBytes(
                        AdStudioPreview.frames(ad("tiktok"),selected,firstFrameOnly=true,detailed=true).first())
                    continue
                }
                out.resolve("$prefix.jpg").writeBytes(AmaraAdRenderer.render(selected,poster))
                if (System.getenv("SQUARE_ONLY")=="1") continue
                val story = ad("status")
                out.resolve("$prefix-story.jpg").writeBytes(AmaraAdRenderer.render(selected,story.copy(format="photo",motion=null)))
                if (System.getenv("FRAMES")=="1") {
                    out.resolve("$prefix-tiktok.jpg").writeBytes(
                        AdStudioPreview.frames(ad("tiktok"),selected,firstFrameOnly=true,detailed=true).first())
                    AdStudioPreview.frames(story,selected,detailed=true).forEachIndexed { index, frame ->
                        out.resolve("$prefix-f$index.jpg").writeBytes(frame)
                    }
                    val shorts=co.sanaa.agent.core.shorts.YouTubeLinkPolicy.artwork(ad("youtube"))
                    out.resolve("$prefix-shorts.jpg").writeBytes(AdStudioPreview.frames(shorts,selected,detailed=true).last())
                }
                if ("$prefix-tiktok" in films)
                    NativeArtworkReviewVideo.write(ad("tiktok"),selected,out.resolve("$prefix-tiktok.mp4"))
                if (prefix in films) NativeArtworkReviewVideo.write(story,selected,out.resolve("$prefix.mp4"))
            }
        }
    }
}
