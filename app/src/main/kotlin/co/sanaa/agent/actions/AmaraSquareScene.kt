package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.CatalogueVisualReview
import java.util.Locale
import kotlin.math.min

/** A square chat card: one full catalogue photograph, price, and a prominent enquiry route. */
internal class AmaraSquareScene(private val ad: AmaraAdSpec, private val photo: Bitmap) {
    private val palette=AdTemplatePalette.forTemplate(ad.template)
    private val ink=palette.ink
    private val whitePhoto=CataloguePhotoBounds.whiteBackdrop(photo)
    private val paper=if(whitePhoto) Color.WHITE else palette.paper
    private val green=palette.accent
    private val theme=Math.floorMod(ad.background,3)
    private val dark=theme==1
    private val foreground=if(dark)paper else ink
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val left=48f
    private val right=672f
    private val width=624
    private val displayedPrice=co.sanaa.agent.modules.AdPriceDisplay.format(ad.price)
    private fun text(c:Canvas,value:String,x:Float,y:Float,size:Float,color:Int,bold:Boolean=false,available:Float=624f) {
        p.color=color;p.alpha=255;p.style=Paint.Style.FILL;p.shader=null
        p.typeface=Typeface.create("sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL)
        p.textSize=size
        while(p.measureText(value)>available && p.textSize>18f)p.textSize-=1f
        require(p.measureText(value)<=available) { "Square ad detail exceeds readable width" }
        c.drawText(value,x,y,p)
    }
    fun draw(c:Canvas) {
        val design=ad.template.takeIf { it in co.sanaa.agent.modules.SquareAdRotation.DESIGNS }?.removePrefix("square-") ?: "classic"
        val editorial=design=="editorial"
        val calm=design=="calm"
        val sideDetails=editorial || calm
        val split=design=="split"
        val centered=design=="studio"
        c.drawColor(if(dark)ink else paper)
        if(calm && !whitePhoto) {
            p.color=if(dark)Color.argb(32,255,255,255) else palette.tint
            c.drawCircle(715f,70f,230f,p)
        }
        if(split) {
            p.color=if(dark) Color.argb(28,255,255,255) else palette.tint
            val band=Path().apply {
                moveTo(520f,0f); lineTo(720f,0f); lineTo(720f,720f); lineTo(240f,720f); close()
            }
            c.drawPath(band,p)
        }
        if(centered || design=="framed") {
            p.color=if(dark) green else ink
            p.strokeWidth=2f
            c.drawLine(left,64f,left+48f,64f,p)
            c.drawLine(right-48f,64f,right,64f,p)
        }
        val brand=ad.brand.uppercase(Locale.ROOT)
        p.typeface=Typeface.create("sans-serif",Typeface.NORMAL);p.textSize=19f
        val brandX=if(centered) (720f-p.measureText(brand))/2 else left
        text(c,brand,brandX,43f,19f,if(dark)green else foreground)
        if(design=="framed") {
            p.color=green;p.strokeWidth=2f
            c.drawLine(left,65f,right,65f,p)
        }
        val attention=ad.attentionHook.takeIf { !sideDetails && it.isNotBlank() }?.let {
            AdTextLayout.headline(it,if(split)244 else width,if(split)90 else 48,22f,18f,foreground,
                if(centered)android.text.Layout.Alignment.ALIGN_CENTER else android.text.Layout.Alignment.ALIGN_NORMAL,bold=false)
        }
        val contentTop=64f
        val titleWidth=if(split) 244 else width
        val titleX=when(design){"split"->428f;else->left}
        val titleY=if(split)maxOf(144f,contentTop) else contentTop
        val title=AdTextLayout.headline(ad.headline,titleWidth,if(split)260 else 142,
            if(split)49f else 50f,if(split)24f else 32f,foreground,
            if(centered)android.text.Layout.Alignment.ALIGN_CENTER else android.text.Layout.Alignment.ALIGN_NORMAL)
        AdTextLayout.draw(c,title,titleX,titleY)
        val hookY = titleY + title.height + 8f
        attention?.let { AdTextLayout.draw(c,it,if(split)titleX else left,if(split)maxOf(468f,titleY+title.height+60f) else hookY) }
        val photoTop = if (split) maxOf(98f,contentTop) else hookY + (attention?.height ?: 0) + 10f
        val box=when(design) {
            "split"->RectF(left,maxOf(98f,contentTop),406f,518f)
            "calm"->RectF(262f,photoTop,right,575f)
            "editorial"->RectF(left,photoTop,458f,575f)
            "studio"->RectF(84f,photoTop,636f,518f)
            "framed"->RectF(72f,photoTop+6f,648f,512f)
            else->RectF(left,photoTop,right,518f)
        }
        if(!CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank { ad.headline },ad.gallery)) {
            val crop=CataloguePhotoBounds.content(photo)
            val area=RectF(box).apply { if (!sideDetails) inset(6f,6f) }
            val scale=min(area.width()/crop.width(),area.height()/crop.height())
            val w=crop.width()*scale;val h=crop.height()*scale
            val fitted=RectF(area.centerX()-w/2,area.centerY()-h/2,area.centerX()+w/2,area.centerY()+h/2)
            val backing=RectF(fitted).apply { inset(-6f,-6f) }
            p.color=Color.WHITE
            if (whitePhoto && (dark || split)) c.drawRoundRect(box,12f,12f,p)
            if (design=="framed") c.drawRoundRect(backing,8f,8f,p)
            c.drawBitmap(photo,crop,fitted,p)
            if(design=="framed") {
                p.style=Paint.Style.STROKE;p.strokeWidth=1f;p.color=green
                c.drawRoundRect(backing,8f,8f,p);p.style=Paint.Style.FILL
            }
        } else {
            val note=AdTextLayout.headline("Ask for matching examples",box.width().toInt()-32,120,25f,20f,foreground)
            AdTextLayout.draw(c,note,box.left+16,box.centerY()-note.height/2)
        }
        val priceX=if(design=="split")428f else left
        val priceY=if(split) maxOf(440f,titleY+title.height+36f) else 566f
        if (sideDetails) {
            val columnLeft=if(calm) left else 482f
            val columnWidth=190
            val price=if (co.sanaa.agent.modules.AdStudioPolicy.visible(ad,"showPrice"))
                AdTextLayout.headline(displayedPrice,columnWidth,130,35f,21f,foreground) else null
            val hook=ad.attentionHook.takeIf(String::isNotBlank)?.let {
                AdTextLayout.headline(it,columnWidth,140,23f,18f,foreground,bold=false)
            }
            val columnTop=box.centerY()-((price?.height ?: 0)+(hook?.height ?: 0))/2f
            price?.let { AdTextLayout.draw(c,it,columnLeft,columnTop) }
            hook?.let { AdTextLayout.draw(c,it,columnLeft,columnTop+(price?.height ?: 0)+12f) }
        } else if(co.sanaa.agent.modules.AdStudioPolicy.visible(ad,"showPrice")) text(c,displayedPrice,priceX,priceY,if(split)32f else 42f,foreground,true,if(split)244f else 624f)
        val panel=RectF(left,597f,right,690f)
        val quiet=design=="framed" || design=="editorial"
        if(quiet) {
            p.color=if(dark)green else Color.rgb(26,83,70);p.style=Paint.Style.STROKE;p.strokeWidth=1.5f
            if(design=="framed")c.drawRoundRect(panel,12f,12f,p)
            else c.drawLine(panel.left,panel.top,panel.right,panel.top,p)
            p.style=Paint.Style.FILL
        } else {
            p.color=if(ad.whatsapp!=null)green else if(dark)paper else ink
            c.drawRoundRect(panel,22f,22f,p)
        }
        val panelInk=if(quiet)foreground else if(ad.whatsapp!=null || dark)ink else paper
        text(c,if(ad.whatsapp!=null) "WhatsApp" else "Explore the details",left+22f,626f,20f,panelInk,available=580f)
        if(ad.whatsapp!=null && co.sanaa.agent.modules.AdStudioPolicy.visible(ad,"showLink")) {
            p.typeface=Typeface.create("sans-serif",Typeface.NORMAL);p.textSize=18f
            val url="soko24.co"
            text(c,url,right-22f-p.measureText(url),626f,18f,panelInk)
        }
        text(c,ad.whatsapp ?: "soko24.co →",left+22f,668f,35f,panelInk,true,580f)
    }
}
