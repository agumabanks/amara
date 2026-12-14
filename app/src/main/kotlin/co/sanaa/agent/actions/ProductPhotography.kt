package co.sanaa.agent.actions

import android.graphics.*
import kotlin.math.*

/** Per-export preparation. Never recolour a variant or generate an unseen side of an item. */
internal class ProductPhotography private constructor(
    val bitmap: Bitmap,
    val bounds: Rect,
    val isolated: Boolean,
    val colour: Int,
    val signature: IntArray,
    val detailScale: Float,
    val sourceUrl: String,
) {
    companion object {
        private fun channel(pixel: Int, shift: Int) = (pixel ushr shift) and 255
        private fun light(pixel: Int) = (channel(pixel,16)*54 + channel(pixel,8)*183 + channel(pixel,0)*19) shr 8

        fun prepare(photos: List<Bitmap>, gallery: List<String>, service: Boolean): List<ProductPhotography> {
            return select(photos,gallery,service,false)
        }

        /** An authored scene stays intact. Only reviewed paths and validated
         * source transparency can float above the new stage. */
        fun studio(photos: List<Bitmap>, gallery: List<String>, service: Boolean): List<ProductPhotography> {
            return select(photos,gallery,service,true)
        }

        private fun select(photos: List<Bitmap>, gallery: List<String>, service: Boolean,
                           studio: Boolean): List<ProductPhotography> {
            val result=mutableListOf<ProductPhotography>()
            for ((i,original) in (if(studio) photos else photos.take(3)).withIndex()) {
                val major=max(original.width,original.height)
                val minor=min(original.width,original.height)
                if (major<400 || minor<(if(studio) 276 else 220) || major>minor*(if(studio) 3 else 4)) continue
                val source=if (major<=1440) original else Bitmap.createScaledBitmap(original,
                    original.width*1440/major,original.height*1440/major,true)
                val shot=try { process(source,gallery.getOrNull(i).orEmpty(),service,studio) }
                    finally { if(source!==original) source.recycle() } ?: continue
                fun ratio(item:ProductPhotography)=if(studio) item.bitmap.width.toFloat()/item.bitmap.height
                    else item.bounds.width().toFloat()/item.bounds.height()
                val duplicate=result.any { other ->
                    abs(ratio(other)-ratio(shot)) < (if(studio) .045f else .03f) &&
                        other.signature.indices.sumOf { abs(other.signature[it]-shot.signature[it]) } <
                        other.signature.size*(if(studio) 5 else 3)
                }
                if (!duplicate) result.add(shot) else shot.bitmap.recycle()
            }
            require(result.isNotEmpty()) { "Use a clearer, higher-resolution photograph of the full item." }
            return result
        }

        /** Reject a broken cutout instead of trying to repair missing product
         * pixels. Opaque photos never enter this path, even on a white sweep. */
        private fun usableAlpha(pixels:IntArray,w:Int,h:Int):Boolean {
            var opaque=0
            var translucent=0
            var onEdge=0
            var fragments=0
            for (i in pixels.indices) {
                val alpha=pixels[i] ushr 24
                if (alpha<=12) continue
                if (alpha<235) translucent++ else opaque++
                if (i<w || i>=pixels.size-w || i%w==0 || i%w==w-1) onEdge++
                else if (alpha>235 && pixels[i-1] ushr 24<12 && pixels[i+1] ushr 24<12 &&
                    pixels[i-w] ushr 24<12 && pixels[i+w] ushr 24<12) fragments++
            }
            return opaque>pixels.size/10 && translucent<opaque/3 &&
                onEdge<(w+h)/25 && fragments<max(8,opaque/1000)
        }

        private fun process(source: Bitmap, url: String, service: Boolean, studio: Boolean): ProductPhotography? {
            val w = source.width
            val h = source.height
            val pixels = IntArray(w*h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)
            val signature = IntArray(16*16*3) {
                val i = it/3
                val x = (2*(i%16)+1)*w/32
                val y = (2*(i/16)+1)*h/32
                channel(pixels[y*w+x], (it%3)*8)
            }
            val path = if (service) null else ProductSilhouettes.path(url, w, h)
            val transparent=studio && source.hasAlpha() && pixels.count { it ushr 24<12 } > pixels.size/8
            if (transparent && !usableAlpha(pixels,w,h)) return null
            val matte = when {
                path != null || service -> null
                !studio -> studioMatte(pixels,w,h)
                transparent -> {
                    // Native transparency already describes the boundary. Preserve antialiasing.
                    ByteArray(pixels.size) { if (pixels[it] ushr 24 == 0) 1 else 0 }
                }
                else -> null
            }
            val isolated = path != null || matte != null
            val bounds = Rect(0,0,w,h)
            if (path != null) {
                val box = RectF()
                path.computeBounds(box,true)
                box.roundOut(bounds)
            } else if (matte != null) {
                bounds.setEmpty()
                for (i in pixels.indices) if (matte[i].toInt() == 0) bounds.union(i%w, i/w, i%w+1, i/w+1)
            }
            if (studio && !bounds.intersect(0,0,w,h)) return null
            if (bounds.width() < 136 || bounds.height() < 136 ||
                max(bounds.width(),bounds.height()) < 300 ||
                max(bounds.width(),bounds.height()) > min(bounds.width(),bounds.height())*4) return null

            // Meter the subject, not the white paper. Use quantized hue for the stage light.
            var sum = 0L
            var count = 0
            var texture = 0
            val histogram = IntArray(512)
            val hsv = FloatArray(3)
            for (y in bounds.top until bounds.bottom step 4) for (x in bounds.left until bounds.right step 4) {
                val i = y*w+x
                if (matte != null && matte[i].toInt()!=0 || pixels[i] ushr 24 < 128) continue
                val rgb = pixels[i]
                val level = light(rgb)
                sum += level
                count++
                if (x+3<w && abs(light(pixels[i+3])-level)>8 ||
                    studio && y+3<h && abs(light(pixels[i+3*w])-level)>8) texture++
                val r = channel(rgb,16)
                val g = channel(rgb,8)
                val b = channel(rgb,0)
                val bin = (r shr 5)*64+(g shr 5)*8+(b shr 5)
                histogram[bin] += if (maxOf(r,g,b)-minOf(r,g,b)>36) 5 else 1
            }
            if (count<100 || texture<count/(if(studio) 410 else 800)) return null
            val bin = histogram.indices.maxBy { histogram[it] }
            Color.RGBToHSV(bin/64*32+15, bin/8%8*32+15, bin%8*32+15,hsv)
            hsv[1] = min(.7f,hsv[1])
            hsv[2] = .86f
            val base = (135 - sum.toFloat()/count).times(.09f).coerceIn(-4f,8f)
            val strength = if (texture > count/5) .095f else .18f
            val corrected = IntArray(pixels.size)
            // Bounded luminance-only sharpening, gentle colour contrast and directional key.
            for (y in 0 until h) for (x in 0 until w) {
                val i = y*w+x
                val rgb = pixels[i]
                if (matte != null && matte[i].toInt() != 0) continue
                val l = light(rgb)
                val sharp = if (x==0 || y==0 || x==w-1 || y==h-1) 0f else
                    ((l - .25f*(light(pixels[i-1])+light(pixels[i+1])+light(pixels[i-w])+light(pixels[i+w]))) * strength)
                        .coerceIn(-7f,7f)
                val key = if (isolated) 7f*(1f-x.toFloat()/w-y.toFloat()/h) else 0f
                val offset = sharp + (base+key)*min(l,255-l)/128f
                fun adjust(value: Int) = (value+offset+(value-l)*.025f).roundToInt().coerceIn(0,255)
                corrected[i] = Color.argb(rgb ushr 24,adjust(channel(rgb,16)),adjust(channel(rgb,8)),adjust(channel(rgb,0)))
            }
            val sourceWithLight = Bitmap.createBitmap(corrected,w,h,Bitmap.Config.ARGB_8888)
            val image = if (path == null) sourceWithLight else Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            if (path != null) {
                // Sample the catalogue pixels only inside the antialiased path.
                val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    shader = BitmapShader(sourceWithLight,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
                }
                Canvas(image).drawPath(path,brush)
                sourceWithLight.recycle()
            }
            val zoom = if (service && !studio) 1f else if (texture < count/40) 1.24f else
                (max(bounds.width(),bounds.height())/380f).coerceIn(1.32f,2.1f)
            return ProductPhotography(image,bounds,isolated,Color.HSVToColor(hsv),signature,zoom,url)
        }

        /** Only peel edge-connected paper. An ambiguous edge keeps the entire photograph. */
        private fun studioMatte(p: IntArray,w: Int,h: Int): ByteArray? {
            fun paper(i: Int): Boolean {
                val c = p[i]
                return c ushr 24 < 12 || minOf(channel(c,16),channel(c,8),channel(c,0)) >= 247
            }
            if ((0 until w).any { !paper(it) || !paper(p.size-1-it) } ||
                (0 until h).any { !paper(it*w) || !paper(it*w+w-1) }) return null
            val mask = ByteArray(p.size)
            val q = IntArray(p.size)
            var head = 0
            var tail = 0
            fun visit(i: Int) {
                if (mask[i].toInt()==0 && paper(i)) { mask[i]=1; q[tail++]=i }
            }
            visit(0)
            while (head<tail) {
                val i = q[head++]
                if (i%w>0) visit(i-1)
                if (i%w<w-1) visit(i+1)
                if (i>=w) visit(i-w)
                if (i<p.size-w) visit(i+w)
            }
            if (tail < p.size/15 || tail > p.size*.93f) return null
            var edge = 0
            var weak = 0
            for (i in w until p.size-w) if (mask[i].toInt()==0 &&
                (mask[i-1]+mask[i+1]+mask[i-w]+mask[i+w])>0) {
                edge++
                if (light(p[i]) > 235 && minOf(light(p[i-1]),light(p[i+1]),light(p[i-w]),light(p[i+w]))>208) weak++
            }
            return mask.takeIf { edge > 0 && weak < edge*.35f }
        }
    }
}
