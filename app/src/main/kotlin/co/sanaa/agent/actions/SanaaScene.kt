package co.sanaa.agent.actions

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import co.sanaa.agent.modules.*
import kotlin.math.*

/** Additive Sanaa family. Old IDs never enter this renderer. Coordinates use the native 720 canvas. */
internal class SanaaScene(private val ad: AmaraAdSpec, private val photos: List<Bitmap>, private val square: Boolean) {
    private val customGoods = Regex("(?i)\\b(?:pens?|pencils?|notebooks?|business cards?|brochures?|flyers?|banners?|backdrops?|receipt books?|calendars?|mugs?|cups?|stamps?|chef coats?|t[ -]shirts?|polo shirts?|uniforms?|aprons?|overalls?|caps?|flasks?|clocks?|gift sets?|badges?|name tags?|signs?)\\b")
    // Custom goods are often catalogued as services. A logo-design cover cannot prove client work.
    private val service = ad.offeringType == "SERVICE" && !customGoods.containsMatchIn(ad.catalogueTitle.ifBlank {ad.headline})
    init { check(ad.youtubeLinkFree || ad.whatsapp!=null && AdStudioPolicy.visible(ad,"showPhone") || AdStudioPolicy.visible(ad,"showLink")) {
        "Add a public contact or shopping route before using this design"
    }
        require(service || !CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank {ad.headline},ad.gallery)) {
            "The catalogue photo conflicts with this offering; review its photograph before using this design"
        }
    }
    companion object {
        const val SECONDS = 8
        const val CLOSE_AT = 4f
        val INK = Color.rgb(9,45,84)
        val GREEN = Color.rgb(183,235,54)
        val PAPER = Color.rgb(242,241,233)
        val CREAM = Color.rgb(247,242,223)
        val WHITE = Color.WHITE
        fun previewTimes() = listOf(0f, 2.8f, 6f)
    }
    private val editorial = ad.template == "sanaa-editorial"
    private val annotation = ad.template == "sanaa-annotation"
    private val doctor = !service && SanaaPhotoEvidence.doctorFront(ad)
    private val goggles = !service && SanaaPhotoEvidence.gogglesFront(ad)
    private val gym = !service && SanaaPhotoEvidence.gymViews(ad)
    private val dark = when(ad.studio?.optString("theme")) {
        "light" -> false
        "dark" -> true
        "automatic" -> editorial
        else -> editorial || ad.background == 1
    }
    private val paper = if (annotation) CREAM else PAPER
    private val background = if (dark) INK else paper
    private val foreground = if (dark) WHITE else INK
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private fun publicText(value:String):String {
        val visible = if(AdStudioPolicy.visible(ad,"showPrice")) value else AdStudioPolicy.withoutPrices(value)
        return if(ad.youtubeLinkFree) co.sanaa.agent.core.shorts.YouTubeLinkPolicy.clean(visible,
            co.sanaa.agent.core.shorts.YouTubeLinkPolicy.Surface.TITLE) else visible
    }
    private val title = publicText(ad.catalogueTitle.ifBlank { ad.headline }).replace(Regex("\\s+"), " ").trim()
    private val campaign = publicText(SanaaPhotoEvidence.campaignHeadline(ad))
    private val fact = publicText(ad.studio?.optString("sanaa_fact").orEmpty()).takeIf {
        AdStudioPolicy.visible(ad,"showDescription") && it.isNotBlank() && identityWords(it)!=identityWords(title) }.orEmpty()
    private val blockCache = mutableMapOf<String, StaticLayout>()
    private val bounds = photos.map(CataloguePhotoBounds::content)
    private val primaryPhoto get() = if(gym && photos.size>1) 1 else 0
    private val portraitPrimary get() = bounds.getOrNull(primaryPhoto)?.let {it.height()>it.width()*1.15f} == true
    private val tallProduct get() = !service && !doctor && !goggles && portraitPrimary
    private val heroPhoto get() = if(gym && photos.size>1) 1 else if(editorial && !portraitPrimary && photos.size>1) 1 else 0
    private val serviceInvitation get() = if(title.contains("logo",true)) "Share your business name\nand preferred style."
        else ad.motion?.question.orEmpty().ifBlank {"Tell us what you need."}
    private fun identityWords(value:String) = Regex("[\\p{L}\\p{N}]+").findAll(value.lowercase()).map {it.value}
        .filter {it !in setOf("and","the","a")}.toList()

    private fun block(value: String, width: Float, height: Float, maximum: Float, minimum: Float,
                      color: Int = foreground, weight: String = "SemiBold", condensed: Boolean = false): StaticLayout {
        val key = listOf(value,width,height,maximum,minimum,color,weight,condensed).joinToString("|")
        return blockCache.getOrPut(key) {
            val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color=color;typeface=SanaaFonts.face(weight,condensed)
            }
            fun at(size: Float): StaticLayout {
                paint.textSize=size
                return StaticLayout.Builder.obtain(value,0,value.length,paint,width.toInt())
                    .setIncludePad(false).setLineSpacing(2f,1f).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()
            }
            var size=maximum;var result=at(size)
            val words=value.split(Regex("\\s+")).filter(String::isNotBlank)
            fun wordsFit() = words.all {paint.measureText(it)<=width+.01f}
            while((result.height>height || !wordsFit()) && size>minimum) {size-=1;result=at(size)}
            require(result.height<=height && wordsFit()) { "This name needs more room; shorten the artwork copy in the catalogue before using this template" }
            result
        }
    }
    private fun text(c:Canvas,value:String,x:Float,y:Float,width:Float,height:Float,size:Float,min:Float=18f,
                     color:Int=foreground,weight:String="SemiBold",condensed:Boolean=false) {
        if(value.isBlank()) return
        val b=block(value,width,height,size,min,color,weight,condensed)
        c.save();c.translate(x,y);b.draw(c);c.restore()
    }
    private fun publisher(c:Canvas,x:Float,y:Float,color:Int=foreground) {
        p.color=GREEN;p.style=Paint.Style.STROKE;p.strokeWidth=4f
        c.drawPath(Path().apply {moveTo(x,y);lineTo(x+12,y);lineTo(x+12,y+11)},p)
        p.style=Paint.Style.FILL
        text(c,"soko24 / sanaa",x+20,y-5,160f,23f,16f,14f,color,"Regular")
    }
    private fun brand(c:Canvas,y:Float) = text(c,ad.brand,38f,y,if(square)440f else 590f,38f,22f,18f)
    private fun line(c:Canvas,a:Float,b:Float,y:Float) {p.color=GREEN;p.strokeWidth=3f;p.style=Paint.Style.STROKE;c.drawLine(a,y,b,y,p);p.style=Paint.Style.FILL}
    private fun ease(value:Float):Float {val t=value.coerceIn(0f,1f);return 1f-(1-t).pow(3)}

    /** Returns the exact destination of the complete inspected source area. */
    private fun photo(c:Canvas,index:Int,area:RectF,reveal:Float=1f,detailWindow:Float?=null,context:Boolean=false):RectF {
        val i=index.coerceAtMost(photos.lastIndex)
        val source=when {
            goggles && i==0 && !context -> Rect(190,25,545,205)
            doctor && i==0 -> Rect(72,76,592,353)
            doctor && i==1 && SanaaPhotoEvidence.doctorContext(ad) -> Rect(60,45,625,450)
            else -> bounds[i]
        }
        val scale=minOf(area.width()/source.width(),area.height()/source.height())
        val w=source.width()*scale;val h=source.height()*scale
        val dst=RectF(area.centerX()-w/2,area.centerY()-h/2,area.centerX()+w/2,area.centerY()+h/2)
        c.save()
        if(reveal<1) c.clipRect(dst.left,dst.top,dst.left+dst.width()*reveal,dst.bottom)
        if(detailWindow!=null && doctor && i==0) {
            val target=RectF(dst.left+dst.width()*.22f,dst.top,dst.left+dst.width()*.56f,dst.bottom)
            val t=ease(detailWindow)
            c.clipRect(target.left+(dst.left-target.left)*t,target.top,
                target.right+(dst.right-target.right)*t,target.bottom)
        }
        if(doctor && i==0) {
            // This manual contour belongs only to the hashed, inspected front photograph.
            val points=listOf(72 to 144,156 to 144,180 to 93,204 to 78,330 to 76,370 to 87,410 to 78,507 to 79,
                531 to 95,552 to 130,572 to 159,591 to 200,582 to 259,565 to 302,544 to 338,515 to 352,
                410 to 352,374 to 341,337 to 351,238 to 350,200 to 342,177 to 322,156 to 285,79 to 285,73 to 273)
            c.translate(dst.left-source.left*scale,dst.top-source.top*scale);c.scale(scale,scale)
            val contour=Path().apply {points.forEachIndexed {n,v->if(n==0)moveTo(v.first.toFloat(),v.second.toFloat())else lineTo(v.first.toFloat(),v.second.toFloat())};close()}
            c.clipPath(contour);c.drawBitmap(photos[i],0f,0f,p)
        } else c.drawBitmap(photos[i],source,dst,p)
        c.restore();return dst
    }
    private fun mark(c:Canvas,dst:RectF,progress:Float) {
        if(!doctor || progress<=0) return
        val cx=dst.left+dst.width()*.413f;val cy=dst.top+dst.height()*.48f
        val rx=dst.width()*.16f;val ry=dst.height()*.43f
        val path=Path()
        for(i in 0..120) {
            val a=-1.05+2*PI*i/120;val wobble=1+.025*sin(3*a)+.014*cos(5*a)
            val x=(cx+cos(a)*rx*wobble).toFloat();val y=(cy+sin(a)*ry*wobble).toFloat()
            if(i==0)path.moveTo(x,y)else path.lineTo(x,y)
        }
        val drawn=Path();val measure=PathMeasure(path,false)
        measure.getSegment(0f,measure.length*progress.coerceAtMost(1f),drawn,true)
        p.color=GREEN;p.style=Paint.Style.STROKE;p.strokeCap=Paint.Cap.ROUND;p.strokeWidth=4f
        c.drawPath(drawn,p);p.style=Paint.Style.FILL
        if(progress>.9f) {
            val x=minOf(dst.right-151f,cx+rx+58);val y=dst.top+24f
            p.color=paper;c.drawRoundRect(x-7,y-4,x+150,y+29,3f,3f,p)
            text(c,"STETHOSCOPE",x,y,149f,30f,21f,19f,INK,"Regular")
            p.color=GREEN;p.style=Paint.Style.STROKE;p.strokeWidth=4f
            c.drawPath(Path().apply {moveTo(x+6,y+29);lineTo(x-23,y+42);lineTo(cx+rx*.85f,cy-ry*.25f)},p)
            p.style=Paint.Style.FILL
        }
    }
    private fun price(c:Canvas,y:Float,wide:Boolean=false) {
        if(!AdStudioPolicy.visible(ad,"showPrice") || ad.price.isBlank()) return
        val parts=AdPriceDisplay.parts(ad.price)
        val prefix=if(parts.qualifier.isBlank())0f else 60f
        if(prefix>0) text(c,parts.qualifier,38f,y+34,58f,28f,22f,18f,foreground,"Regular")
        text(c,parts.amount,38f+prefix,y,(if(wide)570f else 475f)-prefix,74f,if(wide)69f else 60f,28f)
        if(parts.unit.isNotBlank()) text(c,parts.unit,if(wide)610f else 528f,y+33,if(wide)72f else 154f,40f,20f,17f,foreground,"Regular")
        if(annotation && !doctor) line(c,40f,280f,y+73)
    }
    private fun order(c:Canvas,y:Float,compact:Boolean=false) {
        val route=when {
            ad.youtubeLinkFree -> "Search Soko24 · ${ad.brand}"
            ad.whatsapp!=null && AdStudioPolicy.visible(ad,"showPhone") -> "WhatsApp  ${phone(ad.whatsapp)}"
            AdStudioPolicy.visible(ad,"showLink") -> "Find ${ad.brand} on soko24.co"
            else -> error("Add a public contact or shopping route before using this design")
        }
        text(c,route,38f,y,if(compact)550f else 642f,if(compact)42f else 48f,if(compact)24f else 29f,18f)
    }
    private fun videoOffer(c:Canvas,column:Boolean=false) {
        if(column) {
            if(AdStudioPolicy.visible(ad,"showPrice") && ad.price.isNotBlank()) {
                val parts=AdPriceDisplay.parts(ad.price)
                val qualified=parts.qualifier.isNotBlank()
                if(qualified) text(c,parts.qualifier,38f,406f,170f,22f,18f,16f,foreground,"Regular")
                text(c,parts.amount,38f,if(qualified)432f else 410f,170f,if(qualified)39f else 55f,if(qualified)36f else 42f,24f)
                text(c,parts.unit,38f,if(qualified)474f else 465f,170f,22f,17f,15f)
            }
            if(ad.whatsapp!=null && AdStudioPolicy.visible(ad,"showPhone") && !ad.youtubeLinkFree) {
                val local=phone(ad.whatsapp).takeIf {it.startsWith("+256 ")}
                text(c,if(local!=null)"WhatsApp +256" else "WhatsApp",38f,492f,170f,23f,18f,16f)
                text(c,local?.removePrefix("+256 ") ?: phone(ad.whatsapp),38f,519f,170f,31f,if(local!=null)26f else 19f,15f)
            } else text(c,if(ad.youtubeLinkFree)"Search Soko24" else "Shop on soko24.co",38f,490f,170f,55f,22f,17f)
            return
        }
        if(AdStudioPolicy.visible(ad,"showPrice") && ad.price.isNotBlank()) {
            val parts=AdPriceDisplay.parts(ad.price)
            val prefix=if(parts.qualifier.isBlank())0f else 52f
            if(prefix>0) text(c,parts.qualifier,38f,503f,50f,24f,19f,17f,foreground,"Regular")
            text(c,parts.amount,38f+prefix,482f,350f-prefix,47f,50f,26f)
            text(c,parts.unit,38f,533f,350f,23f,17f,15f,foreground,"Regular")
        }
        if(ad.whatsapp!=null && AdStudioPolicy.visible(ad,"showPhone") && !ad.youtubeLinkFree) {
            text(c,"WhatsApp",397f,478f,190f,27f,19f,17f)
            text(c,phone(ad.whatsapp),397f,511f,195f,31f,22f,18f)
        } else text(c,if(ad.youtubeLinkFree)"Search Soko24" else "Shop on soko24.co",397f,489f,195f,55f,24f,18f)
    }
    private fun phone(value:String):String {
        val digits=value.removePrefix("+")
        return if(digits.length==12 && digits.startsWith("256")) "+256 ${digits.substring(3,6)} ${digits.substring(6,9)} ${digits.substring(9)}" else value
    }
    private fun still(c:Canvas) {
        c.drawColor(background)
        brand(c,if(square)29f else 194f)
        if(square) {
            if(tallProduct) {
                text(c,campaign,38f,86f,240f,if(campaign!=title)310f else 450f,if(annotation)68f else if(editorial)58f else 82f,28f,foreground,
                    if(annotation)"ExtraBold" else if(editorial)"Regular" else "SemiBold",!annotation && !editorial)
                photo(c,heroPhoto,RectF(285f,88f,720f,560f))
                if(campaign!=title)text(c,title,38f,420f,240f,115f,21f,18f,foreground,"Regular")
            } else if(editorial && !service) {
                text(c,campaign,38f,94f,225f,286f,58f,28f,foreground,"Regular")
                photo(c,heroPhoto,RectF(275f,170f,720f,518f))
                if(campaign!=title) text(c,title,39f,420f,225f,95f,21f,18f,foreground,"Regular")
            } else {
                text(c,campaign,38f,86f,644f,145f,if(annotation)70f else 82f,28f,foreground,
                    if(annotation)"ExtraBold" else "SemiBold",!annotation)
                if(!service) {
                    val identity=if(campaign!=title)block(title,644f,48f,22f,18f,foreground,"Regular") else null
                    val dst=photo(c,heroPhoto,RectF(26f,241f,694f,if(identity!=null)550f-identity.height else 560f))
                    if(annotation)mark(c,dst,1f)
                    if(identity!=null)text(c,title,38f,560f-identity.height,644f,48f,22f,18f,foreground,"Regular")
                } else text(c,fact.ifBlank {serviceInvitation},40f,278f,600f,240f,48f,26f,foreground,"Regular")
            }
            price(c,574f);line(c,38f,682f,650f);order(c,670f)
            publisher(c,518f,34f)
        } else {
            if(tallProduct) {
                text(c,campaign,38f,260f,225f,535f,if(annotation)68f else if(editorial)58f else 82f,28f,foreground,
                    if(annotation)"ExtraBold" else if(editorial)"Regular" else "SemiBold",!annotation && !editorial)
                photo(c,heroPhoto,RectF(282f,250f,720f,836f))
            } else {
                text(c,campaign,38f,260f,644f,185f,if(annotation)80f else 90f,30f,foreground,
                    if(annotation)"ExtraBold" else if(editorial)"Regular" else "SemiBold",!annotation && !editorial)
                if(!service) {
                    val area=if(editorial)RectF(170f,488f,720f,841f) else RectF(38f,476f,682f,836f)
                    val dst=photo(c,heroPhoto,area)
                    if(annotation)mark(c,dst,1f)
                } else text(c,fact.ifBlank {serviceInvitation},40f,492f,600f,290f,48f,26f,foreground,"Regular")
            }
            if(campaign!=title)text(c,title,40f,852f,630f,44f,27f,20f)
            price(c,914f);order(c,1004f);publisher(c,39f,1194f)
        }
    }
    fun draw(c:Canvas,seconds:Float) {
        require(photos.isNotEmpty()) { "A physical item needs an identifying photograph" }
        if(square || ad.format=="photo") {still(c);return}
        c.drawColor(INK)
        if(!dark) {p.color=paper;c.drawRect(0f,0f,720f,561f,p)}
        brand(c,126f)
        val close=seconds>=CLOSE_AT
        val identity=block(title,if(tallProduct)170f else 550f,if(tallProduct)224f else 72f,29f,18f)
        val identityY=if(tallProduct)176f else minOf(437f,474f-identity.height)
        val photoBottom=minOf(423f,identityY-12f)
        if(!service) {
            val second=photos.size>1 && seconds>=2.6f && seconds<CLOSE_AT
            val index=if(second)photos.indices.firstOrNull {it!=heroPhoto} ?: heroPhoto else heroPhoto
            val area=if(tallProduct)RectF(220f,158f,590f,658f) else RectF(38f,158f,574f,photoBottom)
            val dst=photo(c,index,area,
                reveal=if(editorial && !close) .72f+.28f*ease(seconds/1.6f) else 1f,
                detailWindow=if(!annotation && !editorial && !close && seconds<1.6f) ((seconds-.35f)/1.25f).coerceIn(0f,1f) else null,
                context=goggles && seconds>=2.6f && !close)
            if(annotation && index==0)mark(c,dst,if(close)1f else ease((seconds-.6f)/1.2f))
        } else {
            text(c,if(!close && seconds>=2.6f) serviceInvitation else title,38f,176f,550f,identityY-188f,53f,28f)
        }
        text(c,title,38f,identityY,if(tallProduct)170f else 550f,if(tallProduct)224f else 72f,29f,18f)
        if(annotation && !doctor) line(c,38f,38f+(if(tallProduct)160f else 320f)*(if(close)1f else ease((seconds-.6f)/1.2f)),
            if(tallProduct)minOf(397f,identityY+identity.height+12f) else 477f)
        if(close) {
            videoOffer(c,tallProduct)
        } else if(fact.isNotBlank()) text(c,fact,39f,if(tallProduct)410f else 490f,
            if(tallProduct)170f else 530f,62f,if(tallProduct)21f else 23f,17f)
        text(c,campaign,38f,665f,568f,250f,if(annotation)80f else 90f,30f,WHITE,
            if(annotation)"ExtraBold" else if(editorial)"Regular" else "SemiBold",!annotation && !editorial)
        publisher(c,39f,972f,WHITE)
    }
}
