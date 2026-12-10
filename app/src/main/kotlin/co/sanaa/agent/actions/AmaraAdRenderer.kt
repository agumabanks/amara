package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import java.io.ByteArrayOutputStream

/** Catalogue imagery, a bold offer and a persistent shop/contact CTA. */
object AmaraAdRenderer {
    const val WIDTH = 1080
    const val HEIGHT = 1920
    fun render(photo: ByteArray, ad: AmaraAdSpec): ByteArray {
        val source=requireNotNull(BitmapFactory.decodeByteArray(photo,0,photo.size)) { "Ad photo cannot be decoded" }
        require(ad.aspect in setOf("square","portrait")) { "Unsupported creative aspect" }
        val output=Bitmap.createBitmap(WIDTH,if(ad.aspect=="square") WIDTH else HEIGHT,Bitmap.Config.ARGB_8888)
        try {
            val canvas=Canvas(output)
            canvas.scale(1.5f,1.5f)
            AmaraConversionScene(ad.copy(format="photo"),listOf(source),square=ad.aspect=="square").draw(canvas,0f)
            return ByteArrayOutputStream().use { stream ->
                check(output.compress(Bitmap.CompressFormat.JPEG,94,stream));stream.toByteArray()
            }
        } finally { source.recycle();output.recycle() }
    }
}
