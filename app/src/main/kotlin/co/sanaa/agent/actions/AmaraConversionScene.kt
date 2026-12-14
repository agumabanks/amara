package co.sanaa.agent.actions

import android.graphics.Bitmap
import android.graphics.Canvas
import co.sanaa.agent.modules.AmaraAdSpec

/** Current artwork dispatcher. Historical v10 motion retains its own renderer. */
internal class AmaraConversionScene(ad:AmaraAdSpec,photos:List<Bitmap>,square:Boolean=false) {
    private val campaign = co.sanaa.agent.modules.ProductAdTemplate.current(ad)?.let {
        ProductCampaign(ad, photos, it, square)
    }
    private val product = co.sanaa.agent.modules.ProductAdTemplate.forArtwork(ad)?.takeIf { campaign == null }?.let {
        ProductAdScene(ad, photos, it, square)
    }
    private val currentPortrait=if(campaign == null && product == null && !square && ad.studio?.optBoolean(co.sanaa.agent.modules.AdStudioPolicy.PORTRAIT_ART)==true)
        AmaraProductPortrait(ad,photos) else null
    private val sanaa=if(currentPortrait==null && co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(ad.template) && ad.promotion==null) SanaaScene(ad,photos,square) else null
    private val promotion=if(currentPortrait==null && (ad.promotion!=null || ad.template.contains("offer-")))AmaraPromotionScene(ad,photos,square) else null
    private val portrait=if(campaign == null && product == null && currentPortrait==null && !square && promotion==null && sanaa==null)AmaraReferencePortrait(ad,photos) else null
    private val compact=if(campaign == null && product == null && square && promotion==null && sanaa==null)AmaraSquareScene(ad,photos.first()) else null
    fun draw(canvas:Canvas,seconds:Float) {
        campaign?.let { it.draw(canvas, seconds); return }
        product?.let { it.draw(canvas, seconds); return }
        currentPortrait?.let { it.draw(canvas,seconds);return }
        sanaa?.let { it.draw(canvas,seconds);return }
        portrait?.draw(canvas,seconds)
        compact?.draw(canvas)
        promotion?.draw(canvas,seconds)
    }
}
