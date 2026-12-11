package co.sanaa.agent.actions

import android.graphics.*
import kotlin.math.*

/** Light and glass sit behind the catalogue pixels. Only the frame and photograph share the camera. */
internal class LiquidGlass(private val orbit: Boolean) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val corners = FloatArray(8)
    private val projected = FloatArray(8)
    private val projection = Matrix()
    private val pools = (if (orbit) intArrayOf(0xff3f46fb.toInt(), 0xff00c8da.toInt(), 0xffa052f7.toInt())
        else intArrayOf(0xffff845a.toInt(), 0xff7f71fa.toInt(), 0xffef6fb7.toInt())).map {
        RadialGradient(0f,0f,1f,it,it and 0xffffff,Shader.TileMode.CLAMP)
    }
    private fun tilt(c: Canvas, x: Float, y: Float, pitch: Float, yaw: Float, roll: Float) {
        // A pinhole camera keeps the same projection on hardware and software canvases.
        val ax = pitch * .017453293f
        val ay = yaw * .017453293f
        val az = roll * .017453293f
        for (i in 0..3) {
            val dx = if (i == 0 || i == 3) -360f else 360f
            val dy = if (i < 2) -360f else 360f
            corners[i*2] = x + dx
            corners[i*2+1] = y + dy
            val rx = dx*cos(ay) + dy*sin(ax)*sin(ay)
            val ry = dy*cos(ax)
            val rz = dy*sin(ax)*cos(ay) - dx*sin(ay)
            val scale = 1750f / (1750f - rz)
            projected[i*2] = x + scale * (rx*cos(az) - ry*sin(az))
            projected[i*2+1] = y + scale * (rx*sin(az) + ry*cos(az))
        }
        projection.setPolyToPoly(corners, 0, projected, 0, 4)
        c.concat(projection)
    }

    fun background(c: Canvas, stage: RectF, time: Float) {
        val x = stage.centerX()
        val y = stage.centerY()
        val phase = time * .76f
        pools.forEachIndexed { i, pool ->
            val theta = phase + 2.0944f * i
            c.save()
            c.translate(x + 318f * cos(theta), y + stage.height() * .28f * sin(theta))
            c.rotate(34f * sin(theta))
            c.scale(550f, stage.height() * .78f)
            paint.shader = pool
            paint.alpha = if (orbit) 166 else 208
            c.drawRect(-1f, -1f, 1f, 1f, paint)
            c.restore()
        }
        paint.shader = null
        paint.alpha = 255
        c.save()
        // Project a polished torus in perspective, shading the tube from its surface normals.
        c.translate(x, y)
        c.rotate(if (orbit) -28f + 12f * sin(phase) else 42f + 15f * sin(phase))
        tilt(c, 0f, 0f, if (orbit) 55f + 12f * cos(phase) else 28f, 11f * sin(phase), 0f)
        if (orbit) {
            val r = 448f
            c.rotate(phase * 27f)
            c.drawBitmap(ring, null, RectF(-r,-r,r,r), paint)
        } else {
            // Different depths and opposing drift keep the lenses off the product itself.
            c.restore()
            c.save()
            c.translate(x, y)
            fun lens(cx: Float, cy: Float, size: Float) {
                c.drawBitmap(bubble, null, RectF(cx-size,cy-size,cx+size,cy+size), paint)
            }
            lens(-278f + 36f*sin(phase), -stage.height()*.39f + 39f*cos(phase), 133f)
            lens(286f + 23f*cos(phase), stage.height()*.31f - 42f*sin(phase), 176f)
            lens(238f - 66f*sin(phase), -stage.height()*.42f, 54f)
            lens(-252f, stage.height()*.4f + 22f*sin(phase), 39f)
        }
        c.restore()
    }

    fun project(c: Canvas, box: RectF, t: Float, entering: Float) {
        val theta = t * 1.53f
        tilt(c, box.centerX(), box.centerY(), 5f * cos(theta), (if (orbit) -1 else 1) *
            (10f * sin(theta) + 26f * entering), 0f)
    }

    fun bevel(c: Canvas, box: RectF, radius: Float, time: Float, depth: Float) {
        val outer = RectF(box).apply { inset(-depth, -depth) }
        val curve = radius + depth
        val shift = sin(time * 1.9f) * box.width() * .34f
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = 0x28102050
        c.drawRoundRect(RectF(outer).apply { offset(1f,depth * .56f) },curve,curve,paint)
        paint.color = Color.WHITE
        paint.shader = LinearGradient(outer.left + shift,outer.top,outer.right + shift,outer.bottom,
            intArrayOf(0xeaffffff.toInt(),0x309effff,0xaafff7ff.toInt(),0x2781aaff,0x71ffe4fe,0xf4ffffff.toInt()),
            floatArrayOf(0f,.19f,.32f,.48f,.78f,1f),Shader.TileMode.MIRROR)
        c.drawRoundRect(outer,curve,curve,paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.6f
        paint.shader = LinearGradient(outer.left,outer.top + shift,outer.right,outer.bottom + shift,
            intArrayOf(Color.WHITE,0x52ffffff,Color.WHITE,0x6485ffff,Color.WHITE),null,Shader.TileMode.MIRROR)
        c.drawRoundRect(outer,curve,curve,paint)
        paint.shader = null
        paint.strokeWidth = 2f
        paint.color = 0x68ffffff
        val inner = RectF(outer).apply { inset(5f,5f) }
        c.drawRoundRect(inner,curve-5f,curve-5f,paint)
        paint.style = Paint.Style.FILL
    }

    companion object {
        // One 1.6 MiB texture shared across frames, templates and catalogue previews.
        private val ring by lazy { texture(false) }
        private val bubble by lazy { texture(true) }
        private fun texture(sphere: Boolean): Bitmap {
            val size = 640
            val pixels = IntArray(size * size)
            for (j in 0 until size) for (i in 0 until size) {
                val x = (i + .5f) / (size/2) - 1f
                val y = (j + .5f) / (size/2) - 1f
                val d = sqrt(x*x+y*y)
                val u = if (sphere) d else (d - .84f) / .156f
                if (abs(u) >= 1f) continue
                val z = sqrt(1f - u*u)
                val nx = u*x/d
                val ny = u*y/d
                val light = (-.44f*nx - .76f*ny + .48f*z).coerceIn(0f,1f)
                val spec = light.pow(26f)
                val edge = (1f-z).pow(2f)
                val band = if (sphere) (.5f + .5f*cos(18f*z+5f*x)).pow(9f) * d else (.5f + .5f * cos(16f*u + 3f*x + y)).pow(6f)
                val glow = (spec + edge + .38f*band).coerceIn(0f,1f)
                fun channel(base: Float) = (base + (255f-base)*glow).roundToInt().coerceIn(0,255)
                pixels[j*size+i] = Color.argb((48f + 202f*glow).toInt(),
                    channel(149f + 82f*ny), channel(185f - 54f*nx), channel(255f))
            }
            return Bitmap.createBitmap(pixels,size,size,Bitmap.Config.ARGB_8888)
        }
    }
}
