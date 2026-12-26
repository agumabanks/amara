package co.sanaa.agent.actions

import android.graphics.*
import android.text.StaticLayout
import co.sanaa.agent.core.shorts.YouTubeLinkPolicy
import co.sanaa.agent.modules.*
import kotlin.math.min

/** One stable offer and contact, three questions. Coordinates use the shared 720-unit canvas. */
internal class BuyerStoryScene(
    private val ad: AmaraAdSpec, private val photos: List<Bitmap>, private val square: Boolean,
    private val story: BuyerStory
) {
    private val poster = ad.template in setOf("poster", "square-split")
    private val gallery = ad.template in setOf("gallery", "square-framed")
    private val dark = when (ad.studio?.optString("theme")) {
        "dark" -> true
        "light" -> false
        else -> gallery
    }
    private val accent = Color.parseColor(when (story) {
        BuyerStory.FOOTWEAR -> "#C7FF43"
        BuyerStory.RECEIPTS -> "#FFADBE"
        BuyerStory.PHONE -> "#95C9FF"
    })
    private val ink = Color.parseColor(when (story) {
        BuyerStory.FOOTWEAR -> "#11241E"
        BuyerStory.RECEIPTS -> "#34152A"
        BuyerStory.PHONE -> "#0A203D"
    })
    private val paper = Color.parseColor(when (story) {
        BuyerStory.FOOTWEAR -> "#F8FAF2"
        BuyerStory.RECEIPTS -> "#FFF8F4"
        BuyerStory.PHONE -> "#F3F7FF"
    })
    private val bg = if (dark) ink else paper
    private val fg = if (dark) paper else ink
    private val left = 44f
    private val width = if (square || ad.studio?.optString("channel") == "status") 632 else 550
    private val top = if (square) 28f else 100f
    private val footer = if (square) 556f else 830f
    private val imageY = if (square) 179f else 306f
    private val nameY = footer - if (square) 103 else 133
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val layouts = mutableMapOf<String, StaticLayout>()
    private fun clean(s: String): String {
        val text = if (AdStudioPolicy.visible(ad, "showPrice")) s else AdStudioPolicy.withoutPrices(s)
        return if (ad.youtubeLinkFree) YouTubeLinkPolicy.clean(text, YouTubeLinkPolicy.Surface.TITLE) else text
    }
    private val name = clean(story.displayTitle(ad.catalogueTitle.ifBlank { ad.headline }))
    private val phone = ad.whatsapp?.takeIf { AdStudioPolicy.visible(ad, "showPhone") }
    private val route = when {
        phone != null -> "WhatsApp  " + phone.replace(Regex("""^(\+256)(\d{3})(\d{3})(\d{3})$"""), "$1 $2 $3 $4")
        ad.youtubeLinkFree -> "Search Soko 24"
        AdStudioPolicy.visible(ad, "showLink") -> "soko24.co"
        else -> error("A shopping route is required")
    }
    private val price = if (AdStudioPolicy.visible(ad, "showPrice")) ad.price else ""
    private fun layout(s: String, w: Int, h: Int, size: Int, color: Int): StaticLayout =
        layouts.getOrPut("$w/$h/$size/$color/$s") {
            CommercialTitle.fit(s, w, h, size.toFloat(), 14f, color, focus = true)
        }

    internal val identity = layout(name, width, if (square) 48 else 60, if (square) 26 else 30, fg)
    private val headlineHeight = if (square) 95 else 154
    private val angles = story == BuyerStory.FOOTWEAR && ad.gallery.size == 3 && photos.size == 3
    internal val headlines = story.beats.mapIndexed { i, beat ->
        val message = when {
            i == 0 -> story.opening(ad.template)
            angles && i == 1 -> "Check the sole and the laces."
            else -> beat
        }
        layout(message, width, headlineHeight, if (square) 42 else 68, if (poster) ink else fg)
    }

    private fun block(canvas: Canvas, text: StaticLayout, x: Float, y: Float, height: Int) {
        AdTextLayout.draw(canvas, text, x, y + (height - text.height) / 2f)
    }

    fun draw(c: Canvas, seconds: Float) {
        val stage = (seconds / 3).toInt().coerceIn(0, 2)
        fun box(x: Float, y: Float, w: Float, h: Float, color: Int) {
            p.color = color
            c.drawRect(x, y, x + w, y + h, p)
        }
        fun label(text: String, y: Float, height: Int, size: Int, color: Int = fg,
                  x: Float = left, w: Int = width) {
            if (text.isNotBlank()) block(c, layout(text, w, height, size, color), x, y, height)
        }
        c.drawColor(bg)
        val strip = if (square) 12f else 62f
        box(0f, 0f, 720f, strip, accent)
        if (story == BuyerStory.RECEIPTS) {
            p.color = bg
            for (i in 0..18) c.drawCircle(i * 40f, strip, 9f, p)
        }
        label(clean(ad.brand), top, 36, 22, w = width - 113)
        label("Soko24", top, 36, 23, x = left + width - 96, w = 96)
        box(left, top + 39, width.toFloat(), 2f, fg)
        if (poster) box(0f, top + 43, 720f, headlineHeight + 6f, accent)
        block(c, headlines[stage], left, top + 46, headlineHeight)
        if (story == BuyerStory.RECEIPTS)
            for (i in 0 until width / 22) box(left + i * 22, imageY, 12f, 2f, fg)

        val photo = if (angles) photos[(stage + 1) % 3] else photos.first()
        val device = story == BuyerStory.PHONE
        val room = nameY - imageY - if (device) 36 else 12
        val photoWidth = if (device) width * .48f else width.toFloat()
        val scale = min(photoWidth / photo.width, room / photo.height)
        val w = photo.width * scale
        val h = photo.height * scale
        val x = left + (photoWidth - w) / 2
        val y = imageY + 6 + (room - h) / 2
        if (gallery) box(x - 4, y - 4, w + 8, h + 8, accent)
        p.color = Color.WHITE
        c.drawBitmap(photo, null, RectF(x, y, x + w, y + h), p)
        if (device) {
            val lx = left + width * .52f
            val ly = imageY + room / 2 - 69
            listOf("Battery health", "Storage", "Unit photos").forEachIndexed { i, text ->
                val row = ly + i * 49
                if (stage == i) box(lx, row, width * .48f, 46f, accent)
                label("0${i + 1}   $text", row, 46, 25, if (stage == i) ink else fg,
                    lx + 8, (width * .48f).toInt() - 16)
            }
            label("CATALOGUE IMAGE", nameY - 26, 22, 16)
        }
        block(c, identity, left, nameY, if (square) 48 else 60)
        if (price.isNotBlank()) {
            val parts = AdPriceDisplay.parts(price)
            val amount = if (parts.amount.endsWith("/=")) "UGX " + parts.amount.removeSuffix("/=") else parts.amount
            val line = listOf(parts.qualifier, amount).filter(String::isNotBlank).joinToString(" ")
            val priceY = nameY + if (square) 48 else 60
            val height = if (square) 51 else 68
            val unitWidth = if (parts.unit.isBlank()) 0 else 144
            label(line, priceY, height, if (square) 42 else 54, w = width - unitWidth)
            label(parts.unit, priceY, height, 20, x = left + width - 132, w = 132)
        }
        box(0f, footer, 720f, if (square) 164f else 450f, ink)
        box(0f, footer, 720f, 7f, accent)
        label(story.responsePrompt(name), footer + 16, 50, 36, accent)
        label(route, footer + 68, 46, 32, Color.WHITE)
        val step = (width + 10) / 3f
        if (!square && ad.format == "video") {
            for (i in 0..2) box(left + i * step, footer + 127, step - 10, 5f,
                if (stage == i) accent else 0x55ffffff)
        }
        if (!square) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 5f
            p.color = accent
            p.alpha = 32
            for (i in 0..7) c.drawCircle(625f, 1350f, 93f + i * 30, p)
            p.style = Paint.Style.FILL
        }
    }
}
