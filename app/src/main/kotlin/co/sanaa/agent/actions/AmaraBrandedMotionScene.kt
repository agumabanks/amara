package co.sanaa.agent.actions

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import co.sanaa.agent.modules.AmaraAdSpec
import kotlin.math.*

/** One typographic message per shot. Full catalogue copy remains in the bound caption. */
internal class AmaraBrandedMotionScene(private val ad: AmaraAdSpec, private val photos: List<Bitmap>) {
    companion object {
        /** Preserve every word for unfamiliar long names; never shrink a paragraph into a header. */
        fun titlePages(title: String): List<String> {
            val words=title.trim().split(Regex("\\s+"))
            val pages=mutableListOf<String>();var line=""
            for(word in words) {
                if(line.isNotEmpty() && (line.split(' ').size>=4 || line.length+word.length+1>30)) {
                    pages+=line;line=""
                }
                line=if(line.isEmpty())word else "$line $word"
            }
            if(line.isNotEmpty())pages+=line
            return pages
        }
        fun conciseDetail(value: String): String? {
            // Extract only a concrete attribute already present in the saved evidence.
            val ink=Regex("(?i)\\b(blue|black|red|green|purple) ink\\b").find(value)?.value
            if(ink!=null)return ink.replaceFirstChar(Char::titlecase)+"."
            val clean=value.trim()
            return clean.takeIf{it.split(Regex("\\s+")).size<=5 && it.length<=34}
        }
    }
    private val brief=requireNotNull(ad.motion)
    private val service=brief.direction=="kinetic"
    private val ink=SokoBrandMotion.INK
    private val paper=SokoBrandMotion.PAPER
    private val accent=SokoBrandMotion.GREEN
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val left=54f;private val right=606f;private val width=552
    private val pages=titlePages(ad.headline)
    private val crops=photos.map(CataloguePhotoBounds::content)
    private fun ease(t:Float)=1f-(1f-t.coerceIn(0f,1f)).pow(3)
    private fun type(value:String,size:Float,color:Int,height:Int=300):StaticLayout {
        if(value in pages || value==ad.stampWording) return CommercialTitle.fit(value,width,height,size,32f,color)
        val p=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color=color;textSize=size;letterSpacing=-.025f
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        }
        fun fit()=StaticLayout.Builder.obtain(value,0,value.length,p,width).setIncludePad(false)
            .setLineSpacing(0f,1.02f).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()
        var result=fit()
        while(result.height>height && p.textSize>40f){p.textSize-=1f;result=fit()}
        require(result.height<=height){"Motion headline exceeds its readable area"}
        return result
    }
    private val headings=pages.map{type(it,104f,ink)}
    private val whiteHeadings=pages.map{type(it,104f,paper)}
    private val opening=type(ad.stampWording.ifBlank{pages.first()},if(ad.stampWording.isBlank())112f else 98f,ink)
    private val detail=conciseDetail(brief.detail).takeIf{brief.detailSource=="description"}
    private val fact=type(detail ?: ad.price,if(detail!=null)106f else 86f,paper,300)
    private val price=type(ad.price,66f,ink,190)
    private val closing=type(if(ad.whatsapp!=null)"Let’s talk." else "Take a closer look.",82f,ink,210)
    private fun draw(c:Canvas,block:StaticLayout,y:Float,x:Float=left)=AdTextLayout.draw(c,block,x,y)
    private fun line(c:Canvas,value:String,y:Float,color:Int=ink,size:Float=25f) {
        paint.color=color;paint.alpha=255;paint.textSize=size
        paint.typeface=Typeface.create("sans-serif",Typeface.NORMAL)
        while(paint.measureText(value)>width && paint.textSize>20f)paint.textSize-=1f
        require(paint.measureText(value)<=width)
        c.drawText(value,left,y,paint)
    }
    private fun rule(c:Canvas,y:Float,color:Int,length:Float=552f) {
        paint.color=color;paint.alpha=255;c.drawRect(left,y,left+length,y+2f,paint)
    }
    private fun photo(c:Canvas,t:Float,top:Float,bottom:Float,index:Int=0,local:Float=1f) {
        if(service)return
        val n=index.coerceIn(0,photos.lastIndex);val crop=crops[n]
        val box=RectF(left,top,right,bottom)
        paint.color=Color.WHITE;paint.alpha=255;c.drawRoundRect(box,12f,12f,paint)
        box.inset(18f,18f)
        val scale=min(box.width()/crop.width(),box.height()/crop.height())*(.84f+.12f*ease(local/.7f)+.025f*sin(t*.8f))
        val w=crop.width()*scale;val h=crop.height()*scale
        val y=box.centerY()+8f*(1f-ease(local/.7f))
        c.drawBitmap(photos[n],crop,RectF(box.centerX()-w/2,y-h/2,box.centerX()+w/2,y+h/2),paint)
    }
    fun draw(c:Canvas,seconds:Float) {
        require(photos.isNotEmpty())
        val t=seconds.coerceIn(0f,12f)
        if(t>=10f) { SokoBrandMotion.closing(c,t-10f);return }
        val beat=when{t<2.2f->0;t<5.2f->1;t<8f->2;else->3}
        val local=t-listOf(0f,2.2f,5.2f,8f)[beat]
        val dark=beat==1 || beat==2
        c.drawColor(if(dark)ink else paper)
        SokoBrandMotion.background(c,t,dark)
        line(c,ad.brand,104f,if(dark)paper else ink,24f)
        when(beat) {
            0 -> {
                val openingPage=0
                val heading=if(openingPage==0)opening else headings[openingPage]
                draw(c,heading,208f)
                if(service) {
                    rule(c,208f+heading.height+40f,accent,120f+300f*ease(local/1.2f))
                    line(c,"soko24.co",1060f)
                } else {
                    val top=max(420f,208f+heading.height+28f)
                    photo(c,t,top,1010f,local=local)
                    if(ad.stampWording.isNotBlank())line(c,pages.first(),1080f,size=28f)
                }
            }
            1 -> {
                val page=if(pages.size>1) (1+(local/3f*(pages.size-1)).toInt()).coerceAtMost(pages.lastIndex) else 0
                val heading=whiteHeadings[page]
                draw(c,heading,205f)
                if(service) {
                    // The line follows the measured title, resolving once rather than pulsing.
                    rule(c,205f+heading.height+34f,accent,heading.getLineWidth(heading.lineCount-1)*ease(local/.65f))
                } else photo(c,t,max(450f,205f+heading.height+35f),1040f,
                    if(photos.size>1)1 else 0,local)
            }
            2 -> {
                draw(c,fact,215f)
                rule(c,215f+fact.height+35f,accent,110f)
                if(service) {
                    if(detail!=null)line(c,ad.price,990f,paper,32f)
                    line(c,"Details in caption",1070f,accent,24f)
                } else photo(c,t,max(610f,215f+fact.height+70f),1040f,photos.lastIndex,local)
            }
            3 -> {
                draw(c,closing,220f)
                rule(c,220f+closing.height+50f,accent,110f)
                draw(c,price,720f)
                line(c,ad.whatsapp ?: "soko24.co",970f,ink,32f)
                line(c,if(ad.whatsapp!=null)"WhatsApp" else "Details in caption",1020f,ink,24f)
            }
        }
    }
}
