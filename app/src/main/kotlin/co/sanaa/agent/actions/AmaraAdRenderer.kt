package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import java.io.ByteArrayOutputStream

/** Catalogue imagery, a bold offer and a persistent shop/contact CTA. */
object AmaraAdRenderer {
    const val WIDTH = 1080
    const val HEIGHT = 1920
    fun render(photo: ByteArray, ad: AmaraAdSpec): ByteArray {
        return render(listOf(photo), ad)
    }
    fun render(photos: List<ByteArray>, ad: AmaraAdSpec): ByteArray {
        val full=co.sanaa.agent.modules.ProductAdTemplate.fullGallery(ad)
        require(photos.isNotEmpty() && (full || photos.size<=4))
        require(ad.aspect in setOf("square","portrait")) { "Unsupported creative aspect" }
        val sources=mutableListOf<Bitmap>()
        var output:Bitmap?=null
        try {
            if(full) sources+=StudioGallery.decode(photos)
            else photos.forEach { photo -> sources+=requireNotNull(BitmapFactory.decodeByteArray(photo,0,photo.size)) { "Ad photo cannot be decoded" } }
            val bitmap=Bitmap.createBitmap(WIDTH,if(ad.aspect=="square") WIDTH else HEIGHT,Bitmap.Config.ARGB_8888)
            output=bitmap
            val canvas=Canvas(bitmap)
            canvas.scale(1.5f,1.5f)
            AmaraConversionScene(ad.copy(format="photo"),sources,square=ad.aspect=="square").draw(canvas,0f)
            return ByteArrayOutputStream().use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG,94,stream));stream.toByteArray()
            }
        } finally { sources.forEach(Bitmap::recycle);output?.recycle() }
    }
}
