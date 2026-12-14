package co.sanaa.agent.actions

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import co.sanaa.agent.modules.AmaraAdSpec
import kotlin.math.*

/** Five compositions share factual copy, safe areas and one brand signature. */
internal class AmaraOfferingMotionScene(private val ad:AmaraAdSpec,private val photos:List<Bitmap>) {
    private val plan=requireNotNull(ad.motion)
    private val words=plan.direction=="kinetic"
    private val ink=SokoBrandMotion.INK;private val green=SokoBrandMotion.GREEN;private val paper=SokoBrandMotion.PAPER
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val crops=photos.map(CataloguePhotoBounds::content)
    private val left=54f;private val right=606f;private val width=552
    private val pages=AmaraPolishedMotionScene.titlePages(co.sanaa.agent.modules.OfferingVisualEvidence.displayTitle(ad.headline,plan.version))
    private val detail=AmaraPolishedMotionScene.conciseDetail(plan.detail).takeIf{plan.detailSource=="description"}
    private fun ease(t:Float)=1f-(1f-t.coerceIn(0f,1f)).pow(3)
    private fun block(value:String,size:Float,color:Int,height:Int=300):StaticLayout {
        if(value in pages || value==ad.stampWording) return CommercialTitle.fit(value,width,height,size,32f,color)
        val tp=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color=color;textSize=size;letterSpacing=-.028f
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        }
        fun build()=StaticLayout.Builder.obtain(value,0,value.length,tp,width).setIncludePad(false)
            .setLineSpacing(0f,1.02f).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()
        var b=build();while(b.height>height && tp.textSize>40f){tp.textSize-=1f;b=build()}
        require(b.height<=height){"Campaign text exceeds the readable area"};return b
    }
    private val lightTitles=pages.map{block(it,100f,ink)}
    private val darkTitles=pages.map{block(it,100f,paper)}
    private val openingLight=block(ad.stampWording.ifBlank{pages.first()},108f,ink)
    private val openingDark=block(ad.stampWording.ifBlank{pages.first()},108f,paper)
    private val factLight=block(detail ?: ad.price,if(detail==null)88f else 105f,ink)
    private val factDark=block(detail ?: ad.price,if(detail==null)88f else 105f,paper)
    private val priceLight=block(ad.price,72f,ink,210)
    private val priceDark=block(ad.price,72f,paper,210)
    private val actionLight=block(if(ad.whatsapp!=null)"Let’s talk." else "Take a closer look.",80f,ink,210)
    private val actionDark=block(if(ad.whatsapp!=null)"Let’s talk." else "Take a closer look.",80f,paper,210)
    private fun draw(c:Canvas,b:StaticLayout,y:Float,local:Float=1f) = AdTextLayout.draw(c,b,left,y+12f*(1-ease(local/.6f)))
    private fun line(c:Canvas,value:String,y:Float,color:Int,size:Float=25f) {
        p.shader=null;p.style=Paint.Style.FILL;p.alpha=255;p.color=color;p.textSize=size
        p.typeface=Typeface.create("sans-serif",Typeface.NORMAL)
        while(p.measureText(value)>width && p.textSize>20f)p.textSize-=1
        require(p.measureText(value)<=width);c.drawText(value,left,y,p)
    }
    private fun rule(c:Canvas,y:Float,len:Float=110f,color:Int=green) {
        p.shader=null;p.color=color;p.alpha=255;p.style=Paint.Style.FILL;c.drawRoundRect(RectF(left,y,left+len,y+3),2f,2f,p)
    }
    private fun photo(c:Canvas,box:RectF,t:Float,index:Int=0,rotation:Float=0f) {
        if(words)return
        val i=index.coerceIn(0,photos.lastIndex);val crop=crops[i]
        c.save();c.rotate(rotation,box.centerX(),box.centerY())
        p.shader=null;p.style=Paint.Style.FILL;p.alpha=255;p.color=Color.argb(28,0,0,0)
        c.drawRoundRect(RectF(box).apply{offset(0f,8f)},18f,18f,p)
        p.color=Color.WHITE;c.drawRoundRect(box,18f,18f,p)
        val area=RectF(box).apply{inset(22f,22f)}
        val scale=min(area.width()/crop.width(),area.height()/crop.height())*(.91f+.025f*sin(t*.6f))
        val w=crop.width()*scale;val h=crop.height()*scale
        c.drawBitmap(photos[i],crop,RectF(area.centerX()-w/2,area.centerY()-h/2,area.centerX()+w/2,area.centerY()+h/2),p)
        c.restore()
        if(ad.offeringType=="SERVICE")line(c,"Catalogue example",box.bottom-12f,ink,20f)
    }
    private fun title(dark:Boolean,t:Float):StaticLayout {
        if(t<3.1f)return if(dark)openingDark else openingLight
        val index=if(pages.size>1)(1+((t-3.1f)/3.5f*(pages.size-1)).toInt()).coerceAtMost(pages.lastIndex) else 0
        return (if(dark)darkTitles else lightTitles)[index]
    }
    private fun background(c:Canvas,t:Float,dark:Boolean,design:String) {
        c.drawColor(if(dark)ink else paper)
        when(design) {
            "spotlight"->{
                p.shader=RadialGradient(340f,720f,470f,intArrayOf(Color.rgb(26,85,73),ink),null,Shader.TileMode.CLAMP)
                p.alpha=255;c.drawRect(0f,0f,720f,1280f,p);p.shader=null
                p.style=Paint.Style.STROKE;p.strokeWidth=2f;p.color=green;p.alpha=60
                c.drawOval(RectF(64f,860f,640f,1000f+10f*sin(t)),p);p.style=Paint.Style.FILL;p.alpha=255
            }
            "typography"->{
                p.color=green;p.alpha=25;c.save();c.rotate(-18f,600f,770f)
                c.drawRoundRect(RectF(490f+12f*sin(t*.6f),360f,680f,1220f),94f,94f,p);c.restore();p.alpha=255
            }
            "split"->{
                p.color=green;p.alpha=255;c.drawRect(0f,610f+18f*sin(t*.4f),720f,1280f,p)
            }
            "gallery"->{
                p.color=green;p.alpha=32;c.drawRect(0f,860f,720f,1280f,p);p.alpha=255
            }
            else->SokoBrandMotion.background(c,t,dark)
        }
    }
    fun draw(c:Canvas,seconds:Float) {
        require(photos.isNotEmpty())
        val t=seconds.coerceIn(0f,12f)
        if(t>=9.6f){SokoSignatureMotion.draw(c,t-9.6f);return}
        val design=plan.design
        val dark=design=="spotlight" || design=="split" || design=="typography" && t>=3.1f || design=="orbit" && t>=3.1f && t<6.6f
        background(c,t,dark,design)
        line(c,ad.brand,104f,if(dark)paper else ink,24f)
        if(t>=6.6f) {
            val local=t-6.6f
            draw(c,if(dark)actionDark else actionLight,218f,local)
            rule(c,480f,110f+120f*ease(local/.8f))
            // Split's lower field is brand green, so its offer/contact use dark ink.
            val lowerDark=dark && design!="split"
            draw(c,if(lowerDark)priceDark else priceLight,690f,local)
            line(c,ad.whatsapp ?: "soko24.co",970f,if(lowerDark)paper else ink,32f)
            line(c,if(ad.whatsapp!=null)"WhatsApp" else if(plan.placement in setOf("status","story"))"Explore on Soko24" else "Details in caption",1024f,if(lowerDark)green else ink,24f)
            return
        }
        val local=if(t<3.1f)t else t-3.1f
        // Short fixed wording opens the stamp; identity remains legible in its next shot.
        val heading=title(dark,t)
        when(design) {
            "gallery"->{
                draw(c,heading,202f,local)
                val top=max(475f,202f+heading.height+36f)
                val idx=if(t<3.1f)0 else ((t-3.1f)/3.5f*(photos.size-1)+1).toInt().coerceAtMost(photos.lastIndex)
                photo(c,RectF(92f,top+12f,578f,1010f),t,(idx+1)%photos.size,4f)
                photo(c,RectF(64f,top,572f,985f),t,idx,-2f*(1-ease(local/.8f)))
                line(c,if(t<3.1f && ad.stampWording.isNotBlank())pages.first() else detail ?: ad.price,1080f,ink,28f)
            }
            "split"->{
                draw(c,heading,207f,local);rule(c,207f+heading.height+36f,110f+150f*ease(local/.8f))
                if(words) {
                    val fact=if(t<3.1f)priceLight else factLight
                    draw(c,fact,755f,local)
                } else {
                    photo(c,RectF(100f,666f,560f,1030f),t,if(t<3.1f)0 else photos.lastIndex)
                    line(c,detail ?: ad.price,1100f,ink,26f)
                }
            }
            "typography"->{
                val text=if(t>=3.1f && pages.size==1)factDark else heading
                draw(c,text,if(t<3.1f)256f else 356f,local)
                rule(c,(if(t<3.1f)256f else 356f)+text.height+42f,100f+330f*ease(local/1.2f))
                line(c,if(t<3.1f)"soko24.co" else pages.first(),1040f,if(dark)green else ink,28f)
            }
            "spotlight"->{
                draw(c,heading,202f,local)
                if(words) {
                    rule(c,202f+heading.height+42f,160f)
                    draw(c,factDark,790f,local)
                } else {
                    photo(c,RectF(82f,max(465f,202f+heading.height+30f),580f,990f),t,if(t<3.1f)0 else photos.lastIndex)
                    line(c,if(t<3.1f && ad.stampWording.isNotBlank())pages.first() else detail ?: ad.price,1070f,paper,29f)
                }
            }
            else->{
                draw(c,heading,205f,local)
                if(words) {
                    rule(c,205f+heading.height+42f,100f+260f*ease(local))
                    draw(c,if(dark)factDark else factLight,785f,local)
                } else {
                    photo(c,RectF(left,max(450f,205f+heading.height+32f),right,1005f),t,if(t<3.1f)0 else photos.lastIndex)
                    line(c,if(t<3.1f && ad.stampWording.isNotBlank())pages.first() else detail ?: ad.price,1080f,if(dark)paper else ink,28f)
                }
            }
        }
    }
}
