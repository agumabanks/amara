package co.sanaa.agent.core

import android.content.Context
import android.media.MediaMetadataRetriever
import co.sanaa.agent.actions.AdStudioPreview
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** Local settings and read-only catalogue/renderer access; cannot enqueue or send. */
class AdStudioService(private val context:Context,private val runtime:AgentRuntime) {
    private fun shop(expected:String?=null):TerminalShopIdentity=TerminalShopIdentity.readFresh(context).also {
        require(expected==null || expected==it.scope) {"Business changed; reload Ad Studio"}
    }
    fun snapshot(includeLibrary:Boolean=true):JSONObject {
        val shop=shop()
        if(includeLibrary) AdStudioLibrary(context).importExisting(shop.scope,runtime.memory,runtime.workQueue)
        return JSONObject().put("scope",shop.scope).put("business",shop.name)
            .put("settings",AdStudioSettings(context).read(shop.scope))
            .put("channels",JSONArray(AdStudioPolicy.channels.map {(id,label)->JSONObject().put("id",id).put("label",label)
                .put("templates",JSONArray(AdStudioPolicy.templates(id)))}))
            .apply { if(includeLibrary) put("library",AdStudioLibrary(context).list(shop.scope,runtime.memory)) }
    }
    fun save(scope:String,revision:Long,channels:JSONObject):JSONObject {
        shop(scope);return AdStudioSettings(context).save(scope,revision,channels)
    }
    suspend fun catalogue(scope:String):JSONArray {
        shop(scope);val rows=runtime.soko.promotableOfferings().filter {it.raw.optString("shop_scope")==scope && TikTokProductContent.isEligible(it)}
        shop(scope);return JSONArray(rows.map {JSONObject().put("id",it.id).put("title",it.title).put("price",AmaraAdSpec.price(it))
            .put("priceUgx",it.priceUgx).put("stock",it.stock ?: JSONObject.NULL)
            .put("fixedPrice",it.priceUgx>0 && (it.raw.optString("offering_type")!="SERVICE" || it.raw.optString("pricing_type")=="fixed"))})
    }
    fun sample(channel:String,template:String):ByteArray {
        require(channel in AdStudioPolicy.channels && template in AdStudioPolicy.templates(channel))
        val ad=AmaraAdSpec("Studio headphones","UGX 50,000",null,"SAMPLE STUDIO",template=template,
            format=if(channel=="groups")"photo" else "video",aspect=if(channel=="groups")"square" else "portrait",
            attentionHook="Your playlist. Your space.",motion=if(channel=="groups")null else AmaraMotionPlan(
                if(template=="typography")"kinetic" else "photo-reveal","Your playlist. Your space.","Over-ear design with copper detailing.","Which colour would you choose?","description",
                design=when(template){"showcase"->"spotlight";"poster"->"split";"gallery"->"gallery";"typography"->"typography";else->"orbit"}))
        val offer=template.contains("offer-")
        val terms=if(offer)AdPromotion("sample",70000,50000,
            java.time.LocalDate.now(AdPromotion.ZONE).toString(),java.time.LocalDate.now(AdPromotion.ZONE).plusDays(2).toString()) else null
        return AdStudioPreview.frames(ad.copy(promotion=terms,availability=if(offer)"Catalogue availability" else ""),listOf(AdStudioPreview.samplePhoto())).first()
    }
    suspend fun preview(scope:String,channel:String,template:String,listingId:String):Map<String,Any> {
        val shop=shop(scope);require(channel in AdStudioPolicy.channels && template in AdStudioPolicy.templates(channel))
        val listing=runtime.soko.promotableOfferings().singleOrNull {it.id==listingId && it.raw.optString("shop_scope")==scope && TikTokProductContent.isEligible(it)}
            ?: error("Choose a current offering from this business")
        val settings=AdStudioSettings(context).read(scope);val options=settings.getJSONObject("channels").getJSONObject(channel)
        // A disabled design may be reviewed without enabling it or scheduling an ad.
        val draft=JSONObject(options.toString()).put("enabled",true).put("templates",JSONArray(listOf(template)))
        val delivery=AdStudioSettings(context).deliveryFor(scope,channel,runtime.soko)
        val base=AmaraAdSpec.from(listing,runtime.config.publicAdWhatsApp,shop.name).let {ad ->
            if(delivery==null)ad else ad.copy(deliveryAreas=delivery.areas,deliveryTerms=delivery.terms)
        }
        val art=AmaraCreativeDirector.forChannel(base,listing,if(channel=="groups")AmaraCreativeDirector.Channel.WHATSAPP_GROUP
            else if(channel=="status")AmaraCreativeDirector.Channel.STATUS else AmaraCreativeDirector.Channel.TIKTOK,0)
        val ad=AdStudioPolicy.apply(art,listing,channel,scope,settings.getLong("revision"),draft,template)
        val photos=(listOf(listing.imageUrl!!)+ad.gallery).distinct().take(if(ad.format=="video")3 else 1)
            .map {runtime.actions.normalizedPhotoBytes(it,8)}
        shop(scope);check(AdStudioSettings(context).read(scope).getLong("revision")==settings.getLong("revision")) {"Settings changed; regenerate the preview"}
        return mapOf("frames" to AdStudioPreview.frames(ad,photos),"caption" to AdStudioPolicy.caption(ad,listing,channel),
            "format" to ad.format,"template" to template,"listing" to listing.title,"sendAttempted" to false,
            "promotionState" to (options.optJSONObject("promotions")?.optJSONObject(listing.id)?.let {AdPromotion.fromJson(it).state()} ?: "none"),
            "seconds" to if(ad.format=="video")listOf(0,4,10) else listOf(0))
    }
    fun thumbnail(scope:String,id:String):ByteArray {
        shop(scope);val file=AdStudioLibrary(context).file(scope,id)
        if(file.extension=="jpg")return file.readBytes()
        val r=MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath);val frame=requireNotNull(r.getFrameAtTime(0)) {"Video thumbnail unavailable"}
            try {return ByteArrayOutputStream().use {s->check(frame.compress(android.graphics.Bitmap.CompressFormat.JPEG,85,s));s.toByteArray()}}
            finally {frame.recycle()}
        } finally {r.release()}
    }
}
