package co.sanaa.agent.actions

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

/** Shared fitted, fully wrapped headline. Never crops model words or shrinks below readable type. */
internal object AdTextLayout {
    fun headline(value: String, width: Int, maxHeight: Int, maximum: Float, minimum: Float, color: Int, alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, bold: Boolean = true): StaticLayout {
        val clean = value.replace(Regex("\\s+"), " ").trim()
        require(clean.isNotBlank()) { "Ad headline is missing" }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        fun layout(size: Float): StaticLayout {
            paint.textSize = size
            return StaticLayout.Builder.obtain(clean, 0, clean.length, paint, width)
                .setAlignment(alignment).setIncludePad(false).setLineSpacing(4f, 1.04f)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()
        }
        // Fit the longest word before wrapping so narrow product columns do not
        // leave a single letter on its own line. Very long codes still wrap at minimum.
        paint.textSize = maximum
        val longest = clean.split(' ').maxOf { paint.measureText(it) }
        var size = if (longest > width) (maximum * width / longest).coerceAtLeast(minimum) else maximum
        var result = layout(size)
        while (result.height > maxHeight && size > minimum) { size -= 1f; result = layout(size) }
        require(result.height <= maxHeight) { "Headline exceeds the readable artwork area" }
        return result
    }
    fun draw(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save(); canvas.translate(x, y); layout.draw(canvas); canvas.restore()
    }
}
