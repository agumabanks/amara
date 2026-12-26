package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import kotlin.math.*

/** Four paced beats, purposeful motion, and a persistent offering identity.
 * All important content stays clear of the feed controls and lower caption overlay. */
class AmaraMotionScene(private val ad: AmaraAdSpec, private val photos: List<Bitmap>) {
    companion object {
        const val WIDTH = 720
        const val HEIGHT = 1280
        const val FPS = 24
        const val SECONDS = 12
        const val CLOSE_AT = 9f
        fun durationSeconds(ad: AmaraAdSpec) = if (co.sanaa.agent.modules.BuyerStory.bound(ad) != null)
            co.sanaa.agent.modules.BuyerStory.SECONDS
            else if (co.sanaa.agent.modules.ProductAdTemplate.fullGallery(ad))
            co.sanaa.agent.modules.ProductAdTemplate.FILM_SECONDS
            else if (co.sanaa.agent.modules.ProductAdTemplate.forArtwork(ad) != null) ProductAdScene.SECONDS
            else if (co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(ad.template) && ad.promotion==null) SanaaScene.SECONDS
            else if (ad.motion?.version == co.sanaa.agent.modules.AmaraMotionPlan.CONVERSION_VERSION) 15 else SECONDS
        val INK = Color.rgb(12, 28, 31)
        val GREEN = Color.rgb(130, 232, 198)
        val PAPER = Color.WHITE
        fun ctaWhatsApp(seconds: Float, hasPhone: Boolean) = AmaraStaticPortraitScene.ctaWhatsApp(seconds, hasPhone)
        fun galleryIndex(seconds: Float, count: Int) = if (count <= 1) 0 else
            (((seconds - 2.6f).coerceAtLeast(0f) / (6.4f / count)).toInt()).coerceAtMost(count - 1)
        fun beat(seconds: Float) = when { seconds < 2.6f -> 0; seconds < 6f -> 1; seconds < 9f -> 2; else -> 3 }
        private fun ease(value: Float): Float { val t=value.coerceIn(0f,1f);return 1f-(1f-t).pow(3) }
    }
    private val conversion = if(ad.studio?.has(co.sanaa.agent.modules.SeasonalDeal.KEY)==true ||
        co.sanaa.agent.modules.ProductAdTemplate.forArtwork(ad) != null || ad.motion?.version in setOf(co.sanaa.agent.modules.AmaraMotionPlan.CONVERSION_VERSION, co.sanaa.agent.modules.AmaraMotionPlan.REFERENCE_VERSION)) AmaraConversionScene(ad,photos) else null
    internal val gallerySize get() = conversion?.gallerySize ?: 1
    private val septemberConversion = if(ad.motion?.version == co.sanaa.agent.modules.AmaraMotionPlan.SEPTEMBER_CONVERSION_VERSION) AmaraConversionSceneV10(ad,photos) else null
    private val previousConversion = if(ad.motion?.version == co.sanaa.agent.modules.AmaraMotionPlan.PREVIOUS_CONVERSION_VERSION) AmaraConversionSceneV9(ad,photos) else null
    private val legacy = if (ad.motion == null) AmaraStaticPortraitScene(ad, photos) else null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val crops = if(conversion==null) photos.map(CataloguePhotoBounds::content) else emptyList()
    private val offering = if(ad.motion?.version in setOf("amara-motion-v7","amara-motion-v8")) AmaraOfferingMotionScene(ad,photos) else null
    private val campaign = if(ad.motion?.version == "amara-motion-v6") AmaraCampaignMotionScene(ad,photos) else null
    private val branded = if(ad.motion?.version == "amara-motion-v5") AmaraBrandedMotionScene(ad,photos) else null
    private val polished = if(ad.motion?.version == "amara-motion-v4") AmaraPolishedMotionScene(ad,photos) else null
    private val editorial = if (ad.motion?.version == "amara-motion-v3")
        AmaraEditorialMotionScene(ad, photos) else null
    private val plan = ad.motion
    private val lightTheme = plan?.direction == "editorial-cuts"
    private val foreground = if (lightTheme) INK else PAPER
    private val accent = if (lightTheme) Color.rgb(16,90,75) else GREEN
    private val left = 54f
    private val right = 606f
    private val width = (right-left).toInt()
    private val brandLayout by lazy { AdTextLayout.headline(ad.brand, width, 64, 26f, 18f, foreground) }
    private val layouts by lazy {
        val brief = requireNotNull(plan)
        listOf(
            AdTextLayout.headline(brief.hook, width, 340, 88f, 44f, foreground),
            CommercialTitle.fit(ad.headline, width, 240, 64f, 36f, foreground),
            AdTextLayout.headline(brief.detail, width, 250, 62f, 36f, foreground),
            AdTextLayout.headline(brief.question, width, 250, 60f, 36f, foreground)
        )
    }
    private fun line(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        p.color=color;p.alpha=255;p.textSize=size
        p.typeface=Typeface.create("sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL)
        while(p.measureText(value)>width && p.textSize>22f)p.textSize-=1f
        require(p.measureText(value)<=width) { "Motion detail exceeds its readable width" }
        c.drawText(value,x,y,p)
    }
    private fun layout(c: Canvas, index: Int, y: Float, local: Float) {
        val block = layouts[index]
        c.save()
        // The opening is readable from frame zero; movement never conceals the hook.
        c.translate(left, y + 18f*(1f-ease(local/.55f)))
        block.draw(c)
        c.restore()
    }
    private fun photo(c: Canvas, seconds: Float, top: Float, bottom: Float) {
        val brief = requireNotNull(plan)
        if (ad.offeringType == "SERVICE" || brief.direction == "kinetic") return
        val index=galleryIndex(seconds,photos.size)
        val crop=crops[index]
        val area=RectF(left,top,right,bottom)
        p.color=PAPER;p.alpha=255
        c.drawRoundRect(area,22f,22f,p)
        // Scale inside the panel: no catalogue-photo content is cropped or fabricated.
        val usable=RectF(area).apply { inset(18f,18f) }
        val wave=(sin(seconds*1.2f)*.5f+.5f)
        val scale=minOf(usable.width()/crop.width(),usable.height()/crop.height())*(.93f+.04f*wave)
        val w=crop.width()*scale;val h=crop.height()*scale
        val drift=if(brief.direction=="editorial-cuts") 4f*sin(seconds*.9f) else 0f
        c.drawBitmap(photos[index],crop,RectF(usable.centerX()-w/2+drift,usable.centerY()-h/2,
            usable.centerX()+w/2+drift,usable.centerY()+h/2),p)
        if(photos.size>1) line(c,"${index+1} / ${photos.size}",left+16f,bottom-18f,22f,INK,true)
    }
    fun draw(c: Canvas, seconds: Float) {
        conversion?.let { it.draw(c, seconds); return }
        septemberConversion?.let { it.draw(c, seconds); return }
        previousConversion?.let { it.draw(c, seconds); return }
        require(photos.isNotEmpty())
        legacy?.let { it.draw(c, seconds); return }
        editorial?.let { it.draw(c, seconds); return }
        polished?.let { it.draw(c, seconds); return }
        branded?.let { it.draw(c, seconds); return }
        offering?.let { it.draw(c, seconds); return }
        campaign?.let { it.draw(c, seconds); return }
        val t=seconds.coerceIn(0f,SECONDS.toFloat())
        val brief=requireNotNull(plan)
        val b=beat(t)
        val local=t-listOf(0f,2.6f,6f,9f)[b]
        c.drawColor(if (lightTheme) Color.rgb(244,247,244) else INK)
        // Quiet geometric depth changes from the first frame; no flashing or strobing.
        p.color=if(lightTheme) Color.rgb(231,239,231) else Color.rgb(18,44,45)
        c.drawCircle(660f-38f*sin(t*.35f),360f+24f*cos(t*.3f),330f,p)
        AdTextLayout.draw(c,brandLayout,left,78f)
        p.color=accent;p.alpha=255
        c.drawRect(left,142f,right,144f,p)
        line(c,listOf("A CLOSER LOOK","THE OFFERING","THE DETAIL","YOUR NEXT STEP")[b],left,198f,22f,accent,true)
        when(b) {
            0 -> {
                layout(c,0,238f,local)
                val y=238f+layouts[0].height+26f
                p.color=accent
                c.drawRect(left,y,left+width*(.24f+.48f*ease(t/2.6f)),y+5f,p)
                // Product identity is explicit during the hook, rather than a vague teaser.
                val identityY = y + 35f
                c.save()
                // A restrained type pulse resolves into the offering while the hook remains readable.
                val scale = .97f + .03f*ease(t/1.1f)
                c.scale(scale,scale,left,identityY)
                AdTextLayout.draw(c,layouts[1],left,identityY)
                c.restore()
                if(brief.direction=="photo-reveal") {
                    val baseTop = maxOf(700f,identityY+layouts[1].height+25f)
                    photo(c,t,minOf(900f,baseTop+90f*(1f-ease(t/1.8f))),990f)
                }
                line(c,ad.price,left,1050f,32f,accent,true)
            }
            1 -> {
                layout(c,1,235f,local)
                val top=maxOf(410f,235f+layouts[1].height+28f)
                if(brief.direction=="kinetic") {
                    p.color=accent
                    c.drawRect(left,top,left+10f,top+290f*ease(local/.9f),p)
                    layout(c,2,top+35f,local)
                    line(c,if(ad.offeringType=="SERVICE")"Start with the scope." else "Start with what matters to you.",left,1020f,28f,accent)
                } else if (brief.direction == "detail-focus") {
                    layout(c,2,top,local)
                    photo(c,t,maxOf(690f,top+layouts[2].height+30f),1040f)
                } else photo(c,t,top,1030f)
            }
            2 -> {
                layout(c,2,235f,local)
                val top=maxOf(450f,235f+layouts[2].height+36f)
                if(brief.direction=="kinetic") {
                    AdTextLayout.draw(c,layouts[1],left,top+70f)
                    p.color=accent
                    c.drawRect(left,top+40f,left+width*ease(local/.75f),top+44f,p)
                } else photo(c,t,top,1040f)
            }
            3 -> {
                layout(c,3,235f,local)
                AdTextLayout.draw(c,layouts[1],left,565f)
                line(c,ad.price,left,855f,44f,accent,true)
                line(c,ad.whatsapp?.let { "WhatsApp  $it" } ?: "View details · Link in caption",left,925f,28f,foreground,true)
                line(c,if(ad.offeringType=="SERVICE")"Confirm the scope before booking." else "Confirm availability before ordering.",left,990f,24f,foreground)
                line(c,"soko24.co · Details in caption",left,1055f,24f,accent)
            }
        }
        // Calm progress and beat markers leave an obvious visual reason to continue.
        for(index in 0..3) {
            p.color=if(index<=b) accent else if(lightTheme) Color.rgb(190,209,196) else Color.rgb(48,72,73)
            c.drawRoundRect(RectF(left+index*32f,1110f,left+index*32f+22f,1114f),2f,2f,p)
        }
        p.color=accent
        c.drawRect(left,1140f,left+width*(t/SECONDS),1143f,p)
    }
}
