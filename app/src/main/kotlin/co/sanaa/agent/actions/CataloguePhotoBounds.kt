package co.sanaa.agent.actions
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect

/** Conservative margin bounds. Product pixels and contextual edges are retained. */
internal object CataloguePhotoBounds {
    /** A flat pale margin may be removed; every differing pixel, including white goods and print, stays. */
    fun whatsAppContent(bitmap: Bitmap): Rect {
        val w=bitmap.width;val h=bitmap.height
        if(w.toLong()*h>4_000_000L)return content(bitmap)
        val edge=bitmap.getPixel(0,0)
        val low=minOf(Color.red(edge),Color.green(edge),Color.blue(edge))
        val high=maxOf(Color.red(edge),Color.green(edge),Color.blue(edge))
        if(Color.alpha(edge)!=255 || low !in 232..247 || high-low>8)return content(bitmap)
        val pixels=IntArray(w*h);bitmap.getPixels(pixels,0,w,0,0,w,h)
        fun blank(pixel:Int)=Color.alpha(pixel)<16 || pixel==edge
        if((0 until w).any {!blank(pixels[it]) || !blank(pixels[(h-1)*w+it])} ||
            (0 until h).any {!blank(pixels[it*w]) || !blank(pixels[it*w+w-1])})return content(bitmap)
        var left=w;var top=h;var right=-1;var bottom=-1
        for(y in 0 until h)for(x in 0 until w)if(!blank(pixels[y*w+x])) {
            left=minOf(left,x);right=maxOf(right,x);top=minOf(top,y);bottom=maxOf(bottom,y)
        }
        if(right<left)return Rect(0,0,w,h)
        val padding=maxOf(12,(maxOf(right-left+1,bottom-top+1)*.06f).toInt())
        return Rect((left-padding).coerceAtLeast(0),(top-padding).coerceAtLeast(0),
            (right+padding+1).coerceAtMost(w),(bottom+padding+1).coerceAtMost(h))
    }
    /** Sample the source edge, before trimming, so a studio backdrop can continue into the layout. */
    fun whiteBackdrop(bitmap: Bitmap): Boolean {
        val right = bitmap.width - 1
        val bottom = bitmap.height - 1
        fun white(x: Int, y: Int): Boolean {
            val pixel = bitmap.getPixel(x, y)
            return Color.alpha(pixel) > 248 && minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) >= 248
        }
        return (0..16).all { step ->
            val x = right * step / 16
            val y = bottom * step / 16
            white(x, 0) && white(x, bottom) && white(0, y) && white(right, y)
        }
    }

    /** Match a light studio surface to the image edge without masking any product pixels. */
    fun lightStageColor(bitmap: Bitmap): Int? {
        var red = 0
        var green = 0
        var blue = 0
        var opaqueSamples = 0
        fun sample(x: Int, y: Int): Boolean {
            val pixel = bitmap.getPixel(x, y)
            if (Color.alpha(pixel) < 16) return true
            val r = Color.red(pixel)
            val g = Color.green(pixel)
            val b = Color.blue(pixel)
            val low = minOf(r, g, b)
            if (Color.alpha(pixel) < 249 || low < 240 || maxOf(r, g, b) - low > 8) return false
            red += r
            green += g
            blue += b
            opaqueSamples++
            return true
        }
        val right = bitmap.width - 1
        val bottom = bitmap.height - 1
        for (step in 0..16) {
            val x = right * step / 16
            val y = bottom * step / 16
            if (!sample(x, 0) || !sample(x, bottom) || !sample(0, y) || !sample(right, y)) return null
        }
        return if (opaqueSamples == 0) Color.WHITE
        else Color.rgb(red / opaqueSamples, green / opaqueSamples, blue / opaqueSamples)
    }

    fun content(bitmap:Bitmap):Rect {
        val w=bitmap.width;val h=bitmap.height;val full=Rect(0,0,w,h)
        if(w.toLong()*h>4_000_000L) return full
        val pixels=IntArray(w*h);bitmap.getPixels(pixels,0,w,0,0,w,h)
        fun blank(color:Int)=Color.alpha(color)<16 ||
            (Color.red(color)>=248 && Color.green(color)>=248 && Color.blue(color)>=248)
        if((0 until w).any { !blank(pixels[it]) || !blank(pixels[(h-1)*w+it]) } ||
            (0 until h).any { !blank(pixels[it*w]) || !blank(pixels[it*w+w-1]) }) return full
        var left=w;var top=h;var right=-1;var bottom=-1
        for(y in 0 until h) for(x in 0 until w) if(!blank(pixels[y*w+x])) {
            left=minOf(left,x);right=maxOf(right,x);top=minOf(top,y);bottom=maxOf(bottom,y)
        }
        if(right<left) return full
        val padding=maxOf(12,((maxOf(right-left+1,bottom-top+1))*0.06f).toInt())
        return Rect((left-padding).coerceAtLeast(0),(top-padding).coerceAtLeast(0),
            (right+padding+1).coerceAtMost(w),(bottom+padding+1).coerceAtMost(h))
    }
}
