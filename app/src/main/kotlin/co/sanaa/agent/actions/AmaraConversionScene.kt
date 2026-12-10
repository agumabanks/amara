package co.sanaa.agent.actions

import android.graphics.Bitmap
import android.graphics.Canvas
import co.sanaa.agent.modules.AmaraAdSpec

/** Current artwork dispatcher. Historical v10 motion retains its own renderer. */
internal class AmaraConversionScene(ad:AmaraAdSpec,photos:List<Bitmap>,square:Boolean=false) {
    private val sanaa=if(co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(ad.template) && ad.promotion==null) SanaaScene(ad,photos,square) else null
    private val promotion=if(ad.promotion!=null || ad.template.contains("offer-"))AmaraPromotionScene(ad,photos,square) else null
    private val portrait=if(!square && promotion==null && sanaa==null)AmaraReferencePortrait(ad,photos) else null
    private val compact=if(square && promotion==null && sanaa==null)AmaraSquareScene(ad,photos.first()) else null
    fun draw(canvas:Canvas,seconds:Float) {
        sanaa?.let { it.draw(canvas,seconds);return }
        portrait?.draw(canvas,seconds)
        compact?.draw(canvas)
        promotion?.draw(canvas,seconds)
    }
}
