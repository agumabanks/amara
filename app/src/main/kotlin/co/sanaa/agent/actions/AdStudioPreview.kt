package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.ProductAdTemplate
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.AdPromotion
import co.sanaa.agent.modules.AdStudioPolicy
import co.sanaa.agent.modules.AmaraMotionPlan
import java.io.ByteArrayOutputStream

/** The production scene at explicit timestamps; no sharing or publication path. */
object AdStudioPreview {
    fun times(ad:AmaraAdSpec):List<Float> = if(ad.format!="video") listOf(0f)
        else if(co.sanaa.agent.modules.BuyerStory.bound(ad)!=null) listOf(0f,3f,6f)
        else if(co.sanaa.agent.modules.ProductAdTemplate.fullGallery(ad)) StudioFilm.preview
        else if(co.sanaa.agent.modules.ProductAdTemplate.current(ad) != null) listOf(1f, 3.5f, 6.5f, 9.5f, 12f, 14.8f)
        else if(co.sanaa.agent.modules.ProductAdTemplate.forArtwork(ad) != null) ProductAdScene.previewTimes()
        else if(co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(ad.template) && ad.promotion==null) SanaaScene.previewTimes()
        else listOf(0f,4f,10f)
    fun frames(ad:AmaraAdSpec,photos:List<ByteArray>, firstFrameOnly:Boolean=false, detailed:Boolean=false):List<ByteArray> {
        val bitmaps=if(co.sanaa.agent.modules.ProductAdTemplate.fullGallery(ad)) StudioGallery.decode(photos)
            else photos.take(4).map {requireNotNull(BitmapFactory.decodeByteArray(it,0,it.size))}
        require(bitmaps.isNotEmpty())
        val width=if(detailed) 720 else 360
        val height=if(ad.aspect=="square") width else width*16/9
        val output=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        try {
            val times=if(firstFrameOnly)listOf(if(co.sanaa.agent.modules.ProductAdTemplate.fromId(ad.template)?.originalRelease==true) 29.8f else 0f) else times(ad)
            val scene=AmaraConversionScene(ad,bitmaps,square=ad.aspect=="square")
            return times.map {seconds ->
                val canvas=Canvas(output);canvas.scale(width/720f,width/720f);scene.draw(canvas,seconds)
                ByteArrayOutputStream().use {stream ->check(output.compress(Bitmap.CompressFormat.JPEG,88,stream));stream.toByteArray()}
            }
        } finally {output.recycle();bitmaps.forEach(Bitmap::recycle)}
    }
    fun sample(channel:String,template:String):ByteArray {
        val channelArtwork=sampleArtwork(channel,template)
        return frames(channelArtwork,
            listOf(samplePhoto(ProductAdTemplate.fromId(template)?.originalRelease==true)), firstFrameOnly = true).first()
    }
    internal fun sampleArtwork(channel:String,template:String):AmaraAdSpec {
        require(channel in AdStudioPolicy.channels && template in AdStudioPolicy.templates(channel))
        val ad=AmaraAdSpec("Studio headphones","UGX 50,000",null,"SAMPLE STUDIO",template=template,
            format=if(channel=="groups")"photo" else "video",aspect=if(channel=="groups")"square" else "portrait",
            attentionHook="Your playlist. Your space.",motion=if(channel=="groups")null else AmaraMotionPlan(
                "photo-reveal","Your playlist. Your space.","Over-ear design with copper detailing.","Which colour would you choose?","description",
                design=when(template){"showcase"->"spotlight";"poster"->"split";"gallery"->"gallery";"typography"->"typography";else->"orbit"}),
            studio=org.json.JSONObject().put("channel",channel).also {
                if(co.sanaa.agent.modules.ProductAdTemplate.fromId(template)!=null)
                    it.put(co.sanaa.agent.modules.ProductAdTemplate.ART_KEY,co.sanaa.agent.modules.ProductAdTemplate.REVISION)
                if(template==ProductAdTemplate.KINETIC.id)
                    it.put(ProductAdTemplate.FOCUS_KEY,ProductAdTemplate.FOCUS_REVISION)
                if(co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(template))
                    it.put("sanaa_art_revision",co.sanaa.agent.modules.AdTemplateRegistry.SANAA_REVISION)
            })
        val offer=template.contains("offer-")
        val terms=if(offer)AdPromotion("sample",70000,50000,
            java.time.LocalDate.now(AdPromotion.ZONE).toString(),java.time.LocalDate.now(AdPromotion.ZONE).plusDays(2).toString()) else null
        val artwork = AdStudioPolicy.finishArtwork(
            ad.copy(promotion = terms, availability = if (offer) "Catalogue availability" else ""), channel,
        )
        return if(channel=="youtube")co.sanaa.agent.core.shorts.YouTubeLinkPolicy.artwork(artwork) else artwork
    }
    fun samplePhoto():ByteArray = samplePhoto(false)
    private fun samplePhoto(transparent:Boolean):ByteArray {
        val image=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888)
        try {
            val c=Canvas(image);c.drawColor(if(transparent) Color.TRANSPARENT else Color.WHITE);val p=Paint(Paint.ANTI_ALIAS_FLAG)
            // A fictional product illustration for the gallery. Real previews use catalogue photos.
            p.color=Color.rgb(236,232,226)
            if(!transparent) c.drawOval(128f,505f,518f,545f,p)
            c.save();c.rotate(-10f,320f,320f)
            p.style=Paint.Style.STROKE;p.strokeCap=Paint.Cap.ROUND;p.strokeWidth=40f
            p.color=Color.rgb(32,38,45)
            c.drawArc(RectF(142f,100f,498f,465f),180f,180f,false,p)
            p.strokeWidth=6f;p.color=Color.rgb(152,168,179)
            c.drawArc(RectF(140f,87f,500f,465f),200f,140f,false,p)
            p.style=Paint.Style.FILL
            for(left in listOf(102f,412f)) {
                p.color=Color.rgb(28,35,41);c.drawRoundRect(left,272f,left+126f,488f,51f,51f,p)
                p.shader=LinearGradient(left,290f,left+110f,462f,
                    Color.rgb(202,151,103),Color.rgb(127,75,51),Shader.TileMode.CLAMP)
                c.drawRoundRect(left+8f,286f,left+108f,470f,44f,44f,p)
                p.shader=null;p.color=Color.rgb(239,202,159)
                c.drawRoundRect(left+27f,307f,left+34f,397f,3f,3f,p)
            }
            c.restore()
            return ByteArrayOutputStream().use {s ->check(image.compress(if(transparent) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,90,s));s.toByteArray()}
        } finally {image.recycle()}
    }
}
