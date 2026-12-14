package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.*
import co.sanaa.agent.modules.ProductAdTemplate.*
import kotlin.math.*

/** A single audited composition for the Studio preview, poster and video.
 * No generated product sides, image stretching or text over uncontrolled pixels. */
internal class StudioCampaign(
    private val ad: AmaraAdSpec,
    photos: List<Bitmap>,
    private val style: ProductAdTemplate,
    private val square: Boolean
) {
    private val service = ad.offeringType=="SERVICE"
    private val video = !square && ad.format=="video"
    private val photosInOrder = ProductPhotography.studio(photos,ad.gallery,service)
    // Keep an approved primary where possible. If it would leave most of the
    // photo area empty, use a fuller view of the same item from this gallery.
    private val shots = photosInOrder.let { views ->
        fun fill(shot:ProductPhotography):Float {
            val r=shot.bounds.width().toFloat()/shot.bounds.height()/(if(square) 1.22f else .97f)
            return min(r,1f/r)
        }
        val best=views.maxBy(::fill)
        if (fill(views.first())<.50f && fill(best)>.65f)
            listOf(best)+views.filterNot { it===best } else views
    }
    private val light = StudioLight(style,square,ProductBrief(ad).theme,shots.first().colour,!shots.first().isolated)
    internal val layout = StudioLayout(ad,style,square,light)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shaderMatrix = Matrix()
    private val shaders = shots.map { BitmapShader(it.bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP) }
    private val stage = layout.image
    private val lively = style==SPORT || style==KINETIC
    private val orbit = style==ORBIT
    private fun ease(x:Float): Float = x.coerceIn(0f,1f).let {it*it*(3-2*it)}
    private fun arrive(x:Float) = 1f-(1-x.coerceIn(0f,1f)).pow(4)
    private val gutter = if(square) 0f else 5f
    private val width = stage.width()-2*gutter
    private val height = stage.height()-2*gutter
    private val centre = stage.centerX()
    internal val hero: RectF = fit(shots.first())
    private fun fit(shot: ProductPhotography): RectF {
        val src=shot.bounds
        val scale = min(width/src.width(),height/src.height())
        val halfW=src.width()*scale/2
        val halfH=src.height()*scale/2
        return RectF(centre-halfW,stage.centerY()-halfH,centre+halfW,stage.centerY()+halfH)
    }
    init {
        require(!CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank { ad.headline },ad.gallery)) {
            "The reviewed photograph conflicts with this offering. Add a matching photograph."
        }
        for (shot in shots) {
            val rect=fit(shot)
            val fraction=rect.width()*rect.height()/(width*height)
            val scaleX=rect.width()/shot.bounds.width()
            val scaleY=rect.height()/shot.bounds.height()
            require(abs(scaleX-scaleY)<.001f && max(rect.width()/width,rect.height()/height)>=.98f && fraction>=.30f) {
                "This photograph cannot fill the product area without distortion."
            }
        }
    }
    private fun photo(c: Canvas,index: Int,seconds: Float,alpha: Float,phase: Float) {
        if(alpha<=0f) return
        val shot=shots[index]
        val src=shot.bounds
        val base=fit(shot)
        val t=seconds
        val s=if(video) 1f-arrive(t/1.82f) else 0f
        val close=if(video) ease((t-10.48f)/.8f) else 1f
        val drift=if(video) sin(t*.99f)*(1-close) else 0f
        val macro=if(video) ease((t-4.78f)/1.17f)*(1-ease((t-7.5f)/.94f)) else 0f
        val ceiling=when {
            service && shots.size>1 -> 1f
            service -> 1.13f
            shot.isolated -> if(orbit) 1.63f else 1.47f
            else -> 1.26f
        }
        val zoom=1f+macro*(min(shot.detailScale,ceiling)-1f)
        val shift = if (lively) .18f else .06f
        val approach=1f-(if(lively) .23f else if(orbit) .19f else .12f)*s-.025f*abs(drift)-abs(phase)*shift
        val w=base.width()*approach
        val h=base.height()*approach
        val slide=phase*(if(lively) 115f else if(orbit) 54f else 24f)
        val x=centre+slide+drift*(if(orbit)7f else 3f)
        val y=base.centerY()+4*drift+if(square)0f else s*21f
        val rect=RectF(x-w/2,y-h/2,x+w/2,y+h/2)
        val opacity=(255*alpha).roundToInt()
        val pan=macro*sin((t-6.43f)*1.12f)
        paint.color=Color.WHITE
        paint.alpha=opacity
        paint.style=Paint.Style.FILL
        paint.shader=null
        c.save()
        if (!shot.isolated) {
            // Zoom inside a stationary frame only for the detail beat. Return
            // to the full photograph for the hero, price and order scenes.
            val radius=min(36f,min(w,h)*(if(service) .063f else .07f))
            light.rim(c,rect,radius,opacity,t)
            val factor=w/src.width()*zoom
            shaderMatrix.setScale(factor,factor)
            shaderMatrix.postTranslate(rect.left-factor*src.left-(zoom-1f)*w*(.5f+.31f*pan),
                rect.top-factor*src.top-(zoom-1f)*h*.47f)
            paint.shader=shaders[index].also { it.setLocalMatrix(shaderMatrix) }
            c.drawRoundRect(rect,radius,radius,paint)
            paint.shader=null
        } else {
            if(macro<.35f) light.baseShadow(c,rect,(opacity*(1-macro/.35f)).toInt())
            val tilt = when(style) {
                ORBIT -> -6*s+1.6f*drift
                PRISM -> 3*s+1.15f*drift
                SPORT,KINETIC -> -10*s+1.7f*drift
                else -> 0f
            }
            c.rotate(tilt,x,y)
            c.translate(pan*w*.103f,0f)
            c.scale(zoom,zoom,x,y)
            // A short exposure trail only on fast entrance and angle moves.
            val speed=abs(phase)*.82f+s*.4f
            if (speed>.06f) {
                val direction=if(phase<0f) -1 else 1
                for (i in 3 downTo 1) {
                    c.save()
                    c.translate(speed*i*11f*direction, speed*i*3f)
                    paint.alpha=(opacity*speed*(4-i)*.15f).roundToInt()
                    c.drawBitmap(shot.bitmap,src,rect,paint)
                    c.restore()
                }
                paint.alpha=opacity
            }
            c.drawBitmap(shot.bitmap,src,rect,paint)
        }
        c.restore()
    }
    fun draw(c: Canvas,seconds: Float) {
        val t=if(video) seconds.coerceIn(0f,15f) else 0f
        val clock=if(video) min(t,11f) else 0f
        light.backdrop(c,stage,clock)
        val productAngle=if(shots.size>2) 1 else 0
        val (from,to,change)=when {
            !video -> Triple(0,0,1f)
            t<7.7f -> Triple(0,productAngle,ease((t-4.96f)/.58f))
            t<10.65f -> Triple(productAngle,shots.lastIndex,ease((t-7.77f)/.63f))
            else -> Triple(shots.lastIndex,0,ease((t-10.65f)/.62f))
        }
        c.save()
        val heroClip=RectF(stage).apply { inset(-13f,-8f) }
        if(from!=to && change>0f && change<1f) {
            // Wipe through a single plane, with no doubled image at mid-transition.
            val seam=heroClip.right-heroClip.width()*change
            c.save()
            c.clipRect(0f,heroClip.top,seam,heroClip.bottom)
            photo(c,from,t,1f,-change*.4f)
            c.restore()
            c.clipRect(seam,heroClip.top,720f,heroClip.bottom)
            photo(c,to,t,1f,(1-change)*.4f)
        } else {
            c.clipRect(0f,heroClip.top,720f,heroClip.bottom)
            photo(c,if(change>=1f)to else from,t,1f,0f)
        }
        c.restore()
        if (from!=to && change>0f && change<1f) {
            val seam=heroClip.right-heroClip.width()*change
            val band=if(orbit) 52f else 77f
            paint.alpha=(sin(change*PI)*190).toInt()
            val colour=if(orbit)light.accent else Color.WHITE
            paint.shader=LinearGradient(seam-band,0f,seam+band,0f,intArrayOf(colour and 0xffffff,
                colour,colour and 0xffffff),floatArrayOf(0f,.5f,1f),Shader.TileMode.CLAMP)
            c.drawRect(seam-band,stage.top,seam+band,stage.bottom,paint)
            paint.shader=null
        }
        // Ease the macro through the focal plane without a hard rectangular crop.
        if (video && shots[productAngle].isolated && t in 4.77f..8.48f) {
            val strength=ease((t-4.77f)/.46f)*(1-ease((t-7.91f)/.57f))
            val clear=light.paper and 0xffffff
            paint.alpha=(255*strength).toInt()
            paint.shader=LinearGradient(0f,heroClip.top,0f,heroClip.bottom,
                intArrayOf(light.paper,clear,clear,light.paper),floatArrayOf(0f,.105f,.89f,1f),Shader.TileMode.CLAMP)
            c.drawRect(0f,heroClip.top,720f,heroClip.bottom,paint)
            paint.shader=null
        }
        layout.header(c,if(video)arrive(t/.8f) else 1f)
        if(video && t<11f) {
            layout.details(c,ease((t-5f)/.46f)*(1-ease((t-7.48f)/.5f)))
        } else layout.sale(c,if(video)arrive((t-11)/.66f) else 1f,if(video)arrive((t-12.72f)/.53f) else 1f)
    }
}
