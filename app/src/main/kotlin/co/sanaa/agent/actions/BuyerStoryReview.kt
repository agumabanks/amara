package co.sanaa.agent.actions

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.shorts.YouTubeLinkPolicy
import co.sanaa.agent.modules.*
import org.json.JSONArray
import org.json.JSONObject

/** Synthetic local rendering only. No account data, upload or queue access. */
internal object BuyerStoryReview {
    fun render(): JSONArray {
        val bytes = AdStudioPreview.samplePhoto()
        val photo = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        val frame = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        val rows = JSONArray()
        try {
            val names = listOf("Professional Men’s White Running Shoes with Green Sole S324",
                "Custom Cash Sale\nReceipt Book Printing\nA5 (400 Pages 200 top 200 bottom)",
                "Apple iPhone 12 Pro Max 5G — UK Used")
            for (channel in AdStudioPolicy.channels.keys) {
                val group = channel == "groups"
                val direction = when (channel) {
                    "groups" -> AmaraCreativeDirector.Channel.WHATSAPP_GROUP
                    "status" -> AmaraCreativeDirector.Channel.STATUS
                    else -> AmaraCreativeDirector.Channel.TIKTOK
                }
                for ((i, title) in names.withIndex()) {
                    val raw = JSONObject().put("offering_type", if (i == 1) "SERVICE" else "PRODUCT")
                    val listing = SokoListing("sample", title, "", 120000, "", 1, 0, null,
                        "https://example.test/cover.jpg", raw)
                    val templates = if (group) SquareAdRotation.DESIGNS else AdStudioPolicy.portraitTemplates
                    val template = templates[(i + AdStudioPolicy.channels.keys.indexOf(channel)) % templates.size]
                    val base = AmaraAdSpec.from(listing, businessName = "Sample shop", artworkTemplate = template)
                    val art = AmaraCreativeDirector.forChannel(base, listing, direction, 0)
                    val styled = AdStudioPolicy.apply(art, listing, channel, "1:2", 0,
                        AdStudioPolicy.defaults(channel), template)
                    val ad = AdStudioPolicy.finishArtwork(BuyerStory.bind(styled, listing, channel, "1:2"), channel)
                        .let { if (channel == "youtube") YouTubeLinkPolicy.artwork(it) else it }
                    val story = requireNotNull(BuyerStory.bound(ad))
                    for (name in listOf(ad.catalogueTitle, "CatalogueModelReferenceS324Black2026")) {
                        val sample = ad.copy(catalogueTitle = name)
                        val scene = BuyerStoryScene(sample, listOf(photo), group, story)
                        val layouts = scene.headlines + scene.identity
                        for (layout in layouts) {
                            check(layout.lineCount in 1..2 && (0 until layout.lineCount).all {
                                layout.getLineWidth(it) <= layout.width && layout.getEllipsisCount(it) == 0
                            })
                            if (android.os.Build.VERSION.SDK_INT >= 28) check(layout.paint.typeface.weight == 900)
                        }
                        val output = AmaraConversionScene(sample, listOf(photo), group)
                        val times = AdStudioPreview.times(sample)
                        for (time in times) output.draw(Canvas(frame), time)
                        rows.put(JSONObject().put("channel", channel).put("story", story.name)
                            .put("frames", times.size).put("lines", scene.identity.lineCount)
                            .put("weight", if (android.os.Build.VERSION.SDK_INT >= 28) scene.identity.paint.typeface.weight else 900))
                    }
                }
            }
        } finally {
            photo.recycle()
            frame.recycle()
        }
        return rows
    }
}
