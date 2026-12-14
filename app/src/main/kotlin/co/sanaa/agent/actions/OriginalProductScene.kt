package co.sanaa.agent.actions

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import co.sanaa.agent.modules.*
import co.sanaa.agent.modules.ProductAdTemplate.*
import kotlin.math.*

/** Authored compositions, shared by native previews, still exports and the film encoder.
 * Only catalogue pixels enter the hero/detail windows; no inferred product surfaces. */
internal class OriginalProductScene(
    private val ad: AmaraAdSpec, photos: List<Bitmap>,
    private val style: ProductAdTemplate, private val square: Boolean
) {
    private val brief = ProductBrief(ad)
    private val shots = ProductPhotography.studio(photos, ad.gallery, ad.offeringType == "SERVICE")
    val gallerySize get() = shots.size
    private val video = ad.format == "video"
    private val h = if(square) 720f else 1280f
    private val shorts = brief.shorts || ad.studio?.optString("channel") in setOf("tiktok", "youtube")
    private val left = if(square) 36f else 50f
    private val right = if(square) 684f else if(shorts) 600f else 666f
    private val top = if(square) 28f else 102f
    private val bottom = if(square) 688f else if(shorts) 1040f else 1090f
    private val width = right-left
    private val paper = Color.parseColor(if(style==HALO) "#211C38" else "#FAF7F0")
    private val ink = Color.parseColor(if(style==HALO) "#FFF9ED" else "#202B26")
    private val accent = Color.parseColor(when(style) { PURE -> "#345D49"; HALO -> "#FFD495"; else -> "#B93C27" })
    private val onAccent = if(style==HALO) Color.parseColor("#211C38") else Color.WHITE
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val headingWidth = if(style==PURE) width*.88f else width
    internal val title: StaticLayout = CommercialTitle.fit(ad.headline,headingWidth.toInt(),
        if(square) 106 else 168,if(square) 56f else 82f,if(square) 25f else 30f,ink,
        if(style==HALO) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
    private val titleY = top+if(square) 35f else 48f
    private val titleX = if(style==HALO) left+(width-headingWidth)/2 else left
    private val ctaTop = bottom-if(square) 55f else 68f
    private val priceTop = ctaTop-if(square) 68f else 102f
    internal val image = RectF(
        when(style) { PURE -> left+width*.16f; HALO -> left+8; else -> left+width*.04f },
        titleY+title.height+if(square) 18 else 28,
        when(style) { PURE -> right; HALO -> right-8; else -> right-width*.09f },
        priceTop-if(square) 12 else 18)
    private val phone = ad.whatsapp?.takeIf { brief.phone && !brief.shorts && AmaraAdSpec.phone(it)==it }
    internal val action = when {
        brief.shorts -> "Search Soko 24"
        phone != null -> "WhatsApp $phone"
        brief.link -> "Shop on soko24.co"
        else -> error("Provide a public ordering route")
    }
    // A configured promotion has already passed listing, dates and price checks in AdStudioPolicy.
    // No badge, invented saving, urgency or implied discount is added by this retail layout.
    internal val price = if(brief.price) ad.price else ""
    init {
        require(style.originalRelease)
        require(image.height()>180f && title.lineCount<=2)
        require(!CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank { ad.headline },ad.gallery))
        require(StudioLight.contrast(ink,paper)>=4.5 && StudioLight.contrast(onAccent,accent)>=4.5)
    }
    private fun fill(colour:Int, alpha:Int=255) {
        p.shader=null; p.style=Paint.Style.FILL; p.color=colour; p.alpha=alpha
    }
    private fun label(c:Canvas,text:String,x:Float,y:Float,area:Float,size:Float,colour:Int,alpha:Float=1f) {
        if(text.isBlank() || alpha<=0f) return
        fill(colour,(255*alpha).toInt())
        p.typeface=Typeface.create("sans-serif",Typeface.BOLD)
        p.textSize=size
        while(p.measureText(text)>area && p.textSize>16f) p.textSize-=1f
        require(p.measureText(text)<=area) { "Catalogue label exceeds its readable width" }
        c.drawText(text,x,y-p.fontMetrics.ascent,p)
    }
    private fun backdrop(c:Canvas,t:Float) {
        c.drawColor(paper)
        when(style) {
            PURE -> {
                fill(accent)
                c.drawRoundRect(left, image.centerY()-23, left+5, image.centerY()+23,2f,2f,p)
            }
            HALO -> {
                val settle=1f-StudioFilm.smooth(t/2.5f)
                c.save(); c.clipRect(0f,image.top-12,720f,image.bottom+8)
                val radius=image.width()*.57f
                val cy=image.centerY()+image.height()*.18f
                for((i,colour) in listOf("#A85258","#E18C67","#FFD495").withIndex()) {
                    fill(Color.parseColor(colour))
                    p.style=Paint.Style.STROKE; p.strokeWidth=if(square) 31f else 43f
                    val r=radius-i*(if(square)38f else 50f)
                    c.drawArc(RectF(image.centerX()-r,cy-r,image.centerX()+r,cy+r),
                        155f+settle*18,230f,false,p)
                }
                c.restore()
            }
            DIAGONAL -> {
                c.save(); c.clipRect(0f,image.top-8,720f,image.bottom+8)
                fill(Color.parseColor("#E8B94A"))
                c.drawPath(Path().apply {
                    moveTo(0f,image.top+image.height()*.55f); lineTo(720f,image.top+image.height()*.1f)
                    lineTo(720f,image.bottom); lineTo(0f,image.bottom); close()
                },p)
                fill(accent)
                c.drawPath(Path().apply {
                    moveTo(0f,image.bottom-34); lineTo(720f,image.top+image.height()*.64f)
                    lineTo(720f,image.top+image.height()*.64f+9); lineTo(0f,image.bottom-25); close()
                },p)
                c.restore()
            }
            else -> error("Not an original composition")
        }
    }
    internal fun heroRect(index:Int=0):RectF {
        val src=shots[index].bounds
        val scale=min(image.width()/src.width(),image.height()/src.height())*(if(style==PURE) .92f else .96f)
        val w=src.width()*scale; val high=src.height()*scale
        val x=if(style==PURE) image.right-w/2 else image.centerX()
        return RectF(x-w/2,image.bottom-high,x+w/2,image.bottom)
    }
    private fun photo(c:Canvas,index:Int,t:Float,arrival:Float) {
        val shot=shots[index]
        val target=heroRect(index)
        val beat=StudioFilm.beat(t,shots.size)
        val focus=if(video) StudioFilm.focus(t,shots.size,beat.progress) else 0f
        // The zoom never exceeds measured source resolution. It reveals genuine pixels.
        val zoom=1f+focus*(min(shot.detailScale,if(shot.isolated)1.55f else 1.22f)-1f).coerceAtLeast(0f)
        c.save(); c.clipRect(image.left,image.top,image.right,image.bottom+7f)
        val entrance=1-arrival
        c.translate(if(style==DIAGONAL) -60*entrance else 0f,if(style==PURE) 12*entrance else 28*entrance)
        if(shot.isolated && focus<.3f) {
            fill(Color.BLACK,(30*(1-focus/.3f)).toInt())
            c.drawOval(target.left+target.width()*.04f,target.bottom-8,
                target.right-target.width()*.04f,target.bottom+6,p)
        }
        c.scale(zoom,zoom,target.centerX(),target.centerY()+target.height()*.08f)
        fill(Color.WHITE,(255*arrival).toInt())
        if(!shot.isolated) {
            c.clipPath(Path().apply { addRoundRect(target,12f,12f,Path.Direction.CW) })
        }
        c.drawBitmap(shot.bitmap,shot.bounds,target,p)
        c.restore()
    }
    fun draw(c:Canvas,seconds:Float) {
        val t=if(video) seconds.coerceIn(0f,30f) else 30f
        backdrop(c,t)
        val beat=StudioFilm.beat(t,shots.size)
        // A single real view at every instant; no morphing or combined product silhouettes.
        val index=if(!video) 0 else if(beat.mix<.5f) beat.outgoing else beat.incoming
        photo(c,index,t,if(video) StudioFilm.smooth(t/1.1f) else 1f)
        label(c,ad.brand,left,top,width,if(square)20f else 25f,ink)
        AdTextLayout.draw(c,title,titleX,titleY)
        val sale=if(video) StudioFilm.smooth((t-23.4f)/.8f) else 1f
        label(c,price,left,priceTop,width,if(square)44f else 62f,ink,sale)
        val respond=if(video) StudioFilm.smooth((t-25.3f)/.7f) else 1f
        if(respond>0f) {
            fill(accent,(255*respond).toInt())
            c.drawRoundRect(left,ctaTop,right,bottom,if(style==DIAGONAL)4f else 12f,if(style==DIAGONAL)4f else 12f,p)
            label(c,action,left+20,ctaTop+if(square)14 else 19,width-40,if(square)23f else 28f,onAccent,respond)
        }
    }
}
