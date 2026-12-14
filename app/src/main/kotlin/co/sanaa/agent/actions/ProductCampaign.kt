package co.sanaa.agent.actions

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import co.sanaa.agent.modules.*
import co.sanaa.agent.modules.ProductAdTemplate.*
import java.util.Locale
import kotlin.math.*

/** A single checked edit for static artwork, the Studio player and the 24 fps exporter. */
internal class ProductCampaign(
    private val ad: AmaraAdSpec,
    photos: List<Bitmap>,
    private val style: ProductAdTemplate,
    private val square: Boolean,
) {
    private val brief = ProductBrief(ad)
    private val video = !square && ad.format == "video"
    private val service = ad.offeringType == "SERVICE"
    private val words = ad.motion?.direction == "kinetic" ||
        CatalogueVisualReview.conflict(ad.catalogueTitle.ifBlank { ad.headline }, ad.gallery)
    private val shots = if (words) emptyList() else ProductPhotography.prepare(photos, ad.gallery, service)
    private val stage = ProductStage(style, square, brief.theme, shots.firstOrNull()?.colour ?: Color.WHITE)
    private val ink = stage.ink
    private val punch = stage.accent
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bold = brief.font("ExtraBold")
    private val medium = brief.font("SemiBold")
    private val condensed = brief.font("ExtraBold",true)
    private val energetic = style == SPORT || style == KINETIC
    private val centred = style in listOf(FROSTED,MIDNIGHT,PRISM,ORBIT)
    private val headlineFace = when (style) {
        SPORT, KINETIC -> condensed
        MIDNIGHT -> Typeface.create("serif",Typeface.NORMAL)
        PRISM -> Typeface.create("serif",Typeface.ITALIC)
        DEPTH -> Typeface.create("serif",Typeface.BOLD)
        else -> bold
    }
    private val left = if (square) 36f else 52f
    private val right = if (square) 684f else if (ad.motion?.placement == "status") 661f else 602f
    private val width = right-left
    private val centre = (left+right)*.5f
    private val top = if (square) 22f else 104f
    private val footer = if (square) 558f else if (ad.motion?.placement == "status") 926f else 868f
    // Give long catalogue names a single measured block. Splitting at a fixed
    // character count leaves wide words stranded in the smaller identity line.
    private val extended = brief.title.length > 56
    private val heroTop = when {
        extended && square -> if (brief.title.length > 120) 262f else 202f
        extended -> if (brief.title.length > 120) 438f else 358f
        square -> 165f
        style == SPORT -> 358f
        else -> 313f
    }
    private val heroBottom = footer-18f
    private val mid = .5f*(heroTop+heroBottom)
    private val stageHeight = heroBottom-heroTop
    private fun expansion(t: Float) = if (video && !service) 140f * (1f-ease((t-4.45f)/.77f) +
        ease((t-7.5f)/.85f)*(1-ease((t-10.32f)/.82f))) else 0f
    private val title = brief.title
    private val detail = if(!brief.details) "" else
        ad.motion?.takeIf { it.detailSource=="description" }?.detail ?: brief.fact
    private val copy = if (extended) ProductDirection.Copy(title, "", detail)
        else ProductDirection.copy(title,detail,brief.hooks,service)
    private val price = ProductDirection.price(if (brief.price) ad.price else "")
    private val phone = ad.whatsapp?.takeIf { brief.phone && !brief.shorts && AmaraAdSpec.phone(it)==it }
    private val action = when {
        brief.shorts -> "Search Soko 24"
        phone != null && service -> "Enquire on WhatsApp"
        phone != null -> "Order on WhatsApp"
        brief.link -> "Explore on Soko24"
        else -> error("Add a public contact or a shopping link")
    }

    /** Measure once. Text may wrap in its own box but cannot enter the next one. */
    private fun fit(value: String, area: Float, high: Float, maxSize: Float, minSize: Float, face: Typeface,
                    colour: Int, lines: Int=1, center: Boolean=false, tracking: Float=0f): StaticLayout {
        require(value.isNotBlank() && value.none(Char::isISOControl)) { "Missing or invalid ad copy" }
        val pen = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face
            color = colour
            letterSpacing = tracking
            textSize = maxSize
        }
        val longest = value.split(' ').maxOf { pen.measureText(it) }
        val measure = if (lines == 1) pen.measureText(value) else longest
        var size = min(maxSize, maxSize*(area-3f)/max(1f,measure)).coerceAtLeast(minSize)
        while(true) {
            pen.textSize = size
            val block = StaticLayout.Builder.obtain(value,0,value.length,pen,area.toInt())
                .setIncludePad(false).setAlignment(if(center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .build()
            if (block.height <= high && block.lineCount <= lines && (0 until block.lineCount).all {
                block.getLineWidth(it) <= area+1 && block.getEllipsisCount(it)==0
            } && value.split(' ').all { pen.measureText(it)<=area }) return block
            require(size>minSize) { "Shorten the copy to fit this placement at a readable size." }
            size = max(minSize,size-1)
        }
    }

    private val shop = fit(ad.brand,width-171,if(square) 30f else 47f,if(square) 22f else 25f,18f,medium,ink,if(square) 1 else 2)
    private val logo = fit(if (brief.link && !brief.shorts) "soko24.co" else "soko24",152f,39f,31f,24f,bold,ink,tracking=-.04f)
    private val headingTop = top + if(square) 37f else 55f
    private val identity = copy.identity.takeIf(String::isNotBlank)?.let {
        fit(it,width-10,if(square) 47f else 64f,if(square) 26f else 31f,if(square) 19f else 22f,medium,ink,2,centred)
    }
    private val titleArea = heroTop - headingTop - (identity?.height ?: 0) - if(square) 12f else 18f
    private val headline = fit(if(!extended && (energetic || style==FROSTED)) copy.headline.uppercase(Locale.ROOT) else copy.headline,
        width-10,titleArea,if (style==SPORT) 164f else if(energetic) 149f else 95f,if (extended) { if (square) 20f else 22f } else if(square) 26f else 35f,headlineFace,
        if(style == SPORT || style == BRIGHT) punch else ink,if (extended) 9 else 2,centred,if(energetic) -.012f else -.032f)
    private val fact = copy.detail.takeIf { it.isNotBlank() && brief.details && it!=copy.identity && it!=copy.headline }?.let {
        fit(it,width,111f,38f,22f,medium,ink,4,centred)
    }
    private val wordsText = if (words) fit(fact?.text?.toString() ?: title,width-32,stageHeight-68,
        78f,24f,bold,ink,8,true) else null
    private val amount = price.amount.takeIf(String::isNotBlank)?.let {
        fit(it,width-24,if(square) 63f else 84f,if(square) 55f else if(energetic) 77f else 68f,
            if(square) 26f else 32f,if(energetic) condensed else bold,
            if(style in listOf(SPORT,MIDNIGHT,PRISM,ORBIT)) punch else ink,tracking=-.028f)
    }
    private val unit = price.unit.takeIf(String::isNotBlank)?.let {
        fit(it,width-18,30f,22f,18f,medium,ink)
    }
    private val actionColour = when(style) {
        SPORT, BRIGHT, KINETIC, ORBIT -> punch
        else -> ink
    }
    private val onAction = if(actionColour==ink) stage.paper else stage.accentInk
    private val buttonWidth = if(centred && square) width-28 else width
    private val routeSpace = if (phone==null) 0f else buttonWidth*.42f
    private val cta = fit(action,buttonWidth-routeSpace-if(phone!=null) 88f else 72f,40f,30f,20f,bold,onAction)
    private val contact = phone?.let { fit(it,routeSpace-14,38f,28f,20f,medium,onAction) }
    private val amountSpan = amount?.getLineWidth(0) ?: 0f
    private val unitSpan = unit?.getLineWidth(0) ?: 0f
    private val stacked = unit!=null && amountSpan+unitSpan+24>width
    private val priceHeight = (amount?.height ?: 0) + if(stacked) unit!!.height+2 else 0
    private val buttonTop = if (square) 632f else if (ad.motion?.placement == "status") 1026f else 973f
    private val buttonHeight = if(square) 64f else 70f

    init {
        require(ad.brand.isNotBlank() && title.isNotBlank())
        require(buttonTop+buttonHeight <= if(square) 700f else if(ad.motion?.placement=="status") 1100f else 1045f)
        require(footer+priceHeight <= buttonTop-3f) { "Price and unit are too long for this placement." }
        require(headingTop + headline.height + (identity?.height ?: 0) < heroTop)
        require(price.amount.isBlank() || amount != null)
    }

    private fun draw(c: Canvas, block: StaticLayout, x: Float, y: Float, alpha: Float=1f) {
        if(alpha<=0) return
        block.paint.alpha = (alpha.coerceAtMost(1f)*255).roundToInt()
        AdTextLayout.draw(c,block,x,y)
        block.paint.alpha = 255
    }
    private fun fill(colour: Int, alpha: Int=255) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = colour
        paint.alpha = alpha
    }
    private fun ease(value: Float): Float {
        val x = value.coerceIn(0f,1f)
        return x*x*(3-2*x)
    }
    private fun arrive(t: Float) = 1f-(1-t.coerceIn(0f,1f)).pow(4)
    private fun header(c: Canvas,t: Float) {
        draw(c,shop,left,top)
        val lift = if(video) 1f-arrive((t-13f)/.72f) else 0f
        val mark = right-logo.getLineWidth(0)
        c.save()
        val pulse = 1f+.075f*sin(lift*PI.toFloat())
        c.scale(pulse,pulse,mark+44f,top+18)
        draw(c,logo,mark,top-5f)
        fill(punch)
        c.drawRoundRect(mark,top+33,right,top+36,2f,2f,paint)
        c.restore()
        val entrance = if (video) 1f-arrive(t/.98f) else 0f
        val y = headingTop + (titleArea-headline.height)/2
        // Animate intact words. Even the thumbnail and the fastest transition are readable.
        val phase = if (video) min(t, abs(t-8f)) else 1.2f
        val scale = when (style) {
            KINETIC -> 1f-.23f*(1-arrive(phase/.65f))
            SPORT -> 1f-.17f*entrance
            else -> 1f
        }
        c.save()
        val anchor = if (style == KINETIC) centre else left+5
        c.scale(scale,scale,anchor,y+headline.height/2f)
        draw(c,headline,left+5,y+min(8f,(titleArea-headline.height)/2f)*entrance)
        c.restore()
        identity?.let { draw(c,it,left+5,heroTop-it.height-7f) }
    }

    private fun image(c: Canvas,shot: ProductPhotography,t: Float,alpha: Float,offset: Float) {
        if (alpha<=0f) return
        val b = shot.bounds
        val wave = if (video && !service) sin(t*1.35f) else 0f
        val start = if (video && !service) 1-arrive(t/1.53f) else 0f
        val macro = if(video && !service) ease((t-4.76f)/.96f)*(1-ease((t-7.45f)/.86f)) else 0f
        val close = if(video) ease((t-10.55f)/.65f) else 1f
        val breathing = if (style == DEPTH || style == MIDNIGHT) 80f else if (style == PRISM || style == ORBIT) 46f else 22f
        val extra = expansion(t)
        val scale = min((if (!shot.isolated) 720f else if(square) 646f else 636f)/b.width(),(stageHeight+extra-breathing)/b.height())
        val zoom = if(service) 1f else 1f + macro*(shot.detailScale-1) +
            (1f-close)*(.035f*wave + .05f*ease((t-2)/2.7f) + if(style==KINETIC) .04f*max(0f,sin(7*t)) else 0f)
        val size = scale*zoom*(if(energetic) 1f+.36f*start else 1f-.25f*start)
        val w = b.width()*size
        val h = b.height()*size
        val base = if(square || !shot.isolated) 360f else (centre+9f).coerceIn(min(360f,w/2+12f),360f)
        val x = base + offset + if(service) 0f else when(style) {
            SPORT -> 128*start+wave*6
            DEPTH -> wave*11
            ORBIT -> wave*12
            KINETIC -> -92*start
            else -> wave*4
        }
        val px = x + macro*min(96f,w*.16f)*sin((t-6.46f)*1.13f)
        val lift = if (service) 0f else when(style) {
            DEPTH -> (if(square) 138f else 207f) - h/2
            ORBIT, PRISM, FROSTED -> wave*8+32*start
            else -> 45*start
        }
        val py = mid+extra/2+lift*(1f-macro) + if(service) 0f else macro*h*.035f
        val box = RectF(px-w/2,py-h/2,px+w/2,py+h/2)
        val tilt = if(service || !shot.isolated) 0f else when(style) {
            SPORT -> -11f+wave*2-12*start
            KINETIC -> 5f*wave*(1-close)+12*start
            PRISM,ORBIT -> 4*wave+9*start
            else -> 0f
        }
        val opacity=(255*alpha).roundToInt()
        c.save()
        if (shot.isolated && macro < .5f) {
            stage.grounding(c,box,if(style==ORBIT || style==PRISM) 18f else 2f)
            if (style in listOf(MIDNIGHT,PRISM,ORBIT,DEPTH)) {
                c.save()
                c.scale(1f,-.5f,px,box.bottom+2)
                fill(Color.WHITE,(opacity*.24f).roundToInt())
                c.drawBitmap(shot.bitmap,b,box,paint)
                c.restore()
            }
        }
        c.rotate(tilt,px,py)
        if(video && energetic && (start>.03f || abs(offset)>12f)) {
            for(i in 4 downTo 1) {
                val dx = (offset+start*98)*-.095f*i
                fill(Color.WHITE, (opacity*.065f).toInt())
                c.drawBitmap(shot.bitmap,b,RectF(box).apply { offset(dx,0f) },paint)
            }
        }
        fill(Color.WHITE,opacity)
        c.drawBitmap(shot.bitmap,b,box,paint)
        c.restore()
    }

    private fun photography(c: Canvas,t: Float) {
        wordsText?.let {
            fill(stage.paper,242)
            c.drawOval(left-32,heroTop-5,right+32,heroBottom+5,paint)
            draw(c,it,left+16,mid-it.height/2)
            return
        }
        // The entire shot, including reflections and the macro pan, must end in
        // the feathered area. Never allow a second sliver below the price or caption.
        c.save()
        c.clipRect(0f,heroTop-4,720f,footer+expansion(t))
        val alternate = shots.lastIndex
        val middle = if(shots.size>2) 1 else 0
        val (from,to,progress) = when {
            !video -> Triple(0,0,1f)
            t<7.7f -> Triple(0,middle,ease((t-4.95f)/.52f))
            t<10.65f -> Triple(middle,alternate,ease((t-7.73f)/.65f))
            else -> Triple(alternate,0,ease((t-10.65f)/.64f))
        }
        val distance = when(style) {
            SPORT,KINETIC -> 350f
            DEPTH,ORBIT -> 155f
            else -> 46f
        }
        if(from==to || progress<=0 || progress>=1) {
            image(c,shots[if(progress>=1) to else from],t,1f,0f)
        } else {
            image(c,shots[from],t,1-progress,-distance*progress.pow(2))
            image(c,shots[to],t,progress,distance*(1-progress).pow(2))
        }
        stage.foreground(c,t,mid+expansion(t)/2)
        val clear = stage.paper and 0xffffff
        val macro = video && t in 4.8f..8.4f && !service
        val extra = expansion(t)
        val feather = if(macro) 44f else 9f
        fill(stage.paper)
        paint.shader=LinearGradient(0f,heroTop-4,0f,heroTop+feather,stage.paper,clear,Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,720f,heroTop+feather,paint)
        paint.shader=LinearGradient(0f,heroBottom+extra-feather,0f,footer+extra,clear,stage.paper,Shader.TileMode.CLAMP)
        c.drawRect(0f,heroBottom+extra-feather,720f,footer+extra,paint)
        c.restore()
    }

    private fun whatsapp(c: Canvas,x: Float,y: Float) {
        c.save()
        c.translate(x,y)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.8f
        paint.strokeJoin = Paint.Join.ROUND
        c.drawPath(Path().apply {
            arcTo(RectF(-16f,-16f,16f,16f),153f,323f,true)
            lineTo(-16f,16f);close()
        },paint)
        paint.style = Paint.Style.FILL
        c.drawPath(Path().apply {
            moveTo(-6f,-9f);quadTo(-12f,-5f,-5f,3f);quadTo(4f,13f,9f,7f)
            lineTo(9f,4f);lineTo(3f,1.3f);lineTo(.3f,4f)
            quadTo(-3f,2f,-4.5f,-2f);lineTo(-2f,-4f);lineTo(-4.4f,-9f);close()
        },paint)
        c.restore()
    }

    private fun sale(c: Canvas,t: Float) {
        val reveal = if(video) arrive((t-11)/.67f) else 1f
        val respond = if(video) arrive((t-12.8f)/.52f) else 1f
        amount?.let {
            val span = amountSpan + if(stacked || unit==null) 0f else unitSpan+18f
            val x = when {
                centred -> centre-span/2
                style == DEPTH -> right-span
                else -> left
            }
            val y = footer+(buttonTop-footer-priceHeight)/2-2 + (1-reveal)*19
            draw(c,it,x,y,reveal)
            unit?.let { u ->
                if(stacked) draw(c,u,if(centred) centre-unitSpan/2 else left,y+it.height+2,reveal)
                else draw(c,u,x+amountSpan+18,y+it.height-u.height-5,reveal)
            }
        }
        if(respond<=0) return
        val x = centre-buttonWidth*.5f
        val y = buttonTop+7f*(1-respond)
        val cy = y+buttonHeight/2
        val alpha = (255*respond).toInt()
        fill(actionColour,alpha)
        val radius = when(style) {
            SPORT, KINETIC -> 3f
            DEPTH,BRIGHT -> 14f
            else -> 44f
        }
        c.drawRoundRect(x,y,x+buttonWidth,y+buttonHeight,radius,radius,paint)
        fill(onAction,alpha)
        if(contact!=null) {
            whatsapp(c,x+35,cy)
            draw(c,cta,x+65,cy-cta.height/2,respond)
            draw(c,contact,x+buttonWidth-contact.getLineWidth(0)-19,cy-contact.height/2,respond)
        } else {
            draw(c,cta,centre-cta.getLineWidth(0)/2-15,cy-cta.height/2,respond)
            c.save()
            c.translate(centre+cta.getLineWidth(0)/2+11,cy)
            paint.strokeWidth=3f
            c.drawLine(-10f,0f,12f,0f,paint)
            c.drawLine(4f,-8f,12f,0f,paint)
            c.drawLine(4f,8f,12f,0f,paint)
            c.restore()
        }
    }

    fun draw(c: Canvas, seconds: Float) {
        val t = if(video) seconds.coerceIn(0f,15f) else 0f
        stage.draw(c,t,mid+expansion(t)/2)
        // Overscan carries the set beyond the platform-safe text, never an essential fact.
        if (!square) stage.overscan(c,t)
        photography(c,t)
        header(c,t)
        if(video && t<11f) {
            val phase = ease((t-5)/.4f)*(1-ease((t-7.5f)/.45f))
            if(!words && fact!=null) draw(c,fact,left,footer+19+16*(1-phase),phase)
            val bar = if(centred) centre else left+42
            fill(punch,(255*(1-phase)).toInt())
            val extent = 14+26*ease((t%2f)*.5f)
            c.drawRoundRect(bar-extent,footer+expansion(t)+31,bar+extent,footer+expansion(t)+37,3f,3f,paint)
        } else sale(c,t)
    }
}
