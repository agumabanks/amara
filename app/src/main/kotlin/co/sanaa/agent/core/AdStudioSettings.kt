package co.sanaa.agent.core

import android.content.Context
import co.sanaa.agent.actions.StudioPhotoSignals
import co.sanaa.agent.modules.AdStudioPolicy
import co.sanaa.agent.modules.SeasonalDeal
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.ProductAdTemplate
import co.sanaa.agent.modules.ProductDirection
import co.sanaa.agent.api.SokoListing
import org.json.JSONArray
import org.json.JSONObject

/** Each business has its own atomic, versioned studio preferences. */
class AdStudioSettings(private val context:Context) {
    private val prefs=context.applicationContext.getSharedPreferences("ad_studio",Context.MODE_PRIVATE)
    fun read(scope:String):JSONObject=synchronized(lock) {
        require(scope.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")))
        val saved=prefs.getString("settings:$scope",null)?.let(::JSONObject)
        JSONObject().put("revision",saved?.getLong("revision") ?: 0)
            .put("channels",JSONObject().also {row -> AdStudioPolicy.channels.keys.forEach {channel ->
                val options=AdStudioPolicy.defaults(channel)
                saved?.getJSONObject("channels")?.optJSONObject(channel)?.let {old ->old.keys().forEach {key ->options.put(key,old.get(key))}}
                row.put(channel,options)
            }})
    }
    fun save(scope:String,expectedRevision:Long,channels:JSONObject):JSONObject=synchronized(lock) {
        val old=read(scope);check(old.getLong("revision")==expectedRevision) {"Settings changed elsewhere; reload before saving"}
        require(channels.keys().asSequence().toSet()==AdStudioPolicy.channels.keys) {"Every channel must be included"}
        val validated=JSONObject().also {row -> AdStudioPolicy.channels.keys.forEach {row.put(it,AdStudioPolicy.validate(it,channels.getJSONObject(it)))}}
        val value=JSONObject().put("revision",expectedRevision+1).put("channels",validated)
        check(prefs.edit().putString("settings:$scope",value.toString()).commit()) {"Studio settings could not be saved"}
        value
    }
    data class Prepared(val ad:AmaraAdSpec,val caption:String)
    suspend fun deliveryFor(scope:String,channel:String,soko:co.sanaa.agent.api.SokoApiClient):co.sanaa.agent.modules.AdDelivery? {
        if(!read(scope).getJSONObject("channels").getJSONObject(channel).optBoolean("showDelivery",true))return null
        return try {kotlinx.coroutines.withTimeoutOrNull(5_000L) {
            co.sanaa.agent.modules.AdDelivery.fromProfile(soko.commerceProfile(),scope)
        }} catch(cancelled:kotlinx.coroutines.CancellationException) {throw cancelled}
        catch(_:Exception) {null}
    }
    suspend fun prepareCurrent(scope:String,channel:String,key:String,listing:SokoListing,ad:AmaraAdSpec,caption:String,
        soko:co.sanaa.agent.api.SokoApiClient, campaign:Boolean=false):Prepared {
        val delivery=deliveryFor(scope,channel,soko)
        val base=if(delivery==null)ad else ad.copy(deliveryAreas=delivery.areas,deliveryTerms=delivery.terms)
        val result=prepare(scope,channel,key,listing,base,caption)
        val videoChannel = channel == "tiktok" || channel == "youtube"
        val bound = if (campaign) result.ad else
            co.sanaa.agent.modules.BuyerStory.bind(result.ad, listing, channel, scope)
        val artwork = AdStudioPolicy.finishArtwork(bound, channel)
        if (bound !== result.ad) {
            delivery?.let { requireNotNull(artwork.studio).put("delivery_fingerprint", it.fingerprint) }
            return Prepared(artwork, AdStudioPolicy.caption(artwork, listing, channel))
        }
        val copy = if (videoChannel) AdStudioPolicy.removeGenericOpening(result.caption) else result.caption
        if (delivery == null && artwork == result.ad && copy == result.caption) return result
        val metadata = artwork.studio?.let { JSONObject(it.toString()) } ?: JSONObject()
        if (!metadata.has("revision")) metadata.put("scope", scope).put("channel", channel).put("revision", 0)
        delivery?.let { metadata.put("delivery_fingerprint", it.fingerprint) }
        val text = if (delivery != null && result.ad.studio == null)
            copy.trim() + "\nDelivery areas: ${delivery.areas}\nDelivery: ${delivery.terms}" else copy
        return Prepared(artwork.copy(studio = metadata), text)
    }
    fun prepare(scope:String,channel:String,key:String,listing:SokoListing,ad:AmaraAdSpec,caption:String):Prepared=synchronized(lock) {
        val settings=read(scope)
        // Preserve legacy artwork for every channel except new TikTok work. TikTok
        // receives the same bounded rotation as Studio even before a business saves
        // Studio settings, so a legacy three-style stream cannot repeat indefinitely.
        if(settings.getLong("revision")==0L && channel!="tiktok" &&
            SeasonalDeal.current(listing,ad.template,System.currentTimeMillis())==null)
            return@synchronized Prepared(ad,caption)
        val options=settings.getJSONObject("channels").getJSONObject(channel)
        if(!options.getBoolean("enabled"))throw Paused("Ad Studio has paused ${AdStudioPolicy.channels[channel]}")
        val a=options.getJSONArray("templates");val eligible=(0 until a.length()).map {a.getString(it)}
        val rotationKey="rotation:"+ContentHashing.hash("$scope:$channel:${settings.getLong("revision")}")
        val rotation=JSONObject(prefs.getString(rotationKey,"{}")!!)
        val bindings=rotation.optJSONObject("bindings") ?: JSONObject()
        val binding=ContentHashing.hash(key)
        val previous=rotation.optString("last")
        val recent=rotation.optJSONArray("recent")?.let { a -> (0 until a.length()).map(a::getString) }
            ?: listOf(previous).filter(String::isNotEmpty)
        val template=bindings.optString(binding).takeIf {it in eligible} ?: run {
            val choices=if(channel=="tiktok") TikTokRotation.choices(eligible,AdStudioLibrary(context).recentTikTok(scope),recent)
                else eligible.filter {it!=previous}.ifEmpty {eligible}
            val seed = Math.floorMod(key.hashCode(),choices.size)
            val rotated = choices.drop(seed) + choices.take(seed)
            // Keep the owner's non-product rotation and a fraction of exploration slots.
            if (ProductAdTemplate.fromId(rotated.first()) == null ||
                Math.floorMod(key.hashCode() / choices.size,5)==4) rotated.first()
            else {
                val past = AdStudioLibrary(context).performance(scope,channel,listing.id)
                val photo = StudioPhotoSignals.profile(listing.imageUrl)
                ProductDirection.ranked(listing,channel,rotated.filter { ProductAdTemplate.fromId(it)!=null },
                    past,photo).first()
            }
        }.also {
            bindings.put(binding,it)
            while(bindings.length()>64)bindings.remove(bindings.keys().next())
            if(channel=="tiktok") rotation.put("recent",JSONArray((listOf(it)+recent).take(TikTokRotation.WINDOW)))
            rotation.put("last",it).put("bindings",bindings)
            check(prefs.edit().putString(rotationKey,rotation.toString()).commit())
        }
        val result=AdStudioPolicy.apply(ad,listing,channel,scope,settings.getLong("revision"),options,template)
        Prepared(result,AdStudioPolicy.caption(result,listing,channel))
    }
    fun staleReason(payload:JSONObject):String? {
        val ad=payload.optJSONObject("ad") ?: return null
        val studioOptions=ad.optJSONObject("studio")
        if(studioOptions?.has(SeasonalDeal.KEY)==true) {
            val deal=runCatching { SeasonalDeal.bound(studioOptions,ad.getString("template")) }.getOrNull()
            if(deal==null || deal.id!=payload.optString("listing_id") || ad.optString("price")!=deal.price ||
                studioOptions.optString("scope")!=payload.optString("shop_scope").ifBlank {payload.optString("posting_shop")})
                return "Seasonal deal expired or changed. Prepare a fresh ad."
        }
        ad.optJSONObject("promotion")?.let {row ->
            val terms=runCatching {co.sanaa.agent.modules.AdPromotion.fromJson(row)}.getOrNull()
                ?: return "Promotion terms are invalid; review before publication"
            if(terms.listingId!=payload.optString("listing_id") || !terms.active())
                return "Promotion dates ended or offering changed; prepare a current ad before publication"
        }
        val scope=payload.optString("shop_scope").ifBlank {payload.optString("posting_shop")}
        if(!scope.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")))return null
        val current = read(scope)
        val revision = current.getLong("revision")
        if (revision == 0L) return null
        val studio = ad.optJSONObject("studio")
        if (studio?.optLong("revision", -1) != revision)
            return "Ad Studio settings changed; this saved ad needs fresh preparation before publication"
        val options = current.getJSONObject("channels").optJSONObject(studio.optString("channel"))
        val selected = options?.optJSONArray("templates")
        if (options?.optBoolean("enabled") != true || selected == null ||
            (0 until selected.length()).none { selected.optString(it) == ad.optString("template") })
            return "This ad template is disabled in Ad Studio; prepare a fresh ad before publication"
        return null
    }
    /** Recheck only facts actually claimed by this creative at the existing dispatch boundary. */
    suspend fun publicationReason(payload:JSONObject,soko:co.sanaa.agent.api.SokoApiClient):String? {
        staleReason(payload)?.let {return it}
        val ad=payload.optJSONObject("ad") ?: return null
        val fingerprint=ad.optJSONObject("studio")?.optString("delivery_fingerprint").orEmpty()
        if(fingerprint.isNotBlank()) {
            val scope=payload.optString("shop_scope").ifBlank {payload.optString("posting_shop")}
            val current=try {kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                co.sanaa.agent.modules.AdDelivery.fromProfile(soko.commerceProfile(),scope)
            }} catch(cancelled:kotlinx.coroutines.CancellationException) {throw cancelled}
            catch(_:Exception) {null}
            if(current?.fingerprint!=fingerprint)return "Terminal delivery settings changed or could not be checked; prepare a current ad"
        }
        val product = ad.optJSONObject("studio")?.takeIf {
            it.optString(ProductAdTemplate.ART_KEY) in setOf(ProductAdTemplate.PREVIOUS, ProductAdTemplate.FIRST_STUDIO, ProductAdTemplate.REVISION)
        }
        val terms = ad.optJSONObject("promotion")?.let { row ->
            runCatching {co.sanaa.agent.modules.AdPromotion.fromJson(row)}.getOrNull()
                ?: return "Promotion terms are invalid"
        }
        val seasonal=ad.optJSONObject("studio")?.optJSONObject(SeasonalDeal.KEY)
        val id = seasonal?.optString("listing_id") ?: terms?.listingId ?: product?.optString("product_listing_id") ?: return null
        if (id.isBlank() || id != payload.optString("listing_id"))
            return "Catalogue offering changed. Prepare a new creative."
        val scope=payload.optString("shop_scope").ifBlank {payload.optString("posting_shop")}
        val listing=try {soko.promotableOfferings().singleOrNull {it.id==id && it.raw.optString("shop_scope")==scope}}
        catch(cancelled:kotlinx.coroutines.CancellationException) {throw cancelled}
        catch(_:Exception) {return "Current promotion price and availability could not be checked; no publication attempted"}
            ?: return "Promotion offering is no longer available in this business"
        if(seasonal!=null && !SeasonalDeal.matches(ad,listing))
            return "Seasonal offer, campaign or price changed. Prepare a fresh ad."
        val snapshot = try {
            product?.let { AdStudioPolicy.productSnapshot(listing,it) }
        } catch (_:IllegalArgumentException) {
            return "The current gallery needs review. Prepare a new creative before publication."
        }
        if (product != null && (product.optString("scope") != scope || product.optString("product_listing_id") != id ||
                listing.stock?.let { it <= 0 } == true || snapshot != product.optString("product_snapshot") ||
                seasonal==null && product.optBoolean("showPrice",true) && ad.optString("price") != AmaraAdSpec.price(listing)))
            return "Product details changed. Prepare a new creative before publication."
        if (product?.optString(ProductAdTemplate.ART_KEY) in setOf(ProductAdTemplate.FIRST_STUDIO, ProductAdTemplate.REVISION) &&
            terms==null && !AdStudioPolicy.artworkMatches(ad,payload.optString("image_url")))
            return "Prepared artwork no longer matches this offering. Refresh the creative."
        return promotionCatalogueReason(ad,listing) ?: staleReason(payload)
    }
    class Paused(message:String):IllegalStateException(message)
    companion object {
        private val lock=Any()
        fun promotionCatalogueReason(ad:JSONObject,listing:SokoListing):String? {
            val terms=ad.optJSONObject("promotion")?.let(co.sanaa.agent.modules.AdPromotion::fromJson) ?: return null
            if(terms.listingId!=listing.id || terms.offerPrice!=listing.priceUgx || listing.stock!=null && listing.stock<=0)
                return "Promotion price or availability changed; prepare a new creative"
            val availability=ad.optString("availability")
            if(availability.isNotBlank() && availability!="Ask about availability" && availability!="${listing.stock} available")
                return "Catalogue stock changed since this promotion was prepared"
            return null
        }
    }
}

internal object TikTokRotation {
    const val WINDOW=10

    /** Both histories are newest first. Pending renders can break ties, but
     * never age a published design out of the verified window. */
    fun choices(enabled:List<String>,verified:List<String>,prepared:List<String>):List<String> {
        fun leastRecent(pool:List<String>,history:List<String>):List<String> {
            val recent=history.take(WINDOW)
            return pool.filterNot { it in recent }.ifEmpty {
                listOf(pool.maxBy { recent.indexOf(it) })
            }
        }
        return leastRecent(leastRecent(enabled,verified),prepared)
    }
}
