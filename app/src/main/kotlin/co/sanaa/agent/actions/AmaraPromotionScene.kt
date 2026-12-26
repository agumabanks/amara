package co.sanaa.agent.actions

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import co.sanaa.agent.modules.AdPromotion
import co.sanaa.agent.modules.AdStudioPolicy
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.CatalogueVisualReview
import kotlin.math.min
import kotlin.math.sin

/** Campaign artwork with a product hero, distinct offer treatments and a persistent response route. */
internal class AmaraPromotionScene(private val ad:AmaraAdSpec,private val photos:List<Bitmap>,private val square:Boolean) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dark=ad.background.mod(3)==1
    private val spotlight=ad.template.contains("spotlight")
    private val ink=if(dark)Color.rgb(247,246,238) else Color.rgb(16,31,32)
    private val paper=if(dark)Color.rgb(11,27,29) else Color.rgb(250,247,239)
    private val accent=AdTemplatePalette.forTemplate(if(spotlight) "offer-spotlight" else "offer-ribbon").accent
    private val accentInk=Color.rgb(12,37,31)
    private val muted=if(dark)Color.rgb(179,200,193) else Color.rgb(72,96,87)
    private val terms=ad.promotion
    private val showPrice=AdStudioPolicy.visible(ad,"showPrice")
    private val whiteBackdrops=photos.map(CataloguePhotoBounds::whiteBackdrop)
    private val crops=photos.map {if(square)CataloguePhotoBounds.whatsAppContent(it) else CataloguePhotoBounds.content(it)}
    private val layouts=mutableMapOf<String,StaticLayout>()
    private val left=if(square)32f else 48f
    private val right=if(square)688f else 612f
    internal fun productStage():RectF = if(square)RectF(left,190f,right,532f) else RectF(left,386f,right,924f)
    private fun fill(color:Int,alpha:Int=255) {p.color=color;p.alpha=alpha;p.shader=null;p.style=Paint.Style.FILL;p.strokeWidth=1f}
    private fun text(c:Canvas,value:String,x:Float,y:Float,width:Int,height:Int,max:Float,min:Float,color:Int=ink,heavy:Boolean=true) {
        if(value.isBlank())return
        val key="$value|$width|$height|$max|$min|$color|$heavy"
        val block=layouts.getOrPut(key) {
            val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color=color;typeface=Typeface.create(if(heavy)"sans-serif-condensed" else "sans-serif",if(heavy)Typeface.BOLD else Typeface.NORMAL)
                letterSpacing=if(heavy)-.025f else .015f
            }
            fun layout(size:Float):StaticLayout {paint.textSize=size;return StaticLayout.Builder.obtain(value,0,value.length,paint,width)
                .setIncludePad(false).setLineSpacing(0f,1f).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()}
            var size=max;var row=layout(size)
            while(row.height>height && size>min){size-=1f;row=layout(size)}
            require(row.height<=height){"Campaign detail exceeds its readable area"};row
        }
        AdTextLayout.draw(c,block,x,y)
    }
    private fun panel(c:Canvas,rect:RectF,color:Int,radius:Float=24f) {fill(color);c.drawRoundRect(rect,radius,radius,p)}
    private fun photo(c:Canvas,box:RectF,t:Float) {
        if(ad.motion?.direction=="kinetic" || CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank {ad.headline},ad.gallery)) {
            text(c,"Ask for matching catalogue photos",box.left+24,box.centerY()-45,(box.width()-48).toInt(),110,34f,23f,accentInk);return
        }
        val index=if(ad.format=="video")(t/4f).toInt().mod(photos.size) else 0
        val crop=crops[index];val source=photos[index]
        val area=RectF(box).apply{inset(6f,6f)}
        // Full product is retained; motion never crops a specification or product edge.
        val zoom=if(ad.format=="video").985f+.01f*(.5f+.5f*sin(t*.8f)) else 1f
        val scale=min(area.width()/crop.width(),area.height()/crop.height())*zoom
        val w=crop.width()*scale;val h=crop.height()*scale
        if (whiteBackdrops[index]) panel(c,box,Color.WHITE,if(spotlight)32f else 16f)

        fill(Color.WHITE);c.drawBitmap(source,crop,RectF(area.centerX()-w/2,area.centerY()-h/2,area.centerX()+w/2,area.centerY()+h/2),p)
    }
    private fun badge(c:Canvas,cx:Float,cy:Float,radius:Float,t:Float) {
        if(terms==null || !showPrice || terms.percent<=0)return
        c.save();c.rotate(if(ad.format=="video")-7f+1.5f*sin(t*.7f) else -7f,cx,cy)
        fill(accent);val seal=Path()
        for(i in 0 until 48) {
            val angle=(i*Math.PI/24).toFloat();val r=if(i%2==0)radius else radius*.935f
            val x=cx+r*kotlin.math.cos(angle);val y=cy+r*kotlin.math.sin(angle)
            if(i==0)seal.moveTo(x,y) else seal.lineTo(x,y)
        };seal.close();c.drawPath(seal,p)
        text(c,"${terms.percent}%",cx-radius*.73f,cy-radius*.58f,(radius*1.46f).toInt(),(radius*.87f).toInt(),radius*.78f,radius*.52f,accentInk)
        text(c,"OFF",cx-radius*.36f,cy+radius*.25f,(radius*.9f).toInt(),(radius*.4f).toInt(),radius*.29f,radius*.24f,accentInk)
        c.restore()
    }
    private fun oldPrice(c:Canvas,x:Float,y:Float,width:Float) {
        if(!showPrice || terms==null)return
        val value="WAS ${AdPromotion.money(terms.originalPrice)}"
        p.typeface=Typeface.create("sans-serif",Typeface.NORMAL);p.textSize=if(square)22f else 27f
        while(p.measureText(value)>width && p.textSize>17f)p.textSize-=1f
        fill(muted);c.drawText(value,x,y,p);p.color=if(dark)Color.rgb(255,145,126) else Color.rgb(192,66,47);p.strokeWidth=2.5f
        c.drawLine(x,y-p.textSize*.32f,x+p.measureText(value),y-p.textSize*.32f,p)
    }
    private fun response(c:Canvas,top:Float,height:Float) {
        panel(c,RectF(left,top,right,top+height),accent,18f)
        text(c,if(ad.whatsapp!=null)"ORDER ON WHATSAPP" else "EXPLORE THE DETAILS",left+20,top+if(square)8f else 12f,(right-left-40).toInt(),26,if(square)15f else 20f,14f,accentInk,false)
        val route=ad.whatsapp ?: if(ad.youtubeLinkFree)"Search Soko 24" else "soko24.co"
        text(c,route,left+20,top+if(square)29f else 44f,(right-left-80).toInt(),if(square)34 else 52,if(square)30f else 43f,21f,accentInk)
        text(c,"↗",right-50,top+height/2-10,34,40,30f,24f,accentInk)
    }
    fun draw(c:Canvas,seconds:Float) {
        val t=if(ad.format=="video")seconds.coerceAtLeast(0f) else 0f
        c.drawColor(paper)
        fill(if(dark)Color.rgb(22,59,48) else Color.rgb(221,234,211))
        if(spotlight)c.drawCircle(590f,if(square)300f else 575f,if(square)300f else 410f,p)
        else {
            val path=Path().apply{moveTo(-50f,if(square)315f else 490f);lineTo(720f,if(square)210f else 345f)
                lineTo(720f,if(square)510f else 850f);lineTo(-50f,if(square)610f else 1020f);close()};c.drawPath(path,p)
        }
        fill(accent);c.drawRoundRect(RectF(left,if(square)22f else 98f,left+6,if(square)52f else 134f),3f,3f,p)
        text(c,ad.brand.uppercase(java.util.Locale.ROOT),left+18,if(square)24f else 100f,(right-left-18).toInt(),44,if(square)25f else 29f,18f)
        val dates=terms?.dates() ?: "THE CATALOGUE EDIT"
        text(c,dates,left,if(square)72f else 159f,(right-left).toInt(),40,if(square)23f else 27f,18f,muted,false)
        val titleWidth=if(terms!=null && showPrice)if(square)482 else 418 else (right-left).toInt()
        AdTextLayout.draw(c,CommercialTitle.fit(ad.headline,titleWidth,if(square)72 else 140,if(square)50f else 72f,if(square)24f else 30f,ink),left,if(square)111f else 216f)
        if(square) {
            photo(c,productStage(),t);badge(c,622f,124f,53f,t)
            oldPrice(c,left,558f,440f)
            if(showPrice)text(c,ad.price,left,571f,if(terms!=null)470 else 656,52,50f,24f)
            if(terms!=null && showPrice) {
                panel(c,RectF(526f,549f,right,621f),accent,if(spotlight)16f else 4f)
                text(c,"SAVE",540f,557f,134,22,17f,16f,accentInk,false)
                text(c,AdPromotion.money(terms.savings),540f,583f,134,29,23f,17f,accentInk)
            }
            text(c,ad.availability,left,624f,650,24,18f,16f,muted,false);response(c,650f,66f)
        } else {
            photo(c,productStage(),t);badge(c,right-59,305f,61f,t)
            oldPrice(c,left,963f,right-left)
            if(showPrice)text(c,ad.price,left,983f,(right-left).toInt(),77,66f,30f)
            if(terms!=null && showPrice)text(c,"SAVE ${AdPromotion.money(terms.savings)}",left,1060f,(right-left).toInt(),34,27f,20f,ink)
            response(c,1110f,100f)
            text(c,ad.availability,left,1226f,(right-left).toInt(),30,20f,17f,muted,false)
        }
    }
}
