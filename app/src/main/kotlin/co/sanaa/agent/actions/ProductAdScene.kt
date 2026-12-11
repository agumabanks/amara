package co.sanaa.agent.actions

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import co.sanaa.agent.modules.AdStudioPolicy
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.CatalogueVisualReview
import co.sanaa.agent.modules.ProductAdTemplate
import co.sanaa.agent.modules.ProductPhotoCrops
import kotlin.math.min
import kotlin.math.sin

/** Native poster and video artwork share a readable opening and the same catalogue evidence. */
internal class ProductAdScene(
    private val ad: AmaraAdSpec,
    photos: List<Bitmap>,
    private val template: ProductAdTemplate,
    private val square: Boolean,
) {
    companion object {
        const val SECONDS = 15
        private const val CLOSE_AT = 12f
        private const val WIPE_SECONDS = .42f
        fun previewTimes() = listOf(0f, 4f, 13.6f)
        private fun smooth(value: Float): Float {
            val u = value.coerceIn(0f, 1f)
            return u * u * (3f - 2f * u)
        }
        private fun easeOut(value: Float): Float {
            val rest = 1f - value.coerceIn(0f, 1f)
            return 1f - rest * rest * rest
        }
    }

    private data class Palette(val start: Int, val end: Int, val ink: Int, val panel: Int, val panelInk: Int, val accent: Int)
    private val palette = when (template) {
        ProductAdTemplate.BRIGHT -> Palette(0xffe6f4ff.toInt(), 0xffc7e4ff.toInt(), 0xff102756.toInt(), 0xff112c58.toInt(), Color.WHITE, 0xff306ce9.toInt())
        ProductAdTemplate.FROSTED -> Palette(0xffffefed.toInt(), 0xffc0b5ed.toInt(), 0xff301d46.toInt(), 0xfffff2f7.toInt(), 0xff311644.toInt(), 0xff824c9b.toInt())
        ProductAdTemplate.SPORT -> Palette(0xff14251e.toInt(), 0xff21382b.toInt(), 0xffefffdd.toInt(), 0xff1a3027.toInt(), 0xffefffdd.toInt(), 0xffdcfd44.toInt())
        ProductAdTemplate.MIDNIGHT -> Palette(0xff0e172c.toInt(), 0xff244982.toInt(), 0xfff4f8ff.toInt(), 0xff13264a.toInt(), 0xfff4f8ff.toInt(), 0xffb6d2fb.toInt())
    }.let { colors ->
        when (ad.studio?.optString("theme")) {
            "dark" -> if (template in setOf(ProductAdTemplate.BRIGHT, ProductAdTemplate.FROSTED))
                colors.copy(start = colors.ink, end = colors.accent, ink = Color.WHITE, panel = colors.ink, panelInk = Color.WHITE) else colors
            "light" -> if (template in setOf(ProductAdTemplate.SPORT, ProductAdTemplate.MIDNIGHT))
                colors.copy(start = colors.ink, end = colors.accent, ink = colors.start) else colors
            else -> colors
        }
    }
    private val height = if (square) 720f else 1280f
    private val left = if (square) 44f else 54f
    private val right = if (square) 676f else 608f
    private val width = right - left
    private val video = !square && ad.format == "video"
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val heavy = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val background = LinearGradient(55f, 0f, 700f, height, palette.start, palette.end, Shader.TileMode.CLAMP)
    private val images = if (ad.motion?.direction == "kinetic" ||
        CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank { ad.headline }, ad.gallery)) emptyList()
        else photos.take(3).mapIndexed { index, photo ->
            val crop = ad.gallery.getOrNull(index)?.let(ProductPhotoCrops::forUrl)
            val bounds = if (crop != null && photo.width == 720 && photo.height == crop.sourceHeight)
                Rect(crop.left, crop.top, crop.right, crop.bottom) else CataloguePhotoBounds.whatsAppContent(photo)
            Card(photo, bounds, CataloguePhotoBounds.lightStageColor(photo) ?: Color.WHITE)
        }
    private data class Card(val bitmap: Bitmap, val bounds: Rect, val paper: Int)
    private val showDomain = !ad.youtubeLinkFree && AdStudioPolicy.visible(ad, "showLink")
    private val brandLine = if (showDomain) "soko24.co" else "Soko24"
    private val route = when {
        ad.youtubeLinkFree -> "Search Soko 24"
        ad.whatsapp != null && AdStudioPolicy.visible(ad, "showPhone") -> ad.whatsapp
        showDomain -> "Browse on Soko24"
        else -> "Ask for details"
    }
    private val routeLabel = if (route == ad.whatsapp) "WhatsApp" else if (ad.youtubeLinkFree) "Shop search" else "Shop details"
    private val barTop = if (template == ProductAdTemplate.SPORT) {
        if (square) 202f else 357f
    } else if (square) 608f else 1000f
    private val barHeight = if (square) 76f else 102f
    private val titleTop = if (square) 75f else 156f
    private val title = layout(ad.headline, width, if (square) 63f else 86f,
        if (template == ProductAdTemplate.SPORT) barTop - titleTop - 14f else if (square) 142f else 204f,
        palette.ink, heavy)
    private val hasPrice = ad.price.isNotBlank() && AdStudioPolicy.visible(ad, "showPrice")
    private val offer = RectF(left, barTop, right, barTop + barHeight)
    private val photoTop = maxOf(titleTop + title.height + if (square) 19f else 32f,
        if (template == ProductAdTemplate.SPORT) offer.bottom + 27f else if (square) 198f else 339f)
    private val photoBottom = if (template == ProductAdTemplate.SPORT) {
        if (square) 654f else 1090f
    } else offer.top - if (square) 17f else 24f
    private val stage = RectF(left, photoTop, right, photoBottom)
    private val strip = template == ProductAdTemplate.FROSTED && images.size > 1
    private val brightDetail = template == ProductAdTemplate.BRIGHT && !square && images.size > 1 &&
        images.first().bounds.width() > images.first().bounds.height() * 1.35f
    private val hero = RectF(stage).apply {
        if (strip) {
            if (square) right -= 122f else bottom -= 86f
        }
        if (brightDetail) bottom -= 138f
        inset(if (square) 9f else 11f, if (square) 11f else 15f)
    }
    private val brand = layout(ad.brand, width - 162f, if (square) 23f else 24f, 30f, palette.ink, medium)
    private val priceUnitMatch = Regex("(?i)\\s+(?:per\\s+|/\\s+)(.+)$").find(ad.price)
    private val priceWidth = width * .54f - 46f
    private val priceInk = if (template == ProductAdTemplate.SPORT) palette.accent else palette.panelInk
    private val priceUnit = if (hasPrice) priceUnitMatch?.groupValues?.get(1)?.let {
        layout("per $it", priceWidth, if (square) 17f else 21f, 22f, priceInk, medium)
    } else null
    private val price = if (hasPrice) {
        val amount = priceUnitMatch?.let { ad.price.substring(0, it.range.first) } ?: ad.price
        layout(amount, priceWidth, if (square) 43f else 54f,
            barHeight - 16f - (priceUnit?.height ?: 0), priceInk, heavy)
    } else null
    private val routeStart = if (hasPrice) left + width * .54f + 19f else left + 22f
    private val routeType = layout(route, right - routeStart - 18f, if (square) 29f else 32f, 35f, palette.panelInk, heavy)
    private val textAlternative = layout(ad.motion?.takeIf {
        it.detailSource == "description" && AdStudioPolicy.visible(ad, "showDescription")
    }?.detail ?: route, hero.width() - 42f, if (square) 43f else 59f, hero.height() * .63f,
        when (template) {
            ProductAdTemplate.BRIGHT -> Color.WHITE
            ProductAdTemplate.SPORT -> 0xff14251e.toInt()
            else -> palette.ink
        }, heavy)

    private fun layout(text: String, width: Float, maxSize: Float, height: Float, color: Int, face: Typeface): StaticLayout {
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.color = color
            typeface = face
        }
        var size = maxSize
        while (true) {
            textPaint.textSize = size
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, width.toInt().coerceAtLeast(1))
                .setIncludePad(false).setLineSpacing(0f, .97f).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()
            if (layout.height <= height || size <= 9f) return layout
            size -= 1f
        }
    }

    private fun fill(color: Int) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = color
    }

    private fun round(c: Canvas, box: RectF, radius: Float, color: Int) {
        fill(color)
        c.drawRoundRect(box, radius, radius, paint)
    }

    private fun line(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT, alpha: Int = 255) {
        fill(color)
        paint.alpha = alpha
        paint.typeface = medium
        paint.textSize = size
        paint.textAlign = align
        c.drawText(value, x, y, paint)
    }

    private fun backdrop(c: Canvas, t: Float) {
        fill(Color.WHITE)
        paint.shader = background
        c.drawRect(0f, 0f, 720f, height, paint)
        paint.shader = null
        when (template) {
            ProductAdTemplate.BRIGHT, ProductAdTemplate.SPORT -> {
                val sport = template == ProductAdTemplate.SPORT
                val lift = if (video) 24f * easeOut(t / .52f) else 24f
                val edge = stage.top + (if (sport) 33f else 70f) - lift
                fill(palette.accent)
                c.drawPath(Path().apply {
                    moveTo(0f, edge + 68f); lineTo(720f, edge); lineTo(720f, height); lineTo(0f, height); close()
                }, paint)
                if (sport) lanes(c, t)
            }
            ProductAdTemplate.FROSTED -> {
                val glass = RectF(stage).apply { inset(-12f, -7f) }
                round(c, glass, 46f, 0x44ffffff)
                fill(0x86ffffff.toInt())
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.5f
                c.drawRoundRect(glass, 46f, 46f, paint)
            }
            ProductAdTemplate.MIDNIGHT -> Unit
        }
    }

    private fun lanes(c: Canvas, t: Float) {
        paint.strokeWidth = if (square) 2f else 3f
        val offset = if (video) (t * 49f) % 39f else 0f
        repeat(5) { index ->
            val y = stage.bottom - 97f + index * 39f + offset
            fill(0x541e3b2b)
            c.drawLine(-20f, y + 100f, 740f, y - 64f, paint)
        }
    }

    private fun photo(c: Canvas, image: Card, area: RectF, x: Float, y: Float, angle: Float, scale: Float, thumbnail: Boolean = false) {
        val radius = if (thumbnail) 13f else 24f
        val usable = RectF(area).apply { if (!thumbnail) inset(12f, 9f) }
        val fit = min(usable.width() / image.bounds.width(), usable.height() / image.bounds.height()) * scale
        val halfWidth = image.bounds.width() * fit / 2f
        val halfHeight = image.bounds.height() * fit / 2f
        val cx = usable.centerX()
        val cy = usable.centerY()
        val picture = RectF(cx - halfWidth, cy - halfHeight, cx + halfWidth, cy + halfHeight)
        val rimWidth = if (thumbnail) 3f else 7f
        val rim = RectF(picture).apply { inset(-rimWidth, -rimWidth) }
        c.save()
        c.translate(x, y)
        c.rotate(angle, cx, cy)
        round(c, RectF(rim).apply { offset(1f, if (thumbnail) 4f else 11f) }, radius + rimWidth,
            if (template == ProductAdTemplate.MIDNIGHT) 0x62050920 else 0x35132a4e)
        val edge = when (template) {
            ProductAdTemplate.MIDNIGHT -> intArrayOf(0xfff0f8ff.toInt(), 0xff7897cc.toInt(), 0xffc9e6ff.toInt())
            ProductAdTemplate.BRIGHT -> intArrayOf(Color.WHITE, 0xffa7c7f5.toInt(), 0xffe6f2ff.toInt())
            else -> null
        }
        fill(if (template == ProductAdTemplate.SPORT) 0xff203628.toInt() else Color.WHITE)
        if (edge != null) paint.shader = LinearGradient(rim.left, rim.top, rim.right, rim.bottom, edge, null, Shader.TileMode.CLAMP)
        c.drawRoundRect(rim, radius + rimWidth, radius + rimWidth, paint)
        round(c, picture, radius, image.paper)
        c.clipPath(Path().apply { addRoundRect(picture, radius, radius, Path.Direction.CW) })
        fill(Color.WHITE)
        c.drawBitmap(image.bitmap, image.bounds, picture, paint)
        c.restore()
    }

    private data class Beat(val index: Int, val enteredAt: Float)
    private fun currentBeat(t: Float): Beat = when {
        t >= 9.15f && images.size > 2 -> Beat(0, 9.15f)
        t >= 6f && images.size > 1 -> Beat(if (images.size > 2) 2 else 0, 6f)
        t >= 2.85f && images.size > 1 -> Beat(1, 2.85f)
        else -> Beat(0, 0f)
    }

    private fun photography(c: Canvas, t: Float) {
        if (images.isEmpty()) {
            AdTextLayout.draw(c, textAlternative, hero.left + 21f, hero.centerY() - textAlternative.height / 2f)
            return
        }
        val current = currentBeat(t)
        val local = t - current.enteredAt
        val enter = if (video) easeOut(local / .53f) else 1f
        val direction = if (current.index == 2) -1f else 1f
        val drift = if (video) sin(local * 1.7f) * 3f else 0f
        val (x, y, tilt) = when (template) {
            ProductAdTemplate.BRIGHT -> Triple(52f * direction, 16f, 4f * direction)
            ProductAdTemplate.FROSTED -> Triple(30f * direction, 38f, 4f * direction)
            ProductAdTemplate.SPORT -> Triple(68f * direction, -26f, -7f * direction)
            ProductAdTemplate.MIDNIGHT -> Triple(26f * direction, 47f, 7f * direction)
        }
        // Single-photo offers get three reframings of the verified image.
        val push = if (video && images.size == 1)
            easeOut((t - 2.15f) / .62f) - .55f * smooth((t - 5.25f) / .66f) - .45f * smooth((t - 8.6f) / .55f) else 0f
        val pan = if (video && images.size == 1)
            easeOut((t - 2.15f) / .62f) - 2f * smooth((t - 5.25f) / .66f) + smooth((t - 8.6f) / .55f) else 0f
        c.save()
        c.clipRect(RectF(stage).apply { inset(-13f, -9f) })
        if (video && current.enteredAt > 0f && images.size > 1 && local < .32f) {
            val previous = currentBeat(current.enteredAt - .01f)
            val exit = smooth(local / .32f)
            photo(c, images[previous.index], hero, -x * exit * 1.4f, -y * exit, -tilt * exit, 1f - .17f * exit)
        }
        val lean = when (template) {
            ProductAdTemplate.FROSTED -> -1f
            ProductAdTemplate.SPORT -> -2f
            ProductAdTemplate.MIDNIGHT -> 2f
            ProductAdTemplate.BRIGHT -> 0f
        }
        photo(c, images[current.index], hero, x * (1f - enter) + drift + pan * x * .25f,
            y * (1f - enter) + pan * y * .21f, lean + tilt * (1f - enter + .56f * pan), .92f + .08f * enter + .05f * push)
        if (strip) gallery(c, current.index)
        if (brightDetail) {
            val alternate = images.indices.first { it != current.index }
            val tile = RectF(stage.right - 284f, stage.bottom - 151f, stage.right - 15f, stage.bottom - 12f)
            photo(c, images[alternate], tile, -drift * 1.5f, 10f * (1f - enter), -4f, 1f, thumbnail = true)
        }
        c.restore()
    }

    private fun gallery(c: Canvas, current: Int) {
        val others = images.indices.filter { it != current }
        val size = if (square) 115f else 137f
        others.forEachIndexed { index, image ->
            val start = if (square) stage.centerY() - others.size * 70f / 2f + index * 70f else
                stage.centerX() - (others.size * size + (others.size - 1) * 12f) / 2f + index * (size + 12f)
            val tile = if (square) RectF(stage.right - 113f, start, stage.right - 8f, start + 64f) else
                RectF(start, stage.bottom - 73f, start + size, stage.bottom - 7f)
            photo(c, images[image], tile, 0f, 0f, if (index == 0) -3f else 3f, .89f, thumbnail = true)
        }
    }

    private fun offer(c: Canvas, t: Float) {
        round(c, offer, if (square) 21f else 25f, palette.panel)
        price?.let {
            val top = offer.centerY() - (it.height + (priceUnit?.height ?: 0)) / 2f
            AdTextLayout.draw(c, it, left + 21f, top)
            priceUnit?.let { unit -> AdTextLayout.draw(c, unit, left + 22f, top + it.height) }
            fill(0x557c9db8)
            c.drawRect(routeStart - 18f, offer.top + 17f, routeStart - 16f, offer.bottom - 17f, paint)
        }
        val labelSize = if (square) 16f else 19f
        val contentTop = offer.centerY() - (labelSize + 7f + routeType.height) / 2f
        line(c, routeLabel, routeStart, contentTop + labelSize, labelSize, palette.panelInk)
        AdTextLayout.draw(c, routeType, routeStart, contentTop + labelSize + 6f)
        if (video && t in 9.20f..10.05f) {
            val at = offer.left - 134f + (offer.width() + 268f) * smooth((t - 9.20f) / .85f)
            c.save()
            c.clipPath(Path().apply { addRoundRect(offer, 25f, 25f, Path.Direction.CW) })
            fill(Color.WHITE)
            paint.shader = LinearGradient(at - 58f, offer.top, at + 58f, offer.bottom,
                intArrayOf(Color.TRANSPARENT, 0x1dffffff, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawRect(offer, paint)
            paint.shader = null
            c.restore()
        }
    }

    fun draw(c: Canvas, seconds: Float) {
        val t = if (video) seconds else 0f
        if (!video || t < CLOSE_AT + WIPE_SECONDS) {
            backdrop(c, t)
            AdTextLayout.draw(c, brand, left, if (square) 38f else 110f)
            line(c, brandLine, right, if (square) 56f else 130f, if (square) 22f else 24f, palette.ink, Paint.Align.RIGHT)
            AdTextLayout.draw(c, title, left, titleTop)
            photography(c, t)
            offer(c, t)
        }
        if (video && t >= CLOSE_AT) {
            c.save()
            if (t < CLOSE_AT + WIPE_SECONDS) {
                val top = height * (1f - smooth((t - CLOSE_AT) / WIPE_SECONDS))
                val wipe = Path().apply { moveTo(0f, top + 36f); lineTo(720f, top - 36f); lineTo(720f, height); lineTo(0f, height); close() }
                c.clipPath(wipe)
            }
            SokoSignatureMotion.draw(c, t - CLOSE_AT, showLink = showDomain)
            if (ad.youtubeLinkFree) {
                val alpha = (255f * easeOut((t - CLOSE_AT - .52f) / .5f)).toInt()
                line(c, "Search Soko 24", 326f, 813f, 28f, SokoBrandMotion.GREEN, Paint.Align.CENTER, alpha)
            }
            c.restore()
        }
    }
}
