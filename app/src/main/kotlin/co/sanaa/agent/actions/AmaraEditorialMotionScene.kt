package co.sanaa.agent.actions

import android.graphics.*
import android.text.StaticLayout
import co.sanaa.agent.modules.AmaraAdSpec
import kotlin.math.*

/** Five distinct compositions: hook, identity, evidence, price, and response.
 * Catalogue images are contained in their entirety; typography only uses the bound brief. */
internal class AmaraEditorialMotionScene(private val ad: AmaraAdSpec, private val photos: List<Bitmap>) {
    private val brief = requireNotNull(ad.motion)
    private val service = ad.offeringType == "SERVICE"
    private val ink = Color.rgb(20, 22, 24)
    private val paper = Color.rgb(249, 245, 235)
    private val accent = if (service) Color.rgb(255, 99, 57) else Color.rgb(38, 83, 235)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val crops = photos.map(CataloguePhotoBounds::content)
    private val left = 48f
    private val right = 606f
    private val width = (right-left).toInt()
    private fun block(value: String, height: Int, size: Float, floor: Float = 32f, color: Int = ink) =
        if(value==ad.headline) CommercialTitle.fit(value,width,height,size,floor,color) else AdTextLayout.headline(value, width, height, size, floor, color)
    private val brand = block(ad.brand, 56, 26f, 18f)
    private val hook = block(brief.hook, 250, 76f, 42f)
    private val title = block(ad.headline, if(service) 400 else 210, if(service) 112f else 68f, 36f)
    private val heroWhite = block(ad.headline, 400, 112f, 36f, paper)
    private val responseWhite = block(brief.question, 210, 48f, 32f, paper)
    private val titleWhite = block(ad.headline, 260, 80f, 36f, paper)
    private val fact = block(brief.detail, 380, 94f, 40f, paper)
    private val price = block(ad.price, 250, 100f, 42f)
    private val question = block(brief.question, 330, 80f, 38f, paper)
    private val closingTitle = block(ad.headline, 140, 42f, 30f, paper)
    private val closingPrice = block(ad.price, 100, 38f, 28f, paper)
    private fun ease(t: Float): Float = 1f-(1f-t.coerceIn(0f,1f)).pow(3)
    private fun rect(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int, radius: Float = 0f) {
        paint.color=color;paint.alpha=255
        c.drawRoundRect(RectF(x,y,x+w,y+h),radius,radius,paint)
    }
    private fun text(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int) {
        paint.color=color;paint.alpha=255;paint.textSize=size
        paint.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        while(paint.measureText(value)>width && paint.textSize>20f) paint.textSize-=1f
        require(paint.measureText(value)<=width)
        c.drawText(value,x,y,paint)
    }
    private fun draw(c: Canvas, layout: StaticLayout, y: Float, x: Float = left, move: Float = 0f) =
        AdTextLayout.draw(c,layout,x+move,y)
    private fun header(c: Canvas, dark: Boolean, t: Float) {
        if(dark) text(c,ad.brand,left,102f,26f,paper) else draw(c,brand,80f)
        rect(c,left,132f,width.toFloat(),2f,if(dark) Color.rgb(74,75,77) else Color.rgb(207,205,198))
        rect(c,left,132f,width*(t/12f),3f,accent)
    }
    private fun image(c: Canvas, t: Float, box: RectF, index: Int = 0, entrance: Float = 1f) {
        if(service) return
        val n=index.coerceIn(0,photos.lastIndex);val crop=crops[n]
        // A moving frame creates depth without cropping, warping or synthesising the product.
        val drift=10f*sin(t*.85f); val scaleEntrance=.78f+.22f*ease(entrance)
        c.save();c.translate(0f,28f*(1f-ease(entrance)))
        rect(c,box.left+8f,box.top+14f,box.width(),box.height(),Color.rgb(219,216,208),24f)
        rect(c,box.left,box.top,box.width(),box.height(),Color.WHITE,24f)
        val usable=RectF(box).apply{inset(24f,24f)}
        val scale=min(usable.width()/crop.width(),usable.height()/crop.height())*scaleEntrance
        val w=crop.width()*scale;val h=crop.height()*scale
        paint.color=Color.WHITE;paint.alpha=255
        val dx=drift*(1f-scaleEntrance)*4f
        c.drawBitmap(photos[n],crop,RectF(usable.centerX()-w/2+dx,usable.centerY()-h/2,
            usable.centerX()+w/2+dx,usable.centerY()+h/2),paint)
        c.restore()
    }
    private fun kineticIdentity(c: Canvas, y: Float, local: Float) {
        val title=heroWhite
        // A travelling underline gives each wrapped line a turn in the visual hierarchy.
        // The complete service name stays readable, including the first frame.
        val current=(local/.55f).toInt().coerceAtMost(title.lineCount-1)
        val lineWidth=title.getLineWidth(current).coerceAtMost(width.toFloat())
        val lineBottom=y+title.getLineBottom(current)+5f
        rect(c,left,lineBottom,lineWidth*(.25f+.75f*ease((local% .55f)/.4f)),9f,accent)
        draw(c,title,y)
    }
    private fun geometry(c: Canvas, t: Float, dark: Boolean) {
        // Moving construction lines are graphic artwork, never implied portfolio evidence.
        paint.style=Paint.Style.STROKE;paint.strokeWidth=2f
        paint.color=if(dark) Color.rgb(67,68,70) else Color.rgb(219,215,205);paint.alpha=255
        val centre=PointF(478f+18f*sin(t*.6f),685f)
        for(i in 0..3) c.drawCircle(centre.x,centre.y,110f+i*72f+8f*sin(t*.7f),paint)
        c.drawLine(centre.x-320f,centre.y,centre.x+320f,centre.y,paint)
        c.drawLine(centre.x,centre.y-320f,centre.x,centre.y+320f,paint)
        paint.style=Paint.Style.FILL
    }
    fun draw(c: Canvas, seconds: Float) {
        require(photos.isNotEmpty())
        val t=seconds.coerceIn(0f,12f)
        val beat=when{t<1.7f->0;t<4.5f->1;t<7.5f->2;t<9.6f->3;else->4}
        val local=t-listOf(0f,1.7f,4.5f,7.5f,9.6f)[beat]
        val dark=beat==1 || beat==2 || beat==4
        c.drawColor(if(beat==1 && !service) accent else if(dark)ink else paper)
        if(service) geometry(c,t,dark)
        header(c,dark,t)
        when(beat) {
            0 -> {
                draw(c,hook,180f)
                val top=180f+hook.height+32f
                if(service) {
                    // The oversized service identity is already present in the opening shot.
                    rect(c,left-12f,top+14f,width+12f,title.height+18f,accent)
                    draw(c,title,top+18f,move=8f*(1f-ease(local/.6f)))
                    text(c,ad.price,left,1018f,34f,ink)
                } else {
                    image(c,t,RectF(left,max(420f,top),right,872f),entrance=local/.7f)
                    draw(c,title,905f)
                }
            }
            1 -> {
                if(service) {
                    kineticIdentity(c,210f,local)
                    val y=210f+title.height+42f
                    rect(c,left,y,width*ease(local/.65f),12f,accent)
                    // Price is a verifiable anchor when the catalogue supplies no concrete detail.
                    draw(c,responseWhite,max(780f,y+75f))
                } else {
                    draw(c,titleWhite,180f)
                    image(c,t,RectF(left,max(440f,180f+titleWhite.height+28f),right,1034f),
                        AmaraMotionScene.galleryIndex(t,photos.size),local/.6f)
                    rect(c,left-8f,440f,6f,180f,accent)
                }
            }
            2 -> {
                text(c,if(brief.detailSource=="price") (if(ad.price.startsWith("From ")) "THE STARTING POINT" else "THE PRICE") else "THE DETAIL",left,196f,22f,accent)
                draw(c,fact,235f,move=14f*(1f-ease(local/.55f)))
                val y=235f+fact.height+32f
                rect(c,left,y,width*ease(local/.8f),8f,accent)
                if(service) {
                    draw(c,titleWhite,max(735f,y+58f))
                } else {
                    image(c,t,RectF(left,max(680f,y+32f),right,1030f),
                        AmaraMotionScene.galleryIndex(t,photos.size),local/.5f)
                }
            }
            3 -> {
                draw(c,price,190f)
                val y=190f+price.height+44f
                if(service) {
                    rect(c,left,y,width.toFloat(),title.height+32f,accent,12f)
                    draw(c,title,y+16f)
                } else {
                    image(c,t,RectF(left,max(510f,y),right,904f),entrance=local/.5f)
                    draw(c,title,920f)
                }
            }
            4 -> {
                draw(c,question,195f,move=12f*(1f-ease(local/.5f)))
                draw(c,closingTitle,620f)
                draw(c,closingPrice,790f)
                rect(c,left,920f,width.toFloat(),84f,accent,14f)
                text(c,ad.whatsapp?.let { "WhatsApp  $it" } ?: "View details · Link in caption",left+18f,973f,28f,paper)
                text(c,"soko24.co",left,1060f,24f,paper)
            }
        }
        // A brief, non-flashing edge sweep joins hard editorial cuts; no text is obscured.
        if(local<.32f && beat>0) rect(c,0f,150f,8f*(1f-ease(local/.32f)),938f,accent)
    }
}
