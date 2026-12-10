package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import kotlin.math.*

/** Stable type and uncropped catalogue photos shared by portrait artwork and video. */
internal class AmaraStaticPortraitScene(private val ad:AmaraAdSpec,private val photos:List<Bitmap>) {
    companion object {
        const val WIDTH=720
        const val HEIGHT=1280
        const val FPS=20
        const val SECONDS=12
        const val CLOSE_AT=10f
        val INK=Color.rgb(12,28,31)
        val GREEN=Color.rgb(130,232,198)
        val PAPER=Color.WHITE
        fun ctaWhatsApp(seconds:Float,hasPhone:Boolean)=hasPhone && (seconds/3f).toInt()%2==0
        fun galleryIndex(seconds:Float,count:Int)=if(count<=1)0 else ((seconds.coerceAtLeast(0f)/(CLOSE_AT/count)).toInt()).coerceAtMost(count-1)
    }
    private val photoBounds=photos.map(CataloguePhotoBounds::content)
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private fun text(c:Canvas,value:String,y:Float,size:Float,color:Int,bold:Boolean=false) {
        p.typeface=Typeface.create("sans-serif",if(bold) Typeface.BOLD else Typeface.NORMAL)
        p.color=color;p.textSize=size
        while(p.measureText(value)>612f && p.textSize>23f) p.textSize-=1f
        require(p.measureText(value)<=612f) { "Ad detail exceeds readable artwork width" }
        c.drawText(value,54f,y,p)
    }
    fun draw(c:Canvas,seconds:Float) {
        require(photos.isNotEmpty())
        val service=ad.offeringType=="SERVICE"
        val closing=seconds>=CLOSE_AT
        val dark=service || closing
        val fg=if(dark) PAPER else INK
        c.drawColor(if(dark) INK else PAPER)
        text(c,ad.brand,126f,28f,fg,true)
        p.color=if(dark) GREEN else INK;p.strokeWidth=1.5f
        c.drawLine(54f,145f,666f,145f,p)
        val title=AdTextLayout.headline(ad.headline,612,if(service) 660 else 280,if(service) 120f else 70f,44f,fg)
        AdTextLayout.draw(c,title,54f,166f)
        val bounds=RectF(54f,maxOf(340f,166f+title.height+30f),666f,874f)
        if(!service) {
            val index=galleryIndex(seconds,photos.size)
            val photo=photos[index];val crop=photoBounds[index]
            val scale=minOf(bounds.width()/crop.width(),bounds.height()/crop.height())
            val w=crop.width()*scale;val h=crop.height()*scale
            val segment=CLOSE_AT/photos.size
            val phase=(seconds-index*segment).coerceAtLeast(0f)
            p.alpha=if(index==0)255 else (255*(phase/.35f).coerceIn(0f,1f)).toInt()
            c.drawBitmap(photo,crop,RectF(bounds.centerX()-w/2,bounds.centerY()-h/2,
                bounds.centerX()+w/2,bounds.centerY()+h/2),p)
            p.alpha=255
        }
        p.color=if(dark) GREEN else INK;p.strokeWidth=1.5f
        c.drawLine(54f,906f,666f,906f,p)
        text(c,ad.price,977f,54f,if(dark) GREEN else INK,true)
        text(c,ad.whatsapp?.let { "WhatsApp  $it" } ?: "View details · Link in caption",1045f,30f,fg)
        text(c,"soko24.co",1108f,24f,if(dark) GREEN else INK)
    }
}
