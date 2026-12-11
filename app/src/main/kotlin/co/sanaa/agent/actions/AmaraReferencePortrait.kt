package co.sanaa.agent.actions

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import co.sanaa.agent.modules.AdStudioPolicy
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.CatalogueVisualReview
import java.util.Locale
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** September art direction: restrained supporting type, a framed photograph and a clear sales panel.
 * Drawn in the same 720×1280 coordinate system as the production video encoder. */
internal class AmaraReferencePortrait(private val ad:AmaraAdSpec,private val photos:List<Bitmap>) {
    private val palette=AdTemplatePalette.forTemplate(ad.template)
    private val ink=palette.ink
    private val paper=palette.paper
    private val green=palette.accent
    private val dark=ad.background.mod(3)==1
    private val fg=if(dark)paper else ink
    private val framedPhoto = ad.studio?.optBoolean(AdStudioPolicy.PHOTO_STAGE) == true
    private val stageColors = if (framedPhoto) photos.map { CataloguePhotoBounds.lightStageColor(it) ?: paper }
        else emptyList()
    private val stageRadius = when (ad.template) {
        "showcase" -> 34f
        "poster" -> 14f
        else -> 22f
    }
    private val whiteGallery=photos.isNotEmpty() && photos.all(CataloguePhotoBounds::whiteBackdrop)
    private val bg=if(dark)ink else if(whiteGallery)Color.WHITE else paper
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val left=54f
    private val right=598f
    private val width=544
    private val video=ad.format=="video"
    private val design=ad.motion?.design
    private val treatment=when(design) {
        "spotlight"->"showcase"
        "gallery"->"editorial"
        "split"->"poster"
        else->ad.template
    }
    private val imageAllowed=photos.isNotEmpty() && ad.motion?.direction!="kinetic" &&
        !CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank { ad.headline },ad.gallery)
    private val crops=photos.map { if(framedPhoto) CataloguePhotoBounds.whatsAppContent(it) else CataloguePhotoBounds.content(it) }
    private val parts=ad.headline.split(Regex("\\s+-\\s+"))
    private val separated=parts.size>1 && parts.first().length<=32 && parts.drop(1).joinToString(" · ").length<=70
    private val headline=if(separated)parts.first() else ad.headline
    private val variant=if(separated)parts.drop(1).joinToString(" · ") else null
    private val title=type(headline,64f,32f,190,fg,heavy=true,
        maxLines=if(headline.split(Regex("\\s+")).size in 2..3)2 else Int.MAX_VALUE)
    private val attention=ad.attentionHook.takeIf { it.isNotBlank() }?.let {
        type(if(video)ad.motion?.hook ?: it else it,if(video)54f else 28f,if(video)30f else 22f,if(video)150 else 72,fg,heavy=video)
    }
    private val variantType=variant?.let{type(it,24f,20f,62,fg)}
    private val brand=type(ad.brand.uppercase(Locale.ROOT),21f,18f,50,if(dark)green else fg,light=true)
    private val price=type(co.sanaa.agent.modules.AdPriceDisplay.format(ad.price),45f,28f,62,fg,heavy=true)
    private val panelColor=if(dark && ad.whatsapp!=null)green else if(dark)paper else Color.rgb(12,28,31)
    private val panelInk=if(dark)ink else paper
    private val contact=type(ad.whatsapp ?: if(ad.youtubeLinkFree) "Search Soko 24" else "soko24.co →",39f,26f,56,panelInk,heavy=true,available=500)
    private val destination=type(if(!co.sanaa.agent.modules.AdStudioPolicy.visible(ad,"showLink")) ad.brand else if(ad.youtubeLinkFree) ad.brand else if(ad.whatsapp!=null) "Explore ${ad.brand} on soko24.co" else ad.brand,
        21f,18f,60,fg,light=true)
    private val question=type(ad.motion?.takeIf{it.detailSource=="description"}?.detail
        ?: ad.motion?.question ?: if(ad.offeringType=="SERVICE")"Tell us what you need." else "Let’s talk about your order.",
        48f,28f,210,fg,light=true)
    private val galleryDetail = ad.motion?.takeIf {
        video && imageAllowed && it.design=="gallery" && it.detailSource=="description" &&
            co.sanaa.agent.modules.AdStudioPolicy.visible(ad,"showDescription")
    }?.let { type(it.detail,27f,18f,95,fg) }
    private fun type(value:String,max:Float,min:Float,height:Int,color:Int,heavy:Boolean=false,
        light:Boolean=false,available:Int=width,maxLines:Int=Int.MAX_VALUE):StaticLayout {
        val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color=color
            typeface=Typeface.create(when {heavy->"sans-serif-black";light->"sans-serif-light";else->"sans-serif"},Typeface.NORMAL)
            letterSpacing=if(heavy)-.018f else 0f
        }
        fun layout(size:Float):StaticLayout {
            paint.textSize=size
            return StaticLayout.Builder.obtain(value,0,value.length,paint,available).setIncludePad(false)
                .setLineSpacing(2f,1.03f).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()
        }
        var size=max;var block=layout(size)
        while((block.height>height || block.lineCount>maxLines) && size>min){size-=1;block=layout(size)}
        require(block.height<=height && block.lineCount<=maxLines){"Portrait copy exceeds its readable area"}
        return block
    }
    private fun draw(c:Canvas,block:StaticLayout,y:Float,x:Float=left)=AdTextLayout.draw(c,block,x,y)
    private fun fill(color:Int,alpha:Int=255) { p.shader=null;p.style=Paint.Style.FILL;p.color=color;p.alpha=alpha }
    private fun ease(value:Float)=1f-(1f-value.coerceIn(0f,1f)).pow(3)
    private fun mix(a:Float,b:Float,t:Float)=a+(b-a)*t
    private fun background(c:Canvas,t:Float) {
        c.drawColor(bg)
        fill(if(dark) Color.argb(36,255,255,255) else palette.tint, if(dark) 28 else 255)
        val drift=if(video)22f*sin(t*.55f)*(1f-ease((t-9f)/1f)) else 0f
        when(treatment) {
            "showcase"->{c.drawCircle(656f,146f+drift,245f,p);c.drawRoundRect(RectF(-235f,250f,322f,982f),270f,270f,p)}
            "poster"->{
                val sash=Path().apply {
                    moveTo(510f+drift,0f); lineTo(720f,0f); lineTo(720f,1280f)
                    lineTo(100f+drift,1280f); close()
                }
                c.drawPath(sash,p)
            }
            "editorial"->{
                c.drawRect(0f,0f,18f,1280f,p)
                c.drawRect(left,105f,right,108f,p)
            }
            else->c.drawCircle(655f,143f+drift,235f,p)
        }
        if(design=="orbit") {
            p.style=Paint.Style.STROKE;p.strokeWidth=1f;p.alpha=if(dark)90 else 140
            c.drawCircle(655f,143f+drift,252f,p);p.style=Paint.Style.FILL;p.alpha=255
            if(video) {
                fill(green,100);p.style=Paint.Style.STROKE;p.strokeWidth=3f
                c.drawArc(RectF(375f,-137f+drift,935f,423f+drift),t*24f,85f,false,p)
                p.style=Paint.Style.FILL
            }
        }
    }
    private fun picture(c:Canvas,box:RectF,t:Float,closing:Float) {
        val entrance=if(video)ease(t/.85f) else 1f
        c.save()
        if (video) {
            c.translate(0f,10f*(1f-entrance))
            if(framedPhoto) c.rotate(-1.4f*(1f-ease(t/.62f)),box.centerX(),box.centerY())
        }
        val area=RectF(box).apply { inset(if (framedPhoto) 16f else 4f, if (framedPhoto) 16f else 4f) }
        if (whiteGallery && !framedPhoto) {
            fill(Color.WHITE)
            c.drawRoundRect(box,16f,16f,p)
        }
        val index=if(!video || photos.size==1)0 else (t.coerceIn(0f,8.99f)/(9f/photos.size)).toInt().coerceAtMost(photos.lastIndex)
        fun photo(i:Int,alpha:Int) {
            stageColors.getOrNull(i)?.let { surface ->
                fill(ink, 20 * alpha / 255)
                c.drawRoundRect(RectF(box).apply { offset(0f, 6f) }, stageRadius, stageRadius, p)
                fill(surface, alpha)
                c.drawRoundRect(box, stageRadius, stageRadius, p)
                fill(ink, 100 * alpha / 255)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2f
                c.drawRoundRect(box, stageRadius, stageRadius, p)
            }
            val crop=crops[i]
            val scale=min(area.width()/crop.width(),area.height()/crop.height())*
                if(video) .97f+.03f*maxOf(closing,ease(t/8f)) else 1f
            val w=crop.width()*scale;val h=crop.height()*scale
            fill(Color.WHITE,alpha)
            c.drawBitmap(photos[i],crop,RectF(area.centerX()-w/2,area.centerY()-h/2,
                area.centerX()+w/2,area.centerY()+h/2),p)
        }
        // Crossfade genuine gallery images in place; the frame, headline and CTA remain stable.
        val local=if(photos.size>1)t-index*(9f/photos.size) else 1f
        if(video && index>0 && local<.35f) {
            val blend=(255*ease(local/.35f)).toInt()
            photo(index-1,255-blend)
            photo(index,blend)
        } else photo(index,255)
        p.alpha=255;c.restore()
    }
    fun draw(c:Canvas,seconds:Float) {
        if (video && ad.motion?.version == co.sanaa.agent.modules.AmaraMotionPlan.CONVERSION_VERSION && seconds >= 12f) {
            SokoSignatureMotion.draw(c, seconds - 12f,
                showLink = !ad.youtubeLinkFree && co.sanaa.agent.modules.AdStudioPolicy.visible(ad, "showLink"))
            return
        }
        val t=seconds.coerceIn(0f,12f)
        val closing=if(video)ease((t-9f)/1f) else 0f
        background(c,t)
        draw(c,brand,134f)
        // The opening beat earns attention before the offer is explained. Product
        // photography, price and enquiry route stay present throughout the video.
        val openingBeat=video && attention!=null && t<1.8f
        if(attention!=null && openingBeat)draw(c,attention,182f)
        val titleTop=182f
        if(!openingBeat)draw(c,title,titleTop)
        val titleEnd=if(openingBeat)182f+attention!!.height else titleTop+title.height
        variantType?.let{draw(c,it,titleEnd+13f)}
        var copyEnd=titleEnd+(variantType?.let{it.height+13f} ?: 0f)
        if(!video && attention!=null) {
            draw(c,attention,copyEnd+14f)
            copyEnd+=attention.height+14f
        }
        val normalTop=maxOf(if(treatment=="showcase")290f else 322f,copyEnd+34f)
        val closingInset = if (framedPhoto) 0f else 110f
        val closingBottom = if (framedPhoto) 805f
            else maxOf(normalTop + 245f, 625f)
        val box=RectF(mix(left,left+closingInset,closing),normalTop,
            mix(right,right-closingInset,closing),mix(805f,closingBottom,closing))
        if(imageAllowed) picture(c,box,t,closing)
        else {
            draw(c,question,maxOf(copyEnd+85f,460f))
            fill(green);c.drawRoundRect(RectF(left,690f,left+70f,694f),2f,2f,p)
        }
        val closingPriceTop=maxOf(680f,box.bottom+32f)
        val priceTop=mix(864f,closingPriceTop,closing)
        if(co.sanaa.agent.modules.AdStudioPolicy.visible(ad,"showPrice")) draw(c,price,priceTop)
        val ctaTop=mix(944f,closingPriceTop+84f,closing)
        fill(panelColor);c.drawRoundRect(RectF(left,ctaTop,right,ctaTop+120f),25f,25f,p)
        val label=type(if(ad.whatsapp!=null) "LET’S TALK ON WHATSAPP" else "SHOP / EXPLORE THE DETAILS",
            19f,19f,30,panelInk,light=true,available=500)
        draw(c,label,ctaTop+21f,left+22f)
        draw(c,contact,ctaTop+57f,left+22f)
        if(video && t in 9.3f..10.5f) {
            c.save();c.clipRoundRectCompat(RectF(left,ctaTop,right,ctaTop+120f),25f)
            val sweep=left-180f+(t-9.3f)/1.2f*(width+360f)
            p.shader=LinearGradient(sweep,0f,sweep+160f,0f,intArrayOf(Color.TRANSPARENT,
                Color.argb(36,255,255,255),Color.TRANSPARENT),null,Shader.TileMode.CLAMP)
            c.drawRect(left,ctaTop,right,ctaTop+120f,p);p.shader=null;c.restore()
        }
        if(closing<.99f) {
            c.saveLayerAlpha(null,(255*(1-closing)).toInt())
            if (galleryDetail!=null && t in 2.5f..8.5f) {
                draw(c,galleryDetail,1090f)
            } else {
                draw(c,destination,1100f)
                fill(green);c.drawRoundRect(RectF(left,1165f,left+55f,1169f),2f,2f,p)
            }
            c.restore()
        }
        if(closing>0f) {
            c.saveLayerAlpha(null,(255*closing).toInt())
            val signatureTop=maxOf(995f,ctaTop+153f)
            val reveal=ease((t-9.35f)/1.15f)
            c.save()
            c.translate(0f,30f*(1f-reveal))
            c.rotate(-10f*(1f-reveal),left+80f,signatureTop+30f)
            c.scale(.65f+.35f*reveal,.65f+.35f*reveal,left+80f,signatureTop+30f)
            fill(Color.rgb(65,185,153));c.drawRoundRect(RectF(left,signatureTop,left+159f,signatureTop+59f),14f,14f,p)
            draw(c,type("soko24",36f,36f,48,ink,heavy=true),signatureTop+9f,left+17f)
            c.restore()
            c.save();c.translate(32f*(1f-reveal),0f)
            draw(c,type("Find it. Make it yours.",21f,18f,54,fg,light=true,available=340),signatureTop+8f,left+181f)
            if(co.sanaa.agent.modules.AdStudioPolicy.visible(ad,"showLink")) draw(c,type(if(ad.youtubeLinkFree) "Search Soko 24" else "soko24.co",19f,19f,26,if(dark)green else ink,available=340),signatureTop+34f,left+181f)
            c.restore()
            c.restore()
        }
    }
    private fun Canvas.clipRoundRectCompat(rect:RectF,radius:Float) {
        clipPath(Path().apply { addRoundRect(rect,radius,radius,Path.Direction.CW) })
    }
}
