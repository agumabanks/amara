package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import java.io.ByteArrayOutputStream

/** The production scene at explicit timestamps; no sharing or publication path. */
object AdStudioPreview {
    fun frames(ad:AmaraAdSpec,photos:List<ByteArray>):List<ByteArray> {
        val bitmaps=photos.take(4).map {requireNotNull(BitmapFactory.decodeByteArray(it,0,it.size))}
        require(bitmaps.isNotEmpty())
        val output=Bitmap.createBitmap(360,if(ad.aspect=="square")360 else 640,Bitmap.Config.ARGB_8888)
        try {
            val times=if(ad.format=="video")listOf(0f,4f,10f) else listOf(0f)
            val scene=AmaraConversionScene(ad,bitmaps,square=ad.aspect=="square")
            return times.map {seconds ->
                val canvas=Canvas(output);canvas.scale(.5f,.5f);scene.draw(canvas,seconds)
                ByteArrayOutputStream().use {stream ->check(output.compress(Bitmap.CompressFormat.JPEG,88,stream));stream.toByteArray()}
            }
        } finally {output.recycle();bitmaps.forEach(Bitmap::recycle)}
    }
    fun samplePhoto():ByteArray {
        val image=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888)
        try {
            val c=Canvas(image);c.drawColor(Color.rgb(227,239,232));val p=Paint(Paint.ANTI_ALIAS_FLAG)
            p.color=Color.rgb(27,76,65);c.drawRoundRect(150f,150f,490f,490f,32f,32f,p)
            p.color=Color.WHITE;p.textSize=34f;p.textAlign=Paint.Align.CENTER;c.drawText("SAMPLE",320f,325f,p)
            return ByteArrayOutputStream().use {s ->check(image.compress(Bitmap.CompressFormat.JPEG,90,s));s.toByteArray()}
        } finally {image.recycle()}
    }
}
