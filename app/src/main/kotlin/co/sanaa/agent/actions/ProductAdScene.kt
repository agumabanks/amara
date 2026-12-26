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
        private val shotTimes = floatArrayOf(0f, 2.52f, 5.5f, 7.85f, 9.35f, CLOSE_AT)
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
    private val glass = when (template) {
        ProductAdTemplate.PRISM, ProductAdTemplate.ORBIT -> LiquidGlass(template == ProductAdTemplate.ORBIT)
        else -> null
    }
    private var frameTime = 0f
    private val palette = when (template) {
        ProductAdTemplate.PURE, ProductAdTemplate.HALO, ProductAdTemplate.DIAGONAL, ProductAdTemplate.DEPTH, ProductAdTemplate.KINETIC -> error("Use the current product campaign renderer")
        ProductAdTemplate.PRISM -> Palette(0xfffff1e7.toInt(), 0xffaaaafa.toInt(), 0xff201735.toInt(), 0xff23183e.toInt(), Color.WHITE, 0xff5d3f89.toInt())
        ProductAdTemplate.ORBIT -> Palette(0xff081531.toInt(), 0xff121449.toInt(), 0xfff5fbff.toInt(), 0xff091b42.toInt(), Color.WHITE, 0xffa4fbff.toInt())
        ProductAdTemplate.BRIGHT -> Palette(0xfff9fcff.toInt(), 0xffc7e4ff.toInt(), 0xff102756.toInt(), 0xff112c58.toInt(), Color.WHITE, 0xff1a59ea.toInt())
        ProductAdTemplate.FROSTED -> Palette(0xffffefed.toInt(), 0xffc0b5ed.toInt(), 0xff301d46.toInt(), 0xfffff2f7.toInt(), 0xff311644.toInt(), 0xff824c9b.toInt())
        ProductAdTemplate.SPORT -> Palette(0xff14251e.toInt(), 0xff21382b.toInt(), 0xffefffdd.toInt(), 0xff1a3027.toInt(), 0xffefffdd.toInt(), 0xffdcfd44.toInt())
        ProductAdTemplate.MIDNIGHT -> Palette(0xff0e172c.toInt(), 0xff152e62.toInt(), 0xfff4f8ff.toInt(), 0xff13264a.toInt(), 0xfff4f8ff.toInt(), 0xffb6d2fb.toInt())
    }.let { colors ->
        when (ad.studio?.optString("theme")) {
            "dark" -> if (template in setOf(ProductAdTemplate.BRIGHT, ProductAdTemplate.FROSTED, ProductAdTemplate.PRISM))
                colors.copy(start = colors.ink, end = colors.accent, ink = Color.WHITE, panel = colors.ink, panelInk = Color.WHITE) else colors
            "light" -> if (template in setOf(ProductAdTemplate.SPORT, ProductAdTemplate.MIDNIGHT, ProductAdTemplate.ORBIT))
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
    private val service = ad.offeringType == "SERVICE"
    private val action = if (service) "Enquire on" else "Order on"
    private val routeLabel = if (route == ad.whatsapp) "$action WhatsApp" else if (ad.youtubeLinkFree) "Find this shop" else "Shop details"
    private val orderTitle = if (video && route == ad.whatsapp && route.isNotBlank())
        layout("$action\nWhatsApp", width - 94f, 94f, 180f, palette.ink, heavy) else null
    private val glassSquare = square && glass != null
    // Tall products can use the full height beside the title. Wide ones span both columns.
    private val sideTitle = glassSquare && images.firstOrNull()?.bounds?.let {
        it.width() < it.height() * 1.12f
    } == true
    private val barTop = if (template == ProductAdTemplate.SPORT) {
        if (square) 202f else 357f
    } else if (square) 600f else 983f
    private val barHeight = if (square) 86f else 111f
    private val titleTop = if (square) 75f else 156f
    private val titleText = if (template == ProductAdTemplate.SPORT) ad.headline.uppercase(java.util.Locale.ROOT) else ad.headline
    private val title = CommercialTitle.fit(titleText,if(sideTitle) 222 else width.toInt(),
        if(sideTitle) 436 else if(template==ProductAdTemplate.SPORT) (barTop-titleTop-14f).toInt() else if(square) 142 else 204,
        if(glassSquare) 68f else if(square) 78f else 105f,if(square) 19f else 23f,palette.ink)
    private val hasPrice = ad.price.isNotBlank() && AdStudioPolicy.visible(ad, "showPrice")
    private val offer = RectF(left, barTop, right, barTop + barHeight)
    private val photoTop = if (sideTitle) 80f else maxOf(titleTop + title.height + if (square) 19f else 32f,
        if (template == ProductAdTemplate.SPORT) offer.bottom + 27f else if (square) 198f else 339f)
    private val photoBottom = if (template == ProductAdTemplate.SPORT) {
        if (square) 654f else 1090f
    } else offer.top - if (square) 17f else 24f
    private val stage = RectF(left, photoTop, right, photoBottom)
    private val strip = template == ProductAdTemplate.FROSTED && images.size > 1
    // Decide per angle using the content bounds after removing verified empty margins.
    // Avoid squeezing a landscape photo into the thumbnail rail or a portrait matte.
    private val wideStage = RectF(28f, stage.top + 26f, 685f, stage.bottom - 26f)
    private fun useWideStage(card: Card) = !square && !service &&
        card.bounds.width() >= card.bounds.height() * 1.15f
    // Keep a full product view on the cover and after each detail shot.
    private val hero = RectF(stage).apply {
        if (square && strip) right -= 151f
        if (!square && strip) right -= 94f
        when {
            sideTitle -> set(281f, 99f, 684f, 560f)
            glassSquare -> set(38f, titleTop + title.height + 23f, 682f, 563f)
            glass != null -> inset(29f, 35f)
            else -> inset(9f, 15f)
        }
    }
    private val headingRule = if (square) 65f else 143f
    private val light = android.graphics.RadialGradient(0f, 0f, 420f,
        when (template) {
            ProductAdTemplate.MIDNIGHT -> 0x984278ed.toInt()
            ProductAdTemplate.FROSTED -> 0xaaff96cb.toInt()
            else -> 0x48ffffff
        }, Color.TRANSPARENT, Shader.TileMode.CLAMP)
    private val brand = layout(ad.brand, width - 162f, if (square) 23f else 24f, 30f, palette.ink, medium)
    private val priceUnitMatch = Regex("(?i)\\s+(?:per\\s+|/\\s+)(.+)$").find(ad.price)
    private val priceWidth = width * .54f - 46f
    private val priceInk = if (template == ProductAdTemplate.SPORT) palette.accent else palette.panelInk
    private val priceUnit = if (hasPrice) priceUnitMatch?.groupValues?.get(1)?.let {
        layout("per $it", priceWidth, if (square) 17f else 21f, 22f, priceInk, medium)
    } else null
    private val price = if (hasPrice) {
        val amount = priceUnitMatch?.let { ad.price.substring(0, it.range.first) } ?: ad.price
        layout(amount, priceWidth, if (square) 54f else 62f,
            barHeight - 16f - (priceUnit?.height ?: 0), priceInk, heavy)
    } else null
    private val routeStart = if (hasPrice) left + width * .54f + 19f else left + 22f
    private val routeType = layout(route, right - routeStart - 18f, if (square) 31f else 34f, 35f, palette.panelInk, heavy)
    private val textAlternative = layout(ad.motion?.takeIf {
        it.detailSource == "description" && AdStudioPolicy.visible(ad, "showDescription")
    }?.detail?.takeIf { it.isNotBlank() } ?: if (route == ad.whatsapp) routeLabel else route,
        hero.width() - 64f, if (square) 43f else 59f, hero.height() * .63f, palette.panelInk, heavy)

    private fun layout(text: String, width: Float, maxSize: Float, height: Float, color: Int, face: Typeface): StaticLayout {
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.color = color
            typeface = face
            if (face == heavy) letterSpacing = -.032f
        }
        var size = maxSize
        while (true) {
            textPaint.textSize = size
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, width.toInt().coerceAtLeast(1))
                .setIncludePad(false).setLineSpacing(0f, .92f).setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).build()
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
        val drift = if (video) sin(t * .78f) else 0f
        when (template) {
            ProductAdTemplate.PURE, ProductAdTemplate.HALO, ProductAdTemplate.DIAGONAL, ProductAdTemplate.DEPTH, ProductAdTemplate.KINETIC -> error("No historical artwork")
            ProductAdTemplate.PRISM, ProductAdTemplate.ORBIT -> {
                glass?.background(c, stage, t)
                fill(Color.WHITE)
                paint.shader = LinearGradient(0f, titleTop, 0f, stage.top + 42f,
                    palette.start, palette.start and 0xffffff, Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, 720f, stage.top + 42f, paint)
                if (sideTitle) {
                    paint.shader = LinearGradient(0f,0f,310f,0f,
                        intArrayOf(palette.start, palette.start, palette.start and 0xffffff),
                        floatArrayOf(0f,.45f,1f), Shader.TileMode.CLAMP)
                    c.drawRect(0f, 0f, 310f, height, paint)
                }
                fill(palette.start)
            }
            ProductAdTemplate.BRIGHT, ProductAdTemplate.SPORT -> {
                val sport = template == ProductAdTemplate.SPORT
                val edge = stage.centerY() - stage.height() * .23f + drift * 18f
                fill(palette.accent)
                c.drawPath(Path().apply {
                    moveTo(0f, edge + 68f)
                    lineTo(720f, edge - 85f)
                    lineTo(720f, height)
                    lineTo(0f, height)
                    close()
                }, paint)
                if (sport) {
                    lanes(c, t)
                } else {
                    fill(0x35ffffff)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2f
                    val radius = if (square) 213f else 294f
                    repeat(3) { i ->
                        c.drawCircle(stage.centerX(), stage.centerY(), radius + i * 18f + drift * 9f, paint)
                    }
                }
            }
            ProductAdTemplate.FROSTED, ProductAdTemplate.MIDNIGHT -> {
                c.save()
                c.translate(stage.centerX() + 120f * drift, stage.centerY())
                paint.shader = light
                c.drawRect(-510f, -440f, 510f, 440f, paint)
                c.restore()
                if (template == ProductAdTemplate.FROSTED) {
                    val glass = RectF(stage).apply { inset(-12f, -7f) }
                    round(c, glass, 46f, 0x44ffffff)
                    fill(0x99ffffff.toInt())
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2f
                    c.drawRoundRect(glass, 46f, 46f, paint)
                }
            }
        }
        fill(palette.ink)
        paint.alpha = 72
        c.drawRect(left, headingRule, right, headingRule + 1.5f, paint)
    }

    private fun lanes(c: Canvas, t: Float) {
        val speed = if (video) t * 1.45f else 0f
        for (i in 0..4) {
            val y = stage.bottom - 86f + i * 35f
            fill(0x57142a21)
            paint.strokeWidth = 2f
            c.drawLine(0f, y + 80f, 720f, y - 80f, paint)
            val x = ((speed + i * .38f) % 1f) * 980f - 180f
            fill(0xff183929.toInt())
            paint.strokeWidth = 6f
            c.drawLine(x, y + 80f - x / 4.5f, x + 116f, y + 80f - (x + 116f) / 4.5f, paint)
        }
    }

    // The mask follows only the verified goggles photograph in its original pixel space.
    private val gogglesOutline = Path().apply {
        moveTo(197f, 128f)
        quadTo(197f, 109f, 213f, 107f)
        lineTo(225f, 96f)
        cubicTo(245f, 42f, 310f, 38f, 369f, 42f)
        cubicTo(455f, 38f, 493f, 62f, 504f, 99f)
        lineTo(518f, 112f)
        quadTo(540f, 111f, 534f, 142f)
        quadTo(531f, 155f, 510f, 151f)
        lineTo(491f, 165f)
        quadTo(477f, 200f, 419f, 195f)
        quadTo(385f, 194f, 370f, 139f)
        quadTo(351f, 195f, 310f, 195f)
        quadTo(255f, 197f, 243f, 155f)
        lineTo(221f, 145f)
        quadTo(194f, 151f, 197f, 128f)
        close()
    }

    private fun isGogglesFront(image: Card, index: Int) =
        template == ProductAdTemplate.SPORT && image.bounds == Rect(190, 25, 545, 205) &&
            image.bitmap.width == 720 && image.bitmap.height == 480 &&
            ad.gallery.getOrNull(index)?.let(ProductPhotoCrops::hash) == co.sanaa.agent.modules.SanaaPhotoEvidence.GOGGLES_FRONT

    private fun goggles(c: Canvas, photo: Card, angle: Float, zoom: Float, offset: Float = 0f) {
        val scale = min(hero.width() / 360f, hero.height() / 205f) * zoom
        val cx = hero.centerX() + offset
        val cy = hero.centerY()
        c.save()
        c.translate(cx, cy)
        c.rotate(angle)
        c.scale(scale, scale)
        c.translate(-366f, -120f)
        fill(0x36122518)
        c.translate(0f, 9f)
        c.drawPath(gogglesOutline, paint)
        c.translate(0f, -9f)
        c.clipPath(gogglesOutline)
        fill(Color.WHITE)
        c.drawBitmap(photo.bitmap, null, RectF(0f, 0f, 720f, 480f), paint)
        c.restore()
    }

    private fun photo(c: Canvas, image: Card, area: RectF, x: Float, y: Float, angle: Float, scale: Float, thumbnail: Boolean = false) {
        val radius = if (thumbnail || useWideStage(image)) 15f else 30f
        val usable = area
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
        glass?.bevel(c, rim, radius + rimWidth, frameTime, if (glassSquare || useWideStage(image)) 10f else 17f)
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

    private fun frame(c: Canvas, index: Int, t: Float, entering: Float) {
        val image = images[index]
        val wave = if (video) sin(t * 1.9f) else 0f
        if (useWideStage(image) && !isGogglesFront(image, index)) {
            // Reserve enough room for both side edges, even at peak movement.
            val pressure = smooth((image.bounds.width().toFloat() / image.bounds.height() - 1.15f) / .55f)
            val lean = (1f - pressure) * 1.5f
            val scale = 1f - .024f * (1f - kotlin.math.cos(t * 2f)) - .07f * entering
            photo(c, image, wideStage, 0f, wave * 5f, wave * .6f + lean * entering, scale)
            return
        }
        val angle = when (template) {
            ProductAdTemplate.PURE, ProductAdTemplate.HALO, ProductAdTemplate.DIAGONAL, ProductAdTemplate.DEPTH, ProductAdTemplate.KINETIC -> error("No historical artwork")
            ProductAdTemplate.PRISM -> -3.2f + wave * 2f
            ProductAdTemplate.ORBIT -> 3f - wave * 2.5f
            ProductAdTemplate.SPORT -> -7f + wave * 2f
            ProductAdTemplate.MIDNIGHT -> -3.5f + wave * 2.4f
            ProductAdTemplate.FROSTED -> wave * 1.4f
            ProductAdTemplate.BRIGHT -> -2f + wave * 1.2f
        }
        val zoom = if (service) .93f + .03f * wave - .06f * entering else 1f + .025f * wave + .24f * entering
        val slide = when (template) {
            ProductAdTemplate.SPORT -> -154f
            ProductAdTemplate.MIDNIGHT -> 70f
            else -> 0f
        } * entering
        c.save()
        if (!glassSquare) glass?.project(c, hero, t, if (service) 0f else entering)
        if (glassSquare) {
            photo(c, image, hero, 0f, 0f, if (sideTitle) angle * .52f else angle * .32f, 1f)
        } else if (isGogglesFront(image, index)) {
            c.save()
            c.translate(slide, -slide * .22f)
            goggles(c, image, angle - 15f * entering, zoom * 1.07f)
            c.restore()
        } else {
            if (service) {
                photo(c, image, hero, 0f, 7f * entering, wave * 1.2f, zoom)
            } else {
                photo(c, image, hero, slide, entering * 50f, angle + 9f * entering, zoom)
            }
        }
        c.restore()
        if (strip) {
            val others = images.indices.filter { it != index }
            val size = if (square) 132f else 100f
            val top = stage.centerY() - (others.size * (size + 15f) - 15f) / 2f
            others.forEachIndexed { order, other ->
                val y = top + order * (size + 15f)
                val tile = RectF(stage.right - size, y, stage.right, y + size)
                photo(c, images[other], tile, 0f, 0f, if (order == 0) 4f else -4f, .94f, thumbnail = true)
            }
        }

    }

    // A close-up is transient. Pan within the source bounds and return to the whole item.
    private fun detail(c: Canvas, image: Card, progress: Float, reverse: Boolean) {
        val bounds = image.bounds
        val window = RectF(0f, stage.top + 10f, 720f, stage.bottom - 10f)
        val travel = .32f * easeOut(progress * 3f) + .68f * smooth(progress)
        val pan = if (reverse) 1f - travel else travel
        // Service covers may contain logos or type. Keep every edge in view.
        if (service) {
            photo(c, image, hero, 0f, 0f, 0f, .84f + .15f * smooth(pan))
            return
        }
        if (isGogglesFront(image, 0)) {
            // Track opposite lenses on the two cuts, keeping the lime stage visible.
            val offset = if (reverse) -190f + 158f * travel else 204f - 236f * travel
            goggles(c, image, if (reverse) 6f else -9f, 1.86f + .31f * pan, offset)
            return
        }
        val scale = maxOf(window.width() / bounds.width(), window.height() / bounds.height()) *
            (1.02f + .19f * smooth(progress))
        // Avoid extreme enlargement and rapid travel on narrow or panoramic source photos.
        val fit = min(window.width() / bounds.width(), window.height() / bounds.height())
        if (scale > fit * 3f) {
            photo(c, image, hero, 0f, 0f, 0f, 1f + .32f * smooth(pan))
            return
        }
        val w = bounds.width() * scale
        val h = bounds.height() * scale
        val x = window.left - (w - window.width()) * (.18f + .64f * smooth(pan))
        val y = window.top - (h - window.height()) * (.24f + .52f * smooth(pan))
        c.save()
        c.clipRect(window)
        fill(Color.WHITE)
        c.drawBitmap(image.bitmap, bounds, RectF(x, y, x + w, y + h), paint)
        c.restore()
    }

    private fun reveal(c: Canvas, progress: Float) {
        val amount = smooth(progress)
        when (template) {
            ProductAdTemplate.PURE, ProductAdTemplate.HALO, ProductAdTemplate.DIAGONAL, ProductAdTemplate.DEPTH, ProductAdTemplate.KINETIC -> error("No historical artwork")
            ProductAdTemplate.PRISM -> c.clipPath(Path().apply {
                val radius = 130f * (1f - amount)
                addRoundRect(RectF(-radius, stage.top, (720f + radius) * amount, stage.bottom),radius,radius,Path.Direction.CW)
            })
            ProductAdTemplate.ORBIT -> c.clipPath(Path().apply {
                addCircle(644f - amount * 304f, stage.centerY(), amount * 570f, Path.Direction.CW)
            })
            ProductAdTemplate.BRIGHT -> c.clipRect(0f, stage.bottom - stage.height() * amount, 720f, stage.bottom)
            ProductAdTemplate.FROSTED -> c.clipPath(Path().apply {
                addCircle(stage.centerX(), stage.centerY(), amount * 560f, Path.Direction.CW)
            })
            ProductAdTemplate.SPORT -> c.clipPath(Path().apply {
                val edge = 950f * amount - 220f
                moveTo(0f, stage.top)
                lineTo(edge + 220f, stage.top)
                lineTo(edge, stage.bottom)
                lineTo(0f, stage.bottom)
                close()
            })
            ProductAdTemplate.MIDNIGHT -> c.clipPath(Path().apply {
                // Three shutters open from the centre on successive beats.
                repeat(3) { row ->
                    val y = stage.top + stage.height() * row / 3f
                    val half = 360f * smooth(progress * 1.4f - row * .2f)
                    addRect(360f - half, y, 360f + half, y + stage.height() / 3f + 1f, Path.Direction.CW)
                }
            })
        }
    }

    private fun photography(c: Canvas, t: Float) {
        if (images.isEmpty()) {
            // A service brief must stay readable across both halves of a diagonal background.
            val card = RectF(hero).apply { inset(0f, (height() - textAlternative.height - 70f) / 2f) }
            c.save()
            if (video) c.translate(0f, 9f * sin(t * 1.8f))
            round(c, card, 34f, palette.panel)
            AdTextLayout.draw(c, textAlternative, card.left + 32f, card.centerY() - textAlternative.height / 2f)
            c.restore()
            return
        }
        val shot = shotTimes.indexOfLast { it <= t }.coerceIn(0, shotTimes.lastIndex - 1)
        c.save()
        if (video) c.clipRect(0f, stage.top, 720f, stage.bottom)
        val start = shotTimes[shot]
        val elapsed = t - start
        val transition = if (video) (elapsed / .48f).coerceIn(0f, 1f) else 1f
        fun drawShot(number: Int) {
            val index = when (number) {
                4 -> 0
                3 -> if (images.size == 2) 1 else -1
                2 -> if (images.size == 1) 0 else 2
                else -> number
            }
            val duration = shotTimes[number + 1] - shotTimes[number]
            val local = (t - shotTimes[number]).coerceIn(0f, duration)
            if (index !in images.indices) {
                detail(c, images.first(), local / duration, number == 3)
            } else {
                // Keep a composed cover, punch in, then settle without hiding the item.
                val enter = when {
                    !video -> 0f
                    number == 0 -> smooth(local / .18f) * (1f - easeOut((local - .18f) / .64f))
                    else -> 1f - easeOut(local / .82f)
                }
                frame(c, index, t, enter)
            }
        }
        if (shot > 0 && transition < 1f) {
            drawShot(shot - 1)
            c.save()
            reveal(c, transition)
            backdrop(c, t)
            drawShot(shot)
            c.restore()
        } else drawShot(shot)
        c.restore()
    }

    private fun headline(c: Canvas, t: Float) {
        if (sideTitle) {
            AdTextLayout.draw(c, title, 28f, hero.centerY() - title.height / 2f)
            return
        }
        val order = orderTitle
        val switch = if (order != null) smooth((t - 9.6f) / .46f) else 0f
        c.save()
        c.clipRect(left - 8f, titleTop - 5f, right + 8f, titleTop + 212f)
        if (switch < 1f) {
            val pulse = if (video) sin(3.141593f * (t / .6f).coerceIn(0f, 1f)) else 0f
            c.save()
            c.translate(0f, -220f * switch)
            c.scale(1f - .055f * pulse, 1f - .055f * pulse, left, titleTop)
            AdTextLayout.draw(c, title, left, titleTop)
            c.restore()
        }
        if (order != null && switch > 0f) {
            c.translate(0f, 220f * (1f - switch))
            AdTextLayout.draw(c, order, left, titleTop)
            val x = right - 46f
            val y = titleTop + 88f
            val bounce = sin((t - 10f) * 7f)
            c.scale(1f + .06f * bounce, 1f + .06f * bounce, x, y)
            fill(0xff47ef94.toInt())
            c.drawCircle(x, y, 44f, paint)
            fill(0xff0a3526.toInt())
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 6f
            c.drawPath(Path().apply {
                moveTo(x - 15f, y + 15f)
                lineTo(x + 15f, y - 15f)
                lineTo(x - 11f, y - 15f)
                moveTo(x + 15f, y - 15f)
                lineTo(x + 15f, y + 11f)
            }, paint)
        }
        c.restore()
    }

    private fun offer(c: Canvas, t: Float) {
        glass?.bevel(c, offer, if (square) 21f else 25f, t, 9f)
        round(c, offer, if (square) 21f else 25f, palette.panel)
        price?.let {
            val top = offer.centerY() - (it.height + (priceUnit?.height ?: 0)) / 2f
            AdTextLayout.draw(c, it, left + 21f, top)
            priceUnit?.let { unit -> AdTextLayout.draw(c, unit, left + 22f, top + it.height) }
            fill(0x557c9db8)
            c.drawRect(routeStart - 18f, offer.top + 17f, routeStart - 16f, offer.bottom - 17f, paint)
        }
        val labelSize = if (glassSquare) 21f else if (square) 16f else 19f
        val contentTop = offer.centerY() - (labelSize + 7f + routeType.height) / 2f
        line(c, if (orderTitle != null && t >= 10f) "WhatsApp number" else routeLabel, routeStart, contentTop + labelSize, labelSize, palette.panelInk)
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
        frameTime = t
        if (!video || t < CLOSE_AT + WIPE_SECONDS) {
            backdrop(c, t)
            AdTextLayout.draw(c, brand, left, if (square) 38f else 110f)
            line(c, brandLine, right, if (square) 56f else 130f, if (square) 22f else 24f, palette.ink, Paint.Align.RIGHT)
            headline(c, t)
            photography(c, t)
            offer(c, t)
        }
        if (video && t >= CLOSE_AT) {
            c.save()
            if (t < CLOSE_AT + WIPE_SECONDS) {
                val top = (height + 72f) * (1f - smooth((t - CLOSE_AT) / WIPE_SECONDS)) - 36f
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
