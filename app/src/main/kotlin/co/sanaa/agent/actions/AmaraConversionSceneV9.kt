package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.CatalogueVisualReview
import kotlin.math.min
import kotlin.math.sin

/** A complete offer on every frame. Catalogue service covers are labelled, never client proof. */
internal class AmaraConversionSceneV9(
    private val ad: AmaraAdSpec, private val photos: List<Bitmap>, private val square: Boolean = false,
) {
    private val ink = Color.rgb(12, 28, 31)
    private val green = Color.rgb(130, 232, 198)
    private val paper = Color.rgb(247, 249, 246)
    private val dark = ad.template == "poster"
    private val foreground = if(dark) paper else ink
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val left = 46f
    // Portrait right edge avoids the native feed action rail.
    private val right = if (square) 674f else 604f
    private val width = (right-left).toInt()
    private val title = AdTextLayout.headline(ad.headline, width, if(square) 150 else 200,
        if(square) 58f else 70f, 32f, foreground)
    private val detail = ad.motion?.takeIf { !square && it.detailSource=="description" }?.detail?.let {
        AdTextLayout.headline(it,width,58,23f,19f,foreground)
    }
    private val shop = AdTextLayout.headline(ad.brand, width-32, if(square) 54 else 62, 24f, 18f, ink)
    private val crops = photos.map(CataloguePhotoBounds::content)
    private val imageAllowed = !CatalogueVisualReview.conflict(ad.headline, ad.gallery) && ad.motion?.direction != "kinetic"
    private fun line(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        p.color=color; p.alpha=255; p.style=Paint.Style.FILL; p.shader=null
        p.typeface=Typeface.create("sans-serif",if(bold) Typeface.BOLD else Typeface.NORMAL)
        p.textSize=size
        while(p.measureText(value)>width-32 && p.textSize>19f) p.textSize-=1f
        require(p.measureText(value)<=width-32) { "Offer detail exceeds readable area" }
        c.drawText(value,x,y,p)
    }
    fun draw(c: Canvas, seconds: Float) {
        require(photos.isNotEmpty())
        c.drawColor(if(dark) ink else paper)
        val top=if(square) 30f else 130f
        line(c,if(ad.offeringType=="SERVICE") "SERVICES · SOKO24" else "SHOP · SOKO24",left,top+20,22f,foreground,true)
        p.color=green;c.drawRoundRect(RectF(left,top+34,right,top+40),3f,3f,p)
        AdTextLayout.draw(c,title,left,top+56)
        val imageTop=top+56+title.height+18
        val imageBottom=if(square) 488f else if(detail!=null) 720f else 766f
        val box=RectF(left,imageTop,right,imageBottom)
        p.color=Color.WHITE;c.drawRoundRect(box,16f,16f,p)
        if(imageAllowed) {
            val index=if(photos.size==1)0 else (seconds.coerceIn(0f,11.99f)/ (12f/photos.size)).toInt().coerceAtMost(photos.lastIndex)
            val crop=crops[index]
            val area=RectF(box).apply { inset(14f,if(ad.offeringType=="SERVICE") 24f else 12f) }
            val motion=if(square || ad.format=="photo") 1f else .97f+.015f*sin(seconds*.7f)
            val scale=min(area.width()/crop.width(),area.height()/crop.height())*motion
            val w=crop.width()*scale;val h=crop.height()*scale
            c.drawBitmap(photos[index],crop,RectF(area.centerX()-w/2,area.centerY()-h/2,area.centerX()+w/2,area.centerY()+h/2),p)
            if(ad.offeringType=="SERVICE") line(c,"Service catalogue image",left+16,imageBottom-7,19f,ink)
        } else {
            line(c,"Ask for matching examples",left+16,box.centerY(),25f,ink,true)
        }
        detail?.let { AdTextLayout.draw(c,it,left,736f) }
        val priceY=if(square) 530f else 820f
        line(c,ad.price,left,priceY,if(square) 38f else 43f,foreground,true)
        val ctaTop=if(square) 550f else 850f
        val ctaBottom=if(square) 698f else 1002f
        p.color=green;c.drawRoundRect(RectF(left,ctaTop,right,ctaBottom),16f,16f,p)
        line(c,ad.whatsapp?.let { "WhatsApp  $it" } ?: if(ad.offeringType=="SERVICE") "Enquire on Soko24" else "Shop on Soko24",
            left+16,ctaTop+36,29f,ink,true)
        line(c,"soko24.co  →  Find this shop",left+16,ctaTop+72,23f,ink)
        AdTextLayout.draw(c,shop,left+16,ctaTop+86)
        // The seller and route survive the closing frame; no generic brand-only outro.
    }
}
