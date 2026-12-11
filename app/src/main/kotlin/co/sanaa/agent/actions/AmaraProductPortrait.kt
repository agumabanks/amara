package co.sanaa.agent.actions

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import co.sanaa.agent.modules.*
import java.util.Locale
import kotlin.math.min
import kotlin.math.pow

/** Current Studio art direction only. Previously bound briefs keep their historical renderer.
 * Product identity, price and response route are readable before the photograph moves.
 * Native feed controls occupy the right rail; the lower canvas is for photography, not buying copy. */
internal class AmaraProductPortrait(private val ad: AmaraAdSpec, sources: List<Bitmap>) {
    private val photos = sources.take(3)
    private val palette = AdTemplatePalette.forTemplate(ad.template)
    private val style = ad.template
    private val offer = style.startsWith("offer-")
    private val service = OfferingEvidence.abstractService(ad)
    private val wordsOnly = service || ad.motion?.direction == "kinetic"
    private val dark = when (ad.studio?.optString("theme")) {
        "light" -> false
        "dark" -> true
        else -> style in setOf("showcase", "offer-spotlight")
    }
    private val paper = if (style == "editorial") Color.rgb(249, 246, 239) else palette.paper
    private val bg = if (dark) palette.ink else paper
    private val fg = if (dark) paper else palette.ink
    private val muted = if (dark) Color.rgb(199, 205, 218) else Color.rgb(80, 84, 94)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val layouts = mutableMapOf<String, StaticLayout>()
    private val left = 44f
    private val right = if(ad.studio?.optString("channel")=="status")676f else 584f
    private val width = right - left
    private val primary = if (SanaaPhotoEvidence.gymViews(ad) && photos.size > 1) 1 else 0
    private val crops = photos.mapIndexed { i, image ->
        when {
            i == 0 && SanaaPhotoEvidence.doctorFront(ad) -> Rect(72, 76, 592, 353)
            i == 1 && SanaaPhotoEvidence.doctorContext(ad) -> Rect(60, 45, 625, 450)
            i == 0 && SanaaPhotoEvidence.gogglesFront(ad) -> Rect(190, 25, 545, 205)
            else -> CataloguePhotoBounds.whatsAppContent(image)
        }.also { require(it.left >= 0 && it.top >= 0 && it.right <= image.width && it.bottom <= image.height) }
    }
    private val video = ad.format == "video"
    private val showPrice = AdStudioPolicy.visible(ad, "showPrice") && ad.price.isNotBlank()
    private fun clean(value: String): String {
        val text = if (AdStudioPolicy.visible(ad, "showPrice")) value else AdStudioPolicy.withoutPrices(value)
        return if (ad.youtubeLinkFree) co.sanaa.agent.core.shorts.YouTubeLinkPolicy.clean(text,
            co.sanaa.agent.core.shorts.YouTubeLinkPolicy.Surface.TITLE) else text
    }
    private val title = clean(ad.catalogueTitle.ifBlank { ad.headline }).replace(Regex("\\s+"), " ").trim()
    private val publicPhone = ad.whatsapp?.takeIf { AdStudioPolicy.visible(ad, "showPhone") }
    private val route = publicPhone?.let(::phone) ?: if (ad.youtubeLinkFree) "Search Soko 24" else "soko24.co"
    private val routeLabel = if (publicPhone != null) "WHATSAPP" else if (ad.youtubeLinkFree) "FIND THE SHOP" else if(service) "ENQUIRE" else "SHOP ONLINE"
    init {
        require(ad.youtubeLinkFree || publicPhone != null || AdStudioPolicy.visible(ad, "showLink")) {
            "Keep a public contact or shopping route in this design"
        }
    }
    private fun phone(value: String): String = if (value.matches(Regex("\\+256[0-9]{9}")))
        "+256 ${value.substring(4, 7)} ${value.substring(7, 10)} ${value.substring(10)}" else value
    private fun fill(color: Int, alpha: Int = 255) {
        p.shader = null; p.style = Paint.Style.FILL; p.color = color; p.alpha = alpha
    }
    private fun line(c: Canvas, y: Float, color: Int = fg) {
        fill(color, 65); c.drawRect(left, y, right, y + 1.5f, p)
    }
    private fun text(c: Canvas, value: String, x: Float, y: Float, w: Float, h: Float,
                     max: Float, min: Float = 22f, color: Int = fg, weight: String = "SemiBold",
                     condensed: Boolean = false, centered: Boolean = false): StaticLayout? {
        if (value.isBlank()) return null
        val key = listOf(value, w, h, max, min, color, weight, condensed, centered).joinToString("|")
        val layout = layouts.getOrPut(key) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; typeface = SanaaFonts.face(weight, condensed)
            }
            fun at(size: Float): StaticLayout {
                paint.textSize = size
                return StaticLayout.Builder.obtain(value, 0, value.length, paint, w.toInt())
                    .setIncludePad(false).setLineSpacing(1f, 1f)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                    .setAlignment(if (centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL).build()
            }
            var size = max; var block = at(size)
            val words = value.split(Regex("\\s+")).filter(String::isNotBlank)
            fun wordsFit() = words.all { paint.measureText(it) <= w + .01f }
            while ((block.height > h || !wordsFit()) && size > min) { size -= 1f; block = at(size) }
            require(block.height <= h && wordsFit()) { "Product portrait copy exceeds its readable area" }
            block
        }
        AdTextLayout.draw(c, layout, x, y)
        return layout
    }
    private fun price(c: Canvas, y: Float, x: Float = left, w: Float = width, size: Float = 62f, color: Int = fg) {
        if (!showPrice) return
        val parts = AdPriceDisplay.parts(ad.price)
        // Qualifiers and units stay attached to the amount, without competing with its scale.
        val prefix = if (parts.qualifier.isBlank()) 0f else 64f
        if (prefix > 0) text(c, parts.qualifier, x, y + 25f, 62f, 35f, 24f, 20f, color, "Regular")
        val amount = text(c, parts.amount, x + prefix, y, w - prefix, 74f, size, 30f, color, "ExtraBold")
        val amountWidth = amount?.let { (0 until it.lineCount).maxOf(it::getLineWidth) } ?: 0f
        if (parts.unit.isNotBlank()) {
            val unitX = x + prefix + amountWidth + 16f
            val remaining = x + w - unitX
            if (remaining >= 90f) text(c, parts.unit, unitX, y + 34f, remaining, 38f, 22f, 18f, color, "Regular")
            else text(c, parts.unit, x, y + 73f, w, 28f, 21f, 18f, color, "Regular")
        }
    }
    private fun response(c: Canvas, y: Float, color: Int = fg) {
        text(c, routeLabel, left, y + 3f, 108f, 22f, 17f, 16f, color, "Regular")
        text(c, route, left + 116f, y - 1f, width - 146f, 54f, 33f, 22f, color, "SemiBold")
    }
    private fun header(c: Canvas, centered: Boolean = false) {
        text(c, ad.brand.uppercase(Locale.ROOT), left, 96f, width, 38f, 25f, 18f, fg, "SemiBold", centered = centered)
    }
    private fun photo(c: Canvas, index: Int, box: RectF, seconds: Float, rotation: Float = 0f, transition: Boolean = true) {
        if (wordsOnly || photos.isEmpty()) return
        val alternate = (primary + 1) % photos.size
        val boundary = when {
            seconds in 2.8f..3.12f -> 2.8f
            seconds in 6f..6.32f -> 6f
            else -> null
        }
        if (video && transition && photos.size > 1 && boundary != null) {
            val blend = ((seconds - boundary) / .32f).coerceIn(0f, 1f)
            val from = if (boundary < 3f) primary else alternate
            c.saveLayerAlpha(null, (255f * (1f - blend)).toInt())
            photo(c, from, box, seconds, rotation, false); c.restore()
            c.saveLayerAlpha(null, (255f * blend).toInt())
            photo(c, index, box, seconds, rotation, false); c.restore()
            return
        }
        val crop = crops[index]
        val scale = min(box.width() / crop.width(), box.height() / crop.height())
        val w = crop.width() * scale; val h = crop.height() * scale
        val dst = RectF(box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2)
        val entry = if (video) 1f - (1f - (seconds / .62f).coerceIn(0f, 1f)).pow(3) else 1f
        c.save()
        c.translate(0f, 9f * (1f - entry))
        c.rotate(rotation - 1.6f * (1f - entry), box.centerX(), box.centerY())
        val zoom = .98f + .02f * entry
        c.scale(zoom, zoom, box.centerX(), box.centerY())
        // The frame hugs the actual photograph. No oversized mat makes the item appear smaller.
        fill(palette.ink, if (dark) 80 else 22)
        c.drawRoundRect(RectF(dst).apply { inset(-7f, -7f); offset(0f, 8f) }, 18f, 18f, p)
        fill(Color.WHITE)
        c.drawRoundRect(RectF(dst).apply { inset(-6f, -6f) }, 17f, 17f, p)
        // Retain every source corner; an unknown item or printed detail can touch an edge.
        c.drawBitmap(photos[index], crop, dst, p)
        c.restore()
    }
    private fun serviceBody(c: Canvas, y: Float, seconds: Float) {
        val entrance=if(video)1f-(1f-(seconds/.62f).coerceIn(0f,1f)).pow(3) else 1f
        val color=if(style=="poster")palette.ink else fg
        c.save();c.clipRect(0f,y,720f,1125f);c.translate(0f,9f*(1f-entrance))
        fill(palette.accent, if (dark) 28 else 65)
        c.drawCircle(right+80f,y+210f,250f,p)
        fill(palette.accent);c.drawRoundRect(left,y+4f,left+7f,y+306f,3f,3f,p)
        val detail = clean(ad.motion?.takeIf { it.detailSource == "description" }?.detail.orEmpty())
            .takeIf { AdStudioPolicy.visible(ad, "showDescription") && it.isNotBlank() && it != title }
        val invitation=if(title.contains("logo",true))"Share your business name\nand preferred style."
            else clean(ad.motion?.question.orEmpty()).ifBlank {"Tell us what you need."}
        text(c,"LET’S TALK",left+30f,y+8f,width-30f,30f,20f,18f,color,"Regular")
        text(c,invitation,left+30f,y+62f,width-30f,300f,64f,28f,color,
            if(style=="editorial")"Regular" else "SemiBold",style in setOf("typography","poster"))
        detail?.let {text(c,it,left+30f,y+378f,width-30f,90f,28f,22f,color,"Regular")}
        c.restore()
    }
    private fun selected(seconds: Float): Int = if (video && photos.size > 1 && seconds >= 2.8f && seconds < 6f)
        (primary + 1) % photos.size else primary

    fun draw(c: Canvas, seconds: Float) {
        require(wordsOnly || photos.isNotEmpty()) { "A product needs an identifying photograph" }
        require(wordsOnly || !CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank { ad.headline }, ad.gallery))
        if (video && ad.motion?.version == AmaraMotionPlan.CONVERSION_VERSION && seconds >= 12f) {
            SokoSignatureMotion.draw(c, seconds - 12f, showLink = !ad.youtubeLinkFree && AdStudioPolicy.visible(ad, "showLink"))
            return
        }
        c.drawColor(bg)
        val index = selected(seconds)
        when (style) {
            "editorial" -> {
                header(c); line(c, 143f)
                text(c, title, left, 170f, width, 173f, 77f, 30f, weight = "Regular")
                price(c, 358f, size = 58f); response(c, 455f)
                if (wordsOnly) serviceBody(c, 542f, seconds) else photo(c, index, RectF(left, 548f, right, 1110f), seconds, -2f)
                line(c, 1140f)
            }
            "showcase", "offer-spotlight" -> {
                p.shader = RadialGradient(420f, 740f, 650f, intArrayOf(palette.tint, bg), null, Shader.TileMode.CLAMP)
                p.alpha = if (dark) 40 else 150; c.drawRect(0f, 0f, 720f, 1280f, p); p.shader = null; p.alpha = 255
                header(c, true)
                text(c, title, left, 158f, width, 176f, 80f, 30f, weight = "ExtraBold", centered = true)
                fill(if (dark) Color.WHITE else palette.ink, if (dark) 20 else 9)
                c.drawRoundRect(left - 8f, 346f, right + 8f, 506f, 28f, 28f, p)
                price(c, 359f); response(c, 456f)
                if (wordsOnly) serviceBody(c, 550f, seconds) else photo(c, index, RectF(left, 548f, right, if(offer)1050f else 1110f), seconds)
                if (offer) offerDetails(c)
            }
            "gallery" -> {
                header(c)
                text(c, title, left, 157f, width, 154f, 69f, 30f, weight = "ExtraBold")
                price(c, 328f, size = 56f); response(c, 424f)
                if (wordsOnly) serviceBody(c, 526f, seconds) else {
                    val multi = photos.size > 1
                    val tall = crops[primary].height() > crops[primary].width() * 1.15f
                    val main = when {
                        !multi -> RectF(left, 510f, right, 1110f)
                        tall -> RectF(left, 510f, right-154f, 1110f)
                        else -> RectF(left, 510f, right, 855f)
                    }
                    photo(c, index, main, seconds)
                    if (multi) {
                        val others = photos.indices.filter { it != index }.take(2)
                        val cell = (width - 18f) / 2f
                        others.forEachIndexed { n, i ->
                            val box = if(tall)RectF(right-127f, 550f+n*270f, right, 790f+n*270f)
                                else RectF(left+n*(cell+18f), 892f, left+n*(cell+18f)+cell, 1100f)
                            photo(c, i, box, seconds, transition = false)
                        }
                        text(c, "${photos.size} CATALOGUE VIEWS", left, 1135f, width, 28f, 19f, 18f, muted, "Regular")
                    }
                }
            }
            "typography" -> {
                fill(palette.accent); c.drawRect(0f, 0f, 15f, 1280f, p)
                header(c)
                text(c, title, left, 157f, width, 180f, 105f, 30f, weight = "ExtraBold", condensed = true)
                line(c, 351f)
                price(c, 371f, size = 58f); response(c, 466f)
                if (wordsOnly) serviceBody(c, 562f, seconds) else photo(c, index, RectF(left, 560f, right, 1110f), seconds)
            }
            "offer-ribbon" -> {
                header(c)
                text(c, title, left, 158f, width, 176f, 82f, 30f, weight = "ExtraBold")
                fill(palette.accent)
                c.drawPath(Path().apply {
                    moveTo(0f,352f);lineTo(660f,352f);lineTo(644f,430f);lineTo(660f,508f);lineTo(0f,508f);close()
                },p)
                price(c,359f,color=palette.ink);response(c,456f,palette.ink)
                if(wordsOnly)serviceBody(c,556f,seconds) else photo(c,index,RectF(left,555f,right,1045f),seconds)
                offerDetails(c)
            }
            else -> { // Poster: oversized type, an ink buying panel and a diagonal colour field.
                fill(palette.accent)
                c.drawPath(Path().apply { moveTo(0f, 645f); lineTo(720f, 498f); lineTo(720f, 1280f); lineTo(0f, 1280f); close() }, p)
                header(c)
                text(c, title, left, 158f, width, 176f, 101f, 30f, weight = "ExtraBold", condensed = true)
                fill(palette.ink); c.drawRoundRect(left - 12f, 352f, right + 12f, 508f, 5f, 5f, p)
                price(c, 359f, color = paper); response(c, 456f, paper)
                if (wordsOnly) serviceBody(c, 556f, seconds) else photo(c, index, RectF(left, 555f, right, 1110f), seconds, 2f)
            }
        }
        val footer = when {
            ad.youtubeLinkFree -> ad.brand
            AdStudioPolicy.visible(ad, "showLink") -> "${ad.brand}  /  soko24.co"
            else -> ad.brand
        }
        text(c, footer, left, 1180f, width, 42f, 23f, 18f,
            if (style == "poster") palette.ink else muted, "Regular")
    }
    private fun offerDetails(c: Canvas) {
        val terms = ad.promotion ?: return
        if (!showPrice) return
        val color = fg
        text(c, "WAS ${AdPromotion.money(terms.originalPrice)}  ·  SAVE ${AdPromotion.money(terms.savings)}",
            left, 1075f, width, 32f, 23f, 18f, color)
        text(c, terms.dates(), left, 1111f, width, 28f, 20f, 18f, color, "Regular")
    }
}
