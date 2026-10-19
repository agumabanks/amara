package co.sanaa.agent.actions

import android.graphics.*
import kotlin.math.*

/** Original Soko24 palette and ident, recovered from the first ad timeline. */
internal object SokoBrandMotion {
    val INK=Color.rgb(12,28,31)
    val GREEN=Color.rgb(65,185,153)
    val PAPER=Color.rgb(246,248,243)
    private fun ease(t:Float)=1f-(1f-t.coerceIn(0f,1f)).pow(3)
    fun background(c:Canvas,t:Float,dark:Boolean) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val x=626f+26f*sin(t*.38f);val y=655f+45f*cos(t*.31f)
        val radius=260f+28f*sin(t*.55f)
        p.color=GREEN;p.alpha=if(dark)24 else 18
        c.drawCircle(x,y,radius,p)
        p.style=Paint.Style.STROKE;p.strokeWidth=2.5f;p.alpha=if(dark)54 else 34
        c.drawCircle(x,y,radius+62f,p)
        c.save();c.rotate(t*9f,x,y)
        c.drawArc(RectF(x-radius-94f,y-radius-94f,x+radius+94f,y+radius+94f),30f,185f,false,p)
        c.restore()
        p.style=Paint.Style.FILL;p.alpha=if(dark)16 else 12
        c.drawCircle(-80f+20f*sin(t*.4f),1020f,170f+14f*cos(t*.5f),p)
    }
    fun closing(c:Canvas,t:Float) {
        c.drawColor(INK)
        val p=Paint(Paint.ANTI_ALIAS_FLAG);val e=ease(t/.7f)
        p.color=GREEN;p.alpha=36;c.drawCircle(330f,580f,80f+e*300f,p)
        p.style=Paint.Style.STROKE;p.strokeWidth=2f;p.alpha=70
        c.drawCircle(330f,580f,350f+24f*sin(t*.9f),p)
        p.style=Paint.Style.FILL;p.alpha=255
        c.save();c.translate(326f,560f);c.rotate(-12f*(1-e));c.scale(.65f+.35f*e,.65f+.35f*e)
        p.color=GREEN;c.drawRoundRect(RectF(-190f,-86f,190f,86f),36f,36f,p)
        p.color=INK;p.textSize=78f;p.typeface=Typeface.create("sans-serif",Typeface.BOLD)
        c.drawText("soko24",-p.measureText("soko24")/2,28f,p)
        c.restore()
        fun centred(value:String,y:Float,size:Float,color:Int) {
            p.color=color;p.alpha=255;p.textSize=size;p.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            c.drawText(value,326f-p.measureText(value)/2,y,p)
        }
        centred("Find it. Make it yours.",744f,35f,PAPER)
        centred("soko24.co",805f,29f,GREEN)
        // A single soft sweep on entry; the resolved brand stays readable afterwards.
        if(t<.8f) {
            p.shader=LinearGradient(-200f+t*850f,0f,t*850f,0f,intArrayOf(Color.TRANSPARENT,
                Color.argb(40,255,255,255),Color.TRANSPARENT),null,Shader.TileMode.CLAMP)
            c.drawRect(0f,460f,606f,660f,p);p.shader=null
        }
    }
}
