package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.CatalogueVisualReview
import kotlin.math.min
import kotlin.math.sin

/** September-inspired offer hierarchy: full headline, hero image, price and direct destination. */
internal class AmaraConversionSceneV10(
    private val ad: AmaraAdSpec, private val photos: List<Bitmap>, private val square: Boolean = false,
) {
    private val ink = Color.rgb(12,28,31)
    private val paper = Color.rgb(246,248,242)
    private val green = Color.rgb(65,178,151)
    private val mint = Color.rgb(218,239,228)
    private val theme = Math.floorMod(ad.background,3)
    private val dark = theme==1
    private val fg = if(dark) paper else ink
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val left = if(square) 48f else 54f
    private val right = if(square) 672f else 650f
    private val width = (right-left).toInt()
    private val title = AdTextLayout.headline(ad.headline,width,if(square) 142 else 190,
        if(square) 57f else 70f,32f,fg)
    private val route = AdTextLayout.headline("soko24.co → ${ad.brand}",width-32,if(square) 70 else 76,27f,20f,
        if(dark) ink else paper)
    private val crops=photos.map(CataloguePhotoBounds::content)
    private val imageAllowed=!CatalogueVisualReview.conflict(ad.headline,ad.gallery) && ad.motion?.direction!="kinetic"
    private fun line(c:Canvas,value:String,y:Float,size:Float,color:Int,bold:Boolean=false) {
        p.color=color;p.alpha=255;p.style=Paint.Style.FILL;p.shader=null
        p.typeface=Typeface.create("sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL)
        p.textSize=size
        while(p.measureText(value)>width && p.textSize>19f)p.textSize-=1
        require(p.measureText(value)<=width){"Offer detail exceeds readable area"}
        c.drawText(value,left,y,p)
    }
    fun draw(c:Canvas,seconds:Float) {
        require(photos.isNotEmpty())
        c.drawColor(when(theme){1->ink;2->mint;else->paper})
        p.color=when(theme){1->Color.rgb(20,52,49);2->Color.rgb(185,224,207);else->mint}
        when(ad.template) {
            "showcase"->c.drawRoundRect(RectF(right-125,-80f,820f,if(square)240f else 380f),130f,130f,p)
            "poster"->{c.drawCircle(685f,80f,if(square)235f else 290f,p);c.drawCircle(-80f,if(square)490f else 760f,230f,p)}
            else->c.drawCircle(715f,70f,if(square)230f else 300f,p)
        }
        if(!square) { drawPortrait(c,seconds); return }
        val top=if(square)30f else 124f
        line(c,ad.brand,top+19f,21f,if(dark)green else fg)
        val titleY=top+40f
        AdTextLayout.draw(c,title,left,titleY)
        val imageTop=titleY+title.height+if(square)18f else 30f
        val imageBottom=if(square)506f else 840f
        val box=RectF(left,imageTop,right,imageBottom)
        if(imageAllowed) {
            val i=if(photos.size==1)0 else (seconds.coerceIn(0f,11.99f)/(12f/photos.size)).toInt().coerceAtMost(photos.lastIndex)
            val crop=crops[i]
            val area=RectF(box).apply{inset(10f,10f)}
            val motion=if(square || ad.format=="photo")1f else .99f+.008f*sin(seconds*.55f)
            val scale=min(area.width()/crop.width(),area.height()/crop.height())*motion
            val w=crop.width()*scale;val h=crop.height()*scale
            val dest=RectF(area.centerX()-w/2,area.centerY()-h/2,area.centerX()+w/2,area.centerY()+h/2)
            // Size the backing to the image itself, avoiding a small item inside a vast white box.
            val card=RectF(dest).apply{inset(-10f,-10f)}
            p.color=if(dark)Color.argb(40,0,0,0) else Color.argb(20,12,28,31)
            c.drawRoundRect(RectF(card).apply{offset(0f,6f)},18f,18f,p)
            p.color=Color.WHITE;c.drawRoundRect(card,18f,18f,p)
            c.drawBitmap(photos[i],crop,dest,p)
        } else {
            line(c,"Ask for matching examples",box.centerY(),25f,fg,true)
        }
        val priceY=if(square)551f else 897f
        line(c,ad.price,priceY,if(square)39f else 45f,fg,true)
        val phoneY=if(square)591f else 942f
        ad.whatsapp?.let{line(c,"WhatsApp $it",phoneY,26f,fg)}
        val routeTop=if(square)612f else 967f
        p.color=if(dark)paper else ink
        c.drawRoundRect(RectF(left,routeTop,right,routeTop+route.height+28f),15f,15f,p)
        AdTextLayout.draw(c,route,left+16f,routeTop+14f)
        // No generic category label, image disclaimer, filler paragraph or brand-only closing frame.
    }

    /** The owner's September reference: framed hero, bold price and a substantial enquiry panel. */
    private fun drawPortrait(c:Canvas,seconds:Float) {
        line(c,ad.brand.uppercase(java.util.Locale.ROOT),149f,21f,if(dark)green else fg)
        AdTextLayout.draw(c,title,left,183f)
        val box=RectF(left,maxOf(310f,183f+title.height+30f),right,790f)
        if(imageAllowed) {
            val i=if(photos.size==1)0 else (seconds.coerceIn(0f,11.99f)/(12f/photos.size)).toInt().coerceAtMost(photos.lastIndex)
            p.color=Color.argb(if(dark)45 else 22,0,0,0)
            c.drawRoundRect(RectF(box).apply { offset(0f,9f) },26f,26f,p)
            p.color=Color.WHITE;c.drawRoundRect(box,26f,26f,p)
            val area=RectF(box).apply { inset(24f,24f) }
            val crop=crops[i]
            val motion=if(ad.format=="photo")1f else .992f+.006f*sin(seconds*.55f)
            val scale=min(area.width()/crop.width(),area.height()/crop.height())*motion
            val w=crop.width()*scale;val h=crop.height()*scale
            c.drawBitmap(photos[i],crop,RectF(area.centerX()-w/2,area.centerY()-h/2,
                area.centerX()+w/2,area.centerY()+h/2),p)
        } else line(c,"Ask for matching examples",box.centerY(),25f,fg,true)
        line(c,ad.price,891f,47f,fg,true)
        val contact=ad.whatsapp
        val panelColor=if(dark && contact!=null)green else if(dark)paper else ink
        val panelInk=if(dark)ink else paper
        p.color=panelColor;c.drawRoundRect(RectF(left,940f,right,1068f),26f,26f,p)
        // Inset text in the panel without changing the artwork's headline width.
        c.save();c.translate(22f,0f)
        line(c,if(contact!=null) "ENQUIRE ON WHATSAPP" else "SHOP / EXPLORE THE DETAILS",978f,20f,panelInk)
        val action=AdTextLayout.headline(contact ?: "soko24.co →",width-44,56,40f,26f,panelInk)
        AdTextLayout.draw(c,action,left,998f)
        c.restore()
        val destination=AdTextLayout.headline("soko24.co → ${ad.brand}",width,72,23f,19f,fg)
        AdTextLayout.draw(c,destination,left,1100f)
        p.color=green;c.drawRoundRect(RectF(left,1165f,left+55f,1169f),2f,2f,p)
    }
}
