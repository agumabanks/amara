package co.sanaa.agent.actions

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import co.sanaa.agent.modules.ProductDirection
import kotlin.math.*

/** Reuse the catalogue availability probe. No additional downloads, saved images,
 * business identifiers or network access from the template selector. */
internal object StudioPhotoSignals {
    private const val TTL_NANOS = 10L*60*1_000_000_000
    private data class Sample(val time:Long, val profile:ProductDirection.PhotoProfile)
    private val recent = LinkedHashMap<String,Sample>(32,.75f,true)
    private fun key(url:String) = BoundTikTokMedia.sha256(url.trim().toByteArray())

    /** BitmapFactory leaves EXIF orientation to the caller. Use the same
     * dimensions for the selection probe and the final corrected photograph. */
    fun orientation(encoded:ByteArray):Int = try {
        encoded.inputStream().use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL)
        }
    } catch (_:java.io.IOException) { ExifInterface.ORIENTATION_NORMAL }

    fun upright(bitmap:Bitmap,orientation:Int):Bitmap {
        val matrix=Matrix()
        when(orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f,1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f,-1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f,1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f,1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,matrix,true)
    }

    fun observe(url:String, bitmap:Bitmap, orientation:Int=ExifInterface.ORIENTATION_NORMAL) {
        val w=bitmap.width
        val h=bitmap.height
        if (url.isBlank() || min(w,h)<276 || max(w,h)<400) return
        val scaled=Bitmap.createScaledBitmap(bitmap,32,32,true)
        val pixels=IntArray(32*32)
        try { scaled.getPixels(pixels,0,32,0,0,32,32) }
        finally { if(scaled!==bitmap) scaled.recycle() }
        var light=0
        var n=0
        var edges=0
        val bins=IntArray(512)
        val levels=IntArray(1024)
        for ((i,p) in pixels.withIndex()) {
            if (Color.alpha(p)<150) continue
            val r=Color.red(p)
            val g=Color.green(p)
            val b=Color.blue(p)
            val y=(54*r+183*g+19*b) shr 8
            levels[i]=y
            light+=y
            n++
            if (i%32!=0 && abs(levels[i-1]-y)>22 || i>=32 && abs(levels[i-32]-y)>22) edges++
            bins[(r shr 5)*64+(g shr 5)*8+(b shr 5)]+=if(maxOf(r,g,b)-minOf(r,g,b)>36) 6 else 1
        }
        if (n<64) return
        val bin=bins.indices.maxBy { bins[it] }
        val hsv=FloatArray(3)
        Color.RGBToHSV(bin/64*32+15,bin/8%8*32+15,bin%8*32+15,hsv)
        val sideways=orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270
        val ratio=if(sideways) h.toFloat()/w else w.toFloat()/h
        val profile=ProductDirection.PhotoProfile(ratio, light/n, hsv[0],hsv[1],
            edges.toFloat()/n, min(w,h))
        synchronized(recent) {
            recent[key(url)]=Sample(System.nanoTime(),profile)
            if (recent.size>32) recent.remove(recent.keys.first())
        }
    }

    fun profile(url:String?): ProductDirection.PhotoProfile? {
        if (url.isNullOrBlank()) return null
        return synchronized(recent) {
            recent[key(url)]?.takeIf { System.nanoTime()-it.time in 0..TTL_NANOS }?.profile
        }
    }
}
