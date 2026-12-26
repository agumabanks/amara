package co.sanaa.agent.actions

import android.graphics.Bitmap
import android.graphics.Canvas
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.ProductAdTemplate

/** Current artwork dispatcher. Historical v10 motion retains its own renderer. */
internal class AmaraConversionScene(ad:AmaraAdSpec,photos:List<Bitmap>,square:Boolean=false) {
    private val deal=co.sanaa.agent.modules.SeasonalDeal.bound(ad.studio,ad.template)
    private val seasonal=deal?.let { SeasonalScene(ad,photos,square,it) }
    private val story = if (seasonal == null) co.sanaa.agent.modules.BuyerStory.bound(ad)?.let {
        BuyerStoryScene(ad, photos, square, it)
    } else null
    private val normal=if(seasonal==null && story==null) StandardConversionScene(ad,photos,square) else null
    internal val gallerySize get()=normal?.gallerySize ?: seasonal?.gallerySize ?: 1
    fun draw(canvas:Canvas,seconds:Float) {
        seasonal?.draw(canvas,seconds) ?: story?.draw(canvas,seconds) ?: requireNotNull(normal).draw(canvas,seconds)
    }
}
private class StandardConversionScene(ad:AmaraAdSpec,photos:List<Bitmap>,square:Boolean) {
    private val original = ProductAdTemplate.forArtwork(ad)?.takeIf { it.originalRelease }?.let {
        OriginalProductScene(ad, photos, it, square)
    }
    // Already-bound campaigns keep their own renderer and publication identity.
    private val studio = ProductAdTemplate.current(ad)?.takeIf { original == null && ProductAdTemplate.studio(ad) }?.let {
        StudioCampaign(ad, photos, it, square)
    }
    internal val gallerySize get() = original?.gallerySize ?: studio?.gallerySize ?: 1
    private val campaign = ProductAdTemplate.current(ad)?.takeIf { original == null && studio == null }?.let {
        ProductCampaign(ad, photos, it, square)
    }
    private val product = ProductAdTemplate.forArtwork(ad)?.takeIf { original == null && studio == null && campaign == null }?.let {
        ProductAdScene(ad, photos, it, square)
    }
    private val currentPortrait=if(original == null && studio == null && campaign == null && product == null && !square && ad.studio?.optBoolean(co.sanaa.agent.modules.AdStudioPolicy.PORTRAIT_ART)==true)
        AmaraProductPortrait(ad,photos) else null
    private val sanaa=if(currentPortrait==null && co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(ad.template) && ad.promotion==null) SanaaScene(ad,photos,square) else null
    private val promotion=if(original==null && currentPortrait==null && (ad.promotion!=null || ad.template.contains("offer-")))AmaraPromotionScene(ad,photos,square) else null
    private val portrait=if(original == null && studio == null && campaign == null && product == null && currentPortrait==null && !square && promotion==null && sanaa==null)AmaraReferencePortrait(ad,photos) else null
    private val compact=if(original == null && studio == null && campaign == null && product == null && square && promotion==null && sanaa==null)AmaraSquareScene(ad,photos.first()) else null
    fun draw(canvas:Canvas,seconds:Float) {
        original?.let { it.draw(canvas, seconds); return }
        studio?.let { it.draw(canvas, seconds); return }
        campaign?.let { it.draw(canvas, seconds); return }
        product?.let { it.draw(canvas, seconds); return }
        currentPortrait?.let { it.draw(canvas,seconds);return }
        sanaa?.let { it.draw(canvas,seconds);return }
        portrait?.draw(canvas,seconds)
        compact?.draw(canvas)
        promotion?.draw(canvas,seconds)
    }
}
