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
    /** Keep a local amount on its own line; punctuation must never split the currency suffix. */
    internal fun tallPriceLayouts():List<android.text.StaticLayout> {
        if(!co.sanaa.agent.modules.AdStudioPolicy.visible(ad,"showPrice") || displayedPrice.isBlank())return emptyList()
        val parts=co.sanaa.agent.modules.AdPriceDisplay.parts(displayedPrice)
        if(!parts.amount.matches(Regex("[0-9,]+/=")))
            return listOf(AdTextLayout.headline(displayedPrice,180,96,35f,21f,foreground))
        return buildList {
            if(parts.qualifier.isNotBlank())add(AdTextLayout.headline(parts.qualifier,180,32,20f,18f,foreground,bold=false))
            add(AdTextLayout.headline(parts.amount,180,42,35f,21f,foreground).also {
                check(it.lineCount==1) {"Keep the complete local amount on one line"}
            })
            if(parts.unit.isNotBlank())add(AdTextLayout.headline(parts.unit,180,50,23f,18f,foreground,bold=false))
        }
    }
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
        val calm=design=="calm"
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
        val crop=CataloguePhotoBounds.whatsAppContent(photo)
        // A narrow title must fit completely at readable type before it can sit beside a portrait.
        // Longer offering names keep a full-width heading above the complete photograph.
        val sideTitle=if(crop.height()>crop.width()*1.2f)try {
            AdTextLayout.headline(ad.headline,180,240,43f,26f,foreground)
        } catch (_:IllegalArgumentException) {null} else null
        val tall=sideTitle!=null
        val brand=ad.brand.uppercase(Locale.ROOT)
        val hookValue=ad.attentionHook.takeIf { co.sanaa.agent.modules.AdStudioPolicy.visible(ad,"showHook") }.orEmpty()
        p.typeface=Typeface.create("sans-serif",Typeface.NORMAL);p.textSize=19f
        val compactBrand=p.measureText(brand)<=264f
        val hook=hookValue.takeIf(String::isNotBlank)?.let {
            AdTextLayout.headline(it,if(tall)180 else if(compactBrand)344 else width,
                if(tall)88 else 44,19f,16f,foreground,
                if(tall)android.text.Layout.Alignment.ALIGN_NORMAL else android.text.Layout.Alignment.ALIGN_OPPOSITE,bold=false)
        }
        val brandLayout=AdTextLayout.headline(brand,if(hook!=null && compactBrand && !tall)264 else width,
            44,19f,16f,if(dark)green else foreground,
            if(centered && hook==null)android.text.Layout.Alignment.ALIGN_CENTER else android.text.Layout.Alignment.ALIGN_NORMAL,bold=false)
        AdTextLayout.draw(c,brandLayout,left,16f)
        val brandBottom=maxOf(52f,16f+brandLayout.height+10)
        val headerBottom=when {
            tall || hook==null -> brandBottom
            compactBrand -> maxOf(brandBottom,8f+hook.height+8)
            else -> brandBottom+hook.height+8
        }
        if(!tall && hook!=null)AdTextLayout.draw(c,hook,if(compactBrand)328f else left,if(compactBrand)8f else brandBottom)
        if(centered || design=="framed") {
            p.color=if(design=="framed" || dark)green else ink;p.strokeWidth=2f
            val ruleY=headerBottom-4
            if(design=="framed")c.drawLine(left,ruleY,right,ruleY,p)
            else {
                c.drawLine(left,ruleY,left+48f,ruleY,p)
                c.drawLine(right-48f,ruleY,right,ruleY,p)
            }
        }
        val title=sideTitle ?: AdTextLayout.headline(ad.headline,width,128,46f,28f,foreground,
            if(centered)android.text.Layout.Alignment.ALIGN_CENTER else android.text.Layout.Alignment.ALIGN_NORMAL)
        val showPrice=co.sanaa.agent.modules.AdStudioPolicy.visible(ad,"showPrice") && displayedPrice.isNotBlank()
        val sidePrice=if(tall)tallPriceLayouts() else emptyList()
        val sidePriceHeight=sidePrice.sumOf {it.height}+(sidePrice.size-1).coerceAtLeast(0)*4
        val box:RectF
        if(tall) {
            val total=title.height+sidePriceHeight+(hook?.height ?: 0)+
                (if(sidePrice.isNotEmpty())16 else 0)+(if(hook!=null)16 else 0)
            var top=88f+(466f-total)/2
            AdTextLayout.draw(c,title,left,top);top+=title.height+16
            sidePrice.forEach {AdTextLayout.draw(c,it,left,top);top+=it.height+4}
            if(sidePrice.isNotEmpty())top+=12
            hook?.let {AdTextLayout.draw(c,it,left,top)}
            box=RectF(250f,brandBottom+10,704f,578f)
        } else {
            val titleY=headerBottom+4
            AdTextLayout.draw(c,title,left,titleY)
            box=RectF(32f,titleY+title.height+8,688f,542f)
            if(showPrice)text(c,displayedPrice,left,584f,38f,foreground,true)
        }
        if(!CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank { ad.headline },ad.gallery)) {
            val area=RectF(box).apply {inset(if(design=="framed")10f else 6f,if(design=="framed")10f else 6f)}
            val scale=min(area.width()/crop.width(),area.height()/crop.height())
            val w=crop.width()*scale;val h=crop.height()*scale
            val fitted=RectF(area.centerX()-w/2,area.centerY()-h/2,area.centerX()+w/2,area.centerY()+h/2)
            val backing=RectF(fitted).apply { inset(-6f,-6f) }
            p.color=Color.WHITE
            if(whitePhoto && dark)c.drawRoundRect(backing,12f,12f,p)
            if(design=="framed")c.drawRoundRect(backing,8f,8f,p)
            c.drawBitmap(photo,crop,fitted,p)
            if(design=="framed") {
                p.style=Paint.Style.STROKE;p.strokeWidth=1f;p.color=green
                c.drawRoundRect(backing,8f,8f,p);p.style=Paint.Style.FILL
            }
        } else {
            val note=AdTextLayout.headline("Ask for matching examples",box.width().toInt()-32,120,25f,20f,foreground)
            AdTextLayout.draw(c,note,box.left+16,box.centerY()-note.height/2)
        }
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
