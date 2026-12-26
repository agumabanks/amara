package co.sanaa.agent.core.promote

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.util.Locale

/** Measure the complete commercial copy before drawing any pixels. All values are logical pixels. */
internal class OfferCopyLayout(layout: OfferLayout, recipe: Map<*, *>, ink: Int) {
    data class Block(val text: StaticLayout, val x: Float, val y: Float) {
        val bounds get() = RectF(x, y, x + text.width, y + text.height)
    }

    val brand: Block?
    val logo: RectF?
    val title: Block?
    val price: String = co.sanaa.agent.modules.AdPriceDisplay.format((recipe["price"] as? String).orEmpty().trim())
    val pricePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textSize = 38f
    }
    val priceBox: RectF?
    val details: Block?
    val cta: Block?
    private val alignment = when (recipe["align"]) {
        "center" -> Layout.Alignment.ALIGN_CENTER
        "right" -> Layout.Alignment.ALIGN_OPPOSITE
        else -> Layout.Alignment.ALIGN_NORMAL
    }

    private fun anchor(area: RectF, width: Float) = when (alignment) {
        Layout.Alignment.ALIGN_CENTER -> area.centerX() - width / 2
        Layout.Alignment.ALIGN_OPPOSITE -> area.right - width
        else -> area.left
    }

    private fun fit(value: String, width: Float, height: Float, maximum: Float, minimum: Float,
        lines: Int, ink: Int, bold: Boolean, label: String, optional: Boolean = false): StaticLayout? {
        if (value.isBlank()) return null
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        var size = maximum
        while (size >= minimum) {
            paint.textSize = size
            val text = StaticLayout.Builder.obtain(value, 0, value.length, paint, width.toInt())
                .setAlignment(alignment).setIncludePad(false).setLineSpacing(2f, 1f)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()
            if (text.height <= height && text.lineCount <= lines &&
                (0 until text.lineCount).all { text.getLineWidth(it) <= width + 1 }) return text
            size -= 1f
        }
        if (optional) return null
        throw IllegalArgumentException("Shorten the $label for this design; keep full details in the caption.")
    }

    init {
        fun box(b: OfferBox) = RectF(b.x.toFloat(), b.y.toFloat(), (b.x+b.w).toFloat(), (b.y+b.h).toFloat())
        val body = box(layout.copy)
        val footer = layout.footer?.let(::box) ?: body
        val compact = body.height() < 280
        val gap = if (compact) 10f else 16f
        val brandName = (recipe["brand"] as? String).orEmpty().trim().uppercase(Locale.ROOT)
        val hasLogo = recipe["logo"] is String
        // Integral row widths avoid floating-point drift at the right edge after summing logo and type.
        val logoWidth = if (hasLogo) minOf(112f, body.width() * .32f).toInt().toFloat() else 0f
        val logoGap = if (hasLogo && brandName.isNotBlank()) 12f else 0f
        val brandText = fit(brandName, body.width()-logoWidth-logoGap, 40f, 20f, 16f, 2, ink, false, "brand name")
        val brandWidth = brandText?.let { t -> kotlin.math.ceil((0 until t.lineCount).maxOf(t::getLineWidth).toDouble()).toFloat() } ?: 0f
        val brandHeight = maxOf(if (hasLogo) 32f else 0f, brandText?.height?.toFloat() ?: 0f)
        val brandLeft = anchor(body, logoWidth + logoGap + brandWidth)
        logo = if (hasLogo) RectF(brandLeft, body.top, brandLeft+logoWidth, body.top+32f) else null
        // A tight text width keeps right/centre alignment correct beside a logo.
        brand = brandText?.let {
            val tight = fit(brandName, kotlin.math.ceil(brandWidth.toDouble()).toFloat().coerceAtLeast(1f),
                40f, it.paint.textSize, 16f, 2, ink, false, "brand name")!!
            Block(tight, brandLeft+logoWidth+logoGap, body.top+(brandHeight-tight.height)/2)
        }
        var top = body.top + if (brandHeight > 0) brandHeight+gap else 0f

        val ctaText = fit((recipe["cta"] as? String ?: "Ask for details").trim(), footer.width(),
            minOf(72f, footer.height()), 28f, 22f, 2, ink, true, "call to action")
        cta = ctaText?.let { Block(it, footer.left, footer.bottom-it.height) }
        val bodyBottom = if (layout.footer == null && cta != null) cta.y-gap else body.bottom

        val priceHeight = if (price.isBlank()) 0f else 50f
        while (pricePaint.measureText(price) > body.width()-32f && pricePaint.textSize > 24f) pricePaint.textSize -= 1f
        require(pricePaint.measureText(price) <= body.width()-32f) {
            "Shorten the price label; keep full pricing terms in details."
        }
        val titleHeight = bodyBottom-top-priceHeight-(if (priceHeight > 0) gap else 0f)
        val titleText = fit((recipe["title"] as? String).orEmpty().trim(), body.width(), titleHeight,
            if (body.width() < 400) 52f else if (compact) 58f else 66f, 30f, 3, ink, true, "headline")
        title = titleText?.let { Block(it, body.left, top) }
        if (titleText != null) top += titleText.height+gap
        priceBox = if (priceHeight > 0) {
            val width = pricePaint.measureText(price)+32f
            val left = anchor(body, width)
            RectF(left, top, left+width, top+priceHeight).also { top = it.bottom+gap }
        } else null

        val remainingBody = RectF(body.left, top, body.right, bodyBottom)
        val detailArea = if (layout.footer == null || remainingBody.height() >= 28f) remainingBody
            else RectF(footer.left, footer.top, footer.right, cta?.let { it.y-gap } ?: footer.bottom)
        val description = (recipe["visualDescription"] as? String ?: recipe["description"] as? String).orEmpty().trim()
        val content = PromoteAdPlanner.supportingText(description, recipe["title"] as? String,
            recipe["price"] as? String, recipe["sticker"] as? String)
        details = fit(content, detailArea.width(), detailArea.height(), 26f, 22f, 3, ink, false,
            "details", optional = true)?.let { Block(it, detailArea.left, detailArea.top) }
    }
}
