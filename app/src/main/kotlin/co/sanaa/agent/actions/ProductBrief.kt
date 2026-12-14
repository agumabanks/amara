package co.sanaa.agent.actions

import android.graphics.Typeface
import co.sanaa.agent.modules.AdStudioPolicy
import co.sanaa.agent.modules.AmaraAdSpec

internal class ProductBrief(ad: AmaraAdSpec) {
    val title = ad.headline
    val theme = ad.studio?.optString("theme").orEmpty()
    val price = AdStudioPolicy.visible(ad, "showPrice")
    val phone = AdStudioPolicy.visible(ad, "showPhone")
    val link = AdStudioPolicy.visible(ad, "showLink")
    val details = AdStudioPolicy.visible(ad, "showDescription")
    val hooks = AdStudioPolicy.visible(ad, "showHook")
    val shorts = ad.youtubeLinkFree
    val fact = if (shorts) "" else ad.studio?.optString("product_fact").orEmpty()
    fun font(weight: String, condensed: Boolean=false): Typeface =
        SanaaFonts.productFace(weight,condensed)
}
