package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.ProductAdTemplate
import co.sanaa.agent.modules.ProductAdTemplate.*
import kotlin.math.*

/** Light rig in a 720-unit studio. Scenery and product have independent focal planes. */
internal class ProductStage(val style: ProductAdTemplate, val square: Boolean, theme: String, val colour: Int) {
    val height = if (square) 720f else 1280f
    private val light = when(theme) {
        "light" -> true
        "dark" -> false
        else -> style in listOf(BRIGHT,FROSTED,PRISM,DEPTH,KINETIC)
    }
    private val colours = when (style) {
        PURE, HALO, DIAGONAL -> listOf("#faf7f0","#202620","#315b48","#dfaf79")
        BRIGHT -> listOf("#f8f6f0","#102749","#154de6","#72baff")
        FROSTED -> listOf("#fff1f6","#321534","#8f2169","#ff94c4")
        SPORT -> listOf("#f5ffd5","#090f10","#305610","#d6ff00")
        MIDNIGHT -> listOf("#faf6ed","#070708","#835522","#f5d6a4")
        PRISM -> listOf("#fff3e7","#211733","#5425b1","#e496ff")
        ORBIT -> listOf("#e8faff","#030c22","#00328d","#67faff")
        DEPTH -> listOf("#f8e6d2","#371f20","#a82e10","#ff946a")
        KINETIC -> listOf("#ff532b","#110f16","#110f16","#ff7046")
    }.map(Color::parseColor)
    val paper = colours[if (light) 0 else 1]
    val ink = if (!light && style == KINETIC) Color.WHITE else colours[if (light) 1 else 0]
    val accent = colours[if (light) 2 else 3]
    val accentInk = if (light) Color.WHITE else paper
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glass = if (style == PRISM || style == ORBIT) LiquidGlass(style == ORBIT) else null
    private fun solid(col: Int, alpha: Int=255) {
        p.shader = null
        p.color = col
        p.alpha = alpha
        p.style = Paint.Style.FILL
    }
    private fun glow(c: Canvas, x: Float, y: Float, w: Float, h: Float, col: Int, alpha: Int) {
        solid(col,alpha)
        p.shader = RadialGradient(0f,0f,1f,col,col and 0xffffff,Shader.TileMode.CLAMP)
        c.save()
        c.translate(x,y)
        c.scale(w,h)
        c.drawCircle(0f,0f,1f,p)
        c.restore()
    }
    private fun sphere(c: Canvas,x: Float,y: Float,r: Float, tint: Int) {
        solid(tint)
        p.shader = RadialGradient(x-.35f*r,y-.45f*r,1.52f*r,
            intArrayOf(Color.WHITE,tint,0xff842441.toInt(),0xffff9eae.toInt()),
            floatArrayOf(0f,.35f,.86f,1f),Shader.TileMode.CLAMP)
        c.drawCircle(x,y,r,p)
    }
    private fun arch(c: Canvas, x: Float, y: Float, r: Float, top: Int, base: Int) {
        solid(top)
        p.shader = LinearGradient(x-r,y-r,x+r,y+r,top,base,Shader.TileMode.CLAMP)
        c.drawRoundRect(x-r,y-r,x+r,y+3*r,r,r,p)
    }
    fun draw(c: Canvas, t: Float, mid: Float) {
        c.drawColor(paper)
        val a = sin(t*.78f)
        val b = cos(t*.78f)
        val h = if (square) 395f else 545f
        val x = if (square) 360f else 340f
        // Moving lights are deliberately limited to the stage, away from type.
        c.save()
        c.translate(x,mid)
        when(style) {
            PURE, HALO, DIAGONAL -> Unit // Rendered by OriginalProductScene in production.
            BRIGHT -> {
                glow(c,160f+70f*a,74f,620f,h,if(light) 0xff9fcbff.toInt() else accent,158)
                glow(c,-194f,-25f,460f,h,Color.WHITE,if(light) 255 else 50)
                c.rotate(22f)
                repeat(3) { i ->
                    val u = -460f+(i*176)+42*a
                    solid(ink,14)
                    p.shader = LinearGradient(u,0f,u+110,0f,ink,ink and 0xffffff,Shader.TileMode.CLAMP)
                    c.drawRect(u,-900f,u+110f,900f,p)
                }
            }
            FROSTED -> {
                glow(c,100f,0f,700f,h,0xffbf89fa.toInt(),183)
                sphere(c,-242f+40*a,-h*.23f,110f,0xfffa86aa.toInt())
                sphere(c,221f-24*b,96f,135f,0xffc7a6eb.toInt())
                c.rotate(-14f+5*a)
                repeat(3) { i ->
                    val u = -2f*h/3 + 47*i
                    solid(Color.WHITE)
                    p.shader = LinearGradient(0f,u,0f,u+300,
                        intArrayOf(0xbbffffff.toInt(),0x38ffffff,0x04ffffff),null,Shader.TileMode.CLAMP)
                    c.drawRoundRect(-300f,u,320f,u+555f,134f,134f,p)
                }
                glow(c,286f,3f,290f,h*.65f,colour,110)
            }
            SPORT -> {
                glow(c,60f,50f,500f,h*.76f,accent,82)
                c.rotate(-17f+2f*a)
                val run = t*630f+540f*max(0f,1f-abs(t-8f)*2)
                for (i in 0..32) {
                    val y = ((i*47)%463-230)*h/455f
                    val u = (run*(1+i%4*.13f) + i*293f)%1560f-940f
                    solid(if(i%4==0) ink else accent,100+i%6*24)
                    p.shader = LinearGradient(u,y,u+480,y,p.color and 0xffffff,p.color or -0x1000000,Shader.TileMode.CLAMP)
                    c.drawRect(u,y,u+480,y+if(i%7==0) 10f else 2f,p)
                }
            }
            MIDNIGHT -> {
                glow(c,0f,60f,575f,h*.84f,0xff8e9ba8.toInt(),160)
                c.save()
                c.rotate(-21f+7*a)
                glow(c,94f*b,-148f,191f,h*1.35f,0xffffedcb.toInt(),100)
                c.restore()
                glow(c,-85f,211f,542f,42f,accent,90)
            }
            PRISM,ORBIT -> {
                glass!!.background(c,RectF(-340f,-h*.59f,340f,h*.59f),t)
                if (style==ORBIT) {
                    repeat(68) { i ->
                        val phi=i*2.39996f+t*(.15f+i%3*.033f)
                        val r=205f+i%21*10
                        solid(ink, (124+101*cos(phi+i)).toInt())
                        c.drawCircle(r*cos(phi),r*.79f*sin(phi),.9f+.55f*(i%4),p)
                    }
                } else {
                    c.rotate(31f+8*a)
                    repeat(2) { i ->
                        val u = -250f+i*515+65*b
                        solid(Color.WHITE,142)
                        p.shader = LinearGradient(u,0f,u+68,0f,intArrayOf(0x00ffffff,0xafffffff.toInt(),
                            0xaaffcb8e.toInt(),0x9900eaff.toInt(),0x44c771fc,0x00ffffff),null,Shader.TileMode.CLAMP)
                        c.drawRect(u,-720f,u+68,720f,p)
                    }
                }
            }
            DEPTH -> {
                // Three recessed arches at different world depths. Project camera travel
                // through a pinhole so nearer planes occlude and move faster than the rear.
                val camera = 75f*a
                val warm = if(light) 0xffc26246.toInt() else 0xff712a28.toInt()
                val stone = if(light) 0xffffe7cd.toInt() else 0xffbc513f.toInt()
                val horizon = if(square) 139f else 205f
                c.save()
                c.clipRect(-460f,-680f,460f,horizon)
                for (i in 0..5) {
                    val z = i * 122f + 32*b
                    val s = 900f/(900f+z)
                    val shift = camera*(1-s) - i*9
                    val centre = horizon-90f*s
                    arch(c,shift,centre,(398f-19f*i)*s,
                        if(i%2==0) stone else warm,if(i%2==0) warm else stone)
                }
                c.restore()
                glow(c,-40f,horizon+6f,554f,37f,warm,147)
                val r = if(square) 302f else 373f
                solid(warm)
                p.shader = LinearGradient(-r,0f,r,0f,intArrayOf(warm,stone,warm,paper),null,Shader.TileMode.CLAMP)
                c.drawRect(-r,horizon,r,horizon+52f,p)
                c.drawOval(-r,horizon+11f,r,horizon+95f,p)
                solid(stone)
                c.drawOval(-r,horizon-42f,r,horizon+42f,p)
            }
            KINETIC -> {
                c.rotate(-9f+3*a)
                val radius = h*(.63f+.05f*sin(t*3))
                solid(ink)
                c.drawCircle(0f,0f,radius,p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 3f
                repeat(4) { i ->
                    val r = radius+10+i*10
                    c.drawArc(-r,-r,r,r,t*65+i*15f,115f,false,p)
                }
            }
        }
        c.restore()
        // Fade set pieces under the header and closing copy instead of painting a bar.
        solid(paper)
        val clear = paper and 0xffffff
        p.shader = LinearGradient(0f,0f,0f,height,intArrayOf(paper,paper,clear,clear,paper,paper),
            if(square) floatArrayOf(0f,.18f,.31f,.68f,.82f,1f)
            else floatArrayOf(0f,.225f,.39f,.55f,.705f,1f),Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,720f,height,p)
    }

    fun overscan(c: Canvas,t: Float) {
        val x = 485f + 84f*sin(t*.4f)
        glow(c,x,1320f,620f,220f,accent,if(light)42 else 75)
        solid(accent,if(light) 54 else 75)
        p.style = Paint.Style.STROKE
        p.strokeWidth = if(style==SPORT || style==KINETIC) 9f else 1.5f
        for(i in 0..4) {
            if(style==SPORT || style==KINETIC) c.drawLine(-10f,1320f+i*19,740f,1130f+i*19,p)
            else c.drawOval(x-550f-i*16,1160f+i*12,x+470f+i*24,1700f+i*21,p)
        }
    }

    fun grounding(c: Canvas, box: RectF, lift: Float) {
        val x = box.centerX()
        val y = box.bottom
        val w = box.width()
        glow(c,x+w*.055f,y+4f,w*.61f,32f+lift,Color.BLACK,86)
        glow(c,x,y,w*.39f,10f+lift,Color.BLACK,125)
    }

    fun foreground(c: Canvas,t: Float,mid: Float) {
        when (style) {
            DEPTH -> sphere(c,727f-38*sin(t*.78f),mid+if(square) 124f else 214f,55f,0xffee8b50.toInt())
            FROSTED -> {
                val x = 686f+29f*cos(t)
                val y = mid+if(square) 128f else 230f
                solid(Color.WHITE)
                p.shader = RadialGradient(x-14,y-20,78f,intArrayOf(Color.WHITE,0x28ffffff,
                    0x88ffbfea.toInt(),Color.WHITE),null,Shader.TileMode.CLAMP)
                c.drawCircle(x,y,49f,p)
            }
            else -> Unit
        }
    }
}
