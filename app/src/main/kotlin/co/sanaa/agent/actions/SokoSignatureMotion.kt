package co.sanaa.agent.actions

import android.graphics.*
import kotlin.math.*

/** A shared resolved brand, assembled by converging light paths and staggered letter motion. */
internal object SokoSignatureMotion {
    private fun ease(x:Float)=1f-(1f-x.coerceIn(0f,1f)).pow(3)
    fun draw(c:Canvas,t:Float,showLink:Boolean=true) {
        val ink=SokoBrandMotion.INK;val green=SokoBrandMotion.GREEN;val paper=SokoBrandMotion.PAPER
        c.drawColor(ink);val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val arrive=ease(t/.9f);val cx=326f;val cy=570f
        p.shader=RadialGradient(cx,cy,420f,intArrayOf(Color.rgb(22,72,65),ink),null,Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,720f,1280f,p);p.shader=null
        p.style=Paint.Style.STROKE;p.strokeWidth=1.5f;p.color=green;p.alpha=34
        for(i in 0..2) c.drawCircle(cx,cy,220f+i*66f+14f*sin(t*.45f+i),p)
        // Opposing paths tighten toward the wordmark, then yield to the resolved identity.
        for(i in 0..1) {
            val radius=350f-90f*arrive+i*22f
            p.strokeWidth=3f;p.alpha=(190f*(1f-ease((t-.55f)/.9f))).toInt().coerceIn(0,190)
            val angle=if(i==0)-130f+155f*arrive else 50f+155f*arrive
            c.drawArc(RectF(cx-radius,cy-radius,cx+radius,cy+radius),angle,70f,false,p)
            val radians=Math.toRadians((angle+70f).toDouble())
            p.style=Paint.Style.FILL;c.drawCircle(cx+radius*cos(radians).toFloat(),cy+radius*sin(radians).toFloat(),4f,p)
            p.style=Paint.Style.STROKE
        }
        p.style=Paint.Style.FILL;p.alpha=255
        val box=RectF(cx-224f,cy-96f,cx+224f,cy+96f)
        val scale=.9f+.1f*arrive
        c.save();c.scale(scale,scale,cx,cy)
        p.color=Color.argb(70,0,0,0);c.drawRoundRect(RectF(box).apply{offset(0f,14f)},38f,38f,p)
        p.shader=LinearGradient(box.left,box.top,box.right,box.bottom,
            intArrayOf(Color.rgb(109,218,183),green,Color.rgb(42,153,126)),null,Shader.TileMode.CLAMP)
        p.alpha=255;c.drawRoundRect(box,38f,38f,p);p.shader=null
        p.style=Paint.Style.STROKE;p.strokeWidth=1.5f;p.color=Color.argb(95,218,255,239)
        c.drawRoundRect(box,38f,38f,p);p.style=Paint.Style.FILL
        p.typeface=Typeface.create("sans-serif",Typeface.BOLD);p.textSize=91f
        val word="soko24";var x=cx-p.measureText(word)/2
        c.save();c.clipRect(box)
        for((i,ch) in word.withIndex()) {
            val e=ease((t-.12f-i*.055f)/.5f)
            p.color=ink;p.alpha=(255*e).toInt();c.drawText(ch.toString(),x,cy+32f+42f*(1-e),p)
            x+=p.measureText(ch.toString())
        }
        c.restore();p.alpha=255
        // One reflected highlight travels through the capsule, never across the whole frame.
        if(t in .55f..1.35f) {
            val at=box.left-150f+(t-.55f)/.8f*(box.width()+300f)
            p.shader=LinearGradient(at-80f,box.top,at+80f,box.bottom,
                intArrayOf(Color.TRANSPARENT,Color.argb(65,255,255,255),Color.TRANSPARENT),null,Shader.TileMode.CLAMP)
            c.save();c.clipPath(Path().apply{addRoundRect(box,38f,38f,Path.Direction.CW)})
            c.drawRect(box,p);c.restore();p.shader=null
        }
        c.restore()
        val e=ease((t-.5f)/.5f)
        p.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL);p.textSize=33f;p.color=paper;p.alpha=(255*e).toInt()
        val line="Find it. Make it yours.";c.drawText(line,cx-p.measureText(line)/2,750f+12f*(1-e),p)
        p.textSize=28f;p.color=green;p.alpha=(255*e).toInt();val url="soko24.co"
        if(showLink)c.drawText(url,cx-p.measureText(url)/2,813f,p)
    }
}
