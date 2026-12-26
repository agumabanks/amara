package co.sanaa.agent.actions

import android.graphics.*
import android.text.Layout
import co.sanaa.agent.modules.*
import kotlin.math.*
import java.util.Locale

/** All artwork coordinates share the same 720-unit space in posters, previews and film. */
internal class SeasonalScene(private val ad:AmaraAdSpec, photos:List<Bitmap>,
                            private val square:Boolean, private val deal:SeasonalDeal) {
    private val ribbon=deal.design=="ribbon"
    private val pine=Color.rgb(5,58,47)
    private val red=Color.rgb(162,19,44)
    private val gold=Color.rgb(255,215,137)
    private val cream=Color.rgb(255,248,231)
    private val ground=if(ribbon) red else pine
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val left=if(square) 34f else 52f
    private val right=if(square) 686f else 594f
    private val mid=(left+right)/2
    private val width=right-left
    private val top=if(square) 28f else 127f
    private val stage=if(square) RectF(left,175f,right,506f) else RectF(left,340f,right,797f)
    private val shots=ProductPhotography.studio(photos,ad.gallery,ad.offeringType=="SERVICE")
    val gallerySize get()=shots.size
    private val title=CommercialTitle.fit(ad.headline,width.toInt()-6,if(square) 92 else 143,
        if(square) 55f else 64f,if(square) 23f else 22f,cream,Layout.Alignment.ALIGN_CENTER,focus=true)
    private val heading=Typeface.create("sans-serif-black",Typeface.NORMAL)
    private val body=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    init {
        require(ad.price==deal.price && ad.promotion==null)
        require(!CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank { ad.headline },ad.gallery))
    }
    private fun fill(color:Int) {
        p.shader=null
        p.style=Paint.Style.FILL
        p.color=color
    }
    private fun line(c:Canvas,text:String,x:Float,y:Float,w:Float,size:Float,color:Int,bold:Boolean=false) {
        fill(color)
        p.typeface=if(bold)heading else body
        p.textAlign=Paint.Align.CENTER
        p.textSize=size
        val measured=p.measureText(text)
        if(measured>w)p.textSize=size*w/measured
        require(p.textSize>=13f && p.measureText(text)<=w+0.1f)
        c.drawText(text,x,y-(p.ascent()+p.descent())/2,p)
    }
    private fun star(c:Canvas,x:Float,y:Float,r:Float) {
        fill(gold)
        val shape=Path()
        shape.moveTo(x,y-r)
        shape.quadTo(x,y,x+r*.8f,y)
        shape.quadTo(x,y,x,y+r)
        shape.quadTo(x,y,x-r*.8f,y)
        shape.quadTo(x,y,x,y-r)
        c.drawPath(shape,p)
    }
    private fun ornament(c:Canvas,x:Float,length:Float,phase:Float) {
        c.save()
        c.translate(x,0f)
        c.rotate(3f*sin(phase))
        fill(gold)
        p.strokeWidth=2f
        c.drawLine(0f,0f,0f,length,p)
        c.drawRect(-6f,length-3f,6f,length+6f,p)
        c.drawCircle(0f,length+21,18f,p)
        fill(if(ribbon)pine else red)
        c.drawCircle(0f,length+21,16f,p)
        star(c,0f,length+21,10f)
        c.restore()
    }
    private fun decoration(c:Canvas,t:Float) {
        if(ribbon) {
            fill(Color.rgb(203,40,59))
            c.drawRect(0f,stage.centerY()-23f,720f,stage.centerY()+23f,p)
            fill(gold)
            c.drawRect(0f,stage.centerY()-17f,720f,stage.centerY()-15f,p)
            c.drawRect(0f,stage.centerY()+15f,720f,stage.centerY()+17f,p)
        }
        if(deal.christmas && !square) {
            ornament(c,93f,46f,t*1.3f)
            ornament(c,615f,69f,t*1.2f+.5f)
            ornament(c,665f,109f,t*1.1f+1f)
        }
        for(i in 0..5) {
            val x=if(i%2==0)left*.49f else (720f+right)*.5f
            star(c,x,stage.top+stage.height()*(i/2+.5f)/3f,7f+3f*sin(t*2f+i))
        }
        if(deal.christmas && !ribbon) {
            for(side in listOf(-1f,1f)) {
                c.save()
                c.translate(mid+side*(width/2-35f),top+16f)
                c.scale(side,1f)
                for(i in 0..2) {
                    c.rotate(-32f+32f*i)
                    fill(Color.rgb(111,178,132))
                    c.drawOval(-26f,-5f,0f,5f,p)
                    c.rotate(32f-32f*i)
                }
                fill(Color.rgb(253,69,76))
                c.drawCircle(0f,0f,6f,p)
                c.drawCircle(10f,-5f,5f,p)
                c.drawCircle(9f,7f,5f,p)
                c.restore()
            }
        }
    }
    fun draw(c:Canvas,seconds:Float) {
        val t=if(square || ad.format=="photo")0f else seconds
        c.drawColor(ground)
        decoration(c,t)
        line(c,deal.label.uppercase(Locale.ENGLISH),mid,top+15f,width-160f,26f,gold,true)
        AdTextLayout.draw(c,title,left+3f,(top+42f+stage.top-title.height)/2f)
        val radius=if(ribbon)12f else 48f
        fill(gold)
        c.drawRoundRect(stage,radius,radius,p)
        val card=RectF(stage).apply { inset(3f,3f) }
        fill(Color.WHITE)
        c.drawRoundRect(card,radius-3,radius-3,p)
        val shot=shots[(t/3.5f).toInt()%shots.size]
        val src=shot.bounds
        val ratio=min((stage.width()-48f)/src.width(),(stage.height()-40f)/src.height())*
            (.97f+.03f*cos(t*1.7952f))
        val dx=src.width()*ratio/2
        val dy=src.height()*ratio/2
        val y=stage.centerY()
        fill(Color.WHITE)
        c.drawBitmap(shot.bitmap,src,RectF(mid-dx,y-dy,mid+dx,y+dy),p)
        val base=stage.bottom
        line(c,"Was "+deal.previous,mid,base+23f,width,23f,cream)
        line(c,deal.price,mid,base+if(square)72f else 80f,width,if(square)59f else 66f,gold,true)
        line(c,"Ends "+deal.expiry,mid,base+if(square)121f else 138f,width,20f,cream)
        val footer=base+if(square)169f else 197f
        val action=when {
            ad.youtubeLinkFree -> "Search Soko 24"
            !ad.whatsapp.isNullOrBlank() -> "WhatsApp "+ad.whatsapp
            else -> "Shop on Soko24"
        }
        line(c,ad.brand,mid,footer-16f,width,19f,cream)
        line(c,action,mid,footer+14f,width,23f,cream,true)
    }
}
