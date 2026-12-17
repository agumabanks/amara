package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.ProductAdTemplate
import co.sanaa.agent.modules.ProductAdTemplate.*
import kotlin.math.*

/** A continuous backdrop. Optical layers live behind the product, away from sales copy. */
internal class StudioLight(
    val style: ProductAdTemplate, val square: Boolean, theme: String,
    colour: Int, private val framed: Boolean, val focus: Boolean=false
) {
    val h = if (square) 720f else 1280f
    private val legacy = ProductStage(style,square,theme,colour)
    private val light = when(theme) {
        "light" -> true
        "dark" -> false
        else -> style !in setOf(ORBIT, MIDNIGHT, SPORT)
    }
    private val night = Color.rgb(6,13,28)
    private val pearl = Color.rgb(250,248,247)
    private val highlight = Color.rgb(154,244,253)
    private val berry = Color.rgb(68,37,105)
    private val frost = style == FROSTED
    private val custom = focus || style == ORBIT || style == PRISM || frost
    val paper = when {
        focus -> if(light) Color.rgb(246,248,251) else Color.rgb(12,21,36)
        !custom -> legacy.paper
        style == ORBIT -> if(light) Color.rgb(226,246,252) else night
        style == PRISM -> if(light) pearl else Color.rgb(23,16,39)
        else -> if(light) mix(Color.WHITE,colour,.044f) else mix(night,colour,.08f)
    }
    val ink = when {
        !custom -> legacy.ink
        !light -> Color.rgb(250,251,253)
        style==PRISM -> Color.rgb(34,21,52)
        else -> Color.rgb(18,23,32)
    }
    val accent = when {
        focus -> if(light) mix(Color.rgb(21,67,180),colour,.17f) else mix(Color.rgb(137,214,255),colour,.17f)
        !custom -> legacy.accent
        style == ORBIT -> if(light) Color.rgb(15,49,89) else highlight
        style == PRISM -> if(light) berry else Color.rgb(231,208,255)
        else -> if(light) mix(ink,colour,.37f) else mix(ink,colour,.32f)
    }
    val onAccent = listOf(night,Color.WHITE,Color.BLACK).first { contrast(it,accent)>=4.5 }
    private val tint = colour
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val path = Path()
    private fun solid(col: Int, opacity: Int=255) {
        p.shader=null
        p.style=Paint.Style.FILL
        p.color=col
        p.alpha=opacity.coerceIn(0,255)
    }
    private fun stroke(col: Int, width: Float, opacity: Int=255) {
        solid(col,opacity)
        p.style=Paint.Style.STROKE
        p.strokeWidth=width
        p.strokeCap=Paint.Cap.ROUND
    }
    private fun glow(c: Canvas, x: Float, y: Float, w: Float, h: Float, colour: Int, opacity: Int) {
        solid(Color.WHITE,opacity)
        p.shader=RadialGradient(0f,0f,1f,colour,colour and 0xffffff,Shader.TileMode.CLAMP)
        c.save()
        c.translate(x,y)
        c.scale(w,h)
        c.drawCircle(0f,0f,1f,p)
        c.restore()
    }
    fun backdrop(c: Canvas, stage: RectF, t: Float) {
        val centre=stage.centerY()
        if (!custom) {
            legacy.draw(c,t,centre)
            if(!square) legacy.overscan(c,t)
            shade(c,stage)
            return
        }
        c.drawColor(paper)
        val travel = sin(t*.54f)
        val scale = if(square) 1f else 1.37f
        val mid = centre
        when(style) {
            KINETIC -> {
                // A moving pair of folded bands tracks the photograph, leaving the type zones clear.
                glow(c,520f,mid,590f,340f*scale,tint,if(light) 66 else 82)
                c.save()
                c.rotate(-19f,360f,mid)
                val y=mid+travel*25f
                solid(accent,if(light) 38 else 47)
                c.drawRect(-180f,y-142f,900f,y+127f,p)
                solid(accent,if(light) 165 else 131)
                c.drawRect(-180f,y+127f,900f,y+143f,p)
                solid(accent,111)
                c.drawRect(-180f,y+152f,900f,y+156f,p)
                c.restore()
            }
            ORBIT -> {
                glow(c,405f+67f*travel,mid+28,534f,339f*scale,if(light) highlight else Color.rgb(28,85,155),205)
                glow(c,88f,mid+136,352f,241f*scale,tint,if(light)39 else 72)
                glow(c,612f,mid-100,221f,268f*scale,Color.rgb(12,190,228),if(light)68 else 98)
                orbit(c,t,mid,scale)
            }
            PRISM -> {
                glow(c,64f,mid-53,530f,363f*scale,Color.rgb(204,166,255),if(light)117 else 68)
                glow(c,638f,mid+48,416f,372f*scale,Color.rgb(255,182,155),if(light)127 else 65)
                glow(c,327f,mid+74,404f,340f*scale,tint,if(light)45 else 95)
                prism(c,mid,travel)
            }
            else -> {
                glow(c,176f,mid-70f,600f,377f*scale,tint,if(light)41 else 97)
                glow(c,633f,mid+74f,451f,346f*scale,accent,if(light)42 else 80)
                if (frost) {
                    c.save()
                    c.rotate(-21f+3*travel,360f,mid)
                    repeat(3) { i ->
                        val x=60f+240*i+34*travel
                        solid(Color.WHITE,if(light)144 else 26)
                        p.shader=LinearGradient(x,0f,x+118,0f,0x00ffffff,Color.WHITE,Shader.TileMode.CLAMP)
                        c.drawRect(x,mid-340*scale,x+118,mid+340*scale,p)
                    }
                    c.restore()
                }
            }
        }
        shade(c,stage)
    }
    private fun shade(c: Canvas, stage: RectF) {
        // Fade optical effects before both type zones, including during moves.
        val upper=stage.top-7f
        val lower=stage.bottom+6f
        val clear=paper and 0xffffff
        solid(Color.WHITE)
        p.shader=LinearGradient(0f,upper,0f,upper+95f,paper,clear,Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,720f,upper+95f,p)
        p.shader=LinearGradient(0f,lower-107f,0f,lower,clear,paper,Shader.TileMode.CLAMP)
        c.drawRect(0f,lower-107f,720f,h,p)
        if (!square) glow(c,370f,h+54f,643f,221f,accent,if(light)46 else 63)
    }
    private fun orbit(c: Canvas,t: Float,mid: Float,s: Float) {
        c.save()
        c.translate(360f,mid)
        c.rotate(-28f+4f*sin(.44f*t))
        // Perspective projection keeps the near and far sides on one orbit.
        val theta = .52f+.075f*cos(.61f*t)
        val r=if(framed) 409f else 352f
        fun point(angle: Float, radius: Float): PointF {
            val z=radius*sin(angle)*cos(theta)
            val perspective=1310f/(1310f-z)
            return PointF(radius*cos(angle)*perspective, (radius*sin(angle)*sin(theta)*perspective-36f)*s)
        }
        for (i in 0..3) {
            val radius=r+floatArrayOf(-25f,0f,5f,56f)[i]
            path.rewind()
            for(k in 0..120) {
                val pt=point(k*PI.toFloat()/60,radius)
                if(k==0) path.moveTo(pt.x,pt.y) else path.lineTo(pt.x,pt.y)
            }
            path.close()
            if(i==1) {
                for (j in 4 downTo 1) {
                    stroke(accent,j*4f,if(light)4 else 11)
                    c.drawPath(path,p)
                }
            }
            stroke(accent,if(i==1)1.9f else .85f,if(i==1) 205 else 87)
            p.shader=LinearGradient(-r,0f,r,0f,intArrayOf(accent,mix(paper,accent,.19f),accent,ink),null,Shader.TileMode.CLAMP)
            c.drawPath(path,p)
        }
        repeat(26) { i ->
            val angle=i*2.39996f+t*(.07f+.017f*(i%4))
            val pt=point(angle,r+18f+(i%9)*9f)
            solid(ink,(85+65*sin(angle+i)).roundToInt())
            c.drawCircle(pt.x,pt.y,.6f+.28f*(i%4),p)
        }
        repeat(3) { i ->
            val a=t*.66f+i*2.08f+.53f
            val pt=point(a,r)
            glow(c,pt.x,pt.y,45f,38f,accent,161)
            glow(c,pt.x,pt.y,15f,11f,ink,248)
            solid(ink)
            c.drawCircle(pt.x,pt.y,2.7f+1.6f*sin(a),p)
        }
        c.restore()
    }
    private fun prism(c: Canvas,mid: Float,travel: Float) {
        // A single curved lens. The broad caustic, bevel and travelling specular
        // highlight share the same projection, so there are no tiled stripe seams.
        c.save()
        c.translate(360f+travel*22f,mid)
        c.rotate(-33f+travel*5f)
        c.scale(if(framed) 1.26f else 1.15f,if(square) .89f else 1.13f)
        val radius=333f
        val ice=0xff9ecbff.toInt()
        val rose=0xfff89cd6.toInt()
        val sun=0xffffc292.toInt()
        val sheen=0xfffefaff.toInt()
        solid(Color.WHITE,if(light)139 else 89)
        p.shader=RadialGradient(0f,0f,radius,
            intArrayOf(0x00ffffff,0x00ffffff,0x12f6caff,0x55ffbfa2,0xc0fff8fb.toInt(),0x32ffffff,
                0x6ae0bfff,0x8db6deff.toInt(),0x40ffffff,0x97fff9ff.toInt(),0x6fc8dfff,0x00ffffff),
            floatArrayOf(0f,.59f,.63f,.68f,.71f,.72f,.81f,.87f,.9f,.934f,.94f,1f),Shader.TileMode.CLAMP)
        c.drawCircle(0f,0f,radius,p)
        c.rotate(22f*travel)
        fun edge(r:Float,width:Float,alpha:Int) {
            stroke(Color.WHITE,width,alpha)
            p.shader=SweepGradient(0f,0f,
                intArrayOf(ice,sheen,rose,sun,sheen,ice,0x33ffffff,sheen,rose,sun,sheen,ice),
                floatArrayOf(0f,.06f,.19f,.22f,.33f,.43f,.57f,.69f,.82f,.91f,.95f,1f))
            c.drawCircle(0f,0f,r,p)
        }
        edge(279f,52f,if(light)60 else 38)
        edge(304f,13f,108)
        edge(311f,2.4f,244)
        edge(248f,4f,163)
        edge(237f,1.9f,229)
        glow(c,281f,-102f,104f,88f,Color.WHITE,212)
        glow(c,-275f,90f,97f,64f,Color.WHITE,194)
        c.restore()
    }
    fun baseShadow(c: Canvas, box: RectF, opacity: Int) {
        val w = box.width()
        val y = box.bottom
        glow(c,box.centerX()+8,y-5,w*.54f,16f,Color.BLACK,opacity*34/100)
        glow(c,box.centerX()-5,y-4,w*.32f,6f,Color.BLACK,opacity*46/100)
    }
    fun rim(c: Canvas, box: RectF, radius: Float, opacity: Int, t: Float) {
        if(focus) {
            for(i in 5 downTo 1) {
                val offset=i*1.6f
                solid(night,opacity/42)
                c.drawRoundRect(box.left-offset,box.top,box.right+offset,box.bottom+offset*1.4f,radius,radius,p)
            }
            return
        }
        val trim = RectF(box).apply { inset(-3f,-3f) }
        val l = box.left
        val edge = if(style==PRISM) Color.rgb(148,185,246) else accent
        val bright = Color.WHITE
        val dim = mix(paper,edge,.49f)
        for(i in 6 downTo 1) {
            val spread = i*1.6f
            stroke(if(light) ink else edge,spread,opacity*(8-i)/210)
            c.drawRoundRect(trim,radius+3,radius+3,p)
        }
        stroke(bright,1.7f,opacity)
        p.shader=LinearGradient(l+60*sin(t*.71f),box.top,box.right,box.bottom,
            intArrayOf(edge,bright,dim,bright,edge),null,Shader.TileMode.CLAMP)
        c.drawRoundRect(trim,radius+3,radius+3,p)
        stroke(bright,1.3f,opacity*2/3)
        c.drawRoundRect(box,radius,radius,p)
    }
    companion object {
        fun mix(a: Int,b: Int,t: Float) = Color.rgb(
            (Color.red(a)*(1-t)+Color.red(b)*t).roundToInt(),
            (Color.green(a)*(1-t)+Color.green(b)*t).roundToInt(),
            (Color.blue(a)*(1-t)+Color.blue(b)*t).roundToInt())
        private fun luma(c: Int): Double {
            fun linear(v: Int): Double = (v/255.0).let {if(it<=.04045) it/12.92 else ((it+.055)/1.055).pow(2.4)}
            return .2126*linear(Color.red(c))+.7152*linear(Color.green(c))+.0722*linear(Color.blue(c))
        }
        fun contrast(a: Int,b: Int) = (max(luma(a),luma(b))+.05)/(min(luma(a),luma(b))+.05)
    }
}
