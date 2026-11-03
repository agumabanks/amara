package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AdPromotion
import co.sanaa.agent.modules.AdStudioPolicy
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.CatalogueVisualReview
import kotlin.math.min
import kotlin.math.sin

/** The same offer hierarchy for photo cards and video: identity, dates, product, value, response. */
internal class AmaraPromotionScene(private val ad:AmaraAdSpec,private val photos:List<Bitmap>,private val square:Boolean) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dark=ad.background.mod(3)==1
    private val ink=if(dark)Color.rgb(246,248,241) else Color.rgb(14,42,34)
    private val paper=if(dark)Color.rgb(13,33,29) else Color.rgb(248,248,239)
    private val green=if(dark)Color.rgb(111,225,171) else Color.rgb(12,101,65)
    private val yellow=Color.rgb(255,224,94)
    private val right=if(square)672f else 612f
    private val left=48f
    private val terms=ad.promotion
    private val showPrice=AdStudioPolicy.visible(ad,"showPrice")
    private val crops=photos.map(CataloguePhotoBounds::content)
    private fun fill(color:Int) {p.color=color;p.alpha=255;p.shader=null;p.style=Paint.Style.FILL}
    private fun text(c:Canvas,value:String,x:Float,y:Float,width:Int,height:Int,max:Float,min:Float,color:Int=ink) {
        if(value.isBlank())return
        AdTextLayout.draw(c,AdTextLayout.headline(value,width,height,max,min,color),x,y)
    }
    fun draw(c:Canvas,seconds:Float) {
        val video=ad.format=="video";val t=if(video)seconds.coerceAtLeast(0f) else 0f
        c.drawColor(paper)
        val spotlight=ad.template.contains("spotlight")
        fill(if(dark)Color.rgb(20,62,45) else Color.rgb(224,237,214))
        if(spotlight)c.drawCircle(590f,if(square)275f else 600f,if(square)270f else 370f,p)
        else {
            val shape=Path().apply {moveTo(0f,if(square)250f else 430f);lineTo(720f,if(square)170f else 300f);lineTo(720f,if(square)490f else 840f);lineTo(0f,if(square)540f else 930f);close()}
            c.drawPath(shape,p)
        }
        val brandY=if(square)25f else 102f
        text(c,ad.brand,left,brandY,(right-left).toInt(),48,24f,18f,ink)
        text(c,terms?.dates() ?: "FEATURED PICK",left,if(square)76f else 166f,(right-left).toInt(),44,if(square)21f else 25f,18f,green)
        val titleY=if(square)119f else 230f
        val titleWidth=if(terms!=null && showPrice && terms.percent>0)if(square)450 else 430 else (right-left).toInt()
        text(c,ad.headline,left,titleY,titleWidth,if(square)100 else 170,if(square)43f else 64f,if(square)24f else 30f)
        val box=if(square)RectF(left,238f,right,448f) else RectF(left,438f,right,810f)
        if(ad.motion?.direction!="kinetic" && !CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank {ad.headline},ad.gallery)) {
            val index=if(video)(t/3.5f).toInt().mod(photos.size) else 0
            val photo=photos[index]
            val crop=crops[index]
            val area=RectF(box).apply {inset(18f,18f)}
            fill(Color.WHITE);c.drawRoundRect(box,if(spotlight)40f else 18f,if(spotlight)40f else 18f,p)
            val zoom=if(video).96f+.025f*(1f+sin(t*.65f)) else 1f
            val scale=min(area.width()/crop.width(),area.height()/crop.height())*zoom
            val w=crop.width()*scale;val h=crop.height()*scale
            c.drawBitmap(photo,crop,RectF(area.centerX()-w/2,area.centerY()-h/2,area.centerX()+w/2,area.centerY()+h/2),p)
        } else text(c,"Ask for matching catalogue photos",box.left+20,box.centerY()-40,(box.width()-40).toInt(),100,32f,24f)
        if(terms!=null && showPrice && terms.percent>0) {
            val cx=right-57f;val cy=if(square)163f else 326f
            fill(yellow);c.drawCircle(cx,cy,if(square)59f else 70f,p)
            text(c,"${terms.percent}%",cx-51f,cy-32f,102,50,39f,30f,Color.rgb(91,24,25))
            text(c,"OFF",cx-29f,cy+13f,70,32,22f,18f,Color.rgb(91,24,25))
        }
        val priceY=if(square)464f else 848f
        if(showPrice) {
            if(terms!=null) {
                val old="Was ${AdPromotion.money(terms.originalPrice)}"
                p.typeface=Typeface.create("sans-serif",Typeface.NORMAL);p.textSize=if(square)24f else 29f
                while(p.measureText(old)>right-left && p.textSize>18f)p.textSize-=1f
                fill(ink);c.drawText(old,left,priceY+25f,p)
                p.color=Color.rgb(218,65,60);p.strokeWidth=2.5f;c.drawLine(left,priceY+15f,left+p.measureText(old),priceY+15f,p)
            }
            text(c,ad.price,left,priceY+if(terms!=null)37f else 0f,(right-left).toInt(),if(square)54 else 70,if(square)43f else 57f,25f,green)
            if(terms!=null)text(c,"SAVE ${AdPromotion.money(terms.savings)}",left,priceY+if(square)94f else 116f,(right-left).toInt(),36,if(square)22f else 26f,18f,ink)
        }
        val panel=if(square)RectF(left,608f,right,688f) else RectF(left,1033f,right,1158f)
        fill(green);c.drawRoundRect(panel,18f,18f,p)
        val panelInk=if(dark)Color.rgb(13,33,29) else Color.WHITE
        text(c,if(ad.whatsapp!=null)"WHATSAPP TO ORDER" else "EXPLORE THIS OFFERING",left+18,panel.top+12,(panel.width()-36).toInt(),30,if(square)17f else 21f,16f,panelInk)
        val response=ad.whatsapp ?: if(ad.youtubeLinkFree)"Search Soko 24" else "soko24.co"
        text(c,response,left+18,panel.top+if(square)37f else 52f,(panel.width()-36).toInt(),if(square)39 else 58,if(square)30f else 43f,22f,panelInk)
        text(c,ad.availability,left,if(square)580f else 1180f,(right-left).toInt(),32,if(square)18f else 22f,17f,ink)
    }
}
