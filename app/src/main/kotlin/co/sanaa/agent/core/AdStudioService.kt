package co.sanaa.agent.core

import android.content.Context
import android.media.MediaMetadataRetriever
import co.sanaa.agent.actions.AdStudioPreview
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive

/** Local settings and read-only catalogue/renderer access; cannot enqueue or send. */
class AdStudioService(private val context:Context,private val runtime:AgentRuntime) {
    init { co.sanaa.agent.actions.SanaaFonts.initialize(context) }
    private fun shop(expected:String?=null):TerminalShopIdentity=TerminalShopIdentity.readFresh(context).also {
        require(expected==null || expected==it.scope) {"Business changed; reload Ad Studio"}
    }
    fun snapshot(includeLibrary:Boolean=true):JSONObject {
        val shop=shop()
        if(includeLibrary) AdStudioLibrary(context).importExisting(shop.scope,runtime.memory,runtime.workQueue)
        return JSONObject().put("scope",shop.scope).put("business",shop.name)
            .put("settings",AdStudioSettings(context).read(shop.scope))
            .put("channels", templateChannels())
            .apply { if(includeLibrary) put("library",AdStudioLibrary(context).list(shop.scope,runtime.memory)) }
    }
    fun save(scope:String,revision:Long,channels:JSONObject):JSONObject {
        shop(scope);return AdStudioSettings(context).save(scope,revision,channels)
    }
    suspend fun catalogue(scope:String):JSONArray {
        shop(scope);val rows=runtime.soko.promotableOfferings().filter {it.raw.optString("shop_scope")==scope && TikTokProductContent.isPromotable(it)}
        shop(scope);return JSONArray(rows.map {JSONObject().put("id",it.id).put("title",it.title).put("price",AmaraAdSpec.price(it))
            .put("priceUgx",it.priceUgx).put("stock",it.stock ?: JSONObject.NULL)
            .put("fixedPrice",it.priceUgx>0 && (it.raw.optString("offering_type")!="SERVICE" || it.raw.optString("pricing_type")=="fixed"))})
    }
    private data class Preview(val ad:AmaraAdSpec,val photos:List<ByteArray>,val listing:String,val caption:String,val revision:Long,
        val promotionState:String,val offerFingerprint:String)
    private suspend fun preparePreview(scope:String,channel:String,template:String,listingId:String,
                        optionsOverride:JSONObject?=null,expectedRevision:Long?=null):Preview {
        val shop=shop(scope);require(channel in AdStudioPolicy.channels && template in AdStudioPolicy.templates(channel))
        val listing=runtime.soko.promotableOfferings().singleOrNull {it.id==listingId && it.raw.optString("shop_scope")==scope && TikTokProductContent.isPromotable(it)}
            ?: error("Choose a current offering from this business")
        val settings=AdStudioSettings(context).read(scope)
        require(optionsOverride==null || expectedRevision==settings.getLong("revision")) {"Settings changed elsewhere; reload before previewing these options"}
        val options=optionsOverride?.let { AdStudioPolicy.validate(channel,JSONObject(it.toString())
            .put("enabled",true).put("templates",JSONArray(listOf(template)))) }
            ?: settings.getJSONObject("channels").getJSONObject(channel)
        // A disabled design may be reviewed without enabling it or scheduling an ad.
        val draft=JSONObject(options.toString()).put("enabled",true).put("templates",JSONArray(listOf(template)))
        val delivery=AdStudioSettings(context).deliveryFor(scope,channel,runtime.soko)
        val base=AmaraAdSpec.from(listing,runtime.config.publicAdWhatsApp,shop.name,artworkTemplate=template).let {ad ->
            if(delivery==null)ad else ad.copy(deliveryAreas=delivery.areas,deliveryTerms=delivery.terms)
        }
        val art=AmaraCreativeDirector.forChannel(base,listing,if(channel=="groups")AmaraCreativeDirector.Channel.WHATSAPP_GROUP
            else if(channel=="status")AmaraCreativeDirector.Channel.STATUS else AmaraCreativeDirector.Channel.TIKTOK,0)
        val ad = AdStudioPolicy.finishArtwork(
            co.sanaa.agent.modules.BuyerStory.bind(
                AdStudioPolicy.apply(art, listing, channel, scope, settings.getLong("revision"), draft, template),
                listing, channel, scope), channel,
        ).let { if (channel == "youtube") co.sanaa.agent.core.shorts.YouTubeLinkPolicy.artwork(it) else it }
        val primary=requireNotNull(listing.imageUrl)
        val job=kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
        val read:(String)->ByteArray={ url ->
            job?.ensureActive()
            runtime.actions.normalizedPhotoBytes(url,8,SanaaPhotoEvidence.sourceHash(ad,url),ProductAdTemplate.studio(ad))
        }
        val photos=if(ProductAdTemplate.fullGallery(ad)) co.sanaa.agent.actions.StudioGallery.load(primary,ad,read)
            else (listOf(primary)+ad.gallery).distinct().take(3).map(read)
        shop(scope);check(AdStudioSettings(context).read(scope).getLong("revision")==settings.getLong("revision")) {"Settings changed; regenerate the preview"}
        return Preview(ad,photos,listing.title,AdStudioPolicy.caption(ad,listing,channel),settings.getLong("revision"),
            options.optJSONObject("promotions")?.optJSONObject(listing.id)?.let {AdPromotion.fromJson(it).state()} ?: "none",
            ContentHashing.hash(listOf(scope,listing.id,listing.title,ad.price,ad.brand,ad.whatsapp.orEmpty(),
                ad.promotion?.toJson()?.toString().orEmpty(),photos.joinToString {co.sanaa.agent.actions.BoundTikTokMedia.sha256(it)}).joinToString("|")))
    }
    suspend fun preview(scope:String,channel:String,template:String,listingId:String,
                        optionsOverride:JSONObject?=null,expectedRevision:Long?=null):Map<String,Any> {
        val prepared=preparePreview(scope,channel,template,listingId,optionsOverride,expectedRevision)
        val ad=prepared.ad
        val frames=AdStudioPreview.frames(ad,prepared.photos,detailed=true)
        val portrait=if(ad.format == "video" && (AdTemplateRegistry.isSanaa(template) || ProductAdTemplate.forArtwork(ad) != null))
            AdStudioPreview.frames(ad.copy(format="photo"),prepared.photos,firstFrameOnly=true,detailed=true).first() else null
        shop(scope);check(AdStudioSettings(context).read(scope).getLong("revision")==prepared.revision) {"Settings changed; regenerate the preview"}
        return mutableMapOf<String,Any>("frames" to frames,
            "caption" to prepared.caption,"format" to ad.format,"template" to template,
            "listing" to prepared.listing,"sendAttempted" to false,"promotionState" to prepared.promotionState,
            "seconds" to AdStudioPreview.times(ad),"offerFingerprint" to prepared.offerFingerprint)
            .apply {portrait?.let {put("portraitArtwork",it)}}
    }
    /** A local viewing artifact only. Never enters reusable publication media, the queue or receipts. */
    suspend fun videoPreview(scope:String,channel:String,template:String,listingId:String,
                             options:JSONObject?,revision:Long?,offerFingerprint:String?=null):File {
        val prepared=preparePreview(scope,channel,template,listingId,options,revision)
        require(offerFingerprint==null || offerFingerprint==prepared.offerFingerprint) {"Offering changed; generate a fresh preview before playing"}
        require(prepared.ad.format=="video" && prepared.ad.aspect=="portrait") {"Choose a motion design to play a video preview"}
        val root=File(context.cacheDir,"ad-studio-previews")
        val folder=File(root,ContentHashing.hash(scope)).apply {mkdirs()}
        val key=ContentHashing.hash(prepared.ad.toJson().toString()+prepared.offerFingerprint+AdTemplateRegistry.SANAA_REVISION+
            (ProductAdTemplate.forArtwork(prepared.ad)?.let { ProductAdTemplate.REVISION }.orEmpty()))
        val file=File(folder,"$key.mp4")
        val job=kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
        previewLock.withLock {
            if(!file.isFile || file.length() !in 1..40L*1024*1024) {
                val temp=File.createTempFile("preview-",".mp4",folder)
                try {
                    co.sanaa.agent.actions.AmaraVideoEncoder.renderPreview(temp,prepared.ad,prepared.photos) {job?.ensureActive()}
                    shop(scope)
                    check(AdStudioSettings(context).read(scope).getLong("revision")==prepared.revision) {"Settings changed; regenerate the video preview"}
                    check(temp.renameTo(file)) {"Could not retain the local preview"}
                } finally {temp.delete()}
            }
            file.setLastModified(System.currentTimeMillis())
            var bytes=root.walkTopDown().filter {it.isFile && it.extension=="mp4"}.sumOf {it.length()}
            root.walkTopDown().filter {it.isFile && it.extension=="mp4" && it!=file}.sortedBy {it.lastModified()}.forEach {
                if(bytes>96L*1024*1024) {val length=it.length();if(it.delete())bytes-=length}
            }
        }
        shop(scope)
        check(AdStudioSettings(context).read(scope).getLong("revision")==prepared.revision) {"Settings changed; regenerate the video preview"}
        return file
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

    companion object {
        private val previewLock=kotlinx.coroutines.sync.Mutex()
        fun templateChannels(): JSONArray = JSONArray(AdStudioPolicy.channels.map { (id, label) ->
            JSONObject().put("id", id).put("label", label)
                .put("templates", JSONArray(AdStudioPolicy.templates(id)))
                .put("templateDefinitions", AdTemplateRegistry.definitions(id))
        })
    }
}
