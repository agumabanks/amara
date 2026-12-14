package co.sanaa.agent.actions

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import co.sanaa.agent.modules.*
import co.sanaa.agent.modules.ProductAdTemplate.*
import java.util.Locale
import kotlin.math.*

/** All positions are in the same 720-unit space as production. Protected areas
 * include Status playback controls and the Shorts/TikTok action rail. */
internal class StudioLayout(
    private val ad: AmaraAdSpec,
    private val style: ProductAdTemplate,
    val square: Boolean,
    private val light: StudioLight
) {
    private val brief = ProductBrief(ad)
    private val status = !square && !brief.shorts &&
        (ad.studio?.optString("channel")=="status" || ad.motion?.placement=="status")
    private val service = ad.offeringType=="SERVICE"
    private val bold = brief.font("ExtraBold")
    private val medium = brief.font("SemiBold")
    private val display = when (style) {
        PRISM -> Typeface.create("serif",Typeface.ITALIC)
        MIDNIGHT, DEPTH -> Typeface.create("serif",Typeface.NORMAL)
        SPORT, KINETIC -> brief.font("ExtraBold",true)
        FROSTED -> medium
        else -> bold
    }
    private val ink = light.ink
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val left = if(square) 30f else 50f
    private val right = if(square) 690f else if(status) 665f else 599f
    private val width = right-left
    private val top = if(square) 15f else 101f
    val safe = RectF(left,top,right,if(square) 703f else if(status) 1096f else 1043f)
    val blocks = mutableMapOf<String,RectF>()
    private val paintPrice = if(StudioLight.contrast(light.accent,light.paper)>=4.5 && style in setOf(ORBIT,PRISM,MIDNIGHT))
        light.accent else ink
    private val section = ProductDirection.display(brief.title,brief.hooks,service)
    private val slogan = section.headline.let { if(style in setOf(KINETIC,SPORT)) it.uppercase(Locale.ROOT) else it }
    private val label = section.identity
    private val pricing = ProductDirection.price(if(brief.price) ad.price else "")
    private val parts = AdPriceDisplay.parts(if (brief.price) ad.price else "")
    private val ugx = parts.amount.matches(Regex("""[0-9,]+/="""))
    private val number = if(ugx) parts.amount.removeSuffix("/=") else pricing.amount
    private val currency = if(ugx) listOf(parts.qualifier,"UGX").filter(String::isNotEmpty).joinToString(" ") else ""
    private val meta = listOf(currency,pricing.unit).filter(String::isNotEmpty).joinToString("  ·  ")
    private val phone = ad.whatsapp?.takeIf { brief.phone && !brief.shorts && AmaraAdSpec.phone(it)==it }
    private val action = when {
        brief.shorts -> "Search Soko 24"
        phone!=null -> if(service) "Enquire on WhatsApp" else "Order on WhatsApp"
        brief.link -> "Explore on Soko24"
        else -> error("Provide a public ordering route")
    }
    private val logoText = if (brief.link && !brief.shorts) "soko24.co" else "soko24"
    private val logo = fit(logoText,133f,if(square)27f else 36f,if(square)23f else 27f,18f,bold,ink)
    private val mark = right-logo.getLineWidth(0)
    private val brand = fit(ad.brand,mark-left-48f,if(square) 43f else 54f,if(square) 19f else 23f,
        if(square) 16f else 18f,medium,ink,2)
    // A compact masthead buys actual photo space on squares. If either column
    // needs to wrap, use two rows and remeasure the stage from its lower edge.
    private val column = max(logo.getLineWidth(0),brand.getLineWidth(0))
    private val compact = square && brand.lineCount==1 && column<=169f && slogan.length<=24 && label.length<=40
    private val typeWidth = if(compact) width-column-27f else width
    private val headingY = if(compact) top else top+max(logo.height,brand.height)+if(square) 2f else 12f
    private val subtitle = label.takeIf(String::isNotEmpty)?.let {
        fit(it,typeWidth-4,if(square) 46f else 64f,if(square) 21f else 26f,if(square) 17f else 20f,medium,ink,2)
    }
    private val title = fit(slogan,typeWidth-5,if(compact) 48f else if(square) (if(slogan.length>90)139f else 84f) else 157f,
        when {
            compact && subtitle!=null -> 37f
            square && style==SPORT -> 62f
            square && subtitle!=null -> 40f
            square -> 41f
            style==SPORT -> 103f
            else -> 76f
        }, if(square) 19f else 23f,display,ink,if(slogan.length>90) 6 else 3)
    private val textHeight = title.height+(subtitle?.let{it.height+1} ?: 0)
    private val headingHeight = if(compact) max(textHeight,logo.height+brand.height) else textHeight
    private val titleY = headingY+(headingHeight-textHeight)*.5f
    private val markY = top+if(compact) (headingHeight-logo.height-brand.height)*.5f else 0f
    private val brandY = if(compact) markY+logo.height else top
    private val brandX = if(compact) right-brand.getLineWidth(0) else left+24f
    private val headingEnd = headingY+headingHeight
    private val buttonTop = if(square) 641f else if(status) 1022f else 973f
    private val buttonHeight = safe.bottom-buttonTop
    private val buttonWidth = if(square && number.isNotEmpty()) 312f else width
    private val buttonLeft = right-buttonWidth
    private val stack = square && number.isNotEmpty()
    private val routeSpace = if (phone==null || stack) 0f else buttonWidth*.43f
    private val contact = phone?.let {fit(it,if(stack) buttonWidth-73 else routeSpace-14,
        if(square)28f else 36f,if(square)22f else 25f,18f,medium,light.onAccent)}
    private val cta = fit(action,buttonWidth-routeSpace-if(phone!=null) 72 else 42,
        if(stack && phone!=null)26f else 39f,if(square)21f else 26f,18f,bold,light.onAccent)
    private val priceWidth = if(square) width-buttonWidth-16 else width
    private val amount = number.takeIf(String::isNotBlank)?.let {
        fit(it,priceWidth,if(square) (if(meta.isEmpty()) 54f else 41f) else 66f,if(square) 40f else 63f,
            if(square) 25f else 31f,bold,paintPrice)
    }
    private val terms = meta.takeIf(String::isNotBlank)?.let {
        fit(it,priceWidth,if(square) 21f else 27f,if(square)19f else 23f,if(square)16f else 18f,medium,ink)
    }
    private val priceHeight = (amount?.height ?: 0) + (terms?.height ?: 0)
    private val priceY = if(square) buttonTop+(buttonHeight-priceHeight)*.5f else buttonTop-8f-priceHeight
    private val variant = section.detail.takeIf { it==brief.title && it!=label }.orEmpty()
    private val detail = (if(brief.details && !brief.shorts && !square)
        brief.fact.ifBlank { variant } else "").takeIf {
        it.isNotBlank() && !it.equals(slogan,true) && !it.equals(label,true)
    }?.let { fact -> fit(fact,width,110f,31f,21f,medium,ink,4) }
    val image = RectF(if(square) 24f else 29f,
        max(if(square) 73f else 216f,headingEnd+if(square) 12 else 18),
        if(square) 696f else if(status) 688f else 607f,
        if(square) 629f else if(status) 903f else 854f)
    val detailTop = image.bottom+20f
    private fun place(key: String,x: Float,y: Float,w: Float,h: Float) {
        val rect = RectF(x,y,x+w,y+h)
        require(rect.left>=safe.left-.01f && rect.top>=safe.top-.01f && rect.right<=safe.right+.01f && rect.bottom<=safe.bottom+.01f) { "$key is outside safe margins." }
        require(blocks.values.none { RectF.intersects(rect,it) }) { "$key overlaps another line." }
        blocks[key]=rect
    }
    init {
        place("brand",if(compact) right-column else left,brandY,if(compact) column else mark-left-24f,brand.height.toFloat())
        place("mark",mark-4,markY,right-mark+4,logo.height.toFloat())
        place("headline",left,titleY,typeWidth,title.height.toFloat())
        if(subtitle!=null) place("identity",left,titleY+title.height+1,typeWidth,subtitle.height.toFloat())
        // Detail and price appear in different scenes. Both must fit independently.
        if(detail!=null) require(detailTop+detail.height<=safe.bottom && detailTop>image.bottom)
        if(amount!=null) place("price",left,priceY,priceWidth,priceHeight.toFloat())
        place("action",buttonLeft,buttonTop,buttonWidth,buttonHeight)
        require(blocks.values.none { RectF.intersects(image,it) } && image.height() >= if(square) 432f else 494f) {
            "The title leaves too little room for a clear product photograph."
        }
        require((amount==null || StudioLight.contrast(paintPrice,light.paper)>=4.5) &&
            StudioLight.contrast(ink,light.paper)>=4.5 && StudioLight.contrast(light.onAccent,light.accent)>=4.5) {
            "Choose a stronger text contrast."
        }
        require(!square || contact==null || cta.height+contact.height<=buttonHeight-4)
        require(!brief.price || amount!=null) { "A visible price or quote is required." }
    }

    private fun fit(value:String, area:Float, high:Float, maxSize:Float, minSize:Float,
                    face:Typeface, colour:Int, lines:Int=1):StaticLayout {
        require(value.isNotBlank() && value.none(Char::isISOControl)) { "Invalid catalogue text" }
        val pen=TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface=face
            color=colour
            textSize=maxSize
            letterSpacing=if(maxSize>=38f) -.025f else 0f
        }
        val widest=if(lines==1) pen.measureText(value) else value.split(' ').maxOf {pen.measureText(it)}
        var size=min(maxSize,maxSize*(area-4)/max(1f,widest)).coerceAtLeast(minSize)
        while(true) {
            pen.textSize=size
            val block=StaticLayout.Builder.obtain(value,0,value.length,pen,area.toInt())
                .setIncludePad(false).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build()
            if(block.height<=high && block.lineCount<=lines &&
                (0 until block.lineCount).all { block.getEllipsisCount(it)==0 && block.getLineWidth(it)<=area } &&
                value.split(' ').all {pen.measureText(it)<=area}) return block
            require(size>minSize) { "This text needs a shorter, readable catalogue label." }
            size=max(minSize,size-1)
        }
    }

    private fun draw(c:Canvas,block:StaticLayout,x:Float,y:Float,alpha:Float=1f) {
        if(alpha<=0) return
        block.paint.alpha=(255*alpha.coerceAtMost(1f)).roundToInt()
        AdTextLayout.draw(c,block,x,y)
        block.paint.alpha=255
    }
    fun header(c:Canvas,arrival:Float) {
        if (!compact) {
            p.color=light.accent
            p.style=Paint.Style.FILL
            val y = top+logo.height*.56f
            val x = left+8
            c.save()
            c.rotate(-21f,x,y)
            c.drawRoundRect(x-7,y-7,x+7,y+7,4f,4f,p)
            p.color=light.paper
            c.drawCircle(x+2f,y-2f,2.4f,p)
            c.restore()
        }
        draw(c,brand,brandX,brandY)
        draw(c,logo,mark,markY)
        val indent = if(style==PRISM) 3f else 0f
        c.save()
        val scale = 1f-(if(style==KINETIC || style==SPORT) .19f else .04f)*(1-arrival)
        c.scale(scale,scale,left,titleY+title.height/2f)
        draw(c,title,left+indent,titleY)
        c.restore()
        if(subtitle!=null) draw(c,subtitle,left,titleY+title.height+1f)
    }
    fun details(c:Canvas,alpha:Float) {
        if(detail!=null) draw(c,detail,left,detailTop.toFloat(),alpha)
    }
    private fun icon(c:Canvas,x:Float,y:Float,alpha:Int) {
        c.save()
        c.translate(x,y)
        p.color=light.onAccent
        p.alpha=alpha
        p.style=Paint.Style.STROKE
        p.strokeWidth=2.6f
        p.strokeJoin=Paint.Join.ROUND
        c.drawPath(Path().apply {
            arcTo(RectF(-16f,-16f,16f,16f),153f,323f,true)
            lineTo(-16f,16f)
            close()
        },p)
        p.style=Paint.Style.FILL
        c.drawPath(Path().apply {
            moveTo(-6f,-9f)
            quadTo(-12f,-5f,-5f,3f)
            quadTo(4f,13f,9f,7f)
            lineTo(9f,4f)
            lineTo(3f,1.3f)
            lineTo(.3f,4f)
            quadTo(-3f,2f,-4.5f,-2f)
            lineTo(-2f,-4f)
            lineTo(-4.4f,-9f)
            close()
        },p)
        c.restore()
    }
    fun sale(c:Canvas,reveal:Float,respond:Float) {
        if(amount!=null && reveal>0f) {
            val pos = if(square) priceY else priceY+(1-reveal)*7f
            if (terms!=null) draw(c,terms,left,pos,reveal)
            draw(c,amount,left,pos+(terms?.height ?: 0),reveal)
        }
        if(respond<=0) return
        val cy=buttonTop+buttonHeight/2
        val alpha=(255*respond).roundToInt()
        p.style=Paint.Style.FILL
        p.color=light.accent
        p.alpha=alpha
        val radius=when(style) {
            SPORT, KINETIC -> 5f
            ORBIT -> buttonHeight/2
            else -> 17f
        }
        c.drawRoundRect(buttonLeft,buttonTop,right,safe.bottom,radius,radius,p)
        if(contact!=null) {
            val start=buttonLeft+if(square) 58f else 62f
            icon(c,buttonLeft+31,cy,alpha)
            if(stack) {
                val y=cy-(contact.height+cta.height)*.5f
                draw(c,cta,start,y,respond)
                draw(c,contact,start,y+cta.height,respond)
            } else {
                draw(c,cta,start,cy-cta.height/2f,respond)
                draw(c,contact,right-contact.getLineWidth(0)-18,cy-contact.height/2f,respond)
            }
        } else {
            draw(c,cta,buttonLeft+(buttonWidth-cta.getLineWidth(0))*.5f,cy-cta.height/2f,respond)
        }
    }
}
