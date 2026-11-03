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
    private val accent=if(spotlight)Color.rgb(255,198,96) else Color.rgb(131,235,180)
    private val accentInk=Color.rgb(12,37,31)
    private val muted=if(dark)Color.rgb(179,200,193) else Color.rgb(72,96,87)
    private val terms=ad.promotion
    private val showPrice=AdStudioPolicy.visible(ad,"showPrice")
    private val crops=photos.map(CataloguePhotoBounds::content)
    private val layouts=mutableMapOf<String,StaticLayout>()
    private val left=if(square)32f else 48f
    private val right=if(square)688f else 612f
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
        val area=RectF(box).apply{inset(10f,10f)}
        // Full product is retained; motion never crops a specification or product edge.
        val zoom=if(ad.format=="video").965f+.025f*(.5f+.5f*sin(t*.8f)) else .99f
        val scale=min(area.width()/crop.width(),area.height()/crop.height())*zoom
        val w=crop.width()*scale;val h=crop.height()*scale
        panel(c,box,Color.WHITE,if(spotlight)32f else 16f)
        c.save();c.clipPath(Path().apply{addRoundRect(box,if(spotlight)32f else 16f,if(spotlight)32f else 16f,Path.Direction.CW)})
        fill(Color.WHITE);c.drawBitmap(source,crop,RectF(area.centerX()-w/2,area.centerY()-h/2,area.centerX()+w/2,area.centerY()+h/2),p);c.restore()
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
        text(c,if(ad.whatsapp!=null)"ORDER ON WHATSAPP" else "EXPLORE THE DETAILS",left+20,top+12,(right-left-40).toInt(),26,if(square)17f else 20f,16f,accentInk,false)
        val route=ad.whatsapp ?: if(ad.youtubeLinkFree)"Search Soko 24" else "soko24.co"
        text(c,route,left+20,top+if(square)35f else 44f,(right-left-80).toInt(),if(square)43 else 58,if(square)35f else 45f,23f,accentInk)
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
        val titleWidth=if(square && !spotlight && terms!=null && showPrice)458 else (right-left).toInt()
        text(c,ad.headline,left,if(square)123f else 224f,titleWidth,if(square)108 else 183,if(square)59f else 88f,if(square)29f else 36f)
        if(square && !spotlight) {
            val box=RectF(left,254f,453f,523f);photo(c,box,t);badge(c,600f,178f,79f,t)
            oldPrice(c,478f,289f,210f)
            if(showPrice)text(c,ad.price,478f,310f,210,171,58f,27f,ink)
            if(terms!=null && showPrice)text(c,"SAVE ${AdPromotion.money(terms.savings)}",left,549f,650,35,27f,19f,ink)
            text(c,ad.availability,left,585f,650,28,20f,17f,muted,false)
            response(c,620f,78f)
        } else if(square) {
            photo(c,RectF(left,252f,right,483f),t);badge(c,600f,290f,72f,t)
            oldPrice(c,left,514f,350f)
            if(showPrice)text(c,ad.price,left,531f,440,66,53f,27f)
            if(terms!=null && showPrice) {
                panel(c,RectF(495f,510f,right,585f),accent,16f)
                text(c,"SAVE",511f,520f,156,24,18f,17f,accentInk,false)
                text(c,AdPromotion.money(terms.savings),511f,547f,156,32,24f,18f,accentInk)
            }
            text(c,ad.availability,left,594f,650,26,18f,17f,muted,false);response(c,625f,73f)
        } else {
            photo(c,RectF(left,439f,right,811f),t);badge(c,right-67,442f,77f,t)
            oldPrice(c,left,850f,right-left)
            if(showPrice)text(c,ad.price,left,873f,(right-left).toInt(),102,77f,34f)
            if(terms!=null && showPrice)text(c,"SAVE ${AdPromotion.money(terms.savings)}",left,979f,(right-left).toInt(),40,30f,23f,ink)
            response(c,1046f,106f)
            text(c,ad.availability,left,1174f,(right-left).toInt(),34,22f,18f,muted,false)
        }
    }
}
