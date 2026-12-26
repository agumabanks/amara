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
    private val light: StudioLight,
    private val sources: List<String> = ad.gallery
) {
    private val brief = ProductBrief(ad)
    private val revised = ProductAdTemplate.fullGallery(ad)
    private val status = !square && !brief.shorts &&
        (ad.studio?.optString("channel")=="status" || ad.motion?.placement=="status")
    private val focus = light.focus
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
    private val top = if(square) 15f else if(focus && !status) 124f else 101f
    val safe = RectF(left,top,right,if(square) 703f else if(status) 1096f else 1043f)
    val blocks = mutableMapOf<String,RectF>()
    private val paintPrice = if(StudioLight.contrast(light.accent,light.paper)>=4.5 && style in setOf(ORBIT,PRISM,MIDNIGHT))
        light.accent else ink
    private val section = if(focus) ProductDirection.Copy(brief.title,"","") else ProductDirection.display(brief.title,brief.hooks,service)
    private val slogan = section.headline.let { if(!focus && style in setOf(KINETIC,SPORT)) it.uppercase(Locale.ROOT) else it }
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
        phone!=null && revised -> "Chat"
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
    private val titleRoom = when {
        compact -> 48
        square -> 84
        // Reserve room for a wrapped shop name and the largest price with unit.
        focus -> min(138, (if(status) 344 else 291)-headingY.toInt())
        else -> 157
    }
    internal val title = CommercialTitle.fit(slogan,(typeWidth-5).toInt(),titleRoom,
        when {
            compact && subtitle!=null -> 37f
            square && style==SPORT -> 62f
            square && subtitle!=null -> 40f
            square -> 41f
            focus -> 64f
            style==SPORT -> 103f
            else -> 76f
        }, if(square) 19f else 23f,ink,focus=focus)
    private val textHeight = title.height+(subtitle?.let{it.height+1} ?: 0)
    private val headingHeight = if(compact) max(textHeight,logo.height+brand.height) else textHeight
    private val titleY = headingY+(headingHeight-textHeight)*.5f
    private val markY = top+if(compact) (headingHeight-logo.height-brand.height)*.5f else 0f
    private val brandY = if(compact) markY+logo.height else top
    private val brandX = if(compact) right-brand.getLineWidth(0) else left+24f
    private val headingEnd = headingY+headingHeight
    private val buttonTop = if(revised) {
        if(square) 624f else if(status) 1006f else 953f
    } else if(square) 641f else if(status) 1022f else 973f
    private val buttonHeight = safe.bottom-buttonTop
    private val buttonWidth = if(square && number.isNotEmpty()) (if(revised) 330f else 312f) else width
    private val buttonLeft = right-buttonWidth
    private val stack = square && number.isNotEmpty()
    private val routeSpace = if(phone==null || stack) 0f else buttonWidth*(if(revised) .68f else .43f)
    private val contactInk = if(focus) ink else light.onAccent
    private val contact = phone?.let {
        val text = if(revised && it.startsWith("+256") && it.length==13)
            "+256 "+it.drop(4).chunked(3).joinToString(" ") else it
        fit(text,if(stack) buttonWidth-73 else routeSpace-(if(revised)18 else 14),
            if(revised) (if(square)40f else 55f) else if(square)28f else 36f,
            if(focus) (if(square) 28f else 36f) else if(revised) (if(square)32f else 44f) else if(square)22f else 25f,
            if(revised)21f else 18f,if(revised && !focus)bold else medium,contactInk)
    }
    private val cta = fit(action,buttonWidth-routeSpace-if(phone!=null) 72 else 42,
        if(stack && !revised && phone!=null)26f else 39f,if(revised) (if(stack)24f else 31f) else if(square)21f else 26f,
        18f,bold,if(focus) light.accent else contactInk)
    private val priceWidth = if(square) width-buttonWidth-16 else width
    private val amount = number.takeIf(String::isNotBlank)?.let {
        val high=if(revised) (if(square) 68f else 93f) else if(square) (if(meta.isEmpty()) 54f else 41f) else 66f
        val size=if(focus) (if(square) 46f else 59f) else if(revised) (if(square) 62f else 86f) else if(square) 40f else 63f
        fit(it,priceWidth,high,size,if(square) 25f else 31f,bold,paintPrice).also { block ->
            if(revised && !focus) block.paint.isFakeBoldText=true
        }
    }
    private val terms = meta.takeIf(String::isNotBlank)?.let {
        fit(it,priceWidth,if(revised) 30f else if(square)21f else 27f,if(focus) (if(square) 19f else 22f) else if(revised) (if(square)22f else 27f)
            else if(square)19f else 23f,if(square)16f else 18f,if(revised && !focus)bold else medium,if(focus)light.accent else ink)
    }
    private val priceHeight = (amount?.height ?: 0) + (terms?.height ?: 0)
    private val priceY = if(square) {
        if(revised) min(buttonTop+(buttonHeight-priceHeight)*.5f,safe.bottom-priceHeight.toFloat())
        else buttonTop+(buttonHeight-priceHeight)*.5f
    } else buttonTop-8f-priceHeight
    private val priceEdge = priceY - if(revised) 9f else 0f
    private val variant = section.detail.takeIf { it==brief.title && it!=label }.orEmpty()
    private val detail = (if(!revised && brief.details && !brief.shorts && !square)
        brief.fact.ifBlank { variant } else "").takeIf {
        it.isNotBlank() && !it.equals(slogan,true) && !it.equals(label,true)
    }?.let { fact -> fit(fact,width,110f,31f,21f,medium,ink,4) }
    val image = RectF(if(square) 24f else 29f,
        max(if(square) 73f else 216f,headingEnd+if(square) 12 else 18),
        if(square) 696f else if(status) 688f else 607f,
        if(focus) min(buttonTop-12f,priceEdge-12f) else if(square) 629f else if(status) 903f else 854f)
    val detailTop = image.bottom+20f
    private val lines = if(!revised || square || !brief.details) emptyList() else {
        val facts=ad.studio?.optJSONArray(StudioCatalogue.DETAILS)
        val rows=if(facts==null) emptyList() else (0 until facts.length()).map { facts.getString(it) }
        rows
            .map { value ->
                val pair=value.split("  ",limit=2)
                val kicker=if(pair.size==2) pair.first().uppercase(Locale.ROOT) else ""
                val text=pair.last()
                val caption=if(kicker.isEmpty()) null else fit(kicker,width-15,32f,24f,18f,bold,paintPrice)
                val body=fit(text,width-16,if(caption==null) 126f else 104f,
                    if(text.length<14) 76f else 52f,22f,if(style==PRISM) display else bold,ink,4)
                caption to body
            }
    }
    private val firstPhotoLine=if(revised && !square && brief.details && !brief.shorts) {
        // ProductDirection moves the collection and brand to the identity line.
        // Show only the remaining variant words, once, on the full product.
        val modifiers=variant.split(' ').filter { it.isNotBlank() && it !in label.split(' ') }
        if(modifiers.size==2) fit(modifiers.joinToString("  ·  "),width-16,80f,45f,26f,medium,ink) else null
    } else null
    private val comparisons = if(revised && !square && brief.details) sources.mapNotNull(StudioView::label)
        .associateWith { fit(it,width-16,70f,42f,25f,medium,ink,2) } else emptyMap()
    private val copyStart=if(service && sources.size==2) StudioFilm.SECOND_CUT+.68f else StudioFilm.FIRST_CUT+.46f
    private val copyEnd=sources.indexOfFirst { StudioView.label(it)!=null }.let { first ->
        if(first>1) StudioFilm.FIRST_CUT+StudioFilm.interval(sources.size)*(first-1) else StudioFilm.RETURN
    }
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
        // Caption layouts are measured here, then docked above the persistent offer.
        if(detail!=null) require(detailTop+detail.height<=safe.bottom && detailTop>image.bottom)
        lines.forEach { (caption,body) ->
            require(detailTop+(caption?.height ?: 0)+body.height+12f<=safe.bottom) { "Catalogue detail is outside the safe area." }
        }
        if(amount!=null) place("price",left,priceY,priceWidth,priceHeight.toFloat())
        place("action",buttonLeft,buttonTop,buttonWidth,buttonHeight)
        require(blocks.all { (key,rect) ->
            !RectF.intersects(image,rect) || revised && key in setOf("price","action") &&
                image.bottom-rect.top<=32f && (key!="price" || rect.top+(terms?.height ?: 0)>=image.bottom-10f)
        } && image.height() >= if(square) 432f else 494f) {
            "The title leaves too little room for a clear product photograph."
        }
        require((amount==null || StudioLight.contrast(paintPrice,light.paper)>=4.5) &&
            (!focus || StudioLight.contrast(light.accent,light.paper)>=4.5) &&
            StudioLight.contrast(ink,light.paper)>=4.5 && StudioLight.contrast(light.onAccent,light.accent)>=4.5) {
            "Choose a stronger text contrast."
        }
        require(!stack || contact==null || cta.height+contact.height<=buttonHeight-4)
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
        val scale = 1f-(if(focus) 0f else if(style==KINETIC || style==SPORT) .19f else .04f)*(1-arrival)
        c.scale(scale,scale,left,titleY+title.height/2f)
        draw(c,title,left+indent,titleY)
        c.restore()
        if(subtitle!=null) draw(c,subtitle,left,titleY+title.height+1f)
    }
    fun details(c:Canvas,alpha:Float) {
        if(detail!=null) draw(c,detail,left,detailTop.toFloat(),alpha)
    }
    /** One independently readable detail at a time. Match the baseline and
     * motion to the display face. A missing fact never becomes filler copy. */
    fun filmCopy(c:Canvas,t:Float,source:String,mix:Float) {
        comparisons[StudioView.label(source)]?.let {
            draw(c,it,left,detailTop,StudioFilm.pulse(t,StudioFilm.FIRST_CUT,StudioFilm.RETURN,.42f)*mix)
            return
        }
        if(firstPhotoLine!=null && t<5f) {
            draw(c,firstPhotoLine,left,detailTop,StudioFilm.pulse(t,.8f,4.7f,.45f))
        }
        if(lines.isEmpty() || t<copyStart || t>=copyEnd) return
        val slot=min(4.4f,(copyEnd-copyStart)/lines.size)
        val offset=(t-copyStart)/slot
        val index=offset.toInt()
        val (caption,body)=lines.getOrNull(index) ?: return
        val local=offset-index
        val opacity=StudioFilm.pulse(local,0f,1f,.13f)
        val settle=1f-StudioFilm.smooth(local/.21f)
        val y=detailTop+10*settle
        if(caption!=null) draw(c,caption,left,y,opacity)
        val base=y+(caption?.height ?: 0)
        c.save()
        val scale=1f-.085f*settle
        c.scale(scale,scale,left,base+body.height/2f)
        draw(c,body,left+if(style==PRISM)4f else 0f,base,opacity)
        c.restore()
    }

    private fun icon(c:Canvas,x:Float,y:Float,alpha:Int) {
        c.save()
        c.translate(x,y)
        if(revised) c.scale(1.25f,1.25f)
        p.color=if(focus) light.accent else light.onAccent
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
    // Reserve separate space for the price, contact and optional catalogue facts.
    // Reframe only the image layer. Text, price qualifiers and phone never move.
    val offerTop = if (amount==null) buttonTop-10 else priceEdge-2
    private val captionHeight = maxOf(detail?.height ?: 0, firstPhotoLine?.height ?: 0,
        comparisons.values.maxOfOrNull { it.height } ?: 0,
        lines.maxOfOrNull { (it.first?.height ?: 0)+it.second.height+12 } ?: 0)
    private val copyScale = if(captionHeight>100) 100f/captionHeight else 1f
    private val footerPaper=Paint().apply { color=light.paper }
    internal val copyY = offerTop-12f-captionHeight*copyScale
    fun photoBottom(t:Float):Float {
        val end=when {
            !revised -> 8.5f
            firstPhotoLine!=null && lines.isEmpty() && comparisons.isEmpty() -> 4.7f
            else -> StudioFilm.RETURN
        }
        val open=if(firstPhotoLine!=null) 1f else StudioFilm.smooth((t-3.85f)/.82f)
        val presence=if(captionHeight==0) 0f else open*(1f-StudioFilm.smooth((t-end)/.9f))
        return min(image.bottom,offerTop-9f)-(captionHeight*copyScale+18f)*presence
    }
    fun footer(c:Canvas,t:Float,source:String,mix:Float) {
        c.drawRect(0f,offerTop,720f,1280f,footerPaper)
        if(captionHeight>0) {
            c.save()
            c.clipRect(0f,copyY-3,720f,offerTop)
            if(photoBottom(t)<=copyY) c.drawRect(0f,copyY-3,720f,offerTop,footerPaper)
            c.translate(left,copyY)
            c.scale(copyScale,copyScale)
            c.translate(-left,-detailTop)
            if(revised) filmCopy(c,t,source,mix)
            else details(c,StudioFilm.pulse(t,5f,8f,.48f))
            c.restore()
        }
        sale(c,1f,1f)
    }

    fun sale(c:Canvas,reveal:Float,respond:Float) {
        if(amount!=null && reveal>0f) {
            val pos = if(square) priceY else priceY+(1-reveal)*7f
            if (revised && !focus) {
                val edge = priceEdge+pos-priceY
                val w = max(amount.getLineWidth(0),terms?.getLineWidth(0) ?: 0f)
                val end = min(left+w+22,if(square)buttonLeft-9 else right)
                val panel = RectF(left-14,edge,end,if(square) safe.bottom+42f else buttonTop-2f)
                p.shader=null
                p.style=Paint.Style.FILL
                p.color=light.paper
                p.alpha=(reveal*255).roundToInt()
                c.drawRoundRect(panel,20f,20f,p)
                p.style=Paint.Style.STROKE
                p.strokeWidth=1.5f
                val colour=if(StudioLight.contrast(light.paper,light.accent)>3.0) light.accent else ink
                p.shader=LinearGradient(0f,edge,0f,edge+47f,colour,colour and 0xffffff,Shader.TileMode.CLAMP)
                p.alpha=(reveal*117).roundToInt()
                c.drawRoundRect(panel,20f,20f,p)
                p.shader=null
            }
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
            ORBIT -> if(revised && stack) 26f else buttonHeight/2
            else -> 17f
        }
        if(focus) {
            p.alpha=alpha/4
            if(stack) c.drawRect(buttonLeft-7,buttonTop+4,buttonLeft-5,safe.bottom-4,p)
            else c.drawRect(left,buttonTop,right,buttonTop+2,p)
        } else c.drawRoundRect(buttonLeft,buttonTop,right,safe.bottom,radius,radius,p)
        if(contact!=null) {
            val start=buttonLeft+if(revised) 66f else if(square) 58f else 62f
            icon(c,buttonLeft+if(revised) 34f else 31f,cy,alpha)
            if(stack) {
                val y=cy-(contact.height+cta.height)*.5f
                draw(c,cta,start,y,respond)
                if(revised) {
                    val x=start+cta.getLineWidth(0)+12
                    val mid=y+cta.height*.54f
                    p.color=if(focus) light.accent else light.onAccent
                    p.alpha=alpha
                    p.style=Paint.Style.STROKE
                    p.strokeWidth=2.3f
                    c.drawLine(x,mid,x+18,mid,p)
                    c.drawLine(x+12,mid-6,x+18,mid,p)
                    c.drawLine(x+12,mid+6,x+18,mid,p)
                }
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
